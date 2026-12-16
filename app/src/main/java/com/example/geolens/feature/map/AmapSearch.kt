package com.example.geolens.feature.map

import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import android.widget.Toast
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.amap.api.maps.AMapUtils
import com.amap.api.maps.model.LatLng
import com.amap.api.services.core.AMapException
import com.amap.api.services.core.LatLonPoint
import com.amap.api.services.poisearch.PoiSearchV2
import com.example.geolens.ui.*
import kotlinx.coroutines.*
import java.util.Locale

internal data class Place(val name: String, val point: LatLng, val address: String, val poiId: String? = null)

internal fun goToPlace(context: Context, place: Place) {
    val destination = place.point
    val nativeRoute = "amapuri://route/plan/".toUri().buildUpon()
        .appendQueryParameter("sourceApplication", "GeoLens")
        .appendQueryParameter("dlat", destination.latitude.toString())
        .appendQueryParameter("dlon", destination.longitude.toString())
        .appendQueryParameter("dname", place.name)
        .appendQueryParameter("dev", "0")
        .appendQueryParameter("t", "0")
    place.poiId?.let { nativeRoute.appendQueryParameter("did", it) }
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, nativeRoute.build()).setPackage("com.autonavi.minimap"))
        return
    } catch (_: android.content.ActivityNotFoundException) {
        // The HTTPS route also works on devices without the AMap app.
    }
    val route = "https://uri.amap.com/navigation".toUri().buildUpon()
        .appendQueryParameter("to", listOf(destination.longitude, destination.latitude,
            place.name.replace(',', '，')).joinToString(","))
        .appendQueryParameter("coordinate", "gaode")
        .appendQueryParameter("src", "GeoLens")
        .appendQueryParameter("callnative", "1")
        .build()
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, route))
    } catch (_: android.content.ActivityNotFoundException) {
        Toast.makeText(context, "请安装高德地图或浏览器", Toast.LENGTH_SHORT).show()
    }
}

private suspend fun nearby(context: Context, center: LatLng, term: String): List<Place> =
    withContext(Dispatchers.IO) {
        val query = PoiSearchV2.Query(term, "").apply {
            pageNum = 1
            pageSize = 12
            isDistanceSort = true
        }
        val search = PoiSearchV2(context, query)
        search.bound = PoiSearchV2.SearchBound(LatLonPoint(center.latitude, center.longitude), 30000, true)
        val result = checkNotNull(search.searchPOI())
        result.pois.orEmpty().mapNotNull { item ->
            val point = item.latLonPoint ?: return@mapNotNull null
            val name = item.title?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            Place(name, LatLng(point.latitude, point.longitude), item.snippet.orEmpty(), item.poiId)
        }.sortedBy { AMapUtils.calculateLineDistance(center, it.point) }
    }

@Composable
internal fun AmapSearch(center: LatLng, onPick: (Place) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var term by remember { mutableStateOf("地质公园") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var places by remember { mutableStateOf(emptyList<Place>()) }
    fun submit(text: String) {
        if (busy || text.isBlank()) return
        term = text.trim()
        busy = true
        places = emptyList()
        status = "正在搜索…"
        scope.launch {
            try {
                places = nearby(context, center, term)
                status = if (places.isEmpty()) "附近没有匹配结果，试试其他关键词或移动地图。" else "距地图中心的直线距离"
            } catch (e: CancellationException) {
                throw e
            } catch (e: AMapException) {
                status = "高德搜索失败（" + e.errorCode + "），请检查网络及搜索服务授权后重试。"
            } catch (_: Exception) {
                status = "搜索暂时不可用，请稍后重试。"
            } finally {
                busy = false
            }
        }
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("搜索地图周边") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Note("搜索地图中心 30 km 内的地点，向高德发送关键词和中心坐标。")
                OutlinedTextField(term, { term = it.take(50); places = emptyList(); status = "" },
                    enabled = !busy, singleLine = true, label = { Text("地点或地貌") })
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("地质公园", "峡谷", "溶洞", "瀑布", "火山", "游客中心").forEach { word ->
                        SuggestionChip({ submit(word) }, { Text(word) }, enabled = !busy)
                    }
                }
                if (status.isNotEmpty()) Note(status)
                places.forEach { place ->
                    val km = AMapUtils.calculateLineDistance(center, place.point) / 1000f
                    IndexRow(Mark.Pin, place.name, String.format(Locale.CHINA, "%.1f km  %s", km, place.address)) {
                        onPick(place)
                    }
                }
            }
        }, confirmButton = { TextButton({ submit(term) }, enabled = !busy && term.isNotBlank()) { Text("搜索") } },
        dismissButton = { TextButton(onDismiss) { Text("关闭") } })
}
