@file:OptIn(ExperimentalMorpheusGraphApi::class)

package com.rossomak.morpheus.samples.gallery

import com.rossomak.morpheus.ExperimentalMorpheusGraphApi
import com.rossomak.morpheus.MorpheusGraphFrameStats
import com.rossomak.morpheus.MorpheusGraphSpec
import com.rossomak.morpheus.samples.Sample
import com.rossomak.morpheus.samples.SampleSection
import com.rossomak.morpheus.samples.TunableSpec
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlinx.coroutines.runBlocking

/** A sample whose spec exists only once its preparation has loaded it, as one holding a mask does. */
class GallerySessionTest {

    private val loadedSpec = MorpheusGraphSpec(seed = 1, layers = emptyList())
    private var loaded: MorpheusGraphSpec? = null
    private var loadFails = false

    private val session = GallerySession(
        Sample(
            id = "deferred",
            title = "Deferred",
            summary = "",
            description = "",
            section = SampleSection.Shapes,
            specs = listOf(TunableSpec(SPEC) { checkNotNull(loaded) }),
            prepare = {
                check(!loadFails) { "no image" }
                loaded = loadedSpec
            },
            content = {},
        ),
        MorpheusGraphFrameStats(),
    )

    @Test
    fun `before preparation there is no spec, nothing is tuned and reset does nothing`() {
        session.selectedSpec shouldBe null
        session.currentSpecs shouldBe emptyList()
        session.isTuned shouldBe false

        session.resetSpecs()

        session.currentSpecs shouldBe emptyList()
    }

    @Test
    fun `preparation fills the specs, which tune and reset`() {
        runBlocking { session.prepare() }
        session.currentSpecs shouldBe listOf(loadedSpec)

        session.tune(loadedSpec.copy(seed = 2))
        session.isTuned shouldBe true
        session.resetSpecs()

        session.selectedSpec shouldBe loadedSpec
        session.isTuned shouldBe false
    }

    @Test
    fun `preparing again keeps a tuned spec`() {
        runBlocking { session.prepare() }
        session.tune(loadedSpec.copy(seed = 2))

        runBlocking { session.prepare() }

        session.selectedSpec shouldBe loadedSpec.copy(seed = 2)
    }

    @Test
    fun `a failed preparation shows its message and leaves no spec`() {
        loadFails = true

        runBlocking { session.prepare() }

        session.preparation shouldBe Preparation.Failed("no image")
        session.currentSpecs shouldBe emptyList()
        session.isTuned shouldBe false
    }

    private companion object {
        const val SPEC = "Spec"
    }
}
