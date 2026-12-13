package com.example.geolens.domain.observation

import com.example.geolens.domain.Failure
import com.example.geolens.domain.Outcome
import com.example.geolens.domain.RecordId
import com.example.geolens.domain.RunMode
import com.example.geolens.domain.Source
import com.example.geolens.domain.evolution.Evolution
import com.example.geolens.domain.newId

enum class ObservationCategory(val label: String) {
    ROCK("岩石"), PLANT("植物"), FOSSIL("化石"), LANDFORM("地貌"), UNKNOWN("暂无法判定"),
}

enum class InputKind { CAMERA, IMPORT, SAMPLE }

data class Candidate(val label: String, val reason: String)

data class Analysis(
    val category: ObservationCategory,
    val title: String,
    val clues: List<String>,
    val candidates: List<Candidate>,
    val uncertainty: String,
    val nextObservation: String,
    val timelineEligible: Boolean,
    val source: Source,
) {
    fun validate(): Failure? = when {
        title.isBlank() || title.length > 80 -> Failure.INVALID_RESPONSE
        clues.size !in 1..6 || clues.any { it.isBlank() || it.length > 500 } -> Failure.INVALID_RESPONSE
        candidates.size > 3 || candidates.any {
            it.label.isBlank() || it.label.length > 80 || it.reason.isBlank() || it.reason.length > 500
        } -> Failure.INVALID_RESPONSE
        category != ObservationCategory.UNKNOWN && candidates.isEmpty() -> Failure.INVALID_RESPONSE
        uncertainty.isBlank() || uncertainty.length > 500 -> Failure.INVALID_RESPONSE
        nextObservation.isBlank() || nextObservation.length > 500 -> Failure.INVALID_RESPONSE
        else -> null
    }
}

data class QuestionTurn(
    val ordinal: Int,
    val question: String,
    val answer: String,
    val uncertainty: String,
    val source: Source,
) {
    fun validate(sessionSource: Source): Failure? = when {
        ordinal < 0 || source != sessionSource -> Failure.INVALID_RESPONSE
        question.trim().length !in 1..500 || answer.isBlank() || answer.length > 2000 -> Failure.INVALID_RESPONSE
        uncertainty.isBlank() || uncertainty.length > 500 -> Failure.INVALID_RESPONSE
        else -> null
    }
}

data class ObservationSession(
    val id: RecordId = newId(),
    val inputKind: InputKind,
    val draftMediaId: RecordId,
    val fixtureId: String? = null,
    val mode: RunMode,
    val generation: Long = 0,
    val analysis: Analysis? = null,
    val turns: List<QuestionTurn> = emptyList(),
    val evolution: Evolution? = null,
    val originMissionId: RecordId? = null,
) {
    val source: Source get() = if (mode == RunMode.DEMO) Source.MOCK else Source.ONLINE

    fun isComplete(): Boolean = analysis?.let { result ->
        result.validate() == null && result.source == source &&
            turns.withIndex().all { (index, turn) ->
                turn.ordinal == index && turn.validate(source) == null
            } && (evolution == null || evolution.source == source)
    } == true
}
