package com.example.geolens.feature.map

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import com.example.geolens.data.location.FieldNetwork
import kotlin.math.*

@Composable
internal fun TileLayer(projection: MapProjection, density: Float) {
    val service = FieldNetwork.get(LocalContext.current)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val z = log2(projection.world / (256 * density)).roundToInt().coerceIn(0, 19)
        val count = 1 shl z
        val side = projection.world / count
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        val left = projection.u * count - (w*.5) / side
        val top = projection.v * count - (h*.5) / side
        val lastX = ceil(left+w/side).toInt()-1
        val lastY = ceil(top+h/side).toInt()-1
        var retry by remember { mutableIntStateOf(0) }
        var missing = false
        var pending = false
        for (y in max(0, floor(top).toInt())..min(count - 1, lastY)) {
            for (x in floor(left).toInt()..lastX) {
                key(z, x, y) {
                    var failed by remember(retry) { mutableStateOf(false) }
                    val tile by produceState<android.graphics.Bitmap?>(null, z, x, y, retry) {
                        if (value != null) return@produceState
                        kotlinx.coroutines.delay(220)
                        value = service.tile(z, (x % count + count) % count, y)
                        failed = value == null
                    }
                    if (failed) missing = true else if (tile == null) pending = true
                    tile?.let {
                        val bitmap = remember(it) { it.asImageBitmap() }
                        Canvas(Modifier.matchParentSize()) {
                            val px = ((x-left)*side).roundToInt()
                            val py = ((y-top)*side).roundToInt()
                            drawImage(bitmap, dstOffset = IntOffset(px, py),
                                dstSize = IntSize(((x+1-left)*side).roundToInt()-px, ((y+1-top)*side).roundToInt()-py))
                        }
                    }
                }
            }
        }
        if (missing || pending) {
            Surface(Modifier.align(Alignment.BottomCenter).padding(bottom = 110.dp),
                shape = MaterialTheme.shapes.medium, shadowElevation = 2.dp) {
                if (missing) TextButton(onClick = { retry++ }) { Text("部分底图未加载 · 点击重试") }
                else Text("正在加载底图…", Modifier.padding(10.dp), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
