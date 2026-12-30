package com.rossomak.morpheus

import androidx.compose.animation.core.tween
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import com.rossomak.morpheus.ShapePrimitive.Mask
import com.rossomak.morpheus.ShapePrimitive.Pill
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.floats.shouldBeLessThan
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.ints.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlinx.coroutines.test.runTest

/** Masks in every kind of morph: to a built-in shape and back, between two masks, dissolving, retargeted and followed. */
class MaskMorphTest {

    private val masked = specOf(Mask(mask = framedHoleMask(), x = 0.35f, size = 0.4f))
    private val pill = specOf(Pill(x = 0.65f))
    private val framed = specOf(Mask(mask = framedHoleMask(), size = 0.4f))
    private val plus = specOf(Mask(mask = plusMask(), size = 0.4f))
    private val solid = specOf(Mask(mask = solidMask(), x = 0.7f, size = 0.3f))

    /** Share no nodes, so comets fly between them. */
    private val left = specOf(Mask(mask = framedHoleMask(), x = 0.2f, size = 0.3f))
    private val right = specOf(Mask(mask = plusMask(), x = 0.8f, size = 0.3f))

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
            fields.flatMap { (seed, field) ->
                // Strict triangles are a still frame's rule only: mid-morph, the edges that carry a comet across the gap may be open.
                val still = morph.fraction <= 0f || morph.fraction >= 1f
                frameViolations("frame $frame mesh $seed", field, field.spec.strictTriangles && still, frame * FRAME_SECONDS)
            }
        }

        violations.shouldBeEmpty()
    }

    @Test
    fun `a morph between two masks keeps the nodes both show`() {
        val atFramed = presences(framed)
        val atPlus = presences(plus)
        val shared = atFramed.indices.filter { atFramed[it] > 0f && atPlus[it] > 0f }
        val fields = HashMap<Int, LayerField>()

        val lost = (0..STEPS).flatMap { step ->
            advance(fields, MorpheusGraphMorph(framed, plus, step / STEPS.toFloat()), step)
            val field = fields.values.single()
            shared.filter { node -> field.nodePresence(node) < min(atFramed[node], atPlus[node]) - TOLERANCE }.map { node -> "step $step node $node" }
        }

        shared.size shouldBeGreaterThan MIN_NODES
        shownOnlyIn(atFramed, atPlus).size shouldBeGreaterThan MIN_NODES
        shownOnlyIn(atPlus, atFramed).size shouldBeGreaterThan MIN_NODES
        lost.shouldBeEmpty()
    }

    @Test
    fun `scrubbing a morph between two masks back retraces it`() {
        val fields = HashMap<Int, LayerField>()
        fun scrubTo(step: Int, frameIndex: Int): List<NodeState> {
            advance(fields, MorpheusGraphMorph(framed, plus, step / STEPS.toFloat()), frameIndex)
            return fields.values.single().nodeStates()
        }
        val scrubbedThere = (0..STEPS).map { step -> scrubTo(step, step) }

        val scrubbedBack = (STEPS downTo 0).map { step -> scrubTo(step, 2 * STEPS - step) }

        scrubbedThere.distinct().size shouldBeGreaterThan STEPS / 2
        scrubbedBack.reversed() shouldBe scrubbedThere
    }

    @Test
    fun `a dissolve between masks of different families ends as the second draws standing still`() {
        val otherFamily = plus.copy(seed = plus.seed + 1)
        val fields = HashMap<Int, LayerField>()
        val shownCounts = (0..STEPS).map { step ->
            val morph = MorpheusGraphMorph(framed, otherFamily, step / STEPS.toFloat())
            advance(fields, morph, step)
            morphLayers(morph, TestFill).associate { layer -> layer.seed to fields.getValue(layer.seed).presences().count { it > 0f } }
        }

        shownCounts.first().keys shouldBe setOf(framed.seed)
        shownCounts[STEPS / 2].keys shouldBe setOf(framed.seed, otherFamily.seed)
        shownCounts.last().keys shouldBe setOf(otherFamily.seed)
        // On the last step before the end the leaving mesh is all but gone, so dropping it there shows no cut.
        shownCounts[STEPS - 1].getValue(framed.seed) shouldBeLessThan shownCounts.first().getValue(framed.seed) / 10
        fields.getValue(otherFamily.seed).presences() shouldBe presences(otherFamily)
    }

    // Presence only: dots' opacity and comet sparks do jump on the first moving frame after a retarget, whatever the shapes.
    @Test
    fun `retargeting a morph between two masks to a third starts from the screen and lands on the third`() = runTest {
        val atLeft = presences(left)
        val atRight = presences(right)
        val state = MorpheusGraphMorphState(left)
        val fields = HashMap<Int, LayerField>()
        var frameIndex = 0

        suspend fun seek(target: MorpheusGraphSpec, fraction: Float): List<Float> {
            state.seekTo(target, fraction)
            advance(fields, state.morph, frameIndex++)
            return fields.values.single().presences()
        }
        val interrupted = seek(right, INTERRUPT_FRACTION)

        val retargeted = seek(solid, 0f)
        val justAfter = seek(solid, JUST_AFTER)
        val landed = seek(solid, 1f)

        // Lit by a comet alone, so lost if the new morph starts from either mask instead of the screen.
        interrupted.indices.count { interrupted[it] > MAX_PRESENCE_STEP && atLeft[it] == 0f && atRight[it] == 0f } shouldBeGreaterThan 0
        for ((before, after) in listOf(interrupted to retargeted, retargeted to justAfter)) {
            before.zip(after).maxOf { (was, now) -> abs(now - was) } shouldBeLessThan MAX_PRESENCE_STEP
        }
        landed shouldBe presences(solid)
    }

    @Test
    fun `following a position across masks and back shows each at its page and a morph of the pair between`() = runTest {
        val specs = listOf(framed, plus, solid)
        val state = MorpheusGraphMorphState(framed)
        val follower = MorphFollower(state, jumpThreshold = 1f, scope = this)
        val fields = HashMap<Int, LayerField>()

        val stepsThere = (0..2 * PAGE_STEPS).toList()
        val shown = (stepsThere + stepsThere.reversed()).mapIndexed { frameIndex, step ->
            follower.follow(step / PAGE_STEPS.toFloat(), specs, tween())
            advance(fields, state.morph, frameIndex)
            state.morph to fields.values.single().presences()
        }
        val (forward, back) = shown.chunked(stepsThere.size)

        for (pass in listOf(forward, back.reversed())) {
            specs.forEachIndexed { page, spec -> pass[page * PAGE_STEPS].second shouldBe presences(spec) }
            pass[PAGE_STEPS / 2].first shouldBe MorpheusGraphMorph(specs[0], specs[1], 0.5f)
            pass[PAGE_STEPS + PAGE_STEPS / 2].first shouldBe MorpheusGraphMorph(specs[1], specs[2], 0.5f)
        }
    }

    @Test
    fun `comets between masks that share no nodes leave cells only the first shows and land on cells only the second shows`() {
        val atLeft = presences(left)
        val atRight = presences(right)
        val fields = HashMap<Int, LayerField>()
        advance(fields, MorpheusGraphMorph(left, right, 0.5f), 0)
        val field = fields.values.single()
        val onlyLeft = shownOnlyIn(atLeft, atRight).map(field::nodeHome)
        val onlyRight = shownOnlyIn(atRight, atLeft).map(field::nodeHome)
        val cell = max(WIDTH, HEIGHT) / DENSITY

        atLeft.indices.none { atLeft[it] > 0f && atRight[it] > 0f } shouldBe true
        field.cometHeads.size shouldBeGreaterThan 0
        for (head in field.cometHeads) {
            onlyLeft.minOf { (it - Offset(head.sourceX, head.sourceY)).getDistance() } shouldBeLessThan cell
            onlyRight.minOf { (it - Offset(head.targetX, head.targetY)).getDistance() } shouldBeLessThan cell
        }
    }

    /** The nodes each mesh shows on the last of [morphs], played in order. */
    private fun shownNodes(morphs: List<MorpheusGraphMorph>): Map<Int, List<Int>> {
        val fields = HashMap<Int, LayerField>()
        morphs.forEachIndexed { frame, morph -> advance(fields, morph, frame) }
        return fields.mapValues { (_, field) -> (0 until field.nodeCount).filter { field.nodePresence(it) > 0f } }
    }

    /** The nodes with some presence in [shown] and none in [hidden]. */
    private fun shownOnlyIn(shown: List<Float>, hidden: List<Float>): List<Int> = shown.indices.filter { shown[it] > 0f && hidden[it] == 0f }

    /** Every node's presence with the one-layer [spec] standing still. */
    private fun presences(spec: MorpheusGraphSpec): List<Float> {
        val fields = HashMap<Int, LayerField>()
        advance(fields, MorpheusGraphMorph(spec, spec, 0f), 0)
        return fields.values.single().presences()
    }

    /** What of a node follows the morph's fraction alone; its dot's opacity also follows its edges, which fade over time. */
    private data class NodeState(val presence: Float, val heat: Float)

    private fun LayerField.nodeStates(): List<NodeState> = List(nodeCount) { NodeState(nodePresence(it), nodeHotWeight(it)) }

    private fun LayerField.presences(): List<Float> = List(nodeCount, ::nodePresence)

    /** Advances every mesh [morph] draws, one field each, by its layer's seed. */
    private fun advance(fields: HashMap<Int, LayerField>, morph: MorpheusGraphMorph, frame: Int) {
        for (layer in morphLayers(morph, TestFill)) {
            val field = fields.getOrPut(layer.seed) { LayerField(layer.spec, layer.seed, max(WIDTH, HEIGHT), PX_PER_DP) }
            field.spec = layer.spec
            field.shape = layer.shape
            field.advance(frame * FRAME_SECONDS, WIDTH, HEIGHT)
        }
    }

    private fun specOf(shape: ShapePrimitive): MorpheusGraphSpec {
        val layer = MorpheusGraphLayerSpec(shapes = listOf(shape), density = DENSITY, envelopeFloor = 0f, hotNodeShare = 0.5f, comets = WideSparks)
        return MorpheusGraphSpec(seed = 3, layers = listOf(layer))
    }

    private companion object {
        val TestFill = MorpheusGraphFill.Solid(Color.White)
        val WideSparks = MorpheusGraphComets(spark = 1f, zone = 0.75f)
        const val DENSITY = 30f
        const val WIDTH = 1280f
        const val HEIGHT = 720f
        const val PX_PER_DP = 2f
        const val FRAME_SECONDS = 1f / 60f
        const val STEPS = 20
        const val PAGE_STEPS = 4

        /** While comets fly. */
        const val INTERRUPT_FRACTION = 0.5f

        /** A frame's step of an eased morph as it leaves its start is about this small. */
        const val JUST_AFTER = 0.001f
        const val MAX_PRESENCE_STEP = 0.05f

        /** Enough nodes on each side of a morph for it to say something. */
        const val MIN_NODES = 10
        const val TOLERANCE = 1e-5f
    }
}
