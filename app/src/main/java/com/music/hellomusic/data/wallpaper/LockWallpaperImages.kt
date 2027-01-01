package com.music.hellomusic.data.wallpaper

import android.app.WallpaperManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.net.Uri
import android.util.Log
import android.view.Display
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The wallpaper ready to draw: one picture the size of the screen, and a small blurred copy for when it softens. */
@Immutable
class LockWallpaperImage(val sharp: ImageBitmap, val soft: ImageBitmap, internal val key: String)

/** What came of giving the photo to Android as its own lock screen wallpaper. */
enum class SystemWallpaperResult { DONE, NOT_ALLOWED, FAILED }

/**
 * Turns the picked photo into what the lock screen draws. The adjustments are
 * worked into one picture the size of the screen, once, and that is kept on
 * disk: the lock screen itself only ever draws a finished picture.
 */
object LockWallpaperImages {
    private const val TAG = "LockWallpaper"
    private const val SCREEN = "screen-"
    private const val PART = ".part"

    /** How far the wallpaper blurs as the music comes in, in dp. */
    private const val SOFT_BLUR_DP = 22f

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Mutex()
    private val _current = MutableStateFlow<LockWallpaperImage?>(null)

    /** The applied wallpaper, once [warm] has made or read it. */
    val current: StateFlow<LockWallpaperImage?> = _current

    @Volatile
    private var trims = false

    /** Copies the photo at [uri] into the app as it is, byte for byte. Its name, or null if it is no photo. */
    suspend fun import(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        val name = "photo-${UUID.randomUUID()}"
        val part = File(LockWallpaper.folder(), name + PART)
        try {
            (context.contentResolver.openInputStream(uri) ?: return@withContext null).use { from ->
                part.outputStream().use { from.copyTo(it) }
            }
            val size = WallpaperPixels.size(part)
            if (size == null || size.first < 2 || size.second < 2) return@withContext null
            if (part.renameTo(LockWallpaper.photoFile(name))) name else null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A cloud photo that could not be fetched, a full disk, a provider that gave up.
            Log.w(TAG, "Photo could not be read", e)
            null
        } finally {
            part.delete()
        }
    }

    /** Deletes photos nobody uses: ones picked and then not applied. */
    suspend fun tidy(keep: Set<String>) = withContext(Dispatchers.IO) {
        LockWallpaper.folder().listFiles()?.forEach {
            if (it.name.startsWith("photo-") && it.name !in keep) it.delete()
        }
    }

    /** The whole screen of the phone, in pixels, as it is held now. */
    fun screen(context: Context): Point {
        val size = Point()
        val display = (context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager)?.getDisplay(Display.DEFAULT_DISPLAY)
        @Suppress("DEPRECATION")
        display?.getRealSize(size)
        if (size.x <= 0 || size.y <= 0) {
            val metrics = context.resources.displayMetrics
            size.set(metrics.widthPixels, metrics.heightPixels)
        }
        return size
    }

    /** Gets [current] ready ahead of the lock screen, for a screen [w] by [h]. Does nothing if it is. */
    fun warm(context: Context, w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        val app = context.applicationContext
        trimWith(app)
        scope.launch {
            lock.withLock {
                val config = LockWallpaper.config.value
                if (!config.active) {
                    _current.value = null
                    return@withLock
                }
                if (_current.value?.key == key(config, w, h)) return@withLock
                load(app, config, w, h)?.let { _current.value = it }
            }
        }
    }

    fun warm(context: Context) = screen(context).let { warm(context, it.x, it.y) }

    private fun load(context: Context, config: LockWallpaperConfig, w: Int, h: Int): LockWallpaperImage? = try {
        val density = context.resources.displayMetrics.density
        finished(config, w, h, density)?.let { picture ->
            val soft = WallpaperPixels.blurred(picture, SOFT_BLUR_DP * density).asImageBitmap()
            // On the graphics chip alone, rather than there and in memory both.
            val sharp = picture.copy(Bitmap.Config.HARDWARE, false)?.also { picture.recycle() } ?: picture
            LockWallpaperImage(sharp.asImageBitmap(), soft, key(config, w, h))
        }
    } catch (e: OutOfMemoryError) {
        Log.w(TAG, "No room for the wallpaper", e)
        null
    }

