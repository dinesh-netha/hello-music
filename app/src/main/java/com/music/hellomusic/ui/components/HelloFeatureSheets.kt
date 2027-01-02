package com.music.hellomusic.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.hellomusic.data.model.Song
import com.music.hellomusic.data.moments.BestMomentsAnalyzer
import com.music.hellomusic.data.moments.MomentAnalysisResult
import com.music.hellomusic.data.moments.MomentAudioBridge
import com.music.hellomusic.data.moments.MomentPlaybackSnapshot
import com.music.hellomusic.data.moments.MusicMoment
import com.music.hellomusic.data.moments.MusicMomentsRepository
import com.music.hellomusic.data.moments.RecommendedMoment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.music.hellomusic.data.offline.SmartOfflinePolicy
import com.music.hellomusic.data.offline.SmartStorageCap
import com.music.hellomusic.playback.AudioOutputRoute
import com.music.hellomusic.playback.AvSyncTimelineStore
import com.music.hellomusic.playback.DeviceEqProfileStore
import com.music.hellomusic.playback.HelloDjMode
import com.music.hellomusic.ui.icons.SfIcons
import com.music.hellomusic.ui.player.MusicVideoEngine
import com.music.hellomusic.ui.theme.ArtworkPalette

/**
 * In-place 3-dot menu picker for A/V Sync (+/- 50 ms nudge) and Report Wrong Video.
 */
@Composable
internal fun AvSyncMenuPicker(
    palette: ArtworkPalette,
    onBack: () -> Unit,
) {
    val offsetMs by MusicVideoEngine.avOffsetMs.collectAsStateWithLifecycle()
    val formatted = when {
        offsetMs > 0L -> "+${offsetMs} ms"
        else -> "${offsetMs} ms"
    }
    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().clickable(onClick = onBack).padding(vertical = 4.dp),
        ) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = palette.onBackground, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("A/V Sync & Video", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = palette.onBackground)
            Spacer(Modifier.weight(1f))
            Text(formatted, style = MaterialTheme.typography.labelLarge, color = palette.accent, fontWeight = FontWeight.Bold)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FrostedChipButton("-50 ms", Modifier.weight(1f)) { MusicVideoEngine.nudgeAvOffset(-AvSyncTimelineStore.STEP_MS) }
            FrostedChipButton("Reset", Modifier.weight(1f)) { MusicVideoEngine.resetAvOffset() }
            FrostedChipButton("+50 ms", Modifier.weight(1f)) { MusicVideoEngine.nudgeAvOffset(AvSyncTimelineStore.STEP_MS) }
        }
        FrostedChipButton("Report Wrong Video", Modifier.fillMaxWidth(), destructive = true) {
            MusicVideoEngine.reportWrongVideo()
            onBack()
        }
    }
}

/**
 * In-place 3-dot menu picker for saving & managing Music Moments for the current song.
 */
@Composable
internal fun MusicMomentsMenuPicker(
    song: Song,
    palette: ArtworkPalette,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { MusicMomentsRepository.init(context) }
    val allMoments by MusicMomentsRepository.moments.collectAsStateWithLifecycle()
    val songMoments = remember(allMoments, song.videoId) {
        allMoments.filter { it.videoId == song.videoId }
    }
    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().clickable(onClick = onBack).padding(vertical = 4.dp),
        ) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = palette.onBackground, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Music Moments", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = palette.onBackground)
        }
        FrostedChipButton("+ Capture Moment (Range)", Modifier.fillMaxWidth()) {
            MomentCaptureBus.open(song = song, positionMs = -1L, durationMs = 0L)
            onBack()
        }
        if (songMoments.isEmpty()) {
            Text(
                "No saved moments for this song yet.",
                style = MaterialTheme.typography.bodySmall,
                color = palette.onBackgroundVariant,
            )
        } else {
            songMoments.take(5).forEach { moment ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(moment.name, style = MaterialTheme.typography.bodyMedium, color = palette.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${moment.durationMs / 1000}s clip", style = MaterialTheme.typography.bodySmall, color = palette.onBackgroundVariant)
                    }
                    Text(
                        if (moment.isFavorite) "★" else "☆",
                        color = palette.accent,
                        modifier = Modifier.clickable { MusicMomentsRepository.toggleFavorite(moment.id) }.padding(horizontal = 8.dp),
                    )
                    Text(
                        "Delete",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFD32F2F),
                        modifier = Modifier.clickable { MusicMomentsRepository.deleteMoment(moment.id) }.padding(start = 6.dp),
                    )
                }
            }
        }
    }
}

