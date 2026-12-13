package com.example.geolens.data.discovery

import com.example.geolens.domain.Source
import com.example.geolens.domain.evolution.AgeRange
import com.example.geolens.domain.evolution.Evolution
import com.example.geolens.domain.evolution.FactRef
import com.example.geolens.domain.evolution.SceneCue
import com.example.geolens.domain.evolution.Stage
import com.example.geolens.domain.evolution.validate
import com.example.geolens.domain.observation.Analysis
import com.example.geolens.domain.observation.Candidate
import com.example.geolens.domain.observation.ObservationCategory
import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import java.io.StringReader

/** Versioned local snapshots. They are parsed defensively; an unreadable row is not shown as complete. */
object SnapshotCodec {
    private const val VERSION = 1
    private val gson = GsonBuilder().setStrictness(Strictness.STRICT).create()

    fun encodeAnalysis(value: Analysis): String = JsonObject().apply {
        addProperty("schemaVersion", VERSION); addProperty("category", value.category.name)
        addProperty("title", value.title); add("clues", JsonArray().apply { value.clues.forEach(::add) })
        add("candidates", JsonArray().apply { value.candidates.forEach { add(JsonObject().apply {
            addProperty("label", it.label); addProperty("reason", it.reason)
        }) } })
        addProperty("uncertainty", value.uncertainty); addProperty("nextObservation", value.nextObservation)
        addProperty("timelineEligible", value.timelineEligible); addProperty("source", value.source.name)
    }.toString()

    fun decodeAnalysis(text: String): Analysis? = try {
        val root = parse(text)
        require(root.int("schemaVersion") == VERSION)
        val analysis = Analysis(
            ObservationCategory.valueOf(root.str("category")), root.str("title"),
            root.array("clues").map { it.asString }, root.array("candidates").map {
                Candidate(it.asJsonObject.str("label"), it.asJsonObject.str("reason"))
            },
            root.str("uncertainty"), root.str("nextObservation"), root.bool("timelineEligible"),
            Source.valueOf(root.str("source")),
        )
        analysis.takeIf { it.validate() == null }
    } catch (_: RuntimeException) { null }

    fun encodeEvolution(value: Evolution): String = JsonObject().apply {
        addProperty("schemaVersion", VERSION); addProperty("title", value.title); addProperty("source", value.source.name)
        add("stages", JsonArray().apply { value.stages.forEach { stage ->
            add(JsonObject().apply {
                addProperty("order", stage.order); addProperty("name", stage.name)
                addProperty("sceneCue", stage.sceneCue.name); addProperty("reconstruction", stage.reconstruction)
                add("age", stage.age?.let { JsonObject().apply { addProperty("olderMa", it.olderMa); addProperty("youngerMa", it.youngerMa) } })
                add("facts", JsonArray().apply { stage.facts.forEach { fact -> add(JsonObject().apply {
                    addProperty("id", fact.id); addProperty("sourceTitle", fact.sourceTitle); addProperty("reference", fact.reference)
                    addProperty("statement", fact.statement); addProperty("catalogVersion", fact.catalogVersion)
                }) } })
            })
        } })
    }.toString()

    fun decodeEvolution(text: String): Evolution? = try {
        val root = parse(text)
        require(root.int("schemaVersion") == VERSION)
        val evolution = Evolution(root.str("title"), Source.valueOf(root.str("source")), root.array("stages").map { item ->
            val stage = item.asJsonObject
            Stage(
                stage.int("order"), stage.str("name"), SceneCue.valueOf(stage.str("sceneCue")),
                stage.get("age").takeUnless { it == null || it.isJsonNull }?.asJsonObject?.let { AgeRange(it.num("olderMa"), it.num("youngerMa")) },
                stage.get("reconstruction")?.takeUnless { it.isJsonNull }?.asString,
                stage.array("facts").map {
                    val fact = it.asJsonObject
                    FactRef(fact.str("id"), fact.str("sourceTitle"), fact.str("reference"), fact.str("statement"), fact.str("catalogVersion"))
                },
            )
        })
        evolution.takeIf { it.validate() == null }
    } catch (_: RuntimeException) { null }

    private fun parse(text: String): JsonObject = JsonReader(StringReader(text)).use { reader ->
        reader.strictness = Strictness.STRICT
        val element = gson.fromJson<com.google.gson.JsonElement>(reader, com.google.gson.JsonElement::class.java)
        require(reader.peek() == com.google.gson.stream.JsonToken.END_DOCUMENT && element.isJsonObject)
        element.asJsonObject
    }
    private fun JsonObject.str(key: String) = get(key).takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }!!.asString
    private fun JsonObject.bool(key: String) = get(key).takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isBoolean }!!.asBoolean
    private fun JsonObject.num(key: String) = get(key).takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }!!.asDouble
    private fun JsonObject.int(key: String) = num(key).also { require(it == it.toInt().toDouble()) }.toInt()
    private fun JsonObject.array(key: String) = get(key).takeIf { it.isJsonArray }!!.asJsonArray
}
