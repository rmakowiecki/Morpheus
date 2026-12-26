package com.rossomak.morpheus

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.floats.plusOrMinus
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

/** Paths through [toMorpheusGraphMask], read back as the densities the mask gives. */
class PathMaskTest {

    @Test
    fun `a rectangle fills its whole frame, wherever it lies`() {
        val mask = Path().apply { addRect(Rect(-30f, 500f, -10f, 520f)) }.toMorpheusGraphMask()

        for (across in listOf(0f, 0.5f, 1f)) for (down in listOf(0f, 0.5f, 1f)) mask.densityAt(across, down) shouldBe 1f
    }

    @Test
    fun `a ring of two outlines keeps its hole under the even-odd rule`() {
        val mask = twoSquares(PathFillType.EvenOdd).toMorpheusGraphMask()

        mask.densityAt(0.1f, 0.5f) shouldBe 1f
        mask.densityAt(0.5f, 0.5f) shouldBe 0f
    }

    @Test
    fun `two outlines drawn the same way have no hole under the non-zero rule`() {
        val mask = twoSquares(PathFillType.NonZero).toMorpheusGraphMask()

        mask.densityAt(0.1f, 0.5f) shouldBe 1f
        mask.densityAt(0.5f, 0.5f) shouldBe 1f
    }

    @Test
    fun `a path that isn't square keeps its exact proportions`() {
        val mask = Path().apply { addRect(Rect(0f, 0f, 3f, 10f)) }.toMorpheusGraphMask()

        mask.columns shouldBe 77
        mask.rows shouldBe 256
        mask.proportions shouldBe 0.3f
        mask.densityAt(1f, 0.5f) shouldBe 1f
    }

    @Test
    fun `the frame fits the curve, not its control points`() {
        // An arch whose control points reach a height of 40, but whose curve peaks at 30.
        val arch = Path().apply {
            moveTo(0f, 0f)
            cubicTo(0f, 40f, 60f, 40f, 60f, 0f)
            close()
        }

        arch.toMorpheusGraphMask().proportions shouldBe (2f plusOrMinus 0.01f)
    }

    @Test
    fun `an ellipse fills its frame, however small its units`() {
        val mask = Path().apply { addOval(Rect(0f, 0f, 0.5f, 0.25f)) }.toMorpheusGraphMask()

        mask.proportions shouldBe (2f plusOrMinus 0.01f)
        mask.densityAt(0.5f, 0.5f) shouldBe 1f
        mask.densityAt(0.02f, 0.02f) shouldBe 0f
    }

    @Test
    fun `a path that encloses no area is rejected`() {
        val line = Path().apply {
            moveTo(0f, 5f)
            lineTo(10f, 5f)
        }

        shouldThrow<IllegalArgumentException> { Path().toMorpheusGraphMask() }.message shouldContain "empty path"
        shouldThrow<IllegalArgumentException> { line.toMorpheusGraphMask() }.message shouldContain "empty path"
    }

    /** One square inside another, both drawn clockwise. */
    private fun twoSquares(fillRule: PathFillType) = Path().apply {
        addRect(Rect(0f, 0f, 100f, 100f))
        addRect(Rect(25f, 25f, 75f, 75f))
        fillType = fillRule
    }
}
