@file:Suppress("MagicNumber")

package com.rossomak.morpheus

import androidx.compose.ui.graphics.ImageBitmap
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val MAX_MASK_VALUES_PER_SIDE = 256

/** White at full alpha under the brightness weights 0.2126, 0.7152 and 0.0722, kept in whole numbers so it is exactly 1. */
private const val FULL_BRIGHTNESS = 10_000f * 255f * 255f

/**
 * Converts this image into a mask for [ShapePrimitive.Mask], scaled down to at most 256 values along its longer side.
 * It reads every pixel, so call it once and keep the result, for example with `remember`, and off the main thread for
 * a large image.
 */
public fun ImageBitmap.toMorpheusGraphMask(source: MorpheusGraphMaskSource = MorpheusGraphMaskSource.Auto): MorpheusGraphMask {
    require(width > 0 && height > 0) { "An image of $width by $height has no pixels to make a mask of" }
    val pixels = IntArray(width * height)
    readPixels(pixels)
    val usesAlpha = when (source) {
        MorpheusGraphMaskSource.Auto -> pixels.any { it ushr 24 < 0xFF }
        MorpheusGraphMaskSource.Alpha -> true
        MorpheusGraphMaskSource.Brightness -> false
    }

    val longerSide = max(width, height)
    val columns = gridSide(width, longerSide)
    val rows = gridSide(height, longerSide)

    // Each value averages every pixel it covers, so a thin stroke dims instead of being skipped.
    val values = FloatArray(columns * rows)
    val coveredPixelCounts = IntArray(values.size)
    for (y in 0 until height) {
        val rowStart = y * rows / height * columns
        for (x in 0 until width) {
            val valueIndex = rowStart + x * columns / width
            values[valueIndex] += densityOf(pixels[y * width + x], usesAlpha)
            coveredPixelCounts[valueIndex]++
        }
    }
    for (valueIndex in values.indices) values[valueIndex] = min(values[valueIndex] / coveredPixelCounts[valueIndex], 1f)
    return MorpheusGraphMask(columns, rows, values, proportions = width.toFloat() / height)
}

/** How many values a [side] of an image gets, where its [longerSide] gets at most [MAX_MASK_VALUES_PER_SIDE]. */
private fun gridSide(side: Int, longerSide: Int): Int =
    if (longerSide <= MAX_MASK_VALUES_PER_SIDE) side else (side * MAX_MASK_VALUES_PER_SIDE.toFloat() / longerSide).roundToInt().coerceAtLeast(1)

/** [argb] isn't premultiplied, as [ImageBitmap.readPixels] gives it. */
private fun densityOf(argb: Int, usesAlpha: Boolean): Float {
    val alpha = argb ushr 24
    if (usesAlpha) return alpha / 255f
    val brightness = 2126 * (argb shr 16 and 0xFF) + 7152 * (argb shr 8 and 0xFF) + 722 * (argb and 0xFF)
    return brightness * alpha / FULL_BRIGHTNESS
}
