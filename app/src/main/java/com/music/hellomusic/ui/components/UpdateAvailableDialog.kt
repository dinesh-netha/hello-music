package com.music.hellomusic.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.music.hellomusic.R
import com.music.hellomusic.data.AppUpdateChecker
import com.music.hellomusic.data.settings.AppSettings
import com.music.hellomusic.ui.components.backdrop.Backdrop
import com.music.hellomusic.ui.components.backdrop.backdrops.SnapshotBackdrop
import com.music.hellomusic.ui.components.backdrop.drawBackdrop
import com.music.hellomusic.ui.components.backdrop.effects.blur
import com.music.hellomusic.ui.components.backdrop.effects.colorControls
import kotlinx.coroutines.delay

/** UIAlertController's own metrics: fixed narrow width, 14pt corner, 44pt rows. */
internal val ALERT_WIDTH = 270.dp
internal val ALERT_CORNER = 14.dp
internal val ACTION_HEIGHT = 44.dp

/**
 * The dim behind the alert. Flat on purpose — the glass is the card, and
 * blurring the wallpaper *behind* it too leaves nothing for the card to be
 * frosted against, which is what made this read as a grey box before.
 */
internal val SCRIM_COLOR = Color.Black.copy(alpha = 0.28f)

// The update card: white frosted glass with black type, in both themes.
private val CARD_WHITE = Color.White
private val TEXT = Color(0xFF111113)
private val TEXT_MUTED = TEXT.copy(alpha = 0.62f)
private val RULE = Color.Black.copy(alpha = 0.13f)
private val ERROR_TEXT = Color(0xFFB3261E)
private val CARD_SHAPE = RoundedCornerShape(16.dp)
private val CARD_MAX_WIDTH = 290.dp
private val CARD_INSET = 16.dp
private val CARD_ACTION_HEIGHT = 46.dp
/** The notes scroll past this, so the two actions never leave the screen. */
private val NOTES_MAX_HEIGHT = 300.dp
/** How much of the card is white: enough to read over dark art, little enough to let its colour through. */
private const val CARD_FROST_ALPHA = 0.74f
/** The same over the dark theme, whose black pages would otherwise turn the white glass grey. */
private const val CARD_FROST_ALPHA_DARK = 0.84f
private const val CARD_BACKDROP_SCALE = 0.25f
/** How often the still under the card is retaken, for a home page still filling in behind it. */
private const val FROST_REFRESH_MS = 1_000L

/**
 * The update popup: Apple's "Software Update" alert in white frosted glass,
 * over the dimmed app.
 *
 * Top to bottom: the title and the version on offer; the release's picture,
 * title, description and features, scrolling when they are long; then Download
 * Now (progress while it downloads, then Install Now) and Remind Me Later.
 *
 * A mandatory update has no Remind Me Later and ignores taps outside: the only
 * way on is to update.
 *
 * Frosted over [backdrop], a still of the page under it, blurred with its
 * colour drawn up. Solid under "Reduce dynamic blur", and before Android 12,
 * which cannot blur it.
 */
