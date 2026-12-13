package com.example.geolens.data.track

import androidx.room.withTransaction
import com.example.geolens.data.db.GeoLensDatabase
import com.example.geolens.data.db.TrackPointRecord
import com.example.geolens.data.db.TrackRecord
import com.example.geolens.domain.Failure
import com.example.geolens.domain.Outcome
import com.example.geolens.domain.RecordId
import com.example.geolens.domain.UtcClock
import com.example.geolens.domain.newId
import com.example.geolens.domain.parseId
import com.example.geolens.domain.track.Track
import com.example.geolens.domain.track.TrackPoint
import com.example.geolens.domain.track.TrackSegment
import com.example.geolens.domain.track.TrackStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class TrackRepository(private val database: GeoLensDatabase, private val clock: UtcClock) {
    private val dao get() = database.trackDao()
    fun observe(): Flow<List<Track>> = dao.observeTracks().map { rows ->
        rows.mapNotNull { record -> toDomain(record, dao.points(record.id)) }
    }
    suspend fun points(id: RecordId): Outcome<List<TrackPoint>> = try {
        Outcome.Success(dao.points(id.toString()).map { TrackPoint(it.latitude, it.longitude, it.recordedAt, it.elapsedNanos, it.accuracyMeters) })
    } catch (_: Exception) { Outcome.Error(Failure.STORAGE) }
    suspend fun begin(): Outcome<RecordId> = try {
        val id = newId()
        dao.insertTrack(TrackRecord(id.toString(), "野外记录 ${clock.now()}", TrackStatus.RECORDING.name, clock.now()))
        Outcome.Success(id)
    } catch (_: Exception) { Outcome.Error(Failure.STORAGE) }
    suspend fun append(id: RecordId, segmentNo: Int, sequence: Int, point: TrackPoint): Outcome<Unit> = try {
        dao.insertPoint(TrackPointRecord(id.toString(), segmentNo, sequence, point.latitude, point.longitude, point.recordedAt, point.elapsedNanos, point.accuracyMeters))
        Outcome.Success(Unit)
    } catch (_: Exception) { Outcome.Error(Failure.STORAGE) }
    suspend fun setStatus(id: RecordId, status: TrackStatus, endedAt: Long? = null): Outcome<Unit> = try {
        dao.updateStatus(id.toString(), status.name, endedAt); Outcome.Success(Unit)
    } catch (_: Exception) { Outcome.Error(Failure.STORAGE) }
    suspend fun delete(id: RecordId): Outcome<Unit> = try {
        database.withTransaction { dao.deletePoints(id.toString()); dao.deleteTrack(id.toString()) }; Outcome.Success(Unit)
    } catch (_: Exception) { Outcome.Error(Failure.STORAGE) }
    suspend fun get(id: RecordId): Outcome<Track> = try {
        val record = dao.find(id.toString()) ?: return Outcome.Error(Failure.NOT_FOUND)
        val track = toDomain(record, dao.points(id.toString())) ?: return Outcome.Error(Failure.INVALID_RESPONSE)
        Outcome.Success(track)
    } catch (_: Exception) { Outcome.Error(Failure.STORAGE) }

    private fun toDomain(record: TrackRecord, rows: List<TrackPointRecord>? = null): Track? = try {
        val id = parseId(record.id) ?: return null
        val points = rows.orEmpty().groupBy { it.segmentNo }.map { (no, list) ->
            TrackSegment(no, list.sortedBy(TrackPointRecord::sequence).map {
                TrackPoint(it.latitude, it.longitude, it.recordedAt, it.elapsedNanos, it.accuracyMeters)
            })
        }
        Track(id, record.name, TrackStatus.valueOf(record.status), record.startedAt, record.endedAt, points)
    } catch (_: Exception) { null }
}
