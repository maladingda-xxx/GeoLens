package com.example.geolens.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackDao {
    @Query("SELECT * FROM tracks ORDER BY startedAt DESC") fun observeTracks(): Flow<List<TrackRecord>>
    @Query("SELECT * FROM tracks WHERE id = :id") suspend fun find(id: String): TrackRecord?
    @Insert suspend fun insertTrack(record: TrackRecord)
    @Query("UPDATE tracks SET status = :status, endedAt = :endedAt WHERE id = :id") suspend fun updateStatus(id: String, status: String, endedAt: Long?)
    @Insert(onConflict = androidx.room.OnConflictStrategy.IGNORE) suspend fun insertPoint(record: TrackPointRecord): Long
    @Query("SELECT * FROM track_points WHERE trackId = :id ORDER BY segmentNo, sequence") suspend fun points(id: String): List<TrackPointRecord>
    @Query("SELECT * FROM track_points WHERE trackId = :id ORDER BY segmentNo, sequence") fun observePoints(id: String): Flow<List<TrackPointRecord>>
    @Query("DELETE FROM track_points WHERE trackId = :id") suspend fun deletePoints(id: String)
    @Query("DELETE FROM tracks WHERE id = :id") suspend fun deleteTrack(id: String)
}
