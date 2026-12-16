package com.example.geolens.domain.preferences

import com.example.geolens.domain.RunMode
import com.example.geolens.domain.observation.ObservationCategory

enum class Appearance { LIGHT, DARK, SYSTEM }

data class Preferences(
    val interests: Set<ObservationCategory> = emptySet(),
    val mode: RunMode = RunMode.LOCAL,
    val reduceMotion: Boolean = false,
    val gatewayUrl: String? = null,
    val gatewayName: String? = null,
    val usePersonalKey: Boolean = gatewayUrl == null,
    val appearance: Appearance = Appearance.LIGHT,
)
