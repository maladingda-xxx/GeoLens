package com.example.geolens.feature.map

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.geolens.data.discovery.DiscoveryRepository
import com.example.geolens.data.location.Park
import com.example.geolens.domain.Coordinates
import com.example.geolens.data.location.CurrentLocationReader
import com.example.geolens.data.location.ForegroundLocationFeed
import com.example.geolens.data.track.TrackRepository
import com.example.geolens.domain.discovery.Discovery
import com.example.geolens.domain.Failure
import com.example.geolens.domain.LocationFix
import com.example.geolens.domain.Outcome
import com.example.geolens.domain.RecordId
import com.example.geolens.domain.track.acceptsPoint
import com.example.geolens.domain.track.Track
import com.example.geolens.domain.track.TrackPoint
import com.example.geolens.domain.track.TrackSegment
import com.example.geolens.domain.track.TrackStatus
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

enum class RecordingPhase { IDLE, RECORDING, PAUSED }

class MapViewModel(
    private val discoveries: DiscoveryRepository,
    private val tracks: TrackRepository,
    private val reader: CurrentLocationReader,
    private val feed: ForegroundLocationFeed,
) : ViewModel() {
    private val _state = MutableStateFlow(MapUiState())
    val state: StateFlow<MapUiState> = _state.asStateFlow()
    private var points = mutableListOf<TrackPoint>()
    private val segmentPoints = mutableMapOf<Int, MutableList<TrackPoint>>()
    private var segment = 0
    private var sequence = 0
    private var recordJob: Job? = null

    init {
        viewModelScope.launch {
            discoveries.observe().collect { rows -> _state.value = _state.value.copy(discoveries = rows.filter { it.location != null && it.source != com.example.geolens.domain.Source.MOCK }) }
        }
        viewModelScope.launch {
            tracks.observe().collect { rows -> _state.value = _state.value.copy(tracks = rows) }
        }
    }

    private var locationJob: Job? = null

    /** Reuse a recent fix across tabs. Only a user action may open a permission dialog. */
    fun refreshIfPermitted() {
        val access = reader.access()
        if (access == CurrentLocationReader.Access.NONE || !reader.enabled()) {
            clearPosition(if (access == CurrentLocationReader.Access.NONE) null else Failure.LOCATION_DISABLED)
            return
        }
        val fix = _state.value.current
        if (fix != null && fix.approximate == (access == CurrentLocationReader.Access.APPROXIMATE) &&
            android.os.SystemClock.elapsedRealtimeNanos() - fix.elapsedNanos in 0..60_000_000_000L) return
        locateOnce()
    }

    fun clearPosition(reason: Failure? = null) {
        locationJob?.cancel()
        _state.value = _state.value.copy(current = null, locating = false, positionError = reason)
    }

    fun locateOnce(recenter: Boolean = false) {
        if (recenter) focusPark(null)
        if (_state.value.locating) return
        _state.value = _state.value.copy(locating = true, current = null, positionError = null)
        locationJob = viewModelScope.launch {
            when (val result = reader.read()) {
                is Outcome.Error -> _state.value = _state.value.copy(locating = false, positionError = result.reason)
                is Outcome.Success -> _state.value = _state.value.copy(locating = false, current = result.value, positionError = null)
            }
        }
    }

    fun focusPark(park: Park?) {
        val old = _state.value
        val reset = old.copy(park = park, cameraRevision = old.cameraRevision + 1)
        _state.value = if (old.phase == RecordingPhase.IDLE)
            reset.copy(points = emptyList(), segments = emptyList(), selectedTrackId = null, message = null)
        else reset
    }

    fun startRecording() {
        val current = _state.value
        if (current.phase != RecordingPhase.IDLE) return
        if (reader.access() != CurrentLocationReader.Access.PRECISE) { _state.value = current.copy(error = Failure.DENIED); return }
        if (!reader.enabled()) { _state.value = current.copy(error = Failure.LOCATION_DISABLED); return }
        viewModelScope.launch {
            when (val begun = tracks.begin()) {
                is Outcome.Error -> _state.value = _state.value.copy(error = begun.reason)
                is Outcome.Success -> {
                    points = mutableListOf(); segmentPoints.clear(); segment = 0; sequence = 0
                    _state.value = _state.value.copy(points = emptyList(), segments = emptyList(), selectedTrackId = null, park = null,
                        recordingId = begun.value, phase = RecordingPhase.RECORDING, error = null, message = "正在记录；只有应用在前台时才采集。")
                    subscribe(begun.value)
                }
            }
        }
    }

    private fun subscribe(id: RecordId) {
        when (val started = feed.start { location -> onLocation(id, location) }) {
            is Outcome.Error -> {
                _state.value = _state.value.copy(error = started.reason)
                pauseInternal(id, interrupted = true)
            }
            is Outcome.Success -> Unit
        }
    }

    private fun onLocation(id: RecordId, location: android.location.Location) {
        if (_state.value.recordingId != id || _state.value.phase != RecordingPhase.RECORDING) return
        val now = android.os.SystemClock.elapsedRealtimeNanos()
        val point = try {
            TrackPoint(location.latitude, location.longitude, location.time, location.elapsedRealtimeNanos, location.accuracy)
        } catch (_: IllegalArgumentException) { return }
        if (!acceptsPoint(points, point, now)) return
        if (reader.access() != CurrentLocationReader.Access.PRECISE) {
            clearPosition(Failure.DENIED)
            interruptOnRevoked()
            return
        }
        locationJob?.cancel()
        _state.value = _state.value.copy(current = LocationFix(
            Coordinates(point.latitude, point.longitude), location.accuracy, location.time, location.elapsedRealtimeNanos, false,
            location.bearing.takeIf { location.hasBearing() && it.isFinite() }
        ), locating = false, positionError = null)
        points += point
        segmentPoints.getOrPut(segment) { mutableListOf() } += point
        val s = segment; val order = sequence++
        viewModelScope.launch {
            when (tracks.append(id, s, order, point)) {
                is Outcome.Error -> _state.value = _state.value.copy(error = Failure.STORAGE)
                is Outcome.Success -> _state.value = _state.value.copy(points = points.toList(), segments = segmentSnapshot())
            }
        }
    }

    fun pause() { _state.value.recordingId?.let { pauseInternal(it, interrupted = false) } }
    private fun pauseInternal(id: RecordId, interrupted: Boolean) {
        feed.stop()
        segment++
        segmentPoints[segment] = mutableListOf()
        viewModelScope.launch {
            tracks.setStatus(id, if (interrupted) TrackStatus.INTERRUPTED else TrackStatus.PAUSED)
            _state.value = _state.value.copy(phase = RecordingPhase.PAUSED, message = if (interrupted) "定位中断，已停止采集。" else "记录已暂停。")
        }
    }
    fun resume() {
        val id = _state.value.recordingId ?: return
        segment++
        segmentPoints[segment] = mutableListOf()
        _state.value = _state.value.copy(phase = RecordingPhase.RECORDING, message = "继续记录，新片段不会与上一段连线。")
        subscribe(id)
    }
    fun onAppBackground() {
        clearPosition()
        if (_state.value.phase == RecordingPhase.RECORDING) interruptOnRevoked()
    }

    fun stop() {
        val id = _state.value.recordingId ?: return
        feed.stop()
        viewModelScope.launch {
            val valid = segmentPoints.values.any { hasAtLeastTwoDistinct(it) }
            if (valid) {
                tracks.setStatus(id, TrackStatus.STOPPED, System.currentTimeMillis())
                _state.value = _state.value.copy(phase = RecordingPhase.IDLE, recordingId = null,
                    selectedTrackId = id, error = null, message = "路线已保存，可在下方回看。")
            } else {
                tracks.delete(id)
                _state.value = _state.value.copy(phase = RecordingPhase.IDLE, recordingId = null, error = Failure.LOCATION_UNAVAILABLE,
                    message = "有效位置点不足，路线未保存。", points = emptyList(), segments = emptyList())
            }
        }
    }

    fun interruptOnRevoked() {
        _state.value.recordingId?.let { pauseInternal(it, interrupted = true) }
    }

    fun requestDelete(id: RecordId) { _state.value = _state.value.copy(pendingDeleteId = id) }
    fun cancelDelete() { _state.value = _state.value.copy(pendingDeleteId = null) }
    fun reportDenied() { _state.value = _state.value.copy(error = Failure.DENIED) }
    fun deleteTrack(id: RecordId) {
        viewModelScope.launch {
            when (tracks.delete(id)) {
                is Outcome.Error -> _state.value = _state.value.copy(error = Failure.STORAGE)
                is Outcome.Success -> {
                    val updated = _state.value.copy(pendingDeleteId = null, message = "路线已删除", error = null)
                    _state.value = if (updated.selectedTrackId == id)
                        updated.copy(selectedTrackId = null, points = emptyList(), segments = emptyList())
                    else updated
                }
            }
        }
    }

    fun selectTrack(track: Track) {
        viewModelScope.launch {
            when (val loaded = tracks.get(track.id)) {
                is Outcome.Error -> _state.value = _state.value.copy(error = loaded.reason)
                is Outcome.Success -> _state.value = _state.value.copy(park = null, selectedTrackId = track.id, error = null, message = "正在回看 ${track.displayName()}",
                    points = loaded.value.segments.flatMap { it.points }, segments = loaded.value.segments)
            }
        }
    }
    private fun hasAtLeastTwoDistinct(pts: List<TrackPoint>): Boolean =
        pts.distinctBy { it.latitude to it.longitude }.size >= 2
    private fun segmentSnapshot(): List<TrackSegment> = segmentPoints.entries.sortedBy { it.key }
        .map { TrackSegment(it.key, it.value.toList()) }
        .filter { it.points.isNotEmpty() }
    fun clearError() { _state.value = _state.value.copy(error = null, message = null) }
    override fun onCleared() { feed.stop() }
}

data class MapUiState(
    val park: Park? = null,
    val cameraRevision: Int = 0,
    val positionError: Failure? = null,
    val current: LocationFix? = null,
    val locating: Boolean = false,
    val discoveries: List<Discovery> = emptyList(),
    val tracks: List<Track> = emptyList(),
    val points: List<TrackPoint> = emptyList(),
    val segments: List<TrackSegment> = emptyList(),
    val phase: RecordingPhase = RecordingPhase.IDLE,
    val recordingId: RecordId? = null,
    val selectedTrackId: RecordId? = null,
    val pendingDeleteId: RecordId? = null,
    val error: Failure? = null,
    val message: String? = null,
)


internal fun Track.displayName(): String {
    if (!name.matches(Regex("野外记录 [0-9]+"))) return name
    return java.text.SimpleDateFormat("M月d日 HH:mm · 步行", java.util.Locale.CHINA)
        .format(java.util.Date(startedAt))
}
