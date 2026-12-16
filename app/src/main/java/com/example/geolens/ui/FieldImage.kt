package com.example.geolens.ui

import android.graphics.BitmapFactory
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.ui.platform.LocalResources
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.example.geolens.R
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal suspend fun sampledPhoto(source: File, maxDimension: Int): Bitmap? =
    withContext(Dispatchers.IO) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(source.absolutePath, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxDimension) sample *= 2
        BitmapFactory.decodeFile(source.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
    }

@Composable
fun FieldImage(file: File?, contentDescription: String, modifier: Modifier = Modifier, maxDimension: Int = 1600, scale: ContentScale = ContentScale.Crop, markCrop: Boolean = false) {
    var bitmap by remember(file) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    var loaded by remember(file, maxDimension) { mutableStateOf(false) }
    LaunchedEffect(file, maxDimension) {
        bitmap = file?.let { source ->
            sampledPhoto(source, maxDimension)?.asImageBitmap()
        }
        loaded = true
    }
    if (!loaded) Skeleton(null, modifier)
    else if (bitmap != null) {
        val image = bitmap!!
        val overlay = if (!markCrop) Modifier else Modifier.drawWithContent {
            drawContent()
            val side = minOf(size.width / image.width, size.height / image.height) * minOf(image.width, image.height)
            val left = (size.width-side)/2
            val top = (size.height-side)/2
            val shade = Color.Black.copy(alpha = .38f)
            drawRect(shade, size = Size(left, size.height))
            drawRect(shade, Offset(left+side, 0f), Size(left, size.height))
            drawRect(shade, Offset(left, 0f), Size(side, top))
            drawRect(shade, Offset(left, top+side), Size(side, top))
            drawRect(Color.White.copy(alpha = .84f), Offset(left, top), Size(side,side), style = Stroke(1.dp.toPx()))
        }
        Image(image, contentDescription, modifier.then(overlay), contentScale = scale)
    }
    else Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        Text("照片暂不可用", style = MaterialTheme.typography.bodyMedium)
    }
}

// Only bundled, density-independent artwork belongs in this cache. User photos stay scoped to their screen.
private val art = object : LruCache<Pair<Int, Int>, Bitmap>(16 * 1024 * 1024) {
    override fun sizeOf(key: Pair<Int, Int>, value: Bitmap) = value.allocationByteCount
}

// All five guide tiles can enter composition at once. Share the decode without
// blocking main-thread cache reads or serializing the unrelated hero image.
private val guideDecode = Mutex()

// The bundled guide has three squares above two full-width landscapes.
enum class GuidePhoto(val column: Int, val row: Int) {
    FERN(0, 0), SANDSTONE(1, 0), CONE(2, 0), BEND(0, 1), MESA(0, 2),
}

@Composable
fun GuideImage(photo: GuidePhoto, modifier: Modifier, alpha: Float = 1f) {
    val atlas = rememberArt(R.drawable.field_guide, 1)
    if (atlas == null) Box(modifier)
    else {
        val painter = remember(atlas, photo) {
            val cell = atlas.width / 3
            // Inset the cut by two pixels to keep adjacent photos out of filtering.
            BitmapPainter(atlas.asImageBitmap(), IntOffset(cell * photo.column + 2, cell * photo.row + 2),
                IntSize((if (photo.row == 0) cell else atlas.width) - 4, cell - 4))
        }
        Image(painter, null, modifier, contentScale = ContentScale.Crop, alpha = alpha)
    }
}

@Composable
fun FieldArt(
    @DrawableRes resource: Int, description: String?, modifier: Modifier,
    alpha: Float = 1f, sample: Int = 1,
) {
    val photo = rememberArt(resource, sample)
    if (photo != null) Image(photo.asImageBitmap(), description, modifier, contentScale = ContentScale.Crop, alpha = alpha)
    else Box(modifier)
}

@Composable
private fun rememberArt(@DrawableRes resource: Int, sample: Int): Bitmap? {
    val resources = LocalResources.current
    val cacheKey = remember(resource, sample) { resource to sample }
    return key(cacheKey) {
        val cached = remember { art.get(cacheKey) }
        val bitmap by produceState(cached, cacheKey) {
            if (cached == null) value = withContext(Dispatchers.IO) {
                fun decode(): Bitmap? {
                    val options = BitmapFactory.Options().apply { inSampleSize = sample }
                    return BitmapFactory.decodeResource(resources, resource, options)?.also { art.put(cacheKey, it) }
                }
                if (resource == R.drawable.field_guide) guideDecode.withLock { art.get(cacheKey) ?: decode() }
                else decode()
            }
        }
        bitmap
    }
}
