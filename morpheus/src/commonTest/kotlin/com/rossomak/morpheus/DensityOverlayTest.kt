@file:OptIn(ExperimentalMorpheusGraphApi::class)

package com.rossomak.morpheus

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class DensityOverlayTest {

    @Test
    fun `no density is evaluated for the overlay until it is switched on`() {
        val field = LayerField(heroPills.layers.last(), seed = 1, referenceSize = SIZE, pxPerDp = 1f)
        field.advance(0f, SIZE, SIZE)

        field.drawOnce(showDensity = false)
        field.densitySamplesEvaluated shouldBe 0
        field.drawOnce(showDensity = true)
        field.densitySamplesEvaluated shouldBeGreaterThan 0
    }

    private fun LayerField.drawOnce(showDensity: Boolean) {
        val bitmap = ImageBitmap(SIZE.toInt(), SIZE.toInt())
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), Size(SIZE, SIZE)) {
            draw(this, LayerFill.Solid(Color.White), HaloBrushCache(Color.White), 0f, showViolations = false, showDensity = showDensity)
        }
    }

    private companion object {
        const val SIZE = 200f
    }
}
