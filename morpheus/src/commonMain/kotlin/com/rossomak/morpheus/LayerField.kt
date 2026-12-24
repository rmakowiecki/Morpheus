@file:OptIn(ExperimentalMorpheusGraphApi::class)

// Every tuning value with a meaning of its own is either a spec field or a named constant below. What
// detekt flags here is the arithmetic of the formulas themselves (the 0.5 of a cell's center, the 2
// that turns 0..1 into -1..1), which naming individually would only bury.
@file:Suppress("MagicNumber", "LoopWithTooManyJumpStatements", "TooManyFunctions", "LongParameterList")

package com.rossomak.morpheus

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.util.lerp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Rings of cells past every edge, so nodes drifting in from off-surface keep the borders populated. */
private const val BORDER_RING = 2

/** A node whose home sits further outside the surface than this many cells starts fading out, and is gone half a cell later. */
private const val BORDER_FADE_START_CELLS = 1f
private const val BORDER_FADE_END_CELLS = 1.5f

/** A frame gap longer than this (a pause, a page swipe) advances fades and drift by this much only. */
private const val MAX_STEP_SECONDS = 0.1f

/** How many spec values [LayerField] settles a fixed triangulation with: four edge filters and four rest-alpha inputs. */
private const val SETTLED_FILTER_COUNT = 8

// Drift: three sine octaves per axis at non-rational ratios, so a node's path wanders instead of
// tracing a closed Lissajous loop.
private const val DRIFT_FREQUENCY_BASE_PRIMARY = 0.115f
private const val DRIFT_FREQUENCY_BASE_SECONDARY = 0.095f
private const val DRIFT_FREQUENCY_SPREAD = 0.075f
private const val DRIFT_SCALE_FLOOR = 0.35f
private const val DRIFT_OCTAVE_WEIGHT_COARSE = 0.55f
private const val DRIFT_OCTAVE_WEIGHT_MEDIUM = 0.30f
private const val DRIFT_OCTAVE_WEIGHT_FINE = 0.15f
private const val DRIFT_OCTAVE_RATIO_MEDIUM = 1.73f
private const val DRIFT_OCTAVE_RATIO_FINE = 2.61f

private const val EDGE_PULSE_SPEED = 1.6f
private const val EDGE_PULSE_FLOOR = 0.4f

/** Edges and dots fainter than this aren't drawn. */
internal const val MIN_VISIBLE_ALPHA = 0.004f

/** How long an edge takes to fade fully in or out when it enters or leaves the edge set, so nothing pops. */
private const val EDGE_FLIP_FADE_SECONDS = 0.6f

/** How many nearest neighbours [EdgeRule.Proximity] offers [enforceMinDegree] as repair candidates. */
private const val PROXIMITY_REPAIR_NEIGHBOURS = 6

/**
 * Width of the soft band in which a node fades in or out as its shape density (or the hot node share)
 * passes the node's own roll. Wider means softer morphs, but more nodes left part way in a still frame.
 */
private const val ROLL_BAND = 0.1f

/** A node at least this present joins the mesh; fainter ones are left out of it entirely. */
private const val PRESENT_THRESHOLD = 0.05f

/**
 * Under the rules that re-settle every frame, a node that is not yet in the mesh joins only once this
 * present, so a fraction jittering around one node's switch (a finger resting on a pager) doesn't
 * flip it in and out every frame. [EdgeRule.FixedTriangulation] needs none: during a morph its mesh
 * comes from the two ends, not from the frame's presences.
 */
private const val PRESENT_JOIN_THRESHOLD = 0.15f

/** The span of a morph's fraction over which one node fades between its presences at the two ends. */
internal const val MORPH_FADE_WINDOW = 0.2f

/**
 * The switch fraction a relay morph centres its hand-over on: at a [MorpheusGraphLayerSpec.morphGap] of 0 its leaving
 * nodes switch below it and its arriving nodes above it (see [SwitchOrder.relayed]), and free-running comets fly
 * around it.
 */
internal const val MORPH_RELAY_SPLIT = 0.5f

/** The widest [MorpheusGraphLayerSpec.morphGap]: a longer pause leaves the two sweeps too short to read as fronts. */
private const val MAX_MORPH_GAP = 0.8f

/**
 * How far a smooth noise over the surface moves a node's switch fraction either way, so a morph's front
 * is ragged rather than a clean curve. The noise varies over a few cells, so neighbours switch nearly
 * together and a node leaving and the node arriving beside it keep pace.
 */
private const val MORPH_FRONT_JITTER = 0.15f

/** Spatial frequencies of the front noise, in radians per cell; non-rational ratios so it never tiles. */
private const val FRONT_NOISE_FREQUENCY_X = 0.9f
private const val FRONT_NOISE_FREQUENCY_Y = 0.7f
private const val FRONT_NOISE_FREQUENCY_DIAGONAL = 0.45f
private const val FRONT_NOISE_SEED_SALT = 0x2F6B_1D3

/**
 * A dissolve's sweep (see [LayerShape.Vanish]) is laid out in cells of the window's longer side over
 * this many, whatever each mesh's own density, so both meshes sample one and the same sweep. Its
 * frequencies are in radians per such cell.
 */
private const val SWEEP_CELLS = 20f
private const val SWEEP_FREQUENCY_X = 0.55f
private const val SWEEP_FREQUENCY_Y = 0.4f
private const val SWEEP_FREQUENCY_DIAGONAL = 0.3f
private const val SWEEP_PHASE_X = 1.3f
private const val SWEEP_PHASE_Y = 0.4f
private const val SWEEP_PHASE_DIAGONAL = 2.1f

/** Presences at a morph's two ends closer than this count as equal: the node has no switch and simply blends between them. */
private const val MORPH_CHANGE_EPSILON = 1e-3f

/** Closeness spreads narrower than this give no order, and a morph switches its nodes in roll order instead. */
private const val MORPH_MIN_CLOSENESS_SPREAD = 1e-3f

/**
 * How far a head travels, in head radii, while a comet-lit node lights up, centred on where the head's rim
 * reaches it. A rim crosses a node within a frame or two at the morph's fastest, so without this a node would pop in.
 */
private const val COMET_LEAD_RADII = 0.5f

/** The shortest a comet's tail is, in head radii, whatever [MorpheusGraphComets.tail] asks: a node never pops out. */
private const val COMET_MIN_TAIL_RADII = 0.25f

/**
 * How far the layer's front noise moves the radius a node sees a head at, either way, as a share of the
 * radius: the patch a head lights has a ragged rim rather than a clean circle.
 */
private const val COMET_RADIUS_JITTER = 0.25f

/** Share of a comet's nodes that heat up as it reaches them, at a [MorpheusGraphComets.spark] of 1. */
private const val COMET_SPARK_SHARE = 0.4f

/** Per morph nesting level: presences at both ends, closeness to each end's shape, then each node's switch fraction. */
private const val SCRATCH_SLOTS_PER_LEVEL = 5

/** An edge drawn fainter than this does not count toward a node's two visible edges. */
internal const val EDGE_VISIBLE_ALPHA = 0.02f

/** A node's dot drawn fainter than this counts as not drawn. */
internal const val NODE_VISIBLE_ALPHA = 0.03f

/**
 * A node's dot is at full alpha once its second-brightest edge reaches this share of the edge alpha
 * nominal at the node's depth and presence, and fades out below it, reaching zero at [EDGE_VISIBLE_ALPHA].
 */
internal const val NODE_FULL_AT_EDGE_SHARE = 0.35f

/**
 * Cap on [LayerField]'s dot/edge alpha rounds. Each round only lowers alphas, so they settle on their
 * own; a dot whose edges barely clear [EDGE_VISIBLE_ALPHA] can keep sinking for many rounds, and the
 * removal-only pass after the cap hides it instead.
 */
internal const val MAX_ALPHA_ROUNDS = 16

/**
 * How far over [EDGE_VISIBLE_ALPHA] an edge must be drawn at rest to count toward the mesh rules: one
 * drawn fainter reads as missing, so a node or join held only by such edges is repaired or pruned
 * instead. The margin covers drift stretching an edge.
 */
private const val VISIBLE_EDGE_MARGIN = 2f

/**
 * Cap on how many times a strict mesh re-settles without edges its own triangles leave too faint to
 * see; each pass only drops edges, and one more is rarely needed.
 */
private const val MAX_VISIBILITY_PASSES = 3

/** Cap on [LayerField]'s triangle fill rounds; one raise rarely enables another, so they settle fast. */
private const val MAX_TRIANGLE_FILL_ROUNDS = 3

/** An alpha round that lowers no dot by more than this counts as settled. */
internal const val ALPHA_SETTLE_EPSILON = 1e-4f

/** How much brighter than an edge a dot may be before "Show violations" doubts the alpha rule held. */
private const val ALPHA_RULE_TOLERANCE = 1e-4f

private val ViolationColor = Color(0xFFFF1744)

/** Rings the nodes of a drawn graph smaller than [MIN_GRAPH_NODES]. */
private val SmallGraphColor = Color(0xFFFFAB00)
private const val VIOLATION_RING_RADIUS_DP = 7f
private const val VIOLATION_RING_STROKE_DP = 1.5f

/** Draws the comet heads in the comet debug overlays: one color that stands out over any fill. */
private val CometDebugColor = Color(0xFF00E5FF)
private const val COMET_DEBUG_STROKE_DP = 1.5f
private const val COMET_DEBUG_DOT_DP = 3f
private const val COMET_DEBUG_PATH_ALPHA = 0.35f

/** One color per comet piece, in turn, in the comet debug overlays; grey for a piece that sends or takes nothing. */
private val CometPieceColors = listOf(
    Color(0xFFFF4081),
    Color(0xFF76FF03),
    Color(0xFFFFEA00),
    Color(0xFF00B0FF),
    Color(0xFFFF9100),
    Color(0xFFD500F9),
    Color(0xFF1DE9B6),
    Color(0xFFFFFFFF),
)
private val CometIdlePieceColor = Color(0xFF808080)
private const val COMET_PIECE_MARKER_DP = 3f
private const val COMET_CENTROID_ARM_DP = 7f
private const val COMET_MATCH_ALPHA = 0.6f

/** The start shape's cells in this tint and the end shape's in the other, stronger the deeper inside. */
private val CometStartClearanceColor = Color(0xFF00E676)
private val CometEndClearanceColor = Color(0xFFFF1744)
private const val COMET_CLEARANCE_ALPHA_PER_STEP = 0.06f
private const val COMET_CLEARANCE_MAX_ALPHA = 0.45f
private const val COMET_CLEARANCE_LEVELS = 8

/** The density overlay reuses the clearance tints, so the two agree on which end of a morph is which. */
private const val DENSITY_TINT_MAX_ALPHA = COMET_CLEARANCE_MAX_ALPHA
private const val DENSITY_TINT_LEVELS = 8

/** Under this density a sample draws nothing, so the faint tail of a falloff doesn't tint the whole surface. */
private const val DENSITY_TINT_MIN = 0.01f
private const val DENSITY_SAMPLES_PER_CELL = 2

/** A plain node's dot alpha before layer alpha and depth; raised to the layer's edge alpha when that is higher. */
internal const val NODE_ALPHA = 0.85f
private const val HOT_NODE_SCALE = 1.4f
private const val NODE_SIZE_FLOOR = 0.2f

/** How much a far node shrinks at full [MorpheusGraphLayerSpec.depthDimming]. */
private const val DEPTH_SIZE_SHRINK = 0.45f

/**
 * One layer's mesh: the cells of its grid, and the nodes and edges they become.
 *
 * Every cell has a record here, indexed as a "node" throughout this file, whether or not it is active; a
 * cell is a node of the mesh only while it is active (see the glossary). The grid is fixed: the cell size
 * comes from [referenceSize] (the window's longer side) rather than the surface, and every cell draws its
 * randoms from a hash of its own column, row and [seed]. So a surface that grows only adds cells, nodes
 * that already exist never move, and a surface that shrinks keeps its grid and fades the nodes now outside it.
 *
 * Which nodes show is decided every frame, not at build time, by [shape]: under one spec, a node's
 * presence rises from 0 to 1 as the density at its home (see [MorpheusGraphEnvelope]) passes its
 * own random roll. Under a morph, each node takes its presence at the two ends and only switches
 * between them, over a short window around a fraction of its own: nodes leaving go furthest from the
 * shape being morphed into first, nodes arriving go nearest to the shape being morphed out of first.
 * So a node present at both ends stays untouched, the shape recedes or grows as a front, and scrubbing
 * back retraces it exactly. Comets carry light from the nodes only the start shows to the nodes only the end
 * shows (see [cometStreams]), lighting the nodes they pass that neither end shows, each once.
 * Only nodes present enough join the mesh. [spec] and [shape] may change
 * freely within the morph family ([isSameMorphFamily]); anything else needs a new field.
 *
 * Per frame, [advance] moves the nodes, settles the edge set through [enforceMinDegree], and derives
 * each edge's and node's alpha; [draw] only paints what [advance] decided. Internal rather than private
 * so tests can check the invariants on real layers.
 */
