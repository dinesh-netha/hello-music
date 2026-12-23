package com.music.hellomusic.ui.tv

import android.app.Application
import android.app.Dialog
import android.graphics.Bitmap
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.ComponentDialog
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.viewModelScope
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.test.platform.app.InstrumentationRegistry
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import com.music.hellomusic.HelloMusicApplication
import com.music.hellomusic.auth.AuthStore
import com.music.hellomusic.auth.SignedIn
import com.music.hellomusic.data.settings.SearchHistory
import com.music.hellomusic.data.listentogether.ListenTogether
import com.music.hellomusic.data.model.HomeShelf
import com.music.hellomusic.data.model.KeyedMix
import com.music.hellomusic.data.model.MoodGenreSection
import com.music.hellomusic.data.model.UiState
import com.music.hellomusic.data.settings.AppSettings
import com.music.hellomusic.data.settings.TvSettings
import com.music.hellomusic.playback.PlayerState
import com.music.hellomusic.playback.rememberPlayerState
import com.music.hellomusic.ui.MainViewModel
import com.music.hellomusic.ui.player.AndroidPlayerHost
import com.music.hellomusic.ui.player.PlayerPlatform
import com.music.hellomusic.ui.theme.HelloMusicTheme
import com.music.hellomusic.ui.tv.focus.TvSelectGuard
import com.music.hellomusic.ui.tv.theme.HelloMusicTvTheme
import com.music.hellomusic.ui.tv.theme.TvThemeColors
import java.io.File
import java.time.Duration
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/** The app's process, without its services: settings, sign-in and the drawn covers. */
class TvTestApplication : Application(), SingletonImageLoader.Factory {
    override fun onCreate() {
        super.onCreate()
        val authStore = AuthStore(this)
        HelloMusicApplication::class.java.getDeclaredField("authStore").apply { isAccessible = true }.set(null, authStore)
        AppSettings.init(this, authStore)
        TvSettings.init(this)
        TvSettings.setTvPersonalization("Listener", "daylight", 1)
        SearchHistory.init(this)
        ListenTogether.init(this)
        PlayerPlatform.install(AndroidPlayerHost(this))
        // A television is never in touch mode.
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context).components { add(TestCovers()) }.build()
}

