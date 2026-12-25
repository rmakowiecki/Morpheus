package com.rossomak.morpheus

import com.rossomak.morpheus.ShapePrimitive.Mask
import com.rossomak.morpheus.ShapePrimitive.Pill
import com.rossomak.morpheus.ShapePrimitive.Rect
import io.kotest.matchers.floats.plusOrMinus
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/**
 * A [Mask]'s density and closeness on hand-written grids, measured on a wide surface so the longer side is the width.
 * The default size of 0.5 makes the image's longer side 500px there, centred on (500, 250).
 */
class MaskEnvelopeTest {

    private val envelope = MorpheusGraphEnvelope(seed = 1)

    private val white = MorpheusGraphMask(columns = 1, rows = 1, values = floatArrayOf(1f))

    /** White left half, empty right half. */
    private val leftHalf = MorpheusGraphMask(columns = 2, rows = 1, values = floatArrayOf(1f, 0f))

    @Test
    fun `a white mask is dense inside its frame and empty outside`() {
        val layer = layerOf(Mask(mask = white))

        densityAt(layer, CENTER_X, CENTER_Y) shouldBe 1f
        densityAt(layer, CENTER_X - 249f, CENTER_Y - 249f) shouldBe 1f
        densityAt(layer, CENTER_X + 249f, CENTER_Y + 249f) shouldBe 1f
        densityAt(layer, CENTER_X - 251f, CENTER_Y) shouldBe FLOOR
        densityAt(layer, CENTER_X + 251f, CENTER_Y) shouldBe FLOOR
    }

    @Test
    fun `x, y and size place the image`() {
        val layer = layerOf(Mask(mask = white, x = 0.2f, y = 0.6f, size = 0.1f))

        densityAt(layer, 249f, 300f) shouldBe 1f
        densityAt(layer, 200f, 349f) shouldBe 1f
        densityAt(layer, 251f, 300f) shouldBe FLOOR
        densityAt(layer, 200f, 351f) shouldBe FLOOR
    }

    @Test
    fun `the image keeps its proportions on wide and tall surfaces`() {
        val wide = layerOf(Mask(mask = MorpheusGraphMask(columns = 2, rows = 1, values = floatArrayOf(1f, 1f))))
        val tall = layerOf(Mask(mask = MorpheusGraphMask(columns = 1, rows = 2, values = floatArrayOf(1f, 1f))))

        for ((width, height) in listOf(WIDTH to HEIGHT, HEIGHT to WIDTH)) {
            val centerX = width / 2f
            val centerY = height / 2f
            envelope.densityAt(wide, width, height, centerX + 249f, centerY + 124f) shouldBe 1f
            envelope.densityAt(wide, width, height, centerX, centerY + 126f) shouldBe FLOOR
            envelope.densityAt(tall, width, height, centerX + 124f, centerY + 249f) shouldBe 1f
            envelope.densityAt(tall, width, height, centerX + 126f, centerY) shouldBe FLOOR
        }
    }

    @Test
    fun `the proportions are the image's, not the grid's`() {
        val layer = layerOf(Mask(mask = MorpheusGraphMask(columns = 1, rows = 1, values = floatArrayOf(1f), proportions = 4f)))

        densityAt(layer, CENTER_X + 249f, CENTER_Y + 62f) shouldBe 1f
        densityAt(layer, CENTER_X, CENTER_Y + 63f) shouldBe FLOOR
    }

    @Test
    fun `rotation turns the image clockwise around its centre`() {
        val quarterTurn = layerOf(Mask(mask = leftHalf, rotation = 90f))

        densityAt(quarterTurn, CENTER_X, CENTER_Y - 150f) shouldBe 1f
        densityAt(quarterTurn, CENTER_X, CENTER_Y + 150f) shouldBe FLOOR
        densityAt(quarterTurn, CENTER_X + 130f, CENTER_Y) shouldBe FLOOR
    }

    @Test
    fun `grey is a lower density`() {
        val layer = layerOf(Mask(mask = MorpheusGraphMask(columns = 1, rows = 1, values = floatArrayOf(0.4f))))

        densityAt(layer, CENTER_X, CENTER_Y) shouldBe (0.4f plusOrMinus TOLERANCE)
    }