@Suppress("LargeClass") // One field's whole frame, from node motion to the violation rings, shares its state.
internal class LayerField(
    spec: MorpheusGraphLayerSpec,
    private val seed: Int,
    referenceSize: Float,
    private val pxPerDp: Float,
) {
    var spec: MorpheusGraphLayerSpec = spec
        set(value) {
            require(value.isSameMorphFamily(field)) { "A layer field only morphs within its morph family" }
            field = value
        }

    /** Which nodes show; see the class doc. [spec] still carries every other value, interpolated. */
    var shape: LayerShape = LayerShape.Of(spec)

    private val cell = referenceSize / spec.density.coerceAtLeast(1f)
    private val sweepCell = referenceSize / SWEEP_CELLS
    private val envelopes = MeshEnvelopes(seed)
    private val envelope = envelopes.own
    private val frontNoisePhases = Random(seed xor FRONT_NOISE_SEED_SALT).let { random -> FloatArray(3) { random.nextFloat() * TWO_PI } }

    private val nodes = ArrayList<NodeTraits>()
    private var count = 0
    private var coveredColumns = 0
    private var coveredRows = 0
    private var hasCoverage = false

    private var homeX = FloatArray(0)
    private var homeY = FloatArray(0)
    private var positionsX = FloatArray(0)
    private var positionsY = FloatArray(0)
    private var presences = FloatArray(0)
    private var presentMask = BooleanArray(0)

    /** Per-node working arrays for [shape]'s presences, [SCRATCH_SLOTS_PER_LEVEL] per morph nesting level; see [evaluateShape]. */
    private val shapeScratch = ArrayList<FloatArray>()

    /** Each node's switch fraction in the top-level morph, NaN for a node the same at both ends. */
    private var switchFractions = FloatArray(0)

    /** Whether each node switching in the top-level morph is arriving (more present at its end) rather than leaving. */
    private var switchArrivals = BooleanArray(0)

    /** Whether the top-level morph [switchFractions] were last ranked for is a relay (see [rankSwitches]). */
    private var topLevelRelays = false

    /** The comets of each morph nesting level, and when each lights each node. */
    private val cometTracks = CometTracks()

    /** What the current morph, or the last one, keeps for its whole run; see [MorphCache]. */
    private var morphCache: MorphCache? = null

    /** The [EdgeRule.FixedTriangulation] mesh of each end of the current morph, and how its edges switch. */
    private val morphMesh: MorphMesh? get() = morphCache?.mesh

    /** Whether the last [advance] was part way through a morph. */
    private var wasMidMorph = false

    /**
     * False only in tests: then every frame part way through a morph evaluates both ends' shapes and each node's hot
     * weight again, and a still frame at a morph's end settles its mesh again, as without [morphCache]. The morph's
     * meshes are built once either way.
     */
    internal var cachesMorphs = true

    /** False only in tests and benchmarks, to run every frame as without the still-frame cache. */
    internal var cachesStillFrames = true

    /**
     * What [presences], [hotWeights] and [switchFractions] were last computed for: while [shape], [spec], the surface,
     * the pool and [cachesMorphs] stay the same, so do they. Null before the first frame and while [cachesStillFrames]
     * is off. Fields rather than one key object, so a frame that computes them allocates nothing.
     */
    private var presenceShape: LayerShape? = null
    private var presenceSpec: MorpheusGraphLayerSpec? = null
    private var presenceWidth = Float.NaN
    private var presenceHeight = Float.NaN
    private var presenceCount = -1
    private var presenceCachesMorphs = true

    /** Each node's [borderFactor] on a [borderFactorsWidth] × [borderFactorsHeight] surface, for a pool of its size. */
    private var borderFactors = FloatArray(0)
    private var borderFactorsWidth = Float.NaN
    private var borderFactorsHeight = Float.NaN

    /** The nodes with a presence above 0, ascending, for a rule that settles its mesh from positions; listed with the presences. */
    private var positiveNodes = IntArray(0)
    private var positiveNodeCount = 0

    /** Whether this frame kept the last frame's presences. */
    private var presencesHeld = false

    /** True when [positiveNodes] are positioned before the mesh: under a rule that settles its mesh from positions, with [cachesStillFrames]. */
    private val positionsBeforeMesh: Boolean get() = cachesStillFrames && spec.edgeRule != EdgeRule.FixedTriangulation

    /** The surface the last [advance] positioned the nodes on. */
    private var surfaceWidth = 0f
    private var surfaceHeight = 0f

    /** The memory every settle of this layer reuses. */
    private val meshWorkspace = MeshWorkspace()

    /** Held so a settle doesn't allocate a capturing lambda. */
    private val nodeDepths = NodeDepths { nodes[it].depth }
    private var hotWeights = FloatArray(0)
    private var brightestEdgeAlphas = FloatArray(0)
    private var secondEdgeAlphas = FloatArray(0)
    private var visibleEdgeCounts = IntArray(0)
    private var nodeAlphas = FloatArray(0)
    private var glowFactors = FloatArray(0)

    /** The drawn edges, ascending by key: [topology]'s edges and any still fading out after leaving it. */
    private var edgeKeys = LongArray(0)

    /** Each drawn edge's fade times its morph weight, as drawn. */
    private var edgeFades = FloatArray(0)

    /** Each drawn edge's own fade, kept while it fades out after leaving the set. */
    private var ownFadeAlphas = FloatArray(0)

    /** Each drawn edge's weight in the running morph, which a morph that stops leaves it at; 1 outside a morph. */
    private var morphEdgeWeights = FloatArray(0)

    /** Each drawn edge's index in [topology]'s edges, -1 for one fading out after leaving it. */
    private var edgeTopologyIndices = IntArray(0)

    /** The arrays [updateFadingEdges] merges the next frame's drawn edges into, swapped with the drawn ones after. */
    private var mergedKeys = LongArray(0)
    private var mergedAlphas = FloatArray(0)
    private var mergedWeights = FloatArray(0)
    private var mergedTopologyIndices = IntArray(0)

    /** The edges of the [topology] [updateFadingEdges] last merged. */
    private var mergedTopologyEdges = LongArray(0)

    /** Each edge's alpha from length, depth, fade and layer alpha alone, before its dots limit it. */
    private var rawEdgeAlphas = FloatArray(0)

    /** Each edge's alpha as drawn, before pulse: [rawEdgeAlphas] limited by the dimmer of its two dots. */
    private var edgeAlphas = FloatArray(0)
    private var edgeCount = 0

    /**
     * Goes up whenever the drawn edges' keys change, an edge only fading doesn't count, and whenever the node pool
     * grows. Each reader keeps the generation it last acted on, so one that doesn't run every frame still sees a
     * change, and no reader clears another's.
     */
    private var drawnEdgesGeneration = 0

    /** [fillDrawnTriangles]' triangles, and the [drawnEdgesGeneration] they were found for. */
    private var triangleCache = IntArray(0)
    private var triangleCacheGeneration = -1

    /** Each node's drawn edges, and the [drawnEdgesGeneration] they were listed for. */
    private val incidentEdges = IncidentEdges()
    private var incidentEdgesGeneration = -1

    /** Each node's [depthAlpha], for [depthAlphasDimming]; rebuilt when the pool or [MorpheusGraphLayerSpec.depthDimming] changes. */
    private var depthAlphas = FloatArray(0)
    private var depthAlphasDimming = Float.NaN

    /**
     * The nodes the alpha settle covers, ascending: present ones and the endpoints of drawn edges. Every other node
     * ends the settle at 0 in all of its alpha values. The last frame's list is kept to zero the nodes that leave it.
     */
    private var relevantNodes = IntArray(0)
    private var previousRelevantNodes = IntArray(0)
    private var previousRelevantCount = 0

    /** The [drawnEdgesGeneration] [relevantNodes] were listed for; -1 once the presences change, so they are listed again. */
    private var relevantNodesGeneration = -1

    /** Each relevant node's dot alpha with two healthy edges, and the second-brightest edge alpha it is full at, this frame. */
    private var dotBaseAlphas = FloatArray(0)
    private var dotFullAts = FloatArray(0)

    /** The drawn edges with a raw alpha above 0: every other edge is drawn at its raw alpha and never limited. */
    private var liveEdges = IntArray(0)

    /** The edges the alpha settle's last edge limit changed, and the dots its last round changed or its removal pass hid. */
    private var changedEdges = IntArray(0)
    private var changedEdgeCount = 0
    private var changedDots = IntArray(0)
    private var changedDotCount = 0

    /** The nodes a round of the alpha settle recomputes: both endpoints of every edge the last edge limit changed. */
    private var frontier = IntArray(0)
    private var frontierCount = 0

    /** Per node, the last [markStamp] it was marked with: as an endpoint of a drawn edge, or as a frontier node. */
    private var nodeMarks = IntArray(0)
    private var markStamp = 0

    /** The edge-filter and rest-alpha values [EdgeRule.FixedTriangulation] last settled with; a change re-settles it. */
    private val settledFilters = FloatArray(SETTLED_FILTER_COUNT)

    /** Drift and wave time, each already multiplied by its speed, so a speed change never jumps a node. */
    private var driftClock = 0f
    private var waveTravel = 0f

    /** The last edge set [enforceMinDegree] settled on. */
    internal var topology = MeshTopology(LongArray(0), BooleanArray(0), repairedEdgeCount = 0, prunedNodeCount = 0, converged = true)
        private set

    /** Every node in the pool, absent ones included. */
    internal val nodeCount: Int get() = count
    internal var visibleNodeCount = 0
        private set

    /** How many comet streams the current morph sends, 0 when not morphing. */
    internal val cometCount: Int get() = if (shape is LayerShape.Morph) cometTracks.topLevel?.streamCount ?: 0 else 0

    /** The current morph's comet heads, none when not morphing. */
    internal val cometHeads: List<CometHead> get() = if (shape is LayerShape.Morph) cometTracks.topLevel?.heads.orEmpty() else emptyList()

    /** True once a comet overlay has made the running morph's comets build the data only overlays read. */
    internal val isCometDebugPlanBuilt: Boolean get() = cometTracks.topLevel?.streams?.isDebugPlanBuilt == true

    /** How many points [draw]'s density overlay has evaluated since the field was built. */
    internal var densitySamplesEvaluated = 0
        private set

    /** The brightest presence the current morph's comets give node [index], 0 when not morphing. */
    internal fun nodeCometPeak(index: Int): Float = if (shape is LayerShape.Morph) cometTracks.topLevel?.peaks?.get(index) ?: 0f else 0f

    /** How much of the morph node [index]'s comet light takes to fade behind the last head to pass it, 0 when not morphing. */
    internal fun nodeCometDarkFade(index: Int): Float = if (shape is LayerShape.Morph) cometTracks.topLevel?.darkFadeOf(index) ?: 0f else 0f

    /** How many nodes only a comet lights that the current morph's mesh joins, 0 when not morphing. */
    internal val cometOnlyNodeCount: Int get() = if (shape is LayerShape.Morph && wasMidMorph) morphMesh?.cometOnlyNodeCount ?: 0 else 0

    /** How many times any node joined or left the mesh since the field was built. */
    internal var meshMembershipChanges = 0
        private set

    /** Nodes present enough to join the mesh that [enforceMinDegree] still had to prune. */
    internal var prunedNodeCount = 0
        private set
    internal val repairedEdgeCount: Int get() = topology.repairedEdgeCount

    /** How many times the topology was settled, a morph's mesh builds included, and how many morph meshes were built, since the field was built. */
    internal var settleCount = 0
        private set
    internal var morphMeshBuildCount = 0
        private set

    /** Face-first settles of this field, and how many fell back to the repair rounds. */
    internal val facesFirstSettleCount: Int get() = meshWorkspace.facesFirstSettles
    internal val facesFirstFallbackCount: Int get() = meshWorkspace.facesFirstFallbacks

    /** The last [advance]'s alpha settle: how many rounds it took, and whether it stopped at [MAX_ALPHA_ROUNDS] before settling. */
    internal var alphaRounds = 0
        private set
    internal var alphaRoundCapHit = false
        private set

    /** The last [advance]'s alpha settle: how many frontier nodes its rounds after the first recomputed, all rounds summed. */
    internal var alphaFrontierVisits = 0
        private set

    /** The last [advance]'s relevant nodes (see [relevantNodes]) and drawn edges with a raw alpha above 0. */
    internal var relevantNodeCount = 0
        private set
    internal var liveEdgeCount = 0
        private set

    /** The last [advance]'s shape work: shape densities evaluated, nodes whose presence it computed, and nodes it positioned. */
    internal var shapeDensitiesEvaluated = 0
        private set
    internal var presencesComputed = 0
        private set
    internal var positionsComputed = 0
        private set

    /** Since the field was built, with [cachesStillFrames]: frames that kept the last frame's presences, and frames that computed them. */
    internal var stillFrameCacheHits = 0
        private set
    internal var stillFrameCacheMisses = 0
        private set

    /** The [topology] [prunedNodeCount] was counted on. */
    private var prunedTopology: MeshTopology? = null

    private var lastTimeSeconds = Float.NaN

    /**
     * Composites the offscreen layer [draw] paints into with plain source-over, at the fill's layer
     * alpha. Built on first draw: on desktop a paint needs the native graphics library, which geometry-only use never loads.
     */
    private val layerPaint by lazy(LazyThreadSafetyMode.NONE) { Paint() }

    /** The edges and dots [draw] paints, refilled every frame. */
    internal val pointBatches = PointBatches()

    /** The offscreen layer's bounds, rebuilt only when the surface's size changes. */
    private var layerBounds = Rect.Zero

    /** Edge alpha of node [index]'s brightest edge, as of the last [advance]. */
    internal fun brightestEdgeAlpha(index: Int): Float = brightestEdgeAlphas[index]

    /** Edge alpha of node [index]'s second-brightest edge, as of the last [advance]. */
    internal fun secondEdgeAlpha(index: Int): Float = secondEdgeAlphas[index]

    /** How many of node [index]'s edges are at or above [EDGE_VISIBLE_ALPHA], as of the last [advance]. */
    internal fun visibleEdgeCount(index: Int): Int = visibleEdgeCounts[index]

    /** Node [index]'s dot alpha, as of the last [advance]. */
    internal fun nodeAlpha(index: Int): Float = nodeAlphas[index]

    /** How hot node [index] is, from 0 to 1, as of the last [advance]: its dot's size and glow follow it. */
    internal fun nodeHotWeight(index: Int): Float = hotWeights[index]

    /** How much of its glow node [index]'s edges allow, from 0 to 1, as of the last [advance]. */
    internal fun nodeGlowFactor(index: Int): Float = glowFactors[index]

    /** Node [index]'s glow alpha as [draw] draws it, as of the last [advance]. */
    internal fun nodeHaloAlpha(index: Int): Float =
        spec.glowStrength * spec.alpha * depthAlphas[index] * glowFactors[index] * hotWeights[index] * presences[index]

    /** Node [index]'s depth, from 0 (far) to 1 (near), which never changes once the node exists. */
    internal fun nodeDepth(index: Int): Float = nodes[index].depth

    /** The grid's cell size, which sets the length edges fade over. */
    internal val cellSize: Float get() = cell

    /**
     * True while a running morph switches node [index] in or out, as of the last [advance]; false for a node the same at both
     * ends, and at either end, where the end's still spec is drawn and the switches aren't refreshed.
     */
    internal fun nodeSwitchesInMorph(index: Int): Boolean {
        val morph = shape as? LayerShape.Morph ?: return false
        return morph.fraction > 0f && morph.fraction < 1f && !switchFractions[index].isNaN()
    }

    /** Node [index]'s presence under [shape], border fade included, as of the last [advance]. */
    internal fun nodePresence(index: Int): Float = presences[index]

    /** Node [index]'s home, which never changes once the node exists. */
    internal fun nodeHome(index: Int): Offset = Offset(homeX[index], homeY[index])

    /**
     * Node [index]'s position this frame, drift and wave included, as of the last [advance]. With [cachesStillFrames],
     * only a node in [relevantNodes] is positioned every frame; any other holds an older frame's position.
     */
    internal fun nodePosition(index: Int): Offset = Offset(positionsX[index], positionsY[index])

    /** The [position]th of the last [advance]'s [relevantNodes]. */
    internal fun relevantNode(position: Int): Int = relevantNodes[position]

    /** Node [index]'s dot radius, before [PointBatches] draws it at its size bin's center, as of the last [advance]. */
    internal fun dotRadius(index: Int): Float {
        val depthShrink = 1f - DEPTH_SIZE_SHRINK * spec.depthDimming * (1f - nodes[index].depth)
        val hotScale = lerp(1f, HOT_NODE_SCALE, hotWeights[index])
        return spec.nodeSizeDp * pxPerDp * sizeFactor(index) * hotScale * depthShrink
    }

    /** The smallest dot radius [spec] allows: the smallest size roll, cold, at the far end of the depth range. */
    internal val smallestDotRadius: Float
        get() = spec.nodeSizeDp * pxPerDp * max(NODE_SIZE_FLOOR, 1f - spec.nodeSizeVariance) * (1f - DEPTH_SIZE_SHRINK * spec.depthDimming)

    /** The largest dot radius [spec] allows: the largest size roll, fully hot, at the near end of the depth range. */
    internal val largestDotRadius: Float
        get() = spec.nodeSizeDp * pxPerDp * (1f + spec.nodeSizeVariance) * HOT_NODE_SCALE

    /** The width every edge is drawn at. */
    internal val edgeStrokeWidth: Float
        get() = max(1f, spec.strokeWidthDp * pxPerDp)

    /** Calls [action] with each edge [draw] paints at [timeSeconds]: its alpha and its two nodes. */
    internal inline fun forEachVisibleEdge(timeSeconds: Float, action: (alpha: Float, start: Int, end: Int) -> Unit) {
        for (edge in 0 until drawnEdgeCount) {
            val alpha = drawnEdgeAlpha(edge, timeSeconds)
            if (alpha < MIN_VISIBLE_ALPHA) continue
            val key = drawnEdgeKey(edge)
            action(alpha, edgeStart(key), edgeEnd(key))
        }
    }

    /** Calls [action] with each node whose dot [draw] paints, and its alpha. */
    internal inline fun forEachVisibleDot(action: (node: Int, alpha: Float) -> Unit) {
        forEachRelevantNode { node ->
            val alpha = nodeAlpha(node)
            if (alpha >= MIN_VISIBLE_ALPHA) action(node, alpha)
        }
    }

    /**
     * Calls [action] with every node [draw] may paint, ascending: the last [advance]'s [relevantNodes], outside which
     * every dot alpha and glow factor is 0, or without [cachesStillFrames], the whole pool.
     */
    internal inline fun forEachRelevantNode(action: (node: Int) -> Unit) {
        if (cachesStillFrames) {
            for (position in 0 until relevantNodeCount) action(relevantNode(position))
        } else {
            for (node in 0 until nodeCount) action(node)
        }
    }

    /** How many edges [draw] paints, fading-out ones included, as of the last [advance]. */
    internal val drawnEdgeCount: Int get() = edgeCount

    internal fun drawnEdgeKey(edge: Int): Long = edgeKeys[edge]

    /** Drawn edge [edge]'s fade times its morph weight, as of the last [advance]. */
    internal fun drawnEdgeFade(edge: Int): Float = edgeFades[edge]

    /** Drawn edge [edge]'s alpha before the pulse, as the alpha settle left it in the last [advance]. */
    internal fun settledEdgeAlpha(edge: Int): Float = edgeAlphas[edge]

    /** Drawn edge [edge]'s alpha at [timeSeconds], pulse included — exactly what [draw] paints. */
    internal fun drawnEdgeAlpha(edge: Int, timeSeconds: Float): Float {
        if (spec.pulseDepth <= 0f) return edgeAlphas[edge]
        val key = edgeKeys[edge]
        val phase = timeSeconds * EDGE_PULSE_SPEED + nodes[edgeStart(key)].pulsePhase + nodes[edgeEnd(key)].pulsePhase
        val trough = 1f - (0.5f * sin(phase) + 0.5f)
        return edgeAlphas[edge] * (1f - spec.pulseDepth.coerceIn(0f, 1f) * (1f - EDGE_PULSE_FLOOR) * trough)
    }

    /**
     * [connectivityViolations] of the graph as drawn by the last [advance]: its visible edges between
     * visible dots.
     */
    internal fun drawnConnectivityViolations(): ConnectivityViolations {
        val visible = (0 until edgeCount).map { edgeKeys[it] to edgeAlphas[it] }.filter { (key, alpha) ->
            alpha >= EDGE_VISIBLE_ALPHA && nodeAlphas[edgeStart(key)] >= NODE_VISIBLE_ALPHA && nodeAlphas[edgeEnd(key)] >= NODE_VISIBLE_ALPHA
        }
        return connectivityViolations(count, LongArray(visible.size) { visible[it].first })
    }

    /** Moves the layer to [timeSeconds] on a [width] × [height] surface, under the current [spec]; [probe] times each phase. */
    fun advance(timeSeconds: Float, width: Float, height: Float, probe: LayerProbe? = null) {
        val isFirstFrame = lastTimeSeconds.isNaN()
        val stepSeconds = if (isFirstFrame) 0f else (timeSeconds - lastTimeSeconds).coerceIn(0f, MAX_STEP_SECONDS)
        lastTimeSeconds = timeSeconds
        if (isFirstFrame) {
            driftClock = timeSeconds * spec.driftSpeed
            waveTravel = timeSeconds * spec.waveSpeed
        } else {
            driftClock += stepSeconds * spec.driftSpeed
            waveTravel += stepSeconds * spec.waveSpeed
        }

        ensureCoverage(width, height)
        val morph = (shape as? LayerShape.Morph)?.takeIf { it.fraction > 0f && it.fraction < 1f }
        val presenceChanged = updateShape(morph, width, height)
        val filtersChanged = updateSettledFilters()
        probe?.lap(FramePhase.Shape)
        updateTopology(morph, width, height, resettles = isFirstFrame || presenceChanged || filtersChanged || wasMidMorph)
        probe?.lap(FramePhase.Mesh)
        updateFadingEdges(stepSeconds, isFirstFrame, morphing = morph != null)
        morph?.let { applyMorphEdgeWeights(it.fraction) }
        probe?.lap(FramePhase.EdgeFades)
        settleAlphas(probe)
    }

    /**
     * This frame's presences and hot weights, kept from the last frame while nothing they're computed from changed (see
     * [cachesStillFrames]), and the positions a rule that settles its mesh from positions reads. True if any node
     * joined or left the mesh.
     */
    private fun updateShape(morph: LayerShape.Morph?, width: Float, height: Float): Boolean {
        surfaceWidth = width
        surfaceHeight = height
        shapeDensitiesEvaluated = 0
        presencesComputed = 0
        positionsComputed = 0
        if (!cachesStillFrames) updatePositions()
        presencesHeld = cachesStillFrames && presencesStillHold(width, height)
        val changed = when {
            presencesHeld -> {
                stillFrameCacheHits++
                false
            }
            // Forgets the key, so turning the cache on misses: [positiveNodes] isn't listed meanwhile.
            !cachesStillFrames -> updatePresences(morph, width, height).also { presenceShape = null }
            else -> {
                stillFrameCacheMisses++
                updatePresences(morph, width, height).also { holdPresences(width, height) }
            }
        }
        if (positionsBeforeMesh) {
            if (!presencesHeld) listPositiveNodes()
            for (position in 0 until positiveNodeCount) updatePosition(positiveNodes[position])
        }
        return changed
    }

    /** This frame's [topology]: settled again when the rule, [morph] or [resettles] needs it, and the nodes it pruned. */
    private fun updateTopology(morph: LayerShape.Morph?, width: Float, height: Float, resettles: Boolean) {
        if (spec.edgeRule != EdgeRule.FixedTriangulation) {
            topology = settleTopology(positionsX, positionsY, presentMask, presences, spec)
        } else if (morph != null) {
            topology = morphMeshFor(morph, width, height).union
        } else if (resettles) {
            // Triangulated over homes: drift stays under a cell, so the mesh never tangles.
            topology = restingMorphEnd(width, height) ?: settleTopology(homeX, homeY, presentMask, presences, spec)
        }
        wasMidMorph = morph != null
        if (!presencesHeld || topology !== prunedTopology) {
            var pruned = 0
            for (index in 0 until count) if (presentMask[index] && !topology.alive[index]) pruned++
            prunedNodeCount = pruned
            prunedTopology = topology
        }
    }

    /**
     * The settle list, the positions of its nodes not positioned yet, which [probe] times as part of the shape, and the
     * alpha settle over the list.
     */
    private fun settleAlphas(probe: LayerProbe?) {
        updateDepthAlphas()
        if (!cachesStillFrames || relevantNodesGeneration != drawnEdgesGeneration) updateRelevantNodes()
        if (cachesStillFrames) {
            probe?.lap(FramePhase.AlphaSettle)
            // Positions every settle-list node not positioned before the mesh.
            for (position in 0 until relevantNodeCount) {
                val node = relevantNodes[position]
                if (!positionsBeforeMesh || presences[node] <= 0f) updatePosition(node)
            }
            probe?.lap(FramePhase.Shape)
        }
        updateAlphas()
        probe?.lap(FramePhase.AlphaSettle)
    }

    /** True if [presences], [hotWeights] and [switchFractions] still hold for this frame: nothing they're computed from changed. */
    private fun presencesStillHold(width: Float, height: Float): Boolean {
        val heldShape = presenceShape ?: return false
        val heldSpec = presenceSpec ?: return false
        return width == presenceWidth &&
            height == presenceHeight &&
            count == presenceCount &&
            cachesMorphs == presenceCachesMorphs &&
            (shape === heldShape || shape == heldShape) &&
            (spec === heldSpec || spec == heldSpec)
    }

    /** Remembers what this frame's presences were computed for, and has the settle list listed again. */
    private fun holdPresences(width: Float, height: Float) {
        presenceShape = shape
        presenceSpec = spec
        presenceWidth = width
        presenceHeight = height
        presenceCount = count
        presenceCachesMorphs = cachesMorphs
        relevantNodesGeneration = -1
    }

    private fun listPositiveNodes() {
        if (positiveNodes.size < count) positiveNodes = IntArray(count)
        var positive = 0
        for (index in 0 until count) if (presences[index] > 0f) positiveNodes[positive++] = index
        positiveNodeCount = positive
    }

    /**
     * Paints the layer into its own offscreen layer, composited onto the canvas once. Edges and glows
     * blend with each other there. A dot at [PUNCH_MIN_ALPHA] or above is punched out with [BlendMode.DstOut]
     * before any dot is added with [BlendMode.SrcOver]; see [drawDotBatches].
     *
     * A [LayerFill.Masked] layer is drawn in white first, then recolored as a whole while still
     * offscreen: [BlendMode.SrcIn] takes the base brush's color and keeps each pixel's alpha, and
     * [BlendMode.SrcAtop] blends each overlay over it the same way. The offscreen layer is composited
     * at the fill's [LayerFill.layerAlpha].
     *
     * Edges and dots are drawn in [pointBatches]. [probe] times each step and counts what was drawn, and its
     * switches skip steps entirely. [showDensity] tints the layer's density under it (see [drawDensity]), and
     * [cometDebug] picks the overlays the running morph's comets draw over it.
     */
    fun draw(
        scope: DrawScope,
        fill: LayerFill,
        halos: HaloBrushCache,
        timeSeconds: Float,
        showViolations: Boolean,
        probe: LayerProbe? = null,
        cometDebug: MorpheusGraphCometDebug = MorpheusGraphCometDebug.None,
        showDensity: Boolean = false,
    ) = with(scope) {
        val color = fill.maskColor
        layerPaint.alpha = fill.layerAlpha
        if (layerBounds.width != size.width || layerBounds.height != size.height) layerBounds = Rect(Offset.Zero, size)
        val bounds = layerBounds
        // Under the mesh and outside its offscreen layer, so no fill recolors the tint.
        val densityDrawCalls = if (showDensity) drawDensity() else 0
        drawIntoCanvas { canvas -> canvas.saveLayer(bounds, layerPaint) }
        // The save and its restore count as one draw call.
        var drawCalls = 1 + densityDrawCalls
        probe?.lap(FramePhase.Composite)
        pointBatches.resetDrawCalls()
        val drawnEdges = probe.timed(FramePhase.Edges, skip = probe?.stats?.skipEdges == true) { drawEdgeBatches(color, timeSeconds) }
        val drawnHalos = probe.timed(FramePhase.Halos, skip = probe?.stats?.skipHalos == true) { drawGlows(halos) }
        val drawnDots = probe.timed(FramePhase.Dots, skip = probe?.stats?.skipDots == true) { drawDotBatches(color) }
        // A skipped pass made no batch calls.
        drawCalls += drawnHalos + pointBatches.drawCalls
        if (fill is LayerFill.Masked) {
            drawCalls += probe.timed(FramePhase.Fill, skip = probe?.stats?.skipFillRecolor == true) {
                drawRect(brush = fill.base, blendMode = BlendMode.SrcIn)
                for (index in fill.overlays.indices) {
                    val overlay = fill.overlays[index]
                    drawRect(brush = overlay.brush, alpha = overlay.alpha, blendMode = BlendMode.SrcAtop)
                }
                1 + fill.overlays.size
            }
        }
        drawIntoCanvas { canvas -> canvas.restore() }
        probe?.lap(FramePhase.Composite)
        if (showViolations) drawCalls += drawViolations(timeSeconds)
        if (cometDebug.any) drawCalls += drawCometDebug(cometDebug)
        probe?.recordDrawn(edges = drawnEdges, halos = drawnHalos, dots = drawnDots, drawCalls = drawCalls)
    }

    /** One color per piece of [streams], grey for a piece that sends or takes no stream. */
    private fun pieceColors(streams: CometStreams): List<Color> =
        streams.pieces.mapIndexed { index, piece -> if (piece.sends) CometPieceColors[index % CometPieceColors.size] else CometIdlePieceColor }

    /**
     * The running morph's comet overlays that [debug] turns on (see [MorpheusGraphCometDebug]), all riding the
     * layer's wave like the nodes, the piece markers on the nodes' own positions. Nothing on a still frame.
     * Returns how many draw calls it made.
     */
    private fun DrawScope.drawCometDebug(debug: MorpheusGraphCometDebug): Int {
        val morph = (shape as? LayerShape.Morph)?.takeIf { it.fraction > 0f && it.fraction < 1f } ?: return 0
        val streams = cometTracks.topLevel?.streams ?: return 0
        val stroke = Stroke(width = COMET_DEBUG_STROKE_DP * pxPerDp)
        var drawCalls = 0
        fun waved(x: Float, y: Float) = Offset(x, y + envelope.waveOffsetY(spec, size.width, size.height, x, waveTravel))
        if (debug.clearance) {
            drawCalls += drawClearance(streams.startClearance, CometStartClearanceColor)
            drawCalls += drawClearance(streams.endClearance, CometEndClearanceColor)
        }
        // Only these two overlays need the pieces, which the streams build the first time they're asked for.
        val colors = if (debug.pieces || debug.centroids) pieceColors(streams) else emptyList()
        if (debug.pieces) {
            streams.pieces.forEachIndexed { index, piece ->
                // A piece's nodes can be outside the settle list, whose positions alone are kept current.
                val points = piece.nodes.map { node -> positionOf(node) { x, y -> Offset(x, y) } }
                val cap = if (piece.isSource) StrokeCap.Square else StrokeCap.Round
                drawPoints(points, PointMode.Points, colors[index], strokeWidth = COMET_PIECE_MARKER_DP * pxPerDp, cap = cap)
                drawCalls++
            }
        }
        if (debug.centroids) {
            val arm = COMET_CENTROID_ARM_DP * pxPerDp
            streams.matches.forEach { (source, target) ->
                val from = streams.pieces[source]
                val to = streams.pieces[target]
                drawLine(colors[source].copy(alpha = COMET_MATCH_ALPHA), waved(from.centerX, from.centerY), waved(to.centerX, to.centerY), strokeWidth = stroke.width)
                drawCalls++
            }
            streams.pieces.forEachIndexed { index, piece ->
                val center = waved(piece.centerX, piece.centerY)
                drawLine(colors[index], center - Offset(arm, 0f), center + Offset(arm, 0f), strokeWidth = stroke.width * 2f)
                drawLine(colors[index], center - Offset(0f, arm), center + Offset(0f, arm), strokeWidth = stroke.width * 2f)
                drawCalls += 2
            }
        }
        drawCalls += drawHeadOverlays(debug, streams.heads, morph.fraction, stroke, ::waved)
        return drawCalls
    }

    /** The overlays [debug] turns on for each of the [heads], at the morph's [fraction]. Returns how many draw calls it made. */
    private fun DrawScope.drawHeadOverlays(
        debug: MorpheusGraphCometDebug,
        heads: List<CometHead>,
        fraction: Float,
        stroke: Stroke,
        waved: (x: Float, y: Float) -> Offset,
    ): Int {
        var drawCalls = 0
        for (head in heads) {
            val source = waved(head.sourceX, head.sourceY)
            val target = waved(head.targetX, head.targetY)
            if (debug.paths) {
                drawLine(CometDebugColor.copy(alpha = COMET_DEBUG_PATH_ALPHA), source, target, strokeWidth = stroke.width)
                drawCalls++
            }
            if (debug.targets) {
                drawCircle(CometDebugColor, radius = COMET_DEBUG_DOT_DP * pxPerDp, center = target)
                drawCalls++
            }
            if (debug.endDiscs) {
                drawCircle(CometStartClearanceColor, radius = head.sourceRadius, center = source, style = stroke)
                drawCircle(CometEndClearanceColor, radius = head.targetRadius, center = target, style = stroke)
                drawCalls += 2
            }
            if (debug.heads) {
                val progress = head.progressAt(fraction) ?: continue
                val center = waved(lerp(head.sourceX, head.targetX, progress), lerp(head.sourceY, head.targetY, progress))
                drawCircle(CometDebugColor, radius = head.radiusAt(progress), center = center, style = stroke)
                drawCalls++
            }
        }
        return drawCalls
    }

    /**
     * The density under [shape] as a tint (see [drawEndDensity]): one for a still layer, and part way through a morph
     * one for its start and one for its end. An interrupted morph's frozen start is drawn as its nearest spec (see
     * [LayerShape.nearestSpec]), which only approximates the blend it froze at; where that is a [LayerShape.Vanish],
     * it draws nothing, since the other mesh of the dissolve draws that shape. Returns how many draw calls it made.
     */
    private fun DrawScope.drawDensity(): Int {
        var settled = shape
        while (settled is LayerShape.Morph && (settled.fraction <= 0f || settled.fraction >= 1f)) {
            settled = if (settled.fraction <= 0f) settled.from else settled.to
        }
        if (settled !is LayerShape.Morph) return drawEndDensity(settled, CometStartClearanceColor)
        return drawEndDensity(settled.from, CometStartClearanceColor) + drawEndDensity(settled.to, CometEndClearanceColor)
    }

    /**
     * [end]'s density, floor included and fill chance left out, sampled twice a cell so the tint shows the shape rather
     * than what the grid resolves, one batch of squares in [color] per level. Nothing for an end no node shows at.
     */
    private fun DrawScope.drawEndDensity(end: LayerShape, color: Color): Int {
        var leaf = end
        while (leaf is LayerShape.Morph) leaf = leaf.nearer
        if (leaf is LayerShape.Vanish) return 0
        val endSpec = leaf.nearestSpec
        val endEnvelope = envelopes.of(leaf)
        val step = cell / DENSITY_SAMPLES_PER_CELL
        val columns = ceil(size.width / step).toInt()
        val rows = ceil(size.height / step).toInt()
        // The wave carries samples from past the top and bottom onto the surface.
        val overscan = ceil(abs(spec.waveAmplitude) * size.height / step).toInt()
        val levels = List(DENSITY_TINT_LEVELS) { ArrayList<Offset>() }
        for (column in 0 until columns) {
            val x = (column + 0.5f) * step
            val waveOffset = envelope.waveOffsetY(spec, size.width, size.height, x, waveTravel)
            for (row in -overscan until rows + overscan) {
                val y = (row + 0.5f) * step
                val density = endEnvelope.densityAt(endSpec, size.width, size.height, x, y)
                densitySamplesEvaluated++
                if (density < DENSITY_TINT_MIN) continue
                levels[min(ceil(density * DENSITY_TINT_LEVELS).toInt(), DENSITY_TINT_LEVELS) - 1] += Offset(x, y + waveOffset)
            }
        }
        var drawCalls = 0
        levels.forEachIndexed { level, points ->
            if (points.isEmpty()) return@forEachIndexed
            val alpha = DENSITY_TINT_MAX_ALPHA * (level + 1) / DENSITY_TINT_LEVELS
            drawPoints(points, PointMode.Points, color.copy(alpha = alpha), strokeWidth = step, cap = StrokeCap.Square)
            drawCalls++
        }
        return drawCalls
    }

    /** [clearance]'s inside cells as squares in [color], one batch per depth level, stronger the deeper. */
    private fun DrawScope.drawClearance(clearance: Clearance?, color: Color): Int {
        clearance ?: return 0
        val levels = List(COMET_CLEARANCE_LEVELS) { ArrayList<Offset>() }
        clearance.forEachInsideCell { centerX, centerY, steps ->
            levels[min(steps, COMET_CLEARANCE_LEVELS) - 1] += Offset(centerX, centerY + envelope.waveOffsetY(spec, size.width, size.height, centerX, waveTravel))
        }
        var drawCalls = 0
        levels.forEachIndexed { level, points ->
            if (points.isEmpty()) return@forEachIndexed
            val alpha = min(COMET_CLEARANCE_ALPHA_PER_STEP * (level + 1), COMET_CLEARANCE_MAX_ALPHA)
            drawPoints(points, PointMode.Points, color.copy(alpha = alpha), strokeWidth = cell, cap = StrokeCap.Square)
            drawCalls++
        }
        return drawCalls
    }

    /** Adds the cells a grown surface needs, plus the border rings; never removes any. */
    private fun ensureCoverage(width: Float, height: Float) {
        val columns = ceil(width / cell).toInt()
        val rows = ceil(height / cell).toInt()
        if (hasCoverage && columns <= coveredColumns && rows <= coveredRows) return
        val newColumns = max(columns, coveredColumns)
        val newRows = max(rows, coveredRows)
        for (row in -BORDER_RING until newRows + BORDER_RING) {
            for (column in -BORDER_RING until newColumns + BORDER_RING) {
                val covered = hasCoverage && column < coveredColumns + BORDER_RING && row < coveredRows + BORDER_RING
                if (!covered) nodes += generateNode(column, row)
            }
        }
        coveredColumns = newColumns
        coveredRows = newRows
        hasCoverage = true
        growNodeArrays(nodes.size)
    }

    private fun growNodeArrays(newCount: Int) {
        homeX = FloatArray(newCount) { index -> nodes[index].homeX }
        homeY = FloatArray(newCount) { index -> nodes[index].homeY }
        positionsX = positionsX.copyOf(newCount)
        positionsY = positionsY.copyOf(newCount)
        presences = presences.copyOf(newCount)
        presentMask = presentMask.copyOf(newCount)
        switchFractions = switchFractions.copyOf(newCount)
        switchArrivals = switchArrivals.copyOf(newCount)
        hotWeights = hotWeights.copyOf(newCount)
        brightestEdgeAlphas = brightestEdgeAlphas.copyOf(newCount)
        secondEdgeAlphas = secondEdgeAlphas.copyOf(newCount)
        visibleEdgeCounts = visibleEdgeCounts.copyOf(newCount)
        nodeAlphas = nodeAlphas.copyOf(newCount)
        glowFactors = glowFactors.copyOf(newCount)
        relevantNodes = relevantNodes.copyOf(newCount)
        previousRelevantNodes = previousRelevantNodes.copyOf(newCount)
        dotBaseAlphas = FloatArray(newCount)
        dotFullAts = FloatArray(newCount)
        changedDots = IntArray(newCount)
        frontier = IntArray(newCount)
        nodeMarks = nodeMarks.copyOf(newCount)
        count = newCount
        drawnEdgesGeneration++
    }

    /** One node per cell, from randoms that depend only on the cell and [seed], never on spec values that morph. */
    private fun generateNode(column: Int, row: Int): NodeTraits {
        val random = Random(cellSeed(column, row, seed))
        // A random orientation per node, which both its jitter and its drift are written in, so no two
        // nodes' drift boxes line up into a visible square weave.
        val angle = random.nextFloat() * TWO_PI
        val nodeAxisX = cos(angle)
        val nodeAxisY = sin(angle)
        val jitterX = (random.nextFloat() - 0.5f) * 2f * spec.jitter
        val jitterY = (random.nextFloat() - 0.5f) * 2f * spec.jitter
        return NodeTraits(
            homeX = (column + 0.5f + nodeAxisX * jitterX - nodeAxisY * jitterY) * cell,
            homeY = (row + 0.5f + nodeAxisY * jitterX + nodeAxisX * jitterY) * cell,
            axisX = nodeAxisX,
            axisY = nodeAxisY,
            drift = NodeDrift(
                primary = randomDriftAxis(random, DRIFT_FREQUENCY_BASE_PRIMARY),
                secondary = randomDriftAxis(random, DRIFT_FREQUENCY_BASE_SECONDARY),
            ),
            driftScale = DRIFT_SCALE_FLOOR + (1f - DRIFT_SCALE_FLOOR) * random.nextFloat(),
            depth = random.nextFloat(),
            pulsePhase = random.nextFloat() * TWO_PI,
            sizeRoll = random.nextFloat(),
            hotRoll = random.nextFloat(),
            presenceRoll = random.nextFloat(),
            morphRoll = random.nextFloat(),
            frontNoise = frontNoiseAt(column + 0.5f, row + 0.5f),
        )
    }

    /** The layer's smooth front noise at a point given in cells, in -1..1. */
    private fun frontNoiseAt(columns: Float, rows: Float): Float =
        0.5f * (
            sin(columns * FRONT_NOISE_FREQUENCY_X + frontNoisePhases[0]) * cos(rows * FRONT_NOISE_FREQUENCY_Y + frontNoisePhases[1]) +
                sin((columns + rows) * FRONT_NOISE_FREQUENCY_DIAGONAL + frontNoisePhases[2])
            )

    /** One independent phase per octave, so no two octaves start their curve at the same place. */
    private fun randomDriftAxis(random: Random, baseFrequency: Float) = DriftAxis(
        frequency = baseFrequency + random.nextFloat() * DRIFT_FREQUENCY_SPREAD,
        coarsePhase = random.nextFloat() * TWO_PI,
        mediumPhase = random.nextFloat() * TWO_PI,
        finePhase = random.nextFloat() * TWO_PI,
    )

    private fun updatePositions() {
        for (index in 0 until count) updatePosition(index)
    }

    private fun updatePosition(index: Int) {
        positionOf(index) { x, y ->
            positionsX[index] = x
            positionsY[index] = y
        }
        positionsComputed++
    }

    /** Node [index]'s position, drift and wave included, at the current clocks on the last [advance]'s surface, handed to [result]. */
    private inline fun <T> positionOf(index: Int, result: (x: Float, y: Float) -> T): T {
        val node = nodes[index]
        val local = node.drift.offsetAt(driftClock)
        val reach = node.driftScale * spec.driftAmplitude * cell
        return result(
            homeX[index] + (node.axisX * local.x - node.axisY * local.y) * reach,
            homeY[index] + (node.axisY * local.x + node.axisX * local.y) * reach +
                envelope.waveOffsetY(spec, surfaceWidth, surfaceHeight, homeX[index], waveTravel),
        )
    }

    /**
     * Each node's presence and hot weight under the current spec and surface. True if any node joined
     * or left the mesh.
     */
    private fun updatePresences(morph: LayerShape.Morph?, width: Float, height: Float): Boolean {
        val cache = morph?.takeIf { cachesMorphs }?.let { morphCacheFor(it, width, height) }
        if (morph != null && cache != null) {
            blendCachedEnds(cache, morph.fraction, presences)
        } else {
            evaluateShape(shape, level = 0, width = width, height = height, out = presences)
        }
        presencesComputed += count
        val borders = if (cachesStillFrames) borderFactorsOn(width, height) else null
        val joinThreshold = if (spec.edgeRule == EdgeRule.FixedTriangulation) PRESENT_THRESHOLD else PRESENT_JOIN_THRESHOLD
        var changed = false
        for (index in 0 until count) {
            val presence = presences[index] * if (borders != null) borders[index] else borderFactor(index, width, height)
            presences[index] = presence
            hotWeights[index] = hotWeight(index, morph, cache)
            val present = presence >= if (presentMask[index]) PRESENT_THRESHOLD else joinThreshold
            if (present != presentMask[index]) {
                presentMask[index] = present
                meshMembershipChanges++
                changed = true
            }
        }
        return changed
    }

    /**
     * How hot node [index] is, part way through [morph], or standing still without one. Mid-morph a node that leaves
     * or arrives changes heat along with its own presence, so a node never flares up on its way out; every other node
     * follows the interpolated share. Reads the switches, comets and end weights from [cache] when there is one.
     */
    private fun hotWeight(index: Int, morph: LayerShape.Morph?, cache: MorphCache?): Float {
        val hotRoll = nodes[index].hotRoll
        if (morph == null) return rollWeight(hotRoll, spec.hotNodeShare)
        val switchAt = if (cache != null) cache.switches[index] else switchFractions[index]
        if (switchAt.isNaN()) {
            val spark = (cache?.comets ?: cometTracks.topLevel)?.sparkAt(index, hotRoll, morph.fraction) ?: 0f
            return max(rollWeight(hotRoll, spec.hotNodeShare), spark)
        }
        val startHot = if (cache != null) cache.startHotWeights[index] else rollWeight(hotRoll, morph.from.nearestSpec.hotNodeShare)
        val endHot = if (cache != null) cache.endHotWeights[index] else rollWeight(hotRoll, morph.to.nearestSpec.hotNodeShare)
        return lerp(startHot, endHot, switchProgress(switchAt, morph.fraction))
    }

    /**
     * [morph]'s [MorphCache], built on its first frame by evaluating both its ends in full, nested morphs and all, and
     * kept until the ends, the surface or the node count change.
     */
    private fun morphCacheFor(morph: LayerShape.Morph, width: Float, height: Float): MorphCache {
        morphCache?.takeIf { it.isFor(morph, width, height, count) }?.let { return it }
        // Into an array of its own: built after this frame's presences, as the mesh is without the cache, it mustn't touch them.
        evaluateShape(morph, level = 0, width = width, height = height, out = FloatArray(count))
        val startHot = morph.from.nearestSpec.hotNodeShare
        val endHot = morph.to.nearestSpec.hotNodeShare
        return MorphCache(
            key = MorphKey(morph.from, morph.to, width, height, count),
            startPresences = scratch(0, 0).copyOf(count),
            endPresences = scratch(0, 1).copyOf(count),
            switches = switchFractions.copyOf(count),
            arrivals = switchArrivals.copyOf(count),
            startHotWeights = FloatArray(count) { rollWeight(nodes[it].hotRoll, startHot) },
            endHotWeights = FloatArray(count) { rollWeight(nodes[it].hotRoll, endHot) },
            comets = cometTrackFor(morph, level = 0, width = width, height = height, switches = switchFractions, relays = topLevelRelays),
        ).also { morphCache = it }
    }

    /** [blendEnds]' presences at [fraction], from the ends and switches [cache] keeps, without evaluating either shape. */
    private fun blendCachedEnds(cache: MorphCache, fraction: Float, out: FloatArray) {
        blendEnds(cache.startPresences, cache.endPresences, cache.switches, cache.comets, fraction, out)
    }

    /**
     * Node [index]'s presence at [fraction] of a morph that shows it at [start] and [end]: eased through its own switch
     * at [switchAt], or for a node the same at both ends (NaN), interpolated with [comets]' light on top.
     */
    private fun blendedPresence(index: Int, start: Float, end: Float, switchAt: Float, comets: CometTrack, fraction: Float): Float =
        if (switchAt.isNaN()) {
            max(lerp(start, end, fraction), comets.presenceAt(index, fraction))
        } else {
            start + (end - start) * switchProgress(switchAt, fraction)
        }

    /** 1 for a node whose home is on the surface or near it, fading to 0 as it lies further outside. */
    private fun borderFactor(index: Int, width: Float, height: Float): Float {
        val outside = max(max(-homeX[index], homeX[index] - width), max(-homeY[index], homeY[index] - height))
        return 1f - smoothStep(BORDER_FADE_START_CELLS * cell, BORDER_FADE_END_CELLS * cell, outside)
    }

    /** Every node's [borderFactor] on a [width] × [height] surface, computed again only when the surface or the pool changes. */
    private fun borderFactorsOn(width: Float, height: Float): FloatArray {
        if (borderFactors.size == count && width == borderFactorsWidth && height == borderFactorsHeight) return borderFactors
        if (borderFactors.size != count) borderFactors = FloatArray(count)
        for (index in 0 until count) borderFactors[index] = borderFactor(index, width, height)
        borderFactorsWidth = width
        borderFactorsHeight = height
        return borderFactors
    }

    /** Every node's presence under [shape] into [out], border fade aside; [level] is the morph nesting depth. */
    private fun evaluateShape(shape: LayerShape, level: Int, width: Float, height: Float, out: FloatArray) {
        when (shape) {
            is LayerShape.Of -> {
                for (index in 0 until count) {
                    val target = envelope.densityAt(shape.spec, width, height, homeX[index], homeY[index]) * shape.spec.fillChance
                    out[index] = rollWeight(nodes[index].presenceRoll, target)
                }
                shapeDensitiesEvaluated += count
            }
            is LayerShape.Vanish -> out.fill(0f, 0, count)
            is LayerShape.Morph -> when {
                shape.fraction <= 0f -> evaluateShape(shape.from, level, width, height, out)
                shape.fraction >= 1f -> evaluateShape(shape.to, level, width, height, out)
                else -> {
                    val start = scratch(level, 0)
                    val end = scratch(level, 1)
                    evaluateShape(shape.from, level + 1, width, height, start)
                    evaluateShape(shape.to, level + 1, width, height, end)
                    val switches = if (level == 0) switchFractions else scratch(level, 4)
                    val relays = rankSwitches(
                        morph = shape,
                        closenessInto = scratch(level, 2),
                        closenessOutOf = scratch(level, 3),
                        start = start,
                        end = end,
                        width = width,
                        height = height,
                        switches = switches,
                        arrivals = switchArrivals.takeIf { level == 0 },
                    )
                    if (level == 0) topLevelRelays = relays
                    val comets = cometTrackFor(shape, level, width, height, switches, relays)
                    comets.streams.handOver(switches)
                    blendEnds(start, end, switches, comets, shape.fraction, out)
                }
            }
        }
    }

    /**
     * Each node's switch fraction in [morph], into [switches]; NaN for a node the same at both ends. A node that
     * changes fades over [MORPH_FADE_WINDOW] around its own switch fraction, ranked across the nodes
     * moving the same way and roughened by the node's roll: leaving nodes by closeness to the shape
     * being morphed into, furthest first, arriving nodes by closeness to the shape being morphed out
     * of, nearest first. A uniform shape is equally close everywhere and ranks nothing, so a group
     * whose own shape is uniform ranks by the other shape instead, on the other group's scale: then
     * both groups switch together where the front passes, and a node's replacement edges arrive as
     * its old ones leave. The switch fraction for the reverse morph is one minus this one, so a scrub
     * back retraces the front exactly.
     *
     * In a dissolve, one end is [LayerShape.Vanish] and stands for the other mesh's shape, ranked the
     * same way; where neither shape ranks anything, every node switches by the shared sweep instead
     * of its roll (see [sweepAt]). [arrivals], when given, takes whether each switching node arrives.
     *
     * When both groups rank, the morph is a relay and returns true: the leaving nodes and the arriving ones switch
     * each in their own order, [MorpheusGraphLayerSpec.morphGap] apart, so at a gap of 0 or more the start shape is
     * swept away before the end shape is swept in, and the comets fly the gap between.
     */
    private fun rankSwitches(
        morph: LayerShape.Morph,
        closenessInto: FloatArray,
        closenessOutOf: FloatArray,
        start: FloatArray,
        end: FloatArray,
        width: Float,
        height: Float,
        switches: FloatArray,
        arrivals: BooleanArray?,
    ): Boolean {
        val intoSpec = morph.to.nearestSpec
        val outOfSpec = morph.from.nearestSpec
        val intoEnvelope = envelopes.of(morph.to)
        val outOfEnvelope = envelopes.of(morph.from)
        val order = SwitchOrder(dissolve = morph.to as? LayerShape.Vanish ?: morph.from as? LayerShape.Vanish)
        val gap = morphGapOf(morph)
        for (index in 0 until count) {
            val change = end[index] - start[index]
            if (abs(change) <= MORPH_CHANGE_EPSILON) continue
            closenessInto[index] = intoEnvelope.closenessAt(intoSpec, width, height, homeX[index], homeY[index])
            closenessOutOf[index] = outOfEnvelope.closenessAt(outOfSpec, width, height, homeX[index], homeY[index])
            order.include(arriving = change > 0f, closenessInto[index], closenessOutOf[index])
        }
        for (index in 0 until count) {
            val change = end[index] - start[index]
            if (abs(change) <= MORPH_CHANGE_EPSILON) {
                switches[index] = Float.NaN
                continue
            }
            val arriving = change > 0f
            val switchAt = order.switchAt(
                arriving = arriving,
                closenessInto = closenessInto[index],
                closenessOutOf = closenessOutOf[index],
                roll = nodes[index].morphRoll,
                jitter = nodes[index].frontNoise * MORPH_FRONT_JITTER,
                sweep = order.sweepReversal(arriving)?.let { reversed -> sweepAt(homeX[index], homeY[index], sweepCell, reversed) } ?: 0f,
            )
            switches[index] = order.relayed(arriving, switchAt.coerceIn(0f, 1f), gap)
            arrivals?.set(index, arriving)
        }
        return order.relays
    }

    /**
     * Every node's presence into [out] at [fraction] of a morph that shows it at [start] and [end], eased through its
     * own switch in [switches]. A node the same at both ends takes the light of any [comets] passing it on top. Nodes
     * that leave or arrive never do: one of them caught by a comet would turn back, and the comet lights the gap
     * between the two shapes, where neither end has nodes, anyway.
     */
    private fun blendEnds(start: FloatArray, end: FloatArray, switches: FloatArray, comets: CometTrack, fraction: Float, out: FloatArray) {
        for (index in 0 until count) out[index] = blendedPresence(index, start[index], end[index], switches[index], comets, fraction)
    }

    /**
     * [morph]'s comets at nesting [level], built only when its ends or the surface change. They leave the nodes
     * its start shows and its end doesn't, by the masks the morph's meshes use, and land on the nodes only its
     * end shows. Each end is read as [evaluateShape] left it in [level]'s scratch, so a frozen morph counts as
     * drawn, its own comets included; a [LayerShape.Vanish] end stands for the other mesh's shape, evaluated
     * over this mesh's nodes. [switches] are [level]'s switch fractions (see [rankSwitches]), which time the heads.
     */
    private fun cometTrackFor(morph: LayerShape.Morph, level: Int, width: Float, height: Float, switches: FloatArray, relays: Boolean): CometTrack {
        cometTracks.at(level)?.takeIf { it.isFor(morph, width, height, count) }?.let { return it }
        val blended = lerp(morph.from.nearestSpec.comets, morph.to.nearestSpec.comets, 0.5f)
        val gap = morphGapOf(morph)
        val comets = blended.copy(zone = (blended.zone * relaySweepStretch(gap)).coerceAtMost(1f))
        val streams = if (comets.strength > 0f && sendsComets(morph)) {
            val start = (morph.from as? LayerShape.Vanish)?.let { guidePresences(it, width, height) } ?: scratch(level, 0)
            val end = (morph.to as? LayerShape.Vanish)?.let { guidePresences(it, width, height) } ?: scratch(level, 1)
            val shownAtStart = BooleanArray(count) { start[it] * borderFactor(it, width, height) >= PRESENT_THRESHOLD }
            val shownAtEnd = BooleanArray(count) { end[it] * borderFactor(it, width, height) >= PRESENT_THRESHOLD }
            cometStreams(
                leaving = BooleanArray(count) { shownAtStart[it] && !shownAtEnd[it] },
                arriving = BooleanArray(count) { shownAtEnd[it] && !shownAtStart[it] },
                kept = BooleanArray(count) { shownAtStart[it] && shownAtEnd[it] },
                homeX = homeX,
                homeY = homeY,
                count = count,
                spacing = cell,
                comets = comets,
                seed = seed,
                switches = switches.takeIf { relays },
                handsOver = gap >= 0f,
            )
        } else {
            CometStreams.None
        }
        val fillChance = (morph.from.nearestSpec.fillChance + morph.to.nearestSpec.fillChance) / 2f
        return CometTrack(MorphKey(morph.from, morph.to, width, height, count), streams, comets.strength, fillChance, comets.spark, comets.tail, nodes, homeX, homeY, cell)
            .also { cometTracks.store(level, it) }
    }

    /** Every node's presence under [vanish]'s guide, the other mesh's shapes, with the other mesh's density. */
    private fun guidePresences(vanish: LayerShape.Vanish, width: Float, height: Float): FloatArray {
        val guideEnvelope = envelopes.of(vanish)
        shapeDensitiesEvaluated += count
        return FloatArray(count) { index ->
            val target = guideEnvelope.densityAt(vanish.guide, width, height, homeX[index], homeY[index]) * vanish.guide.fillChance
            rollWeight(nodes[index].presenceRoll, target)
        }
    }

    /** Rebuilds [morph]'s meshes, bypassing the cache. For the settle benchmark. */
    internal fun rebuildMorphMesh(morph: LayerShape.Morph, width: Float, height: Float) {
        morphCacheFor(morph, width, height).mesh = null
        morphMeshFor(morph, width, height)
    }

    /**
     * Rebuilds the comets of [morph], the drawn top-level morph, bypassing the cache, from its ranked switches as a
     * frame does, then hands them over. For the settle benchmark.
     */
    internal fun rebuildCometTrack(morph: LayerShape.Morph, width: Float, height: Float) {
        val ranked = switchFractions.copyOf(count)
        cometTracks.at(0)?.streams?.restoreRanked(ranked)
        cometTracks.forget(level = 0)
        cometTrackFor(morph, level = 0, width = width, height = height, switches = ranked, relays = topLevelRelays).streams.handOver(ranked)
    }

    /**
     * The mesh at each end of [morph] and the union [LayerField.topology] holds while it runs, built once
     * with [morph]'s [MorphCache], never as the fraction moves. Each end is settled exactly as a still frame
     * of it would be, so the mesh meets the still mesh at both ends. Nodes only a comet lights get their
     * edges from a third mesh over every node either end or a comet shows.
     */
    private fun morphMeshFor(morph: LayerShape.Morph, width: Float, height: Float): MorphMesh {
        val cache = morphCacheFor(morph, width, height)
        cache.mesh?.let { return it }
        morphMeshBuildCount++
        val startPresences = FloatArray(count) { cache.startPresences[it] * borderFactor(it, width, height) }
        val endPresences = FloatArray(count) { cache.endPresences[it] * borderFactor(it, width, height) }
        val startMask = BooleanArray(count) { startPresences[it] >= PRESENT_THRESHOLD }
        val endMask = BooleanArray(count) { endPresences[it] >= PRESENT_THRESHOLD }
        val start = settleTopology(homeX, homeY, startMask, startPresences, morph.from.nearestSpec)
        val end = settleTopology(homeX, homeY, endMask, endPresences, morph.to.nearestSpec)
        val comets = cache.comets
        val transitMask = BooleanArray(count) { index ->
            !startMask[index] && !endMask[index] && comets.peaks[index] * borderFactor(index, width, height) >= PRESENT_THRESHOLD
        }
        val transit = if (transitMask.any { it }) {
            val everyMask = BooleanArray(count) { startMask[it] || endMask[it] || transitMask[it] }
            val everyPresences = FloatArray(count) { index ->
                max(max(startPresences[index], endPresences[index]), comets.peaks[index] * borderFactor(index, width, height))
            }
            // Never strict: a comet's patch lights and darkens node by node, and with only triangle edges
            // its nodes run short of visible ones and blink. A mesh dissolving away keeps its own filters.
            val filters = if (morph.to is LayerShape.Vanish) morph.from.nearestSpec else morph.to.nearestSpec
            TransitMesh(settleTopology(homeX, homeY, everyMask, everyPresences, filters.copy(strictTriangles = false)), transitMask)
        } else {
            null
        }
        val emitters = comets.streams.emitters
        val receivers = comets.streams.receivers
        val shapeEdges = if (transit != null && comets.streams.isSynced && emitters != null && receivers != null) {
            val emitting = BooleanArray(count) { start.alive[it] && emitters[it] }
            val receiving = BooleanArray(count) { end.alive[it] && receivers[it] }
            cometShapeEdges(transitMask, emitting, receiving, morph.from.nearestSpec, morph.to.nearestSpec)
        } else {
            LongArray(0)
        }
        val switches = NodeSwitches(cache.switches, cache.arrivals)
        return MorphMesh(count, start, end, transit, shapeEdges, switches).also { cache.mesh = it }
    }

    /**
     * The edges that tie each node of [cometNodes] to the two nearest nodes of [start], the emitter zone's nodes the
     * start mesh keeps, and of [end], the receiver zone's the end mesh keeps, each within its own spec's edge reach,
     * ascending by key. An edge shows while both its dots do.
     */
    private fun cometShapeEdges(cometNodes: BooleanArray, start: BooleanArray, end: BooleanArray, startSpec: MorpheusGraphLayerSpec, endSpec: MorpheusGraphLayerSpec): LongArray {
        val startReach = startSpec.maxEdgeFactor * cell
        val endReach = endSpec.maxEdgeFactor * cell
        val buckets = NodeBuckets(homeX, homeY, count, max(startReach, endReach))
        val keys = ArrayList<Long>()
        for (node in 0 until count) {
            if (!cometNodes[node]) continue
            addNearestEdges(node, start, startReach, buckets, keys)
            addNearestEdges(node, end, endReach, buckets, keys)
        }
        return keys.sorted().distinct().toLongArray()
    }

    /** Adds [node]'s edges to the two nearest nodes of [alive] within [reach] of it. */
    private fun addNearestEdges(node: Int, alive: BooleanArray, reach: Float, buckets: NodeBuckets, keys: MutableList<Long>) {
        val reachSquared = reach * reach
        var first = -1
        var firstDistance = Float.MAX_VALUE
        var second = -1
        var secondDistance = Float.MAX_VALUE
        buckets.forEachNear(homeX[node], homeY[node], homeX[node], homeY[node], reach) { other ->
            if (!alive[other]) return@forEachNear
            val deltaX = homeX[other] - homeX[node]
            val deltaY = homeY[other] - homeY[node]
            val distance = deltaX * deltaX + deltaY * deltaY
            if (distance >= reachSquared) return@forEachNear
            if (distance < firstDistance) {
                second = first
                secondDistance = firstDistance
                first = other
                firstDistance = distance
            } else if (distance < secondDistance) {
                second = other
                secondDistance = distance
            }
        }
        if (first >= 0) keys += edgeKey(node, first)
        if (second >= 0) keys += edgeKey(node, second)
    }

    /**
     * Scales each drawn edge by how far it is through its own switch, for an edge only one end of the morph has.
     * Mid-morph [topology] is the mesh's union, so each drawn edge's topology index is its index in the union.
     */
    private fun applyMorphEdgeWeights(fraction: Float) {
        val mesh = morphMesh ?: return
        for (edge in 0 until edgeCount) {
            val unionEdge = edgeTopologyIndices[edge]
            val switchAt = if (unionEdge < 0) Float.NaN else mesh.edgeSwitches[unionEdge]
            val weight = when {
                switchAt.isNaN() -> 1f
                mesh.edgeArrivals[unionEdge] -> switchProgress(switchAt, fraction)
                else -> 1f - switchProgress(switchAt, fraction)
            }
            morphEdgeWeights[edge] = weight
            edgeFades[edge] *= weight
        }
    }

    private fun switchProgress(switchAt: Float, fraction: Float): Float {
        val halfWindow = MORPH_FADE_WINDOW / 2f
        val center = switchCentre(switchAt)
        return smoothStep(center - halfWindow, center + halfWindow, fraction)
    }

    private fun scratch(level: Int, slot: Int): FloatArray {
        val position = level * SCRATCH_SLOTS_PER_LEVEL + slot
        while (shapeScratch.size <= position) shapeScratch += FloatArray(0)
        if (shapeScratch[position].size < count) shapeScratch[position] = FloatArray(count)
        return shapeScratch[position]
    }

    /**
     * Standing at either end of the morph [morphCache] holds, the mesh it settled for that end, which is exactly what a
     * still frame there settles: the same presences, so the same nodes, under the same filters. A layer at a morph's
     * end draws the end's own shape, or a morph resting at 0 or 1. Null anywhere else, before the morph's meshes are
     * built, or when [spec]'s filters differ from that end's own.
     */
    private fun restingMorphEnd(width: Float, height: Float): MeshTopology? {
        if (!cachesMorphs) return null
        val restingShape = when (val current = shape) {
            is LayerShape.Morph -> if (current.fraction <= 0f) current.from else current.to
            else -> current
        }
        val end = morphCache?.endMeshFor(restingShape, width, height, count) ?: return null
        return end.takeIf { spec.settlesLike(restingShape.nearestSpec) }
    }

    /** True if any value the edge filters or [restEdgeAlpha] use changed since the last settle. */
    private fun updateSettledFilters(): Boolean {
        var changed = false
        for (index in 0 until SETTLED_FILTER_COUNT) {
            val value = spec.settledFilterValue(index)
            if (!sameFilterValue(value, settledFilters[index])) {
                settledFilters[index] = value
                changed = true
            }
        }
        return changed
    }

    /**
     * The rule's filtered edges over the nodes present enough to join the mesh, then [enforceMinDegree]
     * with the rule's repair candidates. Absent nodes get no edges, so it prunes them along the way.
     *
     * Under [EdgeRule.FixedTriangulation], which settles once per shape rather than every frame, the
     * mesh also keeps [enforceMinDegree]'s connectivity rules, and edges drawn too faint to see (see
     * [VISIBLE_EDGE_MARGIN]) don't count, so the rules hold for the graph as seen.
     */
    private fun settleTopology(xs: FloatArray, ys: FloatArray, mask: BooleanArray, presence: FloatArray, filters: MorpheusGraphLayerSpec): MeshTopology {
        settleCount++
        return enforceOnVisibleEdges(
            workspace = meshWorkspace,
            count = count,
            xs = xs,
            ys = ys,
            edges = ruleEdges(meshWorkspace, spec.edgeRule, mask, xs, ys, filters, cell, seed),
            presence = presence,
            filters = filters,
            cell = cell,
            // A mesh rebuilt every frame can't afford the connectivity rules, nor needs edge visibility without them.
            keepConnectivity = spec.edgeRule == EdgeRule.FixedTriangulation,
            depths = nodeDepths,
        )
    }

    private fun ensureEdgeCapacity(capacity: Int) {
        if (edgeKeys.size >= capacity) return
        val size = max(capacity, edgeKeys.size * 2)
        edgeKeys = edgeKeys.copyOf(size)
        edgeFades = edgeFades.copyOf(size)
        ownFadeAlphas = ownFadeAlphas.copyOf(size)
        morphEdgeWeights = morphEdgeWeights.copyOf(size)
        edgeTopologyIndices = edgeTopologyIndices.copyOf(size)
        mergedKeys = LongArray(size)
        mergedAlphas = FloatArray(size)
        mergedWeights = FloatArray(size)
        mergedTopologyIndices = IntArray(size)
        rawEdgeAlphas = rawEdgeAlphas.copyOf(size)
        edgeAlphas = edgeAlphas.copyOf(size)
        liveEdges = IntArray(size)
        changedEdges = IntArray(size)
    }

    /**
     * Edges entering [topology] fade in, edges leaving it fade out; the first frame starts fully drawn,
     * and so does every edge of a running morph's mesh, which the morph fades itself. Both lists are
     * ascending by key, so the next frame's edges are one merge walk of the two.
     */
    private fun updateFadingEdges(stepSeconds: Float, isFirstFrame: Boolean, morphing: Boolean) {
        val edges = topology.edges
        if (morphing && edges === mergedTopologyEdges && edgeCount == edges.size) {
            // Mid-morph on the mesh the last frame merged, with nothing left fading out: the drawn edges are the
            // mesh's own, in its order, each at full fade.
            ownFadeAlphas.fill(1f, 0, edgeCount)
            edgeFades.fill(1f, 0, edgeCount)
            return
        }
        if (!morphing) {
            // A morph that stopped leaves each edge where it was, rather than handing it back its full fade.
            for (edge in 0 until edgeCount) {
                ownFadeAlphas[edge] *= morphEdgeWeights[edge]
                morphEdgeWeights[edge] = 1f
            }
        }
        ensureEdgeCapacity(edgeCount + edges.size)
        edgeCount = mergeFadingEdges(edges, fadeStep = stepSeconds / EDGE_FLIP_FADE_SECONDS, isFirstFrame = isFirstFrame, morphing = morphing)
        swapMergedEdges()
        mergedTopologyEdges = edges
        ownFadeAlphas.copyInto(edgeFades, endIndex = edgeCount)
    }

    /**
     * Merges the drawn edges with [edges], both ascending, into the merged arrays, each with its fade moved
     * on by [fadeStep]: an edge in [edges] fades in, any other fades out, and one faded out entirely is
     * dropped. Moves [drawnEdgesGeneration] on if an edge arrived or was dropped. Returns how many it merged.
     */
    private fun mergeFadingEdges(edges: LongArray, fadeStep: Float, isFirstFrame: Boolean, morphing: Boolean): Int {
        var drawn = 0
        var topologyEdge = 0
        var merged = 0
        var keysChanged = false
        while (drawn < edgeCount || topologyEdge < edges.size) {
            val takesDrawn = drawn < edgeCount && (topologyEdge == edges.size || edgeKeys[drawn] <= edges[topologyEdge])
            val takesTopology = topologyEdge < edges.size && (drawn == edgeCount || edges[topologyEdge] <= edgeKeys[drawn])
            val drawnSlot = if (takesDrawn) drawn else -1
            val alpha = if (takesTopology) fadedInAlpha(drawnSlot, fadeStep, isFirstFrame, morphing) else ownFadeAlphas[drawn] - fadeStep
            if (alpha > 0f) {
                storeMerged(merged++, alpha, drawnSlot, if (takesTopology) topologyEdge else -1, edges)
            }
            // An edge arriving is kept but wasn't drawn; one dropped was drawn but isn't kept.
            if ((alpha > 0f) != takesDrawn) keysChanged = true
            if (takesDrawn) drawn++
            if (takesTopology) topologyEdge++
        }
        if (keysChanged) drawnEdgesGeneration++
        return merged
    }

    /**
     * The fade of an edge in the topology after [fadeStep]: drawn edge [drawn]'s own fade moved on, or for an edge just
     * arriving (-1), a fade starting from nothing, or full on the first frame.
     */
    private fun fadedInAlpha(drawn: Int, fadeStep: Float, isFirstFrame: Boolean, morphing: Boolean): Float = when {
        // Mid-morph, the morph's own switch fades each edge (see [applyMorphEdgeWeights]); a second,
        // timed fade on top would hold back every edge the morph brings in for its first moments.
        morphing -> 1f
        drawn >= 0 -> min(1f, ownFadeAlphas[drawn] + fadeStep)
        isFirstFrame -> 1f
        else -> min(1f, fadeStep)
    }

    /** Writes merged edge [slot] at [alpha]: drawn edge [drawn] and [edges]' [topologyEdge], either -1 where the edge isn't one. */
    private fun storeMerged(slot: Int, alpha: Float, drawn: Int, topologyEdge: Int, edges: LongArray) {
        mergedKeys[slot] = if (topologyEdge >= 0) edges[topologyEdge] else edgeKeys[drawn]
        mergedAlphas[slot] = alpha
        mergedWeights[slot] = if (drawn >= 0) morphEdgeWeights[drawn] else 1f
        mergedTopologyIndices[slot] = topologyEdge
    }

    private fun swapMergedEdges() {
        mergedKeys = edgeKeys.also { edgeKeys = mergedKeys }
        mergedAlphas = ownFadeAlphas.also { ownFadeAlphas = mergedAlphas }
        mergedWeights = morphEdgeWeights.also { morphEdgeWeights = mergedWeights }
        mergedTopologyIndices = edgeTopologyIndices.also { edgeTopologyIndices = mergedTopologyIndices }
    }

    /**
     * Each edge's and each dot's alpha, holding both invariants whatever the falloff, depth, fade,
     * presence or alpha settings do:
     * - a dot fades with its second-brightest edge and is hidden once that edge drops under
     *   [EDGE_VISIBLE_ALPHA], so a node can't show without two visible lines. Under an edge alpha of
     *   [EDGE_VISIBLE_ALPHA], dots follow their edges less, down to not at all at 0;
     * - an edge is never more opaque than the dimmer of its two dots, so a dot is at least as opaque as
     *   every edge it anchors, and a fading dot takes its edges with it.
     *
     * Limiting edges can lower a neighbour's second-brightest edge and so its dot, so the two settle
     * over rounds. Rounds only ever lower alphas; after [MAX_ALPHA_ROUNDS], a removal-only pass hides
     * any dot still short of two visible edges.
     *
     * The rounds are synchronous: each lowers its dots from the tally as it stood before the round, then
     * limits the edges. A dot's value depends only on its own constants and its tally, which changes only
     * when one of its edges does, so after the first round, which covers every relevant node and every edge
     * with a raw alpha above 0, each round recomputes only its frontier: both endpoints of every edge the
     * last limit changed. That gives exactly the values a sweep over every node and edge would, and every
     * tally ends exact.
     */
    private fun updateAlphas() {
        updateRawEdgeAlphas()
        if (incidentEdgesGeneration != drawnEdgesGeneration) {
            incidentEdges.build(count, edgeKeys, edgeCount)
            incidentEdgesGeneration = drawnEdgesGeneration
        }
        updateDotConstants()
        tallyLiveEdges()
        var settled = !lowerDotsToTheirEdges(relevantNodes, relevantNodeCount)
        limitLiveEdges()
        var rounds = 1
        alphaFrontierVisits = 0
        while (!settled && rounds < MAX_ALPHA_ROUNDS) {
            retallyFrontier()
            alphaFrontierVisits += frontierCount
            settled = !lowerDotsToTheirEdges(frontier, frontierCount)
            limitEdgesOfChangedDots()
            rounds++
        }
        alphaRounds = rounds
        alphaRoundCapHit = !settled
        retallyFrontier()
        var hidAny = hideUnderconnectedDots(relevantNodes, relevantNodeCount)
        while (hidAny) {
            limitEdgesOfChangedDots()
            retallyFrontier()
            hidAny = hideUnderconnectedDots(frontier, frontierCount)
        }
        var visible = 0
        for (position in 0 until relevantNodeCount) if (nodeAlphas[relevantNodes[position]] >= NODE_VISIBLE_ALPHA) visible++
        visibleNodeCount = visible
    }

    private fun updateDepthAlphas() {
        if (depthAlphas.size == count && depthAlphasDimming == spec.depthDimming) return
        if (depthAlphas.size != count) depthAlphas = FloatArray(count)
        for (index in 0 until count) depthAlphas[index] = depthAlpha(index)
        depthAlphasDimming = spec.depthDimming
    }

    /**
     * Lists this frame's [relevantNodes]: one pass marks the drawn edges' endpoints, one over the pool collects them
     * and the present nodes. Then zeroes every node that left the list since the last frame, found by walking the
     * two ascending lists together, so it ends this frame where a sweep over every node would leave it.
     */
    private fun updateRelevantNodes() {
        relevantNodesGeneration = drawnEdgesGeneration
        previousRelevantNodes = relevantNodes.also { relevantNodes = previousRelevantNodes }
        previousRelevantCount = relevantNodeCount
        val stamp = nextMarkStamp()
        for (edge in 0 until edgeCount) {
            val key = edgeKeys[edge]
            nodeMarks[edgeStart(key)] = stamp
            nodeMarks[edgeEnd(key)] = stamp
        }
        var relevant = 0
        for (index in 0 until count) {
            if (presences[index] > 0f || nodeMarks[index] == stamp) relevantNodes[relevant++] = index
        }
        relevantNodeCount = relevant
        var next = 0
        for (position in 0 until previousRelevantCount) {
            val node = previousRelevantNodes[position]
            while (next < relevant && relevantNodes[next] < node) next++
            if (next < relevant && relevantNodes[next] == node) continue
            nodeAlphas[node] = 0f
            glowFactors[node] = 0f
            clearTally(node)
        }
    }

    /** A stamp no node is marked with yet; once the counter would wrap, every mark is cleared first. */
    private fun nextMarkStamp(): Int {
        if (markStamp == Int.MAX_VALUE) {
            nodeMarks.fill(0)
            markStamp = 0
        }
        return ++markStamp
    }

    /**
     * Each drawn edge's alpha from length, depth, fade and layer alpha, which starts it in the settle, and the
     * [liveEdges] among them. The pass covers every edge, because [fillDrawnTriangles] lifts edges before the fade.
     */
    private fun updateRawEdgeAlphas() {
        val referenceLength = spec.maxEdgeFactor * cell
        for (edge in 0 until edgeCount) {
            val key = edgeKeys[edge]
            val start = edgeStart(key)
            val end = edgeEnd(key)
            val deltaX = positionsX[end] - positionsX[start]
            val deltaY = positionsY[end] - positionsY[start]
            val length = sqrt(deltaX * deltaX + deltaY * deltaY)
            val lengthFactor = 1f - spec.lengthFalloff * (length / referenceLength).coerceIn(0f, 1f)
            val depthFactor = min(depthAlphas[start], depthAlphas[end])
            rawEdgeAlphas[edge] = (spec.edgeAlpha * spec.alpha * lengthFactor * depthFactor).coerceIn(0f, 1f)
        }
        if (spec.strictTriangles) fillDrawnTriangles()
        var live = 0
        for (edge in 0 until edgeCount) {
            val alpha = rawEdgeAlphas[edge] * edgeFades[edge]
            rawEdgeAlphas[edge] = alpha
            edgeAlphas[edge] = alpha
            if (alpha > 0f) liveEdges[live++] = edge
        }
        liveEdgeCount = live
    }

    /**
     * [fillTriangles] over the drawn edges, finding their triangles only when the drawn edges change,
     * which for a mesh rebuilt every frame is still only when an edge flips.
     */
    private fun fillDrawnTriangles() {
        if (triangleCacheGeneration != drawnEdgesGeneration) {
            triangleCache = meshWorkspace.triangleSearch.edgeTriangles(count, edgeKeys, edgeCount)
            triangleCacheGeneration = drawnEdgesGeneration
        }
        fillTriangles(triangleCache, rawEdgeAlphas)
    }

    /**
     * Node [index]'s dot alpha with two healthy edges, scaled by its presence. A fully present dot is
     * never under the edge alpha nominal at its depth, so with healthy edges the edge limit never bites.
     */
    private fun dotBaseAlpha(index: Int): Float {
        val baseAlpha = lerp(max(NODE_ALPHA, spec.edgeAlpha), 1f, hotWeights[index])
        return (baseAlpha * spec.alpha * depthAlphas[index] * presences[index]).coerceIn(0f, 1f)
    }

    /**
     * Each relevant node's [dotBaseAlphas] and [dotFullAts], which the rounds read, and its dot at its base alpha to
     * start from. The full-alpha point scales with presence, so a half-present node next to fully present ones
     * settles at half alpha instead of sinking to nothing over the rounds.
     */
    private fun updateDotConstants() {
        val nominalEdgeAlpha = spec.edgeAlpha * spec.alpha
        for (position in 0 until relevantNodeCount) {
            val index = relevantNodes[position]
            val baseAlpha = dotBaseAlpha(index)
            dotBaseAlphas[index] = baseAlpha
            nodeAlphas[index] = baseAlpha
            dotFullAts[index] = max(NODE_FULL_AT_EDGE_SHARE * nominalEdgeAlpha * depthAlphas[index] * presences[index], 2f * EDGE_VISIBLE_ALPHA)
        }
    }

    /** The first round's tally, from the [liveEdges]: no other edge counts toward one. */
    private fun tallyLiveEdges() {
        for (position in 0 until relevantNodeCount) clearTally(relevantNodes[position])
        for (position in 0 until liveEdgeCount) {
            val edge = liveEdges[position]
            val key = edgeKeys[edge]
            recordIncidentEdge(edgeStart(key), edgeAlphas[edge])
            recordIncidentEdge(edgeEnd(key), edgeAlphas[edge])
        }
    }

    private fun recordIncidentEdge(node: Int, alpha: Float) {
        if (alpha >= EDGE_VISIBLE_ALPHA) visibleEdgeCounts[node]++
        if (alpha > brightestEdgeAlphas[node]) {
            secondEdgeAlphas[node] = brightestEdgeAlphas[node]
            brightestEdgeAlphas[node] = alpha
        } else if (alpha > secondEdgeAlphas[node]) {
            secondEdgeAlphas[node] = alpha
        }
    }

    /**
     * Lists the [frontier] and tallies each of its nodes again from all of its edges: a brightest and second-brightest
     * can't be updated by subtraction, and don't depend on the order the edges come in, ties included.
     */
    private fun retallyFrontier() {
        val stamp = nextMarkStamp()
        frontierCount = 0
        for (position in 0 until changedEdgeCount) {
            val key = edgeKeys[changedEdges[position]]
            markFrontier(edgeStart(key), stamp)
            markFrontier(edgeEnd(key), stamp)
        }
        for (position in 0 until frontierCount) {
            val node = frontier[position]
            clearTally(node)
            incidentEdges.forEachEdge(node) { edge -> recordIncidentEdge(node, edgeAlphas[edge]) }
        }
    }

    private fun clearTally(node: Int) {
        brightestEdgeAlphas[node] = 0f
        secondEdgeAlphas[node] = 0f
        visibleEdgeCounts[node] = 0
    }

    private fun markFrontier(node: Int, stamp: Int) {
        if (nodeMarks[node] == stamp) return
        nodeMarks[node] = stamp
        frontier[frontierCount++] = node
    }

    /**
     * Fades each of the first [size] dots of [nodes] with its second-brightest edge, never raising one, and lists
     * those it changed in [changedDots]; true if any dot dropped noticeably.
     */
    private fun lowerDotsToTheirEdges(nodes: IntArray, size: Int): Boolean {
        var lowered = false
        changedDotCount = 0
        val follow = dotsFollowEdges
        for (position in 0 until size) {
            val index = nodes[position]
            val second = secondEdgeAlphas[index]
            val edgeFactor = if (second < EDGE_VISIBLE_ALPHA) 0f else smoothStep(EDGE_VISIBLE_ALPHA, dotFullAts[index], second)
            // Exactly the edge factor when the dots fully follow, so the settle matches its reference bit for bit.
            val factor = if (follow >= 1f) edgeFactor else 1f - follow * (1f - edgeFactor)
            val alpha = min(nodeAlphas[index], dotBaseAlphas[index] * factor)
            if (nodeAlphas[index] - alpha > ALPHA_SETTLE_EPSILON) lowered = true
            if (alpha != nodeAlphas[index]) changedDots[changedDotCount++] = index
            nodeAlphas[index] = alpha
            glowFactors[index] = factor
        }
        return lowered
    }

    /** The first round's edge limit, over the [liveEdges]; lists those it changed in [changedEdges]. */
    private fun limitLiveEdges() {
        changedEdgeCount = 0
        for (position in 0 until liveEdgeCount) limitEdge(liveEdges[position])
    }

    /** The edge limit after the first round: only the edges of [changedDots] can change. Lists those it changed in [changedEdges]. */
    private fun limitEdgesOfChangedDots() {
        changedEdgeCount = 0
        for (position in 0 until changedDotCount) incidentEdges.forEachEdge(changedDots[position], ::limitEdge)
    }

    /** Caps [edge] at the dimmer of its two dots; an edge it changes goes into [changedEdges], once, since a second limit leaves it as it is. */
    private fun limitEdge(edge: Int) {
        val key = edgeKeys[edge]
        val alpha = min(rawEdgeAlphas[edge], min(nodeAlphas[edgeStart(key)], nodeAlphas[edgeEnd(key)]))
        if (alpha != edgeAlphas[edge]) changedEdges[changedEdgeCount++] = edge
        edgeAlphas[edge] = alpha
    }

    /**
     * Hides each of the first [size] dots of [nodes] still drawn with its second-brightest edge under
     * [EDGE_VISIBLE_ALPHA], and lists them in [changedDots]; true if any.
     */
    private fun hideUnderconnectedDots(nodes: IntArray, size: Int): Boolean {
        changedDotCount = 0
        if (dotsFollowEdges < 1f) return false
        for (position in 0 until size) {
            val index = nodes[position]
            if (nodeAlphas[index] <= 0f || secondEdgeAlphas[index] >= EDGE_VISIBLE_ALPHA) continue
            nodeAlphas[index] = 0f
            glowFactors[index] = 0f
            changedDots[changedDotCount++] = index
        }
        return changedDotCount > 0
    }

    private fun depthAlpha(index: Int): Float = 1f - spec.depthDimming * (1f - nodes[index].depth)

    /** Glows are exempt from the alpha rule but still fade with their node's presence and edges. Returns how many it drew. */
    internal fun DrawScope.drawGlows(halos: HaloBrushCache): Int {
        // A layer drawn without nodes draws no glows either.
        if (spec.glowStrength <= 0f || largestDotRadius <= 0f) return 0
        var drawn = 0
        forEachRelevantNode { index ->
            if (hotWeights[index] <= 0f) return@forEachRelevantNode
            val radius = spec.glowRadiusDp * pxPerDp * sizeFactor(index)
            if (drawHalo(halos, positionsX[index], positionsY[index], radius, nodeHaloAlpha(index))) drawn++
        }
        return drawn
    }

    /** Sorts the edges [draw] paints at [timeSeconds] into [batches] by alpha level; returns how many. */
    internal fun fillEdgeBatches(batches: PointBatches, timeSeconds: Float): Int {
        batches.clearEdges()
        var sorted = 0
        forEachVisibleEdge(timeSeconds) { alpha, start, end ->
            batches.addEdge(positionsX[start], positionsY[start], positionsX[end], positionsY[end], alpha)
            sorted++
        }
        return sorted
    }

    /** Sorts the dots [draw] paints into [batches] by size bin and alpha bucket; returns how many. */
    internal fun fillDotBatches(batches: PointBatches): Int {
        batches.clearDots(smallestDotRadius, largestDotRadius)
        // A layer drawn without nodes: a point of width 0 would still draw, as a hairline.
        if (largestDotRadius <= 0f) return 0
        var sorted = 0
        forEachVisibleDot { node, alpha ->
            batches.addDot(positionsX[node], positionsY[node], dotRadius(node), alpha)
            sorted++
        }
        return sorted
    }

    /** The edges in one call per alpha level, in level order. Returns how many edges it drew. */
    private fun DrawScope.drawEdgeBatches(color: Color, timeSeconds: Float): Int {
        val drawn = fillEdgeBatches(pointBatches, timeSeconds)
        drawIntoCanvas { canvas -> pointBatches.drawEdges(canvas, color, edgeStrokeWidth) }
        return drawn
    }

    /**
     * Drawn last. A dot at [PUNCH_MIN_ALPHA] or above replaces the edges and glow under it: a [BlendMode.DstOut]
     * punch at alpha 1 leaves `d·(1−c)` at coverage `c` over what lies under it `d`, then a [BlendMode.SrcOver] add
     * at the dot's alpha `a` adds `a·c`. That is the antialiased [BlendMode.Src] result `c·a + (1−c)·d` without
     * Src, which Skia draws on WebGL by copying the layer once per dot. A fainter dot skips the punch, since
     * replacing would leave a dark dot. [BlendMode.SrcOver] keeps overlapping dots in the mask's color. Batches:
     * see [PointBatches]. Returns how many dots it drew.
     */
    private fun DrawScope.drawDotBatches(color: Color): Int {
        val drawn = fillDotBatches(pointBatches)
        drawIntoCanvas { canvas -> pointBatches.drawDots(canvas, color) }
        return drawn
    }

    /**
     * How fully the dots follow their edges: 1 from an edge alpha of [EDGE_VISIBLE_ALPHA] up, where an edge can count as
     * visible, down to 0 at no edges, so a nodes-only layer keeps its dots and a morph to it fades smoothly.
     */
    private val dotsFollowEdges: Float get() = (spec.edgeAlpha / EDGE_VISIBLE_ALPHA).coerceIn(0f, 1f)

    private fun sizeFactor(index: Int): Float = max(NODE_SIZE_FLOOR, 1f + spec.nodeSizeVariance * (nodes[index].sizeRoll * 2f - 1f))

    /**
     * Rings in red every node drawn visibly with fewer than two visible edges, every node fainter than an
     * edge it anchors as drawn this frame, and every cut node of the drawn graph; in amber, every node of
     * a drawn graph smaller than [MIN_GRAPH_NODES]. Still frames should have none; a morph may pass
     * through some. Returns how many rings it drew.
     */
    private fun DrawScope.drawViolations(timeSeconds: Float): Int {
        val stroke = Stroke(width = VIOLATION_RING_STROKE_DP * pxPerDp)
        val nodeViolations = nodeViolations(timeSeconds)
        nodeViolations.forEach { drawViolationRing(it, ViolationColor, stroke) }
        val connectivity = ringedConnectivityViolations()
        connectivity.smallGraphNodes.forEach { drawViolationRing(it, SmallGraphColor, stroke) }
        connectivity.cutNodes.forEach { drawViolationRing(it, ViolationColor, stroke) }
        return nodeViolations.size + connectivity.smallGraphNodes.size + connectivity.cutNodes.size
    }

    /**
     * The [drawnConnectivityViolations] "Show violations" rings: none unless the mesh keeps the connectivity
     * rules, which only [EdgeRule.FixedTriangulation] meshes do (see [settleTopology]).
     */
    internal fun ringedConnectivityViolations(): ConnectivityViolations =
        if (spec.edgeRule == EdgeRule.FixedTriangulation) drawnConnectivityViolations() else ConnectivityViolations(emptyList(), emptyList())

    /**
     * The nodes "Show violations" rings for themselves, as of the last [advance]: a visible node with fewer
     * than two visible edges, or a dot fainter than an edge it anchors. [ringedConnectivityViolations] adds the rest.
     */
    internal fun nodeViolations(timeSeconds: Float): List<Int> {
        val brightestDrawn = FloatArray(count)
        for (edge in 0 until edgeCount) {
            val key = edgeKeys[edge]
            val alpha = drawnEdgeAlpha(edge, timeSeconds)
            brightestDrawn[edgeStart(key)] = max(brightestDrawn[edgeStart(key)], alpha)
            brightestDrawn[edgeEnd(key)] = max(brightestDrawn[edgeEnd(key)], alpha)
        }
        return (0 until count).filter { index ->
            val underconnected = nodeAlphas[index] >= NODE_VISIBLE_ALPHA && visibleEdgeCounts[index] < 2
            val fainterThanEdge = brightestDrawn[index] > nodeAlphas[index] + ALPHA_RULE_TOLERANCE
            underconnected || fainterThanEdge
        }
    }

    private fun DrawScope.drawViolationRing(index: Int, color: Color, stroke: Stroke) {
        drawCircle(color = color, radius = VIOLATION_RING_RADIUS_DP * pxPerDp, center = Offset(positionsX[index], positionsY[index]), style = stroke)
    }

    /** The brush's gradient is centered on the origin, so the canvas moves to the point instead. True if it drew. */
    private fun DrawScope.drawHalo(halos: HaloBrushCache, x: Float, y: Float, radius: Float, alpha: Float): Boolean {
        if (alpha <= 0f || radius <= 0f) return false
        translate(left = x, top = y) {
            drawCircle(brush = halos.brushFor(radius), radius = radius, center = Offset.Zero, alpha = alpha.coerceAtMost(1f))
        }
        return true
    }
}

