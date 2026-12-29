package com.rossomak.morpheus.tuner

import androidx.compose.ui.graphics.ImageBitmap
import com.rossomak.morpheus.MorpheusGraphLayerSpec
import com.rossomak.morpheus.MorpheusGraphSpec
import com.rossomak.morpheus.ShapePrimitive
import com.rossomak.morpheus.toMorpheusGraphMask
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

/** On the JVM, where a mask can be converted from a real bitmap; the rest of the export is in `MorpheusGraphSpecSourceTest`. */
class MaskSpecSourceTest {

    private val mask = ImageBitmap(2, 2).toMorpheusGraphMask()

    @Test
    fun `a mask always names its image, as a placeholder for your own`() {
        sourceOf(ShapePrimitive.Mask(mask = mask)) shouldContain
            "listOf(ShapePrimitive.Mask(mask = mask /* your image, vector or path, converted with toMorpheusGraphMask() */))"
    }

    @Test
    fun `a mask lists only the values that differ from the defaults`() {
        val shape = ShapePrimitive.Mask(weight = 0.5f, mask = mask, x = 0.25f, size = 0.8f, rotation = 15f)

        sourceOf(shape) shouldContain
            "ShapePrimitive.Mask(weight = 0.5f, mask = mask /* your image, vector or path, converted with toMorpheusGraphMask() */, x = 0.25f, size = 0.8f, rotation = 15.0f)"
    }

    @Test
    fun `a mask lists its plateau and invert when they differ from the defaults`() {
        val shape = ShapePrimitive.Mask(mask = mask, plateau = 0.6f, invert = true)

        sourceOf(shape) shouldContain
            "ShapePrimitive.Mask(mask = mask /* your image, vector or path, converted with toMorpheusGraphMask() */, plateau = 0.6f, invert = true)"
    }

    private fun sourceOf(shape: ShapePrimitive) =
        MorpheusGraphSpec(seed = 1, layers = listOf(MorpheusGraphLayerSpec(shapes = listOf(shape)))).toKotlinSource()
}
