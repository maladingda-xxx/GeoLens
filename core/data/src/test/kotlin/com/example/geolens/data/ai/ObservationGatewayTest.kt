package com.example.geolens.data.ai

import com.example.geolens.data.media.DraftMedia
import com.example.geolens.domain.Failure
import com.example.geolens.domain.Outcome
import com.example.geolens.domain.RunMode
import com.example.geolens.domain.Source
import com.example.geolens.domain.newId
import com.example.geolens.domain.observation.InputKind
import com.example.geolens.domain.observation.ObservationCategory
import com.example.geolens.domain.observation.ObservationSession
import com.example.geolens.domain.observation.QuestionTurn
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.TimeUnit

class ObservationGatewayTest {
    @get:Rule val files = TemporaryFolder()
    private val certificate = HeldCertificate.Builder().addSubjectAlternativeName("localhost")
        .addSubjectAlternativeName("kubernetes.docker.internal").build()
    private val trust = HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
    private val server = MockWebServer().apply {
        useHttps(HandshakeCertificates.Builder().heldCertificate(certificate).build().sslSocketFactory(), false)
        protocols = listOf(Protocol.HTTP_1_1); start()
    }
    private var deadline = 5000L
    private val session = GatewaySession(GatewayTransport(
        clientBuilder = { OkHttpClient.Builder().sslSocketFactory(trust.sslSocketFactory(), trust.trustManager).protocols(listOf(Protocol.HTTP_1_1)) },
        timeoutMillis = { deadline },
    )).apply { configureReceiver(server.url("/gateway/").toString()); setMode(RunMode.ONLINE) }
    private lateinit var drafts: DraftMedia
    private val gateway by lazy { ObservationGateway(drafts, session) }
    private val mediaId = newId()
    private val observation = ObservationSession(inputKind = InputKind.IMPORT, draftMediaId = mediaId, mode = RunMode.ONLINE)

    @After fun stop() { server.shutdown() }

    @Test fun validAnalysisUsesOnlyCurrentPhotoAndContractFields() = runBlocking {
        drafts = fakeDrafts()
        session.setScope(GatewayScope.OBSERVATION, observation.id)
        session.setScope(GatewayScope.OBSERVATION, observation.id)
        val pending = gateway.prepareAnalysis(observation).value()
        session.authorize(pending).value()
        server.enqueue(MockResponse().setBody(envelope(pending, analysisJson())))
        val result = gateway.analyze(observation, pending).value()
        assertEquals(ObservationCategory.ROCK, result.category)
        val request = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/gateway/v1/observations/analyze", request.path)
        val sent = request.body.readUtf8()
        assertTrue(sent.contains("name=\"input\""))
        assertFalse(sent.contains("source-name.jpg"))
        assertFalse(sent.contains("latitude")); assertFalse(sent.contains("turns"))
        assertFalse(sent.contains("EXIF"))
    }

    @Test fun invalidCategoryEmptyBodyEchoMismatchAndExcessCluesAreRejected() = runBlocking {
        drafts = fakeDrafts()
        session.setScope(GatewayScope.OBSERVATION, observation.id)
        for (body in listOf<(GatewayRequest) -> String>(
            { envelope(it, analysisJson().replace("ROCK", "MINERAL")) },
            { "" },
            { envelope(it, analysisJson()).replace(it.requestId.toString(), newId().toString()) },
            { envelope(it, analysisJson().replace("\"颗粒清晰\"", "\"1\",\"2\",\"3\",\"4\",\"5\",\"6\",\"7\"")) },
        )) {
            val pending = gateway.prepareAnalysis(observation).value()
        session.authorize(pending).value()
            server.enqueue(MockResponse().setBody(body(pending)))
            val result = gateway.analyze(observation, pending)
            assertEquals(Outcome.Error(Failure.INVALID_RESPONSE), result)
        }
    }

