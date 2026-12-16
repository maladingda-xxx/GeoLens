package com.example.geolens.feature.map

import android.content.Context
import android.graphics.*
import androidx.core.graphics.createBitmap
import com.amap.api.maps.AMap
import com.amap.api.maps.CameraUpdateFactory
import com.amap.api.maps.CoordinateConverter
import com.amap.api.maps.model.*
import com.example.geolens.data.location.Park
import com.example.geolens.data.location.ParkIndex
import com.example.geolens.domain.Coordinates
import com.example.geolens.domain.LocationFix
import com.example.geolens.domain.discovery.Discovery
import com.example.geolens.domain.track.TrackSegment
import com.example.geolens.feature.museum.MuseumViewModel
import com.example.geolens.ui.sampledPhoto
import kotlinx.coroutines.*

/** WGS84 stays in storage. Only GPS-derived overlays need conversion. Search hits are already GCJ-02. */
internal class AmapLayers(private val context: Context, val map: AMap) {
    private val density = context.resources.displayMetrics.density
    private val converter = CoordinateConverter(context).from(CoordinateConverter.CoordType.GPS)
    private val converted = android.util.LruCache<Coordinates, LatLng>(8192)
    private val paths = mutableListOf<Polyline>()
    private val photos = mutableListOf<Marker>()
    private val blue = Color.rgb(25, 119, 242)
    private val locationDot by lazy { dot(blue, 19) }
    private val directionDot by lazy { dot(blue, 35, withArrow = true) }
    private var position: Marker? = null
    private var accuracy: Circle? = null
    private var highlight: Marker? = null

    init {
        map.uiSettings.apply {
            isZoomControlsEnabled = false
            isScaleControlsEnabled = true
            isRotateGesturesEnabled = true
            isTiltGesturesEnabled = true
        }
    }

    fun project(point: Coordinates): LatLng = converted.get(point) ?: run {
        val gps = LatLng(point.latitude, point.longitude)
        val result = if (CoordinateConverter.isAMapDataAvailable(point.latitude, point.longitude))
            checkNotNull(converter.coord(gps).convert()) else gps
        converted.put(point, result)
        result
    }

    private fun pin(point: LatLng, icon: BitmapDescriptor, layer: Float, anchor: Float = .5f): Marker =
        map.addMarker(MarkerOptions().position(point).anchor(.5f, anchor).icon(icon).zIndex(layer))

    suspend fun showParks() {
        val icon = dot(Color.rgb(20, 118, 90), 16)
        ParkIndex.load(context).forEachIndexed { index, park ->
            if (index % 16 == 0) yield()
            pin(project(park.point), icon, 2f).setObject(park)
        }
    }

    fun highlight(park: Park?, place: Place?) {
        highlight?.remove()
        highlight = when {
            place != null -> pin(place.point, dot(Color.rgb(201, 89, 22), 27), 6f).apply { setObject(place) }
            park != null -> pin(project(park.point), dot(Color.rgb(20, 118, 90), 27), 6f).apply { setObject(park) }
            else -> null
        }
    }

    fun showFix(fix: LocationFix?) {
        if (fix == null) {
            position?.remove()
            accuracy?.remove()
            position = null
            accuracy = null
            return
        }
        val center = project(fix.coordinates)
        val radius = fix.accuracyMeters.toDouble()
        if (position == null) {
            position = pin(center, locationDot, 4f).apply { setFlat(true) }
            accuracy = map.addCircle(CircleOptions().center(center).radius(radius)
                .fillColor(0x201677ff).strokeColor(0x661677ff).strokeWidth(density))
        } else {
            position?.position = center
            accuracy?.center = center
            accuracy?.radius = radius
        }
        val direction = fix.bearingDegrees
        position?.setIcon(if (direction == null) locationDot else directionDot)
        position?.rotateAngle = -(direction ?: 0f)
    }

    suspend fun showDiscoveries(rows: List<Discovery>, museum: MuseumViewModel) {
        photos.forEach { it.remove() }
        photos.clear()
        val icon = dot(Color.rgb(168, 86, 43), 17)
        rows.forEachIndexed { index, row ->
            val location = row.location ?: return@forEachIndexed
            if (index % 16 == 0) yield()
            val point = project(Coordinates(location.latitude, location.longitude))
            val photo = if (index < 24) museum.mediaFile(row)?.let { sampledPhoto(it, 192) } else null
            val marker = if (photo == null) pin(point, icon, 3f)
                else pin(point, photoIcon(photo), 3f, 1f)
            marker.setObject(row.id)
            photos.add(marker)
        }
    }

    fun showRoute(segments: List<TrackSegment>) {
        val lines = segments.filter { it.points.size >= 2 }
        while (paths.size > lines.size) paths.removeAt(paths.lastIndex).remove()
        lines.forEachIndexed { index, segment ->
            val path = segment.points.map { project(Coordinates(it.latitude, it.longitude)) }
            if (index < paths.size) paths[index].points = path
            else paths.add(map.addPolyline(PolylineOptions().addAll(path).width(5 * density)
                .color(Color.rgb(0, 159, 128))))
        }
    }

    fun focus(state: MapUiState, place: Place?) {
        val first = state.discoveries.firstOrNull()?.location
        val park = state.park
        val fix = state.current
        val update = when {
            place != null -> CameraUpdateFactory.newLatLngZoom(place.point, 15f)
            park != null -> CameraUpdateFactory.newLatLngZoom(project(park.point), 11f)
            state.selectedTrackId != null && state.points.isNotEmpty() -> {
                val bounds = LatLngBounds.builder()
                state.points.forEach { bounds.include(project(Coordinates(it.latitude, it.longitude))) }
                CameraUpdateFactory.newLatLngBounds(bounds.build(), (52 * density).toInt())
            }
            fix != null -> CameraUpdateFactory.newLatLngZoom(project(fix.coordinates), if (fix.approximate) 12f else 15f)
            first != null -> CameraUpdateFactory.newLatLngZoom(project(Coordinates(first.latitude, first.longitude)), 13f)
            else -> CameraUpdateFactory.newLatLngZoom(LatLng(34.0, 105.0), 4f)
        }
        map.moveCamera(update)
    }

    private fun dot(color: Int, dp: Int, withArrow: Boolean = false): BitmapDescriptor {
        val side = (dp * density).toInt()
        val image = createBitmap(side, side)
        val canvas = Canvas(image)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val r = side / 2f
        val radius = if (withArrow) 9.5f * density else r
        if (withArrow) {
            paint.color = color
            canvas.drawPath(Path().apply {
                moveTo(r, 0f)
                lineTo(r - radius, r)
                lineTo(r + radius, r)
                close()
            }, paint)
        }
        paint.color = Color.WHITE
        canvas.drawCircle(r, r, radius, paint)
        paint.color = color
        canvas.drawCircle(r, r, radius - 2.5f * density, paint)
        return BitmapDescriptorFactory.fromBitmap(image)
    }

    private fun photoIcon(photo: Bitmap): BitmapDescriptor {
        val size = (42 * density).toInt()
        val image = createBitmap(size, size)
        val canvas = Canvas(image)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val r = size / 2f
        paint.color = Color.WHITE
        canvas.drawCircle(r, r, r, paint)
        val scale = size.toFloat() / minOf(photo.width, photo.height)
        paint.shader = BitmapShader(photo, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply {
                setScale(scale, scale)
                postTranslate(r - photo.width * scale / 2, r - photo.height * scale / 2)
            })
        }
        canvas.drawCircle(r, r, r - 3 * density, paint)
        return BitmapDescriptorFactory.fromBitmap(image)
    }
}