/**
 * 0 while [share] is at or under [roll], 1 once it is [ROLL_BAND] past it, smooth in between. The
 * band shrinks the roll's range so that a share of 1 is fully on for every roll, and 0 fully off.
 */
private fun rollWeight(roll: Float, share: Float): Float {
    val start = roll * (1f - ROLL_BAND)
    return smoothStep(start, start + ROLL_BAND, share)
}

/** Whether a [EdgeRule.FixedTriangulation] settle under this spec and under [other] keeps the same edges: every value it reads matches. */
private fun MorpheusGraphLayerSpec.settlesLike(other: MorpheusGraphLayerSpec): Boolean {
    if (strictTriangles != other.strictTriangles) return false
    for (index in 0 until SETTLED_FILTER_COUNT) {
        if (!sameFilterValue(settledFilterValue(index), other.settledFilterValue(index))) return false
    }
    return true
}

/** Value [index] of those the edge filters and [restEdgeAlpha] read, [MorpheusGraphLayerSpec.strictTriangles] aside. */
private fun MorpheusGraphLayerSpec.settledFilterValue(index: Int): Float = when (index) {
    0 -> maxEdgeFactor
    1 -> minAngleDegrees
    2 -> edgeKeepChance
    3 -> repairReach
    // Which edges count as visible at rest, and so which ones the settle may lean on.
    4 -> edgeAlpha
    5 -> alpha
    6 -> lengthFalloff
    7 -> depthDimming
    else -> throw IndexOutOfBoundsException("settled filter $index of $SETTLED_FILTER_COUNT")
}

