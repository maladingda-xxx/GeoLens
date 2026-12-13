package com.example.geolens.domain.discovery

import com.example.geolens.domain.RecordId
import com.example.geolens.domain.RunMode
import com.example.geolens.domain.Source
import com.example.geolens.domain.UtcMillis
import com.example.geolens.domain.evolution.Evolution
import com.example.geolens.domain.observation.Analysis
import com.example.geolens.domain.observation.ObservationCategory
import com.example.geolens.domain.observation.QuestionTurn

enum class LocationKind { REAL_PRECISE, REAL_APPROXIMATE, DEMO }
data class DiscoveryLocation(
    val latitude: Double, val longitude: Double, val accuracyMeters: Float,
    val recordedAt: UtcMillis, val kind: LocationKind,
) {
    init { require(latitude in -90.0..90.0 && longitude in -180.0..180.0 && accuracyMeters.isFinite() && accuracyMeters >= 0) }
}

data class Discovery(
    val id: RecordId,
    val mediaId: String,
    val category: ObservationCategory,
    val mode: RunMode,
    val favorite: Boolean,
    val discoveredAt: UtcMillis,
    val updatedAt: UtcMillis,
    val analysis: Analysis,
    val turns: List<QuestionTurn>,
    val evolution: Evolution?,
    val location: DiscoveryLocation?,
) {
    val source: Source get() = if (mode == RunMode.DEMO) Source.MOCK else Source.ONLINE
}
