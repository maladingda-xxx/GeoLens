package com.example.geolens.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

// Record IDs are canonical UUID strings except for catalog keys and the relative media ID.
// Wall-clock timestamps are UTC epoch milliseconds; elapsedNanos is monotonic sampling time.

/**
 * The repository validates category and mode (DEMO, LOCAL or ONLINE), and keeps them consistent with
 * the analysis snapshot, whose source is MOCK, LOCAL or ONLINE. Each snapshot is a local JSON object
 * with its own schemaVersion; evolutionSnapshot is null until there is a complete evolution.
 *
 * The location fields must be either all null or all present. The repository checks consent,
 * coordinate ranges and finite non-negative accuracy, and distinguishes locationKind values
 * REAL_PRECISE, REAL_APPROXIMATE and DEMO so sample coordinates are never treated as real fixes.
 */
@Entity(
    tableName = "discoveries",
    indices = [
        Index(value = ["discoveredAt"]),
        Index(value = ["category", "discoveredAt"]),
        Index(value = ["favorite", "discoveredAt"]),
        Index(value = ["mediaId"], unique = true),
    ],
)
data class DiscoveryRecord(
    @PrimaryKey val id: String,
    val mediaId: String,
    val category: String,
    val mode: String,
    val favorite: Boolean,
    val discoveredAt: Long,
    val updatedAt: Long,
    val analysisSnapshot: String,
    val evolutionSnapshot: String? = null,
    val locationLatitude: Double? = null,
    val locationLongitude: Double? = null,
    val locationAccuracyMeters: Float? = null,
    val locationRecordedAt: Long? = null,
    val locationKind: String? = null,
)

// The PK also indexes the discoveryId FK. The repository writes only completed turns in order,
// with non-negative ordinals and the parent's source, in the same transaction as the discovery.
@Entity(
    tableName = "discovery_turns",
    primaryKeys = ["discoveryId", "ordinal"],
    foreignKeys = [
        ForeignKey(
            entity = DiscoveryRecord::class,
            parentColumns = ["id"],
            childColumns = ["discoveryId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class DiscoveryTurnRecord(
    val discoveryId: String,
    val ordinal: Int,
    val question: String,
    val answer: String,
    val uncertainty: String,
)

// Acceptance is derived from acceptedAt and completion from valid evidence, not stored flags.
@Entity(tableName = "missions")
data class MissionRecord(
    @PrimaryKey val id: String,
    val templateId: String,
    val source: String,
    val reasonCode: String,
    val evidencePolicy: String,
    val category: String? = null,
    val acceptedAt: Long? = null,
)

// missionId as PK limits evidence to one discovery per mission. The repository checks acceptance,
// template, category and source eligibility before linking an existing discovery.
@Entity(
    tableName = "mission_evidence",
    indices = [Index(value = ["discoveryId"])],
    foreignKeys = [
        ForeignKey(
            entity = MissionRecord::class,
            parentColumns = ["id"],
            childColumns = ["missionId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = DiscoveryRecord::class,
            parentColumns = ["id"],
            childColumns = ["discoveryId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class MissionEvidenceRecord(
    @PrimaryKey val missionId: String,
    val discoveryId: String,
)

// The repository applies valid status/time transitions and preserves only valid committed routes
// on recovery. endedAt is null until the track ends.
@Entity(
    tableName = "tracks",
    indices = [Index(value = ["startedAt"])],
)
data class TrackRecord(
    @PrimaryKey val id: String,
    val name: String,
    val status: String,
    val startedAt: Long,
    val endedAt: Long? = null,
)

// The PK also indexes the trackId FK. The repository validates coordinates, accuracy and
// non-negative segment/sequence values, rejects stale or out-of-order samples, and requires
// at least two distinct valid points in a segment before presenting a saved route.
@Entity(
    tableName = "track_points",
    primaryKeys = ["trackId", "segmentNo", "sequence"],
    foreignKeys = [
        ForeignKey(
            entity = TrackRecord::class,
            parentColumns = ["id"],
            childColumns = ["trackId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class TrackPointRecord(
    val trackId: String,
    val segmentNo: Int,
    val sequence: Int,
    val latitude: Double,
    val longitude: Double,
    val recordedAt: Long,
    val elapsedNanos: Long,
    val accuracyMeters: Float,
)

// No FK: enqueue the private relative media ID in the deletion transaction so it survives
// removal of its discovery. The repository clears the row only when the file is gone.
@Entity(tableName = "pending_media_deletes")
data class PendingMediaDeleteRecord(
    @PrimaryKey val mediaId: String,
)
