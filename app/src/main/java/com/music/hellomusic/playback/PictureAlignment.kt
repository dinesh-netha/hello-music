package com.music.hellomusic.playback

import android.content.Context
import android.net.Uri
import com.music.hellomusic.data.model.Song
import com.music.hellomusic.playback.smart.AutomixAnalysisSource
import com.music.hellomusic.playback.smart.VersionAudioAligner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * How much later [song] starts inside [video], for a video YouTube did not
 * pair with it itself. Only asked once the listener has turned the video on:
 * it reads the opening of the video's sound. Null when it can't be told.
 */
internal suspend fun measurePictureOffsetMs(context: Context, song: Song, video: Song): Long? {
    VersionAudioAligner.getCachedOffsetMs(song.videoId, video.videoId)?.let { return it }
    return withContext(Dispatchers.IO) {
        coroutineScope {
            listOf(song, video).map { cut ->
                async {
                    cut.localUri != null ||
                        AudioCache.awaitAnalysisHead(Uri.parse(AutomixAnalysisSource.opusUri(cut.videoId)), HEAD_TIMEOUT_MS)
                }
            }.forEach { it.await() }
        }
        withTimeoutOrNull(MEASURE_TIMEOUT_MS) { VersionAudioAligner.findOffsetMs(context, song, video) }
    }
}

// As long as the version switch allows itself: a slow phone's late answer still
// lines the picture up, and nothing waits on it.
private const val HEAD_TIMEOUT_MS = 20_000L
private const val MEASURE_TIMEOUT_MS = 30_000L
