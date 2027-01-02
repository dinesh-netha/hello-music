package com.music.hellomusic.island

import android.animation.ValueAnimator
import android.app.AppOpsManager
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.Display
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.Player
import com.music.hellomusic.MainActivity
import com.music.hellomusic.R
import com.music.hellomusic.auth.SignedIn
import com.music.hellomusic.data.LikeState
import com.music.hellomusic.data.OfflinePlaylists
import com.music.hellomusic.data.TrackLog
import com.music.hellomusic.data.lyrics.EmbeddedLyrics
import com.music.hellomusic.data.lyrics.LyricLine
import com.music.hellomusic.data.lyrics.LyricsRepository
import com.music.hellomusic.data.model.LikeStatus
import com.music.hellomusic.data.model.Song
import com.music.hellomusic.data.YtMusicRepository
import com.music.hellomusic.data.settings.AppSettings
import com.music.hellomusic.ui.lockscreen.LockScreenController
import com.music.hellomusic.playback.PlayerDeepLink
import com.music.hellomusic.playback.audio.LevelMeter
import com.music.hellomusic.playback.smart.LyricsAutoTiming
import com.music.hellomusic.playback.toSong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

/**
 * The Dynamic Island: the playing song around the front camera, over every app.
 *
 * Owned by [PlaybackService][com.music.hellomusic.playback.PlaybackService] and
 * alive exactly as long as it is. Drives the existing [player] session directly.
 */
