package com.example.geolens.data.ai

import com.example.geolens.domain.Failure
import com.example.geolens.domain.Outcome
import com.example.geolens.domain.RunMode
import com.example.geolens.domain.mission.ReasonCode
import com.example.geolens.domain.newId
import com.example.geolens.domain.observation.ObservationCategory
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MissionGatewayTest {
    private val identity = HeldCertificate.Builder().addSubjectAlternativeName("localhost")
        .addSubjectAlternativeName("kubernetes.docker.internal").build()
    private val trust = HandshakeCertificates.Builder().addTrustedCertificate(identity.certificate).build()
    private val server = MockWebServer().apply {
        useHttps(HandshakeCertificates.Builder().heldCertificate(identity).build().sslSocketFactory(), false)
        protocols = listOf(Protocol.HTTP_1_1); start()
    }
    private val session = GatewaySession(GatewayTransport(
        clientBuilder = { OkHttpClient.Builder().sslSocketFactory(trust.sslSocketFactory(), trust.trustManager).protocols(listOf(Protocol.HTTP_1_1)) },
    )).apply { configureReceiver(server.url("/").toString()); setMode(RunMode.ONLINE) }
    private val gateway = MissionGateway(session)
    @After fun close() = server.shutdown()

    @Test fun onlyExplicitlySelectedFieldsAreSent() = runBlocking {
        val scope = newId(); session.setScope(GatewayScope.MISSION, scope)
        val request = gateway.prepare(scope).value().also { session.authorize(it) }
        val body = """{"version":1,"requestId":"${request.requestId}","data":{"suggestions":[{"templateId":"rock-texture","category":"ROCK","reasonCode":"INTEREST"}]}}"""
        server.enqueue(MockResponse().setBody(body))
        val result = gateway.suggest(request, MissionConsentFields(setOf(ObservationCategory.ROCK), null)).value()
        assertEquals(ReasonCode.INTEREST, result.single().reasonCode)
        val sent = server.takeRequest().body.readUtf8()
        assertTrue(sent.contains("interests")); assertFalse(sent.contains("recentCategoryCounts")); assertFalse(sent.contains("regionHint"))
        assertFalse(sent.contains("image")); assertFalse(sent.contains("latitude")); assertFalse(sent.contains("track"))
    }

    @Test fun reasonCodeMustMatchWhatWasGranted() = runBlocking {
        val scope = newId(); session.setScope(GatewayScope.MISSION, scope)
        for ((consent, reason) in listOf(
            MissionConsentFields(null, null) to "INTEREST",
            MissionConsentFields(setOf(ObservationCategory.PLANT), null) to "INTEREST",
            MissionConsentFields(null, mapOf(ObservationCategory.ROCK to 0)) to "RECENT_ACTIVITY",
            MissionConsentFields(null, mapOf(ObservationCategory.ROCK to 1)) to "INTEREST",
            MissionConsentFields(setOf(ObservationCategory.ROCK), null) to "REGION_CONTEXT",
        )) {
            val request = gateway.prepare(scope).value().also { session.authorize(it) }
            server.enqueue(MockResponse().setBody("""{"version":1,"requestId":"${request.requestId}","data":{"suggestions":[{"templateId":"rock-texture","category":"ROCK","reasonCode":"$reason"}]}}"""))
            assertEquals(Outcome.Error(Failure.INVALID_RESPONSE), gateway.suggest(request, consent))
        }
    }

    @Test fun noConfigNeverCreatesRequest() {
        val demo = MissionGateway(GatewaySession())
        assertEquals(Outcome.Error(Failure.NOT_CONFIGURED), demo.prepare(newId()))
    }
    private fun <T> Outcome<T>.value(): T = (this as Outcome.Success<T>).value
}
