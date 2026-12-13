package com.example.geolens.data.ai

import com.example.geolens.domain.Failure
import com.example.geolens.domain.Outcome
import com.example.geolens.domain.RecordId
import com.example.geolens.domain.RunMode
import com.example.geolens.domain.mission.MissionOrigin
import com.example.geolens.domain.mission.MissionSuggestionReply
import com.example.geolens.domain.mission.ReasonCode
import com.example.geolens.domain.observation.ObservationCategory
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import kotlinx.coroutines.CancellationException

data class MissionConsentFields(
    val interests: Set<ObservationCategory>?,
    val recentCategoryCounts: Map<ObservationCategory, Int>?,
)

class MissionGateway(
    private val gateway: GatewaySession,
    private val templates: () -> Map<String, ObservationCategory> = { emptyMap() },
) {
    fun prepare(scopeId: RecordId): Outcome<GatewayRequest> {
        if (gateway.currentMode() != RunMode.ONLINE) return Outcome.Error(Failure.NOT_CONFIGURED)
        return gateway.prepare(GatewayOperation.MISSION, scopeId)
    }

    suspend fun suggest(request: GatewayRequest, consent: MissionConsentFields): Outcome<List<MissionSuggestionReply>> {
        if (request.operation != GatewayOperation.MISSION) return Outcome.Error(Failure.INVALID_INPUT)
        val input = JsonObject().apply {
            addProperty("requestId", request.requestId.toString())
            addProperty("locale", "zh-CN")
            consent.interests?.let { chosen -> add("interests", JsonArray().apply { chosen.map { it.name }.sorted().forEach(::add) }) }
            consent.recentCategoryCounts?.takeIf { it.isNotEmpty() }?.let { counts ->
                add("recentCategoryCounts", JsonObject().apply {
                    counts.forEach { (category, value) -> addProperty(category.name, value.coerceAtLeast(0)) }
                })
            }
        }
        val catalog = if (request.receiver.isDirectModel) JsonObject().apply {
            templates().forEach { (id, category) -> addProperty(id, category.name) }
        } else null
        return when (val response = gateway.send(request, input, modelCatalog = catalog)) {
            is Outcome.Error -> response
            is Outcome.Success -> try {
                val replies = response.value.objects("suggestions").map { item ->
                    val reason = ReasonCode.valueOf(item.text("reasonCode"))
                    val category = item.get("category")?.takeUnless { it.isJsonNull }?.asString?.let(ObservationCategory::valueOf)
                    if (reason == ReasonCode.INTEREST && category !in consent.interests.orEmpty()) return Outcome.Error(Failure.INVALID_RESPONSE)
                    if (reason == ReasonCode.RECENT_ACTIVITY && (consent.recentCategoryCounts?.get(category) ?: 0) <= 0) return Outcome.Error(Failure.INVALID_RESPONSE)
                    if (reason == ReasonCode.REGION_CONTEXT) return Outcome.Error(Failure.INVALID_RESPONSE)
                    MissionSuggestionReply(item.text("templateId"), category, reason)
                }
                if (replies.size !in 1..3) Outcome.Error(Failure.INVALID_RESPONSE) else Outcome.Success(replies)
            } catch (cancelled: CancellationException) { throw cancelled }
              catch (_: RuntimeException) { Outcome.Error(Failure.INVALID_RESPONSE) }
        }
    }
}
