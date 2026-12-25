@file:Suppress("MagicNumber")

package com.rossomak.morpheus.samples.shapes

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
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
    return MorpheusGraphSpec(seed = 9, layers = listOf(shapeSampleLayer.copy(shapes = listOf(Mask(mask = mask, size = 1f)))))
}

/** A graph in the shape of a greyscale image: the darker a part of the image, the fewer nodes it holds. Empty until the image is loaded. */
@Composable
fun ImageMaskSample(modifier: Modifier = Modifier, spec: MorpheusGraphSpec? = null) {
    val mask by produceState(ImageMaskSource.mask) {
        ImageMaskSource.load()
        value = ImageMaskSource.mask
    }
    val shown = spec ?: remember(mask) { mask?.let { imageMaskSpec() } }
    if (shown == null) Box(modifier) else SampleGraph(shown, modifier)
}

internal val imageMaskSample = Sample(
    id = "image-mask",
    title = "Image mask",
    summary = "A greyscale image drawn as a graph.",
    description = "A crescent moon, three stars and a word, taken from a greyscale image converted once into a mask. The brightness there is the density: the " +
        "darker parts of the moon and stars hold fewer nodes, not fainter ones.",
    section = SampleSection.Shapes,
    recipe = CaptureRecipe(canvasSize = SquareCanvas),
    specs = listOf(TunableSpec(IMAGE_MASK, ::imageMaskSpec)),
    prepare = { ImageMaskSource.load() },
    content = { specs -> ImageMaskSample(spec = specs[IMAGE_MASK]) },
)
