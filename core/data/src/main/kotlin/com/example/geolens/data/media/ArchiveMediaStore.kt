package com.example.geolens.data.media

import android.content.Context
import android.system.Os
import com.example.geolens.domain.Failure
import com.example.geolens.domain.Outcome
import com.example.geolens.domain.RecordId
import com.example.geolens.domain.parseId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException

class ArchiveMediaStore(context: Context, private val io: CoroutineDispatcher = Dispatchers.IO) {
    private val app = context.applicationContext
    private fun root() = File(app.noBackupFilesDir, "museum-media").apply { if (!isDirectory && !mkdirs()) throw IOException("media directory") }
    private fun file(id: String) = File(root(), "${parseId(id) ?: throw IOException("media id")}.jpg")
    suspend fun archive(source: File, id: RecordId): Outcome<String> = withContext(io) {
        val target = file(id.toString())
        val existed = target.isFile
        if (existed) return@withContext Outcome.Success(id.toString())
        val temp = File(target.parentFile, ".${id}.part")
        try {
            FileInputStream(source).use { input -> FileOutputStream(temp).use { output -> input.copyTo(output); output.fd.sync() } }
            Os.rename(temp.path, target.path)
            Outcome.Success(id.toString())
        } catch (_: IOException) { temp.delete(); Outcome.Error(Failure.STORAGE) }
          catch (_: SecurityException) { temp.delete(); Outcome.Error(Failure.DENIED) }
    }
    suspend fun open(id: String): File? = withContext(io) { runCatching { file(id).takeIf { it.isFile } }.getOrNull() }

    /** Only files with a generated record ID are returned; drafts and unrelated files stay untouched. */
    suspend fun orphanIds(referenced: Set<String>): List<String> = withContext(io) {
        val directory = File(app.noBackupFilesDir, "museum-media")
        if (!directory.isDirectory) emptyList() else directory.listFiles().orEmpty()
            .filter { it.isFile && it.name.endsWith(".jpg") && !it.name.startsWith(".") }
            .map { it.name.removeSuffix(".jpg") }
            .filter { parseId(it) != null && it !in referenced }
    }
    suspend fun delete(id: String): Outcome<Unit> = withContext(io) {
        try { Os.remove(file(id).path); Outcome.Success(Unit) }
        catch (_: android.system.ErrnoException) { if (!file(id).exists()) Outcome.Success(Unit) else Outcome.Error(Failure.STORAGE) }
        catch (_: Exception) { Outcome.Error(Failure.STORAGE) }
    }
}