/** Equal by bits, as `contentEquals` compares: NaN equals NaN, 0 differs from -0. */
private fun sameFilterValue(first: Float, second: Float): Boolean = first.toBits() == second.toBits()

/** A stable seed for one grid cell, so a cell's node is the same whenever and in whatever order it is created. */
private fun cellSeed(column: Int, row: Int, seed: Int): Int {
    var hash = column * 73_856_093 xor row * 19_349_663 xor seed * 83_492_791
    hash = hash xor (hash ushr 13)
    hash *= 0x5BD1E995
    return hash xor (hash ushr 15)
}

/** Each node's switch fraction in one morph (NaN for a node the same at both ends) and whether it arrives or leaves. */
private class NodeSwitches(private val fractions: FloatArray, val arriving: BooleanArray) {
    fun at(node: Int): Float? = fractions[node].takeIf { !it.isNaN() }
}

/**
 * The order one morph switches its changing nodes in; see [LayerField]'s blendEnds. Each node's
 * closeness is [include]d first, so every group knows its range, then [switchAt] places each node.
 */
private class SwitchOrder(private val dissolve: LayerShape.Vanish?) {
    private val leavingInto = ClosenessRange()
    private val leavingOutOf = ClosenessRange()
    private val arrivingInto = ClosenessRange()
    private val arrivingOutOf = ClosenessRange()

