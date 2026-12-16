package com.example.geolens.feature.explore

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.dp
import com.example.geolens.data.location.*
import com.example.geolens.domain.*
import com.example.geolens.ui.*
import com.example.geolens.ui.theme.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.geolens.feature.map.MapViewModel
import com.example.geolens.feature.map.MapUiState
import kotlin.math.roundToInt

@Composable
internal fun NearbyParks(map: MapViewModel, onMap: (Park) -> Unit) {
    val state by map.state.collectAsStateWithLifecycle()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.any { it }) map.locateOnce() else map.clearPosition(Failure.DENIED)
    }
    ParkGuide(state = state, onMap = onMap, locate = {
        launcher.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
    })
}

internal fun Park.distanceLabel(origin: Coordinates): String {
    val km = distanceKm(origin)
    return when {
        km < 1 -> "不足 1 km"
        km < 10 -> java.lang.String.format(java.util.Locale.CHINA, "约 %.1f km", km)
        else -> "约 " + km.roundToInt() + " km"
    }
}

@Composable
internal fun PositionStatus(state: MapUiState) {
    val context = LocalContext.current
    val fix = state.current
    when {
        state.locating -> Note("正在获取手机位置…")
        state.positionError == Failure.DENIED -> {
            Note("未获得位置权限，可在系统设置中开启。")
            PermissionSettings()
        }
        state.positionError == Failure.LOCATION_DISABLED -> {
            Note("手机定位已关闭。")
            Link("打开定位设置", {
                context.startActivity(android.content.Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            }, Mark.Settings)
        }
        state.positionError != null -> Note("暂时无法获取位置，请到开阔处重试。")
        fix != null -> {
            val clock = java.text.SimpleDateFormat("HH:mm", java.util.Locale.CHINA).format(java.util.Date(fix.recordedAt))
            Note((if (fix.approximate) "大致位置" else "手机定位") + " · " + clock + " · 精度约 " +
                fix.accuracyMeters.roundToInt().coerceAtLeast(1) + " m")
        }
    }
}

@Composable
internal fun ParkGuide(
    saved: Coordinates? = null, state: MapUiState? = null,
    onMap: ((Park) -> Unit)? = null, locate: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val parks by produceState(emptyList<Park>()) { value = ParkIndex.load(context) }
    if (parks.isEmpty()) return
    var browsing by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf<Park?>(null) }
    val reference = saved ?: state?.current?.coordinates
    val ordered = remember(parks, reference) {
        if (reference != null) parks.sortedBy { it.distanceKm(reference) } else parks
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(if (saved != null) "记录地点周边" else "离我最近的地质公园",
            Modifier.weight(1f), style = type.titleLarge)
        Link(if (browsing) "收起查找" else "查找公园", { browsing = !browsing }, Mark.Book)
    }
    if (state != null) {
        PositionStatus(state)
        if (!state.locating && locate != null) {
            if (reference == null) Note("允许使用大致位置，即可在本机按距离查找。")
            Link(if (reference == null) "定位查找" else "重新定位", locate, Mark.Locate)
        }
    }
    if (reference != null) {
        ordered.take(if (saved == null) 3 else 1).forEach { park ->
            IndexRow(Mark.Pin, park.name, park.distanceLabel(reference)) { chosen = park }
        }
        Note("按园区参考点的直线距离排序，实际路程可能更远。")
        AreaTools(reference)
    }
    Note("UNESCO 世界地质公园 · 名称及主题索引经整理 · CC BY-SA 4.0")
    if (browsing) {
        var term by remember { mutableStateOf("") }
        val results = remember(term, ordered) { ordered.filter { it.matches(term.trim()) } }
        var page by remember(term, ordered) { mutableIntStateOf(0) }
        val pageSize = 6
        androidx.activity.compose.BackHandler { browsing = false }
        OutlinedTextField(term, { term = it.take(60) }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("园名或主题，如砂岩") })
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Note("共 " + results.size + " 处", Modifier.weight(1f))
            if (page > 0) Link("上一页", { page-- })
            if ((page+1)*pageSize < results.size) Link("下一页", { page++ })
        }
        results.drop(page*pageSize).take(pageSize).forEach { park ->
            IndexRow(Mark.Pin, park.name, listOfNotNull(reference?.let(park::distanceLabel),
                park.tags.take(2).joinToString(" · ").ifEmpty { null }).joinToString(" · ")) {
                browsing = false
                chosen = park
            }
        }
    }
    chosen?.let { park ->
        val browser = LocalUriHandler.current
        AlertDialog(onDismissRequest = { chosen = null }, title = { Text(park.name) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (reference != null) Note((if (saved == null) "距你" else "距记录地点") + park.distanceLabel(reference))
                    if (onMap != null) Link("在地图上查看", { chosen = null; onMap(park) }, Mark.Map)
                    if (park.english != park.name) Note(park.english)
                    if (park.tags.isNotEmpty()) {
                        Heading("资料中提到的主题")
                        Text(park.tags.joinToString(" · "))
                    }
                    if (com.example.geolens.BuildConfig.DEBUG) Note("天气与地形使用园区参考点，不使用手机位置。")
                    AreaTools(park.point)
                    Link("阅读 UNESCO 园区资料", { runCatching { browser.openUri(park.url) } }, Mark.Next)
                    Link("CC BY-SA 4.0", { runCatching { browser.openUri("https://creativecommons.org/licenses/by-sa/4.0/") } })
                    Link("目录来源与许可", { runCatching { browser.openUri("https://data.unesco.org/explore/dataset/eg0001/") } })
                }
            }, confirmButton = { TextButton({ chosen = null }) { Text("关闭") } })
    }
}
