package com.example.geolens.data.preferences

import android.content.Context
import com.example.geolens.domain.RunMode
import com.example.geolens.domain.observation.ObservationCategory
import com.example.geolens.domain.preferences.Preferences
import com.example.geolens.domain.preferences.Appearance

/** Only durable, non-secret preferences. Credentials and live consent never enter storage. */
class PreferencesStore(context: Context, private val managedUrl: String? = null) {
    private val prefs = context.applicationContext.getSharedPreferences("geolens-preferences", Context.MODE_PRIVATE)

    fun read(): Preferences = Preferences(
        interests = prefs.getStringSet("interests", emptySet()).orEmpty()
            .mapNotNull { runCatching { ObservationCategory.valueOf(it) }.getOrNull() }.toSet(),
        // Legacy DEMO preferences remain offline. Saved samples keep their original source.
        mode = if (prefs.getString("mode", if (managedUrl != null) RunMode.ONLINE.name else null) == RunMode.ONLINE.name) RunMode.ONLINE else RunMode.LOCAL,
        appearance = Appearance.entries.firstOrNull { it.name == prefs.getString("appearance", null) }
            ?: Appearance.LIGHT,
        reduceMotion = prefs.getBoolean("reduceMotion", false),
        gatewayUrl = managedUrl ?: prefs.getString("gatewayUrl", null),
        gatewayName = if (managedUrl != null) "GeoLens" else prefs.getString("gatewayName", null),
        usePersonalKey = managedUrl == null && prefs.getBoolean("usePersonalKey", prefs.getString("gatewayUrl", null) == null),
    )

    fun onlineMap() = prefs.getBoolean("onlineMap", false)
    fun amapEnabled() = prefs.getBoolean("amapConsentV1", false)

    fun onlineMap(enabled: Boolean, amap: Boolean = false) {
        prefs.edit().putBoolean("onlineMap", enabled && !amap)
            .putBoolean("amapConsentV1", enabled && amap).apply()
    }

    fun interests(value: Set<ObservationCategory>) { prefs.edit().putStringSet("interests", value.map { it.name }.toSet()).apply() }
    fun mode(value: RunMode) { prefs.edit().putString("mode", value.name).apply() }
    fun appearance(value: Appearance) { prefs.edit().putString("appearance", value.name).apply() }
    fun reduceMotion(value: Boolean) { prefs.edit().putBoolean("reduceMotion", value).apply() }
    fun gateway(url: String?, name: String?) { prefs.edit().putString("gatewayUrl", url).putString("gatewayName", name).apply() }
    fun usePersonalKey(value: Boolean) { prefs.edit().putBoolean("usePersonalKey", value).apply() }
}
