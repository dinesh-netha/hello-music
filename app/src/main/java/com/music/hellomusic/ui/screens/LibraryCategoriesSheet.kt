package com.music.hellomusic.ui.screens

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.hellomusic.R
import com.music.hellomusic.data.settings.LibraryPins
import com.music.hellomusic.ui.components.IosSwitch
import com.music.hellomusic.ui.haptics.Haptic
import com.music.hellomusic.ui.haptics.rememberHaptics
import com.music.hellomusic.ui.icons.SfIcons
import org.jetbrains.compose.resources.painterResource
import kotlin.math.roundToInt

/** Which of the Library's [categories] show, and in what order. Every change is kept as it is made. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryCategoriesSheet(categories: List<LibraryCategory>, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp)) {
            Text(
                text = stringResource(R.string.edit_categories),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(horizontal = LIBRARY_GUTTER).padding(bottom = 10.dp),
            )
            CategoryList(categories)
        }
    }
}

private val ROW = 54.dp

@Composable
internal fun CategoryList(categories: List<LibraryCategory>) {
    val hidden by LibraryPins.hiddenCategories.collectAsStateWithLifecycle()
    val haptics = rememberHaptics()
    val current by rememberUpdatedState(categories)
    var dragged by remember { mutableStateOf<String?>(null) }
    var drag by remember { mutableFloatStateOf(0f) }

    fun move(from: Int, to: Int) {
        if (from !in current.indices || to !in current.indices || from == to) return
        LibraryPins.setCategoryOrder(current.map { it.id }.toMutableList().apply { add(to, removeAt(from)) })
    }

    Box(Modifier.fillMaxWidth().height(ROW * categories.size)) {
        categories.forEachIndexed { index, category ->
            key(category.id) {
                val lifted = dragged == category.id
                val slot by animateDpAsState(ROW * index, label = "categorySlot")
                val lift by animateFloatAsState(if (lifted) 1.02f else 1f, label = "categoryLift")
                val up = stringResource(R.string.move_up)
                val down = stringResource(R.string.move_down)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .zIndex(if (lifted) 1f else 0f)
                        .offset { IntOffset(0, if (lifted) (ROW.toPx() * index + drag).roundToInt() else slot.roundToPx()) }
                        .fillMaxWidth()
                        .height(ROW)
                        .padding(horizontal = LIBRARY_GUTTER - 8.dp)
                        .graphicsLayer {
                            scaleX = lift
                            scaleY = lift
                        }
                        .background(
                            if (lifted) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent,
                            RoundedCornerShape(12.dp),
                        )
                        .padding(horizontal = 8.dp)
                        .semantics {
                            customActions = buildList {
                                if (index > 0) add(CustomAccessibilityAction(up) { move(index, index - 1); true })
                                if (index < categories.lastIndex) add(CustomAccessibilityAction(down) { move(index, index + 1); true })
                            }
                        },
                ) {
                    val tint = MaterialTheme.colorScheme.onBackground
                    if (category.logo != null) {
                        Icon(painterResource(category.logo!!), null, Modifier.size(22.dp), tint)
                    } else {
                        Icon(category.icon, null, Modifier.size(22.dp), tint)
                    }
                    Spacer(Modifier.width(14.dp))
                    Text(
                        text = category.title,
                        style = MaterialTheme.typography.bodyLarge,
                        color = tint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IosSwitch(
                        checked = category.id !in hidden,
                        onCheckedChange = { LibraryPins.setCategoryHidden(category.id, !it) },
                        modifier = Modifier.semantics { contentDescription = category.title },
                    )
                    Box(
                        Modifier
                            .padding(start = 6.dp)
                            .size(48.dp)
                            .pointerInput(category.id) {
                                detectDragGestures(
                                    onDragStart = {
                                        drag = 0f
                                        dragged = category.id
                                        haptics.play(Haptic.Tap)
                                    },
                                    onDrag = { change, amount ->
                                        change.consume()
                                        drag += amount.y
                                        // Taken a row at a time, the others closing up as it goes.
                                        val from = current.indexOfFirst { it.id == category.id }
                                        val to = (from + (drag / ROW.toPx()).roundToInt()).coerceIn(0, current.lastIndex)
                                        if (to != from) {
                                            move(from, to)
                                            drag -= (to - from) * ROW.toPx()
                                            haptics.play(Haptic.Tick)
                                        }
                                    },
                                    onDragEnd = { dragged = null },
                                    onDragCancel = { dragged = null },
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(SfIcons.DragHandle, null, Modifier.size(20.dp), MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
