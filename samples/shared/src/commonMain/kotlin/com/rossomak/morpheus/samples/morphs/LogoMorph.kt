@file:Suppress("MagicNumber")

package com.rossomak.morpheus.samples.morphs

import androidx.compose.animation.core.Easing
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.rossomak.morpheus.MorpheusGraphFill
import com.rossomak.morpheus.MorpheusGraphSpec
import com.rossomak.morpheus.ShapePrimitive.Mask
import com.rossomak.morpheus.samples.CaptureRecipe
import com.rossomak.morpheus.samples.MorphEasing
import com.rossomak.morpheus.samples.MorphTiming
import com.rossomak.morpheus.samples.Sample
import com.rossomak.morpheus.samples.SampleMorph
import com.rossomak.morpheus.samples.SampleSection
import com.rossomak.morpheus.samples.SampleStyle
import com.rossomak.morpheus.samples.SquareCanvas
import com.rossomak.morpheus.samples.TunableMorph
import com.rossomak.morpheus.samples.TunableSpec
import com.rossomak.morpheus.samples.boltLogo
import com.rossomak.morpheus.samples.cyclePeriod
import com.rossomak.morpheus.samples.easings
import com.rossomak.morpheus.samples.heartLogo
import com.rossomak.morpheus.samples.shapeSampleLayer
import com.rossomak.morpheus.samples.withoutComets
import com.rossomak.morpheus.toMorpheusGraphMask
import kotlin.time.Duration.Companion.milliseconds

private const val HEART = "Heart"
private const val BOLT = "Bolt"
private const val HEART_TO_BOLT = "$HEART → $BOLT"
private const val BOLT_TO_HEART = "$BOLT → $HEART"

/**
 * Both logos change at once over the whole morph. No comets: the logos overlap, which leaves room for a single short
 * stream that shows as a stray blob.
 */
private val logoMorphLayer = shapeSampleLayer.copy(density = 80f, morphGap = -1f)

private fun logoSpec(logo: ImageVector, fill: MorpheusGraphFill) = MorpheusGraphSpec(
    seed = 9,
    layers = listOf(logoMorphLayer.copy(shapes = listOf(Mask(mask = logo.toMorpheusGraphMask(), size = 0.7f)))),
    fill = fill,
).withoutComets()

/** Lazy, because the browser gallery reads the registry before Skia, which converts the logos, has loaded. */
private val heartSpec by lazy { logoSpec(heartLogo, MorpheusGraphFill.linear(listOf(SampleStyle.magenta, SampleStyle.orange))) }
private val boltSpec by lazy { logoSpec(boltLogo, MorpheusGraphFill.linear(listOf(SampleStyle.blue, SampleStyle.violet))) }

private val LogoMorphTiming = MorphTiming(hold = 1500.milliseconds, morph = 1800.milliseconds)

/**
 * A heart and a lightning bolt morph into each other and back. Both are one morph family, so the nodes stay put and
 * switch off or on, and only presence and fill change.
 */
@Composable
fun LogoMorphSample(
    modifier: Modifier = Modifier,
    specs: List<MorpheusGraphSpec> = listOf(heartSpec, boltSpec),
    easings: List<Easing> = specs.map { MorphEasing.CubicInOut.easing },
    timing: MorphTiming = LogoMorphTiming,
) {
    SampleMorph(specs, easings, timing, modifier)
}

internal val logoMorphSample = Sample(
    id = "logo-morph",
    title = "Logo morph",
    summary = "Two logos from vectors morph into each other.",
    description = "A heart morphs into a lightning bolt, and back. Each logo is a vector converted once into a mask, and both specs are one morph family, so " +
        "the nodes stay put and only presence and fill change. One outline doesn't bend into the other: nodes switch off and on along the rims at the same time.",
    section = SampleSection.Morphs,
    // The capture covers both morphs, there and back.
    recipe = CaptureRecipe(canvasSize = SquareCanvas, duration = LogoMorphTiming.cyclePeriod(legs = 2)),
    specs = listOf(TunableSpec(HEART) { heartSpec }, TunableSpec(BOLT) { boltSpec }),
    morphs = listOf(TunableMorph(HEART_TO_BOLT, MorphEasing.CubicInOut), TunableMorph(BOLT_TO_HEART, MorphEasing.CubicInOut)),
    timing = LogoMorphTiming,
    content = { specs ->
        LogoMorphSample(
            specs = listOf(specs[HEART], specs[BOLT]),
            easings = specs.easings(HEART_TO_BOLT, BOLT_TO_HEART),
            timing = specs.timing,
        )
    },
)
