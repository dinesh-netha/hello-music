package com.music.hellomusic.data.jiosaavn

import android.util.Base64
import com.music.hellomusic.data.TrackLog
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

@Serializable
data class RawArtistMapItem(
    val id: String = "",
    val name: String = "",
)

@Serializable
data class RawArtistMap(
    @SerialName("primary_artists") val primaryArtists: List<RawArtistMapItem> = emptyList(),
)

@Serializable
data class RawMoreInfo(
    val album_id: String = "",
    val album: String = "",
    @SerialName("encrypted_media_url") val encryptedMediaUrl: String = "",
    val duration: String = "",
    /**
     * Whether a 320kbps rendition exists, as `"true"`/`"false"`.
     *
     * The catalogue states this per track and it is frequently false. Asking
     * the CDN for `_320` anyway does not produce one.
     */
    @SerialName("320kbps") val has320: String = "",
    val artistMap: RawArtistMap = RawArtistMap(),
) {
    val supports320: Boolean get() = has320.equals("true", ignoreCase = true)
}

/** A decoded CDN URL and the bitrate it will really deliver. */
data class SaavnStream(val url: String, val kbps: Int?)

/**
 * Select the highest JioSaavn CDN rendition without losing URL parameters.
 *
 * The encrypted URL normally names the 96 kbps file and the catalogue states
 * whether the parallel 320 kbps object exists. CDN URLs are not guaranteed to
 * end at `.mp4`: cache-busting or access query parameters may follow it. The
 * old end-anchored match missed those URLs, left `_96.mp4` in place, and still
 * reported 320 upstream. Playback and Downloads consequently displayed 320
 * while both fetched the 96 kbps object.
 */
internal fun selectBestSaavnStream(decryptedUrl: String, supports320: Boolean): SaavnStream? {
    if (decryptedUrl.isBlank()) return null
    val rendition = Regex(
        "_(48|96|160|320)\\.(mp4|aac|mp3)(?=[?#]|$)",
        RegexOption.IGNORE_CASE,
    ).find(decryptedUrl)
        // An unrecognised URL must not be labelled 320 merely because the
        // catalogue says that rendition exists; no rewrite was actually made.
        ?: return SaavnStream(decryptedUrl, null)

    val offered = rendition.groupValues[1].toInt()
    if (!supports320) return SaavnStream(decryptedUrl, offered)

    val extension = rendition.groupValues[2]
    return SaavnStream(
        decryptedUrl.replaceRange(rendition.range, "_320.$extension"),
        320,
    )
}

@Serializable
data class RawSongItem(
    val id: String = "",
    val title: String = "",
    val image: String = "",
    /** JioSaavn sends this as the string `"1"` or `"0"`. */
    @SerialName("explicit_content") val explicitContent: String = "",
    @SerialName("more_info") val moreInfo: RawMoreInfo = RawMoreInfo()
) {
    val isExplicit: Boolean
        get() = explicitContent == "1" || explicitContent.equals("true", ignoreCase = true)
}

@Serializable
data class RawSearchResponse(
    val results: List<RawSongItem> = emptyList()
)

@Serializable
data class RawSongsResponse(
    val songs: List<RawSongItem> = emptyList()
)

/**
 * Put uncensored catalogue rows ahead of their clean duplicates.
 *
 * Top-level so the pure ordering rule remains unit-testable without
 * initialising Android's Base64-backed service singleton on the JVM.
 */
internal fun prioritizeExplicit(songs: List<RawSongItem>): List<RawSongItem> =
    songs.sortedByDescending { it.isExplicit }

@Serializable
data class RawAlbumItem(
    val id: String = "",
    val title: String = "",
)

@Serializable
data class RawAlbumSearchResponse(
    val results: List<RawAlbumItem> = emptyList()
)

@Serializable
data class RawAlbumDetails(
    val list: List<RawSongItem> = emptyList()
)

/** JioSaavn writes `&quot;` and friends into its titles and credits. */
internal fun decodeSaavnText(text: String): String =
    if ('&' !in text) text
    else text.replace("&quot;", "\"").replace("&#039;", "'").replace("&#39;", "'")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")

private val SAAVN_BRACKETS = Regex("[(\\[].*?[)\\]]")
private val SAAVN_SPLIT = Regex("[^\\p{L}\\p{M}\\p{N}]+")

internal fun saavnWords(text: String): List<String> =
    decodeSaavnText(text).lowercase().replace(SAAVN_BRACKETS, " ").split(SAAVN_SPLIT).filter { it.isNotBlank() }

/**
 * Puts the songs of several albums in the order a song search for [query] would
 * have: those whose whole title was asked for first, longest title first, then
 * the rest as listed. Ordering only; which one is the right recording is the
 * caller's question.
 */
