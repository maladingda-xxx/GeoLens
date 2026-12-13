package com.example.geolens.data.ai

import com.example.geolens.data.media.DraftMedia
import com.example.geolens.domain.Failure
import com.example.geolens.domain.Outcome
import com.example.geolens.domain.RunMode
import com.example.geolens.domain.Source
import com.example.geolens.domain.observation.Analysis
import com.example.geolens.domain.observation.Candidate
import com.example.geolens.domain.observation.ExplorationAi
import com.example.geolens.domain.observation.ObservationCategory
import com.example.geolens.domain.observation.ObservationSession
import com.example.geolens.domain.observation.QuestionTurn
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import kotlinx.coroutines.CancellationException

/** Online adapter. Every method takes the explicit one-use authorization prepared by the UI. */
class ObservationGateway(
    private val media: DraftMedia,
    private val gateway: GatewaySession,
) : ExplorationAi {
    fun prepareAnalysis(session: ObservationSession): Outcome<GatewayRequest> {
        if (session.mode != RunMode.ONLINE || session.analysis != null) return Outcome.Error(Failure.INVALID_INPUT)
        return gateway.prepare(GatewayOperation.ANALYZE, session.id)
    }

    fun prepareQuestion(session: ObservationSession, question: String): Outcome<GatewayRequest> {
        if (session.mode != RunMode.ONLINE || session.analysis == null || question.trim().length !in 1..500) {
            return Outcome.Error(Failure.INVALID_INPUT)
        }
        return gateway.prepare(GatewayOperation.ASK, session.id)
    }

    override suspend fun analyze(session: ObservationSession): Outcome<Analysis> =
        Outcome.Error(Failure.CONSENT_REQUIRED)

    suspend fun analyze(session: ObservationSession, request: GatewayRequest): Outcome<Analysis> {
        if (session.mode != RunMode.ONLINE || request.operation != GatewayOperation.ANALYZE || request.scopeId != session.id) {
            return Outcome.Error(Failure.CONSENT_REQUIRED)
        }
        val draft = when (val file = media.findDraft(session.draftMediaId)) {
            is Outcome.Error -> return file
            is Outcome.Success -> file.value
        }
        val input = baseInput(request)
        return when (val response = gateway.send(request, input, draft)) {
            is Outcome.Error -> response
            is Outcome.Success -> parseAnalysis(response.value)
        }
    }

    override suspend fun ask(session: ObservationSession, question: String): Outcome<QuestionTurn> =
        Outcome.Error(Failure.CONSENT_REQUIRED)

    suspend fun ask(session: ObservationSession, question: String, request: GatewayRequest): Outcome<QuestionTurn> {
        val analysis = session.analysis
        val clean = question.trim()
        if (session.mode != RunMode.ONLINE || analysis == null || clean.length !in 1..500 ||
            request.operation != GatewayOperation.ASK || request.scopeId != session.id
        ) return Outcome.Error(Failure.INVALID_INPUT)
        if (session.turns.withIndex().any { (index, turn) -> turn.ordinal != index || turn.validate(Source.ONLINE) != null }) {
            return Outcome.Error(Failure.INVALID_INPUT)
        }
        val draft = when (val file = media.findDraft(session.draftMediaId)) {
            is Outcome.Error -> return file
            is Outcome.Success -> file.value
        }
        val input = baseInput(request).apply {
            add("context", context(analysis))
            add("history", JsonArray().apply {
                session.turns.takeLast(8).forEach { turn ->
                    add(JsonObject().apply {
                        addProperty("question", turn.question)
                        addProperty("answer", turn.answer)
                    })
                }
            })
            addProperty("question", clean)
        }
        return when (val response = gateway.send(request, input, draft)) {
            is Outcome.Error -> response
            is Outcome.Success -> try {
                QuestionTurn(session.turns.size, clean, response.value.text("answer"), response.value.text("uncertainty"), Source.ONLINE)
                    .let { turn -> turn.validate(Source.ONLINE)?.let { Outcome.Error(it) } ?: Outcome.Success(turn) }
            } catch (cancelled: CancellationException) { throw cancelled }
              catch (_: RuntimeException) { Outcome.Error(Failure.INVALID_RESPONSE) }
        }
    }

    private fun parseAnalysis(data: JsonObject): Outcome<Analysis> = try {
        val analysis = Analysis(
            ObservationCategory.valueOf(data.text("category")), data.text("title"), data.strings("clues"),
            data.objects("candidates").map { Candidate(it.text("label"), it.text("reason")) },
            data.text("uncertainty"), data.text("nextObservation"), data.boolean("timelineEligible"), Source.ONLINE,
        )
        analysis.validate()?.let { Outcome.Error(it) } ?: Outcome.Success(analysis)
    } catch (cancelled: CancellationException) { throw cancelled }
      catch (_: RuntimeException) { Outcome.Error(Failure.INVALID_RESPONSE) }

    private fun baseInput(request: GatewayRequest) = JsonObject().apply {
        addProperty("requestId", request.requestId.toString())
        addProperty("locale", "zh-CN")
    }

    private fun context(analysis: Analysis) = JsonObject().apply {
        addProperty("category", analysis.category.name)
        add("clues", JsonArray().apply { analysis.clues.forEach(::add) })
    }
}
