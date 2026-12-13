package com.example.geolens.feature.map

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.example.geolens.domain.RecordId
import com.example.geolens.ui.*
import com.example.geolens.ui.theme.*
import kotlin.math.*

/** Local tangent-plane sketch. Scale is pixels per metre. */
internal class MapProjection(private val lat: Double, private val lon: Double, val scale: Float) {
    fun east(longitude: Double) = (((longitude - lon + 540.0) % 360.0 - 180.0) * 111320.0 * cos(Math.toRadians(lat)) * scale).toFloat()
    fun north(latitude: Double) = ((latitude - lat) * 110540.0 * scale).toFloat()
}

@Composable
fun FieldMapCanvas(state: MapUiState, onDiscovery: (RecordId) -> Unit) {
    val fix = state.current?.coordinates
    val first = state.points.firstOrNull()
    val place = state.discoveries.firstOrNull()?.location
    val lat = first?.latitude ?: fix?.latitude ?: place?.latitude ?: 0.0
    val lon = first?.longitude ?: fix?.longitude ?: place?.longitude ?: 0.0
    val density = LocalDensity.current.density
    var zoom by remember(state.selectedTrackId, lat, lon) { mutableFloatStateOf(1f) }
    var pan by remember(state.selectedTrackId, lat, lon) { mutableStateOf(Offset.Zero) }
    val locations = remember(state.discoveries) {
        state.discoveries.mapNotNull { row -> row.location?.let { row.id to it } }
    }
    val extent = remember(lat, lon, locations, state.points, fix) {
        val unit = MapProjection(lat, lon, 1f)
        fun distance(a: Double, b: Double) = max(abs(unit.north(a)), abs(unit.east(b)))
        maxOf(150f, state.points.maxOfOrNull { distance(it.latitude, it.longitude) } ?: 0f,
            locations.maxOfOrNull { distance(it.second.latitude, it.second.longitude) } ?: 0f,
            fix?.let { distance(it.latitude, it.longitude) } ?: 0f)
    }
    val projection = MapProjection(lat, lon, density * 116f * zoom / extent)
    val meters = 10.0.pow(floor(log10(90.0 * density / projection.scale))).toInt().coerceAtLeast(1)
    val step = meters * projection.scale
    val factor = when { step * 5 < 90 * density -> 5; step * 2 < 90 * density -> 2; else -> 1 }
    val distance = meters * factor
    val route = palette.primary
    val marker = palette.tertiary
    val bg = palette.surfaceContainer
    val summary = "本地示意图，${state.points.size} 个轨迹点，${locations.size} 处发现"
    Box(Modifier.fillMaxWidth().height(316.dp).clip(MaterialTheme.shapes.medium).background(bg)
        .pointerInput(Unit) { detectTransformGestures { _, shift, scale, _ ->
            zoom = (zoom * scale).coerceIn(.5f, 16f)
            pan += shift
        } }
        .pointerInput(locations, projection.scale, pan, lat, lon) {
            detectTapGestures { tap ->
                val center = Offset(size.width / 2f, size.height / 2f) + pan
                val nearest = locations.map { (id, point) ->
                    val at = center + Offset(projection.east(point.longitude), -projection.north(point.latitude))
                    id to (at - tap).getDistance()
                }.minByOrNull { it.second }
                if (nearest != null && nearest.second <= 24.dp.toPx()) onDiscovery(nearest.first)
            }
        }.semantics { contentDescription = summary }) {
        Canvas(Modifier.matchParentSize()) {
            val origin = center + pan
            fun project(a: Double, b: Double) = origin + Offset(projection.east(b), -projection.north(a))
            // Decorative contours are confined to the empty state. They never underlay measured data.
            if (fix == null && first == null && locations.isEmpty()) {
                for (i in 0..8) {
                    val contour = androidx.compose.ui.graphics.Path()
                    val d = i * 13.dp.toPx()
                    contour.moveTo(size.width * .48f + d, 0f)
                    contour.cubicTo(size.width * .54f + d, size.height * .30f,
                        size.width * .79f + d, size.height * .12f, size.width + d, size.height * .56f)
                    drawPath(contour, route.copy(alpha = .11f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                }
            }
            val grid = route.copy(alpha = .12f)
            val cell = distance * projection.scale
            var x = origin.x % cell
            while (x < size.width) {
                drawLine(grid, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                x += cell
            }
            var y = origin.y % cell
            while (y < size.height) {
                drawLine(grid, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                y += cell
            }
            state.segments.forEach { segment ->
                var previous: Offset? = null
                segment.points.forEach { point ->
                    val here = project(point.latitude, point.longitude)
                    previous?.let { drawLine(route, it, here, 3.dp.toPx()) }
                    drawCircle(route, 2.dp.toPx(), here)
                    previous = here
                }
            }
            locations.forEach { (_, location) ->
                val at = project(location.latitude, location.longitude)
                drawCircle(marker, 9.dp.toPx(), at)
                drawCircle(bg, 4.dp.toPx(), at)
            }
            fix?.let {
                val at = project(it.latitude, it.longitude)
                drawCircle(route.copy(alpha = .2f), 18.dp.toPx(), at)
                drawCircle(bg, 9.dp.toPx(), at)
                drawCircle(route, 6.dp.toPx(), at)
            }
        }
        Text("↑ 北", Modifier.padding(16.dp).background(bg), color = route, style = type.labelLarge)
        if (fix == null && first == null && locations.isEmpty()) {
            Column(Modifier.align(Alignment.Center).background(bg).padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Glyph(Mark.Pin, 32.dp, route)
                Text("还没有地点", style = type.titleMedium)
                Note("定位一次，或保存带地点的发现")
            }
        }
        Column(Modifier.align(Alignment.BottomStart).padding(12.dp).background(bg)) {
            Text(if (distance >= 1000) "约 ${distance / 1000} km" else "约 $distance m", style = type.labelSmall)
            Box(Modifier.size((cellWidth(distance, projection, density)).dp, 2.dp).background(route))
        }
        Box(Modifier.align(Alignment.BottomEnd).padding(8.dp).background(palette.surface, MaterialTheme.shapes.small)) {
            Link("复位", { zoom = 1f; pan = Offset.Zero }, Mark.Focus)
        }
    }
}

private fun cellWidth(distance: Int, projection: MapProjection, density: Float) =
    distance * projection.scale / density
