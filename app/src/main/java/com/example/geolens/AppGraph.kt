package com.example.geolens

import android.content.Context
import com.example.geolens.data.ai.GatewaySession
import com.example.geolens.data.ai.MockObservationAi
import com.example.geolens.data.ai.MissionGateway
import com.example.geolens.data.ai.ObservationGateway
import com.example.geolens.data.ai.EvolutionGateway
import com.example.geolens.data.evolution.LocalEvolutionCatalog
import com.example.geolens.data.db.GeoLensDatabase
import com.example.geolens.data.location.CurrentLocationReader
import com.example.geolens.data.media.ArchiveMediaStore
import com.example.geolens.data.media.DraftImageStore
import com.example.geolens.data.discovery.DiscoveryRepository
import com.example.geolens.data.location.ForegroundLocationFeed
import com.example.geolens.data.mission.LocalMissionSuggestions
import com.example.geolens.data.mission.MissionRepository
import com.example.geolens.data.preferences.PreferencesStore
import com.example.geolens.data.track.TrackRepository
import com.example.geolens.domain.UtcClock
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class AppGraph(
    context: Context,
    val io: CoroutineDispatcher = Dispatchers.IO,
    val clock: UtcClock = UtcClock.System,
    val processScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    databaseFactory: ((Context) -> GeoLensDatabase)? = null,
    gatewayFactory: () -> GatewaySession = { GatewaySession() },
) {
    private val appContext = context.applicationContext

    val database: GeoLensDatabase by lazy {
        databaseFactory?.invoke(appContext) ?: GeoLensDatabase.create(appContext)
    }
    val draftImages: DraftImageStore by lazy { DraftImageStore(appContext, io) }
    val archiveMedia: ArchiveMediaStore by lazy { ArchiveMediaStore(appContext, io) }
    val discoveries: DiscoveryRepository by lazy { DiscoveryRepository(database, archiveMedia, clock) }
    val location: CurrentLocationReader by lazy { CurrentLocationReader(appContext) }
    val locationFeed: ForegroundLocationFeed by lazy { ForegroundLocationFeed(appContext) }
    val preferences: PreferencesStore by lazy { PreferencesStore(appContext, BuildConfig.SERVICE_URL.ifEmpty { null }) }
    val localMissions: LocalMissionSuggestions by lazy { LocalMissionSuggestions(appContext) }
    val missions: MissionRepository by lazy { MissionRepository(database, discoveries, localMissions, clock) }
    val tracks: TrackRepository by lazy { TrackRepository(database, clock) }
    val gateway: GatewaySession by lazy(gatewayFactory)
    val mockAi: MockObservationAi by lazy { MockObservationAi(appContext) }
    val localAi by lazy { com.example.geolens.data.ai.LocalVision(appContext, draftImages, evolutionCatalog) }
    val onlineAi: ObservationGateway by lazy { ObservationGateway(draftImages, gateway) }
    val missionGateway: MissionGateway by lazy {
        MissionGateway(gateway) {
            localMissions.all().mapNotNull { template ->
                template.category?.let { template.templateId to it }
            }.toMap()
        }
    }
    val evolutionCatalog: LocalEvolutionCatalog by lazy { LocalEvolutionCatalog(appContext) }
    val evolutionGateway: EvolutionGateway by lazy {
        EvolutionGateway(draftImages, gateway, evolutionCatalog.facts())
    }
}
