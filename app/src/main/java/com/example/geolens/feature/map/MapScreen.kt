package com.example.geolens.feature.map

import android.Manifest
import com.example.geolens.data.preferences.PreferencesStore
import com.example.geolens.feature.explore.PositionStatus
import com.example.geolens.feature.explore.distanceLabel
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.shape.CircleShape
import com.example.geolens.feature.museum.MuseumViewModel
import com.example.geolens.domain.track.TrackSegment
import kotlin.math.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.geolens.domain.discovery.LocationKind
import com.example.geolens.domain.Failure
import com.example.geolens.domain.RecordId
import com.example.geolens.ui.*
import com.example.geolens.ui.theme.*

@Composable
fun MapScreen(viewModel: MapViewModel, preferences: PreferencesStore, onDiscovery: (RecordId) -> Unit, modifier: Modifier, dock: Dp, museum: MuseumViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    val permissions = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (it[Manifest.permission.ACCESS_FINE_LOCATION] == true) viewModel.startRecording()
        else viewModel.reportDenied()
    }
    val readLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (it.values.any { granted -> granted }) viewModel.locateOnce(recenter = true) else viewModel.clearPosition(Failure.DENIED)
    }
    var online by remember { mutableStateOf(preferences.onlineMap()) }
    var amap by remember { mutableStateOf(amapAvailable && preferences.amapEnabled()) }
    var consent by remember { mutableStateOf(false) }
    fun changeMap(useOnline: Boolean, useAmap: Boolean) {
        if (amap && !useAmap) revokeMapConsent(context)
        preferences.onlineMap(useOnline, useAmap)
        amap = useAmap
        online = useOnline && !useAmap
        consent = false
    }
    if (consent) MapConsent(
        onAmap = { changeMap(true, true) },
        onOsm = { changeMap(true, false) },
        onDismiss = { consent = false }
    )
    val idle = state.phase == RecordingPhase.IDLE
    BoxWithConstraints(modifier) {
        val available = maxHeight - dock
        val middle = (190.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)).coerceAtMost(available * .54f)
        if (!amap) {
            FieldMapCanvas(state, onDiscovery, museum, Modifier.fillMaxSize().padding(bottom = (dock + middle - 32.dp).coerceAtLeast(0.dp)), online)
            Row(Modifier.statusBarsPadding().padding(horizontal = gutter, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 8.dp).background(palette.surface.copy(.94f), MaterialTheme.shapes.medium).padding(horizontal = 12.dp).padding(bottom = 6.dp)) {
                    val uri = androidx.compose.ui.platform.LocalUriHandler.current
                    Link(if (online) "切换离线" else "加载在线底图", {
                        if (online) changeMap(false, false) else consent = true
                    }, Mark.Layers)
                    if (online && amapAvailable) Link("使用高德地图", { consent = true }, Mark.Map)
                    if (online) Text("© OpenStreetMap contributors", style = type.labelMedium,
                        modifier = Modifier.clickable { runCatching { uri.openUri("https://www.openstreetmap.org/copyright") } }.padding(bottom = 8.dp))
                    else Note("离线概览 · 联网可查看街道", color = palette.onSurface)
                    state.park?.let { park ->
                        Link(park.name + " · 退出查看", { viewModel.focusPark(null) }, Mark.Pin)
                    }
                    if (state.locating) Note("正在定位…")
                    else if (state.positionError != null) PositionStatus(state)
                    else if (state.current == null && state.park == null) {
                        Link("定位到我", { readLocation.launch(permissions) }, Mark.Locate)
                    }
                }
                Surface(shape = CircleShape, shadowElevation = 4.dp, color = palette.surface.copy(.94f)) {
                    IconButton({ readLocation.launch(permissions) }, enabled = !state.locating,
                        modifier = Modifier.semantics { contentDescription = if (state.locating) "定位中" else "定位一次" }) {
                        Glyph(Mark.Locate, 23.dp, palette.onSurface, filled = true)
                    }
                }
            }
        }
        val panelKey = Triple(state.selectedTrackId, state.recordingId, state.error)
        key(amap) {
            FieldPanel(82.dp, middle, available - WindowInsets.statusBars.asPaddingValues().calculateTopPadding() - 14.dp, dock,
                initial = if (state.error != null) 2 else 1, resetKey = panelKey,
                backdrop = if (!amap) null else { frame ->
                    AmapPane(state, museum, onDiscovery, onPark = viewModel::focusPark,
                        locate = { readLocation.launch(permissions) },
                        offline = { changeMap(false, false) },
                        modifier = frame.padding(bottom = 24.dp))
                }) {
                Text(if (idle) "步行路线" else if (state.phase == RecordingPhase.PAUSED) "路线已暂停" else "正在记录",
                    style = type.headlineSmall)
                if (state.points.isNotEmpty()) {
                    val stats = remember(state.segments) { routeSummary(state.segments) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        Text(java.lang.String.format(java.util.Locale.CHINA, "%.2f km", stats.first / 1000), style = type.headlineMedium)
                        Text("${stats.second / 60} 分钟", style = type.headlineMedium)
                    }
                } else Note("需要精确位置，仅在前台记录。")
                if (idle) state.message?.let { Notice(it) }
                state.error?.let { Notice(it.fieldMessage, true) }
                if (state.error == Failure.DENIED) PermissionSettings()
                if (state.error == Failure.LOCATION_DISABLED) {
                    Link("打开定位设置", {
                        context.startActivity(android.content.Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                    }, Mark.Settings)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (state.phase) {
                        RecordingPhase.IDLE -> Action("记录步行", { permission.launch(permissions) }, Modifier.weight(1f), Mark.Trail)
                        RecordingPhase.RECORDING -> Action("暂停记录", viewModel::pause, Modifier.weight(1f))
                        RecordingPhase.PAUSED -> Action("继续记录", viewModel::resume, Modifier.weight(1f))
                    }
                }
                if (!idle) {
                    Action("停止并保存", viewModel::stop, secondary = true)
                    state.message?.let { Notice(it) }
                }
                Note("双指缩放，拖动平移。步行记录在离开应用时自动暂停。", Modifier.padding(top = 22.dp))
                HorizontalDivider()
                state.current?.coordinates?.let { origin ->
                    PositionStatus(state)
                    state.park?.let { Note(it.name + " · 距你" + it.distanceLabel(origin)) }
                    com.example.geolens.feature.explore.AreaTools(origin)
                }
                Note("绿点为 UNESCO 世界地质公园参考点，点按可查阅资料。仅作探索参考。")
                if (!online && !amap) Note("Natural Earth 陆地和水系概览。放大至街区时仅显示坐标网格与标记。")
                Heading("沿途发现")
                if (state.discoveries.isEmpty()) Note("保存到图鉴时，可以选择附上当前位置。")
                state.discoveries.forEach { discovery ->
                    discovery.location?.let {
                        val label = if (it.kind == LocationKind.REAL_APPROXIMATE) "近似位置" else "已保存地点"
                        IndexRow(Mark.Pin, discovery.analysis.title,
                            "${discovery.source.fieldLabel} · $label · 约 ${it.accuracyMeters.toInt()} m") { onDiscovery(discovery.id) }
                    }
                }
                Heading("历史路线")
                val history = state.tracks.filter { it.id != state.recordingId }
                if (history.isEmpty()) Note("记录一次步行，就能在这里回看路线。")
                else {
                    val total = remember(history) { history.sumOf { routeSummary(it.validSegments).first } }
                    Note(java.lang.String.format(java.util.Locale.CHINA, "累计 %.2f km · %d 条路线", total / 1000, history.size))
                }

                history.forEach { track ->
                    HorizontalDivider()
                    Text(track.displayName(), style = type.titleMedium)
                    if (track.hasValidRoute) {
                        val stats = remember(track) { routeSummary(track.validSegments) }
                        Note(java.lang.String.format(java.util.Locale.CHINA, "%.2f km · %d 分钟 · %d 段",
                            stats.first / 1000, stats.second / 60, track.validSegments.size))
                    } else Note("有效位置点不足")
                    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        if (idle) Link("回看", {
                            viewModel.selectTrack(track)
                        }, Mark.Trail)
                        Link("删除", { viewModel.requestDelete(track.id) }, Mark.Trash, palette.error)
                    }
                }
            }
        }
    }
    state.pendingDeleteId?.let { id ->
        ConfirmSheet("删除这条路线？", "路线与轨迹点会永久删除，独立保存的发现会保留。", "确认删除", "保留",
            { viewModel.deleteTrack(id) }, viewModel::cancelDelete, destructive = true)
    }
}

// Sum only consecutive fixes within a segment, excluding pauses and gaps.
internal fun routeSummary(segments: List<TrackSegment>): Pair<Double, Long> {
    var metres = 0.0
    var nanos = 0L
    for (segment in segments) {
        val points = segment.points
        for (i in 1 until points.size) {
            val a = points[i - 1]
            val b = points[i]
            val dy = Math.toRadians(b.latitude - a.latitude)
            val dx = Math.toRadians((b.longitude - a.longitude + 540) % 360 - 180)
            metres += 6371008.8 * hypot(dx * cos(Math.toRadians(a.latitude)), dy)
            nanos += (b.elapsedNanos - a.elapsedNanos).coerceAtLeast(0L)
        }
    }
    return metres to nanos / 1_000_000_000L
}