/**
 * The whole TV app on a 1080p television, driven the way a remote drives it: key
 * events go in at the window, and what is focused is read back off the screen.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = TvTestApplication::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
abstract class TvTestCase {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>(StandardTestDispatcher())

    internal val player = TestPlayer()
    internal val service = TestSessionCallback()
    internal lateinit var viewModel: MainViewModel
    private lateinit var session: MediaSession
    protected var controller: MediaController? by mutableStateOf(null)
    protected var state: PlayerState = PlayerState()

    @Before
    fun start() {
        // Each press is its own; the double-select test turns the clock itself.
        TvSelectGuard.clock = { guardClock += 1_000; guardClock }
        rule.mainClock.autoAdvance = false
        val app = rule.activity.application
        SignedIn.state(app).value = true
        session = MediaSession.Builder(rule.activity, player).setCallback(service).setId("tv-${System.nanoTime()}").build()
        val future = MediaController.Builder(rule.activity, session.token).buildAsync()
        waitUntil { future.isDone }
        controller = future.get()
        viewModel = MainViewModel(app)
        viewModel.viewModelScope.coroutineContext.cancelChildren()
        fill()
    }

    @After
    fun stop() {
        controller?.release()
        session.release()
    }

    /** What the music service would have answered. */
    protected fun fill() {
        set("_home", UiState.Success(TestLibrary.home))
        set("_topPicks", TestLibrary.picks)
        set("_mixes", UiState.Success(emptyList<KeyedMix>()))
        set("_library", UiState.Success(TestLibrary.library))
        set("_history", UiState.Success((0..20).map { TestLibrary.song(it) }))
        set("_account", TestLibrary.account)
        set("_explore", UiState.Success(emptyList<MoodGenreSection>()))
        set("_detailStack", TestLibrary.pages)
        set("_lyrics", TestLibrary.lyrics)
        set("_lyricsChecked", true)
    }

    @Suppress("UNCHECKED_CAST")
    protected fun set(field: String, value: Any?) {
        val flow = MainViewModel::class.java.getDeclaredField(field).apply { isAccessible = true }.get(viewModel)
        (flow as MutableStateFlow<Any?>).value = value
    }

    protected fun launch() {
        rule.setContent {
            HelloMusicTvTheme {
                HelloMusicTheme(darkTheme = TvThemeColors.current.isDark) {
                    state = rememberPlayerState(controller)
                    TvApp(viewModel = viewModel, mediaController = controller, playerState = state, catalog = catalog())
                }
            }
        }
        settle(1_200)
    }

    private val filled = mutableMapOf<String, TvCatalog>()

    @androidx.compose.runtime.Composable
    private fun catalog(): TvCatalog {
        val real = rememberTvCatalog()
        return filled.getOrPut("it") {
            real.also(::fillShelves)
        }
    }

    private fun fillShelves(catalog: TvCatalog) {
        fill(catalog, "browse", TestLibrary.browse)
        fill(catalog, "videos", TestLibrary.videos)
    }

    protected fun fillCatalog() = filled.values.forEach(::fillShelves)

    @Suppress("UNCHECKED_CAST")
    private fun fill(catalog: TvCatalog, page: String, shelves: List<HomeShelf>) {
        fun field(name: String) = TvCatalog::class.java.getDeclaredField(name).apply { isAccessible = true }
        (field("_$page").get(catalog) as MutableStateFlow<Any?>).value = UiState.Success(shelves)
        field("${page}For").set(catalog, activeLanguages(AppSettings.musicLanguages.value))
    }

    private companion object {
        /** Runs on across tests, as the guard it feeds is one object for the process. */
        var guardClock = 0L
    }

    // ── Time ───────────────────────────────────────────────────────────────

    /** Lets [ms] of screen time pass, and the work other threads were given land. */
    protected fun settle(ms: Long = 500) {
        var left = ms
        while (left > 0) {
            // Compose's own watcher for state set outside a composition belongs to the first
            // test of the process, so the later ones have to pass such changes on themselves.
            rule.runOnUiThread { Snapshot.sendApplyNotifications() }
            val step = minOf(left, 48L)
            rule.mainClock.advanceTimeBy(step)
            shadowOf(rule.activity.mainLooper).idleFor(Duration.ofMillis(step))
            Thread.sleep(2)
            left -= step
        }
    }

    protected fun waitUntil(condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 15_000
        while (!condition()) {
            check(System.currentTimeMillis() < end) { "Timed out" }
            rule.mainClock.advanceTimeByFrame()
            shadowOf(rule.activity.mainLooper).idle()
            Thread.sleep(5)
        }
    }

    // ── The remote ─────────────────────────────────────────────────────────

    protected fun press(vararg keys: Int, settle: Long = 420) = keys.forEach {
        send(it)
        settle(settle)
    }

    protected fun send(key: Int, repeats: Int = 0) {
        val now = SystemClock.uptimeMillis()
        for (repeat in 0..repeats) dispatch(KeyEvent(now, now, KeyEvent.ACTION_DOWN, key, repeat))
        dispatch(KeyEvent(now, now, KeyEvent.ACTION_UP, key, 0))
    }

    /** Hands [event] to whichever window is in front. */
    protected fun dispatch(event: KeyEvent) = rule.runOnUiThread {
        val dialog: Dialog? = ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }
        if (dialog is ComponentDialog && event.keyCode == KeyEvent.KEYCODE_BACK) {
            // Where the system's back callback ends up since Android 13.
            if (event.action == KeyEvent.ACTION_UP) dialog.onBackPressedDispatcher.onBackPressed()
        } else {
            dialog?.window?.decorView?.dispatchKeyEvent(event) ?: rule.activity.dispatchKeyEvent(event)
        }
    }

    /** Holds a key down for longer than a long press. */
    protected fun hold(key: Int) {
        val down = SystemClock.uptimeMillis()
        rule.runOnUiThread { rule.activity.dispatchKeyEvent(KeyEvent(down, down, KeyEvent.ACTION_DOWN, key, 0)) }
        settle(900)
        rule.runOnUiThread { rule.activity.dispatchKeyEvent(KeyEvent(down, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, key, 0)) }
    }

    // ── The screen ─────────────────────────────────────────────────────────

    /** The words on whatever has focus, or null when nothing does. */
    protected fun focused(): String? = focusedNodes().lastOrNull()?.let(::words)

    protected fun focusedNodes(): List<SemanticsNode> =
        rule.onAllNodes(isFocused(), useUnmergedTree = false).fetchSemanticsNodes(atLeastOneRootRequired = false)

    private fun words(node: SemanticsNode): String {
        val own = node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
        return own.joinToString(" | ").ifEmpty { "(unnamed)" }
    }

    protected fun shows(text: String): Boolean =
        rule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()

    /** What is on the television now. */
    internal fun picture(draw: (View) -> Bitmap = ::hardwareRender): Bitmap {
        val view = ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }?.window?.decorView ?: rule.activity.window.decorView
        lateinit var bitmap: Bitmap
        rule.runOnUiThread { bitmap = draw(view) }
        return bitmap
    }

    protected fun shoot(name: String): Bitmap {
        val bitmap = picture()
        val dir = File(System.getProperty("tv.screenshots") ?: "build/tv-screenshots", "${bitmap.height}p").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return bitmap
    }
}
