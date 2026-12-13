package com.example.geolens.domain.evolution

import com.example.geolens.domain.Source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EvolutionValidationTest {
    private val fact = FactRef("river.erosion", "USGS", "https://example.test/river", "河流可下切岩层。", "2026.1")
    private val stage = Stage(0, "沉积", SceneCue.DEPOSITION, null, "示意沉积过程。", listOf(fact))
    private fun evolution(vararg stages: Stage) = Evolution("河谷", Source.MOCK, stages.toList())

    @Test fun requiresThreeToEightConsecutiveStages() {
        assertEquals(EvolutionError.STAGE_COUNT, evolution(stage).validate())
        assertEquals(EvolutionError.ORDER, evolution(stage, stage.copy(order = 2), stage.copy(order = 3)).validate())
        assertEquals(EvolutionError.STAGE_COUNT, evolution(*Array(9) { stage.copy(order = it) }).validate())
        assertNull(evolution(stage, stage.copy(order = 1), stage.copy(order = 2)).validate())
    }

    @Test fun agesAreUnknownOrFiniteRangesMovingTowardsPresent() {
        assertEquals(EvolutionError.AGE, evolution(stage.copy(age = AgeRange(10.0, 11.0)), stage.copy(order = 1), stage.copy(order = 2)).validate())
        assertEquals(EvolutionError.AGE, evolution(stage.copy(age = AgeRange(4601.0, 1.0)), stage.copy(order = 1), stage.copy(order = 2)).validate())
        assertEquals(EvolutionError.AGE, evolution(stage.copy(age = AgeRange(Double.NaN, 1.0)), stage.copy(order = 1), stage.copy(order = 2)).validate())
        assertEquals(EvolutionError.AGE, evolution(
            stage.copy(age = AgeRange(100.0, 80.0)),
            stage.copy(order = 1, age = AgeRange(150.0, 70.0)),
            stage.copy(order = 2),
        ).validate())
        // Uncertainty ranges can overlap; a younger old-end must not reverse towards the past.
        assertNull(evolution(
            stage.copy(age = AgeRange(100.0, 70.0)),
            stage.copy(order = 1, age = AgeRange(80.0, 50.0)),
            stage.copy(order = 2, age = AgeRange(60.0, 0.0)),
        ).validate())
        assertNull(evolution(stage, stage.copy(order = 1), stage.copy(order = 2)).validate())
    }

    @Test fun stagesNeedActualContentAndKnownLocalFacts() {
        val reviewed = ReviewedFacts("2026.1", listOf(fact))
        val empty = stage.copy(reconstruction = null, facts = emptyList())
        assertEquals(EvolutionError.EMPTY_STAGE, evolution(empty, empty.copy(order = 1), empty.copy(order = 2)).validate(reviewed))
        val unknown = stage.copy(reconstruction = null, facts = listOf(fact.copy(id = "model-made-this-up")))
        assertEquals(EvolutionError.UNKNOWN_FACT, evolution(unknown, stage.copy(order = 1), stage.copy(order = 2)).validate(reviewed))
        assertEquals(EvolutionError.CATALOG_VERSION, evolution(stage, stage.copy(order = 1), stage.copy(order = 2)).validate(reviewed.copy(version = "other")))
    }
}
