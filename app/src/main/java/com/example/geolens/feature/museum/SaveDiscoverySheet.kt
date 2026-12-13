package com.example.geolens.feature.museum

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.geolens.data.discovery.DiscoveryRepository
import com.example.geolens.data.location.CurrentLocationReader
import com.example.geolens.data.media.DraftImageStore
import com.example.geolens.domain.discovery.DiscoveryLocation
import com.example.geolens.domain.discovery.LocationKind
import com.example.geolens.domain.Failure
import com.example.geolens.domain.LocationFix
import com.example.geolens.domain.observation.ObservationSession
import com.example.geolens.domain.Outcome
import com.example.geolens.domain.RecordId
import com.example.geolens.ui.*
import com.example.geolens.ui.fieldMessage
import kotlinx.coroutines.launch

@Composable
fun SaveDiscoverySheet(
    session: ObservationSession,
    repository: DiscoveryRepository,
    drafts: DraftImageStore,
    locationReader: CurrentLocationReader,
    onSaved: (RecordId) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var includeLocation by remember { mutableStateOf(false) }
    var fix by remember { mutableStateOf<LocationFix?>(null) }
    var loadingLocation by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Failure?>(null) }
    fun readOnce() {
        loadingLocation = true
        scope.launch {
            when (val result = locationReader.read()) {
                is Outcome.Error -> { error = result.reason; includeLocation = false }
                is Outcome.Success -> fix = result.value
            }
            loadingLocation = false
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.any { it }) readOnce()
        else { includeLocation = false; loadingLocation = false; error = Failure.DENIED }
    }
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("保存到自然图鉴") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SourceBadge(session.source)
                Note("照片、分析、问答和已有的地貌演变会保存在本机。演示内容会保留来源，不会计入真实成就。")
                Note("附上地点只读取一次位置，不会开启路线记录或发送给在线服务。")
                ToggleRow("附上当前位置", includeLocation, !loadingLocation && !saving) { wanted ->
                    includeLocation = wanted
                    error = null
                    if (!wanted) fix = null
                    else if (locationReader.access() == CurrentLocationReader.Access.NONE) {
                        loadingLocation = true
                        permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                    } else readOnce()
                }
                when {
                    loadingLocation -> Text("正在获取一次定位…")
                    fix != null -> Text(
                        if (fix!!.approximate) "近似位置，仅保存约 ${fix!!.accuracyMeters.toInt()} m 的精度范围；不把它当作精确轨迹。"
                        else "位置精度约 ${fix!!.accuracyMeters.toInt()} m。保存位置不等于允许持续录制或在线发送。",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    includeLocation -> Text("尚未得到位置；保存时不会附地点。", style = MaterialTheme.typography.bodySmall)
                }
                error?.let { Text(it.fieldMessage, color = MaterialTheme.colorScheme.error) }
                if (error == Failure.DENIED) PermissionSettings()
            }
        },
        confirmButton = {
            Action(if (saving) "保存中…" else "确认保存", enabled = !saving && !loadingLocation, onClick = {
                saving = true; error = null
                scope.launch {
                    val draft = when (val found = drafts.findDraft(session.draftMediaId)) {
                        is Outcome.Error -> { error = found.reason; saving = false; return@launch }
                        is Outcome.Success -> found.value
                    }
                    val location = fix?.takeIf { includeLocation }?.let {
                        DiscoveryLocation(it.coordinates.latitude, it.coordinates.longitude, it.accuracyMeters, it.recordedAt,
                            if (it.approximate) LocationKind.REAL_APPROXIMATE else LocationKind.REAL_PRECISE)
                    }
                    when (val result = repository.save(session, draft, location)) {
                        is Outcome.Error -> { error = result.reason; saving = false }
                        is Outcome.Success -> { saving = false; onSaved(result.value.discovery.id) }
                    }
                }
            }, expand = false)
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !saving) { Text("返回观察") } },
    )
}
