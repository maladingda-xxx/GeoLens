package com.example.geolens.feature.map

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.IntOffset
import com.example.geolens.R
import com.example.geolens.feature.museum.Specimen
import com.example.geolens.feature.museum.MuseumViewModel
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
fun FieldMapCanvas(state: MapUiState, onDiscovery: (RecordId) -> Unit, museum: MuseumViewModel, modifier: Modifier) {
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
    val empty = fix == null && first == null && locations.isEmpty()
    val bg = if (palette.surface == Night) Color(0xFF162625) else Color(0xFFE8F1E8)
    val summary = "本地示意图，${state.points.size} 个轨迹点，${locations.size} 处发现"
    Box(Modifier.fillMaxSize().background(bg)) {
        if (empty) FieldArt(R.drawable.field_terrain, null, Modifier.matchParentSize(),
            alpha = if (palette.surface == Night) .14f else .92f)
    }
    Box(modifier.clip(androidx.compose.ui.graphics.RectangleShape)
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
            if (empty) return@Canvas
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
                drawCircle(Color(0xFF167FFF), 6.dp.toPx(), at)
            }
        }
        if (empty) return@Box
        state.discoveries.take(24).forEach { discovery ->
            val point = discovery.location ?: return@forEach
            key(discovery.id) {
                Box(Modifier.align(Alignment.Center).offset {
                    IntOffset((pan.x + projection.east(point.longitude)).roundToInt(),
                        (pan.y - projection.north(point.latitude) - 29.dp.toPx()).roundToInt())
                }.size(48.dp).clip(MaterialTheme.shapes.medium).background(palette.surface)
                    .clickable { onDiscovery(discovery.id) }.padding(3.dp)) {
                    Specimen(discovery, museum, Modifier.fillMaxSize().clip(MaterialTheme.shapes.small), 160)
                }
            }
        }
        Column(Modifier.align(Alignment.BottomStart).padding(start = 16.dp, bottom = 52.dp).background(bg)) {
            Text("↑ 北", style = type.labelSmall)
            Text(if (distance >= 1000) "约 ${distance / 1000} km" else "约 $distance m", style = type.labelSmall)
            Box(Modifier.size((cellWidth(distance, projection, density)).dp, 2.dp).background(route))
        }
        Box(Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 42.dp).background(palette.surface, MaterialTheme.shapes.small)) {
            Link("复位", { zoom = 1f; pan = Offset.Zero }, Mark.Focus)
        }
    }
}

private fun cellWidth(distance: Int, projection: MapProjection, density: Float) =
    distance * projection.scale / density
