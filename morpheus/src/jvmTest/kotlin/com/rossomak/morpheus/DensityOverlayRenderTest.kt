@file:OptIn(ExperimentalMorpheusGraphApi::class)

package com.rossomak.morpheus

import androidx.compose.ui.graphics.Color
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import kotlin.math.abs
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

    @Test
    fun `an interrupted morph tints its frozen start as the nearer spec, and nothing where that vanishes`() {
        val left = LayerShape.Of(layerWith(leftRect))
        val right = LayerShape.Of(layerWith(rightRect))
        val vanish = LayerShape.Vanish(layerWith(leftRect), guideSeed = 2, reversed = false)

        val nearerLeft = tintOf(settledField(LayerShape.Morph(LayerShape.Morph(left, right, EARLY_FRACTION), right, MID_FRACTION)))
        val nearerVanish = tintOf(settledField(LayerShape.Morph(LayerShape.Morph(vanish, left, EARLY_FRACTION), right, MID_FRACTION)))

        nearerLeft.greenAt(LEFT_X) shouldBeGreaterThan VISIBLE_STEP
        nearerVanish.changeAt(LEFT_X) shouldBe 0
        nearerVanish.redAt(RIGHT_X) shouldBeGreaterThan VISIBLE_STEP
    }

    @Test
    fun `the tint rides the layer's wave`() {
        val spec = layerWith(leftRect).copy(waveAmplitude = WAVE_AMPLITUDE)
        val field = settledField(LayerShape.Of(spec), spec)
        val waveOffset = MorpheusGraphEnvelope(1).waveOffsetY(spec, SIZE.toFloat(), SIZE.toFloat(), LEFT_X.toFloat(), 0f)
        abs(waveOffset).toInt() shouldBeGreaterThan WAVE_TOLERANCE

        val tint = tintOf(field)

        val tintedRows = (0 until SIZE).filter { tint.changeAt(LEFT_X, it) != 0 }
        val tintCenter = (tintedRows.first() + tintedRows.last()) / 2f
        abs(tintCenter - (SIZE / 2 + waveOffset)).toInt() shouldBeLessThanOrEqual WAVE_TOLERANCE
    }

    private fun layerWith(shape: ShapePrimitive) = heroPills.layers.last().copy(shapes = listOf(shape), envelopeFloor = 0f, waveAmplitude = 0f)

    private fun settledField(shape: LayerShape, spec: MorpheusGraphLayerSpec = layerWith(leftRect)): LayerField {
        val field = LayerField(spec, seed = 1, referenceSize = SIZE.toFloat(), pxPerDp = 1f)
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

    /** What the overlay changed, on the surface's middle row unless told otherwise. */
    private class Tint(private val without: IntArray, private val with: IntArray) {
        private fun pixelAt(x: Int, y: Int = SIZE / 2) = y * SIZE + x

        fun redAt(x: Int): Int = (with[pixelAt(x)] shr 16 and 0xFF) - (without[pixelAt(x)] shr 16 and 0xFF)
        fun greenAt(x: Int): Int = (with[pixelAt(x)] shr 8 and 0xFF) - (without[pixelAt(x)] shr 8 and 0xFF)
        fun changeAt(x: Int, y: Int = SIZE / 2): Int = with[pixelAt(x, y)] - without[pixelAt(x, y)]
    }

    private companion object {
        const val SIZE = 200
        const val LEFT_X = 40
        const val MIDDLE_X = 100
        const val RIGHT_X = 160
        const val MID_FRACTION = 0.5f
        const val VISIBLE_STEP = 20
        const val EARLY_FRACTION = 0.3f
        const val WAVE_AMPLITUDE = 0.15f
        const val WAVE_TOLERANCE = 6

        val leftRect = ShapePrimitive.Rect(x = 0.2f, width = 0.2f, height = 0.4f)
        val rightRect = ShapePrimitive.Rect(x = 0.8f, width = 0.2f, height = 0.4f)
    }
}
