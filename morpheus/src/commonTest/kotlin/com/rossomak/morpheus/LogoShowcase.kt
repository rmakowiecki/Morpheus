@file:Suppress("MagicNumber")

package com.rossomak.morpheus

import androidx.compose.ui.geometry.Offset
import com.rossomak.morpheus.ShapePrimitive.Mask
import com.rossomak.morpheus.ShapePrimitive.Rect
import kotlin.math.sqrt

// The "Logo morph" sample's two specs, copied from samples/shared's morphs/LogoMorph.kt (the library can't depend on
// the samples). The logos are close stand-ins worked out point by point, because converting the sample's vectors needs
// Skia, which common tests don't have. Fills are left out: they never touch the mesh.

/** The sample's canvas, 480×480 dp at device scale 2. */
internal val logoCanvas = BenchmarkCanvas(width = 960f, height = 960f, referenceSize = 960f, pxPerDp = 2f)

/** The logos' viewport, as in the sample's vectors. */
private const val LOGO_SIDE = 96f
private const val LOGO_SIZE = 0.7f

private val logoLayer = MorpheusGraphLayerSpec(
    density = 80f,
    jitter = 0.4f,
    driftAmplitude = 0.3f,
    envelopeFloor = 0f,
    maxEdgeFactor = 1.9f,
    minAngleDegrees = 18f,
    edgeKeepChance = 0.95f,
    edgeAlpha = 0.35f,
    nodeSizeDp = 1.4f,
    depthDimming = 0f,
    hotNodeShare = 0f,
    comets = MorpheusGraphComets(strength = 0f),
    morphGap = -1f,
)

private val heart = run {
    val rightHalf = curve(listOf(Offset(48f, 88f), Offset(50.5f, 88f), Offset(53f, 86f))) +
        curve(listOf(Offset(53f, 86f), Offset(72f, 70f), Offset(91f, 53f), Offset(91f, 32f))) +
        curve(listOf(Offset(91f, 32f), Offset(91f, 19f), Offset(82f, 9f), Offset(69f, 9f))) +
        curve(listOf(Offset(69f, 9f), Offset(60f, 9f), Offset(52f, 15f), Offset(48f, 25f)))
    val outline = rightHalf + rightHalf.asReversed().map { Offset(LOGO_SIDE - it.x, it.y) }
    LogoPicture { x, y -> isInOutline(Offset(x, y), outline) }
}

private val bolt = run {
    val outline = listOf(Offset(57.5f, 8f), Offset(55.5f, 40f), Offset(76f, 37.5f), Offset(38.5f, 88f), Offset(40.5f, 56f), Offset(20f, 58.5f))
    val sides = outline.zip(outline.drop(1) + outline.first())
    LogoPicture { x, y ->
        val point = Offset(x, y)
        isInOutline(point, outline) || sides.any { (start, end) -> distanceToSegment(point, start, end) <= 2.5f }
    }
}

internal val logoHeart = logoSpec(Mask(mask = heart.mask, size = LOGO_SIZE))
internal val logoSoftHeart = logoSpec(Mask(mask = heart.mask, size = LOGO_SIZE, plateau = 0.5f))
internal val logoBolt = logoSpec(Mask(mask = bolt.mask, size = LOGO_SIZE))

/** Rects over the same area as each logo, one wide and one tall, so a morph between them leaves and gains nodes as the logos' does. */
internal val logoWideRect = logoSpec(heart.rect(proportions = 2f))
internal val logoTallRect = logoSpec(bolt.rect(proportions = 0.5f))

private fun logoSpec(shape: ShapePrimitive) = MorpheusGraphSpec(seed = 9, layers = listOf(logoLayer.copy(shapes = listOf(shape))))

/** A two-tone picture on the logos' viewport, as many values a side as a converted vector gets. */
private class LogoPicture(isInside: (x: Float, y: Float) -> Boolean) {
    private val values = FloatArray(MAX_MASK_VALUES_PER_SIDE * MAX_MASK_VALUES_PER_SIDE) { index ->
        val x = (index % MAX_MASK_VALUES_PER_SIDE + 0.5f) * LOGO_SIDE / MAX_MASK_VALUES_PER_SIDE
        val y = (index / MAX_MASK_VALUES_PER_SIDE + 0.5f) * LOGO_SIDE / MAX_MASK_VALUES_PER_SIDE
        if (isInside(x, y)) 1f else 0f
    }

    val mask = MorpheusGraphMask(MAX_MASK_VALUES_PER_SIDE, MAX_MASK_VALUES_PER_SIDE, values)

    /** A hard-edged rect over the area the picture covers, [proportions] times as wide as it is tall. */
    fun rect(proportions: Float): Rect {
        val side = LOGO_SIZE * sqrt(values.average().toFloat())
        return Rect(width = side * sqrt(proportions), height = side / sqrt(proportions), cornerRadius = 0f, plateau = 1f)
    }
}

private fun distanceToSegment(point: Offset, start: Offset, end: Offset): Float {
    val along = end - start
    val fromStart = point - start
    val share = ((fromStart.x * along.x + fromStart.y * along.y) / along.getDistanceSquared()).coerceIn(0f, 1f)
    return (fromStart - along * share).getDistance()
}

/** Whether [point] lies inside the closed [outline]: a ray from it to the right crosses an odd number of sides. */
private fun isInOutline(point: Offset, outline: List<Offset>): Boolean = outline.indices.count { index ->
    val start = outline[index]
    val end = outline[(index + 1) % outline.size]
    (start.y > point.y) != (end.y > point.y) && point.x < start.x + (point.y - start.y) / (end.y - start.y) * (end.x - start.x)
} % 2 == 1

/** Points along the Bézier curve [controls] describe, of any degree. */
private fun curve(controls: List<Offset>): List<Offset> = List(CURVE_STEPS + 1) { step ->
    var points = controls
    while (points.size > 1) points = points.zipWithNext { start, end -> start + (end - start) * (step / CURVE_STEPS.toFloat()) }
    points.single()
}

private const val CURVE_STEPS = 24