    fun include(arriving: Boolean, closenessInto: Float, closenessOutOf: Float) {
        if (arriving) {
            arrivingInto.include(closenessInto)
            arrivingOutOf.include(closenessOutOf)
        } else {
            leavingInto.include(closenessInto)
            leavingOutOf.include(closenessOutOf)
        }
    }

    /** True when both the leaving and the arriving nodes rank, so the morph runs as a relay (see [relayed]). */
    val relays: Boolean get() = (leavingInto.ranks || leavingOutOf.ranks) && (arrivingOutOf.ranks || arrivingInto.ranks)

    /**
     * [switchAt] fitted to the relay, when the morph [relays], each group in its own order and with its own jitter:
     * the leaving nodes into the switch fractions up to [gap] / 2 before [MORPH_RELAY_SPLIT], the arriving ones into
     * those from [gap] / 2 after it. The two ranges mirror each other, so the reverse morph still retraces the front.
     */
    fun relayed(arriving: Boolean, switchAt: Float, gap: Float): Float {
        val leavingEnd = MORPH_RELAY_SPLIT - gap / 2f
        val arrivingStart = MORPH_RELAY_SPLIT + gap / 2f
        return when {
            !relays -> switchAt
            arriving -> arrivingStart + (1f - arrivingStart) * switchAt
            else -> leavingEnd * switchAt
        }
    }

