package com.example.geolens.data.ai

import com.example.geolens.domain.Failure
import com.example.geolens.domain.Outcome
import com.example.geolens.domain.RecordId
import com.example.geolens.domain.RunMode
import com.example.geolens.domain.newId
import com.google.gson.JsonObject
import java.io.File
import java.net.URI
import java.net.URISyntaxException
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** An independent request slot: all photo actions share a slot, missions do not. */
enum class GatewayScope { OBSERVATION, MISSION, CONNECTION }

/** Mode/recipient changes cancel the transport child. A still-visible screen must leave
 * its loading state. Actual ViewModel or user cancellation continues to propagate. */
suspend fun <T> awaitGateway(block: suspend () -> Outcome<T>): Outcome<T> = try {
    block()
} catch (cancelled: CancellationException) {
    currentCoroutineContext().ensureActive()
    Outcome.Error(Failure.CANCELLED)
}

/** Opaque receiver handle. Use [root] to show the actual configured recipient before consent. */
class GatewayReceiver private constructor(internal val url: HttpUrl, val isDirectModel: Boolean) {
    val root: String get() = url.toString()
    val directServiceName: String?
        get() = when {
            !isDirectModel -> null
            url.host == QIANWEN_HOST -> "千问 AI 平台"
            else -> "阿里云百炼"
        }

    companion object {
        internal const val BAILIAN_URL = "https://dashscope.aliyuncs.com/compatible-mode/v1/"
        private const val QIANWEN_HOST = "maas.qianwenaiapi.com"
        internal const val QIANWEN_URL = "https://$QIANWEN_HOST/compatible-mode/v1/"

        fun parse(value: String): GatewayReceiver? = parse(value, false)

        internal fun parse(value: String, directModel: Boolean): GatewayReceiver? {
            // HttpUrl is deliberately forgiving; reject ambiguous input before canonicalizing.
            if (value.any { it == '\\' || it.isWhitespace() || it.isISOControl() }) return null
            val uri = try {
                URI(value)
            } catch (_: URISyntaxException) {
                return null
            }
            val authority = uri.rawAuthority ?: return null
            if (!"https".equals(uri.scheme, ignoreCase = true) || '@' in authority ||
                uri.rawQuery != null || uri.rawFragment != null
            ) return null

            val url = value.toHttpUrlOrNull()?.takeIf {
                it.isHttps && it.encodedUsername.isEmpty() && it.encodedPassword.isEmpty()
            } ?: return null
            return GatewayReceiver(
                if (url.encodedPath.endsWith('/')) url else url.newBuilder().addPathSegment("").build(),
                directModel,
            )
        }
    }
}

/** One confirmation target; not reusable after send or a context change. */
class GatewayRequest internal constructor(
    val operation: GatewayOperation,
    val scopeId: RecordId,
    val requestId: RecordId,
    val receiver: GatewayReceiver,
)

/** Process-local credentials and consent. A session starts offline and never probes the gateway. */
class GatewaySession internal constructor(private val transport: GatewayTransport) {
    constructor() : this(GatewayTransport())

    private val lock = Any()
    private val lanes = GatewayScope.entries.associateWith { Lane() }
    private var mode = RunMode.DEMO
    private var receiver: GatewayReceiver? = null
    private var bearerToken: String? = null

    fun configuredReceiver(): GatewayReceiver? = synchronized(lock) { receiver }
    fun currentMode(): RunMode = synchronized(lock) { mode }

    /** Explicit settings action. No photographs or observation context. */
    suspend fun checkConnection(): Outcome<Unit> {
        val id = newId()
        setScope(GatewayScope.CONNECTION, id)
        val request = when (val pending = prepare(GatewayOperation.CHECK, id)) {
            is Outcome.Error -> return pending
            is Outcome.Success -> pending.value
        }
        if (authorize(request) is Outcome.Error) return Outcome.Error(Failure.CANCELLED)
        val input = JsonObject().apply {
            addProperty("requestId", request.requestId.toString())
            addProperty("locale", "zh-CN")
        }
        return when (val response = send(request, input)) {
            is Outcome.Error -> response
            is Outcome.Success -> if (response.value.get("ready") == com.google.gson.JsonPrimitive(true))
                Outcome.Success(Unit) else Outcome.Error(Failure.INVALID_RESPONSE)
        }
    }

