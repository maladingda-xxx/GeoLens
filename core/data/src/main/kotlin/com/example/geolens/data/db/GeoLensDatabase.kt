package com.example.geolens.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        DiscoveryRecord::class,
        DiscoveryTurnRecord::class,
        MissionRecord::class,
        MissionEvidenceRecord::class,
        TrackRecord::class,
        TrackPointRecord::class,
        PendingMediaDeleteRecord::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class GeoLensDatabase : RoomDatabase() {
    abstract fun discoveryDao(): DiscoveryDao
    abstract fun missionDao(): MissionDao
    abstract fun trackDao(): TrackDao
    companion object {
        private const val DATABASE_NAME = "geolens-field-exploration.db"

        fun create(context: Context): GeoLensDatabase =
            Room.databaseBuilder(context.applicationContext, GeoLensDatabase::class.java, DATABASE_NAME)
                .build()
    }
}
