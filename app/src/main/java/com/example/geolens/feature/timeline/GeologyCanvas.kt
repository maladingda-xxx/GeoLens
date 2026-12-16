package com.example.geolens.feature.timeline

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.semantics.*
import com.example.geolens.domain.evolution.*
import kotlin.math.*

/** Continuous educational section, independent of camera geometry or physical time. */
private data class Profile(val lift: Float, val incision: Float, val width: Float)
private fun profile(cue: SceneCue) = when (cue) {
    SceneCue.DEPOSITION -> Profile(0f, .015f, .06f)
    SceneCue.LIFT -> Profile(.96f, .07f, .075f)
    SceneCue.EROSION -> Profile(1f, .74f, .14f)
    SceneCue.PRESENT -> Profile(.94f, 1f, .245f)
    SceneCue.STATIC -> Profile(.54f, .18f, .1f)
}

private val strata = listOf(0xff633729, 0xff984d35, 0xffb56642, 0xfff4bb78, 0xffa44831,
    0xffd8854d, 0xffe3a965, 0xffa45738, 0xffe6a761, 0xffffd28b).map { Color(it) }

@Composable
fun GeologyCanvas(evolution: Evolution, position: Float, modifier: Modifier = Modifier) {
    val stage = evolution.stages[nearestStage(position)]
    val mesa = listOf("台地", "岩壁", "瀑布").any { it in evolution.title }
    val valley = listOf("河", "谷").any { it in evolution.title }
    Canvas(modifier.semantics { contentDescription = "地质剖面示意，${stage.name}" }) {
        drawSection(evolution, position, mesa, valley)
    }
}

internal fun DrawScope.drawSection(evolution: Evolution, position: Float,
    mesa: Boolean = listOf("台地", "岩壁", "瀑布").any { it in evolution.title },
    valley: Boolean = listOf("河", "谷").any { it in evolution.title },
) {
    val profiles = evolution.stages.map { profile(it.sceneCue) }
    val i = position.toInt()
    val a = profiles[i]
    val b = profiles.getOrElse(i+1) { a }
    val t = position - i
    val lift = a.lift + (b.lift - a.lift) * t
    val cut = a.incision + (b.incision - a.incision) * t
    val width = a.width + (b.width - a.width) * t
    val w = size.width
    val h = size.height
    val unit = size.minDimension
    val terrain = Path()
    fun surface(y: (Float) -> Float) {
        terrain.reset()
        terrain.moveTo(0f,h)
        for (j in 0..160) terrain.lineTo(j*w/160f, h*y(j/160f))
        terrain.lineTo(w,h)
        terrain.close()
    }
    drawRect(Brush.verticalGradient(listOf(Color(0xff174b57), Color(0xff90b6a6),
        Color(0xffffdc99)), endY = .46f*h))
    val sun = Offset(w*(.78f - cut*.08f), h*(.19f - .046f*lift))
    drawCircle(Brush.radialGradient(listOf(Color(0x66ffeab1), Color.Transparent), sun, unit*.3f), unit*.3f, sun)
    drawCircle(Color(0xffffe6ad), unit*.065f, sun)
    val distant = listOf(Color(0xff91a997), Color(0xff588781), Color(0xff285b5d), Color(0xff143f42))
    distant.forEachIndexed { row, color ->
        surface { x ->
            val p = x*12f + row*3.32f
            val peak = abs(sin(p*.55f) + sin(p*1.2f)*.37f + sin(p*4.3f)*.12f + cos(p*15f)*.052f)
            .345f + .05f*row - (.056f + .046f*lift)*peak - lift*.066f
        }
        drawPath(terrain, color)
    }
    fun fold(x: Float) = .014f*sin(x*11f + lift) + .007f*sin(x*21f) + lift*.05f*(x-.4f)
    fun base(x: Float) = .54f - lift*.191f + fold(x)
    fun gap(x: Float): Float {
        if (!mesa && !valley) return cut * (.12f + .025f * sin(x * 16f))
        val d = if (mesa) (.69f - cut*.21f - x) else abs(x - .5f)
        val slope = (1f - d/width).coerceIn(0f, 1f)
        return (slope*.72f + floor(slope*6f)*.046f) * cut * .334f
    }
    fun section(x: Float) = base(x) + gap(x) + .003f*sin(124f*x)
    // A winding surface channel narrows toward the distant ridge and meets the cut face.
    val level = section(.5f)
    val waterWidth = .025f + .135f*(1f-lift)
    if (valley) {
        val start = min(.418f - lift*.083f, level-.03f)
        fun bank(p: Float, side: Float): Offset {
            val bend = sin(p*10f)*(.014f+.036f*cut)*sin(p*PI.toFloat())
            val x = .5f + bend + side*(.003f + waterWidth*p*p)
            return Offset(x*w,(start + p*(level-start))*h)
        }
        val stream = Path()
        stream.moveTo(.5f*w, start*h)
        for (j in 0..60) bank(j/60f, -1f).let { stream.lineTo(it.x, it.y) }
        for (j in 60 downTo 0) bank(j/60f, 1f).let { stream.lineTo(it.x, it.y) }
        stream.close()
        drawPath(stream, Brush.verticalGradient(listOf(Color(0xffc0dcd0),Color(0xff169e9d)),
            startY = start*h, endY = level*h))
        repeat(12) {
            val p = (it+5)/17f
            drawLine(Color(0x90f5ffdf), bank(p,-.65f),bank(p,.12f),unit*.002f)
        }
    }
    surface(::section)
    val top = Path().apply { addPath(terrain) }
    clipPath(top) {
        drawRect(Color(0xff663027))
        strata.forEachIndexed { row, color ->
            val depth = (9 - row)*.074f
            surface { x -> base(x) + depth + .006f*sin(row*7f+x*17f) }
            // Paint only the band between two bedding planes.
            for (j in 160 downTo 0) {
                val x = j/160f
                if (j == 160) terrain.moveTo(w,h)
                terrain.lineTo(w*x,h*(base(x) + depth + .076f + .006f*sin((row-1)*7f+x*17f)))
            }
            terrain.lineTo(0f,h)
            terrain.close()
            terrain.fillType = PathFillType.EvenOdd
            drawPath(terrain, color)
            repeat(3) { line ->
                val vein = Path()
                for (j in 0..80) {
                    val x = j/80f
                    val y = h*(base(x) + depth + .016f*(line+1) + .006f*sin(row*7f+x*17f) + .002f*cos(x*89f+line))
                    if (j == 0) vein.moveTo(0f,y) else vein.lineTo(x*w,y)
                }
                drawPath(vein, Color(0x50ffdda1), style = Stroke(unit*.0022f))
            }
        }
        repeat(330) { j ->
            val x = (j*157%337)/337f
            val y = base(x) + (j*61%281)/420f
            drawLine(Color(0x55fff1c0), Offset(x*w,y*h), Offset((x+.002f+(j%6)*.002f)*w,y*h),
                unit*.0024f, StrokeCap.Round)
        }
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0xb51b1219)), startY = h*.58f))
    }
    drawPath(top, Color(0xffffdb92), style = Stroke(unit*.006f))
    if (valley) {
        val center = level
        val water = Path()
        val poolWidth = waterWidth
        water.moveTo((.5f-poolWidth)*w, center*h)
        water.quadraticTo(.5f*w,(center+.033f)*h,(.5f+poolWidth)*w,center*h)
        water.close()
        drawPath(water, Color(0xff43c5b6))
        drawLine(Color(0xffcefff1), Offset((.5f-poolWidth)*w,center*h), Offset((.5f+poolWidth)*w,center*h),unit*.004f)
    }
}
