package com.example.geolens.domain.observation

import com.example.geolens.domain.Outcome

interface ExplorationAi {
    suspend fun analyze(session: ObservationSession): Outcome<Analysis>
    suspend fun ask(session: ObservationSession, question: String): Outcome<QuestionTurn>
}
