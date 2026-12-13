package com.example.geolens.data.db

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DiscoveryDao {
    @Transaction @Query("SELECT * FROM discoveries ORDER BY discoveredAt DESC")
    fun observeAll(): Flow<List<DiscoveryWithTurns>>
    @Transaction @Query("SELECT * FROM discoveries WHERE category = :category ORDER BY discoveredAt DESC")
    fun observeCategory(category: String): Flow<List<DiscoveryWithTurns>>
    @Transaction @Query("SELECT * FROM discoveries WHERE favorite = 1 ORDER BY discoveredAt DESC")
    fun observeFavorites(): Flow<List<DiscoveryWithTurns>>
    @Transaction @Query("SELECT * FROM discoveries WHERE favorite = 1 AND category = :category ORDER BY discoveredAt DESC")
    fun observeFavoriteCategory(category: String): Flow<List<DiscoveryWithTurns>>
    @Transaction @Query("SELECT * FROM discoveries WHERE id = :id")
    fun observe(id: String): Flow<DiscoveryWithTurns?>
    @Transaction @Query("SELECT * FROM discoveries WHERE id = :id")
    suspend fun find(id: String): DiscoveryWithTurns?
    @Insert suspend fun insert(record: DiscoveryRecord)
    @Update suspend fun update(record: DiscoveryRecord)
    @Query("DELETE FROM discovery_turns WHERE discoveryId = :id") suspend fun deleteTurns(id: String)
    @Insert suspend fun insertTurns(records: List<DiscoveryTurnRecord>)
    @Query("UPDATE discoveries SET favorite = :favorite WHERE id = :id") suspend fun setFavorite(id: String, favorite: Boolean)
    @Query("DELETE FROM discoveries WHERE id = :id") suspend fun delete(id: String)
    @Query("SELECT mediaId FROM discoveries") suspend fun referencedMedia(): List<String>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun queueMediaDelete(record: PendingMediaDeleteRecord)
    @Query("SELECT mediaId FROM pending_media_deletes") suspend fun pendingMedia(): List<String>
    @Query("DELETE FROM pending_media_deletes WHERE mediaId = :id") suspend fun clearPendingMedia(id: String)
}

data class DiscoveryWithTurns(
    @Embedded val discovery: DiscoveryRecord,
    @Relation(parentColumn = "id", entityColumn = "discoveryId")
    val turns: List<DiscoveryTurnRecord>,
)
