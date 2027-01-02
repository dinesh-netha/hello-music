package com.music.hellomusic.ui.tv

import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.music.hellomusic.playback.ACTION_CLEAR_BOUNDED_CONTEXT
import com.music.hellomusic.playback.ACTION_TOGGLE_AUTOPLAY
import com.music.hellomusic.playback.ACTION_TOGGLE_SHUFFLE

/**
 * A player that keeps a queue, a playhead and a clock but makes no sound. It sits
 * behind a real media session, so the screens talk to it exactly as they talk to
 * the playback service: through a MediaController.
 */
internal class TestPlayer : SimpleBasePlayer(Looper.getMainLooper()) {
    private var items = listOf<MediaItem>()
    private var index = 0
    private var ready = false
    private var playing = false
    private var repeat = REPEAT_MODE_OFF
    private var anchorMs = 0L
    private var anchoredAt = 0L

    /** Every queue it was told to start. */
    var starts = 0
        private set

    /** The tests turn this clock, so a screenshot is the same every time. */
    private val nowMs get() = SystemClock.elapsedRealtime()

    private fun positionMs() = anchorMs + if (playing && ready) nowMs - anchoredAt else 0L
    private fun anchor(at: Long) {
        anchorMs = at
        anchoredAt = nowMs
    }

    override fun getState(): State = State.Builder()
        .setAvailableCommands(Player.Commands.Builder().addAllCommands().build())
        .setPlaybackState(if (items.isEmpty()) STATE_IDLE else if (ready) STATE_READY else STATE_IDLE)
        .setPlayWhenReady(playing, PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        .setRepeatMode(repeat)
        .setPlaylist(
            items.mapIndexed { i, item ->
                MediaItemData.Builder("${item.mediaId}#$i@${System.identityHashCode(item)}")
                    .setMediaItem(item)
                    .setMediaMetadata(item.mediaMetadata)
                    .setIsSeekable(true)
                    .setDurationUs(DURATION_MS * 1000)
                    .build()
            },
        )
        .setCurrentMediaItemIndex(if (items.isEmpty()) C.INDEX_UNSET else index)
        .setContentPositionMs { positionMs() }
        .build()

    private fun done(): ListenableFuture<*> = Futures.immediateVoidFuture()

    override fun handleSetMediaItems(mediaItems: List<MediaItem>, startIndex: Int, startPositionMs: Long): ListenableFuture<*> {
        starts++
        items = mediaItems.toList()
        index = startIndex.coerceAtLeast(0)
        anchor(startPositionMs.takeIf { it != C.TIME_UNSET } ?: 0L)
        return done()
    }

    override fun handleAddMediaItems(at: Int, mediaItems: List<MediaItem>): ListenableFuture<*> {
        items = items.toMutableList().apply { addAll(at.coerceAtMost(size), mediaItems) }
        return done()
    }

    override fun handleRemoveMediaItems(fromIndex: Int, toIndex: Int): ListenableFuture<*> {
        items = items.filterIndexed { i, _ -> i !in fromIndex until toIndex }
        index = index.coerceIn(0, (items.size - 1).coerceAtLeast(0))
        return done()
    }

    override fun handlePrepare(): ListenableFuture<*> { ready = true; return done() }
    override fun handleStop(): ListenableFuture<*> { ready = false; return done() }
    override fun handleRelease(): ListenableFuture<*> = done()
    override fun handleSetRepeatMode(repeatMode: Int): ListenableFuture<*> { repeat = repeatMode; return done() }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        anchor(positionMs())
        playing = playWhenReady
        return done()
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        if (mediaItemIndex != C.INDEX_UNSET) index = mediaItemIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))
        anchor(positionMs.takeIf { it != C.TIME_UNSET } ?: 0L)
        return done()
    }

    companion object {
        const val DURATION_MS = 214_000L
    }
}

/** Accepts the playback service's own commands and records them. */
internal class TestSessionCallback : MediaSession.Callback {
    val commands = mutableListOf<String>()

    override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult =
        MediaSession.ConnectionResult.AcceptedResultBuilder(session)
            .setAvailableSessionCommands(
                MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                    .add(SessionCommand(ACTION_CLEAR_BOUNDED_CONTEXT, Bundle.EMPTY))
                    .add(SessionCommand(ACTION_TOGGLE_SHUFFLE, Bundle.EMPTY))
                    .add(SessionCommand(ACTION_TOGGLE_AUTOPLAY, Bundle.EMPTY))
                    .build(),
            )
            .setCustomLayout(emptyList<CommandButton>())
            .build()

    override fun onCustomCommand(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        customCommand: SessionCommand,
        args: Bundle,
    ): ListenableFuture<SessionResult> {
        commands += customCommand.customAction
        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
    }

    override fun onAddMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>,
    ): ListenableFuture<MutableList<MediaItem>> = Futures.immediateFuture(mediaItems)
}