    /** Invalid settings fail closed. Passing null explicitly clears the configuration. */
    fun configureReceiver(root: String?): Outcome<Unit> {
        val parsed = root?.let { GatewayReceiver.parse(it) }
        // Invalid input must not silently erase a previously usable recipient.
        if (root != null && parsed == null) return Outcome.Error(Failure.INVALID_INPUT)
        val jobs = synchronized(lock) {
            if (receiver?.url == parsed?.url && receiver?.isDirectModel == parsed?.isDirectModel) emptyList() else {
                receiver = parsed
                bearerToken = null
                discardAll()
            }
        }
        jobs.forEach { it.cancel() }
        return Outcome.Success(Unit)
    }

    /** Route personal keys only to their built-in provider. */
    fun usePersonalKey(key: String): Outcome<Unit> {
        val root = if (key.startsWith("sk-ws-")) GatewayReceiver.QIANWEN_URL else GatewayReceiver.BAILIAN_URL
        return activateModel(GatewayReceiver.parse(root, true)!!, key)
    }

    internal fun activateModel(recipient: GatewayReceiver, key: String): Outcome<Unit> {
        val valid = when {
            key.startsWith("sk-ws-") -> qianwenKeyPattern.matches(key)
            key.startsWith("sk-sp-") -> false
            else -> personalKeyPattern.matches(key)
        }
        if (!recipient.isDirectModel || !valid) return Outcome.Error(Failure.INVALID_INPUT)
        val jobs = synchronized(lock) {
            receiver = recipient
            bearerToken = key
            mode = RunMode.ONLINE
            discardAll()
        }
        jobs.forEach { it.cancel() }
        return Outcome.Success(Unit)
    }

    fun setMode(mode: RunMode) {
        val jobs = synchronized(lock) {
            if (this.mode == mode) return
            this.mode = mode
            if (receiver?.isDirectModel == true) receiver = null
            bearerToken = null
            discardAll()
        }
        jobs.forEach { it.cancel() }
    }

    /** Set or clear a short-lived credential explicitly for the current online recipient. */
    fun setBearerToken(expectedReceiver: GatewayReceiver, token: String?): Outcome<Unit> {
        val jobs = synchronized(lock) {
            if (mode != RunMode.ONLINE || receiver !== expectedReceiver || expectedReceiver.isDirectModel) {
                return Outcome.Error(Failure.NOT_CONFIGURED)
            }
            if (token != null && (token.length > 8192 || !bearerPattern.matches(token))) {
                return Outcome.Error(Failure.INVALID_INPUT)
            }
            if (bearerToken == token) return Outcome.Success(Unit)
            bearerToken = token
            discardAll()
        }
        jobs.forEach { it.cancel() }
        return Outcome.Success(Unit)
    }

    /** Set a new ID on photo/task-context change; clear when that context is closed. */
    fun setScope(scope: GatewayScope, scopeId: RecordId?) {
        val job = synchronized(lock) {
            val lane = lanes.getValue(scope)
            if (lane.scopeId == scopeId) return
            val request = lane.request
            val sending = lane.job
            lane.scopeId = scopeId
            // Rotate the identity so a late response cannot fulfill the next consent.
            if (request != null && sending == null) {
                lane.request = GatewayRequest(request.operation, request.scopeId, newId(), request.receiver)
                lane.phase = Phase.PREPARED
                null
            } else {
                lane.discard()
            }
        }
        job?.cancel()
    }

    fun cancel(scope: GatewayScope) {
        val job = synchronized(lock) { lanes.getValue(scope).discard() }
        job?.cancel()
    }

