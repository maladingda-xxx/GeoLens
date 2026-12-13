package com.example.geolens.domain.track

import com.example.geolens.domain.RecordId
import com.example.geolens.domain.UtcMillis
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

enum class TrackStatus { RECORDING, PAUSED, STOPPED, INTERRUPTED }
data class TrackPoint(
    val latitude: Double, val longitude: Double, val recordedAt: UtcMillis,
    val elapsedNanos: Long, val accuracyMeters: Float,
) {
    init { require(latitude in -90.0..90.0 && longitude in -180.0..180.0 && elapsedNanos >= 0 && recordedAt > 0 && accuracyMeters.isFinite()) }
}
data class TrackSegment(val number: Int, val points: List<TrackPoint>)
data class Track(val id: RecordId, val name: String, val status: TrackStatus, val startedAt: UtcMillis, val endedAt: UtcMillis?, val segments: List<TrackSegment>) {
    val validSegments: List<TrackSegment> get() = segments.filter { segment -> segment.points.distinctBy { it.latitude to it.longitude }.size >= 2 }
    val hasValidRoute: Boolean get() = validSegments.isNotEmpty()
}

fun acceptsPoint(points: List<TrackPoint>, candidate: TrackPoint, nowElapsedNanos: Long, maxAgeNanos: Long = 20_000_000_000L, maxAccuracyMeters: Float = 50f): Boolean {
    if (candidate.accuracyMeters > maxAccuracyMeters || candidate.accuracyMeters < 0f) return false
    if (nowElapsedNanos - candidate.elapsedNanos !in 0..maxAgeNanos) return false
    return points.lastOrNull()?.let { previous ->
        candidate.elapsedNanos > previous.elapsedNanos &&
            (candidate.latitude != previous.latitude || candidate.longitude != previous.longitude)
    } ?: true
}

data class LocalPoint(val eastMeters: Double, val northMeters: Double)
fun Collection<Pair<Double, Double>>.toLocalMeters(originLat: Double, originLon: Double): List<LocalPoint> {
    val r = 6_371_008.8
    val lat0 = Math.toRadians(originLat)
    return map { (lat, lon) ->
        val dLat = Math.toRadians(lat - originLat)
        val dLon = Math.toRadians(((lon - originLon + 540.0) % 360.0) - 180.0)
        LocalPoint(dLon * cos(lat0) * r, dLat * r)
    }
}
