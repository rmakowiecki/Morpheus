package com.rossomak.morpheus

/** An 8 by 8 frame around a 4 by 4 hole, so hard rims and a closed hole; [rightSide] below 1 greys its right side. */
internal fun framedHoleMask(rightSide: Float = 0.5f): MorpheusGraphMask {
    val side = 8
    val values = FloatArray(side * side) { index ->
        val column = index % side
        val row = index / side
        when {
            column in 2..5 && row in 2..5 -> 0f
            column > 5 -> rightSide
            else -> 1f
        }
    }
    return MorpheusGraphMask(columns = side, rows = side, values = values)
}
