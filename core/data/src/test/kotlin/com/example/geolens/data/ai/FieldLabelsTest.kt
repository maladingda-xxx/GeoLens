package com.example.geolens.data.ai

import com.example.geolens.domain.Source
import com.example.geolens.domain.observation.ObservationCategory
import org.junit.Assert.*
import org.junit.Test

class FieldLabelsTest {
    @Test fun onlyClearSceneMatchesOpenASection() {
        val scores = FloatArray(46)
        for (index in 0..23) {
            scores.fill(.2f)
            scores[index] = .41f
            val (result, scene) = FieldLabels.classify(scores)
            assertEquals(Source.LOCAL, result.source)
            assertNull(result.validate())
            assertEquals(index in listOf(0, 1, 4, 16, 22, 23), result.timelineEligible)
            assertEquals(scene != null, result.timelineEligible)
        }
    }

    @Test fun evidenceIsCalculatedFromTheActualCrop() {
        val horizontal = IntArray(64) { if (it / 8 % 2 == 0) 0xffffff else 0 }
        val clues = PhotoEvidence.describe(horizontal, 8)
        assertTrue(clues.first().contains("50%"))
        assertTrue(clues.last().contains("横向边缘"))
        assertNotEquals(clues, PhotoEvidence.describe(IntArray(64) { 0x00ff00 }, 8))
    }

    @Test fun ambiguousUnknownAndLowScoresAbstain() {
        for (top in listOf(0, 24, 45)) {
            val scores = FloatArray(46)
            scores[top] = if (top == 0) .32f else .59f
            val (result, scene) = FieldLabels.classify(scores)
            assertEquals(ObservationCategory.UNKNOWN, result.category)
            assertNull(scene)
            assertNull(result.validate())
        }
        val close = FloatArray(46)
        close[0] = .4f
        close[10] = .397f
        assertTrue(FieldLabels.classify(close).first.candidates.isEmpty())
        close[10] = .39f
        assertFalse(FieldLabels.classify(close).first.timelineEligible)
    }
}
