package com.example.geolens.feature.explore

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.geolens.data.ai.GatewayRequest
import com.example.geolens.data.ai.awaitGateway
import com.example.geolens.domain.mission.ReasonCode
import com.example.geolens.data.ai.GatewayScope
import com.example.geolens.data.ai.GatewaySession
import com.example.geolens.data.ai.MissionConsentFields
import com.example.geolens.data.ai.MissionGateway
import com.example.geolens.data.discovery.DiscoveryRepository
import com.example.geolens.data.mission.LocalMissionSuggestions
import com.example.geolens.data.mission.MissionRepository
import com.example.geolens.data.mission.MissionSuggestion
import com.example.geolens.data.preferences.PreferencesStore
import com.example.geolens.domain.Failure
import com.example.geolens.domain.mission.Achievement
import com.example.geolens.domain.mission.achievements
import com.example.geolens.domain.mission.EvidencePolicy
import com.example.geolens.domain.mission.Mission
import com.example.geolens.domain.mission.MissionOrigin
import com.example.geolens.domain.mission.MissionProgress
import com.example.geolens.domain.newId
import com.example.geolens.domain.observation.ObservationCategory
import com.example.geolens.domain.Outcome
import com.example.geolens.domain.RecordId
import com.example.geolens.domain.RunMode
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class ExploreViewModel(
    private val missions: MissionRepository,
    private val localSuggestions: LocalMissionSuggestions,
    private val discoveries: DiscoveryRepository,
    private val preferences: PreferencesStore,
    private val gateway: GatewaySession,
    private val missionGateway: MissionGateway,
) : ViewModel() {
    private val _state = MutableStateFlow(ExploreUiState())
    val state: StateFlow<ExploreUiState> = _state.asStateFlow()

    init {
        refreshSuggestions()
        viewModelScope.launch {
            missions.observe().collect { _state.value = _state.value.copy(progress = it, missionsReady = true, achievements = achievements(it)) }
        }
        viewModelScope.launch {
            discoveries.observe().collect { _state.value = _state.value.copy(savedDiscoveries = if (com.example.geolens.BuildConfig.LAB) it else it.filter { row -> row.source != com.example.geolens.domain.Source.MOCK }, notebookReady = true) }
        }
    }

    fun refreshSuggestions() {
        viewModelScope.launch {
            val prefs = preferences.read()
            val all = discoveries.observe().first().filter { it.source != com.example.geolens.domain.Source.MOCK }.take(30)
            val counts = all.groupBy { it.category }.mapValues { it.value.size }
            val region = false // Location is only used online after separate consent; local suggestions stay conservative.
            _state.value = _state.value.copy(
                suggestions = localSuggestions.suggest(prefs.interests, counts, region, com.example.geolens.BuildConfig.LAB,
                    java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_YEAR),
                    _state.value.progress.filterNot { it.completed }.map { it.mission.template.templateId }.toSet()),
                interests = prefs.interests,
                onlineAvailable = gateway.configuredReceiver() != null && gateway.currentMode() == RunMode.ONLINE,
            )
        }
    }

    fun toggleOnlineInterests(value: Boolean) { _state.value = _state.value.copy(onlineIncludeInterests = value) }
    fun toggleOnlineRecent(value: Boolean) { _state.value = _state.value.copy(onlineIncludeRecent = value) }
    fun prepareOnline() {
        val scope = newId()
        gateway.setScope(GatewayScope.MISSION, scope)
        when (val prepared = missionGateway.prepare(scope)) {
            is Outcome.Error -> _state.value = _state.value.copy(error = prepared.reason)
            is Outcome.Success -> _state.value = _state.value.copy(pendingOnline = prepared.value, error = null)
        }
    }
    fun rejectOnline() { gateway.cancel(GatewayScope.MISSION); _state.value = _state.value.copy(pendingOnline = null) }
    fun confirmOnline() {
        val request = _state.value.pendingOnline ?: return
        if (gateway.authorize(request) is Outcome.Error) {
            _state.value = _state.value.copy(pendingOnline = null, onlineError = Failure.CONSENT_REQUIRED)
            return
        }
        val interests = _state.value.interests.takeIf { _state.value.onlineIncludeInterests }
        val counts = _state.value.savedDiscoveries.groupBy { it.category }.mapValues { it.value.size }
            .takeIf { _state.value.onlineIncludeRecent }
        _state.value = _state.value.copy(pendingOnline = null, onlineLoading = true, onlineError = null)
        viewModelScope.launch {
            when (val result = awaitGateway { missionGateway.suggest(request, MissionConsentFields(interests, counts)) }) {
                is Outcome.Error -> _state.value = _state.value.copy(onlineLoading = false, onlineError = result.reason)
                is Outcome.Success -> {
                    val mapped = result.value.map { reply ->
                        val template = localSuggestions.byId(reply.templateId)
                            ?: return@launch run { _state.value = _state.value.copy(onlineLoading = false, onlineError = Failure.INVALID_RESPONSE) }
                        if (template.category == null || reply.category != template.category) {
                            return@launch run { _state.value = _state.value.copy(onlineLoading = false, onlineError = Failure.INVALID_RESPONSE) }
                        }
                        val reason = when (reply.reasonCode) {
                            ReasonCode.INTEREST -> "根据你的探索兴趣"
                            ReasonCode.RECENT_ACTIVITY -> "延续图鉴中的观察"
                            else -> "在线建议"
                        }
                        MissionSuggestion(template, MissionOrigin.ONLINE, reply.reasonCode, reason, EvidencePolicy.REAL_OBSERVATION)
                    }
                    _state.value = _state.value.copy(onlineLoading = false, onlineSuggestions = mapped,
                        message = "已收到在线建议。", error = null)
                }
            }
        }
    }

    fun accept(suggestion: MissionSuggestion, onAccepted: (RecordId) -> Unit = {}) {
        viewModelScope.launch {
            when (val accepted = missions.accept(suggestion.template, suggestion.origin, suggestion.reason,
                suggestion.reasonCode, suggestion.evidencePolicy)) {
                is Outcome.Error -> _state.value = _state.value.copy(error = accepted.reason)
                is Outcome.Success -> {
                    _state.value = _state.value.copy(message = "任务已加入手记。")
                    onAccepted(accepted.value)
                }
            }
        }
    }

    fun link(mission: Mission, discoveryId: RecordId) {
        viewModelScope.launch {
            when (missions.link(mission.id, discoveryId)) {
                is Outcome.Error -> _state.value = _state.value.copy(error = Failure.INVALID_INPUT)
                is Outcome.Success -> _state.value = _state.value.copy(message = "任务已完成，已关联这条发现。")
            }
        }
    }
    fun unlink(mission: Mission) = viewModelScope.launch {
        when (missions.unlink(mission.id)) {
            is Outcome.Error -> _state.value = _state.value.copy(error = Failure.STORAGE)
            is Outcome.Success -> _state.value = _state.value.copy(message = "已撤回关联，任务可以继续。")
        }
    }
    fun remove(mission: Mission) = viewModelScope.launch {
        when (val result = missions.remove(mission.id)) {
            is Outcome.Error -> _state.value = _state.value.copy(error = result.reason)
            is Outcome.Success -> _state.value = _state.value.copy(message = "已移除任务")
        }
    }
    fun clearMessage() { _state.value = _state.value.copy(message = null, error = null) }
}

data class ExploreUiState(
    val notebookReady: Boolean = false,
    val missionsReady: Boolean = false,
    val suggestions: List<MissionSuggestion> = emptyList(),
    val progress: List<MissionProgress> = emptyList(),
    val achievements: List<Achievement> = emptyList(),
    val interests: Set<ObservationCategory> = emptySet(),
    val savedDiscoveries: List<com.example.geolens.domain.discovery.Discovery> = emptyList(),
    val onlineAvailable: Boolean = false,
    val onlineIncludeInterests: Boolean = false,
    val onlineIncludeRecent: Boolean = false,
    val onlineLoading: Boolean = false,
    val onlineError: Failure? = null,
    val onlineSuggestions: List<MissionSuggestion> = emptyList(),
    val pendingOnline: GatewayRequest? = null,
    val message: String? = null,
    val error: Failure? = null,
)
