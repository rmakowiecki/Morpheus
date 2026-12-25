@file:Suppress("MagicNumber")

package com.rossomak.morpheus.samples.shapes

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.rossomak.morpheus.MorpheusGraphMask
import com.rossomak.morpheus.MorpheusGraphSpec
import com.rossomak.morpheus.ShapePrimitive.Mask
import com.rossomak.morpheus.samples.CaptureRecipe
import com.rossomak.morpheus.samples.Sample
import com.rossomak.morpheus.samples.SampleGraph
import com.rossomak.morpheus.samples.SampleSection
import com.rossomak.morpheus.samples.SquareCanvas
import com.rossomak.morpheus.samples.TunableSpec
import com.rossomak.morpheus.samples.resources.Res
import com.rossomak.morpheus.samples.shapeSampleLayer
import com.rossomak.morpheus.toMorpheusGraphMask
import org.jetbrains.compose.resources.decodeToImageBitmap

private const val IMAGE_MASK = "Image mask"

/** The greyscale image the sample draws, converted by [load] and kept for as long as the process lives. */
object ImageMaskSource {
    var mask: MorpheusGraphMask? = null
        private set

    /** Decodes and converts the image unless an earlier call already did, since the gallery prepares a sample each time it opens. */
    suspend fun load() {
        if (mask == null) mask = Res.readBytes("drawable/image_mask.png").decodeToImageBitmap().toMorpheusGraphMask()
    }
}

private fun imageMaskSpec(): MorpheusGraphSpec {
    val mask = checkNotNull(ImageMaskSource.mask) { "The image mask sample must be prepared first" }
    return MorpheusGraphSpec(seed = 9, layers = listOf(shapeSampleLayer.copy(shapes = listOf(Mask(mask = mask, size = 0.9f)))))
}

/** A graph in the shape of a greyscale image: the darker a part of the image, the fewer nodes it holds. */
@Composable
fun ImageMaskSample(modifier: Modifier = Modifier, spec: MorpheusGraphSpec = remember { imageMaskSpec() }) {
    SampleGraph(spec, modifier)
}

internal val imageMaskSample = Sample(
    id = "image-mask",
    title = "Image mask",
    summary = "A soft greyscale image drawn as a graph.",
    description = "A crescent moon and three stars, taken from a greyscale image converted once into a mask. The brightness there is the density: the soft rims " +
        "and the darker parts of the moon hold fewer nodes, not fainter ones.",
    section = SampleSection.Shapes,
    recipe = CaptureRecipe(canvasSize = SquareCanvas),
    specs = listOf(TunableSpec(IMAGE_MASK, ::imageMaskSpec)),
    prepare = { ImageMaskSource.load() },
    content = { specs -> ImageMaskSample(spec = specs[IMAGE_MASK]) },
)
