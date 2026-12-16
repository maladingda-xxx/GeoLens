package com.example.geolens.feature.explore

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.example.geolens.BuildConfig
import com.example.geolens.data.location.*
import com.example.geolens.domain.Coordinates
import com.example.geolens.ui.*
import kotlinx.coroutines.*
import kotlin.math.*

/** Public Open-Meteo endpoints for non-commercial field tests only. */
@Composable
internal fun AreaTools(point: Coordinates) {
    if (!BuildConfig.DEBUG) return
    key(point) {
        val service = FieldNetwork.get(LocalContext.current)
        val scope = rememberCoroutineScope()
        var pending by remember { mutableStateOf<String?>(null) }
        var message by remember { mutableStateOf<String?>(null) }
        var weather by remember { mutableStateOf<Conditions?>(null) }
        var relief by remember { mutableStateOf<Relief?>(null) }
        var busy by remember { mutableStateOf(false) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Link("当地天气", { if (!busy) pending = "天气" })
            Link("三维地形", { if (!busy) pending = "地形" }, Mark.Layers)
        }
        pending?.let { kind ->
            val forecast = kind == "天气"
            val area = if (forecast) "经纬度将取整到 0.1°" else "中心经纬度将取整到 0.01°，查询周围 81 个高程点"
            ConfirmSheet("查询" + kind + "？", "本次仅向 Open-Meteo 发送区域坐标。" + area + "，不含照片和轨迹。", "查询", "取消", {
                pending = null
                busy = true
                message = null
                scope.launch {
                    try {
                        if (forecast) weather = service.weather(point) else relief = service.relief(point)
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { message = "暂时无法获取" + kind + "，可稍后重试。" }
                    finally { busy = false }
                }
            }, { pending = null })
        }
        if (busy) Note("正在查询…")
        message?.let { Notice(it, true) }
        weather?.let {
            val time = java.text.SimpleDateFormat("M/d HH:mm", java.util.Locale.CHINA).format(java.util.Date(it.observedAt))
            Note("气温 ${it.celsius} °C · 风速 ${it.windKmh} km/h\n设备时间 $time · 模型估计")
        }
        relief?.let { TerrainMesh(it) }
        if (weather != null || relief != null) {
            val browser = LocalUriHandler.current
            Link("Open-Meteo · CC BY 4.0", { runCatching { browser.openUri("https://open-meteo.com/") } })
        }
    }
}

@Composable
private fun TerrainMesh(grid: Relief) {
    val lo = grid.heights.min().roundToInt()
    val hi = grid.heights.max().roundToInt()
    val range = max(20f, (hi-lo).toFloat())
    var azimuth by remember { mutableFloatStateOf(.53f) }
    val n = grid.side
    Canvas(Modifier.fillMaxWidth().aspectRatio(1.38f)
        .semantics { contentDescription = "三维地形，横向拖动旋转，最低 $lo 米，最高 $hi 米" }
        .pointerInput(Unit) { detectDragGestures { change, delta ->
            change.consume()
            azimuth += delta.x / size.width * 4f
        } }) {
        val c = cos(azimuth)
        val s = sin(azimuth)
        val step = size.width * .63f / (n-1)
        val level = grid.heights.map { (it.toFloat()-lo)/range }
        fun ground(i: Int): Offset {
            val x = i%n - (n-1)/2f
            val z = i/n - (n-1)/2f
            return Offset(x*c-z*s, z*c+x*s)
        }
        val points = level.indices.map { i ->
            val p = ground(i)
            Offset(center.x + p.x*step, size.height*.65f + p.y*step*.5f - level[i]*size.height*.31f)
        }
        level.indices.filter { it%n < n-1 && it/n < n-1 }.sortedBy { ground(it).y }.forEach { i ->
            val corners = listOf(i, i+1, i+n+1, i+n)
            val shape = Path().apply {
                moveTo(points[i].x, points[i].y)
                corners.drop(1).forEach { lineTo(points[it].x, points[it].y) }
                close()
            }
            val h = corners.sumOf { level[it].toDouble() }.toFloat()/4
            drawPath(shape, lerp(Color(0xff145b64), Color(0xffe6c183), h.coerceIn(0f,1f)))
            drawPath(shape, Color.White.copy(alpha=.4f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
        }
    }
    Note("采样高程 $lo 至 $hi m · 横滑旋转\n约 4.4 km 见方，纵向夸张。Copernicus DEM GLO-90 · 非测绘用途")
}
