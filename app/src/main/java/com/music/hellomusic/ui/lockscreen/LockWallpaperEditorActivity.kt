package com.music.hellomusic.ui.lockscreen

import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.music.hellomusic.R
import com.music.hellomusic.data.settings.AppSettings
import com.music.hellomusic.data.wallpaper.LockWallpaper
import com.music.hellomusic.data.wallpaper.LockWallpaperImages
import com.music.hellomusic.data.wallpaper.WallpaperFraming
import com.music.hellomusic.ui.theme.HelloMusicTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

/** The editor's pages of controls. */
enum class WallpaperEditorTab(val title: Int) {
    PHOTO(R.string.wallpaper_tab_photo),
    ADJUST(R.string.wallpaper_tab_adjust),
    CLOCK(R.string.wallpaper_tab_clock),
    GLASS(R.string.wallpaper_tab_glass),
    MUSIC(R.string.wallpaper_tab_music),
}

/**
 * The full-screen preview of Settings > Wallpaper. An activity rather than a
 * page of the app, because it has to fill the whole screen, bars and all, for
 * what is framed in it to be what the lock screen shows.
 */
class LockWallpaperEditorActivity : ComponentActivity() {
    private var draft by mutableStateOf<LockWallpaperDraft?>(null)
    private var loading by mutableStateOf(false)

    // Android's own photo picker: the gallery, its albums and any cloud photos
    // the phone has set up, with no permission to read the rest of them.
    private val photos = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let(::take) }

    // The files app, for photos the gallery does not know of.
    private val files = registerForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(::take) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        // Picking a photo can cost the app its place in memory, and the draft with it.
        draft = savedInstanceState?.getString(DRAFT)
            ?.let { runCatching { Json.decodeFromString<LockWallpaperDraft>(it) }.getOrNull() }
            ?: LockWallpaperDraft.current()
        val tab = WallpaperEditorTab.entries.getOrElse(intent.getIntExtra(TAB, 0)) { WallpaperEditorTab.PHOTO }
        if (savedInstanceState == null && intent.getBooleanExtra(PICK, false)) pick()
        setContent {
            val font by AppSettings.appFont.collectAsStateWithLifecycle()
            HelloMusicTheme(darkTheme = true, font = font) {
                LockWallpaperEditor(
                    draft = draft ?: return@HelloMusicTheme,
                    firstTab = tab,
                    loading = loading,
                    changed = draft != LockWallpaperDraft.current(),
                    onChange = { draft = it },
                    onPick = ::pick,
                    onBrowse = { runCatching { files.launch(arrayOf("image/*")) }.onFailure { say(R.string.wallpaper_no_picker) } },
                    onApply = ::apply,
                    onClose = ::finish,
                )
            }
        }
    }

    private fun pick() {
        runCatching { photos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
            .onFailure { say(R.string.wallpaper_no_picker) }
    }

    private fun take(uri: Uri) {
        loading = true
        lifecycleScope.launch {
            val name = LockWallpaperImages.import(applicationContext, uri)
            loading = false
            if (name == null) {
                say(R.string.wallpaper_photo_failed)
            } else {
                draft = draft?.let { it.copy(config = it.config.copy(photo = name, framing = WallpaperFraming())) }
            }
        }
    }

    private fun apply() {
        draft?.apply()
        LockWallpaperImages.warm(this)
        LockWallpaperService.startIfWanted(this)
        val app = applicationContext
        // Outlives this screen, which is on its way out.
        CoroutineScope(Dispatchers.Main).launch { LockWallpaperImages.refreshSystem(app) }
        say(if (LockScreenAccess.granted(this) || !LockWallpaper.active) R.string.wallpaper_applied else R.string.wallpaper_applied_needs_access)
        finish()
    }

    private fun say(text: Int) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        draft?.let { outState.putString(DRAFT, Json.encodeToString(LockWallpaperDraft.serializer(), it)) }
    }

    override fun onDestroy() {
        if (isFinishing) {
            val keep = setOfNotNull(LockWallpaper.config.value.photo)
            CoroutineScope(Dispatchers.IO).launch { LockWallpaperImages.tidy(keep) }
        }
        super.onDestroy()
    }

    companion object {
        private const val DRAFT = "draft"
        private const val TAB = "tab"
        private const val PICK = "pick"

        fun open(context: Context, tab: WallpaperEditorTab, pick: Boolean = false) {
            context.startActivity(
                Intent(context, LockWallpaperEditorActivity::class.java).putExtra(TAB, tab.ordinal).putExtra(PICK, pick),
            )
        }
    }
}
