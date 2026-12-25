package com.rossomak.morpheus

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import io.kotest.matchers.floats.plusOrMinus
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** Real bitmaps through [toMorpheusGraphMask], read back as the densities the mask gives. */
class MaskConversionTest {

    @Test
    fun `a transparent image gives its alpha, whatever its colour`() {
        val mask = bitmapOf(8, 4) { drawRect(Color.Black, size = Size(4f, 4f)) }.toMorpheusGraphMask()

        mask.densityAt(LEFT, MIDDLE) shouldBe 1f
        mask.densityAt(RIGHT, MIDDLE) shouldBe 0f
    }

    @Test
    fun `any transparency, even partial, makes the alpha the density`() {
        val mask = bitmapOf(4, 4) { drawRect(Color.Black.copy(alpha = 0.5f)) }.toMorpheusGraphMask()

        mask.densityAt(MIDDLE, MIDDLE) shouldBe (0.5f plusOrMinus TOLERANCE)
    }

    @Test
    fun `white on black gives its brightness`() {
        val mask = whiteLeftHalfOnBlack().toMorpheusGraphMask()

        mask.densityAt(LEFT, MIDDLE) shouldBe 1f
        mask.densityAt(RIGHT, MIDDLE) shouldBe 0f
    }

    @Test
    fun `mid-grey is about half, as stored in sRGB`() {
        val mask = bitmapOf(4, 4) { drawRect(Color(0xFF808080)) }.toMorpheusGraphMask()

        mask.densityAt(MIDDLE, MIDDLE) shouldBe (0.502f plusOrMinus TOLERANCE)
    }

    @Test
    fun `brightness weighs the channels as sRGB does`() {
        val green = bitmapOf(4, 4) { drawRect(Color.Green) }.toMorpheusGraphMask(MorpheusGraphMaskSource.Brightness)

        green.densityAt(MIDDLE, MIDDLE) shouldBe (0.7152f plusOrMinus TOLERANCE)
    }

    @Test
    fun `brightness counts a pixel's alpha, so transparent pixels are empty`() {
        val image = bitmapOf(8, 4) { drawRect(Color.White.copy(alpha = 0.5f), size = Size(4f, 4f)) }

        val mask = image.toMorpheusGraphMask(MorpheusGraphMaskSource.Brightness)

        mask.densityAt(LEFT, MIDDLE) shouldBe (0.5f plusOrMinus TOLERANCE)
        mask.densityAt(RIGHT, MIDDLE) shouldBe 0f
    }

    @Test
    fun `an opaque image forced to alpha is dense all over`() {
        val mask = whiteLeftHalfOnBlack().toMorpheusGraphMask(MorpheusGraphMaskSource.Alpha)

        mask.densityAt(LEFT, MIDDLE) shouldBe 1f
        mask.densityAt(RIGHT, MIDDLE) shouldBe 1f
    }

    @Test
    fun `a thin line survives scaling down`() {
        val image = bitmapOf(1024, 512) {
            drawRect(Color.Black)
            drawRect(Color.White, topLeft = Offset(513f, 0f), size = Size(1f, 512f))
        }

        val mask = image.toMorpheusGraphMask()

        mask.columns shouldBe 256
        mask.rows shouldBe 128
        mask.densityAt(128.5f / 256f, MIDDLE) shouldBe (0.25f plusOrMinus TOLERANCE)
        mask.densityAt(127.5f / 256f, MIDDLE) shouldBe 0f
    }

    @Test
    fun `an image taller than one read keeps every row in its place`() {
        val image = bitmapOf(8, 200) {
            drawRect(Color.Black)
            drawRect(Color.White, topLeft = Offset(0f, 150f), size = Size(8f, 50f))
        }

        val mask = image.toMorpheusGraphMask()

        mask.densityAt(MIDDLE, 149.5f / 200f) shouldBe 0f
        mask.densityAt(MIDDLE, 150.5f / 200f) shouldBe 1f
        mask.densityAt(MIDDLE, 199.5f / 200f) shouldBe 1f
    }

    @Test
    fun `the proportions come from the image, not the rounded grid`() {
        val mask = bitmapOf(300, 1000) { drawRect(Color.White) }.toMorpheusGraphMask()

        mask.columns shouldBe 77
        mask.rows shouldBe 256
        mask.proportions shouldBe 0.3f
    }

    @Test
    fun `a smaller image keeps its own size`() {
        val mask = bitmapOf(8, 4) { drawRect(Color.White) }.toMorpheusGraphMask()

        mask.columns shouldBe 8
        mask.rows shouldBe 4
    }

    @Test
    fun `the same picture converted twice gives equal masks`() {
        whiteLeftHalfOnBlack().toMorpheusGraphMask() shouldBe whiteLeftHalfOnBlack().toMorpheusGraphMask()
    }

    private fun whiteLeftHalfOnBlack() = bitmapOf(8, 4) {
        drawRect(Color.Black)
        drawRect(Color.White, size = Size(4f, 4f))
    }

    /** A transparent bitmap with [content] drawn on it. */
    private fun bitmapOf(width: Int, height: Int, content: DrawScope.() -> Unit): ImageBitmap {
        val bitmap = ImageBitmap(width, height)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), Size(width.toFloat(), height.toFloat()), content)
        return bitmap
    }

    private companion object {
        /** The centre of the first and last quarter of an image. */
        const val LEFT = 0.25f
        const val RIGHT = 0.75f
        const val MIDDLE = 0.5f

        /** One step of an 8-bit channel. */
        const val TOLERANCE = 0.004f
    }
}
