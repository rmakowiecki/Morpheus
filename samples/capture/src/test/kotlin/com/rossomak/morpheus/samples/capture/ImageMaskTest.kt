package com.rossomak.morpheus.samples.capture

import com.rossomak.morpheus.ShapePrimitive
import com.rossomak.morpheus.samples.SampleRegistry
import com.rossomak.morpheus.samples.shapes.ImageMaskSource
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.test.Test
import kotlinx.coroutines.runBlocking

class ImageMaskTest {
    @Test
    fun `preparing the image mask sample loads its image, which its spec draws`() {
        val sample = SampleRegistry.samples.single { it.id == "image-mask" }
        runBlocking { sample.prepare() }
        val loaded = ImageMaskSource.mask

        val shape = sample.specs.single().default.layers.single().shapes.single()

        shape.shouldBeInstanceOf<ShapePrimitive.Mask>().mask shouldBe loaded
        // A second preparation, as the gallery does on every open, keeps the mask it has.
        runBlocking { sample.prepare() }
        (ImageMaskSource.mask === loaded) shouldBe true
    }
}