@Composable
fun UpdateAvailableDialog(
    update: AppUpdateChecker.UpdateInfo,
    backdrop: SnapshotBackdrop,
    onRemindLater: () -> Unit,
    onUpdateNow: () -> Unit,
    onCancelDownload: () -> Unit,
    onOpenReleasePage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val state by AppUpdateChecker.download.collectAsStateWithLifecycle()
    val frosted = !reduceDynamicBlur && isGlassSupported()
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    if (frosted) {
        LaunchedEffect(backdrop) {
            while (true) {
                backdrop.capture()
                delay(FROST_REFRESH_MS)
            }
        }
        DisposableEffect(backdrop) { onDispose { backdrop.release() } }
    }

    // Enter on first composition; on the way out, play the exit, then report
    // the choice — so the card animates away instead of vanishing.
    val visible = remember { MutableTransitionState(false).apply { targetState = true } }
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun leave(action: () -> Unit) {
        if (pending != null) return
        pending = action
        visible.targetState = false
    }
    LaunchedEffect(visible.isIdle, visible.currentState) {
        if (visible.isIdle && !visible.currentState) pending?.let { pending = null; it() }
    }

    val scrimAlpha by animateFloatAsState(if (visible.targetState) SCRIM_COLOR.alpha else 0f, tween(220), label = "scrim")
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = scrimAlpha))
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                // Outside the card reads as Remind Me Later; a mandatory update stays put.
                onClick = { if (!update.mandatory) leave(onRemindLater) },
            )
            .systemBarsPadding()
            .padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedVisibility(
            visibleState = visible,
            // UIAlertController's own entrance: it settles inwards, from slightly large.
            enter = fadeIn(tween(200)) +
                scaleIn(spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow), initialScale = 1.12f),
            exit = fadeOut(tween(160)) + scaleOut(tween(180), targetScale = 0.96f),
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = CARD_MAX_WIDTH)
                    .fillMaxWidth()
                    .then(
                        if (frosted) {
                            Modifier.cardFrost(backdrop, CARD_SHAPE, if (dark) CARD_FROST_ALPHA_DARK else CARD_FROST_ALPHA)
                        } else {
                            Modifier.clip(CARD_SHAPE).background(CARD_WHITE)
                        },
                    )
                    .border(0.5.dp, Color.White.copy(alpha = 0.55f), CARD_SHAPE)
                    // Swallow taps so touching the card never reaches the scrim.
                    .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }, onClick = {}),
            ) {
                Header(update, state)
                Notes(update, Modifier.weight(1f, fill = false))
                Actions(
                    update = update,
                    state = state,
                    onUpdateNow = onUpdateNow,
                    onCancelDownload = onCancelDownload,
                    onOpenReleasePage = onOpenReleasePage,
                    onRemindLater = { leave(onRemindLater) },
                )
            }
        }
    }
}

/** What is behind the card, blurred and with its colour drawn up, under a thin white. */
private fun Modifier.cardFrost(backdrop: Backdrop, shape: Shape, white: Float): Modifier = drawBackdrop(
    backdrop = backdrop,
    shape = { shape },
    effects = {
        colorControls(saturation = 1.85f)
        blur(LIQUID_GLASS_BACKDROP_BLUR.toPx() * CARD_BACKDROP_SCALE)
    },
    highlight = null,
    shadow = null,
    onDrawSurface = {
        // Nearly solid until the still is in, so the page is never seen sharp through the card.
        val waiting = (backdrop as? SnapshotBackdrop)?.hasStill == false
        drawRect(CARD_WHITE.copy(alpha = if (waiting) 0.94f else white))
    },
    backdropScale = CARD_BACKDROP_SCALE,
)

@Composable
private fun Header(update: AppUpdateChecker.UpdateInfo, state: AppUpdateChecker.DownloadState) {
    Column(
        Modifier.fillMaxWidth().padding(start = CARD_INSET, end = CARD_INSET, top = 20.dp, bottom = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            stringResource(R.string.software_update),
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.W600),
            color = TEXT,
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(
                when (state) {
                    is AppUpdateChecker.DownloadState.Downloading -> R.string.update_downloading_body
                    is AppUpdateChecker.DownloadState.Ready -> R.string.update_ready_body
                    is AppUpdateChecker.DownloadState.Failed -> R.string.update_failed_body
                    AppUpdateChecker.DownloadState.Idle -> R.string.update_available_body
                },
                update.version,
            ),
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 17.sp),
            color = TEXT,
            textAlign = TextAlign.Center,
        )
        if (update.mandatory) {
            Text(
                stringResource(R.string.update_required_body),
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp),
                color = TEXT_MUTED,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** "What's new": the release's picture, title, description and features, whichever it has. */
@Composable
private fun Notes(update: AppUpdateChecker.UpdateInfo, modifier: Modifier) {
    val description = update.description.orEmpty()
    if (update.imageUrl == null && update.title.isBlank() && description.isBlank() && update.features.isEmpty()) return
    // A picture that can't be fetched leaves no hole in the card.
    var pictureFailed by remember(update.imageUrl) { mutableStateOf(false) }
    Rule(Modifier.padding(horizontal = CARD_INSET))
    Column(
        modifier
            .heightIn(max = NOTES_MAX_HEIGHT)
            .verticalScroll(rememberScrollState())
            .padding(start = CARD_INSET, end = CARD_INSET, top = 12.dp, bottom = 16.dp),
    ) {
        Text(
            stringResource(R.string.whats_new),
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.W400),
            color = TEXT_MUTED,
        )
        if (update.imageUrl != null && !pictureFailed) {
            AsyncImage(
                model = update.imageUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onError = { pictureFailed = true },
                modifier = Modifier
                    .padding(top = 6.dp)
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.06f)),
            )
        }
        if (update.title.isNotBlank()) {
            Text(
                update.title,
                modifier = Modifier.padding(top = 14.dp),
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 21.sp, lineHeight = 26.sp, fontWeight = FontWeight.W600),
                color = TEXT.copy(alpha = 0.82f),
            )
        }
        if (description.isNotBlank()) {
            NoteText(description, Modifier.padding(top = 8.dp))
        }
        update.features.forEach { NoteText("•  $it", Modifier.padding(top = 6.dp)) }
    }
}

