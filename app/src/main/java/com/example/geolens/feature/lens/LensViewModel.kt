package com.example.geolens.feature.lens

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.geolens.data.ai.GatewayOperation
import com.example.geolens.data.ai.awaitGateway
import com.example.geolens.data.ai.GatewayRequest
import com.example.geolens.data.ai.GatewayScope
import com.example.geolens.data.ai.GatewaySession
import com.example.geolens.data.ai.MockFixture
import com.example.geolens.data.ai.ObservationGateway
import com.example.geolens.data.media.DraftMedia
import com.example.geolens.domain.Failure
import com.example.geolens.domain.newId
import com.example.geolens.domain.observation.ExplorationAi
import com.example.geolens.domain.observation.InputKind
import com.example.geolens.domain.observation.ObservationSession
import com.example.geolens.domain.Outcome
import com.example.geolens.domain.RecordId
import com.example.geolens.domain.RequestGeneration
import com.example.geolens.domain.RequestStamp
import com.example.geolens.domain.RunMode
import java.io.File
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** The screen owns Android widgets; this class owns the session and all acceptance decisions. */
class LensViewModel(
    private val input: LensImageInput,
    private val media: DraftMedia,
    private val mock: ExplorationAi,
    private val online: ObservationGateway?,
    private val gateway: GatewaySession,
    private val local: com.example.geolens.data.ai.DeviceRecognizer,
) : ViewModel() {
    private val generation = RequestGeneration()
    private var activeJob: Job? = null
    private var activeRequest: RecordId? = null
    private var originMissionId: RecordId? = null
    private val _state = MutableStateFlow(LensUiState())
    val state: StateFlow<LensUiState> = _state.asStateFlow()

    fun setOriginMission(id: RecordId?) { if (_state.value.session == null) originMissionId = id }

    fun selectPhoto(uri: Uri) = launchInput(InputKind.IMPORT, null) { input.import(uri) }
    fun captureResult(file: File) = launchInput(InputKind.CAMERA, null) { input.camera(file) }
    fun selectSample(fixture: MockFixture) = launchInput(InputKind.SAMPLE, fixture) { input.sample(fixture) }

    private fun launchInput(kind: InputKind, fixture: MockFixture?, load: suspend () -> Outcome<RecordId>) {
        if (_state.value.phase == LensPhase.IMPORTING) return
        cancelOperation(quiet = true)
        _state.value = _state.value.copy(phase = LensPhase.IMPORTING, error = null, message = null)
        activeJob = viewModelScope.launch {
            when (val result = load()) {
                is Outcome.Error -> if (result.reason != Failure.CANCELLED) {
                    _state.value = _state.value.copy(phase = LensPhase.IDLE, error = result.reason)
                } else _state.value = _state.value.copy(phase = LensPhase.IDLE)
                is Outcome.Success -> {
                    val session = ObservationSession(
                        inputKind = kind, draftMediaId = result.value, fixtureId = fixture?.id,
                        mode = if (kind == InputKind.SAMPLE) RunMode.DEMO else currentMode(),
                        generation = generation.current, originMissionId = originMissionId,
                    )
                    gateway.setScope(GatewayScope.OBSERVATION, session.id)
                    _state.value = LensUiState(session = session, phase = LensPhase.CONFIRM, fixtureTitle = fixture?.title)
                    restorePreview(session)
                }
            }
        }
    }

    private fun currentMode(): RunMode = if (gateway.configuredReceiver() != null &&
        // GatewaySession remains the authority on mode; prepare will fail closed if it was changed.
        online != null && gateway.currentMode() == RunMode.ONLINE
    ) RunMode.ONLINE else RunMode.LOCAL

    private fun restorePreview(session: ObservationSession) {
        viewModelScope.launch {
            val found = media.findDraft(session.draftMediaId)
            if (found is Outcome.Success && _state.value.session?.id == session.id) {
                _state.value = _state.value.copy(previewFile = found.value)
            }
        }
    }

    fun cameraCaptured(id: RecordId, kind: InputKind = InputKind.CAMERA) = beginSession(id, kind, null)
    fun imported(id: RecordId) = beginSession(id, InputKind.IMPORT, null)
    fun sampleReady(id: RecordId, fixture: MockFixture) = beginSession(id, InputKind.SAMPLE, fixture)

    private fun beginSession(id: RecordId, kind: InputKind, fixture: MockFixture?) {
        cancelOperation(quiet = true)
        val session = ObservationSession(inputKind = kind, draftMediaId = id, fixtureId = fixture?.id,
            mode = if (kind == InputKind.SAMPLE) RunMode.DEMO else currentMode(),
            generation = generation.current, originMissionId = originMissionId)
        gateway.setScope(GatewayScope.OBSERVATION, session.id)
        _state.value = LensUiState(session = session, phase = LensPhase.CONFIRM, fixtureTitle = fixture?.title)
        restorePreview(session)
    }

    fun reportInputFailure(reason: Failure) {
        _state.value = _state.value.copy(phase = if (_state.value.session == null) LensPhase.IDLE else LensPhase.CONFIRM, error = reason)
    }

    fun selectionCancelled() {
        if (_state.value.phase == LensPhase.IMPORTING) _state.value = _state.value.copy(phase = LensPhase.IDLE)
    }

    fun updateQuestion(value: String) { _state.value = _state.value.copy(question = value.take(500)) }

    fun analyzeOnDevice() {
        val state = _state.value
        val session = state.session ?: return
        if (session.mode != RunMode.ONLINE || session.analysis != null ||
            state.pending != null || state.phase != LensPhase.CONFIRM) return
        gateway.cancel(GatewayScope.OBSERVATION)
        _state.value = state.copy(session = session.copy(mode = RunMode.LOCAL), message = null, error = null)
        startAnalysis()
    }

    fun startAnalysis() {
        val session = _state.value.session ?: return
        if (_state.value.phase == LensPhase.ANALYZING || _state.value.pending != null) return
        beginOperation(session)
        if (session.mode != RunMode.ONLINE) {
            performAnalysis(session, null)
        } else {
            when (val prepared = online?.prepareAnalysis(session)) {
                null, is Outcome.Error -> fail(prepared?.let { (it as Outcome.Error).reason } ?: Failure.NOT_CONFIGURED)
                is Outcome.Success -> _state.value = _state.value.copy(
                    pending = PendingConsent(prepared.value, session.id, generation.current, "分析当前照片", "发送处理后的照片副本，不包含原始文件名、位置或轨迹。"),
                    phase = LensPhase.CONFIRM,
                )
            }
        }
    }

    fun ask() {
        val current = _state.value
        val session = current.session ?: return
        val question = current.question.trim()
        if (session.mode == RunMode.LOCAL || session.analysis == null || question.isEmpty() || current.phase == LensPhase.ASKING || current.pending != null) return
        beginOperation(session)
        if (session.mode == RunMode.DEMO) performAsk(session, question, null)
        else when (val prepared = online?.prepareQuestion(session, question)) {
            null, is Outcome.Error -> fail(prepared?.let { (it as Outcome.Error).reason } ?: Failure.NOT_CONFIGURED)
            is Outcome.Success -> _state.value = _state.value.copy(
                pending = PendingConsent(prepared.value, session.id, generation.current, "围绕当前照片提问", "发送当前照片、本次问题、分类线索和最近最多 8 轮问答。不包含其他发现。"),
                pendingQuestion = question, phase = LensPhase.RESULT,
            )
        }
    }

    fun confirmSend() {
        val pending = _state.value.pending ?: return
        if (_state.value.session?.id != pending.sessionId || generation.current != pending.generation) {
            rejectSend(); return
        }
        when (val authorized = gateway.authorize(pending.request)) {
            is Outcome.Error -> { _state.value = _state.value.copy(pending = null); fail(authorized.reason) }
            is Outcome.Success -> {
                val session = _state.value.session ?: return
                _state.value = _state.value.copy(pending = null)
                if (pending.request.operation == GatewayOperation.ANALYZE) performAnalysis(session, pending.request)
                else performAsk(session, _state.value.pendingQuestion, pending.request)
            }
        }
    }

    fun rejectSend() {
        gateway.cancel(GatewayScope.OBSERVATION)
        activeRequest = null
        generation.invalidate()
        _state.value = _state.value.copy(pending = null, pendingQuestion = "", phase = if (_state.value.session?.analysis == null) LensPhase.CONFIRM else LensPhase.RESULT)
    }

    private fun performAnalysis(session: ObservationSession, request: GatewayRequest?) {
        val stamp = stamp(session, request)
        _state.value = _state.value.copy(phase = LensPhase.ANALYZING, error = null)
        activeJob = viewModelScope.launch {
            if (session.mode == RunMode.LOCAL) {
                val result = local.recognize(session.draftMediaId)
                if (!accepts(stamp)) return@launch
                when (result) {
                    is Outcome.Error -> fail(result.reason)
                    is Outcome.Success -> {
                        val observation = session.copy(analysis = result.value.analysis, evolution = result.value.evolution)
                        if (!observation.isComplete()) fail(Failure.INVALID_RESPONSE)
                        else _state.value = _state.value.copy(session = observation, phase = LensPhase.RESULT, error = null)
                    }
                }
                return@launch
            }
            val result = if (request == null) mock.analyze(session) else awaitGateway { online!!.analyze(session, request) }
            if (!accepts(stamp)) return@launch
            when (result) {
                is Outcome.Error -> fail(result.reason)
                is Outcome.Success -> {
                    if (result.value.validate() != null || result.value.source != session.source) {
                        fail(Failure.INVALID_RESPONSE); return@launch
                    }
                    _state.value = _state.value.copy(session = session.copy(analysis = result.value), phase = LensPhase.RESULT, error = null)
                }
            }
        }
    }

    private fun performAsk(session: ObservationSession, question: String, request: GatewayRequest?) {
        val stamp = stamp(session, request)
        _state.value = _state.value.copy(phase = LensPhase.ASKING, error = null)
        activeJob = viewModelScope.launch {
            val result = if (request == null) mock.ask(session, question) else awaitGateway { online!!.ask(session, question, request) }
            if (!accepts(stamp)) return@launch
            when (result) {
                is Outcome.Error -> fail(result.reason)
                is Outcome.Success -> {
                    if (result.value.validate(session.source) != null) { fail(Failure.INVALID_RESPONSE); return@launch }
                    _state.value = _state.value.copy(
                        session = session.copy(turns = session.turns + result.value), phase = LensPhase.RESULT,
                        question = "", pendingQuestion = "", error = null,
                    )
                }
            }
        }
    }

    fun retry() {
        _state.value = _state.value.copy(error = null)
        if (_state.value.session?.analysis == null) startAnalysis() else ask()
    }

    fun cancelOperation(quiet: Boolean = false) {
        activeJob?.cancel()
        gateway.cancel(GatewayScope.OBSERVATION)
        generation.invalidate()
        activeRequest = null
        val old = _state.value
        _state.value = old.copy(pending = null, pendingQuestion = "", phase = when {
            old.session == null -> LensPhase.IDLE
            old.session.analysis != null -> LensPhase.RESULT
            else -> LensPhase.CONFIRM
        }, message = if (quiet) null else "已取消。")
    }

    fun reset() {
        _state.value.session?.draftMediaId?.let { id -> viewModelScope.launch { media.deleteDraft(id) } }
        activeJob?.cancel()
        gateway.cancel(GatewayScope.OBSERVATION)
        gateway.setScope(GatewayScope.OBSERVATION, null)
        generation.invalidate(); activeRequest = null
        _state.value = LensUiState()
    }

    fun attachEvolution(evolution: com.example.geolens.domain.evolution.Evolution) {
        val session = _state.value.session ?: return
        if (evolution.source != session.source) return
        _state.value = _state.value.copy(session = session.copy(evolution = evolution))
    }

    fun clearMessage() { _state.value = _state.value.copy(message = null, error = null) }

    private fun beginOperation(session: ObservationSession) {
        activeJob?.cancel()
        generation.invalidate()
        val updated = session.copy(generation = generation.current)
        _state.value = _state.value.copy(session = updated, error = null, message = null)
    }

    private fun stamp(session: ObservationSession, request: GatewayRequest?): RequestStamp {
        val id = request?.requestId ?: newId()
        activeRequest = id
        return RequestStamp(session.id, generation.current, id)
    }

    private fun accepts(stamp: RequestStamp): Boolean {
        val current = _state.value.session
        return current?.id == stamp.sessionId && generation.current == stamp.generation && activeRequest == stamp.requestId
    }

    private fun fail(reason: Failure) {
        _state.value = _state.value.copy(error = reason, phase = if (_state.value.session?.analysis == null) LensPhase.CONFIRM else LensPhase.RESULT)
    }

    override fun onCleared() {
        activeJob?.cancel(); gateway.cancel(GatewayScope.OBSERVATION)
        generation.invalidate()
    }
}

enum class LensPhase { IDLE, IMPORTING, CONFIRM, ANALYZING, RESULT, ASKING }
data class PendingConsent(
    val request: GatewayRequest, val sessionId: RecordId, val generation: Long,
    val purpose: String, val detail: String,
)
data class LensUiState(
    val session: ObservationSession? = null,
    val phase: LensPhase = LensPhase.IDLE,
    val previewFile: File? = null,
    val fixtureTitle: String? = null,
    val question: String = "",
    val pendingQuestion: String = "",
    val pending: PendingConsent? = null,
    val error: Failure? = null,
    val message: String? = null,
)
