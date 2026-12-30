@file:Suppress("MagicNumber")

package com.rossomak.morpheus.samples

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** A solid heart drawn for these samples. Its notch is wide and shallow, so edges between the nodes don't close it. */
internal val heartLogo: ImageVector = ImageVector.Builder(
    name = "HeartLogo",
    defaultWidth = 96.dp,
    defaultHeight = 96.dp,
    viewportWidth = 96f,
    viewportHeight = 96f,
).apply {
    path(fill = SolidColor(Color.Black)) {
        moveTo(48f, 25f)
        curveTo(44f, 15f, 36f, 9f, 27f, 9f)
        curveTo(14f, 9f, 5f, 19f, 5f, 32f)
        curveTo(5f, 53f, 24f, 70f, 43f, 86f)
        quadTo(48f, 90f, 53f, 86f)
        curveTo(72f, 70f, 91f, 53f, 91f, 32f)
        curveTo(91f, 19f, 82f, 9f, 69f, 9f)
        curveTo(60f, 9f, 52f, 15f, 48f, 25f)
        close()
    }
}.build()
