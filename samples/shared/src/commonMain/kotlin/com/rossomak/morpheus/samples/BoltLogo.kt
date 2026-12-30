@file:Suppress("MagicNumber")

package com.rossomak.morpheus.samples

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

private val ink = SolidColor(Color.Black)

/** A solid lightning bolt drawn for these samples. The stroke around it only rounds its corners, as sharp tips end in stray nodes. */
internal val boltLogo: ImageVector = ImageVector.Builder(
    name = "BoltLogo",
    defaultWidth = 96.dp,
    defaultHeight = 96.dp,
    viewportWidth = 96f,
    viewportHeight = 96f,
).apply {
    path(fill = ink, stroke = ink, strokeLineWidth = 5f, strokeLineJoin = StrokeJoin.Round) {
        moveTo(57.5f, 8f)
        lineTo(55.5f, 40f)
        lineTo(76f, 37.5f)
        lineTo(38.5f, 88f)
        lineTo(40.5f, 56f)
        lineTo(20f, 58.5f)
        close()
    }
}.build()
