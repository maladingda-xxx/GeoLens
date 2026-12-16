package com.example.geolens.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.graphics.withTranslation
import androidx.core.graphics.createBitmap
import android.graphics.*
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.content.FileProvider
import com.example.geolens.domain.Source
import com.example.geolens.domain.observation.Analysis
import kotlinx.coroutines.*
import java.io.File

/** Only the rendered pixels leave this screen. No file path, EXIF, GPS, or conversation. */
@Composable
fun PosterPreview(analysis: Analysis, file: File?, dismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var poster by remember(file, analysis) { mutableStateOf<Bitmap?>(null) }
    var error by remember(file, analysis) { mutableStateOf<String?>(null) }
    var exporting by remember { mutableStateOf(false) }
    LaunchedEffect(file, analysis) {
        poster = withContext(Dispatchers.Default) {
            file?.let { BitmapFactory.decodeFile(it.path) }?.let { photo ->
                try { renderPoster(analysis, photo) } finally { photo.recycle() }
            }
        }
        if (poster == null) error = "照片暂不可用，仍可分享文字。"
    }
    var saved by remember { mutableStateOf(false) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/jpeg")) { uri ->
        val image = poster
        if (uri != null && image != null) {
            exporting = true
            saved = false
            error = null
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        requireNotNull(context.contentResolver.openOutputStream(uri)).use {
                            check(image.compress(Bitmap.CompressFormat.JPEG, 94, it))
                        }
                    }
                    saved = true
                } catch (cancel: CancellationException) { throw cancel }
                catch (_: Exception) { error = "无法保存，请换一个位置重试。" }
                finally { exporting = false }
            }
        }
    }
    fun send(image: Bitmap?) {
        if (exporting) return
        exporting = true
        scope.launch {
            try {
                val send = withContext(Dispatchers.IO) { shareIntent(context, analysis, image) }
                ensureActive()
                context.startActivity(Intent.createChooser(send, "分享发现"))
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { error = "暂时无法分享，请检查可用空间和分享应用后重试。" }
            finally { exporting = false }
        }
    }
    Dialog(onDismissRequest = dismiss) {
        Surface(shape = MaterialTheme.shapes.extraLarge) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("分享发现", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    Link("关闭", dismiss)
                }
                poster?.let { Image(it.asImageBitmap(), "发现海报预览", Modifier.fillMaxWidth().aspectRatio(.75f)) }
                if (poster == null && error == null) Skeleton("正在生成海报…")
                error?.let { Notice(it, true) }
                Note("海报包含照片，请检查画面中的隐私信息。不会附带定位数据和问答。")
                Action(if (exporting) "正在准备…" else "分享海报", { poster?.let { send(it) } },
                    mark = Mark.Share, enabled = poster != null && !exporting)
                if (saved) Notice("海报已保存", mark = Mark.Check)
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    if (poster != null && !exporting) Link("保存图片", { save.launch("GeoLens.jpg") })
                    Link("仅分享文字", { send(null) })
                }
            }
        }
    }
}

internal fun shareIntent(context: Context, result: Analysis, image: Bitmap?): Intent {
    val send = Intent(Intent.ACTION_SEND)
    if (image == null) return send.setType("text/plain").putExtra(Intent.EXTRA_TEXT,
        "GeoLens · ${result.source.fieldLabel}\n${result.title}\n${result.uncertainty}")
    return mediaIntent(context, posterFile(context, image), "image/jpeg")
}

internal fun mediaIntent(context: Context, target: File, mime: String): Intent {
    val send = Intent(Intent.ACTION_SEND)
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.posters", target)
    return send.setType(mime).putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri("GeoLens", uri) }
}

internal fun exportFile(context: Context, extension: String): File {
    val directory = File(context.cacheDir, "posters").apply { mkdirs() }
    val cutoff = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
    directory.listFiles()?.filter { it.isFile && it.lastModified() < cutoff }?.forEach { it.delete() }
    return File.createTempFile("GeoLens-", extension, directory)
}

internal fun posterFile(context: Context, image: Bitmap): File {
    val target = exportFile(context, ".jpg")
    target.outputStream().use { check(image.compress(Bitmap.CompressFormat.JPEG, 94, it)) }
    return target
}

internal fun renderPoster(result: Analysis, photo: Bitmap): Bitmap {
    val output = createBitmap(1080, 1440, Bitmap.Config.ARGB_8888)
    val c = Canvas(output)
    val ink = 0xff123b32.toInt()
    val green = 0xff116b56.toInt()
    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    c.drawColor(0xfff7f6ef.toInt())
    val scale = maxOf(1080f / photo.width, 860f / photo.height)
    val w = photo.width * scale
    val h = photo.height * scale
    c.save()
    c.clipRect(0, 0, 1080, 860)
    c.drawBitmap(photo, null, RectF(540-w/2, 430-h/2, 540+w/2, 430+h/2), paint)
    paint.shader = LinearGradient(0f, 430f, 0f, 860f, 0, 0xc009251e.toInt(), Shader.TileMode.CLAMP)
    c.drawRect(0f, 430f, 1080f, 860f, paint)
    paint.shader = null
    c.restore()
    fun line(text: String, x: Float, y: Float, size: Float, color: Int, bold: Boolean = false) {
        paint.textSize = size
        paint.color = color
        paint.isFakeBoldText = bold
        c.drawText(text, x, y, paint)
    }
    fun block(text: String, top: Float, size: Float, lines: Int, bold: Boolean, color: Int): Int {
        paint.textSize = size
        paint.isFakeBoldText = bold
        paint.color = color
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, 956)
            .setIncludePad(false).setMaxLines(lines).setEllipsize(TextUtils.TruncateAt.END).build()
        c.withTranslation(62f, top) { layout.draw(this) }
        return layout.height
    }
    line("GeoLens", 60f, 797f, 63f, Color.WHITE, true)
    line("地球之眼   /   自然手记", 685f, 792f, 32f, Color.WHITE)
    val label = if (result.source == Source.MOCK) "科普演示 · 非照片鉴定" else result.source.fieldLabel
    line("${result.category.label}     /     $label", 62f, 946f, 34f, green, true)
    val y = 984f + block(result.title, 984f, 68f, 2, true, ink) + 24f
    val body = if (result.source == Source.LOCAL) result.nextObservation else result.clues.first()
    block(body, y, 39f, if (y > 1130f) 2 else 3, false, ink)
    paint.color = 0xffb6c8ba.toInt()
    paint.strokeWidth = 2f
    c.drawLine(62f, 1310f, 1018f, 1310f, paint)
    line("仅供自然观察参考", 62f, 1386f, 30f, green)
    line("G E O L E N S    /    F I E L D   N O T E S", 534f, 1384f, 23f, green, true)
    return output
}
