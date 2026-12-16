package com.example.geolens.data.location

import android.content.Context
import com.example.geolens.data.ai.*
import com.example.geolens.domain.Coordinates
import kotlin.math.*
import kotlinx.coroutines.*

data class Park(val name: String, val english: String, val point: Coordinates, val tags: List<String>, val url: String) {
    fun distanceKm(from: Coordinates): Double {
        val a = Math.toRadians(from.latitude)
        val b = Math.toRadians(point.latitude)
        val c = Math.toRadians(from.longitude-point.longitude)
        val h = sin((a-b)/2).pow(2) + cos(a)*cos(b)*sin(c/2).pow(2)
        return 12742 * asin(sqrt(h.coerceIn(0.0, 1.0)))
    }

    fun matches(query: String) = name.contains(query,true) || english.contains(query,true) ||
        tags.any { it.contains(query) }
}

object ParkIndex {
    @Volatile private var cache: List<Park>? = null
    suspend fun load(context: Context): List<Park> = cache ?: withContext(Dispatchers.IO) {
        CatalogJson.read(context.applicationContext, "field/parks.json").asJsonObject.objects("parks").map {
            Park(it.text("name"), it.text("english"), Coordinates(it.number("lat"), it.number("lon")),
                it.strings("tags"), it.text("link").also { link -> require(link.startsWith("https://www.unesco.org/")) })
        }.also { cache = it }
    }
}
