package com.example.geolens.domain.evolution

import com.example.geolens.domain.Source

data class AgeRange(val olderMa: Double, val youngerMa: Double)
data class FactRef(
    val id: String,
    val sourceTitle: String,
    val reference: String,
    val statement: String,
    val catalogVersion: String,
)

enum class SceneCue { DEPOSITION, LIFT, EROSION, PRESENT, STATIC }
data class Stage(
    val order: Int,
    val name: String,
    val sceneCue: SceneCue,
    val age: AgeRange?,
    val reconstruction: String?,
    val facts: List<FactRef>,
)
data class Evolution(val title: String, val source: Source, val stages: List<Stage>)
data class ReviewedFacts(val version: String, val facts: List<FactRef>) {
    val byId: Map<String, FactRef> get() = facts.associateBy { it.id }
}

enum class EvolutionError {
    TITLE, STAGE_COUNT, ORDER, AGE, EMPTY_STAGE, UNKNOWN_FACT, CATALOG_VERSION, TEXT,
}

fun Evolution.validate(reviewed: ReviewedFacts? = null): EvolutionError? {
    if (title.isBlank() || title.length > 80) return EvolutionError.TITLE
    if (stages.size !in 3..8) return EvolutionError.STAGE_COUNT
    var previous: AgeRange? = null
    for ((index, stage) in stages.withIndex()) {
        if (stage.order != index) return EvolutionError.ORDER
        if (stage.name.isBlank() || stage.name.length > 80 || stage.reconstruction?.let { it.isBlank() || it.length > 500 } == true) {
            return EvolutionError.TEXT
        }
        val age = stage.age
        if (age != null) {
            if (!age.olderMa.isFinite() || !age.youngerMa.isFinite() ||
                age.olderMa !in age.youngerMa..4600.0 || age.youngerMa < 0.0
            ) return EvolutionError.AGE
            previous?.let {
                if (age.olderMa > it.olderMa || age.youngerMa > it.youngerMa) return EvolutionError.AGE
            }
            previous = age
        }
        if (stage.reconstruction == null && stage.facts.isEmpty()) return EvolutionError.EMPTY_STAGE
        if (reviewed != null) {
            for (fact in stage.facts) {
                val known = reviewed.byId[fact.id] ?: return EvolutionError.UNKNOWN_FACT
                if (fact != known) return EvolutionError.UNKNOWN_FACT
                if (fact.catalogVersion != reviewed.version) return EvolutionError.CATALOG_VERSION
            }
        }
    }
    return null
}
