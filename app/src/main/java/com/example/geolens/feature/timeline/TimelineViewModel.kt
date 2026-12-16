package com.example.geolens.feature.timeline

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.geolens.data.ai.EvolutionGateway
import com.example.geolens.data.ai.GatewayRequest
import com.example.geolens.data.ai.awaitGateway
import com.example.geolens.data.ai.GatewayScope
import com.example.geolens.data.ai.GatewaySession
import com.example.geolens.data.discovery.DiscoveryRepository
import com.example.geolens.data.evolution.LocalEvolutionCatalog
import com.example.geolens.domain.evolution.Evolution
import com.example.geolens.domain.Failure
import com.example.geolens.domain.observation.ObservationSession
import com.example.geolens.domain.Outcome
import com.example.geolens.domain.RecordId
import com.example.geolens.domain.RunMode
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class TimelineViewModel(
    private val session: ObservationSession?,
    private val sampleId: String?,
    private val saved: Evolution?,
    private val savedId: RecordId? = null,
    private val discoveries: DiscoveryRepository? = null,
    private val catalog: LocalEvolutionCatalog,
    private val online: EvolutionGateway,
    private val gateway: GatewaySession,
) : ViewModel() {
    private val _state = MutableStateFlow(TimelineUiState())
    val state: StateFlow<TimelineUiState> = _state.asStateFlow()
    private var job: Job? = null

    init { load() }

    private fun load() {
        if (saved != null) { _state.value = TimelineUiState(evolution = saved); return }
        if (savedId != null && discoveries != null) {
            job = viewModelScope.launch {
                when (val found = discoveries.get(savedId)) {
                    is Outcome.Error -> _state.value = TimelineUiState(error = found.reason)
                    is Outcome.Success -> _state.value = found.value.evolution?.let { TimelineUiState(evolution = it) }
                        ?: TimelineUiState(error = Failure.INSUFFICIENT_EVIDENCE)
                }
            }
            return
        }
        session?.evolution?.let { _state.value = TimelineUiState(evolution = it); return }
        val localId = sampleId ?: session?.fixtureId?.takeIf { it == "landform" }?.let { "river-valley" }
        if (localId != null) {
            val sample = catalog.sample(localId)
            if (sample != null) { _state.value = TimelineUiState(evolution = sample.evolution); return }
        }
        val current = session
        if (current == null || current.mode != RunMode.ONLINE || current.analysis?.timelineEligible != true) {
            _state.value = TimelineUiState(error = Failure.INSUFFICIENT_EVIDENCE); return
        }
        prepareOnline(current)
    }

    private fun prepareOnline(current: ObservationSession) {
        when (val prepared = online.prepare(current)) {
            is Outcome.Error -> _state.value = TimelineUiState(error = prepared.reason)
            is Outcome.Success -> _state.value = TimelineUiState(pending = prepared.value)
        }
    }

    fun confirmOnline() {
        val request = _state.value.pending ?: return
        val current = session ?: return
        if (gateway.authorize(request) is Outcome.Error) {
            _state.value = _state.value.copy(pending = null, error = Failure.CONSENT_REQUIRED); return
        }
        _state.value = _state.value.copy(pending = null, loading = true)
        job = viewModelScope.launch {
            when (val result = awaitGateway { online.generate(current, request) }) {
                is Outcome.Error -> _state.value = _state.value.copy(loading = false, error = result.reason)
                is Outcome.Success -> _state.value = TimelineUiState(evolution = result.value)
            }
        }
    }

    fun rejectOnline() { gateway.cancel(GatewayScope.OBSERVATION); _state.value = _state.value.copy(pending = null, error = Failure.CONSENT_REQUIRED) }
    fun retry() = load()
    fun moveTo(value: Float) { _state.value.evolution?.let { _state.value = _state.value.copy(position = value.coerceIn(0f, it.stages.lastIndex.toFloat())) } }
    fun snap() { _state.value = _state.value.copy(position = nearestStage(_state.value.position).toFloat()) }
    fun previous() = moveTo((_state.value.position.toInt() - 1).toFloat())
    fun next() = moveTo((_state.value.position.toInt() + 1).toFloat())
    override fun onCleared() { job?.cancel(); gateway.cancel(GatewayScope.OBSERVATION) }
}

data class TimelineUiState(
    val evolution: Evolution? = null,
    val position: Float = 0f,
    val loading: Boolean = false,
    val error: Failure? = null,
    val pending: GatewayRequest? = null,
) {
    val stageIndex: Int get() = nearestStage(position)
}

internal fun nearestStage(position: Float) = position.roundToInt().coerceAtLeast(0)
