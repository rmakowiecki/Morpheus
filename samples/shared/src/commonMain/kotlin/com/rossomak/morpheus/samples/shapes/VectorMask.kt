@file:Suppress("MagicNumber")

package com.rossomak.morpheus.samples.shapes

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.rossomak.morpheus.MorpheusGraphSpec
import com.rossomak.morpheus.ShapePrimitive.Mask
import com.rossomak.morpheus.samples.CaptureRecipe
import com.rossomak.morpheus.samples.Sample
import com.rossomak.morpheus.samples.SampleGraph
import com.rossomak.morpheus.samples.SampleSection
import com.rossomak.morpheus.samples.SquareCanvas
import com.rossomak.morpheus.samples.TunableSpec
import com.rossomak.morpheus.samples.morpheusLogo
import com.rossomak.morpheus.samples.shapeSampleLayer
import com.rossomak.morpheus.toMorpheusGraphMask

/** Lazy, because the browser gallery reads the registry before Skia, which converts the logo, has loaded. */
private val vectorMaskSpec by lazy {
    MorpheusGraphSpec(
        seed = 9,
        layers = listOf(shapeSampleLayer.copy(shapes = listOf(Mask(mask = morpheusLogo.toMorpheusGraphMask(), size = 0.95f)))),
    )
}

/** A graph in the shape of a logo, taken from an `ImageVector`. */
@Composable
fun VectorMaskSample(modifier: Modifier = Modifier, spec: MorpheusGraphSpec = vectorMaskSpec) {
    SampleGraph(spec, modifier)
}

private const val VECTOR_MASK = "Vector mask"

internal val vectorMaskSample = Sample(
    id = "vector-mask",
    title = "Vector mask",
    summary = "A logo from a vector, drawn as a graph.",
    description = "A logo of an M inside a ring, with small closed holes and strokes of three widths. The vector is converted once into a mask, which the layer " +
        "takes its density from. The cell density puts more than four cells across the thinnest stroke, so edges don't bridge the gaps and the holes stay open.",
    section = SampleSection.Shapes,
    recipe = CaptureRecipe(canvasSize = SquareCanvas),
    specs = listOf(TunableSpec(VECTOR_MASK) { vectorMaskSpec }),
    content = { specs -> VectorMaskSample(spec = specs[VECTOR_MASK]) },
)
