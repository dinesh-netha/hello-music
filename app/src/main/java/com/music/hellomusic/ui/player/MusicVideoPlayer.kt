package com.music.hellomusic.ui.player

import android.content.Context
import android.view.TextureView
import android.view.ViewGroup
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.metrolist.innertubex.extraction.StreamResolveException
import com.music.hellomusic.data.Http
import com.music.hellomusic.data.TrackLog
import com.music.hellomusic.data.YtMusicRepository
import com.music.hellomusic.data.innertube.InnerTubeXResolver
import com.music.hellomusic.data.model.Song
import com.music.hellomusic.data.settings.AppSettings
import com.music.hellomusic.playback.AudioFirst
import com.music.hellomusic.playback.smart.VersionAudioAligner
import com.music.hellomusic.playback.playingEntry
import com.music.hellomusic.playback.pictureTarget
import com.music.hellomusic.playback.measurePictureOffsetMs
import com.music.hellomusic.playback.VideoDeck
import com.music.hellomusic.playback.PictureTarget
import com.music.hellomusic.playback.AvSyncTimelineStore
import com.music.hellomusic.playback.ChunkedDataSource
import com.music.hellomusic.playback.MusicOnlyPlayback
import com.music.hellomusic.playback.toSong
import com.music.hellomusic.ui.rememberIsForeground
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A music video's picture, the way the web player's videoDeck plays one: a
 * second ExoPlayer, video only and silent, held to the main player's clock.
 *
 * The audio is untouched — it stays in [com.music.hellomusic.playback.PlaybackService]
 * with everything that runs on it (the cache, the EQ, crossfade, Listen
 * Together) — and stays the clock. The picture follows it: its rate nudged a
 * few percent for small drift, a seek for a large one. It streams only while a
 * surface wants it, so a music video playing with the screen off or the player
 * shut costs no more data than the song.
 *
 * Surfaces take turns holding the one decoder, the last one mounted in front —
 * the full player over the mini player, the landscape player over either — as
 * only one of them is ever on screen at a time.
 */
@OptIn(UnstableApi::class)
object MusicVideoEngine {

    private const val TAG = "MusicVideo"

    /** Past this the picture jumps to the audio; under it, its rate is nudged. */
    private const val SEEK_DRIFT_MS = 450L
    private const val IGNORE_DRIFT_MS = 25L
    private const val SYNC_EVERY_MS = 250L

    /** No second seek inside this, while the first is still landing. */
    private const val SEEK_COOLDOWN_MS = 1_500L

    /** How long the picture outlives its last surface: a rotation, a sheet reopened. */
    private const val RELEASE_GRACE_MS = 4_000L

    /** Bounded ranges, for the same reason as the audio — see [ChunkedDataSource]. */
    private const val CHUNK_BYTES = 1L * 1024 * 1024

    /** A googlevideo URL lives about six hours; a resolved stream is reused well inside that. */
    private const val STREAM_TTL_MS = 60 * 60 * 1000L

    private val scope = MainScope()

    private var controller: Player? = null

    /** The one decoder, there only while a video is on: audio mode has none at all. */
    private val deck = VideoDeck<ExoPlayer> {
        it.removeListener(playerListener)
        it.release()
    }
    private val player: ExoPlayer? get() = deck.player
    private var appContext: Context? = null

    /** What the listener chose for the playing track, which starts as audio. */
    private val audioFirst = AudioFirst()
    private class Surface(val view: TextureView, val priority: Int)

    private val surfaces = ArrayList<Surface>()

    /** The surface in front: the highest priority, the latest of equals. */
    private fun top(): TextureView? = surfaces.lastOrNull { s -> surfaces.none { it.priority > s.priority } }?.view

    /** The playing song's track videoId and the actual YouTube media videoId loaded into [player]. */
    private var activeTrackId: String? = null
    private var loadedId: String? = null
    private var loadJob: Job? = null
    private var discoveryJob: Job? = null
    private var syncJob: Job? = null
    private var measureJob: Job? = null
    private var releaseJob: Job? = null
    private var lastSeekAt = 0L
    private var seekStartedAt = 0L

    /** How far ahead of the audio a seek is aimed: what the last one took to land. */
    private var seekLeadMs = 250L

