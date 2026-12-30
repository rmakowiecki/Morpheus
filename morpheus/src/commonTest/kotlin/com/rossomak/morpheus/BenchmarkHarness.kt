@file:OptIn(ExperimentalMorpheusGraphApi::class)

package com.rossomak.morpheus

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import kotlin.math.min
import kotlin.reflect.KClass
import kotlin.time.TimeSource

// What every benchmark here shares: the enable flag, a header naming the platform and its timer, batch
// timing for calls shorter than the timer's step, and GalleryLoop, which replays frames as the gallery
// runs them. A benchmark is a test class whose tests each run their body through benchmark(); see
// docs/benchmark.md for the command and how to compare a base against a change.

/** True when `MORPHEUS_BENCHMARK` is set and not empty, as on both platforms, so the benchmarks and reports run; otherwise they return at once. */
internal expect fun benchmarksEnabled(): Boolean

/** The platform the benchmarks run on, as the header prints it: the JDK, or the browser and whether the page is cross-origin isolated. */
internal expect fun benchmarkPlatform(): String

/**
 * Runs [body] when the benchmarks are on, after a header line naming [owner], its [case] when it has more
 * than one, the platform and the timer's measured step. Otherwise returns at once, after [owner]'s skip line
 * the first time, so a plain build says once per class that it skipped them. A benchmark that isn't the first
 * in its run warns: the JIT keeps what the earlier ones taught it, and on wasm that moves the timings, so
 * compare only numbers from benchmarks run alone, as `scripts/headless_benchmark.py` runs them.
 */
internal fun benchmark(owner: KClass<*>, case: String? = null, body: () -> Unit) {
    val className = owner.simpleName
    if (!benchmarksEnabled()) {
        if (skippedClasses.add(className)) println("$className skipped: MORPHEUS_BENCHMARK not set")
        return
    }
    println("${listOfNotNull(className, case).joinToString(", ")} on $platformLine")
    if (benchmarksBefore > 0) {
        println("warning: not run alone, $benchmarksBefore benchmark(s) ran before it in this run and may have moved its timings")
    }
    benchmarksBefore++
    body()
}

/** The header's platform and timer step, measured once per run. */
private val platformLine by lazy { "${benchmarkPlatform()}, timer step ${timerStepNanos().micros()} µs" }

/** How many benchmarks have run in this test run so far. */
private var benchmarksBefore = 0

/** The classes that have printed their skip line in this test run. */
private val skippedClasses = HashSet<String?>()

/**
 * The timer's step: the smallest nonzero difference between two reads of the monotonic clock. Readings
 * come in whole steps, so the smallest difference over many tries is one step.
 */
internal fun timerStepNanos(): Long {
    var smallest = Long.MAX_VALUE
    repeat(TIMER_STEP_TRIES) {
        val start = TimeSource.Monotonic.markNow()
        var elapsed: Long
        do {
            elapsed = start.elapsedNow().inWholeNanoseconds
        } while (elapsed == 0L)
        smallest = min(smallest, elapsed)
    }
    return smallest
}

/**
 * Times [call] over [samples] batches, after [warmUp] calls. Each batch runs [call] often enough to last
 * at least [MIN_BATCH_NANOS], so a call shorter than the timer's step still times; a call that long already
 * runs alone. Returns each batch's nanoseconds per call, sorted. Batching averages a spike away, so a
 * one-frame spike is timed per frame through [GalleryLoop] instead.
 */
internal fun timeCalls(warmUp: Int, samples: Int, call: () -> Unit): LongArray {
    repeat(warmUp) { call() }
    var batch = 1
    while (timeBatch(batch, call) < MIN_BATCH_NANOS) batch *= 2
    return LongArray(samples) { timeBatch(batch, call) / batch }.apply { sort() }
}

/** The nanoseconds [calls] calls of [call] take, run back to back. */
private fun timeBatch(calls: Int, call: () -> Unit): Long {
    val started = TimeSource.Monotonic.markNow()
    repeat(calls) { call() }
    return started.elapsedNow().inWholeNanoseconds
}

