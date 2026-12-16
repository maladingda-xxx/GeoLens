package com.example.geolens.data.location

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.example.geolens.domain.Coordinates
import com.google.gson.JsonParser
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.*
import kotlinx.coroutines.*
import okhttp3.*

data class Conditions(val celsius: Double, val windKmh: Double, val observedAt: Long)
data class Relief(val heights: List<Double>, val side: Int)

/** Only queried from explicit map / weather / terrain actions. No shared AI client or cookies. */
class FieldNetwork private constructor(context: Context) {
    private val client = OkHttpClient.Builder()
        .followRedirects(false).followSslRedirects(false)
        .callTimeout(12, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()
    private val tiles = client.newBuilder()
        .cache(Cache(File(context.cacheDir, "map-tiles"), 48L * 1024 * 1024))
        .addNetworkInterceptor { chain ->
            val reply = chain.proceed(chain.request())
            if (reply.isSuccessful && reply.header("Cache-Control") == null && reply.header("Expires") == null)
                reply.newBuilder().header("Cache-Control", "public, max-age=604800").build()
            else reply
        }.build()
    private val tileThreads = Dispatchers.IO.limitedParallelism(3)

    private fun read(url: String, http: OkHttpClient = client): ByteArray {
        val request = Request.Builder().url(url)
            .header("User-Agent", "GeoLens-Field-Android/1.3.1 (com.example.geolens)").build()
        return http.newCall(request).execute().use { response ->
            check(response.isSuccessful)
            val source = requireNotNull(response.body).source()
            check(!source.request(524289))
            source.readByteArray()
        }
    }

    suspend fun tile(z: Int, x: Int, y: Int): Bitmap? = withContext(tileThreads) {
        ensureActive()
        try {
            val data = read("https://tile.openstreetmap.org/$z/$x/$y.png", tiles)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
            if (bounds.outWidth == 256 && bounds.outHeight == 256)
                BitmapFactory.decodeByteArray(data, 0, data.size) else null
        } catch (_: java.io.IOException) { null } catch (_: IllegalStateException) { null }
    }

    suspend fun weather(point: Coordinates): Conditions = withContext(Dispatchers.IO) {
        val url = "https://api.open-meteo.com/v1/forecast?latitude=" + decimal(point.latitude, 1) +
            "&longitude=" + decimal(point.longitude, 1) +
            "&current=temperature_2m,wind_speed_10m&timeformat=unixtime"
        parseWeather(read(url).toString(Charsets.UTF_8))
    }

    suspend fun relief(point: Coordinates): Relief = withContext(Dispatchers.IO) {
        val grid = reliefGrid(point)
        val url = "https://api.open-meteo.com/v1/elevation?latitude=" +
            grid.joinToString(",") { decimal(it.latitude, 4) } +
            "&longitude=" + grid.joinToString(",") { decimal(it.longitude, 4) }
        parseRelief(read(url).toString(Charsets.UTF_8))
    }

    companion object {
        private var shared: FieldNetwork? = null
        @Synchronized fun get(context: Context) = shared ?: FieldNetwork(context.applicationContext).also { shared = it }
        private fun decimal(v: Double, places: Int) = String.format(Locale.US, "%." + places + "f", v)
        internal fun reliefGrid(point: Coordinates): List<Coordinates> {
            val lat = round(point.latitude * 100) / 100
            val lon = round(point.longitude * 100) / 100
            require(abs(lat) <= 85)
            return List(81) { i -> Coordinates(lat + (4 - i / 9)*.005,
                (540 + lon + (i % 9 - 4)*.005/cos(Math.toRadians(lat))) % 360 - 180) }
        }
        internal fun parseWeather(text: String): Conditions {
            val current = JsonParser.parseString(text).asJsonObject.getAsJsonObject("current")
            return Conditions(current["temperature_2m"].asDouble, current["wind_speed_10m"].asDouble,
                current["time"].asLong * 1000).also {
                require(it.celsius in -110.0..70.0 && it.windKmh in 0.0..500.0 && it.observedAt > 0)
            }
        }
        internal fun parseRelief(text: String): Relief {
            val heights = JsonParser.parseString(text).asJsonObject.getAsJsonArray("elevation").map { it.asDouble }
            require(heights.size == 81 && heights.all { it in -12000.0..9000.0 })
            return Relief(heights, 9)
        }
    }
}
