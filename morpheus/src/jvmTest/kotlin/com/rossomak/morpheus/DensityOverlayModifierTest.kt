@file:OptIn(ExperimentalMorpheusGraphApi::class, ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)

package com.rossomak.morpheus

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** Draws through the diagnostics modifier itself, where the argument and the stats switch are merged. */
class DensityOverlayModifierTest {

    /** The graph's clock follows the lifecycle on the main dispatcher, which a plain JVM test lacks. */
    @BeforeTest
    fun setMainDispatcher() = Dispatchers.setMain(StandardTestDispatcher())

    @AfterTest
    fun resetMainDispatcher() = Dispatchers.resetMain()

    @Test
    fun `the argument and the stats switch each turn the same tint on`() {
        val plain = render(showDensity = false, stats = null)
        val byArgument = render(showDensity = true, stats = null)
        val byStats = render(showDensity = false, stats = MorpheusGraphFrameStats().apply { showDensity = true })

        byArgument shouldNotBe plain
        byStats shouldBe byArgument
    }

    /** The pixels of one still frame at the start of the graph's clock. */
    private fun render(showDensity: Boolean, stats: MorpheusGraphFrameStats?): List<Int> {
        var pixels = emptyList<Int>()
        runSkikoComposeUiTest(size = Size(SIZE, SIZE), density = Density(1f)) {
            mainClock.autoAdvance = false
            setContent {
                Box(
                    Modifier.fillMaxSize().background(Color.Black).morpheusGraphBackground(
                        morph = GalleryLoop.still(heroPills),
                        fill = GalleryLoop.FILL,
                        stats = stats,
                        showDensity = showDensity,
                    ),
                )
            }
            val pixelMap = onRoot().captureToImage().toPixelMap()
            pixels = pixelMap.buffer.toList()
        }
        return pixels
    }

    private companion object {
        const val SIZE = 200f
    }
}
