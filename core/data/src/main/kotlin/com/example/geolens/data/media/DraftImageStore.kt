package com.example.geolens.data.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.system.StructStat
import androidx.exifinterface.media.ExifInterface
import com.example.geolens.domain.Failure
import com.example.geolens.domain.Outcome
import com.example.geolens.domain.RecordId
import com.example.geolens.domain.newId
import com.example.geolens.domain.parseId
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Stores only app-private, disposable media. Imports never modify or delete their sources. */
interface DraftMedia {
    suspend fun findDraft(id: RecordId): Outcome<File>
    suspend fun deleteDraft(id: RecordId): Outcome<Unit> = Outcome.Success(Unit)
}

class DraftImageStore(context: Context, private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO) : DraftMedia {
    private val appContext = context.applicationContext

    /** Creates an empty CameraX output file; the caller must discard it after capture or failure. */
    suspend fun createCameraTempFile(): Outcome<File> = produce { track ->
        val file = File(requireDirectory(), "camera-${newId()}.jpg")
        if (!file.createNewFile()) fail(Failure.STORAGE)
        track(file)
        file
    }

    /** Removes only a store-issued camera file, including after an unsuccessful capture. */
    suspend fun discardCameraTempFile(file: File): Outcome<Unit> = onIo {
        val id = file.name.takeIf { it.startsWith("camera-") && it.endsWith(".jpg") }
            ?.removePrefix("camera-")?.removeSuffix(".jpg")?.let(::parseId)
            ?: fail(Failure.INVALID_INPUT)
        val root = directory(create = false) ?: return@onIo
        if (file != File(root, "camera-$id.jpg")) fail(Failure.INVALID_INPUT)
        deleteRegularFile(file)
    }

    suspend fun importUri(uri: Uri): Outcome<RecordId> = importImage {
        if (uri.scheme != "content") fail(Failure.INVALID_IMAGE)
        appContext.contentResolver.openInputStream(uri) ?: fail(Failure.INVALID_IMAGE)
    }

    /** Import after capture has completed. The caller retains ownership of the input file. */
    suspend fun importFile(file: File): Outcome<RecordId> = importImage {
        val info = stat(file) ?: fail(Failure.INVALID_IMAGE)
        if (!OsConstants.S_ISREG(info.st_mode)) fail(Failure.INVALID_IMAGE)
        if (info.st_size > MAX_INPUT_BYTES) fail(Failure.IMAGE_TOO_LARGE)
        FileInputStream(file)
    }

    suspend fun importAsset(assetPath: String): Outcome<RecordId> = importImage {
        if ('\\' in assetPath || assetPath.split('/').any { it.isEmpty() || it == "." || it == ".." }) {
            fail(Failure.INVALID_IMAGE)
        }
        appContext.assets.open(assetPath)
    }

    /** Only committed JPEGs can be restored; the cache may have been evicted. */
    override suspend fun findDraft(id: RecordId): Outcome<File> = onIo {
        val root = directory(create = false) ?: fail(Failure.NOT_FOUND)
        val file = draftFile(root, id)
        val info = stat(file) ?: fail(Failure.NOT_FOUND)
        if (!OsConstants.S_ISREG(info.st_mode) || info.st_size !in 1L..MAX_OUTPUT_BYTES.toLong()) {
            fail(Failure.STORAGE)
        }
        file
    }

    /** Idempotent when the cache has already been removed. */
    override suspend fun deleteDraft(id: RecordId): Outcome<Unit> = onIo {
        directory(create = false)?.let { deleteRegularFile(draftFile(it, id)) }
    }

