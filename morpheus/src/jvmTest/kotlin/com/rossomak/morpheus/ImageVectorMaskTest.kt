package com.rossomak.morpheus

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.PathData
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.floats.plusOrMinus
import io.kotest.matchers.floats.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.math.abs
import kotlin.test.Test

/** Vectors through [toMorpheusGraphMask], read back as the densities the mask gives. */
class ImageVectorMaskTest {

    @Test
    fun `the frame is the viewport, so its margins stay empty`() {
        val mask = vectorOf(200f, 100f) { path(fill = black) { square(50f, 25f, 50f) } }.toMorpheusGraphMask()

        mask.proportions shouldBe 2f
        mask.densityAt(0.375f, 0.5f) shouldBe 1f
        mask.densityAt(0.1f, 0.5f) shouldBe 0f
        mask.densityAt(0.9f, 0.5f) shouldBe 0f
    }

    @Test
    fun `a group moves, scales and turns its paths around its pivot`() {
        // A bar from the centre to the right; scaled twofold, turned a quarter clockwise and moved left, it hangs down.
        val mask = vectorOf(100f, 100f) {
            group(rotate = 90f, pivotX = 50f, pivotY = 50f, scaleX = 2f, translationX = -25f) {
                path(fill = black) {
                    moveTo(50f, 45f)
                    horizontalLineTo(70f)
                    verticalLineTo(55f)
                    horizontalLineTo(50f)
                    close()
                }
            }
        }.toMorpheusGraphMask()

        mask.densityAt(0.25f, 0.55f) shouldBe 1f
        mask.densityAt(0.25f, 0.85f) shouldBe 1f
        mask.densityAt(0.25f, 0.95f) shouldBe 0f
        mask.densityAt(0.25f, 0.45f) shouldBe 0f
        mask.densityAt(0.6f, 0.5f) shouldBe 0f
    }

    @Test
    fun `a stroke is as wide as its line and leaves the inside empty`() {
        val mask = vectorOf(100f, 100f) { path(stroke = black, strokeLineWidth = 10f) { square(20f, 20f, 60f) } }.toMorpheusGraphMask()

        mask.densityAt(0.17f, 0.5f) shouldBe 1f
        mask.densityAt(0.23f, 0.5f) shouldBe 1f
        mask.densityAt(0.13f, 0.5f) shouldBe 0f
        mask.densityAt(0.5f, 0.5f) shouldBe 0f
    }

    @Test
    fun `a clip path cuts what its group draws`() {
        val mask = vectorOf(100f, 100f) {
            group(clipPathData = PathData { square(0f, 0f, 50f) }) { path(fill = black) { square(0f, 0f, 100f) } }
        }.toMorpheusGraphMask()

        mask.densityAt(0.25f, 0.25f) shouldBe 1f
        mask.densityAt(0.75f, 0.25f) shouldBe 0f
        mask.densityAt(0.25f, 0.75f) shouldBe 0f
    }

    @Test
    fun `a half-transparent fill or stroke is half as dense`() {
        val mask = vectorOf(100f, 100f) {
            path(fill = black, fillAlpha = 0.5f) { square(0f, 0f, 40f) }
            path(stroke = black, strokeAlpha = 0.5f, strokeLineWidth = 20f) {
                moveTo(60f, 80f)
                horizontalLineTo(100f)
            }
        }.toMorpheusGraphMask()

        mask.densityAt(0.2f, 0.2f) shouldBe (0.5f plusOrMinus TOLERANCE)
        mask.densityAt(0.8f, 0.8f) shouldBe (0.5f plusOrMinus TOLERANCE)
    }

    @Test
    fun `a gradient without coordinates spans the viewport`() {
        val fade = Brush.horizontalGradient(listOf(Color.Transparent, Color.Black))
        val mask = vectorOf(24f, 24f) { path(fill = fade) { square(0f, 0f, 24f) } }.toMorpheusGraphMask()

        mask.densityAt(0.25f, 0.5f) shouldBe (0.25f plusOrMinus 0.01f)
        mask.densityAt(0.75f, 0.5f) shouldBe (0.75f plusOrMinus 0.01f)
    }

    @Test
    fun `an endless viewport is rejected`() {
        val endless = vectorOf(Float.POSITIVE_INFINITY, 24f) { path(fill = black) { square(0f, 0f, 24f) } }

        shouldThrow<IllegalArgumentException> { endless.toMorpheusGraphMask() }.message shouldContain "can't make a mask"
    }

    @Test
    fun `an opaque vector gives the brightness of its colours`() {
        val mask = vectorOf(100f, 100f) {
            path(fill = black) { square(0f, 0f, 100f) }
            path(fill = SolidColor(Color.White)) { square(0f, 0f, 50f) }
        }.toMorpheusGraphMask()

        mask.densityAt(0.25f, 0.25f) shouldBe 1f
        mask.densityAt(0.75f, 0.75f) shouldBe 0f
    }

    @Test
    fun `an opaque background stays opaque when its edge rounds inside the bitmap`() {
        val mask = vectorOf(41f, 41f) {
            path(fill = black) { square(0f, 0f, 41f) }
            path(fill = SolidColor(Color.White)) { square(10f, 10f, 20f) }
        }.toMorpheusGraphMask()

        mask.densityAt(0.5f, 0.5f) shouldBe 1f
        mask.densityAt(0.1f, 0.5f) shouldBe 0f
    }

