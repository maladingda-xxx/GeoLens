package com.example.geolens.feature.timeline

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.geolens.domain.evolution.Evolution
import com.example.geolens.domain.evolution.SceneCue
import com.example.geolens.ui.theme.AmberInk
import com.example.geolens.ui.theme.Forest
import com.example.geolens.ui.theme.LocalReducedMotion
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

@Composable
fun GeologyCanvas(evolution: Evolution, position: Float, modifier: Modifier = Modifier) {
    val reduced = LocalReducedMotion.current
    val safePosition = position.coerceIn(0f, (evolution.stages.size - 1).toFloat())
    val stageIndex = floor(safePosition).toInt().coerceAtMost(evolution.stages.lastIndex)
    val stage = evolution.stages[stageIndex]
    val next = evolution.stages.getOrNull(stageIndex + 1)
    val fraction = if (reduced || next == null) 0f else safePosition - stageIndex
    val summary = "地质剖面：${stage.name}。${stage.reconstruction ?: "本阶段展示已审阅的通用事实。"}"
    Canvas(modifier.fillMaxWidth().height(264.dp).semantics { contentDescription = summary }) {
        drawRect(Color(0xFFDBC9A7))
        drawRect(Color(0xFFC9D5C7), size = size.copy(height = size.height * .42f))
        drawCircle(Color(0xFFFFE6B4), size.height * .09f, Offset(size.width * .74f, size.height * .19f))
        repeat(2) { row ->
            val range = Path().apply {
                moveTo(0f, size.height)
                for (i in 0..60) {
                    val ridge = .26f + .07f * row + .04f * sin(i * .16f + row) + .012f * cos(i * .85f)
                    lineTo(size.width * i / 60, size.height * ridge)
                }
                lineTo(size.width, size.height)
                close()
            }
            drawPath(range, if (row == 0) Color(0xFF9DB4A6) else Color(0xFF718B7A))
        }
        val current = shapeValues(stage.sceneCue)
        val target = next?.let { shapeValues(it.sceneCue) } ?: current
        val relief = current.first + (target.first - current.first) * fraction
        val erosion = current.second + (target.second - current.second) * fraction
        val layers = listOf(Color(0xFF435E4C), Color(0xFFCE9C69), Color(0xFFAA6B4B), Color(0xFF694D3B))
        layers.forEachIndexed { index, color ->
            val path = Path().apply {
                moveTo(0f, size.height)

                val steps = 64
                for (i in 0..steps) {
                    val x = size.width * i / steps
                    val wave = sin(i * .16f + index * .35f) * size.height * .025f
                    val ridge = relief * size.height * (.12f + index * .012f)
                    val xRatio = i.toFloat() / steps
                    val cut = if (evolution.title.contains("台地")) ((xRatio - .46f) * 6f).coerceIn(0f, 1f)
                        else (1f - kotlin.math.abs(xRatio - .5f) * 4f).coerceAtLeast(0f)
                    val y = size.height * (.42f + index * .14f) + wave - ridge + erosion * size.height * .19f * cut * (1f - index * .2f)
                    lineTo(x, y)
                }
                lineTo(size.width, size.height); close()
            }
            drawPath(path, color)
            for (line in 1..3) {
                translate(top = line * 5.dp.toPx()) {
                    drawPath(path, Color.White.copy(alpha = .18f), style = Stroke(1.dp.toPx()))
                }
            }

        }
        // Fixed seeds and local coordinates keep particles stable during a drag.
        if (!reduced) {
            repeat(14) { i ->
                val x = size.width * ((i * 37 + stageIndex * 11) % 97) / 97f
                val y = size.height * (.52f + ((i * 17 + stageIndex * 7) % 35) / 100f)
                drawCircle(AmberInk.copy(alpha = .7f), radius = 2.dp.toPx(), center = Offset(x, y))
            }
        }
        drawLine(Forest, Offset(0f, size.height - 1f), Offset(size.width, size.height - 1f), 3f)
    }
}

private fun shapeValues(cue: SceneCue): Pair<Float, Float> = when (cue) {
    SceneCue.DEPOSITION -> .05f to .05f
    SceneCue.LIFT -> .85f to .1f
    SceneCue.EROSION -> .35f to .95f
    SceneCue.PRESENT -> .18f to .65f
    SceneCue.STATIC -> .15f to .1f
}
