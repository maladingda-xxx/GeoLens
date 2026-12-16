package com.example.geolens.data.discovery

import android.content.Context
import android.graphics.BitmapFactory
import com.example.geolens.domain.*
import com.example.geolens.domain.discovery.Discovery
import com.example.geolens.domain.observation.*
import com.google.gson.*
import java.io.*
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.*
import javax.crypto.spec.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

/** Versioned authenticated records. The count, sequence number and salt bind each block to the archive. */
internal object Envelope {
    private const val MAGIC = 0x474C5301
    private const val LIMIT = 3 * 1024 * 1024

    private fun derive(password: CharArray, salt: ByteArray): SecretKeySpec {
        require(password.size in 10..128)
        val spec = PBEKeySpec(password, salt, 600000, 256)
        return try {
            SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
        } finally { spec.clearPassword() }
    }

    private fun crypt(mode: Int, key: SecretKeySpec, index: Int, count: Int, data: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val nonce = ByteBuffer.allocate(12).putInt(MAGIC).putInt(index).putInt(count).array()
        cipher.init(mode, key, GCMParameterSpec(128, nonce))
        return cipher.doFinal(data)
    }

    suspend fun write(output: OutputStream, password: CharArray, count: Int, block: suspend (Int) -> ByteArray) {
        require(count in 1..500)
        val salt = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val key = derive(password, salt)
        val out = DataOutputStream(output)
        out.writeInt(MAGIC)
        out.write(salt)
        out.writeInt(count)
        var size = 0L
        repeat(count) { i ->
            currentCoroutineContext().ensureActive()
            val plain = block(i)
            require(plain.size in 1..LIMIT)
            val encrypted = crypt(Cipher.ENCRYPT_MODE, key, i, count, plain)
            size += encrypted.size
            require(size <= 512L * 1024 * 1024)
            out.writeInt(encrypted.size)
            out.write(encrypted)
        }
        out.flush()
    }

    suspend fun read(input: InputStream, password: CharArray, consume: suspend (ByteArray) -> Unit) {
        val stream = DataInputStream(input)
        require(stream.readInt() == MAGIC)
        val salt = ByteArray(32).also { stream.readFully(it) }
        val count = stream.readInt()
        require(count in 1..500)
        val key = derive(password, salt)
        var size = 0L
        repeat(count) { i ->
            currentCoroutineContext().ensureActive()
            val length = stream.readInt()
            size += length
            require(length in 17..(LIMIT+16) && size <= 512L * 1024 * 1024)
            val encrypted = ByteArray(length).also { stream.readFully(it) }
            consume(crypt(Cipher.DECRYPT_MODE, key, i, count, encrypted))
        }
        require(stream.read() == -1)
    }
}

class NotebookTransfer(context: Context, private val repository: DiscoveryRepository) {
    private val cache = context.applicationContext.cacheDir

    suspend fun export(output: OutputStream, password: CharArray): Int = withContext(Dispatchers.IO) {
        val rows = repository.observe().first().filter { it.source != Source.MOCK }
        Envelope.write(output, password, rows.size) { i ->
            val row = rows[i]
            val meta = JsonObject().apply {
                addProperty("id", row.id.toString())
                addProperty("at", row.discoveredAt)
                addProperty("favorite", row.favorite)
                addProperty("analysis", SnapshotCodec.encodeAnalysis(row.analysis))
                row.evolution?.let { addProperty("evolution", SnapshotCodec.encodeEvolution(it)) }
                add("turns", JsonArray().apply {
                    row.turns.forEach { turn -> add(JsonArray().apply {
                        add(turn.question); add(turn.answer); add(turn.uncertainty)
                    }) }
                })
            }.toString().toByteArray()
            require(meta.size in 1..524288)
            val image = requireNotNull(repository.mediaFile(row.mediaId)).readBytes()
            require(image.size in 1..2097152)
            ByteBuffer.allocate(4 + meta.size + image.size).putInt(meta.size).put(meta).put(image).array()
        }
        rows.size
    }

    suspend fun restore(input: InputStream, password: CharArray): Int = withContext(Dispatchers.IO) {
        val staged = mutableListOf<Pair<Discovery, File>>()
        val ids = mutableSetOf<RecordId>()
        try {
            Envelope.read(input, password) { bytes ->
                val buffer = ByteBuffer.wrap(bytes)
                val length = buffer.int
                require(length in 1..524288 && buffer.remaining()-length in 1..2097152)
                val json = JsonParser.parseString(String(bytes, 4, length, Charsets.UTF_8)).asJsonObject
                val id = requireNotNull(parseId(json["id"].asString))
                require(ids.add(id))
                val analysis = requireNotNull(SnapshotCodec.decodeAnalysis(json["analysis"].asString))
                val mode = RunMode.entries.single { it.source == analysis.source && it != RunMode.DEMO }
                val evolution = json["evolution"]?.let { requireNotNull(SnapshotCodec.decodeEvolution(it.asString)) }
                require(evolution == null || evolution.source == analysis.source && analysis.timelineEligible)
                val turns = json.getAsJsonArray("turns").mapIndexed { i, turn ->
                    val data = turn.asJsonArray
                    QuestionTurn(i, data[0].asString, data[1].asString, data[2].asString, analysis.source)
                        .also { require(it.validate(analysis.source) == null) }
                }
                val time = json["at"].asLong
                require(time > 0)
                val row = Discovery(id, id.toString(), analysis.category, mode, json["favorite"].asBoolean,
                    time, time, analysis, turns, evolution, null)
                val offset = 4 + length
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, offset, bytes.size-offset, options)
                require(options.outMimeType == "image/jpeg" && options.outWidth in 1..1600 && options.outHeight in 1..1600)
                val bitmap = requireNotNull(BitmapFactory.decodeByteArray(bytes, offset, bytes.size-offset))
                try {
                    val temp = File.createTempFile("restore-", ".jpg", cache)
                    staged += row to temp
                    temp.outputStream().use { check(bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it)) }
                    require(temp.length() in 1..2097152)
                } finally { bitmap.recycle() }
            }
            repository.insertMissing(staged)
        } finally {
            staged.forEach { it.second.delete() }
        }
    }
}
