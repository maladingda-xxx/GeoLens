package com.example.geolens.navigation

import com.example.geolens.domain.parseId
import com.example.geolens.domain.RecordId

enum class Tab(val key: String, val label: String) {
    EXPLORE("explore", "探索"), MAP("map", "地图"), LENS("lens", "镜头"),
    MUSEUM("museum", "图鉴"), PROFILE("profile", "我的"),
}

sealed interface Route {
    data class Root(val tab: Tab) : Route
    data class LensForMission(val missionId: RecordId) : Route
    data class Mission(val id: RecordId) : Route
    data class Discovery(val id: RecordId) : Route
    data class MapDiscovery(val id: RecordId) : Route
    data class SessionTimeline(val id: RecordId) : Route
    data class SavedTimeline(val id: RecordId) : Route
    data class SampleTimeline(val id: String) : Route {
        init { require(validSampleId(id)) }
    }
    data object Tasks : Route
    data object Settings : Route
    data object Achievements : Route

    fun encode(): String = when (this) {
        is Root -> "root/${tab.key}"
        is LensForMission -> "lens-mission/$missionId"
        is Mission -> "mission/$id"
        is Discovery -> "discovery/$id"
        is MapDiscovery -> "map-discovery/$id"
        is SessionTimeline -> "session-time/$id"
        is SavedTimeline -> "saved-time/$id"
        is SampleTimeline -> "sample-time/$id"
        Tasks -> "tasks"
        Settings -> "settings"
        Achievements -> "achievements"
    }

    companion object {
        private val sampleId = Regex("[a-z0-9][a-z0-9-]{0,39}")
        private fun validSampleId(id: String) = sampleId.matches(id)

        fun decode(raw: String): Route? {
            if (raw == "tasks") return Tasks
            if (raw == "settings") return Settings
            if (raw == "achievements") return Achievements
            if (raw.length > 80) return null
            val (kind, id) = raw.split('/', limit = 2).takeIf { it.size == 2 } ?: return null
            if (kind == "root") return Tab.entries.firstOrNull { it.key == id }?.let(::Root)
            if (kind == "sample-time") return id.takeIf(::validSampleId)?.let(::SampleTimeline)
            val uuid = parseId(id) ?: return null
            return when (kind) {
                "lens-mission" -> LensForMission(uuid)
                "mission" -> Mission(uuid)
                "discovery" -> Discovery(uuid)
                "map-discovery" -> MapDiscovery(uuid)
                "session-time" -> SessionTimeline(uuid)
                "saved-time" -> SavedTimeline(uuid)
                else -> null
            }
        }
    }
}