    private suspend fun importImage(open: () -> InputStream): Outcome<RecordId> = produce { track ->
        // Serialize the bitmap-heavy work across callers, but allow cancellation while queued.
        importMutex.withLock {
            val id = newId()
            val root = requireDirectory()
            val staged = File.createTempFile("input-", ".part", root)
            try {
                stageInput(open, staged)
                val pending = File.createTempFile("output-", ".part", root)
                try {
                    val bitmap = decodeNormalized(staged)
                    try {
                        encode(bitmap, pending)
                    } finally {
                        bitmap.recycle()
                    }
                    currentCoroutineContext().ensureActive()
                    val target = draftFile(root, id)
                    if (stat(target) != null) fail(Failure.STORAGE)
                    // Publication is atomic: the final name never exposes a partial JPEG.
                    Os.rename(pending.path, target.path)
                    track(target)
                    id
                } finally {
                    removeTemporary(pending)
                }
            } finally {
                removeTemporary(staged)
            }
        }
    }

    private suspend fun stageInput(open: () -> InputStream, staged: File) {
        val coroutine = currentCoroutineContext()
        coroutine.ensureActive()
        readSource(open).use { input ->
            FileOutputStream(staged).use { output ->
                val buffer = ByteArray(32 * 1024)
                var total = 0
                while (true) {
                    coroutine.ensureActive()
                    // One extra byte distinguishes an exact-limit image from an oversized one.
                    val count = readSource { input.read(buffer, 0, minOf(buffer.size, MAX_INPUT_BYTES - total + 1)) }
                    if (count == -1) break
                    if (count <= 0) fail(Failure.INVALID_IMAGE)
                    if (count > MAX_INPUT_BYTES - total) fail(Failure.IMAGE_TOO_LARGE)
                    output.write(buffer, 0, count)
                    total += count
                }
                if (total == 0) fail(Failure.INVALID_IMAGE)
            }
        }
    }

    private suspend fun decodeNormalized(staged: File): Bitmap {
        val coroutine = currentCoroutineContext()
        coroutine.ensureActive()
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        FileInputStream(staged).use { BitmapFactory.decodeStream(it, null, bounds) }
        val width = bounds.outWidth
        val height = bounds.outHeight
        val mime = bounds.outMimeType ?: fail(Failure.INVALID_IMAGE)
        if (width <= 0 || height <= 0) fail(Failure.INVALID_IMAGE)
        if (maxOf(width, height) > MAX_SOURCE_EDGE || width.toLong() * height > MAX_SOURCE_PIXELS) {
            fail(Failure.IMAGE_TOO_LARGE)
        }

        var sample = 1
        while (!fitsDecode((width + sample - 1) / sample, (height + sample - 1) / sample)) sample *= 2
        coroutine.ensureActive()
        val orientation = if (ExifInterface.isSupportedMimeType(mime)) {
            FileInputStream(staged).use { input ->
                try {
                    ExifInterface(input).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
                } catch (_: IOException) {
                    fail(Failure.INVALID_IMAGE)
                }
            }
        } else {
            ExifInterface.ORIENTATION_NORMAL
        }
        coroutine.ensureActive()
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inScaled = false
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = FileInputStream(staged).use { BitmapFactory.decodeStream(it, null, options) }
            ?: fail(Failure.INVALID_IMAGE)
        try {
            coroutine.ensureActive()
            if (!fitsDecode(decoded.width, decoded.height)) fail(Failure.IMAGE_TOO_LARGE)
            return normalize(decoded, orientation)
        } finally {
            decoded.recycle()
        }
    }

    private fun fitsDecode(width: Int, height: Int): Boolean =
        maxOf(width, height) <= MAX_DECODE_EDGE && width.toLong() * height <= MAX_DECODE_PIXELS