internal fun orderAlbumSongs(songs: List<RawSongItem>, query: String): List<RawSongItem> {
    val asked = saavnWords(query).toSet()
    return songs.distinctBy { it.id }.sortedByDescending { song ->
        // "Hukum - Tamil": the language is the listing's, not the song's.
        val words = saavnWords(song.title.substringBefore(" - "))
        if (words.isNotEmpty() && asked.containsAll(words)) words.size else 0
    }
}

/** Albums named exactly [album] first, then the order they were found in. */
internal fun orderAlbums(found: List<RawAlbumItem>, album: String?): List<RawAlbumItem> {
    val wanted = album?.let(::saavnWords).orEmpty()
    val distinct = found.filter { it.id.isNotBlank() }.distinctBy { it.id }
    if (wanted.isEmpty()) return distinct
    return distinct.sortedByDescending { saavnWords(it.title.substringBefore(" - ")) == wanted }
}

object JioSaavnService {
    private const val TAG = "HelloMusic"
    
    // https://www.jiosaavn.com/api.php
    private val BASE_URL = String(Base64.decode("aHR0cHM6Ly93d3cuamlvc2Fhdm4uY29tL2FwaS5waHA=", Base64.DEFAULT), Charsets.UTF_8)

    private val json = Json {
        isLenient = true
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    // Note: Hello Music uses OkHttp engine for ktor
    private val client by lazy {
        HttpClient(OkHttp) {
            install(ContentNegotiation) { json(json) }
            install(HttpTimeout) {
                requestTimeoutMillis = 6_000
                connectTimeoutMillis = 4_000
                socketTimeoutMillis = 6_000
            }
            defaultRequest {
                url(BASE_URL)
                headers.append(HttpHeaders.Accept, "application/json")
                headers.append(HttpHeaders.UserAgent, "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36")
                headers.append("X-Forwarded-For", "49.36.0.1")
                headers.append("X-Real-IP", "49.36.0.1")
                headers.append("Accept-Language", "en-IN,en;q=0.9")
                headers.append(HttpHeaders.Cookie, "explicit_content=1")
            }
            expectSuccess = false
        }
    }

    private fun decryptUrl(encryptedUrl: String): String {
        if (encryptedUrl.isBlank()) return ""
        return try {
            val key = "38346591" // DES 8-byte key
            val secretKey = SecretKeySpec(key.toByteArray(Charsets.UTF_8), "DES")
            val cipher = Cipher.getInstance("DES/ECB/PKCS5Padding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey)
            val decodedBytes = Base64.decode(encryptedUrl, Base64.DEFAULT)
            val decryptedBytes = cipher.doFinal(decodedBytes)
            String(decryptedBytes, Charsets.UTF_8).trim()
        } catch (e: Exception) {
            TrackLog.e(TAG, "JioSaavn URL decryption failed", e)
            ""
        }
    }

    /**
     * The best CDN URL this track really has, and the bitrate it will deliver.
     *
     * The rewrite to `_320` is conditional on [RawMoreInfo.supports320] rather
     * than applied to everything. Rewriting unconditionally is not an upgrade —
     * the CDN has no 320 rendition to serve for a track that hasn't got one —
     * and the old code did it anyway *and* then reported a flat 320 upstream.
     * A 96kbps stream advertised as 320 clears
     * [SourceResolver.worthSwapping][com.music.hellomusic.data.sources.SourceResolver]
     * against YouTube's 160kbps Opus, so the listener was swapped down to a
     * third of the bitrate on a line that claimed twice YouTube's.
     */
    private fun bestStream(encryptedUrl: String, supports320: Boolean): SaavnStream? {
        val decryptedUrl = decryptUrl(encryptedUrl)
        return selectBestSaavnStream(decryptedUrl, supports320)
    }

    /**
     * Songs matching [query], from the song search or, when that has nothing,
     * out of the albums that match.
     *
     * The song search has been seen to answer every query with an empty list
     * while the album search and the albums themselves went on working
     * (2026-12-31), which read as JioSaavn holding no song at all.
     *
     * @param album the release the song is on, where the caller knows it. A film
     *   song's album rarely carries the song's name, so it is asked for as well.
     */
    suspend fun searchSongs(query: String, album: String? = null): List<RawSongItem> =
        directSongs(query).ifEmpty { songsFromAlbums(query, album) }

    private suspend fun songsFromAlbums(query: String, album: String?): List<RawSongItem> = coroutineScope {
        val albumQuery = album?.let(::saavnWords)?.joinToString(" ")?.takeIf { it.isNotBlank() }
        val found = listOfNotNull(albumQuery, query).distinct()
            .map { async { albumsFor(it) } }
            .awaitAll()
        // Alternated, so neither search's list pushes the other's best out.
        val mixed = (0 until ALBUM_RESULTS).flatMap { i -> found.mapNotNull { it.getOrNull(i) } }
        val songs = orderAlbums(mixed, album).take(ALBUMS_OPENED)
            .map { async { albumSongs(it.id) } }
            .awaitAll()
            .flatten()
        TrackLog.d(TAG, "Saavn song search was empty; ${songs.size} songs found through albums")
        orderAlbumSongs(songs, query)
    }

    private suspend fun albumsFor(query: String): List<RawAlbumItem> = guarded("album search") {
        val response = client.get("") {
            parameter("__call", "search.getAlbumResults")
            parameter("_format", "json")
            parameter("_marker", "0")
            parameter("api_version", "4")
            parameter("ctx", "web6dot0")
            parameter("q", query)
            parameter("p", "1")
            parameter("n", ALBUM_RESULTS.toString())
        }
        if (response.status != HttpStatusCode.OK) return@guarded emptyList()
        json.decodeFromString<RawAlbumSearchResponse>(response.bodyAsText()).results
    }

    /** Albums already opened: a queue playing one album asks for it once a song. */
    private val openedAlbums = java.util.Collections.synchronizedMap(
        object : LinkedHashMap<String, List<RawSongItem>>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<RawSongItem>>?) =
                size > ALBUMS_KEPT
        },
    )

