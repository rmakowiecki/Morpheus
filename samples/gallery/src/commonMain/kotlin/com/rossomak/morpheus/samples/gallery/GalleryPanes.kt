package com.rossomak.morpheus.samples.gallery

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import com.rossomak.morpheus.samples.Sample

/** The panes beside a sample, in the order they stack and in which one stays when only one fits. */
internal enum class GalleryPane(val title: String) {
    Tune("Tune"),
    PerformanceStats("Performance stats"),
    DebugOverlays("Debug overlays"),
    ;

    /** Tune needs something to tune; every sample has a density to overlay. */
    fun isAvailableFor(sample: Sample): Boolean = when (this) {
        Tune -> sample.specs.isNotEmpty() || sample.morphs.isNotEmpty()
        PerformanceStats -> true
        DebugOverlays -> true
    }
}

/**
 * Which panes of the open [session] are open. Tune's flag is the session's, the others are gallery-wide in [frameStats].
 * Where the panes are sheets, opening one [closesOthers].
 */
@Stable
internal class OpenPanes(private val session: GallerySession, private val frameStats: GalleryFrameStats, private val closesOthers: Boolean) {
    val available: List<GalleryPane> = GalleryPane.entries.filter { it.isAvailableFor(session.sample) }

    val open: List<GalleryPane> get() = available.filter(::isOpen)

    /** True for a sample that morphs, the only kind with comet overlays. */
    val showsComets: Boolean get() = session.sample.runsMorphs

    fun isOpen(pane: GalleryPane): Boolean = pane in available &&
        when (pane) {
            GalleryPane.Tune -> session.isTuning
            GalleryPane.PerformanceStats -> frameStats.isPerformanceStatsOpen
            GalleryPane.DebugOverlays -> frameStats.isDebugOverlaysOpen
        }

    fun setOpen(pane: GalleryPane, isOpen: Boolean) {
        when (pane) {
            GalleryPane.Tune -> session.isTuning = isOpen
            GalleryPane.PerformanceStats -> frameStats.isPerformanceStatsOpen = isOpen
            GalleryPane.DebugOverlays -> frameStats.isDebugOverlaysOpen = isOpen
        }
    }

    /** Opens or closes [pane]; opening it first closes the others if the panes [closesOthers]. */
    fun toggle(pane: GalleryPane) {
        val opens = !isOpen(pane)
        if (opens && closesOthers) closeAll()
        setOpen(pane, opens)
    }

    fun closeAll() = GalleryPane.entries.forEach { setOpen(it, false) }

    fun keepFirstOpen() = open.drop(1).forEach { setOpen(it, false) }
}

@Composable
internal fun rememberOpenPanes(session: GallerySession, frameStats: GalleryFrameStats, closesOthers: Boolean = false): OpenPanes =
    remember(session, frameStats, closesOthers) { OpenPanes(session, frameStats, closesOthers) }

/** What a pane's button or menu item tells a screen reader: open or closed, and whether the debug overlays stay on. */
internal fun paneStateDescription(isOpen: Boolean, overlaysOn: Boolean = false): String = when {
    isOpen -> "Open"
    overlaysOn -> "Closed, overlays on"
    else -> "Closed"
}
