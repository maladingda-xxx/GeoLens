package com.example.geolens.feature.timeline

import android.content.Intent
import androidx.core.graphics.createBitmap
import android.graphics.Bitmap
import android.graphics.Paint
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.example.geolens.domain.Source
import com.example.geolens.domain.evolution.Evolution
import com.example.geolens.ui.*
import java.io.File
import kotlinx.coroutines.*

@Composable
internal fun MovieExport(evolution: Evolution, pause: () -> Unit) {
    var job by remember { mutableStateOf<Job?>(null) }
    var error by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    if (job != null) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        Link("取消生成动图", { job?.cancel() })
    } else {
        Action("分享演变动图", {
            pause()
            error = false
            job = scope.launch(start = CoroutineStart.LAZY) {
                try {
                    val intent = withContext(Dispatchers.Default) {
                        val file = exportFile(context, ".gif")
                        renderMovie(evolution, file)
                        mediaIntent(context, file, "image/gif")
                    }
                    ensureActive()
                    context.startActivity(Intent.createChooser(intent, "分享演变动图"))
                } catch (cancel: CancellationException) { throw cancel }
                catch (_: Exception) { error = true }
                finally { job = null }
            }.also { it.start() }
        }, mark = Mark.Share, secondary = true)
    }
    if (error) Notice("动图未能分享，请检查储存空间和分享应用后重试。", true)
    Note("仅导出带阶段说明的剖面示意，不附照片和位置。")
}

/** The interactive section and the exported animation share the same drawing code. */
internal suspend fun renderMovie(evolution: Evolution, output: File) {
    val width = 480
    val height = 540
    val bitmap = createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val pixels = IntArray(width * height)
    val canvas = Canvas(bitmap.asImageBitmap())
    val scope = CanvasDrawScope()
    val native = android.graphics.Canvas(bitmap)
    val text = TextPaint(Paint.ANTI_ALIAS_FLAG)
    val last = evolution.stages.lastIndex
    val frames = last * 14
    var finished = false
    try {
        output.outputStream().buffered().use { stream ->
            val encoder = SectionGif(stream, width, height)
            for (frame in 0..frames) {
                currentCoroutineContext().ensureActive()
                val position = frame / 14f
                val index = nearestStage(position)
                native.drawColor(0xff102f27.toInt())
                canvas.save()
                canvas.clipRect(0f,0f,480f,410f)
                scope.draw(Density(1f), LayoutDirection.Ltr, canvas, Size(480f,410f)) {
                    drawSection(evolution, position)
                }
                canvas.restore()
                text.color = 0xff8bdec0.toInt()
                native.drawRect(0f,410f,480f * frame / frames,414f,text)
                text.textSize = 17f
                text.isFakeBoldText = false
                val kind = if (evolution.source == Source.MOCK) "科普演示" else "推测性示意"
                native.drawText("GeoLens    /    地球时光机    ·    $kind", 22f, 453f, text)
                text.color = android.graphics.Color.WHITE
                text.textSize = 26f
                text.isFakeBoldText = true
                val name = TextUtils.ellipsize(evolution.stages[index].name, text, 335f, TextUtils.TruncateAt.END)
                native.drawText(name.toString(), 22f, 504f, text)
                text.textSize = 19f
                native.drawText("${index+1} / ${last+1}", 395f, 504f, text)
                bitmap.getPixels(pixels,0,width,0,0,width,height)
                encoder.frame(pixels, when {
                    frame == frames -> 160
                    frame % 14 == 0 -> 80
                    else -> 10
                })
            }
            stream.write(0x3b)
        }
        finished = true
    } finally {
        bitmap.recycle()
        if (!finished) output.delete()
    }
}
