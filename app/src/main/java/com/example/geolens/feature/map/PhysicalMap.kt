package com.example.geolens.feature.map

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.geolens.ui.theme.Night
import com.example.geolens.ui.palette
import java.io.DataInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Natural Earth physical layers, quantized in the same Web Mercator space as the online tiles. */
private object Overview {
    @Volatile private var cached: List<Path>? = null

    suspend fun load(context: Context): List<Path> = cached ?: withContext(Dispatchers.IO) {
        DataInputStream(context.assets.open("physical.bin").buffered()).use { input ->
            List(3) { layer ->
                Path().apply {
                    fillType = PathFillType.EvenOdd
                    repeat(input.readInt()) {
                        val count = input.readInt()
                        moveTo(input.readUnsignedShort().toFloat(), input.readUnsignedShort().toFloat())
                        repeat(count - 1) {
                            lineTo(input.readUnsignedShort().toFloat(), input.readUnsignedShort().toFloat())
                        }
                        if (layer != 2) close()
                    }
                }
            }.also { cached = it }
        }
    }
}

@Composable
internal fun PhysicalMap(projection: MapProjection) {
    val app = LocalContext.current.applicationContext
    val shapes by produceState(emptyList<Path>()) { value = Overview.load(app) }
    val dark = palette.surface == Night
    val water = if (dark) Color(0xff113343) else Color(0xffb7dce6)
    val land = if (dark) Color(0xff30453e) else Color(0xffebefdc)
    val river = if (dark) Color(0xff517c8c) else Color(0xff8ac4d6)
    Canvas(Modifier.fillMaxSize()) {
        if (shapes.isEmpty()) return@Canvas
        val unit = (projection.world / 65535).toFloat()
        drawRect(water)
        val west = (projection.u * projection.world).toFloat()
        val north = (projection.v * projection.world).toFloat()
        val world = projection.world.toFloat()
        for (wrap in -1..1) {
            val left = center.x - west + wrap * world
            if (left >= size.width || left + world <= 0f) continue
            withTransform({
                translate(left, center.y - north)
                scale(unit, unit, Offset.Zero)
            }) {
                drawPath(shapes[0], land)
                drawPath(shapes[1], water)
                drawPath(shapes[2], river, style = Stroke(1.dp.toPx() / unit))
            }
        }
    }
}