    /** Whether nodes moving the [arriving] way switch by the dissolve's sweep, mirrored or not; null when they don't. */
    fun sweepReversal(arriving: Boolean): Boolean? {
        val ranked = if (arriving) arrivingOutOf.ranks || arrivingInto.ranks else leavingInto.ranks || leavingOutOf.ranks
        return dissolve?.reversed?.takeIf { !ranked }
    }

    /** A node's switch fraction; [sweep] is its [sweepAt] value, read only where [sweepReversal] says the sweep applies. */
    @Suppress("LongParameterList") // One node's place: its direction, closeness to both ends, and its own randoms.
    fun switchAt(arriving: Boolean, closenessInto: Float, closenessOutOf: Float, roll: Float, jitter: Float, sweep: Float): Float =
        if (arriving) {
            when {
                arrivingOutOf.ranks -> 1f - arrivingOutOf.rank(closenessOutOf) - jitter
                arrivingInto.ranks -> leavingInto.or(arrivingInto).rank(closenessInto) + jitter
                dissolve != null -> sweep
                else -> 1f - roll
            }
        } else {
            when {
                leavingInto.ranks -> leavingInto.rank(closenessInto) + jitter
                leavingOutOf.ranks -> 1f - arrivingOutOf.or(leavingOutOf).rank(closenessOutOf) - jitter
                dissolve != null -> sweep
                else -> roll
            }
        }
}

/**
 * Where a node at ([x], [y]) switches in a dissolve whose shapes put no nodes in order, from 0 to 1: a
 * smooth noise over the surface, in [cell]s, that every mesh samples alike, so the leaving and arriving
 * nodes at one place switch together. [reversed] mirrors it for the dissolve's opposite direction.
 */
private fun sweepAt(x: Float, y: Float, cell: Float, reversed: Boolean): Float {
    val column = x / cell
    val row = y / cell
    val noise = 0.25f * (
        sin(column * SWEEP_FREQUENCY_X + SWEEP_PHASE_X) * cos(row * SWEEP_FREQUENCY_Y + SWEEP_PHASE_Y) +
            sin((column + row) * SWEEP_FREQUENCY_DIAGONAL + SWEEP_PHASE_DIAGONAL)
        )
    return if (reversed) 0.5f - noise else 0.5f + noise
}

/** A mesh's own [MorpheusGraphEnvelope], and those of the other meshes a dissolve hands its nodes over to or takes them from, by seed. */
private class MeshEnvelopes(seed: Int) {
    val own = MorpheusGraphEnvelope(seed)
    private val guides = HashMap<Int, MorpheusGraphEnvelope>()

    /** The [MorpheusGraphEnvelope] [shape]'s own mesh draws it with. */
    fun of(shape: LayerShape): MorpheusGraphEnvelope = shape.nearestSeed?.let { guideSeed -> guides.getOrPut(guideSeed) { MorpheusGraphEnvelope(guideSeed) } } ?: own
}

/** The span of closeness values one group of a morph's nodes covers, and each value's place in it. */
private class ClosenessRange {
    private var low = Float.MAX_VALUE
    private var high = -Float.MAX_VALUE

    /** True when the values spread enough to put nodes in an order. */
    val ranks: Boolean get() = high - low >= MORPH_MIN_CLOSENESS_SPREAD

    fun include(value: Float) {
        low = min(low, value)
        high = max(high, value)
    }

    /** [value]'s place from 0 (the lowest) to 1 (the highest); outside the range it lands past either end. */
    fun rank(value: Float): Float = (value - low) / (high - low)

    /** This range if it [ranks], else [fallback]. */
    fun or(fallback: ClosenessRange): ClosenessRange = if (ranks) this else fallback
}

/**
 * Everything about one morph that doesn't move with its fraction, for the morph, surface and nodes its [key]
 * names: each node's presence at both ends, before the border fade, its switch fraction (NaN for a node the same at both ends) and direction, its hot weight at both ends,
 * the top level's comets, and the meshes once built. Every level of a nested morph below the top is frozen
 * for the whole outer morph, so the two ends cover them all. A frame part way through only blends these.
 */
@Suppress("LongParameterList") // The morph's key, then each per-node array it keeps.
private class MorphCache(
    private val key: MorphKey,
    val startPresences: FloatArray,
    val endPresences: FloatArray,
    val switches: FloatArray,
    val arrivals: BooleanArray,
    val startHotWeights: FloatArray,
    val endHotWeights: FloatArray,
    val comets: CometTrack,
) {
    /** The morph's meshes, built on its first frame under [EdgeRule.FixedTriangulation]; null under any other rule. */
    var mesh: MorphMesh? = null

    fun isFor(morph: LayerShape.Morph, width: Float, height: Float, nodeCount: Int): Boolean = key.isFor(morph, width, height, nodeCount)

    /**
     * The mesh settled for the end [shape] is, start or end, on the same surface and nodes; null for any other shape,
     * or before the meshes are built. Each end's mesh depends on that end alone.
     */
    fun endMeshFor(shape: LayerShape, width: Float, height: Float, nodeCount: Int): MeshTopology? {
        val mesh = mesh ?: return null
        if (!key.isOn(width, height, nodeCount)) return null
        return when (shape) {
            key.to -> mesh.end
            key.from -> mesh.start
            else -> null
        }
    }
}

/** The morph from [from] to [to] on a [width] × [height] surface over [nodeCount] nodes: what [MorphCache] and [CometTrack] are kept for. */
private class MorphKey(val from: LayerShape, val to: LayerShape, private val width: Float, private val height: Float, private val nodeCount: Int) {
    fun isFor(morph: LayerShape.Morph, width: Float, height: Float, nodeCount: Int): Boolean =
        morph.from == from && morph.to == to && isOn(width, height, nodeCount)

    /** Whether the surface and node pool are this key's, whatever the morph. */
    fun isOn(width: Float, height: Float, nodeCount: Int): Boolean = width == this.width && height == this.height && nodeCount == this.nodeCount
}

