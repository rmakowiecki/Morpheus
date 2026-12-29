@file:Suppress("MagicNumber")

package com.rossomak.morpheus.samples

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

private val ink = SolidColor(Color.Black)

/**
 * A logo drawn for these samples. Its thinnest stroke is a 24th of its size and no gap is narrower, which decides the
 * cell density and size it needs to be readable.
 */
internal val morpheusLogo: ImageVector = ImageVector.Builder(
    name = "MorpheusLogo",
    defaultWidth = 96.dp,
    defaultHeight = 96.dp,
    viewportWidth = 96f,
    viewportHeight = 96f,
).apply {
    path(stroke = ink, strokeLineWidth = 8f) { circle(48f, 48f, radius = 43f) }
    // The M's lines stop inside the dots' rims, so the holes stay clear.
    path(stroke = ink, strokeLineWidth = 4f, strokeLineJoin = StrokeJoin.Round) {
        moveTo(28.4f, 55f)
        lineTo(30.6f, 39f)
        moveTo(35.7f, 37.6f)
        lineTo(48f, 54f)
        lineTo(60.3f, 37.6f)
        moveTo(65.4f, 39f)
        lineTo(67.6f, 55f)
    }
    path(stroke = ink, strokeLineWidth = 5f) {
        circle(27.5f, 62f, radius = 7f)
        circle(31.5f, 32f, radius = 7f)
        circle(64.5f, 32f, radius = 7f)
        circle(68.5f, 62f, radius = 7f)
    }
    path(fill = ink) { circle(48f, 54f, radius = 7f) }
}.build()

private fun PathBuilder.circle(centerX: Float, centerY: Float, radius: Float) {
    moveTo(centerX - radius, centerY)
    arcToRelative(radius, radius, 0f, isMoreThanHalf = false, isPositiveArc = true, dx1 = 2f * radius, dy1 = 0f)
    arcToRelative(radius, radius, 0f, isMoreThanHalf = false, isPositiveArc = true, dx1 = -2f * radius, dy1 = 0f)
    close()
}
