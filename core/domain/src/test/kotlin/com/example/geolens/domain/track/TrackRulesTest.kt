package com.example.geolens.domain.track

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackRulesTest {
    private fun point(lat: Double, lon: Double, now: Long, accuracy: Float = 10f) = TrackPoint(lat, lon, 1_700_000_000_000 + now, now, accuracy)

    @Test fun rangesAreFiniteAndCoordinatesBounded() {
        assertTrue(runCatching { TrackPoint(91.0, 0.0, 1_700_000_000_000, 1, 5f) }.isFailure)
        assertTrue(runCatching { TrackPoint(0.0, Double.NaN, 1_700_000_000_000, 1, 5f) }.isFailure)
    }

    @Test fun oldRepeatedReverseAndLowAccuracyPointsAreRejected() {
        val accepted = mutableListOf(point(30.0, 120.0, 1_000))
        assertFalse(acceptsPoint(accepted, point(30.1, 120.1, 1_000), 60_000_000_000))
        assertFalse(acceptsPoint(accepted, point(30.0, 120.0, 2_000), 2_000))
        assertFalse(acceptsPoint(accepted, point(30.2, 120.2, 500), 2_000))
        assertFalse(acceptsPoint(accepted, point(30.2, 120.2, 2_000, 80f), 2_000))
        assertTrue(acceptsPoint(accepted, point(30.2, 120.2, 2_000), 2_000))
    }

    @Test fun routeRequiresTwoDistinctPointsInAtLeastOneSegment() {
        val onePoint = Track(com.example.geolens.domain.newId(), "hike", TrackStatus.RECORDING, 1, null,
            listOf(TrackSegment(0, listOf(point(30.0, 120.0, 1_000)))))
        assertFalse(onePoint.hasValidRoute)
        val valid = onePoint.copy(segments = listOf(TrackSegment(0, listOf(point(30.0, 120.0, 1_000), point(30.001, 120.0, 2_000)))))
        assertTrue(valid.hasValidRoute)
    }

    @Test fun projectionWrapsLongitudeAndKeepsEastNorthDistinct() {
        val projected = listOf(0.0 to 179.9, 0.0 to -179.9).toLocalMeters(0.0, 179.95)
        assertTrue(projected[0].eastMeters < 0)
        assertTrue(projected[1].eastMeters > 0)
        assertTrue(kotlin.math.abs(projected[0].northMeters) < 0.001)
    }
}