/** The canvas a [GalleryLoop] draws on: its size in pixels, the window's longer side in pixels, which sets the grid's cell size, and the device scale. */
internal data class BenchmarkCanvas(val width: Float, val height: Float, val referenceSize: Float, val pxPerDp: Float) {
    val size: Size get() = Size(width, height)

    companion object {
        /** The benchmark recipe's canvas: 640×360 dp at device scale 2. The gallery gives a sample a window of its canvas's size, so the canvas sets the cell size. */
        val Recipe = BenchmarkCanvas(width = 1280f, height = 720f, referenceSize = 1280f, pxPerDp = 2f)
    }
}

/**
 * Replays frames as the gallery's modifier runs them on [canvas] at [fps], through the modifier's own
 * [MorpheusGraphHolder]: its layers and fields, kept across frames as the modifier keeps them, each frame's
 * `advance` phases timed through the gallery's own probe. [frame] takes the morph to draw; [still] gives
 * the one the modifier draws for a still spec. [cachesStillFrames] sets [LayerField.cachesStillFrames] on every field.
 */
internal class GalleryLoop(private val canvas: BenchmarkCanvas = BenchmarkCanvas.Recipe, private val fps: Int = 60, private val cachesStillFrames: Boolean = true) {
    private val holder = MorpheusGraphHolder()
    private var frames = 0

    /**
     * Advances [morph] by one frame; returns each of [ADVANCE_PHASES]' nanoseconds, every layer summed. [advanced]
     * sees the frame's fields once every one is advanced, outside the timed phases.
     */
    fun frame(morph: MorpheusGraphMorph, advanced: (fields: List<LayerField>) -> Unit = {}): LongArray {
        val stats = MorpheusGraphFrameStats()
        val time = frames++ / fps.toFloat()
        holder.startFrame(morph, FILL, canvas.referenceSize, canvas.pxPerDp)
        holder.fields.forEachIndexed { index, field ->
            field.cachesStillFrames = cachesStillFrames
            holder.prepareLayer(index, time, canvas.size, stats.probe)
            stats.probe.endLayer(field)
        }
        advanced(holder.fields)
        val slots = holder.layers.map { it.slotFromFront }.distinct()
        return LongArray(ADVANCE_PHASES.size) { phase -> slots.sumOf { stats.slotRecord(it).phaseNanos[ADVANCE_PHASES[phase].ordinal] } }
    }

    companion object {
        /** The phases of a layer's `advance`, in the order [frame] returns them. */
        val ADVANCE_PHASES = listOf(FramePhase.Shape, FramePhase.Mesh, FramePhase.EdgeFades, FramePhase.AlphaSettle)

        /** The fill the layers are drawn with; `advance` doesn't read it. */
        val FILL = MorpheusGraphFill.Solid(Color.White)

        /** The morph the modifier draws for the still [spec]. */
        fun still(spec: MorpheusGraphSpec): MorpheusGraphMorph = MorpheusGraphMorph(spec, spec, 0f)

        /** [morph]'s layers. */
        fun morphLayers(morph: MorpheusGraphMorph): List<MorphLayer> = morphLayers(morph, FILL)
    }
}

/**
 * Replays every [stride]th of a loop's [frames], 60 a second, on the recipe canvas through one [MorpheusGraphHolder],
 * the morph at each frame's time from [morphAt]; calls [action] with each replayed frame's fields once advanced.
 */
internal inline fun replayLoopFields(
    frames: Int,
    stride: Int = 1,
    morphAt: (time: Float) -> MorpheusGraphMorph,
    action: (time: Float, morph: MorpheusGraphMorph, layers: List<MorphLayer>, fields: List<LayerField>) -> Unit,
) {
    val canvas = BenchmarkCanvas.Recipe
    val holder = MorpheusGraphHolder()
    for (frame in 0 until frames step stride) {
        val time = frame * SHOWCASE_FRAME_SECONDS
        val morph = morphAt(time)
        holder.prepareFrame(morph, GalleryLoop.FILL, canvas, time)
        action(time, morph, holder.layers, holder.fields)
    }
}

