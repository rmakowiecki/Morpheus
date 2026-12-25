package com.rossomak.morpheus

import kotlin.math.sqrt

// Values up to this count as empty, so noise near zero doesn't widen the silhouette.
private const val EMPTY_DENSITY = 0.02f

// The rim runs halfway between the centres of an inside value and an outside one.
private const val TO_RIM = 0.5f

// Larger than any squared distance in a 258 by 258 grid, and small enough to stay exact in a Float.
private const val UNREACHED = 1e6f

/**
 * How deep each value of a mask sits inside its silhouette, in grid steps from the rim, the frame's border counting as
 * rim. [inverted] measures the silhouette of 1 minus the values.
 */
internal class MaskDepth(private val columns: Int, private val rows: Int, values: FloatArray, inverted: Boolean) {

    // One more value on every side, outside the silhouette, so the border is a rim.
    private val stride = columns + 2
    private val distances = FloatArray(stride * (rows + 2))
    private val deepest: Float

    init {
        for (row in 0 until rows) {
            for (column in 0 until columns) {
                val value = values[row * columns + column]
                val density = if (inverted) 1f - value else value
                if (density > EMPTY_DENSITY) distances[(row + 1) * stride + column + 1] = UNREACHED
            }
        }
        transformToSquaredDistances(distances, stride)
        var largest = 0f
        for (index in distances.indices) {
            val distance = sqrt(distances[index]) - TO_RIM
            distances[index] = distance
            if (distance > largest) largest = distance
        }
        deepest = largest
    }

    /** The depth at [across] and [down], shares of the frame, over the deepest one; 0 outside the silhouette. */
    fun shareAt(across: Float, down: Float): Float {
        if (deepest == 0f) return 0f
        // Each value sits at the centre of the part of the image it covers, one in from the added border.
        val distance = blend(distances, stride, column = across * columns + TO_RIM, row = down * rows + TO_RIM)
        return (distance / deepest).coerceIn(0f, 1f)
    }
}

/**
 * Replaces each value of [grid], 0 or [UNREACHED], with the squared distance to the nearest 0: the exact transform of
 * Felzenszwalb and Huttenlocher, a pass down the columns then one along the rows, linear in the size of the grid.
 */
private fun transformToSquaredDistances(grid: FloatArray, stride: Int) {
    val rows = grid.size / stride
    val lineTransform = LineTransform(maxOf(stride, rows))
    for (column in 0 until stride) lineTransform.apply(grid, start = column, step = stride, length = rows)
    for (row in 0 until rows) lineTransform.apply(grid, start = row * stride, step = 1, length = stride)
}

/** The one-dimensional transform: the lower envelope of a parabola rooted at each value of a line. */
private class LineTransform(longestLine: Int) {

    private val line = FloatArray(longestLine)
    private val apexes = IntArray(longestLine)

    /** Where each parabola of the envelope takes over from the one before it. */
    private val starts = FloatArray(longestLine + 1)

    fun apply(grid: FloatArray, start: Int, step: Int, length: Int) {
        for (index in 0 until length) line[index] = grid[start + index * step]
        var last = 0
        apexes[0] = 0
        starts[0] = Float.NEGATIVE_INFINITY
        starts[1] = Float.POSITIVE_INFINITY
        for (position in 1 until length) {
            var crossing = crossingOf(apexes[last], position)
            while (crossing <= starts[last]) crossing = crossingOf(apexes[--last], position)
            apexes[++last] = position
            starts[last] = crossing
            starts[last + 1] = Float.POSITIVE_INFINITY
        }
        var nearest = 0
        for (position in 0 until length) {
            while (starts[nearest + 1] < position) nearest++
            val away = (position - apexes[nearest]).toFloat()
            grid[start + position * step] = away * away + line[apexes[nearest]]
        }
    }

    private fun crossingOf(apex: Int, position: Int): Float =
        (line[position] + position * position - line[apex] - apex * apex) / (2 * (position - apex))
}
