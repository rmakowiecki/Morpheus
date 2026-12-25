package com.rossomak.morpheus

import androidx.compose.ui.graphics.Color
import com.rossomak.morpheus.ShapePrimitive.Mask
import com.rossomak.morpheus.ShapePrimitive.Pill
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlin.math.max
import kotlin.test.Test

/** A morph from a mask to a built-in shape and back, between layers of one morph family. */
class MaskMorphTest {

    private val masked = specOf(Mask(mask = framedHoleMask(), x = 0.35f, size = 0.4f))
    private val pill = specOf(Pill(x = 0.65f))

    @Test
    fun `a morph from a mask to a pill and back starts and ends as each draws standing still`() {
        val stillMask = shownNodes(listOf(MorpheusGraphMorph(masked, masked, 0f)))
        val stillPill = shownNodes(listOf(MorpheusGraphMorph(pill, pill, 0f)))
        val there = (0..STEPS).map { MorpheusGraphMorph(masked, pill, it / STEPS.toFloat()) }
        val back = (0..STEPS).map { MorpheusGraphMorph(pill, masked, it / STEPS.toFloat()) }

        stillMask shouldNotBe stillPill
        shownNodes(there) shouldBe stillPill
        shownNodes(there + back) shouldBe stillMask
    }

    @Test
    fun `a morph from a mask to a pill and back keeps the invariants on every frame`() {
        val frames = (0..STEPS).map { MorpheusGraphMorph(masked, pill, it / STEPS.toFloat()) } +
            (0..STEPS).map { MorpheusGraphMorph(pill, masked, it / STEPS.toFloat()) }
        val fields = HashMap<Int, LayerField>()

        val violations = frames.flatMapIndexed { frame, morph ->
            advance(fields, morph, frame)
            fields.flatMap { (slot, field) ->
                // Strict triangles are a still frame's rule only: mid-morph, the edges that carry a comet across the gap may be open.
                val still = morph.fraction <= 0f || morph.fraction >= 1f
                frameViolations("frame $frame slot $slot", field, field.spec.strictTriangles && still, frame * FRAME_SECONDS)
            }
        }

        violations.shouldBeEmpty()
    }

    /** The nodes each layer shows on the last of [morphs], played in order. */
    private fun shownNodes(morphs: List<MorpheusGraphMorph>): Map<Int, List<Int>> {
        val fields = HashMap<Int, LayerField>()
        morphs.forEachIndexed { frame, morph -> advance(fields, morph, frame) }
        return fields.mapValues { (_, field) -> (0 until field.nodeCount).filter { field.nodePresence(it) > 0f } }
    }

    private fun advance(fields: HashMap<Int, LayerField>, morph: MorpheusGraphMorph, frame: Int) {
        for (layer in morphLayers(morph, MorpheusGraphFill.Solid(Color.White))) {
            val field = fields.getOrPut(layer.slotFromFront) { LayerField(layer.spec, layer.seed, max(WIDTH, HEIGHT), PX_PER_DP) }
            field.spec = layer.spec
            field.shape = layer.shape
            field.advance(frame * FRAME_SECONDS, WIDTH, HEIGHT)
        }
    }

    private fun specOf(shape: ShapePrimitive) =
        MorpheusGraphSpec(seed = 3, layers = listOf(MorpheusGraphLayerSpec(shapes = listOf(shape), density = 30f, envelopeFloor = 0f)))

    private companion object {
        const val WIDTH = 1280f
        const val HEIGHT = 720f
        const val PX_PER_DP = 2f
        const val FRAME_SECONDS = 1f / 60f
        const val STEPS = 20
    }
}
