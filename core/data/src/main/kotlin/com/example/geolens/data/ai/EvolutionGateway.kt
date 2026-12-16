package com.example.geolens.data.ai

import com.example.geolens.data.evolution.parseStages
import com.example.geolens.data.media.DraftMedia
import com.example.geolens.domain.Failure
import com.example.geolens.domain.Outcome
import com.example.geolens.domain.RunMode
import com.example.geolens.domain.Source
import com.example.geolens.domain.evolution.Evolution
import com.example.geolens.domain.evolution.ReviewedFacts
import com.example.geolens.domain.observation.ObservationSession
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import kotlinx.coroutines.CancellationException

class EvolutionGateway(
    private val media: DraftMedia,
    private val gateway: GatewaySession,
    private val reviewed: ReviewedFacts,
) {
    fun prepare(session: ObservationSession): Outcome<GatewayRequest> {
        val analysis = session.analysis
        if (session.mode != RunMode.ONLINE || analysis == null || !analysis.timelineEligible) {
            return Outcome.Error(Failure.INSUFFICIENT_EVIDENCE)
        }
        return gateway.prepare(GatewayOperation.EVOLUTION, session.id)
    }

    suspend fun generate(session: ObservationSession, request: GatewayRequest): Outcome<Evolution> {
        val analysis = session.analysis
        if (analysis == null || request.operation != GatewayOperation.EVOLUTION || request.scopeId != session.id) {
            return Outcome.Error(Failure.CONSENT_REQUIRED)
        }
        val image = when (val found = media.findDraft(session.draftMediaId)) {
            is Outcome.Error -> return found
            is Outcome.Success -> found.value
        }
        val input = JsonObject().apply {
            addProperty("requestId", request.requestId.toString())
            addProperty("locale", "zh-CN")
            add("context", JsonObject().apply {
                addProperty("category", analysis.category.name)
                add("clues", JsonArray().apply { analysis.clues.forEach(::add) })
            })
            addProperty("factCatalogVersion", reviewed.version)
            add("allowedFactIds", JsonArray().apply { reviewed.facts.forEach { add(it.id) } })
        }
        val catalog = if (request.receiver.isDirectModel) JsonObject().apply {
            reviewed.facts.forEach { addProperty(it.id, it.statement) }
        } else null
        return when (val response = gateway.send(request, input, image, catalog)) {
            is Outcome.Error -> response
            is Outcome.Success -> try {
                val evolution = parseStages(response.value.text("title"), response.value.objects("stages"), Source.ONLINE, reviewed)
                val dated = Regex("""[0-9一二三四五六七八九十百千万亿]+(?:[.．][0-9]+)?\s*(?:[万亿千百]*年|Ma\b|Ga\b|Myr\b)""", RegexOption.IGNORE_CASE)
                require(!dated.containsMatchIn(evolution.title))
                require(evolution.stages.none { it.age != null || dated.containsMatchIn(it.name) ||
                    dated.containsMatchIn(it.reconstruction.orEmpty()) })
                Outcome.Success(evolution)
            } catch (cancelled: CancellationException) { throw cancelled }
              catch (_: RuntimeException) { Outcome.Error(Failure.INVALID_RESPONSE) }
        }
    }
}
