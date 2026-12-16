package com.example.geolens.feature.map

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import com.example.geolens.data.location.Park
import com.example.geolens.data.location.ParkIndex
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

/** Normalised Web Mercator shared by the tiles, tracks, photo markers and hit tests. */
internal class MapProjection(lat: Double, lon: Double, val scale: Float) {
    private fun ordinate(latitude: Double) =
        (1 - asinh(tan(Math.toRadians(latitude.coerceIn(-85.05112878, 85.05112878)))) / PI) / 2
    val world = 40075016.686 * cos(Math.toRadians(lat.coerceIn(-85.0,85.0))) * scale
    val u = (lon + 180) / 360
    val v = ordinate(lat)
    fun east(longitude: Double) = (((longitude + 180) / 360 - u + 1.5) % 1 - .5).times(world).toFloat()
    fun north(latitude: Double) = ((v - ordinate(latitude)) * world).toFloat()

    // Convert a gesture to a geographic centre so pins and the scale bar follow the same latitude.
    fun shifted(dx: Float, dy: Float): MapProjection {
        if (dx == 0f && dy == 0f) return this
        val newV = (v - dy / world).coerceIn(0.0, 1.0)
        val newU = u - dx / world
        val lat = Math.toDegrees(atan(sinh(PI * (1 - 2 * newV))))
        val lon = (newU - floor(newU)) * 360 - 180
        return MapProjection(lat, lon, (world / (40075016.686 * cos(Math.toRadians(lat.coerceIn(-85.0, 85.0))))).toFloat())
    }
}