    private fun normalize(source: Bitmap, orientation: Int): Bitmap {
        val edge = maxOf(source.width, source.height)
        val width = (source.width * minOf(edge, MAX_OUTPUT_EDGE) / edge).coerceAtLeast(1)
        val height = (source.height * minOf(edge, MAX_OUTPUT_EDGE) / edge).coerceAtLeast(1)
        val swapAxes = orientation in ExifInterface.ORIENTATION_TRANSPOSE..ExifInterface.ORIENTATION_ROTATE_270
        val matrix = Matrix().apply {
            setValues(exifTransform(orientation, source.width, source.height, width, height))
        }
        val bitmap = Bitmap.createBitmap(
            if (swapAxes) height else width,
            if (swapAxes) width else height,
            Bitmap.Config.ARGB_8888,
        )
        var complete = false
        try {
            Canvas(bitmap).apply {
                drawColor(Color.WHITE)
                drawBitmap(source, matrix, Paint(Paint.FILTER_BITMAP_FLAG))
            }
            complete = true
            return bitmap
        } finally {
            if (!complete) bitmap.recycle()
        }
    }

    private suspend fun encode(bitmap: Bitmap, file: File) {
        val coroutine = currentCoroutineContext()
        for (quality in JPEG_QUALITIES) {
            coroutine.ensureActive()
            FileOutputStream(file).use { output ->
                val bounded = JpegOutput(output)
                val encoded = bitmap.compress(Bitmap.CompressFormat.JPEG, quality, bounded)
                coroutine.ensureActive()
                bounded.writeError?.let { throw it }
                if (!encoded) fail(Failure.STORAGE)
                if (bounded.exceeded) return@use
                if (bounded.bytesWritten == 0) fail(Failure.STORAGE)
                // Best-effort durability for cache: sync complete bytes before the rename.
                output.fd.sync()
                return
            }
        }
        fail(Failure.IMAGE_TOO_LARGE)
    }

    private suspend fun <T> produce(block: suspend ((File) -> Unit) -> T): Outcome<T> {
        var created: File? = null
        var delivered = false
        try {
            val result = onIo { block { created = it } }
            delivered = result is Outcome.Success
            return result
        } finally {
            // withContext can discard a successful result on the way back to a cancelled caller.
            if (!delivered) created?.let { file ->
                withContext(ioDispatcher + NonCancellable) { removeTemporary(file) }
            }
        }
    }

    private suspend fun <T> onIo(block: suspend () -> T): Outcome<T> = withContext(ioDispatcher) {
        val result = try {
            Outcome.Success(block())
        } catch (error: MediaFailure) {
            Outcome.Error(error.reason)
        } catch (_: IOException) {
            Outcome.Error(Failure.STORAGE)
        } catch (_: ErrnoException) {
            Outcome.Error(Failure.STORAGE)
        } catch (_: SecurityException) {
            Outcome.Error(Failure.STORAGE)
        }
        ensureActive()
        result
    }

    private fun requireDirectory(): File = directory(create = true) ?: fail(Failure.STORAGE)

    private fun directory(create: Boolean): File? {
        val cache = appContext.cacheDir ?: fail(Failure.STORAGE)
        val root = File(cache.canonicalFile, "geolens-drafts")
        if (create && stat(root) == null) {
            try {
                Os.mkdir(root.path, OsConstants.S_IRWXU)
            } catch (error: ErrnoException) {
                if (error.errno != OsConstants.EEXIST) throw error
            }
        }
        val info = stat(root) ?: return null
        if (!OsConstants.S_ISDIR(info.st_mode)) fail(Failure.STORAGE)
        return root
    }

    private fun draftFile(root: File, id: RecordId): File = File(root, "$id.jpg")

    private fun stat(file: File): StructStat? = try {
        Os.lstat(file.path)
    } catch (error: ErrnoException) {
        if (error.errno == OsConstants.ENOENT) null else throw error
    }

    private fun deleteRegularFile(file: File) {
        val info = stat(file) ?: return
        if (!OsConstants.S_ISREG(info.st_mode)) fail(Failure.STORAGE)
        try {
            Os.remove(file.path)
        } catch (error: ErrnoException) {
            if (error.errno != OsConstants.ENOENT) throw error
        }
    }

    private fun removeTemporary(file: File) {
        try {
            Os.remove(file.path)
        } catch (_: ErrnoException) {
            // Best effort after failure/cancellation; do not replace the original error.
        }
    }

