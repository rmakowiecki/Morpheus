@file:Suppress("MagicNumber")

package com.rossomak.morpheus

import androidx.compose.runtime.Immutable
import androidx.compose.ui.util.lerp

/**
 * An image, a vector or a path converted to densities, ready for [ShapePrimitive.Mask]: a small grid of values from 0 to 1 and the picture's
 * proportions. It never changes, so one mask can serve any number of shapes, layers and specs.
 *
 * Two masks with the same contents are equal, so recreating one leaves a graph as it is.
 */
@Immutable
public class MorpheusGraphMask internal constructor(
    internal val columns: Int,
    internal val rows: Int,
    /** Row by row from the top; kept, not copied. */
    private val values: FloatArray,
    /** The picture's width over its height, which the rounded grid only approximates. */
    internal val proportions: Float = columns.toFloat() / rows,
) {
    private val contentHash = 31 * (31 * (31 * columns + rows) + proportions.hashCode()) + values.contentHashCode()

    init {
        require(columns > 0 && rows > 0 && values.size == columns * rows) { "A $columns by $rows mask needs ${columns * rows} values, not ${values.size}" }
    }

    // Derived from the values, each on first need, so they take no part in equality and shapes sharing a mask share them.
    private val depth by lazy { MaskDepth(columns, rows, values, inverted = false) }
    private val invertedDepth by lazy { MaskDepth(columns, rows, values, inverted = true) }

    /** How far inside the rim of the silhouette the point is, as a share of the depth at its deepest; [inverted] takes the inverse's. */
    internal fun depthAt(across: Float, down: Float, inverted: Boolean): Float = (if (inverted) invertedDepth else depth).shareAt(across, down)

    internal fun isEmpty(): Boolean = values.all { it == 0f }

    /**
     * The density at [across] and [down], shares of the picture's width and height from its top left corner: the four
     * nearest values blended, the outermost ones holding out to the border.
     */
    internal fun densityAt(across: Float, down: Float): Float {
        // Each value sits at the centre of the part of the picture it covers.
        return bilinearSample(values, columns, column = across * columns - 0.5f, row = down * rows - 0.5f)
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

/** The four values of [grid], [stride] to a row, around [column] and [row] blended, the outermost ones holding beyond them. */
internal fun bilinearSample(grid: FloatArray, stride: Int, column: Float, row: Float): Float {
    val lastRow = grid.size / stride - 1
    val heldColumn = column.coerceIn(0f, stride - 1f)
    val heldRow = row.coerceIn(0f, lastRow.toFloat())
    val left = heldColumn.toInt()
    val top = heldRow.toInt()
    val right = minOf(left + 1, stride - 1)
    val bottom = minOf(top + 1, lastRow)
    val toRight = heldColumn - left
    val upper = lerp(grid[top * stride + left], grid[top * stride + right], toRight)
    val lower = lerp(grid[bottom * stride + left], grid[bottom * stride + right], toRight)
    return lerp(upper, lower, heldRow - top)
}