data class MomentCaptureRequest(
    val song: Song,
    val positionMs: Long,
    val durationMs: Long,
)

object MomentCaptureBus {
    private val _pending = MutableStateFlow<MomentCaptureRequest?>(null)
    val pending: StateFlow<MomentCaptureRequest?> = _pending.asStateFlow()

    fun open(song: Song, positionMs: Long, durationMs: Long) {
        _pending.value = MomentCaptureRequest(
            song = song,
            positionMs = positionMs,
            durationMs = durationMs.coerceAtLeast(0L),
        )
    }

    fun dismiss() {
        _pending.value = null
    }
}

private fun formatMomentClock(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val m = totalSec / 60L
    val s = totalSec % 60L
    return "%d:%02d".format(m, s)
}

@Composable
fun SaveMusicMomentDialog(
    request: MomentCaptureRequest,
    actualDurationMs: Long,
    getCurrentPositionMs: () -> Long,
    onPreviewStart: (Long) -> Unit,
    onPreviewStop: () -> Unit,
    onSaved: (MusicMoment, Boolean) -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { MusicMomentsRepository.init(context) }

    val maxDur = listOf(actualDurationMs, request.durationMs)
        .firstOrNull { it > 5_000L } ?: 60_000L
    val liveStart = if (request.positionMs >= 0L) request.positionMs else getCurrentPositionMs()
    val defaultSpan = (25_000L).coerceAtMost((maxDur / 2L).coerceAtLeast(MusicMomentsRepository.MIN_DURATION_MS))
    val initialStart = liveStart.coerceIn(0L, (maxDur - MusicMomentsRepository.MIN_DURATION_MS).coerceAtLeast(0L))
    val initialEnd = (initialStart + defaultSpan).coerceAtMost(maxDur)

    var range by remember(request.song.videoId, maxDur) { mutableStateOf(initialStart.toFloat()..initialEnd.toFloat()) }
    var momentName by remember(request.song.videoId) { mutableStateOf("") }
    var userEditedName by remember(request.song.videoId) { mutableStateOf(false) }
    var loopAfterSaving by remember(request.song.videoId) { mutableStateOf(false) }
    var previewing by remember(request.song.videoId) { mutableStateOf(false) }
    var activeRecommendationRank by remember(request.song.videoId) { mutableStateOf<Int?>(null) }
    var playheadMs by remember(request.song.videoId) { mutableLongStateOf(initialStart) }

    var analysisResult by remember(request.song.videoId) {
        mutableStateOf(BestMomentsAnalyzer.cached(request.song.videoId))
    }
    var analyzing by remember(request.song.videoId) { mutableStateOf(analysisResult == null) }

    // Background audio & lyric analysis on Dispatchers.IO (never blocks UI thread).
    LaunchedEffect(request.song.videoId, maxDur) {
        if (analysisResult == null) {
            analyzing = true
            val computed = withContext(Dispatchers.IO) {
                runCatching {
                    val trackAnalysis = MomentAudioBridge.analysisProvider?.invoke(request.song.videoId)
                    val decodedBands = runCatching {
                        MomentAudioBridge.waveformProvider?.invoke(request.song.videoId, maxDur / 1000.0, 56)
                    }.getOrNull()
                    val lyrics = runCatching {
                        MomentAudioBridge.lyricsProvider?.invoke(request.song.videoId)
                    }.getOrNull().orEmpty()
                    val replayTimes = MusicMomentsRepository.momentsForSong(request.song.videoId).map { it.startMs }
                    BestMomentsAnalyzer.analyze(
                        trackId = request.song.videoId,
                        durationMs = maxDur,
                        analysis = trackAnalysis,
                        decodedBands = decodedBands,
                        lyrics = lyrics,
                        replayTimestampsMs = replayTimes,
                    )
                }.getOrNull()
            }
            analysisResult = computed
            analyzing = false
        }
    }

    val startMs = range.start.toLong().coerceIn(0L, maxDur)
    val endMs = range.endInclusive.toLong().coerceIn((startMs + MusicMomentsRepository.MIN_DURATION_MS).coerceAtMost(maxDur), maxDur)
    val durationSec = ((endMs - startMs) / 1000L).coerceAtLeast(1L)

    // Smoothly animated waveform selection bounds for one-tap Best Moment transitions.
    val animatedStartFrac by animateFloatAsState(
        targetValue = (startMs.toFloat() / maxDur.toFloat()).coerceIn(0f, 1f),
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioNoBouncy),
        label = "momentStartFrac",
    )
    val animatedEndFrac by animateFloatAsState(
        targetValue = (endMs.toFloat() / maxDur.toFloat()).coerceIn(0f, 1f),
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioNoBouncy),
        label = "momentEndFrac",
    )

    var pendingAutoPreviewJob by remember { mutableStateOf<Job?>(null) }

    fun cancelPendingPreview() {
        pendingAutoPreviewJob?.cancel()
        pendingAutoPreviewJob = null
    }

    fun startPreviewAt(targetStartMs: Long) {
        cancelPendingPreview()
        playheadMs = targetStartMs
        previewing = true
        onPreviewStart(targetStartMs)
    }

    fun stopPreviewNow() {
        cancelPendingPreview()
        if (previewing) {
            previewing = false
            onPreviewStop()
        }
    }

    DisposableEffect(request.song.videoId) {
        onDispose { cancelPendingPreview() }
    }

    // Track moving playhead and stop accurately at endMs.
    LaunchedEffect(previewing, startMs, endMs) {
        if (!previewing) return@LaunchedEffect
        while (previewing) {
            val pos = getCurrentPositionMs()
            playheadMs = pos.coerceIn(startMs, endMs)
            if (pos >= endMs) {
                previewing = false
                onPreviewStop()
                break
            }
            delay(80L)
        }
    }

    val shimmerTransition = rememberInfiniteTransition(label = "momentShimmer")
    val shimmerAlpha by shimmerTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.65f,
        animationSpec = infiniteRepeatable(tween(750, easing = LinearEasing), RepeatMode.Reverse),
        label = "momentShimmerAlpha",
    )

    Dialog(onDismissRequest = {
        stopPreviewNow()
        onCancel()
    }) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(Color.White.copy(alpha = 0.92f))
                .border(1.dp, Color.White.copy(alpha = 0.80f), RoundedCornerShape(28.dp))
                .padding(20.dp)
                .heightIn(max = 620.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Save moment", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Color(0xFF111111))
                    Text(
                        "${request.song.title} · ${request.song.artist}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF555555),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.08f))
                        .clickable {
                            stopPreviewNow()
                            onCancel()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color(0xFF111111), modifier = Modifier.size(18.dp))
                }
            }

            Spacer(Modifier.height(14.dp))

            // Real Audio Waveform (or honest shimmer / unavailable state — never fake math)
            val realWaveform = analysisResult?.waveformBins
            val recommendations = analysisResult?.recommendations.orEmpty()
            val playheadFrac = (playheadMs.toFloat() / maxDur.toFloat()).coerceIn(0f, 1f)

            if (analyzing) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.Black.copy(alpha = 0.06f * shimmerAlpha + 0.04f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Analyzing song waveform & best moments…", style = MaterialTheme.typography.labelMedium, color = Color(0xFF555555))
                }
            } else if (realWaveform != null) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(horizontal = 4.dp),
                ) {
                    val count = realWaveform.size
                    val step = size.width / count.toFloat()
                    val barWidth = (step * 0.54f).coerceAtLeast(2f)
                    val centerY = size.height / 2f

                    // Subtle markers for recommended moments along the bottom
                    recommendations.forEach { rec ->
                        val rStart = (rec.startMs.toFloat() / maxDur.toFloat()).coerceIn(0f, 1f) * size.width
                        val rEnd = (rec.endMs.toFloat() / maxDur.toFloat()).coerceIn(0f, 1f) * size.width
                        drawLine(
                            color = Color(0x55E06D53),
                            start = androidx.compose.ui.geometry.Offset(rStart, size.height - 2f),
                            end = androidx.compose.ui.geometry.Offset(rEnd, size.height - 2f),
                            strokeWidth = 3f,
                        )
                    }

                    realWaveform.forEachIndexed { idx, amp ->
                        val frac = idx.toFloat() / count.toFloat()
                        val inRange = frac in animatedStartFrac..animatedEndFrac
                        val barH = size.height * amp * 0.84f
                        val x = idx * step + (step - barWidth) / 2f
                        drawRoundRect(
                            color = if (inRange) Color(0xFFE06D53) else Color(0x38111111),
                            topLeft = androidx.compose.ui.geometry.Offset(x, centerY - barH / 2f),
                            size = androidx.compose.ui.geometry.Size(barWidth, barH),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(barWidth / 2f, barWidth / 2f),
                        )
                    }

                    // Start & End selection handles
                    val startX = size.width * animatedStartFrac
                    val endX = size.width * animatedEndFrac
                    drawLine(Color(0xFF111111), androidx.compose.ui.geometry.Offset(startX, 0f), androidx.compose.ui.geometry.Offset(startX, size.height), strokeWidth = 4f)
                    drawLine(Color(0xFF111111), androidx.compose.ui.geometry.Offset(endX, 0f), androidx.compose.ui.geometry.Offset(endX, size.height), strokeWidth = 4f)

                    // Moving playback indicator during preview
                    if (previewing) {
                        val playX = size.width * playheadFrac
                        drawLine(Color(0xFFD84315), androidx.compose.ui.geometry.Offset(playX, 0f), androidx.compose.ui.geometry.Offset(playX, size.height), strokeWidth = 3.5f)
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black.copy(alpha = 0.05f))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Text(
                        "Audio waveform unavailable for this stream — drag handles below to preview any timestamp.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF555555),
                    )
                }
            }

            // Draggable range handles with automatic preview on release or 350 ms stationary hold
            val safeSliderValue = range.start.coerceIn(0f, maxDur.toFloat())..
                range.endInclusive.coerceIn(range.start.coerceIn(0f, maxDur.toFloat()), maxDur.toFloat())
            RangeSlider(
                value = safeSliderValue,
                onValueChange = { next ->
                    val safeEnd = next.endInclusive
                        .coerceAtLeast(next.start + MusicMomentsRepository.MIN_DURATION_MS.toFloat())
                        .coerceAtMost(maxDur.toFloat())
                    val newRange = next.start.coerceAtLeast(0f)..safeEnd
                    range = newRange
                    activeRecommendationRank = null
                    // Pause previous preview immediately while dragging & prevent repeated seeking
                    if (previewing) {
                        previewing = false
                        onPreviewStop()
                    }
                    cancelPendingPreview()
                    // Optional 350 ms stationary hold auto-preview
                    val targetStart = newRange.start.toLong()
                    pendingAutoPreviewJob = scope.launch {
                        delay(350L)
                        startPreviewAt(targetStart)
                    }
                },
                onValueChangeFinished = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    startPreviewAt(range.start.toLong())
                },
                valueRange = 0f..maxDur.toFloat(),
                modifier = Modifier.fillMaxWidth(),
            )

            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatMomentClock(startMs), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Color(0xFF111111))
                Text("${durationSec}s", style = MaterialTheme.typography.labelMedium, color = Color(0xFF555555))
                Text(formatMomentClock(endMs), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Color(0xFF111111))
            }

            Spacer(Modifier.height(10.dp))

            // Manual Preview / Stop button preserved with smooth 120ms transition
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .clip(CircleShape)
                    .background(if (previewing) Color(0xFF111111) else Color.Black.copy(alpha = 0.08f))
                    .clickable {
                        if (previewing) stopPreviewNow() else startPreviewAt(startMs)
                    }
                    .padding(horizontal = 18.dp, vertical = 9.dp),
            ) {
                AnimatedContent(
                    targetState = previewing,
                    transitionSpec = { fadeIn(tween(120)) togetherWith fadeOut(tween(120)) },
                    label = "previewButtonMorph",
                ) { isPrev ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(
                            imageVector = if (isPrev) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPrev) "Stop preview" else "Preview",
                            tint = if (isPrev) Color.White else Color(0xFF111111),
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = if (isPrev) "Stop preview" else "Preview ${durationSec}s",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isPrev) Color.White else Color(0xFF111111),
                        )
                    }
                }
            }

            // BEST MOMENTS section directly below waveform/preview and above name field
            Spacer(Modifier.height(14.dp))
            Text(
                "BEST MOMENTS",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF666666),
            )
            Spacer(Modifier.height(6.dp))

            if (analyzing) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(3) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(72.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.Black.copy(alpha = 0.06f * shimmerAlpha + 0.03f)),
                        )
                    }
                }
            } else if (recommendations.isEmpty()) {
                Text(
                    "Smart suggestions unavailable for this track yet — adjust the handles above to preview any part.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF666666),
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    recommendations.take(3).forEach { rec ->
                        val isActive = activeRecommendationRank == rec.rank
                        BestMomentGlassCard(
                            moment = rec,
                            active = isActive,
                            playing = isActive && previewing,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                activeRecommendationRank = rec.rank
                                range = rec.startMs.toFloat()..rec.endMs.toFloat()
                                if (!userEditedName) {
                                    momentName = rec.label.displayName
                                }
                                startPreviewAt(rec.startMs)
                            },
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            OutlinedTextField(
                value = momentName,
                onValueChange = {
                    momentName = it
                    userEditedName = it.isNotBlank()
                },
                singleLine = true,
                placeholder = { Text("Guitar solo / Goosebumps BGM") },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(12.dp))

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Loop after saving", style = MaterialTheme.typography.bodyMedium, color = Color(0xFF111111), modifier = Modifier.weight(1f))
                Switch(checked = loopAfterSaving, onCheckedChange = { loopAfterSaving = it })
            }

            Spacer(Modifier.height(14.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .background(Color(0xFF111111))
                    .clickable {
                        stopPreviewNow()
                        val saved = MusicMomentsRepository.saveMoment(
                            videoId = request.song.videoId,
                            songTitle = request.song.title,
                            artist = request.song.artist,
                            thumbnailUrl = request.song.thumbnailUrl,
                            startMs = startMs,
                            endMs = endMs,
                            name = momentName.ifBlank { "Saved Moment" },
                        )
                        onSaved(saved, loopAfterSaving)
                    }
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("Save moment", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White)
            }
        }
    }
}