@Composable
private fun NoteText(text: String, modifier: Modifier) {
    Text(
        text,
        modifier = modifier,
        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 20.sp),
        color = TEXT,
    )
}

@Composable
private fun Actions(
    update: AppUpdateChecker.UpdateInfo,
    state: AppUpdateChecker.DownloadState,
    onUpdateNow: () -> Unit,
    onCancelDownload: () -> Unit,
    onOpenReleasePage: () -> Unit,
    onRemindLater: () -> Unit,
) {
    if (state is AppUpdateChecker.DownloadState.Failed) {
        Rule()
        Text(
            state.message,
            modifier = Modifier.fillMaxWidth().padding(horizontal = CARD_INSET, vertical = 10.dp),
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp),
            color = ERROR_TEXT,
            textAlign = TextAlign.Center,
        )
    }
    if (state is AppUpdateChecker.DownloadState.Downloading) {
        // The rule above the actions fills up as the download comes in.
        val fraction by animateFloatAsState(state.fraction, label = "download")
        Box(Modifier.fillMaxWidth().height(2.dp).background(RULE)) {
            Box(Modifier.fillMaxWidth(fraction).height(2.dp).background(TEXT))
        }
        CardAction(stringResource(R.string.update_downloading_percent, (state.fraction * 100).toInt()), onClick = null)
        Rule()
        CardAction(stringResource(R.string.cancel), onCancelDownload)
        return
    }
    Rule()
    CardAction(
        stringResource(
            when (state) {
                is AppUpdateChecker.DownloadState.Ready -> R.string.install_now
                is AppUpdateChecker.DownloadState.Failed -> R.string.try_again
                else -> R.string.download_now
            },
        ),
        onUpdateNow,
    )
    if (state is AppUpdateChecker.DownloadState.Failed && update.apkUrl != null) {
        Rule()
        CardAction(stringResource(R.string.update_browser_download), onOpenReleasePage)
    }
    if (!update.mandatory) {
        Rule()
        CardAction(stringResource(R.string.remind_me_later), onRemindLater)
    }
}

/** A full-width text row, black on the glass; null [onClick] is a label, not a button. */
@Composable
private fun CardAction(label: String, onClick: (() -> Unit)?) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        Modifier
            .fillMaxWidth()
            .height(CARD_ACTION_HEIGHT)
            .background(if (pressed) Color.Black.copy(alpha = 0.08f) else Color.Transparent)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = onClick != null,
                onClick = { onClick?.invoke() },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, fontWeight = FontWeight.W400),
            color = if (onClick != null) TEXT else TEXT_MUTED,
        )
    }
}

/** [AlertRule] in the card's own black: the theme's onSurface is white in the dark one. */
@Composable
private fun Rule(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(0.5.dp).background(RULE))
}

/**
 * Full-bleed action row. Tinted rather than filled, so the two read as equals
 * in weight and only the font differentiates the default action — the alert's
 * whole point is that neither choice is a trap.
 *
 * [destructive] is the one exception to that: an action that deletes something
 * is red in this lineage, because the point there *is* to break the symmetry.
 * It stays a plain row rather than a filled button, so it reads as a warning
 * and not as the thing to press.
 */
@Composable
internal fun AlertAction(
    label: String,
    emphasised: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
    destructive: Boolean = false,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(ACTION_HEIGHT)
            // iOS washes the whole row instead of drawing a ripple inside it.
            .background(
                if (pressed) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f) else Color.Transparent,
            )
            .clickable(
                enabled = enabled,
                indication = null,
                interactionSource = interactionSource,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontSize = 17.sp,
                fontWeight = if (emphasised) FontWeight.W600 else FontWeight.W400,
            ),
            color = (if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                .copy(alpha = if (enabled) 1f else 0.4f),
        )
    }
}

/** Hairline separator — [HorizontalDivider][androidx.compose.material3.HorizontalDivider]'s 1dp reads as a bar at this scale. */
@Composable
internal fun AlertRule(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(0.5.dp)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)),
    )
}
