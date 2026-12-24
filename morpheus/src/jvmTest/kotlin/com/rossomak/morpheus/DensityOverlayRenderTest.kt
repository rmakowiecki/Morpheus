@file:OptIn(ExperimentalMorpheusGraphApi::class)

package com.rossomak.morpheus

import androidx.compose.ui.graphics.Color
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** Renders one layer headlessly with the density overlay off and on, at a density floor of 0, and compares the two. */
class DensityOverlayRenderTest {

    @Test
    fun `a still frame is tinted inside its shape and nowhere else`() {
        val field = settledField(LayerShape.Of(layerWith(leftRect)))

        val tint = tintOf(field)

        tint.greenAt(LEFT_X) shouldBeGreaterThan VISIBLE_STEP
        tint.changeAt(MIDDLE_X) shouldBe 0
        tint.changeAt(RIGHT_X) shouldBe 0
    }

    @Test
    fun `mid-morph, the start is tinted green and the end red`() {
        val field = settledField(LayerShape.Morph(LayerShape.Of(layerWith(leftRect)), LayerShape.Of(layerWith(rightRect)), MID_FRACTION))

        val tint = tintOf(field)

        tint.greenAt(LEFT_X) shouldBeGreaterThan tint.redAt(LEFT_X) + VISIBLE_STEP
        tint.redAt(RIGHT_X) shouldBeGreaterThan tint.greenAt(RIGHT_X) + VISIBLE_STEP
        tint.changeAt(MIDDLE_X) shouldBe 0
    }

    @Test
    fun `a vanishing end draws no tint`() {
        val vanish = LayerShape.Vanish(layerWith(rightRect), guideSeed = 2, reversed = false)
        val field = settledField(LayerShape.Morph(LayerShape.Of(layerWith(leftRect)), vanish, MID_FRACTION))

        val tint = tintOf(field)

        tint.greenAt(LEFT_X) shouldBeGreaterThan VISIBLE_STEP
        tint.changeAt(RIGHT_X) shouldBe 0
    }

    private fun layerWith(shape: ShapePrimitive) = heroPills.layers.last().copy(shapes = listOf(shape), envelopeFloor = 0f, waveAmplitude = 0f)

    private fun settledField(shape: LayerShape): LayerField {
        val field = LayerField(layerWith(leftRect), seed = 1, referenceSize = SIZE.toFloat(), pxPerDp = 1f)
        field.shape = shape
        field.advance(0f, SIZE.toFloat(), SIZE.toFloat())
        return field
    }

    private fun tintOf(field: LayerField) = Tint(without = render(field, showDensity = false), with = render(field, showDensity = true))

    /** [field] over black with its mesh skipped, so no edge or dot hides the tint under it. */
    private fun render(field: LayerField, showDensity: Boolean): IntArray {
        val stats = MorpheusGraphFrameStats().apply {
            skipEdges = true
            skipHalos = true
            skipDots = true
        }
        stats.probe.startLayer(0, field)
        return drawOverBlack(SIZE, SIZE) {
            field.draw(this, LayerFill.Solid(Color.White), HaloBrushCache(Color.White), 0f, showViolations = false, probe = stats.probe, showDensity = showDensity)
        }
    }

    /** What the overlay changed along the surface's middle row. */
    private class Tint(private val without: IntArray, private val with: IntArray) {
        private fun pixelAt(x: Int) = SIZE / 2 * SIZE + x

        fun redAt(x: Int): Int = (with[pixelAt(x)] shr 16 and 0xFF) - (without[pixelAt(x)] shr 16 and 0xFF)
        fun greenAt(x: Int): Int = (with[pixelAt(x)] shr 8 and 0xFF) - (without[pixelAt(x)] shr 8 and 0xFF)
        fun changeAt(x: Int): Int = with[pixelAt(x)] - without[pixelAt(x)]
    }

    private companion object {
        const val SIZE = 200
        const val LEFT_X = 40
        const val MIDDLE_X = 100
        const val RIGHT_X = 160
        const val MID_FRACTION = 0.5f
        const val VISIBLE_STEP = 20

        val leftRect = ShapePrimitive.Rect(x = 0.2f, width = 0.2f, height = 0.4f)
        val rightRect = ShapePrimitive.Rect(x = 0.8f, width = 0.2f, height = 0.4f)
    }
}
