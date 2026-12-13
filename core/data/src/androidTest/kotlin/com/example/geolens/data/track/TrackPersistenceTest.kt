package com.example.geolens.data.track

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.example.geolens.data.db.GeoLensDatabase
import com.example.geolens.domain.Outcome
import com.example.geolens.domain.UtcClock
import com.example.geolens.domain.newId
import com.example.geolens.domain.track.TrackPoint
import com.example.geolens.domain.track.TrackStatus
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackPersistenceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val db = Room.inMemoryDatabaseBuilder(context, GeoLensDatabase::class.java).allowMainThreadQueries().build()
    private val repository = TrackRepository(db, UtcClock { 1_700_000_000_000 })
    @After fun close() { db.close() }

    @Test fun committedRouteSurvivesReloadAndDeleteOnlyRemovesRoute() = runBlocking {
        val id = newId()
        val begin = repository.begin().let { (it as Outcome.Success).value }
        assertTrue(repository.append(begin, 0, 0, TrackPoint(30.0, 120.0, 1_700_000_000_000, 1_000, 5f)) is Outcome.Success)
        assertTrue(repository.append(begin, 0, 1, TrackPoint(30.0001, 120.0, 1_700_000_006_000, 6_000_000_000, 5f)) is Outcome.Success)
        repository.setStatus(begin, TrackStatus.STOPPED, 1_700_000_010_000)
        val loaded = repository.get(begin).let { (it as Outcome.Success).value }
        assertTrue(loaded.hasValidRoute)
        assertEquals(2, loaded.segments.single().points.size)
        repository.delete(begin)
        assertTrue(repository.get(begin) is Outcome.Error)
    }
}
