package com.example.geolens.data.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.example.geolens.domain.Coordinates
import com.example.geolens.domain.Failure
import com.example.geolens.domain.LocationFix
import com.example.geolens.domain.Outcome
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

class CurrentLocationReader(context: Context) {
    private val app = context.applicationContext
    private val manager = app.getSystemService(LocationManager::class.java)

    enum class Access { NONE, APPROXIMATE, PRECISE }

    fun access(): Access = when {
        has(Manifest.permission.ACCESS_FINE_LOCATION) -> Access.PRECISE
        has(Manifest.permission.ACCESS_COARSE_LOCATION) -> Access.APPROXIMATE
        else -> Access.NONE
    }

    fun enabled(): Boolean = manager?.let(LocationManagerCompat::isLocationEnabled) == true

    suspend fun read(): Outcome<LocationFix> {
        val lm = manager ?: return Outcome.Error(Failure.LOCATION_UNAVAILABLE)
        val requestedAccess = access()
        if (requestedAccess == Access.NONE) return Outcome.Error(Failure.DENIED)
        if (!enabled()) return Outcome.Error(Failure.LOCATION_DISABLED)
        val allowed = if (requestedAccess == Access.PRECISE) listOf("fused", LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            else listOf("fused", LocationManager.NETWORK_PROVIDER)
        val providers = try { lm.getProviders(true).filter { it in allowed }.distinct() }
            catch (_: SecurityException) { return Outcome.Error(Failure.DENIED) }
        if (providers.isEmpty()) return Outcome.Error(Failure.LOCATION_UNAVAILABLE)

        val found = withTimeoutOrNull(14_000) { firstFix(lm, providers) }
        // Read access again: precise data must not escape after a permission downgrade.
        return when {
            access() != requestedAccess -> Outcome.Error(Failure.DENIED)
            !enabled() -> Outcome.Error(Failure.LOCATION_DISABLED)
            found == null -> Outcome.Error(Failure.TIMEOUT)
            found is Outcome.Success -> Outcome.Success(found.value.copy(approximate = requestedAccess == Access.APPROXIMATE))
            else -> found
        }
    }

    private suspend fun firstFix(lm: LocationManager, providers: List<String>): Outcome<LocationFix> = coroutineScope {
        val results = Channel<Outcome<LocationFix>>(providers.size)
        val jobs = providers.map { provider -> launch { results.send(readProvider(lm, provider)) } }
        try {
            var failure = Failure.LOCATION_UNAVAILABLE
            repeat(providers.size) {
                when (val response = results.receive()) {
                    is Outcome.Success -> return@coroutineScope response
                    is Outcome.Error -> if (response.reason == Failure.DENIED) failure = response.reason
                }
            }
            Outcome.Error(failure)
        } finally {
            jobs.forEach { it.cancel() }
            results.cancel()
        }
    }

    @SuppressLint("MissingPermission") // Checked before subscribing; SecurityException covers a concurrent revoke.
    private suspend fun readProvider(lm: LocationManager, provider: String): Outcome<LocationFix> =
        suspendCancellableCoroutine { callback ->
            val cancel = CancellationSignal()
            callback.invokeOnCancellation { cancel.cancel() }
            try {
                LocationManagerCompat.getCurrentLocation(lm, provider, cancel, ContextCompat.getMainExecutor(app)) { location ->
                    if (callback.isActive) {
                        val fix = location?.validFix(false)
                        callback.resume(if (fix != null) Outcome.Success(fix) else Outcome.Error(Failure.LOCATION_UNAVAILABLE))
                    }
                }
            } catch (_: SecurityException) {
                if (callback.isActive) callback.resume(Outcome.Error(Failure.DENIED))
            } catch (_: IllegalArgumentException) {
                if (callback.isActive) callback.resume(Outcome.Error(Failure.LOCATION_UNAVAILABLE))
            }
        }

    private fun has(permission: String): Boolean =
        ContextCompat.checkSelfPermission(app, permission) == PackageManager.PERMISSION_GRANTED
}

internal fun Location.validFix(approximate: Boolean): LocationFix? {
    val current = SystemClock.elapsedRealtimeNanos()
    if (elapsedRealtimeNanos !in 1..current || current - elapsedRealtimeNanos > 20_000_000_000L ||
        latitude !in -90.0..90.0 || longitude !in -180.0..180.0 ||
        !hasAccuracy() || !accuracy.isFinite() || accuracy < 0f || time <= 0L
    ) return null
    return LocationFix(Coordinates(latitude, longitude), accuracy, time, elapsedRealtimeNanos, approximate,
        bearing.takeIf { !approximate && hasBearing() && it.isFinite() })
}
