package com.example.geolens.data.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.example.geolens.domain.Failure
import com.example.geolens.domain.Outcome

/** Only active while the app is in the foreground and the user explicitly started a session. */
class ForegroundLocationFeed(context: Context) {
    private val app = context.applicationContext
    private val manager = app.getSystemService(LocationManager::class.java)
    private var listener: LocationListener? = null

    fun start(onPoint: (Location) -> Unit): Outcome<Unit> {
        stop()
        val lm = manager ?: return Outcome.Error(Failure.LOCATION_UNAVAILABLE)
        if (ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return Outcome.Error(Failure.DENIED)
        }
        if (!LocationManagerCompat.isLocationEnabled(lm)) return Outcome.Error(Failure.LOCATION_DISABLED)
        val provider = when {
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            else -> return Outcome.Error(Failure.LOCATION_UNAVAILABLE)
        }
        val callback = LocationListener { location -> if (location.accuracy.isFinite() && location.accuracy <= 50f) onPoint(location) }
        return try {
            @SuppressLint("MissingPermission")
            lm.requestLocationUpdates(provider, 5_000L, 0f, callback, Looper.getMainLooper())
            listener = callback
            Outcome.Success(Unit)
        } catch (_: SecurityException) { Outcome.Error(Failure.DENIED) }
          catch (_: IllegalArgumentException) { Outcome.Error(Failure.LOCATION_UNAVAILABLE) }
    }

    fun stop() {
        val current = listener ?: return
        listener = null
        runCatching { manager?.removeUpdates(current) }
    }
}
