package com.example.geolens.data.ai

import com.example.geolens.domain.Failure
import com.example.geolens.domain.Outcome
import com.example.geolens.domain.parseId
import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.io.StringReader
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Authenticator
import okhttp3.Call
import okhttp3.CookieJar
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.BufferedSink
import okio.BufferedSource
import okio.buffer
import okio.source
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Streaming

enum class GatewayOperation(
    val scope: GatewayScope,
    internal val timeoutMillis: Long,
    internal val specificFields: Set<String>,
) {
    ANALYZE(GatewayScope.OBSERVATION, 45_000, emptySet()),
    ASK(GatewayScope.OBSERVATION, 45_000, setOf("context", "history", "question")),
    EVOLUTION(GatewayScope.OBSERVATION, 60_000, setOf("context", "factCatalogVersion", "allowedFactIds")),
    MISSION(GatewayScope.MISSION, 30_000, setOf("interests", "recentCategoryCounts", "regionHint")),
}

/** A raw wire boundary; only GatewaySession should invoke it, after consuming consent. */
internal class GatewayTransport(
    clientBuilder: () -> OkHttpClient.Builder = { OkHttpClient.Builder() },
    private val timeoutMillis: (GatewayOperation) -> Long = { it.timeoutMillis },
) {
    private val client by lazy {
        clientBuilder().apply {
            // No injected interceptors (including logging) can observe gateway traffic.
            interceptors().clear()
            networkInterceptors().clear()
            followRedirects(false)
            followSslRedirects(false)
            retryOnConnectionFailure(false)
            authenticator(Authenticator.NONE)
            proxyAuthenticator(Authenticator.NONE)
            cookieJar(CookieJar.NO_COOKIES)
            cache(null)
            connectTimeout(0, TimeUnit.MILLISECONDS)
            readTimeout(0, TimeUnit.MILLISECONDS)
            writeTimeout(0, TimeUnit.MILLISECONDS)
            addInterceptor { chain ->
                val response = chain.proceed(chain.request())
                // Application interceptors see transparent gzip decoded by OkHttp. Bound the
                // bytes here, before Retrofit can buffer the entire unsuccessful response.
                val body = response.body ?: return@addInterceptor response
                val bounded = body.use {
                    val encoding = response.header("Content-Encoding")
                    if (encoding != null && !encoding.equals("identity", ignoreCase = true)) {
                        throw InvalidBody()
                    }
                    val bytes = it.source().readBounded(MAX_RESPONSE_BYTES) ?: throw InvalidBody()
                    bytes.toResponseBody(it.contentType())
                }
                response.newBuilder().body(bounded).build()
            }
        }.build()
    }

    suspend fun send(
        request: GatewayRequest,
        token: String?,
        input: JsonObject,
        sanitizedJpeg: File?,
    ): Outcome<JsonObject> {
        val operation = request.operation
        if (parseId(input.string("requestId").orEmpty()) != request.requestId || input.string("locale") != "zh-CN" ||
            input.keySet().any { it !in commonFields && it !in operation.specificFields }
        ) return Outcome.Error(Failure.INVALID_INPUT)
        if (operation.scope == GatewayScope.MISSION && sanitizedJpeg != null) {
            return Outcome.Error(Failure.INVALID_INPUT)
        }
        if (operation.scope == GatewayScope.OBSERVATION && sanitizedJpeg == null) {
            return Outcome.Error(Failure.INVALID_IMAGE)
        }
        val timeout = timeoutMillis(operation)
        return withTimeoutOrNull(timeout) {
            val json = try {
                gson.toJson(input).toRequestBody(jsonType)
            } catch (_: IllegalArgumentException) {
                return@withTimeoutOrNull Outcome.Error(Failure.INVALID_INPUT)
            }
            val body = if (sanitizedJpeg == null) json else {
                when (val jpeg = readJpeg(sanitizedJpeg)) {
                    is Outcome.Error -> return@withTimeoutOrNull jpeg
                    is Outcome.Success -> MultipartBody.Builder().setType(MultipartBody.FORM)
                        .addFormDataPart("image", "image.jpg", jpeg.value)
                        .addFormDataPart("input", null, json)
                        .build()
                }
            }
            try {
                val api = Retrofit.Builder().baseUrl(request.receiver.url).callFactory(Call.Factory { outgoing ->
                    client.newCall(outgoing).apply { timeout().timeout(timeout, TimeUnit.MILLISECONDS) }
                }).build().create(Api::class.java)
                val header = token?.let { "Bearer $it" }
                val oneShot = OneShotBody(body)
                val response = when (operation) {
                    GatewayOperation.ANALYZE -> api.analyze(header, oneShot)
                    GatewayOperation.ASK -> api.ask(header, oneShot)
                    GatewayOperation.EVOLUTION -> api.evolution(header, oneShot)
                    GatewayOperation.MISSION -> api.mission(header, oneShot)
                }
                decode(request, response)
            } catch (_: InvalidBody) {
                Outcome.Error(Failure.INVALID_RESPONSE)
            } catch (_: InterruptedIOException) {
                Outcome.Error(Failure.TIMEOUT)
            } catch (_: IOException) {
                Outcome.Error(Failure.NETWORK)
            }
        } ?: Outcome.Error(Failure.TIMEOUT)
    }

    private suspend fun readJpeg(file: File): Outcome<RequestBody> = withContext(Dispatchers.IO) {
        // The media store is responsible for re-encoding pixels and stripping metadata.
        // Read a bounded snapshot rather than letting a changing file grow during the upload.
        try {
            if (!file.isFile) return@withContext Outcome.Error(Failure.INVALID_IMAGE)
            val bytes = file.source().buffer().use { it.readBounded(MAX_JPEG_BYTES) }
                ?: return@withContext Outcome.Error(Failure.IMAGE_TOO_LARGE)
            if (bytes.isEmpty()) return@withContext Outcome.Error(Failure.INVALID_IMAGE)
            Outcome.Success(bytes.toRequestBody(jpegType))
        } catch (_: IOException) {
            Outcome.Error(Failure.INVALID_IMAGE)
        } catch (_: SecurityException) {
            Outcome.Error(Failure.INVALID_IMAGE)
        }
    }

    private fun decode(request: GatewayRequest, response: Response<ResponseBody>): Outcome<JsonObject> {
        val body = response.body() ?: response.errorBody() ?: return Outcome.Error(Failure.INVALID_RESPONSE)
        val root = try {
            body.use {
                val text = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(it.bytes())).toString()
                JsonReader(StringReader(text)).use { reader ->
                    reader.strictness = Strictness.STRICT
                    val value = readJson(reader, depth = 0)
                    if (reader.peek() != JsonToken.END_DOCUMENT || !value.isJsonObject) throw InvalidBody()
                    value.asJsonObject
                }
            }
        } catch (_: IOException) {
            return Outcome.Error(Failure.INVALID_RESPONSE)
        }
        val version = root.get("version")
        if (version == null || !version.isJsonPrimitive || !version.asJsonPrimitive.isNumber ||
            version.asString != "1" || parseId(root.string("requestId").orEmpty()) != request.requestId
        ) return Outcome.Error(Failure.INVALID_RESPONSE)

        if (response.code() == 200) {
            val data = root.get("data")
            return if (data != null && data.isJsonObject && !root.has("error")) Outcome.Success(data.asJsonObject)
            else Outcome.Error(Failure.INVALID_RESPONSE)
        }
        val error = root.get("error")
        if (response.isSuccessful || root.has("data") || error == null || !error.isJsonObject) {
            return Outcome.Error(Failure.INVALID_RESPONSE)
        }
        val code = error.asJsonObject.string("code")?.takeUnless { it.isBlank() }
            ?: return Outcome.Error(Failure.INVALID_RESPONSE)
        return Outcome.Error(
            when (response.code()) {
                400 -> Failure.INVALID_INPUT
                401, 403 -> Failure.AUTHORIZATION
                413 -> Failure.IMAGE_TOO_LARGE
                415 -> Failure.INVALID_IMAGE
                422 -> if (code == "INSUFFICIENT_EVIDENCE") Failure.INSUFFICIENT_EVIDENCE else Failure.NETWORK
                429 -> Failure.RATE_LIMITED
                else -> Failure.NETWORK
            },
        )
    }

    private fun readJson(reader: JsonReader, depth: Int): JsonElement {
        if (depth > MAX_JSON_DEPTH) throw InvalidBody()
        return when (reader.peek()) {
            JsonToken.BEGIN_OBJECT -> JsonObject().apply {
                reader.beginObject()
                while (reader.hasNext()) {
                    val name = reader.nextName()
                    if (has(name)) throw InvalidBody() // Reject ambiguous envelope fields, even identical duplicates.
                    add(name, readJson(reader, depth + 1))
                }
                reader.endObject()
            }
            JsonToken.BEGIN_ARRAY -> JsonArray().apply {
                reader.beginArray()
                while (reader.hasNext()) add(readJson(reader, depth + 1))
                reader.endArray()
            }
            JsonToken.STRING, JsonToken.NUMBER, JsonToken.BOOLEAN, JsonToken.NULL -> primitiveAdapter.read(reader)
            else -> throw InvalidBody()
        }
    }

    private class InvalidBody : IOException()

    // Mark the entire multipart/JSON body one-shot, not just the file part. This also blocks
    // body-preserving follow-ups (e.g. a 503 Retry-After: 0), independently of connection retry.
    private class OneShotBody(private val body: RequestBody) : RequestBody() {
        override fun contentType() = body.contentType()
        override fun contentLength() = body.contentLength()
        override fun isOneShot() = true
        override fun writeTo(sink: BufferedSink) = body.writeTo(sink)
    }

    private interface Api {
        @Streaming
        @POST("v1/observations/analyze")
        suspend fun analyze(@Header("Authorization") auth: String?, @Body body: RequestBody): Response<ResponseBody>

        @Streaming
        @POST("v1/observations/ask")
        suspend fun ask(@Header("Authorization") auth: String?, @Body body: RequestBody): Response<ResponseBody>

        @Streaming
        @POST("v1/evolutions/generate")
        suspend fun evolution(@Header("Authorization") auth: String?, @Body body: RequestBody): Response<ResponseBody>

        @Streaming
        @POST("v1/missions/suggest")
        suspend fun mission(@Header("Authorization") auth: String?, @Body body: RequestBody): Response<ResponseBody>
    }

    companion object {
        private const val MAX_JPEG_BYTES = 2L * 1024 * 1024
        private const val MAX_RESPONSE_BYTES = 256L * 1024
        private const val MAX_JSON_DEPTH = 64
        private val jsonType = "application/json; charset=utf-8".toMediaType()
        private val jpegType = "image/jpeg".toMediaType()
        private val commonFields = setOf("requestId", "locale")
        private val gson = GsonBuilder().setStrictness(Strictness.STRICT).create()
        private val primitiveAdapter = gson.getAdapter(JsonElement::class.java)

        private fun BufferedSource.readBounded(limit: Long): ByteArray? =
            if (request(limit + 1)) null else readByteArray()

        private fun JsonObject.string(key: String): String? = get(key)?.let {
            if (it.isJsonPrimitive && it.asJsonPrimitive.isString) it.asString else null
        }
    }
}
