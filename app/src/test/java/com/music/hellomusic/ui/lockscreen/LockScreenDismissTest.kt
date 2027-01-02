package com.music.hellomusic.ui.lockscreen

import android.app.Application
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import java.time.Duration
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.shadows.ShadowChoreographer

/** The paused card under a real finger, and how the photo and the music change places. */
@RunWith(RobolectricTestRunner::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h914dp-port-xhdpi")
class LockScreenDismissTest {
    private val mode = mutableStateOf(LockScreenMode.WALLPAPER)
    private val artReady = mutableStateOf(true)
    private lateinit var blend: LockScreenBlend
    private lateinit var view: View
    private var dismissals = 0
    private var resumesAsItGoes = false
    private var downAt = 0L

    private val clock = BroadcastFrameClock()
    private var stop: () -> Unit = {}
    private var nanos = 0L

    @After fun tearDown() = stop()

    @Before fun setUp() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        // Compose keeps hold of the first test's Choreographer, which Robolectric
        // replaces for the next, and nothing would recompose from then on.
        val scope = CoroutineScope(Handler(Looper.getMainLooper()).asCoroutineDispatcher() + clock + SupervisorJob())
        val recomposer = Recomposer(scope.coroutineContext)
        scope.launch { recomposer.runRecomposeAndApplyChanges() }
        stop = { recomposer.cancel(); scope.cancel() }
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent(parent = recomposer) {
            blend = rememberLockScreenBlend(mode.value, hasPhoto = true, reduced = false) { artReady.value }
            SideEffect { blend.travel = 800f }
            Box(
                Modifier.fillMaxSize().lockScreenCardDismiss(blend, { mode.value == LockScreenMode.MUSIC_PAUSED }) {
                    dismissals++
                    if (resumesAsItGoes) false else {
                        mode.value = LockScreenMode.WALLPAPER
                        true
                    }
                },
            )
        }
        view = activity.window.decorView
        frames(5)
    }

    private fun frames(n: Int) = repeat(n) {
        Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idle()
        nanos += 16_000_000
        clock.sendFrame(nanos)
        shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS)
    }

    private fun touch(action: Int, x: Float, y: Float) {
        val now = SystemClock.uptimeMillis()
        if (action == MotionEvent.ACTION_DOWN) downAt = now
        val event = MotionEvent.obtain(downAt, now, action, x, y, 0)
        view.dispatchTouchEvent(event)
        event.recycle()
        frames(1)
    }

    private fun drag(dx: Float, dy: Float, steps: Int = 30, lift: Int = MotionEvent.ACTION_UP) {
        touch(MotionEvent.ACTION_DOWN, 400f, 300f)
        for (i in 1..steps) touch(MotionEvent.ACTION_MOVE, 400f + dx * i / steps, 300f + dy * i / steps)
        // Held still, so that only the distance counts.
        if (steps > 8) repeat(8) { touch(MotionEvent.ACTION_MOVE, 400f + dx, 300f + dy) }
        if (lift >= 0) touch(lift, 400f + dx, 300f + dy)
    }

    private fun paused() {
        mode.value = LockScreenMode.MUSIC_PLAYING
        frames(60)
        mode.value = LockScreenMode.MUSIC_PAUSED
        frames(5)
        assertEquals(1f, blend.music, 0f)
        assertEquals(0f, blend.away, 0f)
    }

    @Test fun `music comes in and goes out smoothly, and a change of mind starts from where it is`() {
        assertEquals(0f, blend.music, 0f)
        mode.value = LockScreenMode.MUSIC_PLAYING
        var last = 0f
        val seen = mutableListOf<Float>()
        repeat(15) { frames(1); assertTrue(blend.music >= last); last = blend.music; seen += last }
        assertEquals(LockScreenMode.TRANSITIONING, blend.shown(mode.value))
        assertTrue("$seen", last > 0.1f && last < 0.9f)
        mode.value = LockScreenMode.WALLPAPER
        frames(2)
        assertTrue("jumped from $last to ${blend.music}", blend.music > last - 0.2f && blend.music < last + 0.2f)
        frames(60)
        assertEquals(0f, blend.music, 0f)
        assertEquals(1f, blend.away, 0.001f)
        assertEquals(LockScreenMode.WALLPAPER, blend.shown(mode.value))
    }

    @Test fun `the photo waits for the cover rather than for a black screen`() {
        artReady.value = false
        mode.value = LockScreenMode.MUSIC_PLAYING
        frames(30)
        assertEquals(0f, blend.music, 0f)
        artReady.value = true
        frames(60)
        assertEquals(1f, blend.music, 0f)
        // And not for ever.
        mode.value = LockScreenMode.WALLPAPER
        frames(60)
        artReady.value = false
        mode.value = LockScreenMode.MUSIC_PLAYING
        frames(140)
        assertEquals(1f, blend.music, 0f)
    }

    @Test fun `the paused card follows the finger and goes`() {
        paused()
        drag(0f, 400f, lift = -1)
        assertEquals(LockScreenMode.MUSIC_DISMISSING, blend.shown(mode.value))
        assertEquals(400f / 800f, blend.away, 0.04f)
        assertEquals(1f - blend.away, blend.music, 0.01f)
        touch(MotionEvent.ACTION_UP, 400f, 700f)
        assertEquals(1, dismissals)
        frames(60)
        assertEquals(0f, blend.music, 0f)
        assertEquals(1f, blend.away, 0.001f)
        assertFalse(blend.cardThere)
    }

    @Test fun `a short throw is enough`() {
        paused()
        drag(0f, 180f, steps = 4)
        assertEquals(1, dismissals)
    }

    @Test fun `let go early it comes back`() {
        paused()
        drag(0f, 150f)
        assertEquals(0, dismissals)
        frames(80)
        assertEquals(1f, blend.music, 0f)
        assertEquals(0f, blend.away, 0f)
        assertEquals(LockScreenMode.MUSIC_PAUSED, blend.shown(mode.value))
    }

    @Test fun `a cancelled touch never dismisses`() {
        paused()
        drag(0f, 500f, lift = MotionEvent.ACTION_CANCEL)
        frames(80)
        assertEquals(0, dismissals)
        assertEquals(0f, blend.away, 0f)
    }

    @Test fun `sideways, upward and slanted swipes are not for it`() {
        paused()
        for ((dx, dy) in listOf(300f to 0f, 0f to -250f, 300f to 300f)) {
            drag(dx, dy, lift = -1)
            assertEquals("$dx $dy", 0f, blend.away, 0f)
            touch(MotionEvent.ACTION_UP, 400f + dx, 300f + dy)
        }
        assertEquals(0, dismissals)
    }

    @Test fun `a playing card stays put`() {
        mode.value = LockScreenMode.MUSIC_PLAYING
        frames(60)
        drag(0f, 500f)
        frames(5)
        assertEquals(0, dismissals)
        assertEquals(0f, blend.away, 0f)
    }

    @Test fun `music resumed under the finger takes the card back`() {
        paused()
        drag(0f, 400f, lift = -1)
        mode.value = LockScreenMode.MUSIC_PLAYING
        touch(MotionEvent.ACTION_MOVE, 400f, 705f)
        touch(MotionEvent.ACTION_UP, 400f, 705f)
        frames(80)
        assertEquals(0, dismissals)
        assertEquals(0f, blend.away, 0f)
        assertEquals(1f, blend.music, 0f)
    }

    @Test fun `a card that leaves by itself while held does not come back`() {
        paused()
        drag(0f, 150f, lift = -1)
        mode.value = LockScreenMode.WALLPAPER
        touch(MotionEvent.ACTION_MOVE, 400f, 455f)
        touch(MotionEvent.ACTION_UP, 400f, 455f)
        frames(80)
        assertEquals(0, dismissals)
        assertEquals(0f, blend.music, 0f)
        assertFalse(blend.cardThere)
    }

    @Test fun `music resumed just as the card is let go takes it back too`() {
        paused()
        resumesAsItGoes = true
        drag(0f, 500f)
        frames(80)
        assertEquals(1, dismissals)
        assertEquals(0f, blend.away, 0f)
        assertEquals(1f, blend.music, 0f)
    }
}
