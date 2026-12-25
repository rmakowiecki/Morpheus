@file:Suppress("MagicNumber")

package com.rossomak.morpheus

import androidx.compose.runtime.Immutable

/**
 * An image converted to densities, ready for [ShapePrimitive.Mask]: a small grid of values from 0 to 1 and the image's
 * proportions. It never changes, so one mask can serve any number of shapes, layers and specs. Not the colour a layer
 * is drawn in before it is recoloured.
 *
 * Two masks with the same contents are equal, so recreating one leaves a graph as it is.
 */
@Immutable
public class MorpheusGraphMask internal constructor(
    internal val columns: Int,
    internal val rows: Int,
    /** Row by row from the top; kept, not copied. */
    private val values: FloatArray,
    /** The image's width over its height, which the rounded grid only approximates. */
    internal val proportions: Float = columns.toFloat() / rows,
) {
    private val contentHash = 31 * (31 * (31 * columns + rows) + proportions.hashCode()) + values.contentHashCode()

    init {
        require(columns > 0 && rows > 0 && values.size == columns * rows) { "A $columns by $rows mask needs ${columns * rows} values, not ${values.size}" }
    }

    /**
     * The density at [across] and [down], shares of the image's width and height from its top left corner: the four
     * nearest values blended, the outermost ones holding out to the border.
     */
    internal fun densityAt(across: Float, down: Float): Float {
        // Each value sits at the centre of the part of the image it covers.
        val column = (across * columns - 0.5f).coerceIn(0f, columns - 1f)
        val row = (down * rows - 0.5f).coerceIn(0f, rows - 1f)
        val left = column.toInt()
        val top = row.toInt()
        val right = minOf(left + 1, columns - 1)
        val bottom = minOf(top + 1, rows - 1)
        val toRight = column - left
        val upper = values[top * columns + left] + (values[top * columns + right] - values[top * columns + left]) * toRight
        val lower = values[bottom * columns + left] + (values[bottom * columns + right] - values[bottom * columns + left]) * toRight
        return upper + (lower - upper) * (row - top)
    }

    override fun equals(other: Any?): Boolean = this === other ||
        other is MorpheusGraphMask &&
        contentHash == other.contentHash &&
        columns == other.columns &&
        rows == other.rows &&
        proportions == other.proportions &&
        values.contentEquals(other.values)

    override fun hashCode(): Int = contentHash

    override fun toString(): String = "MorpheusGraphMask($columns by $rows)"
}
