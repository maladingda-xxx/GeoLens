package com.example.geolens.domain.mission

import com.example.geolens.domain.RecordId
import com.example.geolens.domain.Source
import com.example.geolens.domain.UtcMillis
import com.example.geolens.domain.discovery.Discovery
import com.example.geolens.domain.observation.ObservationCategory

enum class MissionOrigin { LOCAL, ONLINE }
enum class ReasonCode { INTEREST, RECENT_ACTIVITY, REGION_CONTEXT, GENERAL }
enum class EvidencePolicy { DEMO_ALLOWED, REAL_OBSERVATION }

data class MissionTemplate(
    val templateId: String,
    val category: ObservationCategory?,
    val goal: String,
    val completion: String,
    val safety: String,
)
data class Mission(
    val id: RecordId,
    val template: MissionTemplate,
    val origin: MissionOrigin,
    val reason: String,
    val reasonCode: ReasonCode,
    val evidencePolicy: EvidencePolicy,
    val acceptedAt: UtcMillis? = null,
) {
    val accepted: Boolean get() = acceptedAt != null
}
data class MissionEvidence(val missionId: RecordId, val discoveryId: RecordId)
data class MissionSuggestionReply(val templateId: String, val category: ObservationCategory?, val reasonCode: ReasonCode)
data class MissionProgress(val mission: Mission, val evidence: Discovery?) {
    val completed: Boolean get() = mission.accepted && evidence != null
    val realAchievementEligible: Boolean get() = completed && evidence?.source != Source.MOCK &&
        mission.evidencePolicy == EvidencePolicy.REAL_OBSERVATION
}

fun Mission.evidenceAccepts(discovery: Discovery): Boolean {
    if (!accepted) return false
    if (template.category != null && discovery.category != template.category) return false
    return when (evidencePolicy) {
        EvidencePolicy.DEMO_ALLOWED -> true
        EvidencePolicy.REAL_OBSERVATION -> discovery.source != Source.MOCK && discovery.analysis.source == discovery.source &&
            discovery.category != ObservationCategory.UNKNOWN
    }
}

/** Completion is derived; a deleted discovery must not leave a completed task behind. */
fun progressOf(mission: Mission, evidence: Discovery?): MissionProgress =
    MissionProgress(mission, evidence?.takeIf(mission::evidenceAccepts))

data class Achievement(val id: String, val title: String, val condition: String, val completedRealMissions: Int, val target: Int) {
    val achieved: Boolean get() = completedRealMissions >= target
}

fun achievements(progress: List<MissionProgress>): List<Achievement> {
    val completed = progress.filter { it.realAchievementEligible }.distinctBy { it.mission.id }
    val real = completed.size
    val variety = completed.mapNotNull { it.evidence?.category }.distinct().size
    val timelines = completed.mapNotNull { it.evidence?.takeIf { row -> row.evolution != null }?.id }.distinct().size
    return listOf(
        Achievement("first-real", "第一件真实标本", "完成 1 项关联真实观察的任务", real, 1),
        Achievement("three-real", "野外记录者", "完成 3 项关联真实发现的任务", real, 3),
        Achievement("variety", "跨界观察家", "在任务中收集 3 个不同类别的发现", variety, 3),
        Achievement("history", "时间旅人", "在任务中保存 2 条带演变过程的不同发现", timelines, 2),
        Achievement("ten-real", "自然笔记作者", "完成 10 项关联真实发现的任务", real, 10),
    )
}
