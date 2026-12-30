package com.rossomak.morpheus

/** An 8 by 8 frame around a 4 by 4 hole, so hard rims and a closed hole; [rightSide] below 1 greys its right side. */
internal fun framedHoleMask(rightSide: Float = 0.5f): MorpheusGraphMask = eightByEight { column, row ->
    when {
        column in 2..5 && row in 2..5 -> 0f
        column > 5 -> rightSide
        else -> 1f
    }
}

/** A plus on an 8 by 8 frame, so it shares some of [framedHoleMask]'s dense values and has some of its own. */
internal fun plusMask(): MorpheusGraphMask = eightByEight { column, row -> if (column in 3..4 || row in 3..4) 1f else 0f }

/** An 8 by 8 mask dense all over, so a shape without holes. */
internal fun solidMask(): MorpheusGraphMask = eightByEight { _, _ -> 1f }

private fun eightByEight(valueAt: (column: Int, row: Int) -> Float): MorpheusGraphMask {
    val side = 8
    return MorpheusGraphMask(columns = side, rows = side, values = FloatArray(side * side) { index -> valueAt(index % side, index / side) })
}

/** This spec with [mask] as its front layer's only shape, half the surface's longer side across. */
internal fun MorpheusGraphSpec.withFrontMask(mask: MorpheusGraphMask): MorpheusGraphSpec =
    copy(layers = layers.dropLast(1) + layers.last().copy(shapes = listOf(ShapePrimitive.Mask(mask = mask, size = 0.5f))))
