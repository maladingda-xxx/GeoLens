package com.example.geolens.data.discovery

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.example.geolens.data.db.GeoLensDatabase
import com.example.geolens.data.media.ArchiveMediaStore
import com.example.geolens.domain.Outcome
import com.example.geolens.domain.RunMode
import com.example.geolens.domain.Source
import com.example.geolens.domain.UtcClock
import com.example.geolens.domain.newId
import com.example.geolens.domain.observation.Analysis
import com.example.geolens.domain.observation.Candidate
import com.example.geolens.domain.observation.InputKind
import com.example.geolens.domain.observation.ObservationCategory
import com.example.geolens.domain.observation.ObservationSession
import com.example.geolens.domain.observation.QuestionTurn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DiscoveryArchiveTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val db = Room.inMemoryDatabaseBuilder(context, GeoLensDatabase::class.java).allowMainThreadQueries().build()
    private val repository = DiscoveryRepository(db, ArchiveMediaStore(context), UtcClock { 1_700_000_000_000 })
    private val id = newId()
    private val draft = File(context.cacheDir, "archive-test-${id}.jpg").apply { writeBytes(byteArrayOf(-1, -40, -1, -39)) }
    private val analysis = Analysis(ObservationCategory.ROCK, "标题", listOf("线索"),
        listOf(Candidate("候选", "原因")), "不确定", "补拍", false, Source.MOCK)
    private val session = ObservationSession(id, InputKind.SAMPLE, id, null, RunMode.DEMO, 0, analysis,
        listOf(QuestionTurn(0, "问", "答", "不确定", Source.MOCK)), null)

    @After fun close() { draft.delete(); db.close() }

    @Test fun sameSessionSavedThreeTimesKeepsOneDiscoveryAndOfflineText() = runBlocking {
        repeat(3) {
            val result = repository.save(session, draft)
            assertTrue(result is Outcome.Success)
        }
        val all = repository.observe().first()
        assertEquals(1, all.size)
        assertEquals(1, all.single().turns.size)
        val media = repository.mediaFile(all.single().mediaId)
        assertTrue(media?.isFile == true)
        media?.delete()
        assertEquals("标题", repository.get(id).let { (it as Outcome.Success).value.analysis.title })
    }
}
