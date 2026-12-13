package com.example.geolens.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FoundationTest {
    @Test fun rejectsNonCanonicalAndMalformedIds() {
        assertNull(parseId("1-1-1-1-1"))
        assertNull(parseId("rock/photo.jpg"))
        val id = newId()
        assertEquals(id, parseId(id.toString()))
    }

    @Test fun requestMustMatchSessionGenerationAndRequestId() {
        val generations = RequestGeneration()
        val sessionId = newId()
        val original = generations.stamp(sessionId)
        assertTrue(generations.accepts(original, original))
        assertFalse(generations.accepts(original, original.copy(sessionId = newId())))
        assertFalse(generations.accepts(original, original.copy(requestId = newId())))
        generations.invalidate()
        assertFalse(generations.accepts(original, original))
        assertTrue(generations.stamp(sessionId).generation > original.generation)
    }

    @Test fun coordinatesRejectOutOfRangeAndNonFiniteValues() {
        assertTrue(runCatching { Coordinates(90.00001, 0.0) }.isFailure)
        assertTrue(runCatching { Coordinates(0.0, Double.NaN) }.isFailure)
        assertTrue(runCatching { Coordinates(0.0, Double.POSITIVE_INFINITY) }.isFailure)
        assertEquals(Coordinates(-90.0, 180.0), Coordinates(-90.0, 180.0))
    }
}