@Composable
private fun BestMomentGlassCard(
    moment: RecommendedMoment,
    active: Boolean,
    playing: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (active) Color(0x26E06D53) else Color.Black.copy(alpha = 0.055f))
            .border(
                width = if (active) 1.5.dp else 0.75.dp,
                color = if (active) Color(0xFFE06D53) else Color.Black.copy(alpha = 0.10f),
                shape = RoundedCornerShape(16.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "0${moment.rank}",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = if (active) Color(0xFFE06D53) else Color(0xFF666666),
            )
            Icon(
                imageVector = if (playing) Icons.Rounded.GraphicEq else Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = if (active) Color(0xFFE06D53) else Color(0xFF444444),
                modifier = Modifier.size(13.dp),
            )
        }
        Text(
            text = moment.label.displayName,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = Color(0xFF111111),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "${formatMomentClock(moment.startMs)}–${formatMomentClock(moment.endMs)}",
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFF444444),
            maxLines = 1,
        )
        Text(
            text = "${moment.durationSec}s",
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFF666666),
        )
    }
}

@Composable
fun MyMomentsDialog(
    onPlayMoment: ((MusicMoment) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { MusicMomentsRepository.init(context) }
    val moments by MusicMomentsRepository.moments.collectAsStateWithLifecycle()
    val activeLoop by MusicMomentsRepository.activeRepeatMoment.collectAsStateWithLifecycle()
    FrostedFeatureDialog(title = "My Moments [BETA]", subtitle = "${moments.size} saved timestamp clips", onDismiss = onDismiss) {
        if (activeLoop != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF111111))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Looping: ${activeLoop!!.name} (${formatMomentClock(activeLoop!!.startMs)}–${formatMomentClock(activeLoop!!.endMs)})",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "Stop",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFFF8A80),
                    modifier = Modifier.clickable { MusicMomentsRepository.setRepeatMoment(null) }.padding(start = 8.dp),
                )
            }
        }
        if (moments.isEmpty()) {
            Text(
                "Long-press the Now Playing progress bar (or open the 3-dot menu) to save favorite choruses and BGM clips.",
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFF444444),
            )
        } else {
            moments.forEach { m ->
                val isLoopingThis = activeLoop?.id == m.id
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isLoopingThis) Color(0x22111111) else Color.Black.copy(alpha = 0.06f))
                        .clickable {
                            MusicMomentsRepository.setRepeatMoment(m)
                            onPlayMoment?.invoke(m)
                            onDismiss()
                        }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(m.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Color(0xFF111111))
                        Text(
                            "${m.songTitle} • ${formatMomentClock(m.startMs)}–${formatMomentClock(m.endMs)} (${m.durationMs / 1000}s)",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF444444),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        if (isLoopingThis) "Looping" else "Play",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF111111),
                        modifier = Modifier.padding(horizontal = 6.dp),
                    )
                    Text(
                        if (m.isFavorite) "★" else "☆",
                        color = Color(0xFF111111),
                        modifier = Modifier.clickable { MusicMomentsRepository.toggleFavorite(m.id) }.padding(6.dp),
                    )
                    Text(
                        "Delete",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFD32F2F),
                        modifier = Modifier.clickable { MusicMomentsRepository.deleteMoment(m.id) }.padding(start = 4.dp),
                    )
                }
            }
        }
    }
}