    /** Resolved streams by video: the stream, the height it was asked at, and when. */
    private val streams = LinkedHashMap<String, Triple<InnerTubeXResolver.VideoStream, Int, Long>>()

    /**
     * Tracks with no picture to show, so a track change back to one doesn't ask
     * again — until the session changes, which can open an age gate.
     */
    private val noPicture = HashSet<String>()

    /** Videos the age gate stopped, asked as age-restricted from the start. */
    private val ageGated = HashSet<String>()

    /** Clients whose picture googlevideo refused mid-playback, by video. */
    private val refused = HashMap<String, MutableSet<String>>()

    /** The client that minted the loaded picture, for [refused]. */
    private var loadedProfile: String? = null

    init {
        // Signing in is what opens an age gate, so every "no picture" verdict
        // and every URL minted for the old session is owed a fresh ask.
        scope.launch {
            InnerTubeXResolver.sessionGeneration.drop(1).collect {
                noPicture.clear()
                streams.clear()
                refused.clear()
                refresh()
            }
        }
    }

    private val _officialVideo = MutableStateFlow(OfficialVideoUiState())

    /** Strictly verified official music video discovery state for the currently playing track. */
    val officialVideo: StateFlow<OfficialVideoUiState> = _officialVideo.asStateFlow()

    /** Persistent per-song A/V timing offset in ms (adjustable in +/- 50 ms steps). */
    val avOffsetMs: StateFlow<Long> get() = AvSyncTimelineStore.activeOffsetMs

    private val _shownVideoId = MutableStateFlow<String?>(null)

    /** The video whose frames are on screen now, once its first one has landed. */
    val shownVideoId: StateFlow<String?> = _shownVideoId.asStateFlow()

    private val _frameOn = MutableStateFlow<TextureView?>(null)

    /** The surface the last frame was drawn to. */
    internal val frameOn: StateFlow<TextureView?> = _frameOn.asStateFlow()

    private val _quality = MutableStateFlow(MusicVideoQualityUi())

    /** The heights the loaded video offers, the held one, and the one on screen. */
    val quality: StateFlow<MusicVideoQualityUi> = _quality.asStateFlow()

    private var prefs: android.content.SharedPreferences? = null

    /** What the loaded stream was asked for, so a failed high one can step down once. */
    private var loadedCap = 0

    /** Videos whose held height wouldn't decode here, played at [AUTO_HEIGHT] instead. */
    private val stepDown = HashSet<String>()

    private val _playing = MutableStateFlow(false)

    /** Whether the audio the picture follows is playing — what keeps the screen awake. */
    val playing: StateFlow<Boolean> = _playing.asStateFlow()

    private val _aspect = MutableStateFlow(16f / 9f)

    /** The picture's width over its height. */
    val aspect: StateFlow<Float> = _aspect.asStateFlow()