/** Readies every layer of [morph] on [canvas] at [time] for drawing, as the modifier does one by one; [probe] times each layer. */
internal fun MorpheusGraphHolder.prepareFrame(morph: MorpheusGraphMorph, fill: MorpheusGraphFill, canvas: BenchmarkCanvas, time: Float, probe: LayerProbe? = null) {
    startFrame(morph, fill, canvas.referenceSize, canvas.pxPerDp)
    // By index: the allocation test measures this.
    for (index in fields.indices) {
        prepareLayer(index, time, canvas.size, probe)
        probe?.endLayer(fields[index])
    }
}

/** True between the morph's ends, where it draws its morph meshes rather than either end's still. */
internal val MorpheusGraphMorph.isMidMorph: Boolean get() = fraction > 0f && fraction < 1f

/** How many nodes [spec] shows on [canvas], every layer summed. */
internal fun activeNodeCount(spec: MorpheusGraphSpec, canvas: BenchmarkCanvas): Int {
    var active = 0
    GalleryLoop(canvas).frame(GalleryLoop.still(spec)) { fields -> active = fields.sumOf { field -> (0 until field.nodeCount).count { field.nodePresence(it) > 0f } } }
    return active
}

/** These frames' mean, phase by phase: one frame of [GalleryLoop.ADVANCE_PHASES]' nanoseconds. */
internal fun List<LongArray>.meanFrame(): LongArray = LongArray(GalleryLoop.ADVANCE_PHASES.size) { phase -> sumOf { it[phase] } / size }

/** Each of [GalleryLoop.ADVANCE_PHASES]' median over these frames, as "shape 0.123 ms, mesh …". */
internal fun List<LongArray>.medianPhases(): String = describePhases { phase -> map { it[phase] }.median() }

/** The middle of these values, the upper one of the two for an even count. */
internal fun List<Long>.median(): Long = sorted()[size / 2]

/** [MorpheusGraphPresets.baseline] with every layer at [density]. */
internal fun baselineAt(density: Float): MorpheusGraphSpec =
    MorpheusGraphPresets.baseline.let { spec -> spec.copy(layers = spec.layers.map { it.copy(density = density) }) }

/** Each of [GalleryLoop.ADVANCE_PHASES]' mean over these frames, as "shape 0.123 ms, mesh …". */
internal fun List<LongArray>.meanPhases(): String = meanFrame().let { mean -> describePhases { phase -> mean[phase] } }

/** Each of [GalleryLoop.ADVANCE_PHASES] with the nanoseconds [nanosOf] gives it, as "shape 0.123 ms, mesh …". */
private fun describePhases(nanosOf: (phase: Int) -> Long): String = GalleryLoop.ADVANCE_PHASES.indices.joinToString { phase ->
    "${GalleryLoop.ADVANCE_PHASES[phase].name.lowercase()} ${nanosOf(phase).millis()} ms"
}

/** Nanoseconds as milliseconds with three decimals, the same on every platform. */
internal fun Long.millis(): String = thousandths(NANOS_PER_MICRO * MICROS_PER_MILLI)

/** Nanoseconds as microseconds with three decimals. */
internal fun Long.micros(): String = thousandths(NANOS_PER_MICRO)

/** Nanoseconds in units of [unitNanos], rounded to thousandths and printed with three decimals. */
private fun Long.thousandths(unitNanos: Long): String {
    val step = unitNanos / THOUSAND
    val rounded = (this + step / 2) / step
    return "${rounded / THOUSAND}.${(rounded % THOUSAND).toString().padStart(THOUSANDTHS_DIGITS, '0')}"
}

private const val TIMER_STEP_TRIES = 1_000
private const val MIN_BATCH_NANOS = 2_000_000L
private const val NANOS_PER_MICRO = 1_000L
private const val MICROS_PER_MILLI = 1_000L
private const val THOUSAND = 1_000L
private const val THOUSANDTHS_DIGITS = 3
