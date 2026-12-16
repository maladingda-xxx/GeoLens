package com.example.geolens.feature.lens

import android.net.Uri
import com.example.geolens.data.ai.GatewaySession
import com.example.geolens.data.ai.MockFixture
import com.example.geolens.data.media.DraftMedia
import com.example.geolens.domain.Failure
import com.example.geolens.domain.Outcome
import com.example.geolens.domain.RecordId
import com.example.geolens.domain.RunMode
import com.example.geolens.domain.Source
import com.example.geolens.domain.newId
import com.example.geolens.domain.observation.Analysis
import com.example.geolens.domain.observation.Candidate
import com.example.geolens.domain.observation.ExplorationAi
import com.example.geolens.domain.observation.ObservationCategory
import com.example.geolens.domain.observation.ObservationSession
import com.example.geolens.domain.observation.QuestionTurn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

class LensViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setUp() { Dispatchers.setMain(dispatcher) }
    @After fun tearDown() { Dispatchers.resetMain() }

    private val id = newId()
    private val analysis = Analysis(ObservationCategory.ROCK, "演示岩石", listOf("颗粒"),
        listOf(Candidate("花岗岩", "演示")), "不确定", "补尺度", false, Source.MOCK)
    private val fakeInput = object : LensImageInput {
        override suspend fun import(uri: Uri): Outcome<RecordId> = Outcome.Success(id)
        override suspend fun camera(file: File): Outcome<RecordId> = Outcome.Success(id)
        override suspend fun sample(fixture: MockFixture): Outcome<RecordId> = Outcome.Success(id)
    }
    private val media = object : DraftMedia {
        override suspend fun findDraft(id: RecordId): Outcome<File> = Outcome.Error(Failure.NOT_FOUND)
    }

    private fun viewModel(ai: ExplorationAi) = LensViewModel(fakeInput, media, ai, null, GatewaySession()) { error("Sample reached local model") }

    @Test fun deniedInputHasReadableRecoveryAndNoAnalysis() = runTest {
        val vm = viewModel(FakeAi(analysis))
        vm.reportInputFailure(Failure.DENIED)
        assertEquals(Failure.DENIED, vm.state.value.error)
        assertNull(vm.state.value.session)
    }

    @Test fun successfulAnalysisSupportsTwoOrderedQuestions() = runTest {
        val vm = viewModel(FakeAi(analysis))
        vm.sampleReady(id, MockFixture("rock", "岩石", "rock.jpg", ObservationCategory.ROCK)); advanceUntilIdle()
        vm.startAnalysis(); advanceUntilIdle()
        assertEquals(LensPhase.RESULT, vm.state.value.phase)
        repeat(2) {
            vm.updateQuestion("问题$it"); vm.ask(); advanceUntilIdle()
        }
        assertEquals(listOf(0, 1), vm.state.value.session!!.turns.map { it.ordinal })
        assertEquals(2, vm.state.value.session!!.turns.size)
    }

    @Test fun cancelledLateReplyCannotPopulateNewSession() = runTest {
        val ai = object : ExplorationAi {
            override suspend fun analyze(session: ObservationSession): Outcome<Analysis> =
                withContext(NonCancellable) { delay(200); Outcome.Success(analysis) }
            override suspend fun ask(session: ObservationSession, question: String): Outcome<QuestionTurn> =
                Outcome.Error(Failure.NETWORK)
        }
        val vm = viewModel(ai)
        vm.sampleReady(id, MockFixture("rock", "岩石", "rock.jpg", ObservationCategory.ROCK)); advanceUntilIdle()
        vm.startAnalysis(); advanceTimeBy(50)
        vm.cancelOperation()
        advanceUntilIdle()
        assertNull(vm.state.value.session!!.analysis)
        assertEquals(LensPhase.CONFIRM, vm.state.value.phase)
    }

    @Test fun failedQuestionKeepsPriorSuccessfulTurnAndAllowsRetry() = runTest {
        val ai = FakeAi(analysis)
        val vm = viewModel(ai)
        vm.sampleReady(id, MockFixture("rock", "岩石", "rock.jpg", ObservationCategory.ROCK)); advanceUntilIdle(); vm.startAnalysis(); advanceUntilIdle()
        vm.updateQuestion("第一轮"); vm.ask(); advanceUntilIdle()
        ai.failAsk = true
        vm.updateQuestion("第二轮"); vm.ask(); advanceUntilIdle()
        assertEquals(1, vm.state.value.session!!.turns.size)
        assertEquals(Failure.NETWORK, vm.state.value.error)
        ai.failAsk = false
        vm.retry(); advanceUntilIdle()
        assertEquals(2, vm.state.value.session!!.turns.size)
    }

    private class FakeAi(private val result: Analysis) : ExplorationAi {
        var failAsk = false
        override suspend fun analyze(session: ObservationSession): Outcome<Analysis> = Outcome.Success(result)
        override suspend fun ask(session: ObservationSession, question: String): Outcome<QuestionTurn> {
            if (failAsk) return Outcome.Error(Failure.NETWORK)
            return Outcome.Success(QuestionTurn(session.turns.size, question, "回答 ${session.turns.size}", "演示不确定", Source.MOCK))
        }
    }
}
