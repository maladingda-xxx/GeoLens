package com.example.geolens.feature.museum

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.geolens.data.discovery.DiscoveryRepository
import com.example.geolens.domain.discovery.Discovery
import com.example.geolens.domain.Failure
import com.example.geolens.domain.observation.ObservationCategory
import com.example.geolens.domain.Outcome
import com.example.geolens.domain.RecordId
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class MuseumViewModel(private val repository: DiscoveryRepository) : ViewModel() {
    private val category = MutableStateFlow<ObservationCategory?>(null)
    private val favoritesOnly = MutableStateFlow(false)
    private val pending = MutableStateFlow<PendingMuseumAction?>(null)
    private val message = MutableStateFlow<String?>(null)
    private val error = MutableStateFlow<Failure?>(null)
    private val deletedId = MutableStateFlow<RecordId?>(null)
    private val cleanedUp = MutableStateFlow(true)

    private val currentFlow = combine(category, favoritesOnly) { c, f -> c to f }
        .flatMapLatest { (category, favorite) -> repository.observe(category, favorite) }

    private val catalogs = combine(currentFlow, category, favoritesOnly, pending) {
            discoveries, category, favorite, pending -> MuseumUiState(discoveries, category, favorite, pending)
        }
    private val withMessage = combine(catalogs, message) { base, message -> base.copy(message = message) }
    private val withError = combine(withMessage, error) { base, error -> base.copy(error = error) }
    private val withCleanup = combine(withError, cleanedUp) { base, clean -> base.copy(cleanupPending = !clean) }
    val state: StateFlow<MuseumUiState> = combine(withCleanup, deletedId) { base, deleted -> base.copy(deletedId = deleted) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MuseumUiState(loading = true))

    fun filterCategory(value: ObservationCategory?) { category.value = value }
    fun showFavorites(value: Boolean) { favoritesOnly.value = value }

    fun requestDelete(discovery: Discovery) { pending.value = PendingMuseumAction(discovery) }
    fun cancelDelete() { pending.value = null }
    fun toggleFavorite(discovery: Discovery) = viewModelScope.launch {
        when (val result = repository.setFavorite(discovery.id, !discovery.favorite)) {
            is Outcome.Error -> error.value = result.reason
            is Outcome.Success -> message.value = if (discovery.favorite) "已取消收藏" else "已加入收藏"
        }
    }
    fun confirmDelete() {
        val target = pending.value?.discovery ?: return
        pending.value = null
        viewModelScope.launch {
            when (val result = repository.delete(target.id)) {
                is Outcome.Error -> error.value = result.reason
                is Outcome.Success -> {
                    message.value = if (repository.cleanupPending) "已删除该发现；本地媒体清理待重试" else "已删除该发现"
                    cleanedUp.value = !repository.cleanupPending
                    deletedId.value = target.id
                }
            }
        }
    }
    fun retryCleanup() = viewModelScope.launch {
        when (repository.retryMediaCleanup()) {
            is Outcome.Error -> error.value = Failure.STORAGE
            is Outcome.Success -> { message.value = "本地媒体清理完成"; cleanedUp.value = true }
        }
    }
    fun clearMessage() { message.value = null; error.value = null; deletedId.value = null }
    fun observeDetail(id: RecordId) = repository.observe(id)
    suspend fun mediaFile(discovery: Discovery): File? = repository.mediaFile(discovery.mediaId)
    suspend fun load(id: RecordId): Discovery? = when (val result = repository.get(id)) {
        is Outcome.Success -> result.value
        is Outcome.Error -> null
    }
}
data class PendingMuseumAction(val discovery: Discovery)
data class MuseumUiState(
    val discoveries: List<Discovery> = emptyList(),
    val category: ObservationCategory? = null,
    val favoritesOnly: Boolean = false,
    val pendingDelete: PendingMuseumAction? = null,
    val message: String? = null,
    val error: Failure? = null,
    val deletedId: RecordId? = null,
    val cleanupPending: Boolean = false,
    val loading: Boolean = false,
)
