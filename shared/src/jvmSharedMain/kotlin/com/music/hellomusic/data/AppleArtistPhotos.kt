package com.music.hellomusic.data

import com.music.hellomusic.data.DebugLog as Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import okio.Buffer
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * An artist's photo as Apple Music shows it — the square portrait on their
 * artist page — found from nothing but their name. Top Picks draws its
 * artists with these rather than YouTube's channel art.
 *
 * Two public, unauthenticated requests, both small:
 *  - the iTunes search API turns the name into the artist's Apple Music
 *    page, taken only when the name it gives back is the name asked for *and*
 *    that Apple artist shares a song or release title with the YouTube
 *    artist's own page ([AppleCatalogue]) — a name alone has put another
 *    "Krsna"'s face on KR$NA;
 *  - that page's `og:image`, read off the first few kilobytes of the page —
 *    the tag sits near the top of a document that runs to most of a megabyte,
 *    so the rest is never downloaded.
 *
 * The photo comes back as an `is1-ssl.mzstatic.com` template whose last path
 * segment is the size; callers ask for the size they draw at (see the UI's
 * `croppedAt`). Answers, misses included, are kept for the process and handed
 * to [seed] / [snapshot] to outlive it, so a row rebuilt on every Home open
 * looks each artist up once.
 */
object AppleArtistPhotos {

    private const val TAG = "AppleArtistPhotos"
    private const val HEAD_LIMIT = 64 * 1024
    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/141.0 Safari/537.36"

    /**
     * [KEY_PREFIX] + normalised name → photo, or "" for an artist Apple has no
     * (proven) photo of.
     */
    private val known = ConcurrentHashMap<String, String>()

    /**
     * Marks answers made with the catalogue check, and since press photographs
     * count as photos. [seed] drops anything stored before that.
     */
    private const val KEY_PREFIX = "v3|"

    private val client by lazy {
        Http.client.newBuilder()
            .callTimeout(8, TimeUnit.SECONDS)
            .connectTimeout(4, TimeUnit.SECONDS)
            .build()
    }

    private val json = Json { ignoreUnknownKeys = true }