internal class IslandController(
    private val context: Context,
    private val player: Player,
    private val scope: CoroutineScope,
) : IslandControls {

    private val main = Handler(Looper.getMainLooper())
    private val session = IslandSession()
    private val displays = context.getSystemService(DisplayManager::class.java)
    private val ops = context.getSystemService(AppOpsManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)
    private val keyguard = context.getSystemService(KeyguardManager::class.java)

    private var overlay: IslandOverlay? = null
    private var scene: IslandScene? = null
    private var screen: IslandScreen? = null
    private var settingsJob: Job? = null
    private var lingerJob: Job? = null
    private var artJob: Job? = null
    private var lyricJob: Job? = null
    private var likeJob: Job? = null
    private var artUrl: String? = null
    private var artRetryAt = 0L
    private var lyricSongId: String? = null
    private var lyricLines: List<LyricLine> = emptyList()
    private var appOpen = false

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = refresh()
    }

    private val appListener = object : DefaultLifecycleObserver {
        override fun onStart(owner: LifecycleOwner) = setAppOpen(true)
        override fun onStop(owner: LifecycleOwner) = setAppOpen(false)

        override fun onResume(owner: LifecycleOwner) {
            IslandPermission.refresh(context)
            refresh()
        }
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit

        override fun onDisplayChanged(displayId: Int) {
            if (displayId != Display.DEFAULT_DISPLAY || overlay == null) return
            val now = shape()
            if (now == shape) return
            shape = now
            remeasure()
            main.postDelayed(::remeasure, SETTLE_MS)
        }
    }

    private val permissionListener = AppOpsManager.OnOpChangedListener { _, _ ->
        main.post {
            IslandPermission.refresh(context)
            refresh()
        }
    }

    private val phoneListener = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            overlay?.let {
                it.powerSave = power?.isPowerSaveMode == true
                it.awake = isAwake()
            }
        }
    }

    private fun isAwake(): Boolean = power?.isInteractive != false && keyguard?.isKeyguardLocked != true

    fun start() {
        appOpen = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        IslandPermission.refresh(context)
        player.addListener(playerListener)
        ProcessLifecycleOwner.get().lifecycle.addObserver(appListener)
        displays?.registerDisplayListener(displayListener, main)
        runCatching {
            ops?.startWatchingMode(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, context.packageName, permissionListener)
        }
        ContextCompat.registerReceiver(
            context,
            phoneListener,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_USER_PRESENT)
                addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        settingsJob = scope.launch {
            merge(
                AppSettings.dynamicIsland,
                AppSettings.dynamicIslandInApp,
                AppSettings.dynamicIslandBelowBar,
                AppSettings.dynamicIslandCardStyle,
                AppSettings.dynamicIslandGlassBlurDp,
                AppSettings.dynamicIslandRefraction,
                AppSettings.dynamicIslandBrightness,
                AppSettings.dynamicIslandColourStrength,
                AppSettings.dynamicIslandCornerRoundness,
                AppSettings.dynamicIslandBgAnimation,
                AppSettings.dynamicIslandBgSpeed,
                AppSettings.dynamicIslandBassReact,
                AppSettings.dynamicIslandOpeningStyle,
                AppSettings.dynamicIslandPillLength,
                AppSettings.dynamicIslandPillHeight,
                AppSettings.dynamicIslandCardWidth,
                AppSettings.dynamicIslandVerticalOffsetDp,
                AppSettings.dynamicIslandShowLike,
                AppSettings.dynamicIslandShowShuffle,
                AppSettings.dynamicIslandShowRepeat,
                AppSettings.dynamicIslandShowLyrics,
                AppSettings.dynamicIslandMarqueeTitle,
                AppSettings.dynamicIslandWaveColor,
                AppSettings.dynamicIslandWaveStyle,
                AppSettings.dynamicIslandDoubleTap,
                AppSettings.dynamicIslandSwipeTrack,
                AppSettings.dynamicIslandAutoCloseSec,
                AppSettings.dynamicIslandPauseLingerMin,
                AppSettings.liquidGlass,
                AppSettings.glassPerformance,
                AppSettings.reduceDynamicBlur,
                AppSettings.reduceAnimation,
                LikeState.overrides,
                LockScreenController.visible,
            ).collect { refresh() }
        }
        refresh()
    }

    fun release() {
        settingsJob?.cancel()
        lingerJob?.cancel()
        artJob?.cancel()
        lyricJob?.cancel()
        likeJob?.cancel()
        player.removeListener(playerListener)
        ProcessLifecycleOwner.get().lifecycle.removeObserver(appListener)
        displays?.unregisterDisplayListener(displayListener)
        runCatching { ops?.stopWatchingMode(permissionListener) }
        runCatching { context.unregisterReceiver(phoneListener) }
        main.removeCallbacksAndMessages(null)
        overlay?.release()
        overlay = null
        scene = null
        LevelMeter.wanted = false
    }

    private fun setAppOpen(open: Boolean) {
        appOpen = open
        refresh()
    }

    private fun refresh() {
        val config = IslandConfig.fromAppSettings()
        val item = player.currentMediaItem
        val live = session.update(
            IslandPlayback(
                hasTrack = item != null,
                playWhenReady = player.playWhenReady,
                idle = player.playbackState == Player.STATE_IDLE,
                finished = player.playbackState == Player.STATE_ENDED,
            ),
            SystemClock.elapsedRealtime(),
            pauseLingerMs = config.pauseLingerMin * 60_000L,
        )
        watchQuiet()

        val wanted = live && AppSettings.dynamicIsland.value
        val allowed = wanted && (IslandPermission.granted.value || IslandPermission.refresh(context))
        if (!allowed || LockScreenController.isVisible || (appOpen && !AppSettings.dynamicIslandInApp.value)) return hide()

        val overlay = ready() ?: return
        val screen = screen ?: return
        if (screen.isPhoneOnItsSide()) return hide()
        val scene = scene ?: return

        scene.config = config
        scene.glass = AppSettings.liquidGlass.value && !AppSettings.glassPerformance.value &&
            !AppSettings.reduceDynamicBlur.value
        scene.reduceMotion = AppSettings.reduceAnimation.value || !ValueAnimator.areAnimatorsEnabled()
        scene.playing = player.playWhenReady && player.playbackState != Player.STATE_ENDED
        scene.sounding = player.isPlaying
        scene.canPrevious = player.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS)
        scene.canNext = player.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT)
        scene.shuffled = player.shuffleModeEnabled
        scene.repeatMode = player.repeatMode

        val song = item?.toSong()
        scene.canLike = song != null && (song.localUri != null || SignedIn.state(context).value)
        scene.liked = if (song == null) {
            false
        } else if (song.localUri != null) {
            OfflinePlaylists.isLiked(song)
        } else {
            LikeState.overrides.value[song.videoId] == LikeStatus.LIKE
        }

        val title = item?.mediaMetadata?.title?.toString().orEmpty()
        val artist = item?.mediaMetadata?.artist?.toString().orEmpty()
        scene.setTrack(title, artist)
        loadArt(item?.mediaMetadata?.artworkUri?.toString())
        syncLyrics(song, config.showLyrics)
        updateCurrentLyricLine()
        overlay.powerSave = power?.isPowerSaveMode == true
        overlay.awake = isAwake()
        overlay.spokenSong = listOf(title, artist).filter(String::isNotBlank).joinToString(", ")
        overlay.describe()
        overlay.show(IslandGeometry.layout(screen, AppSettings.dynamicIslandBelowBar.value, config))
        listen()
    }

    private fun hide() {
        overlay?.hide()
        listen()
    }

    private fun listen() {
        LevelMeter.wanted = overlay?.isAnimatingWave == true
    }

    private fun watchQuiet() {
        lingerJob?.cancel()
        val left = session.lingerLeft(SystemClock.elapsedRealtime()) ?: return
        lingerJob = scope.launch {
            delay(left + 1)
            refresh()
        }
    }

    private fun syncLyrics(song: Song?, enabled: Boolean) {
        val s = scene ?: return
        if (!enabled || song == null) {
            lyricJob?.cancel()
            lyricSongId = null
            lyricLines = emptyList()
            s.setLyric("")
            return
        }
        if (lyricSongId == song.videoId) return
        lyricSongId = song.videoId
        lyricLines = emptyList()
        s.setLyric("")
        lyricJob?.cancel()
        lyricJob = scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    song.localUri?.let { EmbeddedLyrics.forUri(context, it) }
                        ?.takeIf(EmbeddedLyrics::isSynced)
                        ?: LyricsRepository.lyrics(
                            videoId = song.videoId,
                            title = song.title,
                            artist = song.artist,
                            durationMs = durationMs,
                            album = song.albumName,
                            sources = AppSettings.lyricsSources.value,
                            order = AppSettings.lyricsSourceOrder.value,
                        )?.lines
                }.getOrNull()
            }.orEmpty()
            if (lyricSongId != song.videoId) return@launch
            lyricLines = loaded
            updateCurrentLyricLine()
            overlay?.wake()
        }
    }

    private fun updateCurrentLyricLine() {
        val s = scene ?: return
        if (!s.config.showLyrics || lyricLines.isEmpty()) {
            if (!s.config.showLyrics) s.setLyric("")
            return
        }
        val offset = lyricSongId?.let { LyricsAutoTiming.offsetFor(it, lyricLines) } ?: 0
        val pos = max(0L, player.currentPosition - offset)
        var current = ""
        for (i in lyricLines.indices) {
            if (lyricLines[i].timeMs <= pos) {
                current = lyricLines[i].text
            } else {
                break
            }
        }
        s.setLyric(current)
    }

    private fun ready(): IslandOverlay? {
        overlay?.let { return it }
        val windowContext = runCatching { IslandDisplay.windowContext(context) }.getOrNull() ?: return null
        val resources = context.resources
        val made = IslandScene(
            density = windowContext.resources.displayMetrics.density,
            fontScale = resources.configuration.fontScale,
            titleFace = runCatching { resources.getFont(R.font.sf_pro_display_semibold) }.getOrNull(),
            bodyFace = runCatching { resources.getFont(R.font.sf_pro_display_medium) }.getOrNull(),
        )
        scene = made
        val created = IslandOverlay(windowContext, made, this)
        created.onVisibilityChanged = ::listen
        created.onPositionTick = ::updateCurrentLyricLine
        created.onStatusBarHeight = { liveBar ->
            val current = screen
            if (current != null && liveBar > current.statusBarHeight) {
                screen = current.copy(statusBarHeight = liveBar)
                refresh()
            }
        }
        overlay = created
        screen = runCatching { IslandDisplay.read(windowContext) }.getOrNull()
        shape = shape()
        this.windowContext = windowContext
        return created
    }

    private var windowContext: Context? = null
    private var shape: Triple<Int, Int, Int>? = null

    @Suppress("DEPRECATION")
    private fun shape(): Triple<Int, Int, Int>? {
        val display = displays?.getDisplay(Display.DEFAULT_DISPLAY) ?: return null
        val size = Point().also(display::getRealSize)
        return Triple(display.rotation, size.x, size.y)
    }

    private fun remeasure() {
        val from = windowContext ?: return
        val now = runCatching { IslandDisplay.read(from) }.getOrNull() ?: return
        if (now == screen) return
        if (now.density != screen?.density) {
            overlay?.release()
            overlay = null
            scene = null
            artUrl = null
            artRetryAt = 0L
        }
        screen = now
        refresh()
    }

    private fun IslandScreen.isPhoneOnItsSide(): Boolean =
        width > height && min(width, height) / density < TABLET_WIDTH_DP

    private fun loadArt(url: String?) {
        val scene = scene ?: return
        if (url == artUrl && SystemClock.elapsedRealtime() < artRetryAt) return
        artUrl = url
        artRetryAt = Long.MAX_VALUE
        artJob?.cancel()
        val known = IslandArtLoader.peek(url)
        if (known != null || url == null) {
            scene.setArt(known)
            return
        }
        artJob = scope.launch {
            val art = try {
                IslandArtLoader.load(context, url)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (artUrl != url) return@launch
            if (art == null) artRetryAt = SystemClock.elapsedRealtime() + ART_RETRY_MS
            this@IslandController.scene?.setArt(art)
            overlay?.wake()
        }
    }

    // ---- controls: the same commands the notification and the widgets send ----

    override val positionMs: Long get() = max(0L, player.currentPosition)
    override val durationMs: Long get() = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
    override val canSeek: Boolean get() = player.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)

    override fun togglePlay() {
        if (player.playWhenReady && player.playbackState != Player.STATE_ENDED) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0L)
            prepareIfIdle()
            player.play()
        }
    }

    override fun previous() {
        player.seekToPrevious()
        prepareIfIdle()
    }

    override fun next() {
        player.seekToNext()
        prepareIfIdle()
    }

    override fun toggleLike() {
        val song = player.currentMediaItem?.toSong() ?: return
        if (song.localUri != null) {
            OfflinePlaylists.toggleLike(song)
            refresh()
            return
        }
        if (!SignedIn.state(context).value) return
        val previous = LikeState.overrides.value[song.videoId] ?: LikeStatus.INDIFFERENT
        val target = if (previous == LikeStatus.LIKE) LikeStatus.INDIFFERENT else LikeStatus.LIKE
        LikeState.set(song.videoId, target)
        likeJob?.cancel()
        likeJob = scope.launch {
            YtMusicRepository.rate(song.videoId, target).onFailure {
                LikeState.set(song.videoId, previous)
                TrackLog.w("HelloMusic", "island like failed: ${it.message}", about = song.videoId)
            }
        }
    }

    override fun toggleShuffle() {
        val next = !player.shuffleModeEnabled
        player.shuffleModeEnabled = next
        AppSettings.setShuffleEnabled(next)
        refresh()
    }

    override fun toggleRepeat() {
        val next = when (player.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        player.repeatMode = next
        AppSettings.setRepeatMode(next)
        refresh()
    }

    override fun seekTo(positionMs: Long) = player.seekTo(positionMs)

    private fun prepareIfIdle() {
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
    }

    override fun openApp() {
        runCatching {
            context.startActivity(
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra(PlayerDeepLink.EXTRA_OPEN_PLAYER, true),
            )
        }
    }

    override fun dismissed() {
        session.dismiss()
        hide()
    }

    private companion object {
        const val TABLET_WIDTH_DP = 600f
        const val SETTLE_MS = 400L
        const val ART_RETRY_MS = 60_000L
    }
}
