package com.example.geolens.domain

import java.util.UUID

typealias RecordId = UUID
typealias UtcMillis = Long

fun newId(): RecordId = UUID.randomUUID()
fun parseId(input: String): RecordId? = try {
    UUID.fromString(input).takeIf { it.toString().equals(input, ignoreCase = true) }
} catch (_: IllegalArgumentException) {
    null
}

fun interface UtcClock {
    fun now(): UtcMillis

    companion object {
        val System = UtcClock { java.lang.System.currentTimeMillis() }
    }
}

enum class Source { MOCK, ONLINE, LOCAL }
enum class RunMode(val source: Source) { DEMO(Source.MOCK), ONLINE(Source.ONLINE), LOCAL(Source.LOCAL) }

enum class Failure {
    CANCELLED, DENIED, LOCATION_DISABLED, LOCATION_UNAVAILABLE, TIMEOUT,
    INVALID_IMAGE, IMAGE_TOO_LARGE, STORAGE, CAMERA_UNAVAILABLE, NOT_FOUND, INVALID_INPUT, BUSY,
    NOT_CONFIGURED, CONSENT_REQUIRED, AUTHORIZATION, RATE_LIMITED,
    LOCAL_MODEL, INSUFFICIENT_EVIDENCE, INVALID_RESPONSE, NETWORK,
}

sealed interface Outcome<out T> {
    data class Success<T>(val value: T) : Outcome<T>
    data class Error(val reason: Failure) : Outcome<Nothing>
}

// Cancellation of a coroutine remains cancellation; only a user-visible stop is a state.
data class RequestStamp(val sessionId: RecordId, val generation: Long, val requestId: RecordId = newId()) {
    init { require(generation >= 0) }
}

class RequestGeneration {
    var current: Long = 0L
        private set

    fun invalidate() { current = Math.incrementExact(current) }
    fun stamp(sessionId: RecordId): RequestStamp = RequestStamp(sessionId, current)
    fun accepts(expected: RequestStamp?, incoming: RequestStamp): Boolean =
        incoming == expected && incoming.generation == current
}

data class Coordinates(val latitude: Double, val longitude: Double) {
    init {
        require(latitude in -90.0..90.0 && longitude in -180.0..180.0)
    }
}

data class LocationFix(
    val coordinates: Coordinates,
    val accuracyMeters: Float,
    val recordedAt: UtcMillis,
    val elapsedNanos: Long,
    val approximate: Boolean,
    val bearingDegrees: Float? = null,
) {
    init {
        require(accuracyMeters.isFinite() && accuracyMeters >= 0 && elapsedNanos >= 0)
    }
}
