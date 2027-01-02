package com.music.hellomusic.data.canvas

import android.content.Context
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import com.music.hellomusic.data.AppleArtistPhotos
import com.music.hellomusic.data.DebugLog as Log
import com.music.hellomusic.data.model.ARTIST_PHOTO_PX
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Whose picture tops an artist's page: Apple Music's at [url], or, with none there, their own profile picture. */
data class ArtistPoster(val url: String?)

/**
 * Apple Music's photograph of each artist whose page has been opened, found by
 * name and taken only when both catalogues share a title: see
 * [AppleArtistPhotos.posterFor].
 *
 * Answers are kept on disk by YouTube channel, so only the first opening of a
 * page ever waits for one. An old one is still shown, and asked again behind
 * the page for the next time.
 */
object ArtistPosters {

    private const val TAG = "ArtistPosters"
    private const val FILE_NAME = "artist_posters.txt"
    private const val MAX_ARTISTS = 1_000
    private const val FRESH_MS = 14L * 86_400_000L

    private class Entry(val at: Long, val url: String)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writing = Mutex()
    private val known = LinkedHashMap<String, Entry>()
    private var file: File? = null
    private var context: Context? = null

    fun init(context: Context) {
        if (file != null) return
        val target = File(context.filesDir, FILE_NAME)
        file = target
        this.context = context.applicationContext
        scope.launch {
            val lines = runCatching { target.takeIf { it.exists() }?.readLines() }.getOrNull().orEmpty()
            synchronized(known) {
                lines.forEach { line ->
                    val (id, at, url) = line.split('\t').takeIf { it.size == 3 } ?: return@forEach
                    known.putIfAbsent(id, Entry(at.toLongOrNull() ?: 0L, url))
                }
            }
        }
    }

    /** Artists who keep their own profile picture, by the listener's choice, whatever Apple Music has. */
    private val OWN_PICTURE = setOf(
        "UCPC0L1d253x-KuMNwa05TpA", // Taylor Swift
    )

    /** What is known for [browseId] without asking, or null before it was ever asked. */
    fun cached(browseId: String): ArtistPoster? =
        if (browseId in OWN_PICTURE) ArtistPoster(null)
        else synchronized(known) { known[browseId] }?.let { ArtistPoster(it.url.ifEmpty { null }) }

    fun isStale(browseId: String): Boolean {
        if (browseId in OWN_PICTURE) return false
        val entry = synchronized(known) { known[browseId] } ?: return true
        return System.currentTimeMillis() - entry.at > FRESH_MS
    }

    /** Asks for [browseId]'s, billed as [name]. Null when no answer could be had, which is not remembered. */
    suspend fun find(browseId: String, name: String, catalogue: suspend () -> Collection<String>): ArtistPoster? {
        val url = AppleArtistPhotos.posterFor(name, ARTIST_PHOTO_PX, ::fetchAhead, catalogue) ?: return null
        Log.d(TAG, "$name: ${url.ifEmpty { "none, profile picture" }}")
        keep(browseId, url)
        scope.launch { save() }
        return ArtistPoster(url.ifEmpty { null })
    }

    /** Settles [browseId]'s answer: Apple Music's [url], or "" for their own profile picture. */
    internal fun keep(browseId: String, url: String) = synchronized(known) {
        known.remove(browseId)
        known[browseId] = Entry(System.currentTimeMillis(), url)
        while (known.size > MAX_ARTISTS) known.remove(known.keys.first())
    }

    /** Pictures on their way to the disk cache before anybody has asked to see them. */
    private val ahead = ConcurrentHashMap<String, Job>()

    private fun fetchAhead(url: String) {
        val app = context ?: return
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val request = ImageRequest.Builder(app).data(url).size(64)
                    .memoryCachePolicy(CachePolicy.DISABLED).build()
                SingletonImageLoader.get(app).execute(request)
            } finally {
                ahead.remove(url)
            }
        }
        if (ahead.putIfAbsent(url, job) == null) job.start() else job.cancel()
    }

    /** Waits for [url] if it is already on its way, rather than have it fetched twice. */
    suspend fun awaitFetch(url: String) {
        ahead[url]?.join()
    }

    private suspend fun save() = writing.withLock {
        val target = file ?: return@withLock
        val text = synchronized(known) { known.entries.joinToString("\n") { "${it.key}\t${it.value.at}\t${it.value.url}" } }
        runCatching { target.writeText(text) }.onFailure { Log.w(TAG, "Could not write $FILE_NAME: ${it.message}") }
        Unit
    }
}
