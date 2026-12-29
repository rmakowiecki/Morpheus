@file:Suppress("MagicNumber")

package com.rossomak.morpheus

import androidx.compose.ui.graphics.ImageBitmap
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal const val MAX_MASK_VALUES_PER_SIDE = 256
private const val PIXEL_ROWS_PER_READ = 64
private const val FULL_ALPHA = 0xFF

/** White at full alpha under the brightness weights 0.2126, 0.7152 and 0.0722, kept in whole numbers so it is exactly 1. */
private const val FULL_BRIGHTNESS = 10_000f * 255f * 255f

/**
 * Converts this image into a mask for [ShapePrimitive.Mask], scaled down to at most 256 values along its longer side.
 * It reads every pixel, so call it once and keep the result, for example with `remember`, and off the main thread for
 * a large image.
 */
public fun ImageBitmap.toMorpheusGraphMask(source: MorpheusGraphMaskSource = MorpheusGraphMaskSource.Auto): MorpheusGraphMask {
    require(width > 0 && height > 0) { "An image of $width by $height has no pixels to make a mask of" }
    return convertToMask(source, proportions = width.toFloat() / height)
}

/**
 * [proportions] are the picture's own, which a bitmap drawn from a vector only approximates. A pixel with less alpha than
 * [opaqueAlpha], out of 255, makes the picture transparent to [MorpheusGraphMaskSource.Auto].
 */
internal fun ImageBitmap.convertToMask(source: MorpheusGraphMaskSource, proportions: Float, opaqueAlpha: Int = FULL_ALPHA): MorpheusGraphMask {
    val longerSide = max(width, height)
    val columns = gridSide(width, longerSide)
    val rows = gridSide(height, longerSide)

    // Both channels are summed, because Auto knows which one it needs only after the last pixel.
    val alphaSums = FloatArray(columns * rows)
    val brightnessSums = FloatArray(alphaSums.size)
    val coveredPixelCounts = IntArray(alphaSums.size)
    var hasTransparency = false
    forEachPixel { x, y, argb ->
        val valueIndex = y * rows / height * columns + x * columns / width
        alphaSums[valueIndex] += alphaDensityOf(argb)
        brightnessSums[valueIndex] += brightnessDensityOf(argb)
        coveredPixelCounts[valueIndex]++
        if (argb ushr 24 < opaqueAlpha) hasTransparency = true
    }
    val usesAlpha = when (source) {
        MorpheusGraphMaskSource.Auto -> hasTransparency
        MorpheusGraphMaskSource.Alpha -> true
        MorpheusGraphMaskSource.Brightness -> false
    }
    // Each value averages every pixel it covers, so a thin stroke dims instead of being skipped.
    val values = if (usesAlpha) alphaSums else brightnessSums
    for (valueIndex in values.indices) values[valueIndex] = min(values[valueIndex] / coveredPixelCounts[valueIndex], 1f)
    return MorpheusGraphMask(columns, rows, values, proportions)
}

/** Reads a strip of rows at a time, so a large image isn't copied into memory whole. */
private inline fun ImageBitmap.forEachPixel(action: (x: Int, y: Int, argb: Int) -> Unit) {
    val strip = IntArray(width * min(height, PIXEL_ROWS_PER_READ))
    for (stripTop in 0 until height step PIXEL_ROWS_PER_READ) {
        val stripHeight = min(PIXEL_ROWS_PER_READ, height - stripTop)
        readPixels(strip, startY = stripTop, height = stripHeight)
        for (pixelIndex in 0 until width * stripHeight) action(pixelIndex % width, stripTop + pixelIndex / width, strip[pixelIndex])
    }
}

/** How many values a [side] of an image gets, where its [longerSide] gets at most [MAX_MASK_VALUES_PER_SIDE]. */
private fun gridSide(side: Int, longerSide: Int): Int =
    if (longerSide <= MAX_MASK_VALUES_PER_SIDE) side else (side * MAX_MASK_VALUES_PER_SIDE.toFloat() / longerSide).roundToInt().coerceAtLeast(1)

/** [argb] isn't premultiplied, as [ImageBitmap.readPixels] gives it, and neither is it for [brightnessDensityOf]. */
private fun alphaDensityOf(argb: Int): Float = (argb ushr 24) / 255f

private fun brightnessDensityOf(argb: Int): Float {
    val brightness = 2126 * (argb shr 16 and 0xFF) + 7152 * (argb shr 8 and 0xFF) + 722 * (argb and 0xFF)
    return brightness * (argb ushr 24) / FULL_BRIGHTNESS
}
