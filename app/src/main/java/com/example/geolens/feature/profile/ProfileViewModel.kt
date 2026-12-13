package com.example.geolens.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.geolens.data.ai.GatewaySession
import com.example.geolens.data.ai.awaitGateway
import com.example.geolens.data.mission.MissionRepository
import com.example.geolens.data.preferences.PreferencesStore
import com.example.geolens.domain.preferences.Appearance
import com.example.geolens.domain.Failure
import com.example.geolens.domain.mission.Achievement
import com.example.geolens.domain.mission.achievements
import com.example.geolens.domain.observation.ObservationCategory
import com.example.geolens.domain.Outcome
import com.example.geolens.domain.preferences.Preferences
import com.example.geolens.domain.RunMode
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class ProfileViewModel(
    private val prefs: PreferencesStore,
    private val gateway: GatewaySession,
    private val missions: MissionRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(ProfileUiState(preferences = prefs.read(),
        gatewayName = prefs.read().gatewayName.orEmpty(), gatewayUrl = prefs.read().gatewayUrl.orEmpty(),
        configured = prefs.read().gatewayUrl != null))
    val state: StateFlow<ProfileUiState> = _state.asStateFlow()

    init {
        applyStoredGateway()
        _state.value = _state.value.copy(configured = gateway.configuredReceiver() != null)
        viewModelScope.launch {
            missions.observe().collect { list ->
                _state.value = _state.value.copy(achievements = achievements(list))
            }
        }
    }

    private fun applyStoredGateway() {
        val value = prefs.read()
        if (!value.usePersonalKey) gateway.configureReceiver(value.gatewayUrl)
        gateway.setMode(value.mode)
    }

    fun toggleInterest(category: ObservationCategory) {
        val updated = _state.value.preferences.interests.toMutableSet().apply { if (!add(category)) remove(category) }
        prefs.interests(updated)
        _state.value = _state.value.copy(preferences = _state.value.preferences.copy(interests = updated))
    }

    fun setAppearance(value: Appearance) {
        prefs.appearance(value)
        _state.value = _state.value.copy(preferences = _state.value.preferences.copy(appearance = value))
    }

    fun setReduceMotion(value: Boolean) {
        prefs.reduceMotion(value)
        _state.value = _state.value.copy(preferences = _state.value.preferences.copy(reduceMotion = value))
    }

    fun setMode(mode: RunMode) {
        // Changing mode invalidates credentials and one-use consent in the gateway session.
        gateway.setMode(mode)
        prefs.mode(mode)
        _state.value = _state.value.copy(preferences = _state.value.preferences.copy(mode = mode),
            configured = gateway.configuredReceiver() != null,
            token = "", message = null, error = null)
    }

    fun choosePersonalKey(value: Boolean) {
        val state = _state.value
        if (state.preferences.usePersonalKey == value || state.checking) return
        gateway.configureReceiver(if (value) null else state.preferences.gatewayUrl)
        prefs.usePersonalKey(value)
        _state.value = state.copy(preferences = state.preferences.copy(usePersonalKey = value),
            configured = gateway.configuredReceiver() != null, token = "", message = null, error = null)
    }

    fun applyPersonalKey(value: String): Boolean {
        val state = _state.value
        if (!state.preferences.usePersonalKey || state.preferences.mode != RunMode.ONLINE) return false
        return when (val result = gateway.usePersonalKey(value.trim())) {
            is Outcome.Error -> {
                _state.value = state.copy(message = null, error = result.reason)
                false
            }
            is Outcome.Success -> {
                _state.value = state.copy(configured = true, error = null,
                    message = "已启用百炼识别。可拍摄或导入新照片，验证 Key 和模型权限。")
                true
            }
        }
    }

    fun clearPersonalKey() {
        if (!_state.value.preferences.usePersonalKey) return
        gateway.configureReceiver(null)
        _state.value = _state.value.copy(configured = false, error = null, message = "已清除 API Key。")
    }

    fun updateGatewayFields(name: String, url: String) {
        _state.value = _state.value.copy(gatewayName = name.take(80), gatewayUrl = url.take(500),
            message = null, error = null, token = "")
    }

    fun checkConnection() {
        if (!_state.value.canCheck) return
        _state.value = _state.value.copy(checking = true, message = null, error = null)
        viewModelScope.launch {
            val result = awaitGateway { gateway.checkConnection() }
            val current = _state.value
            _state.value = when {
                !current.savedOnline -> current.copy(checking = false)
                result is Outcome.Error -> current.copy(checking = false, error = result.reason)
                else -> current.copy(checking = false, message = "网关已连接。尚未调用模型，请用新拍摄或导入的照片验证识别。")
            }
        }
    }

    fun saveGateway() {
        if (_state.value.preferences.usePersonalKey) return
        val name = _state.value.gatewayName.trim(); val url = _state.value.gatewayUrl.trim()
        when (val result = gateway.configureReceiver(url.ifEmpty { null })) {
            is Outcome.Error -> _state.value = _state.value.copy(message = null, error = result.reason)
            is Outcome.Success -> {
                prefs.gateway(url.ifEmpty { null }, name.ifEmpty { null })
                gateway.setMode(_state.value.preferences.mode)
                _state.value = _state.value.copy(
                    preferences = _state.value.preferences.copy(gatewayUrl = url.ifEmpty { null }, gatewayName = name.ifEmpty { null }),
                    configured = url.isNotEmpty(), message = "连接已保存，尚未发送请求。", error = null, token = "",
                )
            }
        }
    }

    fun tokenChanged(value: String) { _state.value = _state.value.copy(token = value.take(4096), error = null, message = null) }
    fun useToken() {
        if (!_state.value.savedOnline || _state.value.checking) return
        val receiver = gateway.configuredReceiver()
        if (receiver == null) { _state.value = _state.value.copy(message = null, error = Failure.NOT_CONFIGURED); return }
        when (gateway.setBearerToken(receiver, _state.value.token.ifBlank { null })) {
            is Outcome.Error -> _state.value = _state.value.copy(message = null, error = Failure.INVALID_INPUT)
            is Outcome.Success -> _state.value = _state.value.copy(token = "", error = null,
                message = if (_state.value.token.isBlank()) "已清除临时凭据。" else "已更新临时凭据，仅本次运行有效。")
        }
    }

    fun clearMessage() { _state.value = _state.value.copy(message = null, error = null) }
    fun refreshMode() { _state.value = _state.value.copy(preferences = prefs.read(), configured = gateway.configuredReceiver() != null) }
}

data class ProfileUiState(
    val preferences: Preferences = Preferences(),
    val achievements: List<Achievement> = emptyList(),
    val gatewayName: String = "",
    val gatewayUrl: String = "",
    val configured: Boolean = false,
    val checking: Boolean = false,
    val token: String = "",
    val message: String? = null,
    val error: Failure? = null,
) {
    val savedOnline get() = !preferences.usePersonalKey && configured &&
        preferences.mode == RunMode.ONLINE && gatewayUrl.trim() == preferences.gatewayUrl
    val canCheck get() = savedOnline && !checking && token.isEmpty()
}
