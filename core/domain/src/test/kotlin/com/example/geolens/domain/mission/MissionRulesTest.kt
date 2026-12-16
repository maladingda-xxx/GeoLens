package com.example.geolens.domain.mission

import com.example.geolens.domain.RunMode
import com.example.geolens.domain.Source
import com.example.geolens.domain.discovery.Discovery
import com.example.geolens.domain.newId
import com.example.geolens.domain.observation.Analysis
import com.example.geolens.domain.observation.Candidate
import com.example.geolens.domain.observation.ObservationCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MissionRulesTest {
    private val template = MissionTemplate("rock-1", ObservationCategory.ROCK, "观察岩石", "提交一条岩石观察", "远离陡坡")
    private val mission = Mission(newId(), template, MissionOrigin.LOCAL, "因兴趣", ReasonCode.INTEREST, EvidencePolicy.REAL_OBSERVATION, acceptedAt = 10)
    private fun discovery(source: Source, category: ObservationCategory = ObservationCategory.ROCK) = Discovery(
        newId(), "media", category, RunMode.entries.single { it.source == source }, false, 1, 1,
        Analysis(category, "title", listOf("clue"), listOf(Candidate("x", "y")), "uncertain", "next", false, source),
        emptyList(), null, null,
    )

    @Test fun onlyAcceptedMatchingRealEvidenceQualifiesForRealAchievement() {
        assertTrue(mission.evidenceAccepts(discovery(Source.ONLINE)))
        assertTrue(progressOf(mission, discovery(Source.LOCAL)).realAchievementEligible)
        assertFalse(mission.evidenceAccepts(discovery(Source.MOCK).copy(mode = RunMode.LOCAL)))
        assertFalse(mission.evidenceAccepts(discovery(Source.MOCK)))
        assertFalse(mission.evidenceAccepts(discovery(Source.ONLINE, ObservationCategory.PLANT)))
        assertFalse(mission.copy(acceptedAt = null).evidenceAccepts(discovery(Source.ONLINE)))
        val demoPolicy = mission.copy(evidencePolicy = EvidencePolicy.DEMO_ALLOWED)
        assertTrue(demoPolicy.evidenceAccepts(discovery(Source.MOCK)))
        assertFalse(progressOf(demoPolicy, discovery(Source.MOCK)).realAchievementEligible)
    }

    @Test fun missingDeletedEvidenceIsNotCompletedAndCannotCount() {
        val incomplete = progressOf(mission, null)
        assertFalse(incomplete.completed)
        assertFalse(incomplete.realAchievementEligible)
        assertEquals(0, achievements(listOf(incomplete)).first().completedRealMissions)
    }

    @Test fun achievementsAgainCountDistinctRealCompletedMissionsNotClicks() {
        val real = progressOf(mission, discovery(Source.ONLINE))
        assertEquals(1, achievements(listOf(real)).first().completedRealMissions)
        assertEquals(1, achievements(listOf(real, real)).first().completedRealMissions)
    }
}