    /** Capture the exact intent whose purpose, data and receiver the UI will display. */
    fun prepare(operation: GatewayOperation, scopeId: RecordId): Outcome<GatewayRequest> = synchronized(lock) {
        val recipient = receiver ?: return Outcome.Error(Failure.NOT_CONFIGURED)
        if (mode != RunMode.ONLINE) return Outcome.Error(Failure.NOT_CONFIGURED)
        if (recipient.isDirectModel && operation == GatewayOperation.CHECK) return Outcome.Error(Failure.INVALID_INPUT)
        val lane = lanes.getValue(operation.scope)
        if (lane.scopeId != scopeId) return Outcome.Error(Failure.CANCELLED)
        if (lane.phase == Phase.SENDING) return Outcome.Error(Failure.BUSY)
        val request = GatewayRequest(operation, scopeId, newId(), recipient)
        lane.request = request
        lane.phase = Phase.PREPARED
        Outcome.Success(request)
    }

    /** Only call on explicit confirmation for this prepared request. */
    fun authorize(request: GatewayRequest): Outcome<Unit> = synchronized(lock) {
        val lane = lanes.getValue(request.operation.scope)
        if (lane.request !== request) {
            if (lane.request?.requestId != request.requestId || lane.request?.operation != request.operation) {
                return Outcome.Error(Failure.CONSENT_REQUIRED)
            }
            lane.request = request // Rotated identity for the same confirmation round.
        }
        if (lane.phase != Phase.PREPARED) {
            return Outcome.Error(Failure.CONSENT_REQUIRED)
        }
        lane.phase = Phase.AUTHORIZED
        Outcome.Success(Unit)
    }

    /** Can be checked when applying a result, alongside the caller's own request generation. */
    fun isCurrent(request: GatewayRequest): Boolean = synchronized(lock) {
        lanes.getValue(request.operation.scope).request === request
    }

    /** Input is built from the operation's allowlist and must contain [GatewayRequest.requestId]. */
    suspend fun send(
        request: GatewayRequest,
        input: JsonObject,
        sanitizedJpeg: File? = null,
        modelCatalog: JsonObject? = null,
    ): Outcome<JsonObject> = coroutineScope {
        val job = coroutineContext[Job]!!
        val lane = lanes.getValue(request.operation.scope)
        coroutineContext.ensureActive()
        val token = synchronized(lock) {
            if (mode != RunMode.ONLINE || receiver == null) {
                return@coroutineScope Outcome.Error(Failure.NOT_CONFIGURED)
            }
            if (lane.request !== request || lane.phase != Phase.AUTHORIZED) {
                return@coroutineScope Outcome.Error(Failure.CONSENT_REQUIRED)
            }
            lane.phase = Phase.SENDING
            lane.job = job
            bearerToken
        }
        try {
            val result = transport.send(request, token, input, sanitizedJpeg, modelCatalog)
            coroutineContext.ensureActive()
            synchronized(lock) {
                if (lane.request !== request) Outcome.Error(Failure.CANCELLED) else {
                    lane.phase = Phase.COMPLETED
                    lane.job = null
                    result
                }
            }
        } finally {
            // Parent coroutine cancellation also consumes consent and invalidates this request.
            synchronized(lock) {
                if (lane.request === request && lane.phase == Phase.SENDING) lane.discard()
            }
        }
    }

    // Caller holds lock; cancel jobs only after releasing it.
    private fun discardAll(): List<Job> = lanes.values.mapNotNull { it.discard() }

    private enum class Phase { PREPARED, AUTHORIZED, SENDING, COMPLETED }

    private class Lane {
        var scopeId: RecordId? = null
        var request: GatewayRequest? = null
        var phase: Phase? = null
        var job: Job? = null

        fun discard(): Job? {
            val previous = job
            request = null
            phase = null
            job = null
            return previous
        }
    }

    companion object {
        private val bearerPattern = Regex("[A-Za-z0-9._~+/-]+=*")
        private val personalKeyPattern = Regex("sk-[A-Za-z0-9_-]{8,200}")
        private val qianwenKeyPattern = Regex("sk-ws-[A-Za-z0-9_.-]{8,200}")
    }
}