    @Test
    fun `values blend between their centres and extend to the border`() {
        val layer = layerOf(Mask(mask = leftHalf))

        // The two values sit at a quarter and three quarters of the 500px frame, 125px either side of the middle.
        densityAt(layer, CENTER_X - 249f, CENTER_Y) shouldBe 1f
        densityAt(layer, CENTER_X - 125f, CENTER_Y) shouldBe 1f
        densityAt(layer, CENTER_X, CENTER_Y) shouldBe (0.5f plusOrMinus TOLERANCE)
        densityAt(layer, CENTER_X + 62.5f, CENTER_Y) shouldBe (0.25f plusOrMinus TOLERANCE)
        densityAt(layer, CENTER_X + 249f, CENTER_Y) shouldBe FLOOR
    }

    @Test
    fun `values blend along both axes`() {
        val corner = MorpheusGraphMask(columns = 2, rows = 2, values = floatArrayOf(0f, 1f, 1f, 1f))
        val layer = layerOf(Mask(mask = corner))

        densityAt(layer, CENTER_X, CENTER_Y) shouldBe (0.75f plusOrMinus TOLERANCE)
    }

    @Test
    fun `the size is held to a minimum`() {
        val layer = layerOf(Mask(mask = white, size = 0f))

        densityAt(layer, CENTER_X + 4f, CENTER_Y) shouldBe 1f
        densityAt(layer, CENTER_X + 6f, CENTER_Y) shouldBe FLOOR
    }

    @Test
    fun `weight scales the mask`() {
        val layer = layerOf(Mask(weight = 0.6f, mask = white))

        densityAt(layer, CENTER_X, CENTER_Y) shouldBe (0.6f plusOrMinus TOLERANCE)
    }

    @Test
    fun `a mask and a pill form a union`() {
        val layer = MorpheusGraphLayerSpec(
            shapes = listOf(Mask(weight = 0.5f, mask = white, x = 0.2f, size = 0.2f), Pill(x = 0.3f, length = 0.2f, thickness = 0.1f, plateau = 1f)),
            envelopeFloor = FLOOR,
        )

        densityAt(layer, 120f, CENTER_Y) shouldBe (0.5f plusOrMinus TOLERANCE)
        densityAt(layer, 380f, CENTER_Y) shouldBe 1f
        densityAt(layer, 250f, CENTER_Y) shouldBe 1f
        densityAt(layer, 800f, CENTER_Y) shouldBe FLOOR
    }

    @Test
    fun `closeness is full at the centre and falls off like a rect's`() {
        val mask = layerOf(Mask(mask = white))
        val rect = layerOf(Rect())

        envelope.closenessAt(mask, WIDTH, HEIGHT, CENTER_X, CENTER_Y) shouldBe 1f
        envelope.closenessAt(mask, WIDTH, HEIGHT, 0f, 0f) shouldBe envelope.closenessAt(rect, WIDTH, HEIGHT, 0f, 0f)
    }

    @Test
    fun `a white square mask matches a hard-edged rect`() {
        val mask = layerOf(Mask(mask = white, x = 0.4f, size = 0.4f, rotation = 20f))
        val rect = layerOf(Rect(x = 0.4f, width = 0.4f, height = 0.4f, rotation = 20f, cornerRadius = 0f, plateau = 1f))

        // A step of 17px keeps every sample more than a tenth of a pixel from the rim.
        for (column in 0..58) {
            for (row in 0..29) {
                val x = column * 17f
                val y = row * 17f
                densityAt(mask, x, y) shouldBe densityAt(rect, x, y)
            }
        }
    }

    private fun layerOf(shape: ShapePrimitive) = MorpheusGraphLayerSpec(shapes = listOf(shape), envelopeFloor = FLOOR)

    private fun densityAt(layer: MorpheusGraphLayerSpec, x: Float, y: Float) = envelope.densityAt(layer, WIDTH, HEIGHT, x, y)

    private companion object {
        const val WIDTH = 1000f
        const val HEIGHT = 500f
        const val CENTER_X = WIDTH / 2f
        const val CENTER_Y = HEIGHT / 2f
        const val FLOOR = 0.03f
        const val TOLERANCE = 0.001f
    }
}
