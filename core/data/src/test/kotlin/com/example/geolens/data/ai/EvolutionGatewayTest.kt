package com.example.geolens.data.ai

import com.example.geolens.data.media.DraftMedia
import com.example.geolens.domain.Failure
import com.example.geolens.domain.Outcome
import com.example.geolens.domain.RunMode
import com.example.geolens.domain.Source
import com.example.geolens.domain.evolution.FactRef
import com.example.geolens.domain.evolution.ReviewedFacts
import com.example.geolens.domain.newId
import com.example.geolens.domain.observation.Analysis
import com.example.geolens.domain.observation.Candidate
import com.example.geolens.domain.observation.InputKind
import com.example.geolens.domain.observation.ObservationCategory
import com.example.geolens.domain.observation.ObservationSession
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.TimeUnit

class EvolutionGatewayTest {
    @get:Rule val files = TemporaryFolder()
    private val identity = HeldCertificate.Builder().addSubjectAlternativeName("localhost")
        .addSubjectAlternativeName("kubernetes.docker.internal").build()
    private val trust = HandshakeCertificates.Builder().addTrustedCertificate(identity.certificate).build()
    private val server = MockWebServer().apply {
        useHttps(HandshakeCertificates.Builder().heldCertificate(identity).build().sslSocketFactory(), false)
        protocols = listOf(Protocol.HTTP_1_1); start()
    }
    private val session = GatewaySession(GatewayTransport(
        clientBuilder = { OkHttpClient.Builder().sslSocketFactory(trust.sslSocketFactory(), trust.trustManager).protocols(listOf(Protocol.HTTP_1_1)) },
        timeoutMillis = { 5_000 },
    )).apply { configureReceiver(server.url("/").toString()); setMode(RunMode.ONLINE) }
    private val mediaId = newId()
    private val facts = ReviewedFacts("test-1", listOf(FactRef("known", "USGS", "https://pubs.usgs.gov/gip/geotime/relative.html", "层序说明", "test-1")))
    private val observation = ObservationSession(inputKind = InputKind.SAMPLE, draftMediaId = mediaId, mode = RunMode.ONLINE,
        analysis = Analysis(ObservationCategory.LANDFORM, "河谷", listOf("谷地"), listOf(Candidate("河谷", "形态")), "不确定", "补拍", true, Source.ONLINE))
    private val image by lazy { files.newFile("sample.jpg").apply { writeBytes(byteArrayOf(-1, -40, -1, -39)) } }
    private val gateway by lazy { EvolutionGateway(fakeMedia(), session, facts) }
    @After fun close() = server.shutdown()

    @Test fun validStagesUseReviewedFactTextAndCatalogVersion() = runBlocking {
        session.setScope(GatewayScope.OBSERVATION, observation.id)
        val request = gateway.prepare(observation).value().also { session.authorize(it) }
        server.enqueue(MockResponse().setBody(envelope(request, stages("known"))))
        val result = gateway.generate(observation, request).value()
        assertEquals(3, result.stages.size)
        assertEquals("层序说明", result.stages[0].facts.single().statement)
        assertEquals("test-1", result.stages[0].facts.single().catalogVersion)
        val sent = server.takeRequest().body.readUtf8()
        assertTrue(sent.contains("factCatalogVersion")); assertTrue(sent.contains("allowedFactIds"))
        assertTrue(!sent.contains("latitude"))
    }

    @Test fun unknownFactAndIncompleteStagesAreNotPromoted() = runBlocking {
        session.setScope(GatewayScope.OBSERVATION, observation.id)
        for (data in listOf(stages("made-up"), stages("known").replace("\"order\":1", "\"order\":7"))) {
            val request = gateway.prepare(observation).value().also { session.authorize(it) }
            server.enqueue(MockResponse().setBody(envelope(request, data)))
            assertEquals(Outcome.Error(Failure.INVALID_RESPONSE), gateway.generate(observation, request))
        }
    }

    @Test fun insufficientEvidenceAndTimeoutKeepExplicitErrors() = runBlocking {
        session.setScope(GatewayScope.OBSERVATION, observation.id)
        val insufficient = gateway.prepare(observation).value().also { session.authorize(it) }
        server.enqueue(MockResponse().setResponseCode(422).setBody("""{"version":1,"requestId":"${insufficient.requestId}","error":{"code":"INSUFFICIENT_EVIDENCE"}}"""))
        assertEquals(Outcome.Error(Failure.INSUFFICIENT_EVIDENCE), gateway.generate(observation, insufficient))
        val slowSession = GatewaySession(GatewayTransport(
            clientBuilder = { OkHttpClient.Builder().sslSocketFactory(trust.sslSocketFactory(), trust.trustManager).protocols(listOf(Protocol.HTTP_1_1)) },
            timeoutMillis = { 120 },
        )).apply { configureReceiver(server.url("/").toString()); setMode(RunMode.ONLINE); setScope(GatewayScope.OBSERVATION, observation.id) }
        val slowGateway = EvolutionGateway(fakeMedia(), slowSession, facts)
        val slow = slowGateway.prepare(observation).value().also { slowSession.authorize(it) }
        server.enqueue(MockResponse().setBody(envelope(slow, stages("known"))).setBodyDelay(1, TimeUnit.SECONDS))
        assertEquals(Outcome.Error(Failure.TIMEOUT), slowGateway.generate(observation, slow))
        assertEquals(60_000, GatewayOperation.EVOLUTION.timeoutMillis)
    }

    private fun fakeMedia() = object : DraftMedia {
        override suspend fun findDraft(id: com.example.geolens.domain.RecordId): Outcome<File> = Outcome.Success(
            image,
        )
    }
    private fun envelope(request: GatewayRequest, data: String) = """{"version":1,"requestId":"${request.requestId}","data":$data}"""
    private fun stages(fact: String) = """{"title":"河谷演变","stages":[
      {"order":0,"name":"沉积","sceneCue":"DEPOSITION","age":null,"reconstruction":null,"factIds":["$fact"]},
      {"order":1,"name":"抬升","sceneCue":"LIFT","age":null,"reconstruction":"示意过程","factIds":[]},
      {"order":2,"name":"现今","sceneCue":"PRESENT","age":null,"reconstruction":"示意现今","factIds":[]}
    ]}""".trimIndent()
    private fun <T> Outcome<T>.value(): T = (this as Outcome.Success<T>).value
}
