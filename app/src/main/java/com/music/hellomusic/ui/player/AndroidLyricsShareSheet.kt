package com.music.hellomusic.ui.player

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import com.music.hellomusic.ui.components.PillSegmentedControl
import java.io.File
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.hellomusic.data.settings.AppSettings
import com.music.hellomusic.ui.components.IosSwitch
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.music.hellomusic.R
import com.music.hellomusic.ui.haptics.Haptic
import com.music.hellomusic.ui.haptics.rememberHaptics
import com.music.hellomusic.ui.replay.ShareAction
import com.music.hellomusic.ui.replay.cacheForSharing
import com.music.hellomusic.ui.replay.saveToGallery
import com.music.hellomusic.ui.replay.sendIntent
import dev.chrisbanes.haze.HazeState
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.platform.LocalConfiguration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The picked lines, drawn, and the ways to send the picture: straight to an
 * Instagram story, to the gallery, or to any other app.
 *
 * Built on [PlayerDrawer] rather than on a `ModalBottomSheet` for the same reason
 * as every other sheet in this package: it is inside the player, which is itself
 * already a modal sheet, and nesting the two leaves the inner one with nothing
 * to be modal over. It also means this drawer gets the player's own frosted
 * material, the drag-to-dismiss gesture and the scrim fade for free.
 *
 * The render happens on a background dispatcher and the preview is a plain
 * `Image` of the result — no second layout pass, no offscreen Compose. Save and
 * Share draw the same layout again at up to twice the size, so what is written
 * out is what the preview showed, only sharper.
 */
