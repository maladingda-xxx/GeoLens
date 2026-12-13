package com.example.geolens.data.mission

import android.content.Context
import com.example.geolens.data.ai.CatalogJson
import com.example.geolens.data.ai.objects
import com.example.geolens.data.ai.text
import com.example.geolens.data.ai.textOrNull
import com.example.geolens.domain.mission.EvidencePolicy
import com.example.geolens.domain.mission.MissionOrigin
import com.example.geolens.domain.mission.MissionTemplate
import com.example.geolens.domain.mission.ReasonCode
import com.example.geolens.domain.observation.ObservationCategory

data class MissionSuggestion(
    val template: MissionTemplate,
    val origin: MissionOrigin,
    val reasonCode: ReasonCode,
    val reason: String,
    val evidencePolicy: EvidencePolicy,
)

class LocalMissionSuggestions(context: Context) {
    private val templates by lazy {
        CatalogJson.read(context.applicationContext, "mock/mission_templates.json").asJsonObject.objects("templates").map {
            MissionTemplate(
                it.text("id"), it.textOrNull("category")?.let(ObservationCategory::valueOf),
                it.text("goal"), it.text("completion"), it.text("safety"),
            )
        }
    }
    fun byId(id: String): MissionTemplate? = templates.firstOrNull { it.templateId == id }
    fun all(): List<MissionTemplate> = templates

    fun suggest(interests: Set<ObservationCategory>, recentCounts: Map<ObservationCategory, Int>, regionAvailable: Boolean): List<MissionSuggestion> {
        val result = mutableListOf<MissionSuggestion>()
        templates.filter { it.category != null && it.category in interests }.take(2).forEach {
            result += MissionSuggestion(it, MissionOrigin.LOCAL, ReasonCode.INTEREST, "因为你关注${it.category!!.label}", EvidencePolicy.REAL_OBSERVATION)
        }
        recentCounts.maxByOrNull { it.value }?.takeIf { it.value > 0 }?.let { (category, _) ->
            templates.firstOrNull { it.templateId !in result.map { s -> s.template.templateId } && it.category == category }?.let {
                result += MissionSuggestion(it, MissionOrigin.LOCAL, ReasonCode.RECENT_ACTIVITY, "延续最近的${category.label}观察", EvidencePolicy.REAL_OBSERVATION)
            }
        }
        if (regionAvailable) {
            templates.firstOrNull { it.templateId !in result.map { s -> s.template.templateId } }?.let {
                result += MissionSuggestion(it, MissionOrigin.LOCAL, ReasonCode.REGION_CONTEXT, "结合你已允许的粗略位置", EvidencePolicy.REAL_OBSERVATION)
            }
        }
        templates.firstOrNull { it.category == null && it.templateId !in result.map { s -> s.template.templateId } }?.let {
            result += MissionSuggestion(it, MissionOrigin.LOCAL, ReasonCode.GENERAL, "第一次也可以从通用观察开始", EvidencePolicy.DEMO_ALLOWED)
        }
        return result.take(4)
    }
}