@Composable
fun FieldMapCanvas(state: MapUiState, onDiscovery: (RecordId) -> Unit, museum: MuseumViewModel, modifier: Modifier, online: Boolean = false) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val parks by produceState(emptyList<Park>()) { value = ParkIndex.load(context) }
    var selection by remember(online) { mutableStateOf<Park?>(null) }
    selection?.let { park ->
        val browser = androidx.compose.ui.platform.LocalUriHandler.current
        ConfirmSheet(park.name, "UNESCO 世界地质公园参考点 · CC BY-SA 4.0\n" + park.tags.joinToString(" · "),
            "查看资料", "关闭", { selection = null; runCatching { browser.openUri(park.url) } }, { selection = null })
    }
    val fix = state.current?.coordinates
    val target = state.park?.point
    val first = state.points.firstOrNull()
    val place = state.discoveries.firstOrNull()?.location
    val lat = target?.latitude ?: first?.latitude ?: fix?.latitude ?: place?.latitude ?: 34.0
    val lon = target?.longitude ?: first?.longitude ?: fix?.longitude ?: place?.longitude ?: 105.0
    val density = LocalDensity.current.density
    var zoom by remember(state.selectedTrackId, state.cameraRevision, lat, lon, online) { mutableFloatStateOf(1f) }
    var shiftFromStart by remember(state.selectedTrackId, state.cameraRevision, lat, lon, online) { mutableStateOf(Offset.Zero) }
    val locations = remember(state.discoveries) {
        state.discoveries.mapNotNull { row -> row.location?.let { row.id to it } }
    }
    val extent = remember(lat, lon, locations, state.points) {
        val unit = MapProjection(lat, lon, 1f)
        fun distance(a: Double, b: Double) = max(abs(unit.north(a)), abs(unit.east(b)))
        maxOf(150f, state.points.maxOfOrNull { distance(it.latitude, it.longitude) } ?: 0f,
            if (state.points.isEmpty()) locations.maxOfOrNull { distance(it.second.latitude, it.second.longitude) } ?: 0f else 0f)
    }
    val empty = target == null && fix == null && first == null && locations.isEmpty()
    val radius = when {
        empty -> 2200000f
        target != null -> if (online) 6000f else 125000f
        fix != null && first == null -> if (online) 1200f else 180000f
        else -> extent
    }
    val projection = MapProjection(lat, lon, density * 116f * zoom / radius)
        .shifted(shiftFromStart.x, shiftFromStart.y)
    val meters = 10.0.pow(floor(log10(90.0 * density / projection.scale))).toInt().coerceAtLeast(1)
    val step = meters * projection.scale
    val factor = when { step * 5 < 90 * density -> 5; step * 2 < 90 * density -> 2; else -> 1 }
    val distance = meters * factor
    val route = palette.primary
    val marker = palette.tertiary
    val bg = if (palette.surface == Night) Color(0xFF162625) else Color(0xFFE8F1E8)
    val names = rememberTextMeasurer(cacheSize = 48)
    val nameStyle = type.labelMedium.copy(color = palette.onSurface)
    val summary = (if (online) "在线底图" else "离线地图") + "，${state.points.size} 个轨迹点，${locations.size} 处发现"
    Box(Modifier.fillMaxSize().background(bg))
    Box(modifier.clip(androidx.compose.ui.graphics.RectangleShape)
        .pointerInput(state.selectedTrackId, state.cameraRevision, lat, lon, online, radius) { detectTransformGestures { focus, shift, scale, _ ->
            val baseWorld = MapProjection(lat, lon, density * 116f / radius).world.toFloat()
            val next = (zoom * scale).coerceIn(max(size.width.toFloat(), 512f * density) / baseWorld, 134217728f * density / baseWorld)
            val anchor = focus - Offset(size.width/2f, size.height/2f)
            val offset = anchor + (shiftFromStart - anchor) * (next / zoom) + shift
            val world = next * baseWorld
            val initial = MapProjection(lat, lon, 1f)
            shiftFromStart = Offset(offset.x % world, offset.y.coerceIn(
                ((initial.v - 1) * world).toFloat(), (initial.v * world).toFloat()))
            zoom = next
        } }
        .pointerInput(locations, parks, projection.scale, projection.u, projection.v) {
            detectTapGestures { tap ->
                val center = Offset(size.width / 2f, size.height / 2f)
                val nearest = locations.map { (id, point) ->
                    val at = center + Offset(projection.east(point.longitude), -projection.north(point.latitude))
                    id to (at - tap).getDistance()
                }.minByOrNull { it.second }
                if (nearest != null && nearest.second <= 24.dp.toPx()) onDiscovery(nearest.first)
                else {
                    fun distanceTo(park: Park) = (center + Offset(projection.east(park.point.longitude),
                        -projection.north(park.point.latitude)) - tap).getDistance()
                    selection = parks.minByOrNull(::distanceTo)?.takeIf { distanceTo(it) <= 20.dp.toPx() }
                }
            }
        }.semantics { contentDescription = summary }) {
        val overview = projection.world / density <= 96000
        if (overview) PhysicalMap(projection)
        if (online) TileLayer(projection, density)
        Canvas(Modifier.matchParentSize()) {
            val origin = center
            fun project(a: Double, b: Double) = origin + Offset(projection.east(b), -projection.north(a))
            val visible = parks.mapNotNull { park ->
                val at = project(park.point.latitude, park.point.longitude)
                if (at.x in 0f..size.width && at.y in 0f..size.height) park to at else null
            }
            val blocked = visible.mapTo(mutableListOf()) { (_, at) -> Rect(at, 8.dp.toPx()) }
            fix?.let { blocked.add(Rect(project(it.latitude, it.longitude), 16.dp.toPx())) }
            var named = 0
            visible.sortedBy { if (it.first == state.park) -1f else (it.second - center).getDistanceSquared() }.forEach { (park, at) ->
                val active = park == state.park
                if (active || (!online && named < 10)) {
                    val label = names.measure(park.name, nameStyle, overflow = TextOverflow.Ellipsis,
                        maxLines = 1, constraints = Constraints(maxWidth = 120.dp.roundToPx()))
                    val width = label.size.width + 10.dp.toPx()
                    val height = label.size.height + 4.dp.toPx()
                    val margin = if (active) 21.dp.toPx() else 9.dp.toPx()
                    val rect = listOf(
                        Offset(at.x - width / 2, at.y - height - margin),
                        Offset(at.x + margin, at.y - height / 2),
                        Offset(at.x - width - margin, at.y - height / 2),
                        Offset(at.x - width / 2, at.y + margin),
                    ).map { Rect(it, androidx.compose.ui.geometry.Size(width, height)) }
                        .firstOrNull { r -> r.left > 0 && r.top > 0 && r.right < size.width &&
                            r.bottom < size.height && blocked.none { it.overlaps(r) } }
                    if (rect != null) {
                        blocked.add(rect.inflate(5.dp.toPx()))
                        drawRoundRect(bg.copy(alpha = .93f), rect.topLeft, rect.size,
                            androidx.compose.ui.geometry.CornerRadius(5.dp.toPx()))
                        drawText(label, topLeft = rect.topLeft + Offset(5.dp.toPx(), 2.dp.toPx()))
                        named++
                    }
                }
                if (active) {
                    drawCircle(Color(0x6614765a), 18.dp.toPx(), at)
                    drawCircle(Color(0xff14765a), 10.dp.toPx(), at)
                }
                drawCircle(Color.White, 6.dp.toPx(), at)
                drawCircle(Color(0xff14765a), 4.5.dp.toPx(), at)
            }
            val grid = route.copy(alpha = if (online || overview) 0f else .12f)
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
        state.discoveries.take(24).forEach { discovery ->
            val point = discovery.location ?: return@forEach
            key(discovery.id) {
                Box(Modifier.align(Alignment.Center).offset {
                    IntOffset(projection.east(point.longitude).roundToInt(),
                        (-projection.north(point.latitude) - 29.dp.toPx()).roundToInt())
                }.size(48.dp).clip(MaterialTheme.shapes.medium).background(palette.surface)
                    .clickable { onDiscovery(discovery.id) }.padding(3.dp)) {
                    Specimen(discovery, museum, Modifier.fillMaxSize().clip(MaterialTheme.shapes.small), 160)
                }
            }
        }
        if (!online && !overview) {
            Text("离线网格 · 缩小查看地理概览", Modifier.align(Alignment.BottomCenter)
                .padding(bottom = 114.dp).background(bg), style = type.labelMedium)
        }
        Column(Modifier.align(Alignment.BottomStart).padding(start = 16.dp, bottom = 52.dp).background(bg)) {
            Text("↑ 北", style = type.labelSmall)
            Text(if (distance >= 1000) "约 ${distance / 1000} km" else "约 $distance m", style = type.labelSmall)
            Box(Modifier.size((cellWidth(distance, projection, density)).dp, 2.dp).background(route))
        }
        Box(Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 42.dp).background(palette.surface, MaterialTheme.shapes.small)) {
            Link("复位", { zoom = 1f; shiftFromStart = Offset.Zero }, Mark.Focus)
        }
    }
}

private fun cellWidth(distance: Int, projection: MapProjection, density: Float) =
    distance * projection.scale / density