@Composable
internal fun AndroidLyricsShareSheet(
    hazeState: HazeState,
    request: LyricsShareRequest,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()

    var image by remember(request) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(request) { mutableStateOf(false) }
    var saved by remember(request) { mutableStateOf(false) }
    // The 9:16 story is what these are mostly made for, so it is where the
    // sheet opens; the card cut to its lines is one tap away.
    var story by remember(request) { mutableStateOf(true) }
    // Remembered across shares: someone who takes the mark off wants it off.
    val showLogo by AppSettings.lyricsCardLogo.collectAsStateWithLifecycle()

    var background by remember(request) { mutableStateOf(ShareBackground.GRADIENT) }
    var asVideo by remember(request) { mutableStateOf(true) }
    val simple = background == ShareBackground.SIMPLE
    val timeline = remember(request) { shareTimeline(request.lines) }
    val videoPossible = timeline != null
    val isVideo = asVideo && timeline != null
    var saving by remember(request) { mutableStateOf(false) }
    var preparing by remember(request) { mutableStateOf(false) }

    var painter by remember(request) { mutableStateOf<LyricsCardPainter?>(null) }
    LaunchedEffect(request, story, showLogo, background, asVideo) {
        // The last picture stays up until the new one is ready: blanking it
        // made every change of a setting flash. No painter means "drawing".
        painter = null
        failed = false
        saved = false
        runCatching {
            val paint = lyricsCardPainter(context, request, story, showLogo, transparent = false, simple = simple)
            image = withContext(Dispatchers.Default) { paint.render(null) }
            painter = paint
        }.onFailure {
            // Another setting was tapped before this one was drawn: not a failure.
            if (it is CancellationException) throw it
            failed = true
        }
    }

    // One export per look, reused by Save and Share alike.
    var exporting by remember(request) { mutableStateOf(false) }
    var exported by remember(request) { mutableStateOf<Pair<Any, File>?>(null) }
    suspend fun videoFile(): File? {
        val look = listOf(background, story, showLogo)
        exported?.takeIf { it.first == look && it.second.exists() }?.let { return it.second }
        exporting = true
        return try {
            val overlay = lyricsCardPainter(context, request, story, showLogo, transparent = true, simple = simple)
            exportLyricsVideo(context, request, clip = null, painter = overlay, portrait = story, simple = simple)
                ?.also { exported = look to it }
        } finally {
            exporting = false
        }
    }
    val ready = image != null && painter != null && !exporting && !saving && !preparing
    suspend fun fullSizeImage(): Bitmap? = runCatching {
        renderLyricsShareExport(context, request, story, showLogo, simple)
    }.getOrNull()

    fun chooseApp(send: Intent) = context.startActivity(
        Intent.createChooser(send, context.getString(R.string.share_your_lyrics)),
    )

    PlayerDrawer(
        hazeState = hazeState,
        title = stringResource(R.string.lyrics_share_title),
        onDismiss = onDismiss,
        modifier = modifier,
        titleGap = 12.dp,
        // Tall enough that Save and Share are on screen without a scroll.
        maxHeight = (LocalConfiguration.current.screenHeightDp * DRAWER_SCREEN_SHARE).dp,
        lightFrost = true,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val bitmap = image
            // The card is only as tall as its lines, so the frame follows it:
            // a strip comes out wide, a full verse narrow. Sized off the
            // screen's height so the whole drawer, actions and all, fits.
            val ratio = bitmap?.let { it.width.toFloat() / it.height } ?: (9f / 16f)
            val previewH = (LocalConfiguration.current.screenHeightDp * PREVIEW_SCREEN_SHARE).dp
            val preview = Modifier
                .fillMaxWidth(0.92f)
                .wrapContentWidth()
                .height(previewH)
                .aspectRatio(ratio, matchHeightConstraintsFirst = true)
                .clip(RoundedCornerShape(18.dp))
            if (bitmap == null) {
                Box(
                    modifier = preview
                        .background(Color.Black.copy(alpha = 0.06f)),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(26.dp),
                        strokeWidth = 2.5.dp,
                        color = LightFrostInk.copy(alpha = 0.75f),
                    )
                }
            } else {
                Box(modifier = preview, contentAlignment = Alignment.Center) {
                    CardPreview(painter, bitmap, timeline.takeIf { isVideo }, Modifier.matchParentSize())
                    if (exporting || painter == null && !failed) ExportSpinner()
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PillSegmentedControl(
                    options = listOf(
                        stringResource(R.string.lyrics_share_format_story),
                        stringResource(R.string.lyrics_share_format_card),
                    ),
                    selectedIndex = if (story) 0 else 1,
                    onSelect = {
                        haptics.play(Haptic.Tap)
                        story = it == 0
                    },
                    lightSurface = true,
                    modifier = Modifier.weight(1f),
                )
                PillSegmentedControl(
                    options = listOf(
                        stringResource(R.string.lyrics_share_video),
                        stringResource(R.string.lyrics_share_image),
                    ),
                    selectedIndex = if (asVideo && videoPossible) 0 else 1,
                    onSelect = {
                        haptics.play(Haptic.Tap)
                        asVideo = it == 0
                    },
                    disabled = if (videoPossible) emptySet() else setOf(0),
                    lightSurface = true,
                    modifier = Modifier.weight(1f),
                )
            }

            PillSegmentedControl(
                options = ShareBackground.entries.map { it.label },
                selectedIndex = ShareBackground.entries.indexOf(background).coerceAtLeast(0),
                onSelect = {
                    haptics.play(Haptic.Tap)
                    background = ShareBackground.entries[it]
                },
                lightSurface = true,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(PlainFill)
                    .toggleable(
                        value = showLogo,
                        role = Role.Switch,
                        onValueChange = {
                            haptics.play(Haptic.Tap)
                            AppSettings.setLyricsCardLogo(it)
                        },
                    )
                    .padding(start = 18.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.lyrics_share_show_logo),
                    style = MaterialTheme.typography.bodyLarge,
                    color = LightFrostInk,
                    modifier = Modifier.weight(1f),
                )
                // The row is the toggle; the switch only shows its state.
                IosSwitch(checked = showLogo, onCheckedChange = null)
            }

            if (failed) {
                Text(
                    text = stringResource(R.string.couldnt_draw_picture),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
            }

            // Only for the 9:16 picture: a strip of a card is not a story.
            if (story) {
                ShareAction(
                    label = stringResource(R.string.lyrics_share_instagram),
                    icon = ImageVector.vectorResource(R.drawable.ic_instagram),
                    accent = false,
                    enabled = ready,
                    plainFill = LightFrostInk,
                    plainForeground = Color.White,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val drawn = image
                        if (drawn != null) {
                            haptics.play(Haptic.Tap)
                            failed = false
                            scope.launch {
                                // The picture at 1080×1920, a story's own size:
                                // anything larger Instagram only scales down again.
                                val file = if (isVideo) {
                                    videoFile()?.let { shareVideoIntent(context, it) }
                                } else {
                                    cacheForSharing(context, drawn, STORY_FILE_NAME)?.let(::sendIntent)
                                }
                                val media = file?.let { IntentCompat.getParcelableExtra(it, Intent.EXTRA_STREAM, Uri::class.java) }
                                if (file == null || media == null) {
                                    failed = true
                                    return@launch
                                }
                                val opened = instagramStoryIntent(context, media, file.type.orEmpty())
                                    ?.let { runCatching { context.startActivity(it) }.isSuccess } == true
                                if (!opened) {
                                    Toast.makeText(context, R.string.lyrics_share_no_instagram, Toast.LENGTH_SHORT).show()
                                    chooseApp(file)
                                }
                            }
                        }
                    },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ShareAction(
                    label = stringResource(R.string.save),
                    icon = Icons.Rounded.Download,
                    accent = false,
                    enabled = ready,
                    plainFill = PlainFill,
                    plainForeground = LightFrostInk,
                    modifier = Modifier.weight(1f),
                    // Once the file is in the gallery the button says so
                    // itself — a check and "Saved!" — so the line under the
                    // card does not have to. Until then it says it's working.
                    saved = saved,
                    savedLabel = stringResource(R.string.saved_bang),
                    busy = saving,
                    busyLabel = stringResource(R.string.lyrics_share_saving),
                    onClick = {
                        haptics.play(Haptic.Tap)
                        failed = false
                        saved = false
                        saving = true
                        scope.launch {
                            val done = try {
                                if (isVideo) {
                                    val video = videoFile()
                                    video != null && saveVideoToGallery(context, video, request.song.title)
                                } else {
                                    val full = fullSizeImage()
                                    full != null && saveToGallery(context, full, request.song.title, LYRICS_FILE_PREFIX)
                                }
                            } finally {
                                saving = false
                            }
                            if (!done) failed = true
                            saved = done
                        }
                    },
                )
                ShareAction(
                    label = stringResource(R.string.share),
                    icon = Icons.Rounded.IosShare,
                    accent = false,
                    enabled = ready,
                    // One solid button: Instagram's while it is there, else this one.
                    plainFill = if (story) PlainFill else LightFrostInk,
                    plainForeground = if (story) LightFrostInk else Color.White,
                    busy = preparing,
                    busyLabel = stringResource(R.string.share),
                    modifier = Modifier.weight(1f),
                    onClick = {
                        haptics.play(Haptic.Tap)
                        failed = false
                        preparing = true
                        scope.launch {
                            val send = try {
                                if (isVideo) {
                                    videoFile()?.let { shareVideoIntent(context, it) }
                                } else {
                                    fullSizeImage()
                                        ?.let { cacheForSharing(context, it, LYRICS_FILE_NAME) }
                                        ?.let(::sendIntent)
                                }
                            } finally {
                                preparing = false
                            }
                            if (send == null) {
                                failed = true
                                saved = false
                            } else {
                                chooseApp(send)
                            }
                        }
                    },
                )
            }
        }
    }
}

