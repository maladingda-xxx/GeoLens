package com.example.geolens.data.discovery

import androidx.room.withTransaction
import com.example.geolens.data.db.DiscoveryRecord
import com.example.geolens.data.db.DiscoveryTurnRecord
import com.example.geolens.data.db.DiscoveryWithTurns
import com.example.geolens.data.db.GeoLensDatabase
import com.example.geolens.data.db.PendingMediaDeleteRecord
import com.example.geolens.data.media.ArchiveMediaStore
import com.example.geolens.domain.Failure
import com.example.geolens.domain.Outcome
import com.example.geolens.domain.RecordId
import com.example.geolens.domain.RunMode
import com.example.geolens.domain.Source
import com.example.geolens.domain.UtcClock
import com.example.geolens.domain.UtcMillis
import com.example.geolens.domain.discovery.Discovery
import com.example.geolens.domain.discovery.DiscoveryLocation
import com.example.geolens.domain.discovery.LocationKind
import com.example.geolens.domain.observation.ObservationCategory
import com.example.geolens.domain.observation.ObservationSession
import com.example.geolens.domain.observation.QuestionTurn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

enum class DiscoveryFilter { ALL, FAVORITES }
data class ArchiveResult(val discovery: Discovery, val mediaCreated: Boolean)

class DiscoveryRepository(
    private val database: GeoLensDatabase,
    private val media: ArchiveMediaStore,
    private val clock: UtcClock,
) {
    private val dao get() = database.discoveryDao()
    private val mediaMutex = Mutex()

    fun observe(category: ObservationCategory? = null, favoritesOnly: Boolean = false): Flow<List<Discovery>> {
        val flow = when {
            category != null && favoritesOnly -> dao.observeFavoriteCategory(category.name)
            category != null -> dao.observeCategory(category.name)
            favoritesOnly -> dao.observeFavorites()
            else -> dao.observeAll()
        }
        return flow.map { rows -> rows.mapNotNull(::toDiscovery).sortedByDescending(Discovery::discoveredAt) }
    }

    fun observe(id: RecordId): Flow<Discovery?> = dao.observe(id.toString()).map { it?.let(::toDiscovery) }

    suspend fun get(id: RecordId): Outcome<Discovery> = try {
        dao.find(id.toString())?.let(::toDiscovery)?.let { Outcome.Success(it) } ?: Outcome.Error(Failure.NOT_FOUND)
    } catch (_: Exception) { Outcome.Error(Failure.STORAGE) }

    suspend fun save(
        session: ObservationSession,
        draft: File,
        location: DiscoveryLocation? = null,
    ): Outcome<ArchiveResult> = mediaMutex.withLock {
        saveInternal(session, draft, location)
    }

    // Serialized with orphan cleanup: a just-archived draft must not be mistaken for an orphan
    // between its file commit and the database transaction.
    private suspend fun saveInternal(
        session: ObservationSession,
        draft: File,
        location: DiscoveryLocation?,
    ): Outcome<ArchiveResult> {
        val analysis = session.analysis ?: return Outcome.Error(Failure.INVALID_INPUT)
        if (!session.isComplete()) return Outcome.Error(Failure.INVALID_RESPONSE)
        if (location != null) validateLocation(location)?.let { return Outcome.Error(it) }
        val existing = try { dao.find(session.id.toString()) } catch (_: Exception) { return Outcome.Error(Failure.STORAGE) }
        val mediaResult = media.archive(draft, session.id)
        val mediaId = when (mediaResult) {
            is Outcome.Error -> return mediaResult
            is Outcome.Success -> mediaResult.value
        }
        val created = existing == null
        val now = clock.now()
        val record = DiscoveryRecord(
            id = session.id.toString(), mediaId = mediaId, category = analysis.category.name, mode = session.mode.name,
            favorite = existing?.discovery?.favorite ?: false,
            discoveredAt = existing?.discovery?.discoveredAt ?: now, updatedAt = now,
            analysisSnapshot = SnapshotCodec.encodeAnalysis(analysis),
            evolutionSnapshot = session.evolution?.let(SnapshotCodec::encodeEvolution),
            locationLatitude = location?.latitude, locationLongitude = location?.longitude,
            locationAccuracyMeters = location?.accuracyMeters, locationRecordedAt = location?.recordedAt,
            locationKind = location?.kind?.name,
        )
        val turns = session.turns.mapIndexed { index, turn ->
            DiscoveryTurnRecord(session.id.toString(), index, turn.question, turn.answer, turn.uncertainty)
        }
        try {
            database.withTransaction {
                if (created) dao.insert(record) else dao.update(record)
                dao.deleteTurns(record.id)
                if (turns.isNotEmpty()) dao.insertTurns(turns)
            }
        } catch (_: Exception) {
            if (created) media.delete(mediaId)
            return Outcome.Error(Failure.STORAGE)
        }
        return Outcome.Success(ArchiveResult(Discovery(
            session.id, mediaId, analysis.category, session.mode, record.favorite, record.discoveredAt, now,
            analysis, session.turns, session.evolution, location,
        ), mediaCreated = created))
    }

    internal suspend fun insertMissing(rows: List<Pair<Discovery, File>>): Int = mediaMutex.withLock {
        val created = mutableListOf<String>()
        try {
            val pending = dao.pendingMedia().toSet()
            val missing = rows.filter { dao.find(it.first.id.toString()) == null }
            for ((row, file) in missing) {
                check(row.mediaId !in pending && media.open(row.mediaId) == null)
                check(media.archive(file, row.id) is Outcome.Success)
                created += row.mediaId
            }
            database.withTransaction {
                for ((row, _) in missing) {
                    val id = row.id.toString()
                    dao.insert(DiscoveryRecord(id, id, row.category.name, row.mode.name, row.favorite,
                        row.discoveredAt, clock.now(), SnapshotCodec.encodeAnalysis(row.analysis),
                        row.evolution?.let(SnapshotCodec::encodeEvolution)))
                    if (row.turns.isNotEmpty()) dao.insertTurns(row.turns.map {
                        DiscoveryTurnRecord(id, it.ordinal, it.question, it.answer, it.uncertainty)
                    })
                }
            }
            missing.size
        } catch (error: Exception) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                for (id in created) if (dao.find(id) == null) media.delete(id)
            }
            throw error
        }
    }

    suspend fun setFavorite(id: RecordId, favorite: Boolean): Outcome<Unit> = try {
        dao.setFavorite(id.toString(), favorite); Outcome.Success(Unit)
    } catch (_: Exception) { Outcome.Error(Failure.STORAGE) }

    suspend fun delete(id: RecordId): Outcome<Unit> {
        val row = try { dao.find(id.toString()) } catch (_: Exception) { return Outcome.Error(Failure.STORAGE) }
            ?: return Outcome.Error(Failure.NOT_FOUND)
        try {
            database.withTransaction {
                dao.queueMediaDelete(PendingMediaDeleteRecord(row.discovery.mediaId))
                dao.delete(id.toString())
            }
        } catch (_: Exception) { return Outcome.Error(Failure.STORAGE) }
        // The database removal is the user-visible deletion. A failed file unlink stays queued;
        // the repository never reports a database failure that did not happen.
        if (media.delete(row.discovery.mediaId) is Outcome.Success) {
            try { dao.clearPendingMedia(row.discovery.mediaId) } catch (_: Exception) { cleanupPending = true }
        } else cleanupPending = true
        return Outcome.Success(Unit)
    }

    @Volatile
    var cleanupPending: Boolean = false
        private set

    suspend fun retryMediaCleanup(): Outcome<Unit> {
        val pending = try { dao.pendingMedia() } catch (_: Exception) { return Outcome.Error(Failure.STORAGE) }
        var failed = false
        for (id in pending) {
            if (media.delete(id) is Outcome.Success) {
                try { dao.clearPendingMedia(id) } catch (_: Exception) { failed = true }
            } else failed = true
        }
        cleanupPending = failed
        return if (failed) Outcome.Error(Failure.STORAGE) else Outcome.Success(Unit)
    }

    suspend fun mediaFile(id: String): File? = media.open(id)

    /** Reclaims media written before a failed database transaction; referenced and user files are excluded. */
    suspend fun cleanupOrphans(): Outcome<Unit> = mediaMutex.withLock {
        val referenced = try { dao.referencedMedia().toSet() } catch (_: Exception) { return@withLock Outcome.Error(Failure.STORAGE) }
        val orphans = media.orphanIds(referenced)
        var failed = false
        for (id in orphans) if (media.delete(id) is Outcome.Error) failed = true
        if (failed) Outcome.Error(Failure.STORAGE) else Outcome.Success(Unit)
    }

    private fun toDiscovery(row: DiscoveryWithTurns): Discovery? {
      return try {
        val record = row.discovery
        val analysis = SnapshotCodec.decodeAnalysis(record.analysisSnapshot) ?: return null
        val mode = RunMode.valueOf(record.mode)
        val expected = mode.source
        if (analysis.source != expected || analysis.category.name != record.category) return null
        val evolution = record.evolutionSnapshot?.let { snapshot ->
            SnapshotCodec.decodeEvolution(snapshot) ?: return null
        }
        if (evolution != null && evolution.source != expected) return null
        val turns = row.turns.sortedBy { it.ordinal }.mapIndexed { index, turn ->
            val parsed = QuestionTurn(index, turn.question, turn.answer, turn.uncertainty, expected)
            if (parsed.validate(expected) != null) return null
            parsed
        }
        val location = if (record.locationLatitude != null) DiscoveryLocation(
            record.locationLatitude!!, record.locationLongitude!!, record.locationAccuracyMeters!!,
            record.locationRecordedAt!!, LocationKind.valueOf(record.locationKind!!),
        ) else null
        Discovery(record.let { com.example.geolens.domain.parseId(it.id) ?: return null }, record.mediaId,
            analysis.category, mode, record.favorite, record.discoveredAt, record.updatedAt, analysis, turns, evolution, location)
      } catch (_: Exception) { null }
    }

    private fun validateLocation(location: DiscoveryLocation): Failure? = when {
        location.kind == LocationKind.DEMO -> null
        location.accuracyMeters.isNaN() || location.accuracyMeters < 0f -> Failure.INVALID_INPUT
        location.recordedAt <= 0L -> Failure.INVALID_INPUT
        location.kind == LocationKind.REAL_APPROXIMATE && location.accuracyMeters <= 0f -> Failure.INVALID_INPUT
        else -> null
    }
}