    private suspend fun albumSongs(albumId: String): List<RawSongItem> {
        openedAlbums[albumId]?.let { return it }
        val songs = guarded("album $albumId") {
            val response = client.get("") {
                parameter("__call", "content.getAlbumDetails")
                parameter("_format", "json")
                parameter("_marker", "0")
                parameter("api_version", "4")
                parameter("ctx", "web6dot0")
                parameter("albumid", albumId)
            }
            if (response.status != HttpStatusCode.OK) return@guarded emptyList()
            json.decodeFromString<RawAlbumDetails>(response.bodyAsText()).list
        }
        if (songs.isNotEmpty()) openedAlbums[albumId] = songs
        return songs
    }

    private suspend fun <T> guarded(what: String, block: suspend () -> List<T>): List<T> = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        TrackLog.w(TAG, "Saavn $what error: ${e.message}")
        emptyList()
    }

    private const val ALBUM_RESULTS = 10
    private const val ALBUMS_OPENED = 5
    private const val ALBUMS_KEPT = 40

    private suspend fun directSongs(query: String): List<RawSongItem> = runCatching {
        val response = client.get("") {
            parameter("__call", "search.getResults")
            parameter("_format", "json")
            parameter("_marker", "0")
            parameter("api_version", "4")
            parameter("ctx", "android")
            parameter("q", query)
            parameter("p", "1")
            parameter("n", "10")
        }

        if (response.status != HttpStatusCode.OK) {
            TrackLog.w(TAG, "Saavn search failed: HTTP ${response.status.value}")
            return@runCatching emptyList()
        }

        val body = json.decodeFromString<RawSearchResponse>(response.bodyAsText())
        body.results
    }.getOrElse {
        if (it is CancellationException) throw it
        TrackLog.w(TAG, "Saavn search error: ${it.message}")
        emptyList()
    }

    suspend fun getStreamUrl(saavnSongId: String): SaavnStream? {
        val result = runCatching {
            val response = client.get("") {
                parameter("__call", "song.getDetails")
                parameter("_format", "json")
                parameter("_marker", "0")
                parameter("api_version", "4")
                parameter("ctx", "android")
                parameter("pids", saavnSongId)
            }

            if (response.status != HttpStatusCode.OK) {
                TrackLog.w(TAG, "Saavn getDetails failed: HTTP ${response.status.value}")
                return@runCatching null
            }

            // `song.getDetails` does not answer with the `{"songs":[…]}`
            // envelope `search.getResults` uses. It answers with a map keyed by
            // the id that was asked for — `{"5xceLLNe":{…}}` — so decoding it
            // as [RawSongsResponse] found no `songs` key, produced an empty
            // list under `ignoreUnknownKeys`, and returned null without an
            // error or an exception to explain itself. Both shapes are read
            // here so neither endpoint changing its mind breaks the other.
            val root = json.parseToJsonElement(response.bodyAsText()) as? JsonObject
                ?: return@runCatching null
            val songElement = (root["songs"] as? JsonArray)?.firstOrNull()
                ?: root.values.firstOrNull { it is JsonObject }
                ?: run {
                    TrackLog.w(TAG, "Saavn getDetails held no song for $saavnSongId")
                    return@runCatching null
                }
            val rawSong = json.decodeFromJsonElement(RawSongItem.serializer(), songElement)

            bestStream(rawSong.moreInfo.encryptedMediaUrl, rawSong.moreInfo.supports320)
        }
        return result.onFailure { TrackLog.w(TAG, "Saavn getDetails error: ${it.message}") }.getOrNull()
    }
}