    @Test fun askSendsOnlyEightNewestCompletedTurnsAndValidatesAnswer() = runBlocking {
        drafts = fakeDrafts()
        session.setScope(GatewayScope.OBSERVATION, observation.id)
        val analysis = gatewayAnalysis()
        val turns = List(10) { QuestionTurn(it, "问题-$it", "回答-$it", "不确定", Source.ONLINE) }
        val current = observation.copy(analysis = analysis, turns = turns)
        val pending = gateway.prepareQuestion(current, "继续观察什么").value()
        session.authorize(pending).value()
        server.enqueue(MockResponse().setBody(envelope(pending, """{"answer":"补充尺度。","uncertainty":"无法据此鉴定。"}""")))
        val turn = gateway.ask(current, "继续观察什么", pending).value()
        assertEquals(10, turn.ordinal)
        val input = server.takeRequest().body.readUtf8()
        assertFalse(input.contains("问题-0")); assertFalse(input.contains("问题-1"))
        assertTrue(input.contains("问题-2")); assertTrue(input.contains("问题-9"))
        assertFalse(input.contains("other-discovery"))
    }

    @Test fun redirectTimeoutAndCancellationDoNotReturnLateSuccess() = runBlocking {
        drafts = fakeDrafts()
        session.setScope(GatewayScope.OBSERVATION, observation.id)
        val redirect = gateway.prepareAnalysis(observation).value()
        session.authorize(redirect).value()
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "https://example.com/"))
        assertEquals(Outcome.Error(Failure.INVALID_RESPONSE), gateway.analyze(observation, redirect))
        assertEquals(1, server.requestCount)

        deadline = 500L
        val slow = gateway.prepareAnalysis(observation).value()
        session.authorize(slow).value()
        server.enqueue(MockResponse().setBody(envelope(slow, analysisJson())).setBodyDelay(2, TimeUnit.SECONDS))
        assertEquals(Outcome.Error(Failure.TIMEOUT), gateway.analyze(observation, slow))

        deadline = 5000L
        // Drain the redirect and timed-out calls so cancellation waits for its own request.
        repeat(2) { assertNotNull(server.takeRequest(2, TimeUnit.SECONDS)) }
        val cancelled = gateway.prepareAnalysis(observation).value()
        session.authorize(cancelled).value()
        server.enqueue(MockResponse().setBody(envelope(cancelled, analysisJson())).setBodyDelay(2, TimeUnit.SECONDS))
        val response = async { gateway.analyze(observation, cancelled) }
        val received = withContext(Dispatchers.IO) { server.takeRequest(2, TimeUnit.SECONDS) }
        assertTrue(requireNotNull(received).body.readUtf8().contains(cancelled.requestId.toString()))
        session.cancel(GatewayScope.OBSERVATION)
        response.join()
        assertTrue(response.isCancelled)
    }

    private fun fakeDrafts(): DraftMedia {
        val file = files.newFile("source-name.jpg").apply { writeBytes(byteArrayOf(-1, -40, -1, -39)) }
        return object : DraftMedia {
            override suspend fun findDraft(id: com.example.geolens.domain.RecordId): Outcome<File> =
                if (id == mediaId) Outcome.Success(file) else Outcome.Error(Failure.NOT_FOUND)
        }
    }

    private fun gatewayAnalysis() = com.example.geolens.domain.observation.Analysis(
        ObservationCategory.ROCK, "岩石", listOf("颗粒"), listOf(com.example.geolens.domain.observation.Candidate("花岗岩", "线索")),
        "不确定", "补尺度", false, Source.ONLINE,
    )
    private fun envelope(request: GatewayRequest, data: String) = """{"version":1,"requestId":"${request.requestId}","data":$data}"""
    private fun analysisJson() = """{"category":"ROCK","title":"岩石","clues":["颗粒清晰"],"candidates":[{"label":"花岗岩","reason":"颗粒交织"}],"uncertainty":"无法确定","nextObservation":"补充尺度","timelineEligible":false}"""
    private fun <T> Outcome<T>.value(): T = (this as Outcome.Success<T>).value
}