    private val controllerListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = syncTrack(reason)
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _playing.value = isPlaying
            sync()
        }
        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) = sync()
        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            // A seek on the audio: follow it at once rather than on the next tick.
            lastSeekAt = 0L
            sync()
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onRenderedFirstFrame() {
            _frameOn.value = top()
            _shownVideoId.value = activeTrackId ?: loadedId
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            val width = videoSize.width * videoSize.pixelWidthHeightRatio
            if (width > 0f && videoSize.height > 0) {
                _aspect.value = width / videoSize.height
                _quality.value = _quality.value.copy(activeHeight = videoSize.height)
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY && seekStartedAt > 0L) {
                val took = System.currentTimeMillis() - seekStartedAt
                seekLeadMs = ((seekLeadMs + took) / 2).coerceIn(0L, 1_500L)
                seekStartedAt = 0L
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val id = loadedId ?: return
            val trackId = activeTrackId ?: id
            TrackLog.w(TAG, "video: playback failed at ${loadedCap}p (${error.errorCodeName})", about = id)
            streams.remove(id)
            // googlevideo turned this client's URL away: the next client in
            // InnerTubeX's catalog gets a turn, as the audio's probe does.
            val profile = loadedProfile
            if (profile != null && isRefusal(error)) {
                val skip = refused.getOrPut(id) { HashSet() }
                if (skip.add(profile) && skip.size <= MAX_REFUSED_CLIENTS) {
                    TrackLog.w(TAG, "video: $profile refused; asking the next client", about = id)
                    InnerTubeXResolver.onVideoRefused()
                    load(trackId, id)
                    return
                }
            }
            // Above 1080p YouTube serves VP9 and AV1, which not every phone
            // decodes: one more try on the H.264 ladder before giving up.
            if (loadedCap > AUTO_HEIGHT && stepDown.add(id)) {
                load(trackId, id)
                return
            }
            markUnavailable(trackId, id)
            unload()
        }
    }

    /** The app's MediaController, whose position the picture follows. Main thread. */
    fun attach(controller: Player?) {
        if (this.controller === controller) return
        this.controller?.removeListener(controllerListener)
        this.controller = controller
        controller?.addListener(controllerListener)
        _playing.value = controller?.isPlaying == true
        // Not a track change: a screen rebuilt mid-song finds the choice as it left it.
        if (controller != null) syncTrack(Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) else refresh()
    }

    /** Switches between Album Artwork mode and verified Official Music Video mode for the playing song. */
    fun setVideoMode(enabled: Boolean) {
        val song = controller?.currentMediaItem?.toSong() ?: return
        val current = _officialVideo.value.takeIf { it.trackVideoId == song.videoId } ?: return
        when {
            !enabled -> {
                backToArtwork()
                refresh()
                // A video upload swapped in by hand goes back to being its song.
                if (song.isVideo) MusicOnlyPlayback.letGo(song.videoId)
            }
            current.availability == OfficialVideoAvailability.UNAVAILABLE -> Unit
            current.availability == OfficialVideoAvailability.AVAILABLE && current.mediaVideoId != null -> {
                audioFirst.choose(video = true)
                _officialVideo.value = current.copy(videoModeEnabled = true, videoRequested = false)
                refresh()
            }
            else -> {
                _officialVideo.value = current.copy(videoRequested = true)
                lookForVideo(song)
            }
        }
    }

    /** Looks for the playing song's video, once one is asked for. The audio never waits for it. */
    private fun lookForVideo(song: Song) {
        val current = _officialVideo.value
        if (current.trackVideoId != song.videoId || current.availability != OfficialVideoAvailability.IDLE) return
        _officialVideo.value = current.copy(availability = OfficialVideoAvailability.DISCOVERING)
        discoveryJob?.cancel()
        // Cancelled by [syncTrack] the moment another track plays.
        discoveryJob = scope.launch {
            val found = try {
                YtMusicRepository.resolveVideo(song)?.videoId?.takeIf { usable(song.videoId, it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                TrackLog.w(TAG, "video: couldn't look for one: ${e.message}", about = song.videoId)
                null
            }
            val state = _officialVideo.value
            if (state.trackVideoId != song.videoId) return@launch
            val show = found != null && state.videoRequested
            if (show) audioFirst.choose(video = true)
            _officialVideo.value = state.copy(
                mediaVideoId = found,
                availability = if (found != null) OfficialVideoAvailability.AVAILABLE else OfficialVideoAvailability.UNAVAILABLE,
                videoModeEnabled = show,
                videoRequested = false,
            )
            refresh()
        }
    }

    private fun usable(trackId: String, videoId: String): Boolean =
        videoId !in noPicture && !AvSyncTimelineStore.isWrongVideo(trackId, videoId)

    /** The video already known for [song], with nothing asked of the network. */
    private fun knownVideo(song: Song): String? = listOfNotNull(
        AvSyncTimelineStore.getPreferredVideoId(song.videoId),
        song.videoId.takeIf { song.isVideo },
        YtMusicRepository.cachedVideoVersion(song.videoId)?.videoId,
    ).firstOrNull { usable(song.videoId, it) }

    private fun backToArtwork() {
        audioFirst.choose(video = false)
        _officialVideo.value = _officialVideo.value.copy(videoModeEnabled = false, videoRequested = false)
    }

    /** [videoId] can't be shown for [trackId]: back to the artwork, with no video on offer. */
    private fun markUnavailable(trackId: String, videoId: String) {
        noPicture += videoId
        if (trackId != videoId) YtMusicRepository.invalidateVideoVersion(trackId)
        if (_officialVideo.value.trackVideoId != trackId) return
        audioFirst.choose(video = false)
        _officialVideo.value = OfficialVideoUiState(
            trackVideoId = trackId,
            availability = OfficialVideoAvailability.UNAVAILABLE,
        )
    }

    /** Clears cached miss / broken mapping for the current song. */
    fun retryDiscovery() {
        val song = controller?.currentMediaItem?.toSong() ?: return
        noPicture.remove(song.videoId)
        YtMusicRepository.invalidateVideoVersion(song.videoId)
        if (_officialVideo.value.availability == OfficialVideoAvailability.UNAVAILABLE) {
            _officialVideo.value = _officialVideo.value.copy(availability = OfficialVideoAvailability.IDLE)
        }
        lookForVideo(song)
    }

    /** Adjusts the current song's persistent A/V timing offset (default +50 ms / -50 ms). */
    fun nudgeAvOffset(deltaMs: Long = AvSyncTimelineStore.STEP_MS) {
        val trackId = activeTrackId ?: controller?.currentMediaItem?.toSong()?.videoId ?: return
        AvSyncTimelineStore.nudgeOffsetMs(trackId, deltaMs)
        lastSeekAt = 0L
        sync()
    }

    /** Resets the current song's persistent A/V timing offset to 0 ms. */
    fun resetAvOffset() {
        val trackId = activeTrackId ?: controller?.currentMediaItem?.toSong()?.videoId ?: return
        AvSyncTimelineStore.setOffsetMs(trackId, 0L)
        lastSeekAt = 0L
        sync()
    }

    /** Reports the currently loaded video as a wrong match and falls back to album artwork. */
    fun reportWrongVideo() {
        val trackId = activeTrackId ?: controller?.currentMediaItem?.toSong()?.videoId ?: return
        val badVideoId = loadedId ?: _officialVideo.value.mediaVideoId ?: trackId
        AvSyncTimelineStore.reportWrongVideo(trackId, badVideoId)
        markUnavailable(trackId, badVideoId)
        unload()
    }

    /** Selects an alternative verified video candidate for the current song and remembers it. */
    fun selectAlternativeVideo(videoId: String) {
        val trackId = activeTrackId ?: controller?.currentMediaItem?.toSong()?.videoId ?: return
        AvSyncTimelineStore.setPreferredVideoId(trackId, videoId)
        noPicture.remove(videoId)
        audioFirst.choose(video = true)
        _officialVideo.value = _officialVideo.value.copy(
            trackVideoId = trackId,
            mediaVideoId = videoId,
            availability = OfficialVideoAvailability.AVAILABLE,
            videoModeEnabled = true,
        )
        load(trackId, videoId)
    }

    /**
     * The playing track may have changed. A new one starts as audio whatever
     * the last one showed, and drops the last one's searches and picture; the
     * same one keeps what the listener chose.
     */
    private fun syncTrack(reason: Int) {
        val item = controller?.currentMediaItem
        val changed = audioFirst.onEntry(item?.playingEntry, reason)
        val song = item?.toSong()
        AvSyncTimelineStore.syncActiveTrack(song?.videoId)
        if (!changed && _officialVideo.value.trackVideoId == song?.videoId) {
            refresh()
            return
        }
        discoveryJob?.cancel()
        if (song == null) {
            _officialVideo.value = OfficialVideoUiState()
            refresh()
            return
        }
        val known = knownVideo(song)
        // The one row that arrives as a video is the one the listener just switched to.
        if (known == song.videoId && MusicOnlyPlayback.showsPicture(song.videoId)) audioFirst.choose(video = true)
        _officialVideo.value = OfficialVideoUiState(
            trackVideoId = song.videoId,
            mediaVideoId = known,
            availability = if (known != null) OfficialVideoAvailability.AVAILABLE else OfficialVideoAvailability.IDLE,
            videoModeEnabled = known != null && audioFirst.videoOn,
            channel = song.artist.takeIf(String::isNotBlank),
        )
        refresh()
    }

    /**
     * Puts the picture on [view] until the returned release is called, unless
     * a surface of higher [priority] holds it — the full player's outranks the
     * mini player's, whichever was mounted last. Main thread.
     */
    internal fun claim(view: TextureView, priority: Int): () -> Unit {
        releaseJob?.cancel()
        surfaces.removeAll { it.view === view }
        surfaces += Surface(view, priority)
        val app = view.context.applicationContext
        appContext = app
        AvSyncTimelineStore.init(app)
        if (prefs == null) {
            prefs = app.getSharedPreferences("music_video", Context.MODE_PRIVATE).also { stored ->
                val held = stored.getInt(KEY_QUALITY, 0).takeIf { it > 0 }
                _quality.value = _quality.value.copy(held = held)
            }
        }
        if (top() === view) {
            _frameOn.value = null
            player?.setVideoTextureView(view)
            repaint()
        }
        refresh()
        return release@{
            val wasTop = top() === view
            surfaces.removeAll { it.view === view }
            if (!wasTop) return@release
            if (_frameOn.value === view) _frameOn.value = null
            val next = top()
            if (next != null) {
                player?.setVideoTextureView(next)
                repaint()
            } else {
                player?.clearVideoTextureView(view)
                releaseJob = scope.launch {
                    delay(RELEASE_GRACE_MS)
                    if (surfaces.isEmpty()) unload()
                }
            }
        }
    }

    private fun ensurePlayer(context: Context): ExoPlayer = deck.obtain {
        ExoPlayer.Builder(context)
            .build()
            .apply {
                volume = 0f
                trackSelectionParameters = trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                    .build()
                addListener(playerListener)
            }
    }

    /** A paused decoder handed a new surface draws nothing until asked to. */
    private fun repaint() {
        val exo = player ?: return
        if (!exo.playWhenReady && exo.playbackState != Player.STATE_IDLE) {
            exo.seekTo(exo.currentPosition)
        }
    }

    /** The (trackId, mediaVideoId) pair whose picture should play now, or null in album-artwork mode. */
    private fun wantedTarget(): Pair<String, String>? {
        val song = controller?.currentMediaItem?.toSong() ?: return null
        val official = _officialVideo.value
        if (official.trackVideoId != song.videoId || !official.showsVideo || !audioFirst.videoOn) return null
        val mediaId = official.mediaVideoId?.takeUnless { it in noPicture } ?: return null
        return song.videoId to mediaId
    }

    private fun refresh() {
        val target = if (surfaces.isEmpty()) null else wantedTarget()
        if (target == null) {
            // The picture is kept through the grace period after its last
            // surface goes; a track change to one with none drops it now.
            if (surfaces.isNotEmpty() || wantedTarget()?.second != loadedId) unload()
            return
        }
        val (trackId, mediaId) = target
        if (mediaId == loadedId && trackId == activeTrackId) {
            startSync()
            return
        }
        load(trackId, mediaId)
    }

    /**
     * Holds the picture at [height] from now on, or lets it choose with null —
     * the web player's quality box. The playing video reloads at once, at the
     * moment the audio is at.
     */
    fun setQuality(height: Int?) {
        prefs?.edit()?.apply {
            if (height == null) remove(KEY_QUALITY) else putInt(KEY_QUALITY, height)
        }?.apply()
        _quality.value = _quality.value.copy(held = height)
        val id = loadedId ?: return
        val trackId = activeTrackId ?: id
        streams.remove(id)
        stepDown.remove(id)
        load(trackId, id)
    }

    /** The height asked for: the held one, else what Auto opens at for this connection. */
    private fun capFor(videoId: String): Int {
        val metered = AppSettings.meteredConnection.value == true
        val auto = if (metered) METERED_HEIGHT else AUTO_HEIGHT
        val held = _quality.value.held ?: return auto
        return if (videoId in stepDown) minOf(held, AUTO_HEIGHT) else held
    }

    /** A refusal from googlevideo itself, as opposed to a decoder or network failure. */
    private fun isRefusal(error: PlaybackException): Boolean =
        generateSequence<Throwable>(error) { it.cause }
            .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
            .any { it.responseCode in REFUSAL_CODES }

    /**
     * [videoId]'s picture, asked plainly and then — when that found nothing —
     * as age-restricted, which InnerTubeX needs told: see
     * [InnerTubeXResolver.extractVideo]. A video that needed it is asked that
     * way from the start next time.
     */
    private suspend fun resolve(videoId: String, cap: Int): InnerTubeXResolver.VideoStream? {
        val skip = refused[videoId].orEmpty().toSet()
        if (videoId !in ageGated) {
            val plain = try {
                withContext(Dispatchers.IO) { InnerTubeXResolver.extractVideo(videoId, cap, skip) }
            } catch (e: StreamResolveException) {
                if (e.reason !in ESCALATED_REASONS) throw e
                null
            }
            if (plain != null) return plain
            TrackLog.d(TAG, "video: nothing asked plainly; asking as age-restricted", about = videoId)
        }
        return withContext(Dispatchers.IO) {
            InnerTubeXResolver.extractVideo(videoId, cap, skip, ageRestricted = true)
        }?.also { ageGated += videoId }
    }

    private fun load(trackId: String, videoId: String) {
        stopPicture()
        activeTrackId = trackId
        loadedId = videoId
        val cap = capFor(videoId)
        loadedCap = cap
        loadJob = scope.launch {
            val stream = try {
                cachedStream(videoId, cap)
                    ?: resolve(videoId, cap)?.also { streams[videoId] = Triple(it, cap, System.currentTimeMillis()) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: StreamResolveException) {
                TrackLog.w(TAG, "video: no picture (${e.reason}): ${e.message}", about = videoId)
                if (loadedId != videoId) return@launch
                // The network failing says nothing about the video: it stays on offer.
                if (e.reason == StreamResolveException.Reason.NETWORK) backToArtwork() else markUnavailable(trackId, videoId)
                unload()
                return@launch
            } catch (e: Exception) {
                TrackLog.w(TAG, "video: couldn't resolve the picture: ${e.message}", about = videoId)
                if (loadedId == videoId) {
                    backToArtwork()
                    unload()
                }
                return@launch
            }
            if (loadedId != videoId) return@launch
            // A catalogue track's "video" is its cover held still; nothing to show.
            if (stream == null || stream.aspect < MIN_VIDEO_ASPECT) {
                markUnavailable(trackId, videoId)
                unload()
                return@launch
            }
            val context = appContext
            val surface = top()
            if (context == null || surface == null) {
                // Nowhere to draw any more; the next surface asks again.
                unload()
                return@launch
            }
            val exo = ensurePlayer(context)
            exo.setVideoTextureView(surface)
            val upstream = OkHttpDataSource.Factory(Http.client)
                .setDefaultRequestProperties(stream.headers)
            val source = ProgressiveMediaSource.Factory(ChunkedDataSource.Factory(upstream, CHUNK_BYTES))
                .createMediaSource(MediaItem.fromUri(stream.url))
            if (stream.aspect > 0f) _aspect.value = stream.aspect
            _quality.value = _quality.value.copy(heights = stream.heights, activeHeight = stream.height)
            loadedProfile = stream.profileId
            val start = targetFor(trackId, videoId, controller?.currentPosition ?: 0L, 0L)
            exo.setMediaSource(source, if (start.hold) start.positionMs else start.positionMs + seekLeadMs)
            exo.playWhenReady = controller?.isPlaying == true
            exo.prepare()
            lastSeekAt = System.currentTimeMillis()
            seekStartedAt = lastSeekAt
            startSync()
            measureOffset(context, trackId, videoId)
        }
    }

    /**
     * Lines up a video YouTube didn't pair with the song itself, by the sound
     * of both. The picture plays meanwhile and moves once if the answer differs.
     */
    private fun measureOffset(context: Context, trackId: String, videoId: String) {
        if (trackId == videoId || !AppSettings.smartVersionAlignment.value) return
        if (YtMusicRepository.versionTimeMap(trackId, videoId) != null) return
        val song = controller?.currentMediaItem?.toSong()?.takeIf { it.videoId == trackId } ?: return
        val video = YtMusicRepository.cachedVideoVersion(trackId)?.takeIf { it.videoId == videoId }
            ?: Song(videoId = videoId, title = song.title, artist = song.artist, thumbnailUrl = null, isVideo = true)
        measureJob = scope.launch {
            val measured = measurePictureOffsetMs(context, song, video)
            TrackLog.d(TAG, "video: starts ${measured ?: "an unknown time"} ms off the song", about = videoId)
            lastSeekAt = 0L
            sync()
        }
    }

    private fun targetFor(trackId: String, videoId: String, audioMs: Long, durationMs: Long): PictureTarget = pictureTarget(
        audioMs = audioMs.coerceAtLeast(0L),
        map = YtMusicRepository.versionTimeMap(trackId, videoId),
        measuredMs = VersionAudioAligner.getCachedOffsetMs(trackId, videoId),
        nudgeMs = AvSyncTimelineStore.getOffsetMs(trackId),
        videoDurationMs = durationMs,
    )

    private fun cachedStream(videoId: String, cap: Int): InnerTubeXResolver.VideoStream? {
        val (stream, askedFor, at) = streams[videoId] ?: return null
        if (askedFor != cap || System.currentTimeMillis() - at > STREAM_TTL_MS) {
            streams.remove(videoId)
            return null
        }
        return stream
    }

    /** Stops the picture and gives its decoder, buffers and connection back. */
    private fun unload() {
        stopPicture()
        deck.letGo()
    }

    private fun stopPicture() {
        measureJob?.cancel()
        measureJob = null
        loadJob?.cancel()
        loadJob = null
        syncJob?.cancel()
        syncJob = null
        activeTrackId = null
        loadedId = null
        loadedProfile = null
        _shownVideoId.value = null
        _frameOn.value = null
        _quality.value = _quality.value.copy(heights = emptyList(), activeHeight = null)
        player?.let {
            it.stop()
            it.clearMediaItems()
        }
        while (streams.size > 8) streams.remove(streams.keys.first())
    }

    private fun startSync() {
        if (syncJob?.isActive == true) return
        syncJob = scope.launch {
            while (isActive) {
                sync()
                delay(SYNC_EVERY_MS)
            }
        }
    }

    /** Holds the picture to the audio: same play state, same rate, the same moment. */
    private fun sync() {
        val audio = controller ?: return
        val exo = player ?: return
        val videoId = loadedId ?: return
        val trackId = activeTrackId ?: videoId
        if (exo.playbackState == Player.STATE_IDLE) return
        // A blend can hand the controller the next track before it says so.
        if (audio.currentMediaItem?.mediaId != trackId) return
        val speed = audio.playbackParameters.speed
        val target = targetFor(trackId, videoId, audio.currentPosition, exo.duration.coerceAtLeast(0L))
        val audioPos = target.positionMs
        val now = System.currentTimeMillis()
        // Hold cleanly where the video has nothing for this moment of the song.
        if (target.hold) {
            exo.playWhenReady = false
            if (abs(exo.currentPosition - audioPos) > 200L && now - lastSeekAt > SEEK_COOLDOWN_MS) seek(exo, audioPos)
            return
        }
        if (!audio.isPlaying) {
            exo.playWhenReady = false
            setSpeed(exo, speed)
            // Paused: the exact frame, so a scrub shows where it lands.
            if (abs(exo.currentPosition - audioPos) > 40L && now - lastSeekAt > 120L) seek(exo, audioPos)
            return
        }
        exo.playWhenReady = true
        if (exo.playbackState == Player.STATE_BUFFERING) return
        val drift = exo.currentPosition - audioPos
        if (abs(drift) > SEEK_DRIFT_MS) {
            if (now - lastSeekAt > SEEK_COOLDOWN_MS) seek(exo, audioPos + seekLeadMs)
            return
        }
        // Catch up (or wait) over about a second, rather than jumping.
        val nudge = if (abs(drift) > IGNORE_DRIFT_MS) (-drift / 1000f).coerceIn(-0.1f, 0.1f) else 0f
        setSpeed(exo, speed * (1f + nudge))
    }

    private fun seek(exo: ExoPlayer, positionMs: Long) {
        lastSeekAt = System.currentTimeMillis()
        seekStartedAt = lastSeekAt
        exo.seekTo(positionMs.coerceAtLeast(0L))
    }

    private fun setSpeed(exo: ExoPlayer, speed: Float) {
        if (abs(exo.playbackParameters.speed - speed) > 0.005f) {
            exo.playbackParameters = PlaybackParameters(speed)
        }
    }

    /** Narrower than this is a cover held still, not a picture worth showing. */
    private const val MIN_VIDEO_ASPECT = 1.2f

    /** Where Auto opens, as on the web player: the top of YouTube's H.264 ladder. */
    private const val AUTO_HEIGHT = 1080
    private const val METERED_HEIGHT = 480
    private const val KEY_QUALITY = "quality"

    /** The same as the audio's: googlevideo's ways of refusing a URL. */
    private val REFUSAL_CODES = setOf(403, 404, 410)

    /** How many refused clients a picture is worth before it's given up — the audio's three. */
    private const val MAX_REFUSED_CLIENTS = 3

    /**
     * What the plain ask fails with when the age gate is why: InnerTubeX names
     * the gate only when no client answered at all, and otherwise reports the
     * clients that answered without a picture as no playable stream.
     */
    private val ESCALATED_REASONS = setOf(
        StreamResolveException.Reason.AGE_RESTRICTED,
        StreamResolveException.Reason.NO_PLAYABLE_STREAM,
    )
}

/**
 * Where the playing music video shows: [videoId]'s picture, fitted into or
 * cropped to these bounds. Shows nothing until a frame of that video has
 * landed here, so a caller keeps its still artwork underneath and the picture
 * fades in over it. Holds the picture only while the app is on screen.
 */
@OptIn(UnstableApi::class)
@Composable
internal fun AndroidMusicVideo(
    videoId: String,
    fit: Boolean,
    onRenderedChanged: (Boolean) -> Unit,
    modifier: Modifier,
    /** Which surface wins when two are mounted: the full player's, over the mini player's. */
    priority: Int = 1,
) {
    val foreground = rememberIsForeground()
    var view by remember { mutableStateOf<TextureView?>(null) }
    DisposableEffect(view, foreground, priority) {
        val target = view
        val release = if (target != null && foreground) MusicVideoEngine.claim(target, priority) else null
        onDispose { release?.invoke() }
    }

    val shown by MusicVideoEngine.shownVideoId.collectAsStateWithLifecycle()
    val frameOn by MusicVideoEngine.frameOn.collectAsStateWithLifecycle()
    val aspect by MusicVideoEngine.aspect.collectAsStateWithLifecycle()
    val rendered = view != null && frameOn === view && shown == videoId
    val playing by MusicVideoEngine.playing.collectAsStateWithLifecycle()

    // A video being watched keeps the screen awake, as any video player does —
    // only while it plays, and only on the surface its frames are reaching.
    val awake = rendered && playing
    LaunchedEffect(view, awake) { view?.keepScreenOn = awake }

    val report by rememberUpdatedState(onRenderedChanged)
    LaunchedEffect(rendered) { report(rendered) }
    DisposableEffect(Unit) { onDispose { report(false) } }

    val alpha by animateFloatAsState(
        targetValue = if (rendered) 1f else 0f,
        animationSpec = tween(durationMillis = 320),
        label = "musicVideoAlpha",
    )

    Box(modifier.clipToBounds(), contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { context ->
                TextureView(context).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    // Blend rather than punch a hole: the still art stays
                    // visible underneath for the length of the fade.
                    isOpaque = false
                    this.alpha = 0f
                    view = this
                }
            },
            update = { it.alpha = alpha },
            onRelease = { if (view === it) view = null },
            // The picture at its own shape: letterboxed into the bounds, or
            // overflowing them and cropped by the clip above.
            modifier = Modifier.layout { measurable, constraints ->
                val width = constraints.maxWidth
                val height = if (constraints.hasBoundedHeight) {
                    constraints.maxHeight
                } else {
                    (width / aspect).roundToInt()
                }
                val boundsAspect = width.toFloat() / height.coerceAtLeast(1)
                val wider = boundsAspect > aspect
                val (w, h) = if (wider == fit) {
                    (height * aspect).roundToInt() to height
                } else {
                    width to (width / aspect).roundToInt()
                }
                val placeable = measurable.measure(Constraints.fixed(w.coerceAtLeast(1), h.coerceAtLeast(1)))
                layout(width, height) {
                    placeable.place((width - w) / 2, (height - h) / 2)
                }
            },
        )
    }
}

/** Whether [song] is playing with its video on — the mini players' rule, and the full player's. */
@Composable
internal fun rememberShowsPicture(song: Song): Boolean {
    val official by MusicVideoEngine.officialVideo.collectAsStateWithLifecycle()
    return official.trackVideoId == song.videoId && official.showsVideo
}
