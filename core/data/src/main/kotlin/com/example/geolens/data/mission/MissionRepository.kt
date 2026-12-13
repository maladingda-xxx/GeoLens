package com.example.geolens.data.mission

import androidx.room.withTransaction
import com.example.geolens.data.db.GeoLensDatabase
import com.example.geolens.data.db.MissionEvidenceRecord
import com.example.geolens.data.db.MissionRecord
import com.example.geolens.data.discovery.DiscoveryRepository
import com.example.geolens.domain.Failure
import com.example.geolens.domain.Outcome
import com.example.geolens.domain.RecordId
import com.example.geolens.domain.UtcClock
import com.example.geolens.domain.mission.EvidencePolicy
import com.example.geolens.domain.mission.Mission
import com.example.geolens.domain.mission.MissionOrigin
import com.example.geolens.domain.mission.MissionProgress
import com.example.geolens.domain.mission.MissionTemplate
import com.example.geolens.domain.mission.ReasonCode
import com.example.geolens.domain.mission.evidenceAccepts
import com.example.geolens.domain.mission.progressOf
import com.example.geolens.domain.newId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first

class MissionRepository(
    private val database: GeoLensDatabase,
    private val discoveries: DiscoveryRepository,
    private val suggestions: LocalMissionSuggestions,
    private val clock: UtcClock,
) {
    private val dao get() = database.missionDao()

    fun observe(): Flow<List<MissionProgress>> = combine(
        dao.observeMissions(), dao.observeEvidence(), discoveries.observe(),
    ) { missions, evidence, saved ->
        val byId = saved.associateBy { it.id.toString() }
        missions.map { record ->
            val mission = record.toDomain() ?: return@map null
            progressOf(mission, evidence.firstOrNull { it.missionId == record.id }?.discoveryId?.let(byId::get))
        }.filterNotNull()
    }

    suspend fun accept(template: MissionTemplate, origin: MissionOrigin, reason: String, reasonCode: ReasonCode, policy: EvidencePolicy): Outcome<RecordId> = try {
        val id = newId()
        dao.insertMission(MissionRecord(id.toString(), template.templateId, origin.name, reasonCode.name, policy.name, template.category?.name))
        dao.accept(id.toString(), clock.now())
        Outcome.Success(id)
    } catch (_: Exception) { Outcome.Error(Failure.STORAGE) }

    suspend fun ensureAccepted(template: MissionTemplate, origin: MissionOrigin, reason: String, reasonCode: ReasonCode, policy: EvidencePolicy): Outcome<RecordId> = try {
        val existing = dao.observeMissions().first().firstOrNull { it.templateId == template.templateId && it.acceptedAt != null }
        if (existing != null) {
            val id = com.example.geolens.domain.parseId(existing.id) ?: return Outcome.Error(Failure.STORAGE)
            Outcome.Success(id)
        } else accept(template, origin, reason, reasonCode, policy)
    } catch (_: Exception) { Outcome.Error(Failure.STORAGE) }

    suspend fun link(missionId: RecordId, discoveryId: RecordId): Outcome<Unit> {
        val mission = try { dao.find(missionId.toString())?.toDomain() } catch (_: Exception) { null }
            ?: return Outcome.Error(Failure.NOT_FOUND)
        if (!mission.accepted) return Outcome.Error(Failure.INVALID_INPUT)
        val discovery = when (val found = discoveries.get(discoveryId)) {
            is Outcome.Error -> return found
            is Outcome.Success -> found.value
        }
        if (!mission.evidenceAccepts(discovery)) return Outcome.Error(Failure.INVALID_INPUT)
        return try {
            database.withTransaction {
                // An existing evidence edge is replaced atomically, never accumulated as progress.
                dao.deleteEvidence(missionId.toString())
                dao.insertEvidence(MissionEvidenceRecord(missionId.toString(), discoveryId.toString()))
            }
            Outcome.Success(Unit)
        } catch (_: Exception) { Outcome.Error(Failure.STORAGE) }
    }

    suspend fun unlink(missionId: RecordId): Outcome<Unit> = try {
        dao.deleteEvidence(missionId.toString()); Outcome.Success(Unit)
    } catch (_: Exception) { Outcome.Error(Failure.STORAGE) }

    suspend fun remove(missionId: RecordId): Outcome<Unit> = try {
        dao.deleteMission(missionId.toString()); Outcome.Success(Unit)
    } catch (_: Exception) { Outcome.Error(Failure.STORAGE) }

    private fun MissionRecord.toDomain(): Mission? {
        return try {
            val template = suggestions.byId(templateId) ?: return null
            val parsedId = com.example.geolens.domain.parseId(id) ?: return null
            val code = ReasonCode.valueOf(reasonCode ?: return null)
            Mission(parsedId, template, MissionOrigin.valueOf(source), template.goal, code,
                EvidencePolicy.valueOf(evidencePolicy), acceptedAt)
        } catch (_: Exception) { null }
    }
}
