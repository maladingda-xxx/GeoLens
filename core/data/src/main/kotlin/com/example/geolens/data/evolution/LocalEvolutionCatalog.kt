package com.example.geolens.data.evolution

import android.content.Context
import com.example.geolens.data.ai.CatalogJson
import com.example.geolens.data.ai.integer
import com.example.geolens.data.ai.number
import com.example.geolens.data.ai.objects
import com.example.geolens.data.ai.strings
import com.example.geolens.data.ai.text
import com.example.geolens.data.ai.textOrNull
import com.example.geolens.domain.Source
import com.example.geolens.domain.evolution.AgeRange
import com.example.geolens.domain.evolution.Evolution
import com.example.geolens.domain.evolution.FactRef
import com.example.geolens.domain.evolution.ReviewedFacts
import com.example.geolens.domain.evolution.SceneCue
import com.example.geolens.domain.evolution.Stage
import com.example.geolens.domain.evolution.validate

class LocalEvolutionCatalog(context: Context) {
    private val app = context.applicationContext
    private val reviewed: ReviewedFacts by lazy { loadFacts() }
    private val loadedSamples: List<EvolutionSample> by lazy { loadSamples() }

    fun facts(): ReviewedFacts = reviewed
    fun samples(): List<EvolutionSample> = loadedSamples
    fun sample(id: String): EvolutionSample? = loadedSamples.firstOrNull { it.id == id }
    fun allowedIds(): List<String> = reviewed.facts.map(FactRef::id)

    private fun loadFacts(): ReviewedFacts {
        val root = CatalogJson.read(app, "mock/facts.json").asJsonObject
        val version = root.text("version")
        val facts = root.objects("facts").map {
            FactRef(it.text("id"), it.text("sourceTitle"), it.text("reference"), it.text("statement"), version)
        }
        require(facts.map { it.id }.distinct().size == facts.size && facts.size in 1..64)
        return ReviewedFacts(version, facts)
    }

    private fun loadSamples(): List<EvolutionSample> = CatalogJson.read(app, "mock/evolutions.json")
        .asJsonObject.objects("samples").map { item ->
            val evolution = parseStages(item.text("title"), item.objects("stages"), Source.MOCK, reviewed)
            EvolutionSample(item.text("id"), item.text("title"), item.text("asset"), evolution)
        }.also { require(it.size >= 2) }
}

data class EvolutionSample(val id: String, val title: String, val asset: String, val evolution: Evolution)

internal fun parseStages(
    title: String,
    raw: List<com.google.gson.JsonObject>,
    source: Source,
    reviewed: ReviewedFacts,
): Evolution {
    val stages = raw.map { item ->
        val facts = item.strings("factIds").distinct().mapNotNull(reviewed.byId::get)
        val reconstruction = item.textOrNull("reconstruction")
        val age = item.get("age")?.takeUnless { it.isJsonNull }?.asJsonObject?.let {
            AgeRange(it.number("olderMa"), it.number("youngerMa"))
        }
        Stage(item.integer("order"), item.text("name"), SceneCue.valueOf(item.text("sceneCue")), age, reconstruction, facts)
    }
    // Removing an unknown ID cannot silently leave a content-free stage: validate the whole group.
    return Evolution(title, source, stages).also { require(it.validate(reviewed) == null) }
}
