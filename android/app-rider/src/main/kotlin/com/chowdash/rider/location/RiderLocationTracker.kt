package com.chowdash.rider.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.core.location.LocationListenerCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

data class RiderCoordinate(
    val lat: Double,
    val lng: Double,
    val heading: Double? = null,
    val timestampMs: Long,
)

interface LocationTracker {
    fun observeLocation(): Flow<RiderCoordinate>
}

class AndroidLocationTracker(
    private val context: Context,
    private val minTimeMs: Long = 3_000L,
    private val minDistanceMeters: Float = 5f,
) : LocationTracker {

    @SuppressLint("MissingPermission")
    override fun observeLocation(): Flow<RiderCoordinate> = callbackFlow {
        val hasFine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasFine && !hasCoarse) {
            close()
            return@callbackFlow
        }

        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (locationManager == null) {
            close()
            return@callbackFlow
        }

        val listener = LocationListenerCompat { location ->
            trySend(location.toRiderCoordinate())
        }

        val providers = buildList {
            if (hasFine && locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                add(LocationManager.GPS_PROVIDER)
            }
            if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                add(LocationManager.NETWORK_PROVIDER)
            }
        }

        val lastKnown = providers
            .mapNotNull { provider ->
                runCatching { locationManager.getLastKnownLocation(provider) }.getOrNull()
            }
            .maxByOrNull { it.time }

        if (lastKnown != null) {
            trySend(lastKnown.toRiderCoordinate())
        }

        providers.forEach { provider ->
            runCatching {
                locationManager.requestLocationUpdates(
                    provider,
                    minTimeMs,
                    minDistanceMeters,
                    listener,
                    Looper.getMainLooper(),
                )
            }
        }

        awaitClose {
            runCatching { locationManager.removeUpdates(listener) }
        }
    }

    private fun Location.toRiderCoordinate(): RiderCoordinate = RiderCoordinate(
        lat = latitude,
        lng = longitude,
        heading = if (hasBearing()) bearing.toDouble() else null,
        timestampMs = if (time > 0L) time else System.currentTimeMillis(),
    )
}
