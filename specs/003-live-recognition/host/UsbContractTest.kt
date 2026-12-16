package com.example.geolens.data.ai

import com.example.geolens.data.media.DraftMedia
import com.example.geolens.domain.*
import com.example.geolens.domain.evolution.*
import com.example.geolens.domain.observation.*
import java.io.File
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.tls.HandshakeCertificates
import org.junit.Assert.assertEquals
import org.junit.Test

class UsbContractTest {
    private fun <T> Outcome<T>.ok(): T = (this as? Outcome.Success)?.value ?: error("Unexpected $this")

    @Test(timeout = 45000) fun androidClientToPythonTls() {
        val root = File(requireNotNull(System.getProperty("geolens.root")))
        val process = ProcessBuilder(File(root, "build/gateway-env/Scripts/python.exe").path,
            "specs/003-live-recognition/fixture.py").directory(root)
            .redirectError(ProcessBuilder.Redirect.INHERIT).start()
        try {
            val token = newId().toString()
            process.outputStream.write((token + "\n").toByteArray())
            process.outputStream.flush()
            val port = process.inputStream.bufferedReader().readLine().toInt()
            val ca = File(root, "gateway/.local/res/raw/geolens_usb_ca.pem").inputStream().use {
                CertificateFactory.getInstance("X.509").generateCertificate(it) as X509Certificate
            }
            val trust = HandshakeCertificates.Builder().addTrustedCertificate(ca).build()
            val session = GatewaySession(GatewayTransport(clientBuilder = {
                OkHttpClient.Builder().sslSocketFactory(trust.sslSocketFactory(), trust.trustManager)
            }))
            session.configureReceiver("https://127.0.0.1:$port/").ok()
            session.setMode(RunMode.ONLINE)
            val drafts = object : DraftMedia {
                override suspend fun findDraft(id: RecordId) =
                    Outcome.Success(File(root, "app/src/main/res/drawable-nodpi/field_bend.jpg"))
            }
            val ai = ObservationGateway(drafts, session)
            var photo = ObservationSession(inputKind = InputKind.IMPORT, draftMediaId = newId(), mode = RunMode.ONLINE)
            session.setScope(GatewayScope.OBSERVATION, photo.id)
            runBlocking {
                assertEquals(Outcome.Error(Failure.AUTHORIZATION), session.checkConnection())
                session.setBearerToken(session.configuredReceiver()!!, token).ok()
                session.checkConnection().ok()
                fun authorize(request: GatewayRequest) = request.also { session.authorize(it).ok() }
                val result = ai.analyze(photo, authorize(ai.prepareAnalysis(photo).ok())).ok()
                assertEquals(ObservationCategory.LANDFORM, result.category)
                photo = photo.copy(analysis = result)
                repeat(2) {
                    val turn = ai.ask(photo, "观察什么？", authorize(ai.prepareQuestion(photo, "观察什么？").ok())).ok()
                    assertEquals("history=$it", turn.answer)
                    photo = photo.copy(turns = photo.turns + turn)
                }
                val catalog = ReviewedFacts("2026.12.1", listOf(FactRef("uplift.erosion", "test", "ref", "text", "2026.12.1")))
                val geo = EvolutionGateway(drafts, session, catalog)
                val evolution = geo.generate(photo, authorize(geo.prepare(photo).ok())).ok()
                assertEquals(catalog.facts, evolution.stages.last().facts)
                val tasks = MissionGateway(session)
                val scope = newId()
                session.setScope(GatewayScope.MISSION, scope)
                val consent = MissionConsentFields(setOf(ObservationCategory.LANDFORM), null)
                assertEquals("landform-slope", tasks.suggest(authorize(tasks.prepare(scope).ok()), consent).ok().single().templateId)
            }
        } finally {
            process.outputStream.close()
            if (!process.waitFor(4, TimeUnit.SECONDS)) process.destroyForcibly()
        }
    }
}
