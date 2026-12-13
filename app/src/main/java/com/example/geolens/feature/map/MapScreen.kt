package com.example.geolens.feature.map

import android.Manifest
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
import kotlinx.coroutines.launch

@Composable
fun MapScreen(viewModel: MapViewModel, onDiscovery: (RecordId) -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val permissions = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (it[Manifest.permission.ACCESS_FINE_LOCATION] == true) viewModel.startRecording()
        else viewModel.reportDenied()
    }
    val readLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (it.values.any { granted -> granted }) viewModel.locateOnce() else viewModel.reportDenied()
    }
    val idle = state.phase == RecordingPhase.IDLE
    val scroll = rememberScrollState()
    Column(modifier.verticalScroll(scroll).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Title("探索地图")
        Kicker("本地示意图 · 请勿用于导航")
        FieldMapCanvas(state, onDiscovery)
        Note("双指缩放，拖动平移。轻点标记可回看发现。")
        state.message?.let { Notice(it) }
        state.error?.let { Notice(it.fieldMessage, true) }
        if (state.error == Failure.DENIED) PermissionSettings()
        if (state.error == Failure.LOCATION_DISABLED) {
            val context = androidx.compose.ui.platform.LocalContext.current
            Link("打开定位设置", {
                context.startActivity(android.content.Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            }, Mark.Settings)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Action(if (state.locating) "定位中…" else "定位一次", { readLocation.launch(permissions) },
                Modifier.weight(1f), Mark.Pin, secondary = true, enabled = !state.locating)
            when (state.phase) {
                RecordingPhase.IDLE -> Action("记录步行", { permission.launch(permissions) }, Modifier.weight(1f), Mark.Trail)
                RecordingPhase.RECORDING -> Action("暂停记录", viewModel::pause, Modifier.weight(1f))
                RecordingPhase.PAUSED -> Action("继续记录", viewModel::resume, Modifier.weight(1f))
            }
        }
        if (!idle) Action("停止并保存", viewModel::stop, secondary = true)
        Note("步行记录需要精确位置。只有在你开启后才会采集，离开应用自动暂停。")
        HorizontalDivider()
        Heading("沿途发现")
        if (state.discoveries.isEmpty()) Note("保存到图鉴时，可以选择附上当前位置。")
        state.discoveries.forEach { discovery ->
            discovery.location?.let {
                val label = if (it.kind == LocationKind.REAL_APPROXIMATE) "近似位置" else "已保存地点"
                IndexRow(Mark.Pin, discovery.analysis.title,
                    "${discovery.source.fieldLabel} · $label · 约 ${it.accuracyMeters.toInt()} m") { onDiscovery(discovery.id) }
            }
        }
        Heading("步行路线")
        val history = state.tracks.filter { it.id != state.recordingId }
        if (history.isEmpty()) Note("记录一次步行，就能在这里回看路线。")
        val scope = rememberCoroutineScope()
        history.forEach { track ->
            HorizontalDivider()
            Text(track.displayName(), style = type.titleMedium)
            Note(if (track.hasValidRoute) "共 ${track.validSegments.size} 段" else "有效位置点不足")
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                if (idle) Link("回看", {
                    viewModel.selectTrack(track)
                    scope.launch { scroll.scrollTo(0) }
                }, Mark.Trail)
                Link("删除", { viewModel.requestDelete(track.id) }, Mark.Trash, palette.error)
            }
        }
    }
    state.pendingDeleteId?.let { id ->
        ConfirmSheet("删除这条路线？", "路线与轨迹点会永久删除，独立保存的发现会保留。", "确认删除", "保留",
            { viewModel.deleteTrack(id) }, viewModel::cancelDelete, destructive = true)
    }
}
