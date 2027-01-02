package com.music.hellomusic.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.google.zxing.RGBLuminanceSource
import com.music.hellomusic.R
import com.music.hellomusic.data.listentogether.JamInviteLink
import com.music.hellomusic.data.listentogether.ParsedJamInvite
import com.music.hellomusic.data.listentogether.PartyQrDecoder
import com.music.hellomusic.ui.components.LocalAppBackdrop
import com.music.hellomusic.ui.components.LocalLiquidGlassEnabled
import com.music.hellomusic.ui.components.backdrop.backdrops.layerBackdrop
import com.music.hellomusic.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.music.hellomusic.ui.components.isGlassSupported
import com.music.hellomusic.ui.components.liquidGlass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The picker grants access to one image. No storage permission, file copy or network upload. */
private fun readPhoto(context: Context, uri: Uri): String? {
    val opts = BitmapFactory.Options().apply {
        inJustDecodeBounds = true
        inSampleSize = 1
    }
    fun decode() = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    decode()
    val edge = maxOf(opts.outWidth, opts.outHeight)
    if (edge <= 0) return null
    while (edge / opts.inSampleSize > 2048) opts.inSampleSize *= 2
    opts.inJustDecodeBounds = false
    val photo = decode() ?: return null
    return try {
        val w = photo.width
        val h = photo.height
        val pixels = IntArray(w * h)
        photo.getPixels(pixels, 0, w, 0, 0, w, h)
        PartyQrDecoder.read(RGBLuminanceSource(w, h, pixels))
    } finally {
        photo.recycle()
    }
}

@Composable
internal fun PartyQrScanner(
    onInvite: (ParsedJamInvite) -> Unit,
    onManual: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val permission = Manifest.permission.CAMERA
    fun granted() = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    var resumed by remember { mutableStateOf(false) }
    var allowed by remember { mutableStateOf(granted()) }
    var picking by remember { mutableStateOf(false) }
    var flash by remember { mutableStateOf(false) }
    var torch by remember { mutableStateOf(false) }
    var error by remember { mutableIntStateOf(0) }
    var scanned by remember { mutableStateOf<ParsedJamInvite?>(null) }
    val deliver by rememberUpdatedState(onInvite)
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        allowed = it
        error = if (it) 0 else R.string.party_scan_denied
    }

    LifecycleResumeEffect(Unit) {
        allowed = granted()
        if (allowed && error == R.string.party_scan_denied) error = 0
        resumed = true
        onPauseOrDispose {
            resumed = false
            torch = false
        }
    }
    LaunchedEffect(Unit) { if (!granted()) request.launch(permission) }

    fun accept(value: String?) {
        if (scanned != null) return
        torch = false
        val invite = value?.let(JamInviteLink::parseQr)
        if (invite != null) scanned = invite
        else error = if (value == null) R.string.party_scan_no_qr else R.string.party_scan_invalid
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) picking = false
        else scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching { readPhoto(context, uri) }.getOrNull()
            }
            picking = false
            accept(text)
        }
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val view = LocalView.current
        DisposableEffect(view) {
            val window = (view.parent as? DialogWindowProvider)?.window
            window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            onDispose { }
        }
        val live = resumed && allowed && !picking && scanned == null && error == 0
        // This dialog has a separate window. Sample its preview, never the page underneath it.
        val cameraBackdrop = rememberLayerBackdrop()
        CompositionLocalProvider(LocalAppBackdrop provides cameraBackdrop) {
            BoxWithConstraints(
                Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF222833), Color(0xFF080A0F)))),
            ) {
                val wide = maxWidth > maxHeight
                val capture = isGlassSupported() && LocalLiquidGlassEnabled.current
                Box(if (capture) Modifier.fillMaxSize().layerBackdrop(cameraBackdrop) else Modifier.fillMaxSize()) {
                    if (live) {
                        PartyQrCamera(
                            torch = torch,
                            onFlashAvailable = { flash = it },
                            onCode = { if (!picking && resumed) accept(it) },
                            onUnavailable = { if (!picking) error = R.string.party_scan_unavailable },
                            modifier = Modifier.fillMaxSize(),
                        )
                        ScanOverlay(wide)
                    }
                }

                scanned?.let { invite ->
                    val scale = remember { Animatable(0f) }
                    LaunchedEffect(invite) {
                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        scale.animateTo(1f, tween(240))
                        delay(220)
                        deliver(invite)
                    }
                    val success = stringResource(R.string.party_scan_success)
                    Box(Modifier.align(Alignment.Center).scale(scale.value).size(104.dp).glass(CircleShape),
                        contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Check, success, Modifier.size(54.dp), tint = Color(0xFF126044))
                    }
                    return@BoxWithConstraints
                }

                Row(
                    Modifier.fillMaxWidth().safeDrawingPadding().padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    IconButton(onClick = onClose, modifier = Modifier.glass(CircleShape)) {
                        Icon(Icons.Rounded.Close, stringResource(R.string.close), tint = Color.Black)
                    }
                    if (flash && live) {
                        IconButton(onClick = { torch = !torch }, modifier = Modifier.glass(CircleShape)) {
                            Icon(
                                if (torch) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff,
                                stringResource(if (torch) R.string.party_scan_torch_off else R.string.party_scan_torch_on),
                                tint = Color.Black,
                            )
                        }
                    }
                }

                val position = if (wide) Alignment.CenterEnd else Alignment.BottomCenter
                Column(
                    Modifier.align(position).safeDrawingPadding()
                        .padding(horizontal = 16.dp, vertical = 16.dp)
                        .then(if (wide) Modifier.fillMaxWidth(0.45f).fillMaxHeight().padding(top = 52.dp)
                              else Modifier.widthIn(max = 430.dp).fillMaxWidth().heightIn(max = maxHeight * 0.46f))
                        .glass(RoundedCornerShape(28.dp))
                        .verticalScroll(rememberScrollState()).padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        stringResource(if (error != 0) error else R.string.party_scan_hint),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, color = Color(0xFF121417),
                    )
                    Spacer(Modifier.height(10.dp))
                    if (error != 0 && !picking) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = {
                                error = 0
                                if (!granted()) request.launch(permission)
                            }) { Text(stringResource(R.string.retry), color = Color.Black) }
                            if (!allowed) TextButton(onClick = {
                                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:${context.packageName}")))
                            }) { Text(stringResource(R.string.party_scan_settings), color = Color.Black) }
                        }
                    }
                    if (picking) {
                        CircularProgressIndicator(Modifier.size(32.dp), color = Color.Black)
                    } else {
                        Button(
                            onClick = {
                                torch = false
                                picking = true
                                runCatching {
                                    gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                }.onFailure { picking = false; error = R.string.party_scan_no_qr }
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF141517), contentColor = Color.White),
                        ) {
                            Icon(Icons.Rounded.PhotoLibrary, null, Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.party_scan_gallery))
                        }
                    }
                    TextButton(onClick = onManual, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.party_scan_manual), color = Color.Black)
                    }
                }
            }
        }
    }
}