    @Test
    fun `a seam between two opaque fills doesn't make the vector transparent`() {
        val mask = vectorOf(24f, 24f) {
            path(fill = black) { rectangle(0f, 7f) }
            path(fill = SolidColor(Color.White)) { rectangle(7f, 24f) }
        }.toMorpheusGraphMask()

        mask.densityAt(0.1f, 0.5f) shouldBe 0f
        mask.densityAt(0.7f, 0.5f) shouldBe 1f
    }

    @Test
    fun `a chosen source is used in place of the guess`() {
        val red = vectorOf(100f, 100f) { path(fill = SolidColor(Color.Red)) { square(0f, 0f, 50f) } }

        red.toMorpheusGraphMask().densityAt(0.25f, 0.25f) shouldBe 1f
        red.toMorpheusGraphMask(MorpheusGraphMaskSource.Brightness).densityAt(0.25f, 0.25f) shouldBe (0.2126f plusOrMinus TOLERANCE)
    }

    @Test
    fun `it converts as the picture Compose's own painter draws`() {
        val vector = everythingVector()

        for (source in MorpheusGraphMaskSource.entries) {
            val fromVector = vector.toMorpheusGraphMask(source)
            val fromImage = paintedByCompose(vector).toMorpheusGraphMask(source)

            meanDifference(fromVector, fromImage) shouldBeLessThan 0.003f
        }
    }

    /** Nested groups, a clip, both fill rules, a plain and a wrapping trim, round and square strokes, alphas and a tint. */
    private fun everythingVector() = vectorOf(120f, 80f, tint = Color(0xFFFFCC66)) {
        group(rotate = 20f, pivotX = 30f, pivotY = 40f, scaleX = 1.2f, scaleY = 0.8f, translationX = 6f, translationY = -3f) {
            path(fill = black, fillAlpha = 0.7f, stroke = black, strokeAlpha = 0.4f, strokeLineWidth = 4f, pathFillType = PathFillType.EvenOdd) {
                square(10f, 20f, 40f)
                square(20f, 30f, 20f)
            }
            group(rotate = -35f, clipPathData = PathData { square(10f, 40f, 30f) }) {
                path(fill = SolidColor(Color.White)) { square(0f, 45f, 60f) }
            }
        }
        addPath(wave(20f), stroke = black, strokeLineWidth = 6f, strokeLineCap = StrokeCap.Round, trimPathStart = 0.2f, trimPathEnd = 0.7f)
        addPath(wave(45f), stroke = black, strokeLineWidth = 5f, strokeLineCap = StrokeCap.Square, trimPathStart = 0.5f, trimPathEnd = 0.9f, trimPathOffset = 0.4f)
        path(stroke = black, strokeLineWidth = 5f, strokeLineJoin = StrokeJoin.Bevel) {
            moveTo(70f, 75f)
            lineTo(85f, 58f)
            lineTo(100f, 75f)
        }
    }

    private fun wave(top: Float) = PathData {
        moveTo(65f, top)
        curveTo(80f, top - 20f, 95f, top + 20f, 110f, top)
    }

    /** As tall as a viewport of 24. */
    private fun PathBuilder.rectangle(left: Float, right: Float) {
        moveTo(left, 0f)
        horizontalLineTo(right)
        verticalLineTo(24f)
        horizontalLineTo(left)
        close()
    }

    private fun PathBuilder.square(left: Float, top: Float, side: Float) {
        moveTo(left, top)
        horizontalLineToRelative(side)
        verticalLineToRelative(side)
        horizontalLineToRelative(-side)
        close()
    }

    private fun vectorOf(width: Float, height: Float, tint: Color = Color.Unspecified, content: ImageVector.Builder.() -> Unit): ImageVector =
        ImageVector.Builder(
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = width,
            viewportHeight = height,
            tintColor = tint,
            tintBlendMode = BlendMode.SrcIn,
        ).apply(content).build()

    /** [vector] at four pixels to a mask value, so that its edges are smoother than the mask's own. */
    private fun paintedByCompose(vector: ImageVector): ImageBitmap {
        val scale = 1024f / maxOf(vector.viewportWidth, vector.viewportHeight)
        val width = (vector.viewportWidth * scale).toInt()
        val height = (vector.viewportHeight * scale).toInt()
        val scene = ImageComposeScene(width, height, Density(1f)) {
            val painter = rememberVectorPainter(vector)
            Canvas(Modifier.fillMaxSize()) { with(painter) { draw(size) } }
        }
        return scene.render().toComposeImageBitmap().also { scene.close() }
    }

    private fun meanDifference(first: MorpheusGraphMask, second: MorpheusGraphMask): Float {
        val steps = 200
        var total = 0f
        for (row in 0 until steps) {
            for (column in 0 until steps) {
                val across = (column + 0.5f) / steps
                val down = (row + 0.5f) / steps
                total += abs(first.densityAt(across, down) - second.densityAt(across, down))
            }
        }
        return total / (steps * steps)
    }

    private companion object {
        val black = SolidColor(Color.Black)

        /** One step of an 8-bit channel. */
        const val TOLERANCE = 0.004f
    }
}