    /** The finished picture, from disk or made now and put there. */
    private fun finished(config: LockWallpaperConfig, w: Int, h: Int, density: Float): Bitmap? {
        val file = File(LockWallpaper.folder(), "$SCREEN${key(config, w, h)}.png")
        if (file.isFile) BitmapFactory.decodeFile(file.path)?.let { return it }
        val picture = render(config, w, h, density) ?: return null
        val part = File(file.path + PART)
        try {
            // Losslessly: the photo has been compressed once already.
            val written = part.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (written) {
                LockWallpaper.folder().listFiles()?.forEach { if (it.name.startsWith(SCREEN) && it != part) it.delete() }
                part.renameTo(file)
            }
        } catch (e: IOException) {
            Log.w(TAG, "The finished wallpaper was not kept", e)
        } finally {
            part.delete()
        }
        return picture
    }

    private fun render(config: LockWallpaperConfig, w: Int, h: Int, density: Float): Bitmap? {
        val file = LockWallpaper.photoFile(config.photo ?: return null)
        val (photoW, photoH) = WallpaperPixels.size(file) ?: return null
        val framing = WallpaperGeometry.hold(config.framing, photoW, photoH, w, h)
        val photo = WallpaperPixels.decode(file, WallpaperGeometry.scale(photoW, photoH, w, h, framing.zoom)) ?: return null
        return WallpaperPixels.render(photo, framing, config.adjustments, w, h, density).also { photo.bitmap.recycle() }
    }

    private fun key(config: LockWallpaperConfig, w: Int, h: Int): String =
        Integer.toHexString(listOf(config.photo, config.framing, config.adjustments, w, h).hashCode()) + "-${w}x$h"

    /**
     * Makes the photo Android's own lock screen wallpaper, for whenever Hello
     * Music's lock screen is not the one showing. The home screen keeps its own.
     */
    suspend fun applyToSystem(context: Context, config: LockWallpaperConfig = LockWallpaper.config.value): SystemWallpaperResult =
        withContext(Dispatchers.IO) {
            val manager = WallpaperManager.getInstance(context)
            if (!manager.isWallpaperSupported || !manager.isSetWallpaperAllowed) return@withContext SystemWallpaperResult.NOT_ALLOWED
            try {
                val screen = screen(context)
                val picture = lock.withLock {
                    finished(config, screen.x, screen.y, context.resources.displayMetrics.density)
                } ?: return@withContext SystemWallpaperResult.FAILED
                val id = manager.setBitmap(picture, null, false, WallpaperManager.FLAG_LOCK)
                picture.recycle()
                if (id == 0) return@withContext SystemWallpaperResult.FAILED
                marks(context).edit().putInt(SYSTEM_ID, id).apply()
                SystemWallpaperResult.DONE
            } catch (_: SecurityException) {
                SystemWallpaperResult.NOT_ALLOWED
            } catch (e: IOException) {
                Log.w(TAG, "Android did not take the wallpaper", e)
                SystemWallpaperResult.FAILED
            } catch (e: OutOfMemoryError) {
                Log.w(TAG, "No room for the wallpaper", e)
                SystemWallpaperResult.FAILED
            }
        }

    /** Hands Android the changed photo, if the one on its lock screen came from here. */
    suspend fun refreshSystem(context: Context) {
        val ours = marks(context).getInt(SYSTEM_ID, 0)
        val there = withContext(Dispatchers.IO) {
            runCatching { WallpaperManager.getInstance(context).getWallpaperId(WallpaperManager.FLAG_LOCK) }.getOrNull()
        }
        if (ours != 0 && there == ours) applyToSystem(context)
    }

    /** Takes the photo off Android's lock screen again, unless someone has set another there since. */
    suspend fun removeFromSystem(context: Context) = withContext(Dispatchers.IO) {
        val ours = marks(context).getInt(SYSTEM_ID, 0)
        if (ours == 0) return@withContext
        runCatching {
            val manager = WallpaperManager.getInstance(context)
            if (manager.getWallpaperId(WallpaperManager.FLAG_LOCK) == ours) manager.clear(WallpaperManager.FLAG_LOCK)
        }.onFailure { Log.w(TAG, "The system wallpaper was not cleared", it) }
        marks(context).edit().remove(SYSTEM_ID).apply()
    }

    private const val SYSTEM_ID = "system_id"
    private fun marks(context: Context) = context.getSharedPreferences("lock_wallpaper_system", Context.MODE_PRIVATE)

    /** Lets go of the picture when the phone is short of memory; the next [warm] reads it back. */
    private fun trimWith(app: Context) {
        if (trims) return
        trims = true
        app.registerComponentCallbacks(object : ComponentCallbacks2 {
            override fun onConfigurationChanged(newConfig: Configuration) = Unit

            @Deprecated("Deprecated in Java")
            override fun onLowMemory() = Unit
            override fun onTrimMemory(level: Int) {
                if (level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE && !inUse) _current.value = null
            }
        })
    }

    /** The lock screen is drawing [current]. */
    @Volatile
    var inUse = false
}
