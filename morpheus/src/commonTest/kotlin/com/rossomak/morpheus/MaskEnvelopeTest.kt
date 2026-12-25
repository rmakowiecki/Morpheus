package com.rossomak.morpheus

import com.rossomak.morpheus.ShapePrimitive.Mask
import com.rossomak.morpheus.ShapePrimitive.Pill
import com.rossomak.morpheus.ShapePrimitive.Rect
import io.kotest.matchers.floats.plusOrMinus
import io.kotest.matchers.floats.shouldBeBetween
import io.kotest.matchers.floats.shouldBeGreaterThan
import io.kotest.matchers.floats.shouldBeLessThan
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/**
 * A [Mask]'s density and closeness on hand-written grids, measured on a wide surface so the longer side is the width.
 * The default size of 0.5 makes the image's longer side 500px there, centred on (500, 250).
 */
class MaskEnvelopeTest {

    private val envelope = MorpheusGraphEnvelope(seed = 1)

    private val white = MorpheusGraphMask(columns = 1, rows = 1, values = floatArrayOf(1f))

    private val whiteSquare = MorpheusGraphMask(columns = 64, rows = 64, values = FloatArray(64 * 64) { 1f })

    private val leftHalfFine = MorpheusGraphMask(columns = 32, rows = 32, values = FloatArray(32 * 32) { if (it % 32 < 16) 1f else 0f })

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

    @Test
    fun `invert swaps dense and empty inside the frame and leaves outside empty`() {
        val layer = layerOf(Mask(mask = leftHalf, invert = true))

        densityAt(layer, CENTER_X - 200f, CENTER_Y) shouldBe FLOOR
        densityAt(layer, CENTER_X + 200f, CENTER_Y) shouldBe 1f
        densityAt(layer, CENTER_X + 251f, CENTER_Y) shouldBe FLOOR
    }

    @Test
    fun `invert turns a grey into its complement`() {
        val layer = layerOf(Mask(mask = MorpheusGraphMask(columns = 1, rows = 1, values = floatArrayOf(0.4f)), invert = true))

        densityAt(layer, CENTER_X, CENTER_Y) shouldBe (0.6f plusOrMinus TOLERANCE)
    }

    @Test
    fun `lower plateaus thin the rim and leave the deepest point full`() {
        val soft = layerOf(Mask(mask = whiteSquare, plateau = 0.2f))
        val softer = layerOf(Mask(mask = whiteSquare, plateau = 0f))

        densityAt(soft, CENTER_X, CENTER_Y) shouldBe (1f plusOrMinus TOLERANCE)
        densityAt(soft, CENTER_X - 240f, CENTER_Y) shouldBeLessThan 0.1f
        densityAt(softer, CENTER_X - 125f, CENTER_Y) shouldBeLessThan densityAt(soft, CENTER_X - 125f, CENTER_Y)
    }

    @Test
    fun `a softened white square matches a hard-edged rect with the same plateau`() {
        for (plateau in listOf(0f, 0.5f, 0.8f)) {
            val mask = layerOf(Mask(mask = whiteSquare, x = 0.4f, size = 0.4f, rotation = 20f, plateau = plateau))
            val rect = layerOf(Rect(x = 0.4f, width = 0.4f, height = 0.4f, rotation = 20f, cornerRadius = 0f, plateau = plateau))
            for (column in 0..58) {
                for (row in 0..29) {
                    val x = column * 17f
                    val y = row * 17f
                    densityAt(mask, x, y) shouldBe (densityAt(rect, x, y) plusOrMinus SOFT_TOLERANCE)
                }
            }
        }
    }

    @Test
    fun `soft grey edges stay inside the silhouette`() {
        // A white core with a faint rim, one value wide, on all sides.
        val values = FloatArray(16 * 16) { index -> if (index % 16 in 1..14 && index / 16 in 1..14) 1f else 0.2f }
        val layer = layerOf(Mask(mask = MorpheusGraphMask(columns = 16, rows = 16, values = values), plateau = 0.95f))

        // The centre of the second faint value from the left border, 47px in from it, on a middle row.
        densityAt(layer, CENTER_X - 250f + 15.625f, CENTER_Y + 15.625f) shouldBe (0.2f plusOrMinus TOLERANCE)
    }

    @Test
    fun `a hole's rim tapers too`() {
        val values = FloatArray(32 * 32) { index -> if (index % 32 in 12..19 && index / 32 in 12..19) 0f else 1f }
        val holed = MorpheusGraphMask(columns = 32, rows = 32, values = values)
        val layer = layerOf(Mask(mask = holed, plateau = 0f))

        // The hole spans 62.5px either side of the centre.
        densityAt(layer, CENTER_X - 70f, CENTER_Y) shouldBeLessThan 0.2f
    }

    @Test
    fun `a thin part fades before a thick one`() {
        // A bar 12 values tall on the left, 2 tall on the right.
        val values = FloatArray(32 * 16) { index ->
            val rows = if (index % 32 < 16) 2..13 else 7..8
            if (index / 32 in rows) 1f else 0f
        }
        val layer = layerOf(Mask(mask = MorpheusGraphMask(columns = 32, rows = 16, values = values), size = 0.64f, plateau = 0.2f))

        // Values are 20px: the thick part's middle row is at the centre, and so is the thin one.
        densityAt(layer, CENTER_X - 160f, CENTER_Y) shouldBe (1f plusOrMinus TOLERANCE)
        densityAt(layer, CENTER_X + 160f, CENTER_Y) shouldBeLessThan 0.3f
    }

    @Test
    fun `with invert the taper follows the inverted silhouette`() {
        val layer = layerOf(Mask(mask = leftHalfFine, invert = true, plateau = 0f))

        // Inverted, the right half is dense, and the middle of the frame is now a rim.
        densityAt(layer, CENTER_X + 5f, CENTER_Y) shouldBeLessThan 0.1f
        densityAt(layer, CENTER_X + 125f, CENTER_Y) shouldBeGreaterThan 0.9f
        densityAt(layer, CENTER_X - 125f, CENTER_Y) shouldBe FLOOR
    }

    @Test
    fun `masks with nothing to taper or one value stay finite`() {
        val masks = listOf(
            MorpheusGraphMask(columns = 4, rows = 4, values = FloatArray(16)),
            MorpheusGraphMask(columns = 4, rows = 4, values = FloatArray(16) { 1f }),
            white,
            MorpheusGraphMask(columns = 1, rows = 1, values = floatArrayOf(0f)),
        )
        for (mask in masks) {
            for (invert in listOf(false, true)) {
                val layer = layerOf(Mask(mask = mask, invert = invert, plateau = 0f))
                for (x in listOf(CENTER_X - 249f, CENTER_X, CENTER_X + 249f)) densityAt(layer, x, CENTER_Y).shouldBeBetween(FLOOR, 1f, TOLERANCE)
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

        /** Room for a distance grid of 64 values a side, whose deepest value sits half a step short of the true middle. */
        const val SOFT_TOLERANCE = 0.1f
    }
}
