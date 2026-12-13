package com.example.geolens.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface MissionDao {
    @Query("SELECT * FROM missions ORDER BY acceptedAt DESC") fun observeMissions(): Flow<List<MissionRecord>>
    @Query("SELECT * FROM missions WHERE id = :id") suspend fun find(id: String): MissionRecord?
    @Query("UPDATE missions SET acceptedAt = :acceptedAt WHERE id = :id") suspend fun accept(id: String, acceptedAt: Long)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertMission(record: MissionRecord)
    @Query("SELECT * FROM mission_evidence") fun observeEvidence(): Flow<List<MissionEvidenceRecord>>
    @Query("SELECT * FROM mission_evidence WHERE missionId = :missionId") suspend fun evidence(missionId: String): MissionEvidenceRecord?
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertEvidence(record: MissionEvidenceRecord): Long
    @Query("DELETE FROM mission_evidence WHERE missionId = :missionId") suspend fun deleteEvidence(missionId: String)
    @Query("DELETE FROM missions WHERE id = :id") suspend fun deleteMission(id: String)
}