/**
 * Modular overlay + active loop watcher hosted once at the app root so
 * MainActivity stays compact and never hits JVM method-size limits.
 */
@Composable
fun HelloMomentsOverlayHost(
    currentSong: Song?,
    getCurrentPositionMs: () -> Long,
    getCurrentDurationMs: () -> Long = { 0L },
    isPlaying: () -> Boolean = { false },
    onPlayMoment: (MusicMoment) -> Unit,
    onSeekTo: (Long) -> Unit,
    onPlay: () -> Unit = {},
    onPause: () -> Unit = {},
    showMyMoments: Boolean,
    onDismissMyMoments: () -> Unit,
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { MusicMomentsRepository.init(context) }

    val captureRequest by MomentCaptureBus.pending.collectAsStateWithLifecycle()
    val activeLoop by MusicMomentsRepository.activeRepeatMoment.collectAsStateWithLifecycle()

    // Snapshot original playback state when opening Save Moment so Cancel restores it cleanly.
    var savedSnapshot by remember { mutableStateOf<MomentPlaybackSnapshot?>(null) }
    LaunchedEffect(captureRequest?.song?.videoId) {
        if (captureRequest != null && savedSnapshot == null) {
            savedSnapshot = MomentPlaybackSnapshot(
                songVideoId = currentSong?.videoId,
                originalPositionMs = getCurrentPositionMs(),
                wasPlaying = isPlaying(),
                previousRepeatMoment = MusicMomentsRepository.activeRepeatMoment.value,
            )
        } else if (captureRequest == null) {
            savedSnapshot = null
        }
    }

    // Pause background repeat-moment watcher while Save Moment editor is open so it never interferes with preview.
    LaunchedEffect(activeLoop, currentSong?.videoId, captureRequest != null) {
        if (captureRequest != null) return@LaunchedEffect
        val loop = activeLoop ?: return@LaunchedEffect
        while (true) {
            if (currentSong?.videoId == loop.videoId) {
                val pos = getCurrentPositionMs()
                if (pos >= loop.endMs) {
                    onSeekTo(loop.startMs)
                }
            }
            delay(250L)
        }
    }

    captureRequest?.let { req ->
        SaveMusicMomentDialog(
            request = req,
            actualDurationMs = getCurrentDurationMs(),
            getCurrentPositionMs = getCurrentPositionMs,
            onPreviewStart = { startMs ->
                onSeekTo(startMs)
                onPlay()
            },
            onPreviewStop = { onPause() },
            onSaved = { saved, loop ->
                val snap = savedSnapshot
                savedSnapshot = null
                MomentCaptureBus.dismiss()
                if (loop) {
                    MusicMomentsRepository.setRepeatMoment(saved)
                    onSeekTo(saved.startMs)
                    onPlay()
                } else {
                    snap?.restore(onSeekTo, onPlay, onPause) { prev ->
                        MusicMomentsRepository.setRepeatMoment(prev)
                    }
                }
            },
            onCancel = {
                val snap = savedSnapshot
                savedSnapshot = null
                MomentCaptureBus.dismiss()
                snap?.restore(onSeekTo, onPlay, onPause) { prev ->
                    MusicMomentsRepository.setRepeatMoment(prev)
                }
            },
        )
    }
    if (showMyMoments) {
        MyMomentsDialog(onPlayMoment = onPlayMoment, onDismiss = onDismissMyMoments)
    }
}