/**
 * Two names, deliberately not the Replay's.
 *
 * The cache name so a replay share and a lyrics share cannot overwrite each
 * other while the receiving app is still reading the first, and the gallery
 * prefix so a saved card in the pictures folder says which feature produced it.
 */
private const val LYRICS_FILE_NAME = "lyrics.png"

/** Instagram's copy, so a share to another app can't replace it mid-read. */
private const val STORY_FILE_NAME = "lyrics-story.png"

/**
 * What the words sit on: the song's colours — its artwork blurred for a story,
 * the player's own backdrop for a card — or a plain dark ground.
 */
private enum class ShareBackground(val label: String) {
    GRADIENT("Gradient"),
    SIMPLE("Simple"),
}

/** Over the preview while the video is being made. */
@Composable
private fun ExportSpinner() {
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(Color.Black.copy(alpha = 0.35f)),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(26.dp),
            strokeWidth = 2.5.dp,
            color = Color.White.copy(alpha = 0.85f),
        )
    }
}

/**
 * The card as the video will play it: [painter] drawn every frame at the
 * moment of the song the loop has reached — the syllable sweep, the lifts and
 * the held words, as in the player. The still [card] when there's no vocal to
 * follow, or until the painter is ready.
 */
@Composable
private fun CardPreview(
    painter: LyricsCardPainter?,
    card: Bitmap,
    timeline: ShareTimeline?,
    modifier: Modifier,
) {
    val description = stringResource(R.string.your_lyrics_card)
    if (painter == null || timeline == null) {
        Image(bitmap = card.asImageBitmap(), contentDescription = description, modifier = modifier)
        return
    }
    var elapsedMs by remember(painter, timeline) { mutableLongStateOf(0L) }
    LaunchedEffect(painter, timeline) {
        val start = withFrameMillis { it }
        val length = (timeline.durationMs + PREVIEW_REST_MS).coerceAtLeast(1L)
        while (true) withFrameMillis { elapsedMs = (it - start) % length }
    }
    Canvas(modifier.semantics { contentDescription = description }) {
        val at = timeline.trackMsAt(elapsedMs * 1000)
        val scale = size.width / painter.width
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            native.save()
            native.scale(scale, scale)
            painter.drawOn(native, at)
            native.restore()
        }
    }
}

/** How much of the screen the drawer may take: enough for every control. */
private const val DRAWER_SCREEN_SHARE = 0.92f

/** The preview's height, as a share of the screen's. */
private const val PREVIEW_SCREEN_SHARE = 0.39f

/** A beat on the finished verse before the preview loops back to the start. */
private const val PREVIEW_REST_MS = 1_200L

/** One fill for the sheet's plain controls on white frosted glass. */
private val PlainFill = Color.Black.copy(alpha = 0.06f)
private val LightFrostInk = Color(0xFF141416)
private const val LYRICS_FILE_PREFIX = "hellomusic-lyrics"