/**
 * The [EdgeRule.FixedTriangulation] mesh of each end of one morph, and when each edge only one end has
 * switches. An edge leaves with the first of its nodes to leave and arrives with the last of its nodes
 * to arrive. An edge with no node moving its way (a min-degree repair between nodes that stay or
 * leave, or one a neighbour's arrival flipped) switches with the nodes changing around it, arriving
 * with the first of them and leaving with the last, so a node losing its edges to a leaving neighbour
 * gains its replacements at the same moment instead of going dark in between.
 * Reversing the morph mirrors every switch, so a scrub back retraces it.
 *
 * With comets, the edges of [transit] that touch a node only a comet lights join too, at full weight:
 * such an edge shows only while both its dots do, and a comet node's dot only while the comet lights it.
 * Synced comets add [shapeEdges] from each comet node to the nearest nodes of the two shapes, which count
 * toward the comet node's two edges, so a comet leaving or landing on a shape stays joined to it.
 */
private class MorphMesh(
    private val nodeCount: Int,
    val start: MeshTopology,
    val end: MeshTopology,
    transit: TransitMesh?,
    shapeEdges: LongArray,
    switches: NodeSwitches,
) {
    val union: MeshTopology
    var cometOnlyNodeCount = 0
        private set

    /** Each of [union]'s edges' switch fraction, aligned with its edges; NaN for an edge both ends have, or only the transit mesh. */
    val edgeSwitches: FloatArray

    /** Whether each of [union]'s edges arrives, rather than leaves, at its switch. */
    val edgeArrivals: BooleanArray

    init {
        val startEdges = start.edges
        val endEdges = end.edges
        val alive = BooleanArray(nodeCount) { start.alive[it] || end.alive[it] }
        val transitEdges = transit?.let { connectTransit(it, startEdges, endEdges, alive, switches, shapeEdges) } ?: LongArray(0)
        val unionEdges = mergeSorted(mergeSorted(startEdges, endEdges), transitEdges)
        val neighbours = Array(nodeCount) { ArrayList<Int>() }
        for (key in unionEdges) {
            neighbours[edgeStart(key)] += edgeEnd(key)
            neighbours[edgeEnd(key)] += edgeStart(key)
        }
        // The switches of the changing nodes at or around an edge's two ends.
        fun switchesAround(key: Long): List<Float> = listOf(edgeStart(key), edgeEnd(key))
            .flatMap { node -> neighbours[node] + node }
            .mapNotNull(switches::at)

        // The switches of the edge's own two nodes, of those moving the way the edge does.
        fun ownSwitches(key: Long, arriving: Boolean): List<Float> = listOf(edgeStart(key), edgeEnd(key))
            .filter { node -> switches.arriving[node] == arriving }
            .mapNotNull(switches::at)
        edgeSwitches = FloatArray(unionEdges.size) { Float.NaN }
        edgeArrivals = BooleanArray(unionEdges.size)
        for (edge in unionEdges.indices) {
            val key = unionEdges[edge]
            val atStart = startEdges.containsSorted(key)
            val atEnd = endEdges.containsSorted(key)
            if (atStart == atEnd) continue
            edgeArrivals[edge] = atEnd
            edgeSwitches[edge] = if (atEnd) {
                ownSwitches(key, arriving = true).maxOrNull() ?: switchesAround(key).minOrNull() ?: NEUTRAL_SWITCH
            } else {
                ownSwitches(key, arriving = false).minOrNull() ?: switchesAround(key).maxOrNull() ?: NEUTRAL_SWITCH
            }
        }
        union = MeshTopology(
            edges = unionEdges,
            alive = alive,
            repairedEdgeCount = max(start.repairedEdgeCount, end.repairedEdgeCount),
            prunedNodeCount = min(start.prunedNodeCount, end.prunedNodeCount),
            converged = start.converged && end.converged,
        )
    }

    /**
     * [transit]'s edges that touch a comet node and join it to another or to a node both ends keep, and the
     * [shapeEdges] that tie it to a shape, marking each comet node that ends up with two edges in all alive in
     * [alive]. A comet node left with fewer, because its other edges ran to nodes neither end keeps, is dropped
     * with its edges, which can leave a neighbour short in turn, so this repeats until nothing changes.
     */
    @Suppress("LongParameterList") // The transit mesh, the two ends' edges, the alive flags, the switches and the shape edges.
    private fun connectTransit(transit: TransitMesh, startEdges: LongArray, endEdges: LongArray, alive: BooleanArray, switches: NodeSwitches, shapeEdges: LongArray): LongArray {
        val tied = BooleanArray(nodeCount)
        for (key in shapeEdges) tied[cometEnd(key, transit)] = true
        val candidates = BooleanArray(nodeCount) { transit.nodes[it] && (transit.topology.alive[it] || tied[it]) }
        // Nodes a comet edge may reach: comet nodes, and nodes both ends keep; never one that leaves or arrives, which it would light up out of turn.
        val reachable = BooleanArray(nodeCount) { candidates[it] || (alive[it] && switches.at(it) == null) }
        var edges = transit.topology.edges.filter { key ->
            val first = edgeStart(key)
            val second = edgeEnd(key)
            (candidates[first] || candidates[second]) && !startEdges.containsSorted(key) && !endEdges.containsSorted(key) && reachable[first] && reachable[second]
        }
        var tiedEdges = shapeEdges.filter { candidates[cometEnd(it, transit)] }
        do {
            val short = shortCandidates(edges, tiedEdges, candidates)
            short.forEach { candidates[it] = false }
            edges = edges.filter { key -> keeps(edgeStart(key), transit, candidates) && keeps(edgeEnd(key), transit, candidates) }
            tiedEdges = tiedEdges.filter { candidates[cometEnd(it, transit)] }
        } while (short.isNotEmpty())
        for (node in 0 until nodeCount) {
            if (!candidates[node]) continue
            alive[node] = true
            cometOnlyNodeCount++
        }
        return mergeSorted(edges.toLongArray(), tiedEdges.toLongArray())
    }

    /** The comet node of a shape edge, the end that only a comet lights. */
    private fun cometEnd(key: Long, transit: TransitMesh): Int = if (transit.nodes[edgeStart(key)]) edgeStart(key) else edgeEnd(key)

    /** The comet nodes still in [candidates] with fewer than two of [edges] and [tiedEdges] together. */
    private fun shortCandidates(edges: List<Long>, tiedEdges: List<Long>, candidates: BooleanArray): List<Int> {
        val degrees = IntArray(nodeCount)
        for (key in edges) {
            degrees[edgeStart(key)]++
            degrees[edgeEnd(key)]++
        }
        for (key in tiedEdges) {
            degrees[edgeStart(key)]++
            degrees[edgeEnd(key)]++
        }
        return (0 until nodeCount).filter { candidates[it] && degrees[it] < 2 }
    }

    /** False for a comet node already dropped from [candidates]. */
    private fun keeps(node: Int, transit: TransitMesh, candidates: BooleanArray): Boolean = !transit.nodes[node] || candidates[node]

    private companion object {
        /** The switch of an edge with no changing node anywhere near it, which the morph never actually reaches. */
        const val NEUTRAL_SWITCH = 0.5f
    }
}

/** Every present pair within [reach] of each other that passes its [keepChance]. */
private fun proximityEdges(presentIndices: IntArray, presentCount: Int, xs: FloatArray, ys: FloatArray, reach: Float, keepChance: Float, seed: Int): LongArray {
    val reachSquared = reach * reach
    val keys = ArrayList<Long>()
    for (firstSlot in 0 until presentCount) {
        val first = presentIndices[firstSlot]
        for (secondSlot in firstSlot + 1 until presentCount) {
            val second = presentIndices[secondSlot]
            val deltaX = xs[second] - xs[first]
            val deltaY = ys[second] - ys[first]
            if (deltaX * deltaX + deltaY * deltaY >= reachSquared) continue
            if (pairRandom(first, second, seed) >= keepChance) continue
            keys += edgeKey(first, second)
        }
    }
    return keys.toLongArray()
}

/**
 * Each morph nesting level's [CometTrack], built on first use and kept until that level's morph or the
 * surface changes. [topLevel] is the drawn morph's own.
 */
private class CometTracks {
    private val byLevel = ArrayList<CometTrack?>()

    val topLevel: CometTrack? get() = at(0)

    fun at(level: Int): CometTrack? = byLevel.getOrNull(level)

    fun store(level: Int, track: CometTrack) {
        while (byLevel.size <= level) byLevel += null
        byLevel[level] = track
    }

    /** Drops [level]'s track, so the next build at that level starts over. */
    fun forget(level: Int) {
        if (level < byLevel.size) byLevel[level] = null
    }
}

/** False for the one mesh of a dissolve that leaves the comets to the other (see [LayerShape.Vanish]). */
private fun sendsComets(morph: LayerShape.Morph): Boolean {
    val leavingInto = morph.to as? LayerShape.Vanish
    val arrivingOutOf = morph.from as? LayerShape.Vanish
    return when {
        leavingInto != null -> leavingInto.reversed
        arrivingOutOf != null -> !arrivingOutOf.reversed
        else -> true
    }
}

/** The mesh over every node a morph's ends or comets show, and which of those nodes only a comet lights. */
private class TransitMesh(val topology: MeshTopology, val nodes: BooleanArray)

/**
 * One morph's comet [heads], and when they light each node, worked out once at the morph's start. A head's
 * disc moves along a straight line and its radius changes with its progress along it, so where it reaches
 * a fixed node and leaves it are the two roots of one quadratic in that progress, which maps back to the
 * morph's fraction exactly through the head's window and easing (see [CometHead.fractionAt]): no sampling.
 * [presenceAt] is a node's presence under the heads at a fraction, lit once for all the heads that pass it (see
 * [light]) and dark at either end of the morph. [peaks] are each node's brightest presence; a node no head reaches
 * has a peak of 0.
 *
 * A node under a head lights by its own roll against a share: [fillChance] times [strength] for free-running
 * heads, so at a strength of 1 the nodes the fill chance leaves out of every shape stay out of every comet too,
 * and its holes never move. Synced heads carry the density of the shape at either end instead, and the share is
 * [strength] times their blend by how far along its line the head passes the node closest.
 */
@Suppress("LongParameterList") // One morph's ends and heads, and the node pool they light.
private class CometTrack(
    private val key: MorphKey,
    val streams: CometStreams,
    strength: Float,
    fillChance: Float,
    private val spark: Float,
    tail: Float,
    nodes: List<NodeTraits>,
    homeX: FloatArray,
    homeY: FloatArray,
    spacing: Float,
) {
    private val nodeCount = homeX.size
    val heads = streams.heads
    val streamCount = streams.streamCount
    val peaks = FloatArray(nodeCount)
    private val peakFractions = FloatArray(nodeCount)
    private val lightsAt = FloatArray(nodeCount)
    private val darkensAt = FloatArray(nodeCount)
    private val lightFades = FloatArray(nodeCount)
    private val darkFades = FloatArray(nodeCount)
    private val closestHeads = IntArray(nodeCount)
    private val closestProgress = FloatArray(nodeCount)

    init {
        if (heads.isNotEmpty()) light(nodes, homeX, homeY, spacing, fillChance * strength, strength, max(tail, COMET_MIN_TAIL_RADII))
    }

    /**
     * How hot [node] is from the comet passing it, under [MorpheusGraphComets.spark]: heating up from where a head
     * reaches it to where it passes closest, cooling over the comet's tail after that. Both windows stay within the
     * morph, so a node is cold at either end, as the still spec at that end draws it, even when its comet peaks right at an end.
     */
    fun sparkAt(node: Int, hotRoll: Float, fraction: Float): Float {
        if (spark <= 0f || peaks[node] <= 0f) return 0f
        val peak = peakFractions[node]
        val heatsFrom = (lightsAt[node] - lightFades[node] / 2f).coerceIn(0f, peak)
        val coolsBy = (peak + darkFades[node]).coerceAtMost(1f)
        val heat = smoothStep(heatsFrom, peak, fraction) * (1f - smoothStep(peak, coolsBy, fraction))
        return rollWeight(hotRoll, COMET_SPARK_SHARE * spark.coerceIn(0f, 1f)) * heat
    }

    fun darkFadeOf(node: Int): Float = if (peaks[node] > 0f) darkFades[node] else 0f

    fun presenceAt(node: Int, fraction: Float): Float {
        if (peaks[node] <= 0f) return 0f
        return peaks[node] * cometLight(lightsAt[node], darkensAt[node], fraction, lightFades[node], darkFades[node])
    }

    fun isFor(morph: LayerShape.Morph, width: Float, height: Float, nodeCount: Int): Boolean = key.isFor(morph, width, height, nodeCount)

    /**
     * Each head visits the nodes along its swept path only, and widens the span each one is lit over to the
     * fractions it covers the node between; the head that passes a node closest sets its peak fraction, and the
     * heads that set its first and last fractions set its fades, [COMET_LEAD_RADII] and [tail] middle radii long,
     * turned into fractions through each head's own speed and easing, so a comet's length doesn't change with it.
     * A node's radius is the head's, its middle radius moved by its front noise (see [COMET_RADIUS_JITTER]),
     * so the ends keep within their slices. The radius changes linearly over each half of the line, so each
     * half is one quadratic.
     */
    @Suppress("LongParameterList") // The node pool, its homes and spacing, the light shares and the tail.
    private fun light(nodes: List<NodeTraits>, homeX: FloatArray, homeY: FloatArray, spacing: Float, share: Float, strength: Float, tail: Float) {
        lightsAt.fill(Float.MAX_VALUE, 0, nodeCount)
        darkensAt.fill(-Float.MAX_VALUE, 0, nodeCount)
        val closestRatios = FloatArray(nodeCount) { Float.MAX_VALUE }
        val buckets = NodeBuckets(homeX, homeY, nodeCount, spacing * COMET_BUCKET_CELLS)
        val span = FloatArray(2)
        for (headIndex in heads.indices) {
            val head = heads[headIndex]
            val travelX = head.targetX - head.sourceX
            val travelY = head.targetY - head.sourceY
            val travelSquared = travelX * travelX + travelY * travelY
            val radiusProgress = head.middleRadius / max(max(sqrt(travelSquared), head.middleRadius), Float.MIN_VALUE)
            buckets.forEachNear(head.sourceX, head.sourceY, head.targetX, head.targetY, head.maxRadius * (1f + COMET_RADIUS_JITTER)) { node ->
                val middleRadius = head.middleRadius * (1f + COMET_RADIUS_JITTER * nodes[node].frontNoise)
                val offsetX = head.sourceX - homeX[node]
                val offsetY = head.sourceY - homeY[node]
                val offsetAlong = offsetX * travelX + offsetY * travelY
                span[0] = Float.MAX_VALUE
                span[1] = -Float.MAX_VALUE
                coverHalf(offsetX, offsetY, travelX, travelY, 0f, head.sourceRadius, middleRadius, span)
                coverHalf(offsetX, offsetY, travelX, travelY, 0.5f, middleRadius, head.targetRadius, span)
                val enters = span[0]
                val leaves = span[1]
                if (enters <= leaves) {
                    val lights = head.fractionAt(enters)
                    if (lights < lightsAt[node]) {
                        lightsAt[node] = lights
                        lightFades[node] = head.fractionSpan(enters - COMET_LEAD_RADII * radiusProgress / 2f, enters + COMET_LEAD_RADII * radiusProgress / 2f)
                    }
                    val darkens = head.fractionAt(leaves)
                    if (darkens > darkensAt[node]) {
                        darkensAt[node] = darkens
                        darkFades[node] = head.fractionSpan(leaves, leaves + tail * radiusProgress)
                    }
                    val closest = if (travelSquared > 0f) (-offsetAlong / travelSquared).coerceIn(enters, leaves) else (enters + leaves) / 2f
                    val gapX = offsetX + travelX * closest
                    val gapY = offsetY + travelY * closest
                    val closestRadius =
                        if (closest <= 0.5f) lerp(head.sourceRadius, middleRadius, 2f * closest) else lerp(middleRadius, head.targetRadius, 2f * closest - 1f)
                    val ratio = sqrt(gapX * gapX + gapY * gapY) / max(closestRadius, Float.MIN_VALUE)
                    if (ratio < closestRatios[node]) {
                        closestRatios[node] = ratio
                        closestHeads[node] = headIndex
                        closestProgress[node] = closest
                        peakFractions[node] = head.fractionAt(closest)
                    }
                }
            }
        }
        for (node in 0 until nodeCount) {
            if (lightsAt[node] > darkensAt[node]) continue
            val head = heads[closestHeads[node]]
            val nodeShare = if (streams.isSynced) strength * lerp(head.sourceDensity, head.targetDensity, closestProgress[node]) else share
            peaks[node] = rollWeight(nodes[node].presenceRoll, nodeShare)
            lightsAt[node] = max(lightsAt[node], lightFades[node] / 2f)
            darkensAt[node] = min(darkensAt[node], max(lightsAt[node], 1f - darkFades[node]))
            // A head setting off at the morph's start, or landing at its end, would otherwise heat a node it passes
            // there in a single frame.
            peakFractions[node] = peakFractions[node].coerceIn(lightsAt[node], max(lightsAt[node], 1f - darkFades[node]))
        }
    }

    /**
     * Widens [span] (the first and last progress a head covers a node at) by the half of the head's line from
     * progress [from] to [from] + 0.5, over which its radius goes linearly from [startRadius] to [endRadius].
     * The node sits at -([offsetX], [offsetY]) from the head's source, and ([travelX], [travelY]) is the line.
     */
    @Suppress("LongParameterList") // The node's offset, the line, the half and its two radii, and the span it widens.
    private fun coverHalf(offsetX: Float, offsetY: Float, travelX: Float, travelY: Float, from: Float, startRadius: Float, endRadius: Float, span: FloatArray) {
        val halfX = travelX / 2f
        val halfY = travelY / 2f
        val startX = offsetX + travelX * from
        val startY = offsetY + travelY * from
        val halfSquared = halfX * halfX + halfY * halfY
        val radiusChange = endRadius - startRadius
        // Inside while |start + half·s|² ≤ (startRadius + radiusChange·s)², s from 0 to 1 over the half; each
        // root maps back to the head's progress, and later through its window and easing to the morph's fraction.
        val quadratic = halfSquared - radiusChange * radiusChange
        val linear = 2f * (startX * halfX + startY * halfY - startRadius * radiusChange)
        val constant = startX * startX + startY * startY - startRadius * startRadius
        if (constant <= 0f) widen(span, from)
        if (quadratic + linear + constant <= 0f) widen(span, from + 0.5f)
        if (abs(quadratic) > QUADRATIC_EPSILON * (halfSquared + radiusChange * radiusChange)) {
            val discriminant = linear * linear - 4f * quadratic * constant
            if (discriminant >= 0f) {
                val root = sqrt(discriminant)
                val first = (-linear - root) / (2f * quadratic)
                val second = (-linear + root) / (2f * quadratic)
                if (first in 0f..1f) widen(span, from + first / 2f)
                if (second in 0f..1f) widen(span, from + second / 2f)
            }
        } else if (linear != 0f) {
            val crossing = -constant / linear
            if (crossing in 0f..1f) widen(span, from + crossing / 2f)
        }
    }

    private fun widen(span: FloatArray, progress: Float) {
        span[0] = min(span[0], progress)
        span[1] = max(span[1], progress)
    }

    private companion object {
        /** A head's quadratic counts as linear once its leading term is this small against its parts. */
        const val QUADRATIC_EPSILON = 1e-6f
    }
}