@Composable
private fun Modifier.glass(shape: CornerBasedShape): Modifier {
    val frosted = isGlassSupported() && LocalLiquidGlassEnabled.current
    val base = if (frosted) liquidGlass(shape, surfaceTint = Color.White.copy(alpha = 0.48f)) else this
    val colors = if (frosted) listOf(Color(0xCBFFFFFF), Color(0xA4E9EDF4))
                 else listOf(Color(0xF9FFFFFF), Color(0xDDE9EDF4))
    return base.clip(shape).background(Brush.linearGradient(colors))
        .border(1.dp, Color.White.copy(alpha = 0.84f), shape)
}

@Composable
private fun ScanOverlay(wide: Boolean) {
    val transition = rememberInfiniteTransition(label = "Scan")
    val line by transition.animateFloat(
        0f, 1f, infiniteRepeatable(tween(1600), RepeatMode.Reverse), label = "Scan line",
    )
    Canvas(Modifier.fillMaxSize()) {
        val side = if (wide) minOf(size.width * 0.40f, size.height * 0.65f)
                   else minOf(size.width * 0.76f, size.height * 0.42f)
        val center = Offset(size.width * if (wide) 0.26f else 0.50f, size.height * if (wide) 0.56f else 0.39f)
        val half = side / 2
        val x = center.x - half
        val y = center.y - half
        val radius = 24.dp.toPx()
        val frame = Path().apply {
            addRoundRect(RoundRect(x, y, x + side, y + side, CornerRadius(radius)))
        }
        clipPath(frame, ClipOp.Difference) { drawRect(Color.Black.copy(alpha = 0.62f)) }
        val corner = Path().apply {
            moveTo(x, y + side * 0.18f)
            lineTo(x, y + radius)
            quadraticTo(x, y, x + radius, y)
            lineTo(x + side * 0.18f, y)
        }
        repeat(4) { i ->
            rotate(i * 90f, center) {
                drawPath(corner, Color.White, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round))
            }
        }
        val lineY = y + radius + line * (side - 2 * radius)
        drawLine(
            Brush.horizontalGradient(listOf(Color.Transparent, Color.White, Color.Transparent), x, x + side),
            Offset(x, lineY), Offset(x + side, lineY), strokeWidth = 3.dp.toPx(),
        )
    }
}
