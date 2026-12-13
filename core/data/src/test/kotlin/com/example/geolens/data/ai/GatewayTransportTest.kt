package com.example.geolens.data.ai

import com.example.geolens.domain.Failure
import com.example.geolens.domain.Outcome
import com.example.geolens.domain.RunMode
import com.example.geolens.domain.newId
import com.google.gson.JsonObject
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GatewayTransportTest {
    @get:Rule val files = TemporaryFolder()

    @Test fun `only canonical HTTPS roots without userinfo query or fragment are accepted`() {
        assertEquals("https://example.com/exploration/", GatewayReceiver.parse("HTTPS://EXAMPLE.com:443/exploration")?.root)
        for (root in listOf(
            "http://example.com/", "https:example.com/", "https://@example.com/",
            "https://user:pass@example.com/", "https://example.com/?", "https://example.com/#",
            "https://example.com\\another/", " https://example.com/",
        )) assertNull(GatewayReceiver.parse(root))
    }

    @Test fun `no client before authorization and prior receiver approval is unusable`() = runBlocking {
        val session = GatewaySession(GatewayTransport(clientBuilder = { error("Unexpected gateway client") }))
        val scope = newId()
        session.setScope(GatewayScope.MISSION, scope)
        session.setMode(RunMode.ONLINE)
        assertEquals(Outcome.Error(Failure.NOT_CONFIGURED), session.prepare(GatewayOperation.MISSION, scope))
        session.configureReceiver("https://example.com/gateway/").value()
        val request = session.prepare(GatewayOperation.MISSION, scope).value()
        assertEquals(Outcome.Error(Failure.CONSENT_REQUIRED), session.send(request, request.input()))
        session.authorize(request).value()
        session.configureReceiver("https://example.com/alternative/").value()
        assertFalse(session.isCurrent(request))
        assertEquals(Outcome.Error(Failure.CONSENT_REQUIRED), session.send(request, request.input()))
        assertEquals(Outcome.Error(Failure.NOT_CONFIGURED), session.setBearerToken(request.receiver, "expired-token"))
    }

    @Test fun `authorized image uses fixed multipart path and name and cannot repeat`() = runBlocking {
        HttpsGateway().use { gateway ->
            val session = gateway.session()
            session.setBearerToken(session.configuredReceiver()!!, "short-token").value()
            val request = session.authorized(GatewayOperation.ANALYZE)
            gateway.server.enqueue(MockResponse().setBody(success(request)))
            val file = files.newFile("private-source-name.jpg").apply { writeBytes(byteArrayOf(-1, -40, -1, -39)) }
            assertTrue(session.send(request, request.input(), file) is Outcome.Success)
            val sent = gateway.server.takeRequest(2, TimeUnit.SECONDS)!!
            assertEquals("POST", sent.method)
            assertEquals("/exploration/v1/observations/analyze", sent.path)
            assertEquals("Bearer short-token", sent.getHeader("Authorization"))
            val multipart = sent.body.readUtf8()
            assertTrue(multipart.contains("name=\"image\"; filename=\"image.jpg\""))
            assertTrue(multipart.contains("name=\"input\""))
            assertTrue(multipart.contains(request.requestId.toString()))
            assertFalse(multipart.contains(file.name))
            assertEquals(Outcome.Error(Failure.CONSENT_REQUIRED), session.authorize(request))
            assertEquals(Outcome.Error(Failure.CONSENT_REQUIRED), session.send(request, request.input(), file))
            assertEquals(1, gateway.server.requestCount)

            session.setMode(RunMode.DEMO)
            session.setMode(RunMode.ONLINE)
            val next = session.authorized()
            gateway.server.enqueue(MockResponse().setBody(success(next)))
            assertTrue(session.send(next, next.input()) is Outcome.Success)
            assertNull(gateway.server.takeRequest(2, TimeUnit.SECONDS)!!.getHeader("Authorization"))
        }
    }

    @Test fun `oversized decoded success and error are rejected before decoding envelopes`() = runBlocking {
        HttpsGateway().use { gateway ->
            val session = gateway.session()
            for (status in listOf(200, 429)) {
                val request = session.authorized()
                val envelope = if (status == 200) success(request) else error(request, "RATE_LIMITED")
                val oversized = envelope + " ".repeat(256 * 1024)
                gateway.server.enqueue(
                    MockResponse().setResponseCode(status).setHeader("Content-Encoding", "gzip")
                        .setBody(Buffer().write(gzip(oversized))),
                )
                assertEquals(Outcome.Error(Failure.INVALID_RESPONSE), session.send(request, request.input()))
            }
            val request = session.authorized()
            val exact = success(request).padEnd(256 * 1024)
            gateway.server.enqueue(MockResponse().setChunkedBody(exact, 1024))
            assertTrue(session.send(request, request.input()) is Outcome.Success)
        }
    }

    @Test fun `redirect and retry after zero do not send a second request`() = runBlocking {
        HttpsGateway().use { gateway ->
            val session = gateway.session()
            val redirect = session.authorized()
            gateway.server.enqueue(
                MockResponse().setResponseCode(302).setHeader("Location", "/never")
                    .setBody(error(redirect, "REDIRECT")),
            )
            assertEquals(Outcome.Error(Failure.NETWORK), session.send(redirect, redirect.input()))
            assertEquals(1, gateway.server.requestCount)

            val retryable = session.authorized()
            gateway.server.enqueue(
                MockResponse().setResponseCode(503).setHeader("Retry-After", "0")
                    .setBody(error(retryable, "TEMPORARY")),
            )
            assertEquals(Outcome.Error(Failure.NETWORK), session.send(retryable, retryable.input()))
            assertEquals(2, gateway.server.requestCount)
        }
    }

    @Test fun `strict envelopes reject bad version echo duplicate and syntax and map declared errors`() = runBlocking {
        HttpsGateway().use { gateway ->
            val session = gateway.session()
            for (malform in listOf<(GatewayRequest) -> String>(
                { success(it).replace("\"version\":1", "\"version\":\"1\"") },
                { success(it).replace(it.requestId.toString(), newId().toString()) },
                { success(it).replace("\"version\":1", "\"version\":1,\"version\":1") },
                { success(it).replace("\"data\"", "'data'") },
                { success(it) + " {}" },
            )) {
                val request = session.authorized()
                gateway.server.enqueue(MockResponse().setBody(malform(request)))
                assertEquals(Outcome.Error(Failure.INVALID_RESPONSE), session.send(request, request.input()))
            }
            val request = session.authorized()
            gateway.server.enqueue(MockResponse().setResponseCode(401).setBody(error(request, "BAD_TOKEN")))
            assertEquals(Outcome.Error(Failure.AUTHORIZATION), session.send(request, request.input()))
        }
    }

    @Test fun `deadline and invalidated scope stop waits and retire consent`() = runBlocking {
        HttpsGateway().use { gateway ->
            val deadlineSession = gateway.session(timeoutMillis = 500)
            val slow = deadlineSession.authorized()
            gateway.server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
            assertEquals(Outcome.Error(Failure.TIMEOUT), deadlineSession.send(slow, slow.input()))
        }
        HttpsGateway().use { gateway ->
            val session = gateway.session()
            val request = session.authorized()
            gateway.server.enqueue(MockResponse().setBody(success(request)).setBodyDelay(1, TimeUnit.SECONDS))
            val sending = async { session.send(request, request.input()) }
            val sent = withContext(Dispatchers.IO) { gateway.server.takeRequest(2, TimeUnit.SECONDS) }
            assertEquals("/exploration/v1/missions/suggest", sent?.path)
            assertEquals(Outcome.Error(Failure.BUSY), session.prepare(GatewayOperation.MISSION, request.scopeId))
            session.setScope(GatewayScope.MISSION, newId())
            sending.join()
            assertFalse(sending.isActive)
            assertFalse(session.isCurrent(request))
            assertEquals(Outcome.Error(Failure.CONSENT_REQUIRED), session.send(request, request.input()))
        }
    }

    private class HttpsGateway : Closeable {
        private val identity = HeldCertificate.Builder()
            .addSubjectAlternativeName("localhost")
            .addSubjectAlternativeName("kubernetes.docker.internal") // hosts-file alias on this machine
            .build()
        val clientTrust = HandshakeCertificates.Builder().addTrustedCertificate(identity.certificate).build()
        val server = MockWebServer().apply {
            useHttps(HandshakeCertificates.Builder().heldCertificate(identity).build().sslSocketFactory(), false)
            protocols = listOf(okhttp3.Protocol.HTTP_1_1) // Raw clients must get the same ALPN result.
            start()
        }

        fun session(timeoutMillis: Long = 3_000): GatewaySession = GatewaySession(
            GatewayTransport(
                clientBuilder = { OkHttpClient.Builder().sslSocketFactory(clientTrust.sslSocketFactory(), clientTrust.trustManager) },
                timeoutMillis = { timeoutMillis },
            ),
        ).apply {
            configureReceiver(server.url("/exploration/").toString()).value()
            setMode(RunMode.ONLINE)
        }

        override fun close() = server.shutdown()
    }

    private fun GatewaySession.authorized(operation: GatewayOperation = GatewayOperation.MISSION): GatewayRequest {
        val scope = newId()
        setScope(operation.scope, scope)
        return prepare(operation, scope).value().also { authorize(it).value() }
    }

    private fun GatewayRequest.input() = JsonObject().apply {
        addProperty("requestId", requestId.toString())
        addProperty("locale", "zh-CN")
    }

    private fun success(request: GatewayRequest) = """{"version":1,"requestId":"${request.requestId}","data":{}}"""

    private fun error(request: GatewayRequest, code: String) =
        """{"version":1,"requestId":"${request.requestId}","error":{"code":"$code"}}"""

    private fun gzip(text: String): ByteArray = ByteArrayOutputStream().apply {
        GZIPOutputStream(this).use { it.write(text.toByteArray(Charsets.UTF_8)) }
    }.toByteArray()

    companion object {
        private fun <T> Outcome<T>.value(): T = (this as Outcome.Success<T>).value
    }
}