/** [CometTrack] sorts the nodes into square buckets this many node spacings wide. */
private const val COMET_BUCKET_CELLS = 2f

/** [morph]'s [MorpheusGraphLayerSpec.morphGap], averaged over its two ends and kept within -1..[MAX_MORPH_GAP]. */
private fun morphGapOf(morph: LayerShape.Morph): Float =
    ((morph.from.nearestSpec.morphGap + morph.to.nearestSpec.morphGap) / 2f).coerceIn(-1f, MAX_MORPH_GAP)

/**
 * How many times longer each sweep of a relay [gap] apart runs than at a gap of 0, so a [MorpheusGraphComets.zone]
 * covers the same share of each shape's cells whatever the gap.
 */
private fun relaySweepStretch(gap: Float): Float = (MORPH_RELAY_SPLIT - gap / 2f) / MORPH_RELAY_SPLIT

/** The morph fraction a node with switch fraction [switchAt] is half switched at: its fade runs [MORPH_FADE_WINDOW] wide around it. */
internal fun switchCentre(switchAt: Float): Float = MORPH_FADE_WINDOW / 2f + switchAt.coerceIn(0f, 1f) * (1f - MORPH_FADE_WINDOW)

/** The switch fraction whose fade is centred on [centre], the nearest one for a centre no switch reaches; the inverse of [switchCentre]. */
internal fun switchAtCentre(centre: Float): Float = ((centre - MORPH_FADE_WINDOW / 2f) / (1f - MORPH_FADE_WINDOW)).coerceIn(0f, 1f)

/**
 * A comet-lit node's light at [fraction], from 0 to 1: rising over [lightFade] centred on [lightsAt] and falling
 * over [darkFade] from [darkensAt]. Each window is narrowed only to stay inside the morph, the light-on one by the
 * morph's start and the light-off one by its end, so a node dark at an end is dark there and one end never shortens the
 * other end's window. [lightsAt] below 0 or [darkensAt] above 1 marks a node already lit at that end.
 */
internal fun cometLight(lightsAt: Float, darkensAt: Float, fraction: Float, lightFade: Float, darkFade: Float): Float {
    val lightHalfWindow = if (lightsAt < 0f) lightFade / 2f else min(lightFade / 2f, lightsAt)
    val darkWindow = if (darkensAt > 1f) darkFade else min(darkFade, 1f - darkensAt)
    val lit = smoothStep(lightsAt - lightHalfWindow, lightsAt + lightHalfWindow, fraction)
    val dark = smoothStep(darkensAt, darkensAt + darkWindow, fraction)
    return lit * (1f - dark)
}

/** Every node by a square bucket of its home, so a comet head visits only the nodes along its path. */
private class NodeBuckets(homeX: FloatArray, homeY: FloatArray, count: Int, private val bucket: Float) {
    private var lowX = Float.MAX_VALUE
    private var lowY = Float.MAX_VALUE
    private val columns: Int
    private val rows: Int

    /** Where each bucket's nodes start in [members]; one more entry than there are buckets. */
    private val starts: IntArray
    private val members = IntArray(count)

    init {
        var highX = -Float.MAX_VALUE
        var highY = -Float.MAX_VALUE
        for (node in 0 until count) {
            lowX = min(lowX, homeX[node])
            lowY = min(lowY, homeY[node])
            highX = max(highX, homeX[node])
            highY = max(highY, homeY[node])
        }
        columns = floor((highX - lowX) / bucket).toInt() + 1
        rows = floor((highY - lowY) / bucket).toInt() + 1
        starts = IntArray(columns * rows + 1)
        val bucketOf = IntArray(count) { node -> rowOf(homeY[node]) * columns + columnOf(homeX[node]) }
        for (node in 0 until count) starts[bucketOf[node] + 1]++
        for (index in 1 until starts.size) starts[index] += starts[index - 1]
        val filled = starts.copyOf()
        for (node in 0 until count) members[filled[bucketOf[node]]++] = node
    }

    /**
     * Runs [action] on every node of the buckets within [reach] of the segment from ([startX], [startY]) to
     * ([endX], [endY]), and on few others: per row of buckets, only the columns the segment's stretch near
     * that row covers.
     */
    inline fun forEachNear(startX: Float, startY: Float, endX: Float, endY: Float, reach: Float, action: (Int) -> Unit) {
        val deltaX = endX - startX
        val deltaY = endY - startY
        for (row in rowOf(min(startY, endY) - reach)..rowOf(max(startY, endY) + reach)) {
            val bandTop = lowY + row * bucket - reach
            val bandBottom = lowY + (row + 1) * bucket + reach
            var from = 0f
            var until = 1f
            if (deltaY != 0f) {
                val first = (bandTop - startY) / deltaY
                val second = (bandBottom - startY) / deltaY
                from = max(0f, min(first, second))
                until = min(1f, max(first, second))
                if (from > until) continue
            } else if (startY < bandTop || startY > bandBottom) {
                continue
            }
            val fromX = startX + deltaX * from
            val untilX = startX + deltaX * until
            for (column in columnOf(min(fromX, untilX) - reach)..columnOf(max(fromX, untilX) + reach)) {
                val bucketIndex = row * columns + column
                for (slot in starts[bucketIndex] until starts[bucketIndex + 1]) action(members[slot])
            }
        }
    }

    fun columnOf(x: Float): Int = floor((x - lowX) / bucket).toInt().coerceIn(0, columns - 1)

    fun rowOf(y: Float): Int = floor((y - lowY) / bucket).toInt().coerceIn(0, rows - 1)
}

/** Everything about a node that never changes: its home, its motion, and the rolls its looks are decided against. */
private class NodeTraits(
    val homeX: Float,
    val homeY: Float,
    val axisX: Float,
    val axisY: Float,
    val drift: NodeDrift,
    /** The node's share of the layer's drift amplitude. */
    val driftScale: Float,
    val depth: Float,
    val pulsePhase: Float,
    val sizeRoll: Float,
    val hotRoll: Float,
    val presenceRoll: Float,
    /** When the node switches in a morph whose shapes put no nodes in order. */
    val morphRoll: Float,
    /** The layer's front noise at the node's cell, in -1..1: how far ahead of or behind a morph's front it switches. */
    val frontNoise: Float,
)

/** One axis of a node's wander: three sine octaves at non-rational ratios, so the path never retraces. */
private class DriftAxis(private val frequency: Float, private val coarsePhase: Float, private val mediumPhase: Float, private val finePhase: Float) {

    /** Displacement along this axis at drift time [clock], in -1..1. */
    fun offsetAt(clock: Float): Float =
        DRIFT_OCTAVE_WEIGHT_COARSE * sin(clock * frequency + coarsePhase) +
            DRIFT_OCTAVE_WEIGHT_MEDIUM * sin(clock * frequency * DRIFT_OCTAVE_RATIO_MEDIUM + mediumPhase) +
            DRIFT_OCTAVE_WEIGHT_FINE * sin(clock * frequency * DRIFT_OCTAVE_RATIO_FINE + finePhase)
}

/** A node's wander in its own rotated frame, as a fraction of its drift reach. */
private class NodeDrift(private val primary: DriftAxis, private val secondary: DriftAxis) {
    fun offsetAt(clock: Float): Offset = Offset(primary.offsetAt(clock), secondary.offsetAt(clock))
}

/**
 * The alpha the edge [key] is drawn at once fully faded in under [filters], at these positions and
 * [presence]s: what length falloff, depth and the layer's alpha leave of it, capped by the dimmer of
 * its two dots as that dot would fade with this edge (see [LayerField]'s updateAlphas).
 */
private fun restEdgeAlpha(key: Long, xs: FloatArray, ys: FloatArray, presence: FloatArray, filters: MorpheusGraphLayerSpec, cell: Float, depths: NodeDepths): Float {
    val start = edgeStart(key)
    val end = edgeEnd(key)
    val length = sqrt((xs[end] - xs[start]).let { it * it } + (ys[end] - ys[start]).let { it * it })
    val lengthFactor = 1f - filters.lengthFalloff * (length / (filters.maxEdgeFactor * cell)).coerceIn(0f, 1f)
    val startDepth = 1f - filters.depthDimming * (1f - depths.depthOf(start))
    val endDepth = 1f - filters.depthDimming * (1f - depths.depthOf(end))
    val depthFactor = min(startDepth, endDepth)
    val edgeAlpha = filters.edgeAlpha * filters.alpha * lengthFactor * depthFactor
    // The dimmer dot, faded as lowerDotsToTheirEdges would fade it were this its second-brightest edge. Its blend toward
    // the dot's own alpha under an edge alpha of EDGE_VISIBLE_ALPHA is left out: no edge counts as visible there anyway.
    val dimmerDot = min(startDepth * presence[start], endDepth * presence[end])
    val fullAt = max(NODE_FULL_AT_EDGE_SHARE * filters.edgeAlpha * filters.alpha * dimmerDot, 2f * EDGE_VISIBLE_ALPHA)
    val dotAlpha = max(NODE_ALPHA, filters.edgeAlpha) * filters.alpha * dimmerDot * smoothStep(EDGE_VISIBLE_ALPHA, fullAt, edgeAlpha)
    return min(edgeAlpha, dotAlpha)
}

/**
 * Strict meshes: raises each edge's alpha before fades to the dimmer of the other two edges of any
 * triangle it closes, so a long diagonal that length falloff would fade out of sight stays as visible
 * as its triangle and no drawn face reads as a polygon. Depth dims an edge by its dimmer dot, so only
 * length can leave an edge fainter than both other sides of its triangle; and each edge keeps its own
 * fade, so an edge fading in or out still does. [triangles] holds edge index triples into [alphas].
 */
internal fun fillTriangles(triangles: IntArray, alphas: FloatArray) {
    var rounds = 0
    var raised = true
    while (raised && rounds < MAX_TRIANGLE_FILL_ROUNDS) {
        raised = false
        for (base in triangles.indices step 3) {
            val first = triangles[base]
            val second = triangles[base + 1]
            val third = triangles[base + 2]
            raised = alphas.raise(first, min(alphas[second], alphas[third])) || raised
            raised = alphas.raise(second, min(alphas[first], alphas[third])) || raised
            raised = alphas.raise(third, min(alphas[first], alphas[second])) || raised
        }
        rounds++
    }
}

private fun FloatArray.raise(index: Int, value: Float): Boolean {
    if (value <= this[index]) return false
    this[index] = value
    return true
}

/** [edgeRule]'s filtered edges over the nodes in [mask] under [filters], with its repair candidates. */
private fun ruleEdges(
    workspace: MeshWorkspace,
    edgeRule: EdgeRule,
    mask: BooleanArray,
    xs: FloatArray,
    ys: FloatArray,
    filters: MorpheusGraphLayerSpec,
    cell: Float,
    seed: Int,
): RuleEdges {
    val present = workspace.presentNodes
    present.load(mask, xs, ys)
    val presentIndices = present.indices
    if (edgeRule == EdgeRule.Proximity) {
        val nearest = nearestNeighbourEdgeKeys(present.count, present.xs, present.ys, PROXIMITY_REPAIR_NEIGHBOURS)
        return RuleEdges(
            base = proximityEdges(presentIndices, present.count, xs, ys, reach = filters.maxEdgeFactor * cell, keepChance = filters.edgeKeepChance, seed = seed),
            candidates = LongArray(nearest.size) { edge -> edgeKey(presentIndices[edgeStart(nearest[edge])], presentIndices[edgeEnd(nearest[edge])]) },
            triangles = null,
        )
    }
    val triangles = Delaunay.triangulate(present.xs, present.ys, present.count)
    // Back to pool indices, so each pair's keep chance stays the same whoever else is present.
    for (corner in triangles.indices) triangles[corner] = presentIndices[triangles[corner]]
    val base = meshEdgeKeys(
        triangles = triangles,
        xs = xs,
        ys = ys,
        minAngleDegrees = filters.minAngleDegrees,
        maxLength = filters.maxEdgeFactor * cell,
        keepChance = filters.edgeKeepChance,
        seed = seed,
    )
    return RuleEdges(base, candidates = workspace.triangleSearch.triangleEdgeKeys(triangles), triangles = triangles)
}

/** An edge rule's output for [enforceMinDegree]: its filtered edges, repair candidates and, for Delaunay rules, triangles. */
private class RuleEdges(val base: LongArray, val candidates: LongArray, val triangles: IntArray?)

/**
 * Each node's edges, as indices into a list of edge keys, in compressed rows: node `n`'s are [edges] from
 * `starts[n]` until `starts[n + 1]`. Its arrays only grow, so a rebuild allocates nothing once warm.
 */
private class IncidentEdges {
    private var starts = IntArray(1)
    private var edges = IntArray(0)

    inline fun forEachEdge(node: Int, action: (edge: Int) -> Unit) {
        for (slot in starts[node] until starts[node + 1]) action(edges[slot])
    }

    /** Lists the edges of nodes 0 until [count] among the first [edgeCount] of [keys]. */
    fun build(count: Int, keys: LongArray, edgeCount: Int) {
        if (starts.size < count + 1) starts = IntArray(count + 1) else starts.fill(0, 0, count + 1)
        if (edges.size < 2 * edgeCount) edges = IntArray(2 * edgeCount)
        for (edge in 0 until edgeCount) {
            starts[edgeStart(keys[edge]) + 1]++
            starts[edgeEnd(keys[edge]) + 1]++
        }
        for (node in 1..count) starts[node] += starts[node - 1]
        // Each node's start serves as its write cursor, which leaves it at the next node's start; shift them back after.
        for (edge in 0 until edgeCount) {
            edges[starts[edgeStart(keys[edge])]++] = edge
            edges[starts[edgeEnd(keys[edge])]++] = edge
        }
        for (node in count downTo 1) starts[node] = starts[node - 1]
        starts[0] = 0
    }
}

/** A node's depth by index; a `fun interface` rather than `(Int) -> Float`, so nothing is boxed. */
private fun interface NodeDepths {
    fun depthOf(node: Int): Float
}

/**
 * The settled mesh of [edges] in [workspace], keeping [enforceMinDegree]'s connectivity rules when
 * [keepConnectivity] and then counting only edges drawn visibly at rest (see [VISIBLE_EDGE_MARGIN] and
 * [restEdgeAlpha]). A strict mesh over Delaunay triangles settles face first ([MeshWorkspace.settleFacesFirst]);
 * any other, and a face-first one that falls back, settles through [enforceMinDegree]'s rounds.
 */
private fun enforceOnVisibleEdges(
    workspace: MeshWorkspace,
    count: Int,
    xs: FloatArray,
    ys: FloatArray,
    edges: RuleEdges,
    presence: FloatArray,
    filters: MorpheusGraphLayerSpec,
    cell: Float,
    keepConnectivity: Boolean,
    depths: NodeDepths,
): MeshTopology {
    val visibleAlpha = EDGE_VISIBLE_ALPHA * VISIBLE_EDGE_MARGIN
    val maxRepairLength = filters.repairReach * filters.maxEdgeFactor * cell
    val alphas = workspace.edgeAlphas
    val triangles = edges.triangles
    // Only a strict mesh with the connectivity rules counts edges by how visibly they're drawn at rest.
    val visibleAtRest = keepConnectivity && filters.strictTriangles
    if (visibleAtRest) fillRestAlphas(alphas, edges, xs, ys, presence, filters, cell, depths)
    val facesFirst = if (filters.strictTriangles && triangles != null) {
        workspace.settleFacesFirst(
            count = count,
            xs = xs,
            ys = ys,
            baseEdges = edges.base,
            candidateEdges = edges.candidates,
            maxRepairLength = maxRepairLength,
            triangles = triangles,
            keepConnectivity = keepConnectivity,
            visible = if (visibleAtRest) EdgeFilter { key -> alphas.guessed(key) >= visibleAlpha } else EdgeFilter.All,
            restVisible = if (visibleAtRest) EdgeFilter { key -> alphas.rest(key) >= visibleAlpha } else EdgeFilter.All,
        )
    } else {
        null
    }
    // Built from faces, every edge is visible; only a fallback's repairs can leave one faint.
    if (facesFirst != null && (!keepConnectivity || !workspace.facesFirstFellBack)) return facesFirst
    // Every settle of a fallback starts where the faces left off, so later ones keep what they removed and pruned.
    fun settle(visible: EdgeFilter): MeshTopology = if (facesFirst != null) {
        workspace.resettleFromFacesFirst(
            count = count,
            xs = xs,
            ys = ys,
            candidateEdges = edges.candidates,
            maxRepairLength = maxRepairLength,
            triangles = triangles,
            keepConnectivity = keepConnectivity,
            visible = visible,
        )
    } else {
        workspace.enforceMinDegree(
            count = count,
            xs = xs,
            ys = ys,
            baseEdges = edges.base,
            candidateEdges = edges.candidates,
            maxRepairLength = maxRepairLength,
            strictTriangles = filters.strictTriangles,
            triangles = triangles,
            keepConnectivity = keepConnectivity,
            visible = visible,
        )
    }
    return when {
        !keepConnectivity -> settle(EdgeFilter.All)
        !filters.strictTriangles -> settle { key -> restEdgeAlpha(key, xs, ys, presence, filters, cell, depths) >= visibleAlpha }
        else -> withoutFaintEdges(workspace, count, visibleAlpha, settled = facesFirst, settle = ::settle)
    }
}

/** Fills [alphas] with every edge's [restEdgeAlpha], lifted by the Delaunay triangles (see [EdgeAlphas]). */
private fun fillRestAlphas(
    alphas: EdgeAlphas,
    edges: RuleEdges,
    xs: FloatArray,
    ys: FloatArray,
    presence: FloatArray,
    filters: MorpheusGraphLayerSpec,
    cell: Float,
    depths: NodeDepths,
) {
    alphas.clear()
    for (key in edges.candidates) alphas[key] = restEdgeAlpha(key, xs, ys, presence, filters, cell, depths)
    for (key in edges.base) if (key !in alphas) alphas[key] = restEdgeAlpha(key, xs, ys, presence, filters, cell, depths)
    alphas.liftGuesses(edges.triangles)
}

/**
 * [settled], or else [settle]'s mesh, settled again without each edge its own triangles leave fainter than
 * [visibleAlpha], up to [MAX_VISIBILITY_PASSES] settles in all. The first settle can only guess by counting
 * every triangle (see [EdgeAlphas.guessed]).
 */
private inline fun withoutFaintEdges(
    workspace: MeshWorkspace,
    count: Int,
    visibleAlpha: Float,
    settled: MeshTopology?,
    settle: (EdgeFilter) -> MeshTopology,
): MeshTopology {
    val alphas = workspace.edgeAlphas
    val faint = workspace.faintKeys
    faint.clear()
    val visible = EdgeFilter { key -> key !in faint && alphas.guessed(key) >= visibleAlpha }
    var topology = settled ?: settle(visible)
    var passes = 1
    while (passes < MAX_VISIBILITY_PASSES) {
        alphas.liftChecks(workspace.triangleSearch.meshTriangles(count, topology.edges))
        var newlyFaint = 0
        for (key in topology.edges) {
            if (alphas.checked(key) >= visibleAlpha) continue
            faint.add(key)
            newlyFaint++
        }
        if (newlyFaint == 0) break
        topology = settle(visible)
        passes++
    }
    return topology
}