    private inline fun <T> readSource(block: () -> T): T = try {
        block()
    } catch (_: SecurityException) {
        fail(Failure.DENIED)
    } catch (error: FileNotFoundException) {
        val cause = error.cause as? ErrnoException
        if (cause != null && cause.errno != OsConstants.ENOENT && cause.errno != OsConstants.ENOTDIR) {
            sourceIoFailure(cause)
        }
        fail(Failure.INVALID_IMAGE)
    } catch (error: IOException) {
        sourceIoFailure(error.cause as? ErrnoException)
    } catch (error: ErrnoException) {
        sourceIoFailure(error)
    }

    private fun sourceIoFailure(error: ErrnoException?): Nothing = when (error?.errno) {
        OsConstants.EACCES, OsConstants.EPERM -> fail(Failure.DENIED)
        else -> fail(Failure.STORAGE)
    }

    private class JpegOutput(private val output: FileOutputStream) : OutputStream() {
        var bytesWritten = 0
            private set
        var exceeded = false
            private set
        var writeError: IOException? = null
            private set

        override fun write(value: Int) = writeBounded(1) { output.write(value) }
        override fun write(data: ByteArray, offset: Int, count: Int) =
            writeBounded(count) { output.write(data, offset, count) }

        private inline fun writeBounded(count: Int, write: () -> Unit) {
            if (exceeded || writeError != null) return
            if (count > MAX_OUTPUT_BYTES - bytesWritten) {
                exceeded = true
                return
            }
            try {
                write()
                bytesWritten += count
            } catch (error: IOException) {
                // The native encoder may not propagate an exception from OutputStream.write.
                writeError = error
            }
        }
    }

    private class MediaFailure(val reason: Failure) : Exception()

    private companion object {
        const val MAX_INPUT_BYTES = 32 * 1024 * 1024
        const val MAX_SOURCE_EDGE = 16_384
        const val MAX_SOURCE_PIXELS = 100_000_000L
        const val MAX_DECODE_EDGE = 3200
        const val MAX_DECODE_PIXELS = 4_000_000L
        const val MAX_OUTPUT_EDGE = 1600
        const val MAX_OUTPUT_BYTES = 2 * 1024 * 1024
        val JPEG_QUALITIES = intArrayOf(90, 80, 70, 60, 50, 40)
        val importMutex = Mutex()

        fun fail(reason: Failure): Nothing = throw MediaFailure(reason)
    }
}

/** Maps the scaled pixel-edge rectangle, adjusting the translation after flips and rotations. */
internal fun exifTransform(orientation: Int, sourceWidth: Int, sourceHeight: Int, width: Int, height: Int): FloatArray {
    val w = width.toFloat()
    val h = height.toFloat()
    val sx = w / sourceWidth
    val sy = h / sourceHeight
    val affine = when (orientation) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> floatArrayOf(-sx, 0f, w, 0f, sy, 0f)
        ExifInterface.ORIENTATION_ROTATE_180 -> floatArrayOf(-sx, 0f, w, 0f, -sy, h)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> floatArrayOf(sx, 0f, 0f, 0f, -sy, h)
        ExifInterface.ORIENTATION_TRANSPOSE -> floatArrayOf(0f, sy, 0f, sx, 0f, 0f)
        ExifInterface.ORIENTATION_ROTATE_90 -> floatArrayOf(0f, -sy, h, sx, 0f, 0f)
        ExifInterface.ORIENTATION_TRANSVERSE -> floatArrayOf(0f, -sy, h, -sx, 0f, w)
        ExifInterface.ORIENTATION_ROTATE_270 -> floatArrayOf(0f, sy, 0f, -sx, 0f, w)
        else -> floatArrayOf(sx, 0f, 0f, 0f, sy, 0f)
    }
    return affine + floatArrayOf(0f, 0f, 1f)
}
