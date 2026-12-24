@file:OptIn(ExperimentalMorpheusGraphApi::class)

package com.rossomak.morpheus.samples.gallery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rossomak.morpheus.ExperimentalMorpheusGraphApi
import com.rossomak.morpheus.MorpheusGraphCometDebug
import com.rossomak.morpheus.MorpheusGraphFrameStats

/** True while any overlay the pane offers is on; comet switches left on don't count where it offers none. */
internal fun MorpheusGraphFrameStats.anyOverlayOn(showsComets: Boolean): Boolean = showDensity || (showsComets && cometDebug.any)

/** Toggles the debug overlays pane through [onClick], filled while it is open or any overlay is on. */
@Composable
internal fun DebugOverlaysButton(frameStats: GalleryFrameStats, showsComets: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val isOpen = frameStats.isDebugOverlaysOpen
    val overlaysOn = frameStats.stats.anyOverlayOn(showsComets)
    PaneButton(
        icon = Icons.Filled.BugReport,
        label = GalleryPane.DebugOverlays.title,
        isActive = isOpen || overlaysOn,
        stateDescription = paneStateDescription(isOpen = isOpen, overlaysOn = overlaysOn),
        onClick = onClick,
        modifier = modifier,
    )
}

/**
 * The density chip and, when the sample [showsComets], one chip per comet overlay (see [MorpheusGraphCometDebug])
 * and a pair turning those all on or off.
 */
@Composable
internal fun DebugOverlaysPanel(stats: MorpheusGraphFrameStats, showsComets: Boolean, modifier: Modifier = Modifier) {
    val debug = stats.cometDebug
    Surface(modifier = modifier, color = MaterialTheme.colorScheme.surfaceContainerLow, shape = MaterialTheme.shapes.small) {
        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OverlayChip("Density", stats.showDensity) { stats.showDensity = it }
                if (showsComets) {
                    OverlayChip("Pieces", debug.pieces) { stats.cometDebug = debug.copy(pieces = it) }
                    OverlayChip("Centroids", debug.centroids) { stats.cometDebug = debug.copy(centroids = it) }
                    OverlayChip("Heads", debug.heads) { stats.cometDebug = debug.copy(heads = it) }
                    OverlayChip("Head targets", debug.targets) { stats.cometDebug = debug.copy(targets = it) }
                    OverlayChip("Comet paths", debug.paths) { stats.cometDebug = debug.copy(paths = it) }
                    OverlayChip("End discs", debug.endDiscs) { stats.cometDebug = debug.copy(endDiscs = it) }
                    OverlayChip("Clearance", debug.clearance) { stats.cometDebug = debug.copy(clearance = it) }
                }
            }
            if (showsComets) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { stats.cometDebug = MorpheusGraphCometDebug.All }) { Text("All") }
                    TextButton(onClick = { stats.cometDebug = MorpheusGraphCometDebug.None }) { Text("None") }
                }
                Text(
                    text = "Leaving pieces: squares · arriving: dots · grey: sends nothing. Clearance: green start, red end.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun OverlayChip(label: String, selected: Boolean, onChange: (Boolean) -> Unit) {
    FilterChip(selected = selected, onClick = { onChange(!selected) }, label = { Text(label) })
}
