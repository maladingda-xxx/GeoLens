package com.example.geolens.data.ai

import android.content.Context
import com.example.geolens.domain.Failure
import com.example.geolens.domain.Outcome
import com.example.geolens.domain.RunMode
import com.example.geolens.domain.Source
import com.example.geolens.domain.observation.Analysis
import com.example.geolens.domain.observation.Candidate
import com.example.geolens.domain.observation.ExplorationAi
import com.example.geolens.domain.observation.InputKind
import com.example.geolens.domain.observation.ObservationCategory
import com.example.geolens.domain.observation.ObservationSession
import com.example.geolens.domain.observation.QuestionTurn
import kotlinx.coroutines.delay

class MockObservationAi(context: Context) : ExplorationAi {
    private val app = context.applicationContext
    private val entries by lazy { loadEntries() }

    fun fixtures(): List<MockFixture> = entries.map {
        MockFixture(it.id, it.analysis.title, it.asset, it.analysis.category)
    }

    override suspend fun analyze(session: ObservationSession): Outcome<Analysis> {
        if (session.mode != RunMode.DEMO) return Outcome.Error(Failure.INVALID_INPUT)
        delay(650)
        val entry = session.fixtureId?.let { id -> entries.firstOrNull { it.id == id } }
            ?: entries.first() // Own photos use an explicitly disclosed walkthrough, not a classification.
        val ownPhoto = session.inputKind != InputKind.SAMPLE
        return Outcome.Success(entry.analysis.copy(
            title = if (ownPhoto) "自选照片 · 流程演示" else entry.analysis.title,
            uncertainty = if (ownPhoto) "以下内容只是固定演示，未读取或分析这张照片的内容。${entry.analysis.uncertainty}" else entry.analysis.uncertainty,
        ))
    }

    override suspend fun ask(session: ObservationSession, question: String): Outcome<QuestionTurn> {
        val clean = question.trim()
        if (clean.length !in 1..500 || session.mode != RunMode.DEMO) return Outcome.Error(Failure.INVALID_INPUT)
        delay(550)
        val entry = session.fixtureId?.let { id -> entries.firstOrNull { it.id == id } } ?: entries.first()
        val answer = entry.answers.firstOrNull { clean.contains(it.keyword) }
            ?: entry.answers[session.turns.size % entry.answers.size]
        val turn = QuestionTurn(session.turns.size, clean, answer.text, answer.uncertainty, Source.MOCK)
        return turn.validate(Source.MOCK)?.let { Outcome.Error(it) } ?: Outcome.Success(turn)
    }

    private fun loadEntries(): List<Entry> = CatalogJson.read(app, "mock/observations.json").asJsonObject
        .objects("observations").map { item ->
            val analysis = Analysis(
                ObservationCategory.valueOf(item.text("category")), item.text("title"), item.strings("clues"),
                item.objects("candidates").map { Candidate(it.text("label"), it.text("reason")) },
                item.text("uncertainty"), item.text("nextObservation"), item.boolean("timelineEligible"), Source.MOCK,
            )
            require(analysis.validate() == null)
            Entry(item.text("id"), item.text("asset"), analysis, item.objects("answers").map {
                Answer(it.text("question"), it.text("answer"), it.text("uncertainty"))
            })
        }

    private data class Entry(val id: String, val asset: String, val analysis: Analysis, val answers: List<Answer>)
    private data class Answer(val keyword: String, val text: String, val uncertainty: String)
}

data class MockFixture(val id: String, val title: String, val asset: String, val category: ObservationCategory)
