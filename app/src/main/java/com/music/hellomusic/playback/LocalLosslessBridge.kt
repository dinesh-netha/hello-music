package com.music.hellomusic.playback

import android.content.Context
import android.database.ContentObserver
import android.provider.MediaStore
import androidx.core.net.toUri
import com.music.hellomusic.data.LocalMediaRepository
import com.music.hellomusic.data.listentogether.ListenTogether
import com.music.hellomusic.data.model.Song
import com.music.hellomusic.data.settings.AppSettings
import com.music.hellomusic.playback.cast.CastController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch

/** The phone's files stay on the phone. Only the playback URI changes, never the catalogue id. */
internal object LocalLosslessBridge {
    private val count = MutableStateFlow<Int?>(null)
    val indexedFiles = count.asStateFlow()

    @Volatile private var index: LocalFlacIndex? = null

    fun match(song: Song): String? {
        val files = index ?: return null
        if (!AppSettings.localLosslessBridge.value || ListenTogether.state.value.inParty ||
            CastController.state.value.casting
        ) return null
        return files.match(song, AppSettings.effectiveAudioQuality)
    }

    /** Called once per app process. No observer or file access until the user opts in. */
    fun install(context: Context) {
        val app = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            combine(
                AppSettings.localLosslessBridge,
                AppSettings.localMusicFolderUri,
                AppSettings.filterNonMusicAudio,
            ) { enabled, _, _ -> enabled }.collectLatest { enabled ->
                index = null
                count.value = null
                if (!enabled || !LocalMediaRepository.hasStoragePermission(app)) return@collectLatest
                val known = mutableMapOf<Pair<String, Long>, FlacInfo>()
                changes(app).collect { initial ->
                    if (!initial) delay(500) // Coalesce the notifications from a batch import.
                    val files = LocalMediaRepository.localFlacFiles(app)
                    val refreshed = mutableMapOf<Pair<String, Long>, FlacInfo>()
                    val entries = files.mapNotNull { file ->
                        currentCoroutineContext().ensureActive()
                        val uri = file.localUri ?: return@mapNotNull null
                        val key = file.localDateModifiedSeconds?.let { uri to it }
                        val info = key?.let(known::get) ?: readInfo(app, uri) ?: return@mapNotNull null
                        if (key != null) refreshed[key] = info
                        LocalFlacIndex.Entry(file, info)
                    }
                    currentCoroutineContext().ensureActive()
                    known.clear()
                    known.putAll(refreshed)
                    index = LocalFlacIndex(entries)
                    count.value = entries.size
                }
            }
        }
    }

    private fun changes(context: Context) = callbackFlow {
        val observer = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean) { trySend(false) }
        }
        val resolver = context.contentResolver
        try {
            resolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, observer)
        } catch (_: SecurityException) {
            close()
            return@callbackFlow
        }
        trySend(true)
        awaitClose { resolver.unregisterContentObserver(observer) }
    }.conflate()

    private fun readInfo(context: Context, uri: String): FlacInfo? = try {
        context.contentResolver.openInputStream(uri.toUri())?.use { FlacInfo.read(it) }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        // A removed, unreadable or truncated file cannot take down catalogue playback.
        null
    }
}
