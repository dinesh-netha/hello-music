package com.music.hellomusic.ui.tv.player

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** AutoMix's glyph: two songs overlapping. */
internal val AutoMixGlyph: ImageVector = ImageVector.Builder(
    name = "AutoMix",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
).apply {
    for (left in listOf(2f, 9f)) {
        path(fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 2f, pathFillType = PathFillType.NonZero) {
            moveTo(left + 6.5f, 5.5f)
            arcToRelative(6.5f, 6.5f, 0f, true, true, 0f, 13f)
            arcToRelative(6.5f, 6.5f, 0f, true, true, 0f, -13f)
            close()
        }
    }
}.build()