    private val OG_IMAGE = Regex("""property="og:image"\s+content="([^"]+)"""")

    /** Answers from an earlier process. */
    fun seed(photos: Map<String, String>) {
        photos.forEach { (key, url) ->
            if (key.startsWith(KEY_PREFIX) && (url.isEmpty() || isArtistPhoto(url))) known.putIfAbsent(key, url)
        }
    }

    /** Everything known now, misses included, for [seed] next time. */
    fun snapshot(): Map<String, String> = HashMap(known)

    /**
     * [artistName]'s Apple Music photo, or null when Apple has none that
     * provably is them. [catalogue] is the YouTube artist's own song and
     * release titles ([AppleCatalogue.titlesOf]); it is only asked for on a
     * cache miss, since it may cost a page fetch. With no titles nothing can be
     * proved, and nothing is asked or remembered. Never throws.
     */
    suspend fun photoFor(artistName: String, catalogue: suspend () -> Collection<String>): String? {
        val name = artistName.matchKey()
        if (name.isEmpty()) return null
        val key = KEY_PREFIX + name
        known[key]?.let { return it.ifEmpty { null } }
        val titles = AppleCatalogue.keys(runCatching { catalogue() }.getOrDefault(emptyList()))
        if (titles.isEmpty()) return null
        val found = withContext(Dispatchers.IO) {
            runCatching { lookup(artistName, name, titles) }
                .onFailure { Log.d(TAG, "lookup failed for $artistName: $it") }
                .getOrElse { return@withContext null } // a network miss: not remembered
                ?: ""
        } ?: return null
        known[key] = found
        return found.ifEmpty { null }
    }

    /**
     * The photo at the top of [artistName]'s own Apple Music page, [px] across,
     * for their page here: "" when Apple has none that is provably them, null
     * when it couldn't be asked. [catalogue] is what the proof is made from, as
     * for [photoFor]; it may take its time, and everything Apple is asked is
     * asked meanwhile. Nothing is remembered here. Never throws.
     *
     * [likely] is told the best guess as soon as there is one, before it is
     * proved, for a caller that wants the picture on its way.
     */
    suspend fun posterFor(
        artistName: String,
        px: Int,
        likely: (String) -> Unit = {},
        catalogue: suspend () -> Collection<String>,
    ): String? {
        val name = artistName.matchKey()
        if (name.isEmpty()) return null
        return try {
            coroutineScope {
                val candidates = withContext(Dispatchers.IO) { search(artistName, name) } ?: return@coroutineScope null
                fun sized(photo: String) = photo.substringBeforeLast('/') + "/${px}x${px}bb.jpg"
                val asked = candidates.take(CANDIDATES_ASKED).mapIndexed { index, (id, page) ->
                    // Their best-known songs are nearly always proof enough, and answer sooner.
                    id to async(Dispatchers.IO) { runCatching { AppleCatalogue.keysOf(id, songs = 50) } } to
                        async(Dispatchers.IO) {
                            runCatching { ogImage(page) }.onSuccess { if (index == 0 && it != null) likely(sized(it)) }
                        }
                }
                val titles = AppleCatalogue.keys(catalogue())
                if (titles.isEmpty()) {
                    asked.forEach { (theirs, photo) -> theirs.second.cancel(); photo.cancel() }
                    return@coroutineScope null
                }
                var failed = false
                asked.forEach { (artist, photo) ->
                    val (id, best) = artist
                    val proved = best.await().getOrNull()?.any { it in titles } == true || run {
                        val all = withContext(Dispatchers.IO) { runCatching { AppleCatalogue.keysOf(id) }.getOrNull() }
                        if (all == null) failed = true
                        all.orEmpty().any { it in titles }
                    }
                    if (proved) {
                        photo.await().onFailure { failed = true }.getOrNull()
                            ?.let { return@coroutineScope sized(it) }
                    }
                }
                if (failed) null else ""
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(TAG, "poster lookup failed for $artistName: $e")
            null
        }
    }

    private const val CANDIDATES_ASKED = 3

    /** The Apple artists called exactly [key], best known first: id and page. Null when the search failed. */
    private fun search(artistName: String, key: String): List<Pair<Long, String>>? {
        val url = "https://itunes.apple.com/search?term=${URLEncoder.encode(artistName, "UTF-8")}" +
            "&entity=musicArtist&limit=5"
        val body = client.newCall(Request.Builder().url(url).header("User-Agent", USER_AGENT).build())
            .execute().use { if (it.isSuccessful) it.body?.string() else null } ?: return null
        val results = json.parseToJsonElement(body).jsonObject["results"]?.jsonArray ?: return null
        return results.map { it.jsonObject }
            .filter { it.string("artistName").orEmpty().matchKey() == key }
            .mapNotNull { result ->
                val id = result.string("artistId")?.toLongOrNull() ?: return@mapNotNull null
                val page = result.string("artistLinkUrl")?.substringBefore('?')
                    ?.takeIf { it.startsWith("https://music.apple.com/") } ?: return@mapNotNull null
                id to page
            }
    }

    /**
     * The same search the artist page's header art makes
     * (`AppleArtistArtRepository`), so a Top Picks card shows the face that
     * page does: the US store, names compared on their letters and digits
     * alone — "Vishal-Shekhar" and "Vishal & Shekhar" are one name — and the
     * best-known match first.
     *
     * Apple can list the same artist twice, and the lesser entry often has no
     * photo, only one of their record covers. So a match whose page has no
     * real photo passes the turn to the next one with the same name. Every
     * candidate must first share a title with [titles]; one that doesn't is
     * somebody else and is never counted against [MATCHES_TRIED].
     */
    private fun lookup(artistName: String, key: String, titles: Set<String>): String? {
        return search(artistName, key)?.asSequence()?.filter { (id, _) ->
            AppleCatalogue.sharesTitles(id, titles).also { shares ->
                if (!shares) Log.d(TAG, "$artistName: Apple artist $id shares no titles, skipped")
            }
        }
            ?.take(MATCHES_TRIED)
            ?.firstNotNullOfOrNull { (_, page) -> ogImage(page) }
    }

    private const val MATCHES_TRIED = 2

    private fun String.matchKey(): String = AppleCatalogue.matchKey(this)

    /** The page's `og:image`, read off its head and the download dropped as soon as it's found. */
    private fun ogImage(pageUrl: String): String? =
        client.newCall(Request.Builder().url(pageUrl).header("User-Agent", USER_AGENT).build()).execute().use { response ->
            if (!response.isSuccessful) return null
            val source = response.body?.source() ?: return null
            val buffer = Buffer()
            val head = StringBuilder()
            while (head.length < HEAD_LIMIT && source.read(buffer, 8_192) != -1L) {
                head.append(buffer.readUtf8())
                OG_IMAGE.find(head)?.let { return it.groupValues[1].takeIf(::isArtistPhoto) }
                if ("</head>" in head) return null
            }
            null
        }

    /**
     * A portrait rather than a stand-in. Apple's artist photos live under
     * `Features…` or `AMCArtistImages…`, and a label's press photograph is a
     * `pr_source` among the covers; an artist it has no photo of gets the
     * cover of one of their records instead (`Music…`), which on a card billed
     * "Featuring" reads as a film poster, not a person — so that counts as no
     * photo.
     */
    private fun isArtistPhoto(url: String): Boolean {
        val bucket = url.substringAfter("mzstatic.com/image/thumb/", "").substringBefore('/')
        return bucket.startsWith("Features") || bucket.startsWith("AMCArtistImages") ||
            "/pr_source." in url
    }

    private fun JsonObject.string(name: String): String? = this[name]?.jsonPrimitive?.content
}