@Composable
fun HelloDjAndSmartEqDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { DeviceEqProfileStore.init(context) }
    var selectedDj by remember { mutableStateOf(HelloDjMode.INTELLIGENT_AUTOMIX) }
    var selectedRoute by remember { mutableStateOf(AudioOutputRoute.BLUETOOTH_EARBUDS) }
    var profile by remember(selectedRoute) { mutableStateOf(DeviceEqProfileStore.getProfile(selectedRoute)) }

    FrostedFeatureDialog(title = "Hello DJ & Per-Device Smart EQ [BETA]", subtitle = "Transition style & per-route EQ", onDismiss = onDismiss) {
        Text("Hello DJ Mode", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Color(0xFF111111))
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HelloDjMode.entries.forEach { mode ->
                FrostedSelectPill(
                    label = "${mode.displayName} (${mode.defaultCrossfadeSec}s)",
                    selected = mode == selectedDj,
                    onClick = { selectedDj = mode },
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Text("Audio Output Route", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Color(0xFF111111))
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AudioOutputRoute.entries.forEach { route ->
                FrostedSelectPill(
                    label = route.displayName,
                    selected = route == selectedRoute,
                    onClick = {
                        selectedRoute = route
                        profile = DeviceEqProfileStore.getProfile(route)
                    },
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Spatial Audio on ${selectedRoute.displayName}", style = MaterialTheme.typography.bodyMedium, color = Color(0xFF111111))
                Text("Bass Boost: Level ${profile.bassBoostLevel}", style = MaterialTheme.typography.bodySmall, color = Color(0xFF444444))
            }
            Switch(
                checked = profile.spatialEnabled,
                onCheckedChange = { enabled ->
                    val updated = profile.copy(spatialEnabled = enabled)
                    profile = updated
                    DeviceEqProfileStore.saveProfile(updated)
                },
            )
        }
    }
}

@Composable
fun SmartOfflineCapDialog(onDismiss: () -> Unit) {
    var policy by remember { mutableStateOf(SmartOfflinePolicy(enabled = true, wifiOnly = true)) }
    FrostedFeatureDialog(title = "Smart Offline Music", subtitle = "Auto-downloads while protecting manual downloads", onDismiss = onDismiss) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Enable Smart Offline", modifier = Modifier.weight(1f), color = Color(0xFF111111))
            Switch(checked = policy.enabled, onCheckedChange = { policy = policy.copy(enabled = it) })
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Wi-Fi Only & Battery Guard (≥20%)", modifier = Modifier.weight(1f), color = Color(0xFF111111))
            Switch(checked = policy.wifiOnly, onCheckedChange = { policy = policy.copy(wifiOnly = it) })
        }
        Spacer(Modifier.height(10.dp))
        Text("Storage Cap", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Color(0xFF111111))
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SmartStorageCap.entries.forEach { cap ->
                FrostedSelectPill(
                    label = cap.displayName,
                    selected = policy.storageCapBytes == cap.bytes,
                    onClick = { policy = policy.copy(storageCapBytes = cap.bytes) },
                )
            }
        }
    }
}

@Composable
private fun FrostedFeatureDialog(
    title: String,
    subtitle: String,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(Color.White.copy(alpha = 0.90f))
                .border(1.dp, Color.White.copy(alpha = 0.75f), RoundedCornerShape(26.dp))
                .padding(20.dp)
                .heightIn(max = 520.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color(0xFF111111))
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Color(0xFF555555))
            Spacer(Modifier.height(14.dp))
            content()
            Spacer(Modifier.height(16.dp))
            FrostedChipButton("Done", Modifier.fillMaxWidth()) { onDismiss() }
        }
    }
}

@Composable
private fun FrostedSelectPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) Color(0xFF111111) else Color.Black.copy(alpha = 0.08f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) Color.White else Color(0xFF111111),
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        )
    }
}

@Composable
private fun FrostedChipButton(
    label: String,
    modifier: Modifier = Modifier,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (destructive) Color(0x1FD32F2F) else Color.Black.copy(alpha = 0.08f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = if (destructive) Color(0xFFD32F2F) else Color(0xFF111111),
        )
    }
}
