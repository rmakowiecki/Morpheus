package com.rossomak.morpheus

import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlin.test.Test

class MorpheusGraphMaskTest {

    @Test
    fun `a mask equals itself and a mask with the same contents`() {
        val mask = maskOf(0f, 0.5f)

        (mask == mask) shouldBe true
        maskOf(0f, 0.5f) shouldBe mask
        maskOf(0f, 0.5f).hashCode() shouldBe mask.hashCode()
    }

    @Test
    fun `masks with different values differ`() {
        maskOf(0f, 0.5f) shouldNotBe maskOf(0f, 0.6f)
    }

    @Test
    fun `masks with different proportions differ`() {
        maskOf(0f, 0.5f, proportions = 2f) shouldNotBe maskOf(0f, 0.5f, proportions = 2.1f)
    }

    @Test
    fun `masks with the same values in another layout differ`() {
        val across = MorpheusGraphMask(columns = 2, rows = 1, values = floatArrayOf(0f, 1f), proportions = 1f)
        val down = MorpheusGraphMask(columns = 1, rows = 2, values = floatArrayOf(0f, 1f), proportions = 1f)

        across shouldNotBe down
    }

    private fun maskOf(first: Float, second: Float, proportions: Float = 2f) =
        MorpheusGraphMask(columns = 2, rows = 1, values = floatArrayOf(first, second), proportions = proportions)
}
