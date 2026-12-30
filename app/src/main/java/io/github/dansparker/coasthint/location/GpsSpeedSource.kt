package io.github.dansparker.coasthint.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.merge

/**
 * Positions at 1 Hz from the GPS chip and from Google's location service. The service alone is
 * not enough: on some phones it delivers only rough positions without speed while driving.
 */
// The service checks the location permission before collecting these flows.
@SuppressLint("MissingPermission")
class GpsSpeedSource(context: Context) : SpeedSource {
    private val client = LocationServices.getFusedLocationProviderClient(context)
    private val manager = context.getSystemService(LocationManager::class.java)

    override fun speeds(): Flow<SpeedSample> = flow {
        val selector = FixSelector()
        emitAll(
            fixes().filter(selector::accept)
                .mapNotNull { fix -> fix.speedMps?.let { SpeedSample(fix.elapsedMillis, it) } },
        )
    }

    /** Everything both sources deliver; pick the usable ones with a [FixSelector]. */
    fun fixes(): Flow<PositionFix> = merge(chipFixes(), fusedFixes())

    fun satellites(): Flow<Satellites> = callbackFlow {
        val callback = object : GnssStatus.Callback() {
            override fun onSatelliteStatusChanged(status: GnssStatus) {
                val visible = status.satelliteCount
                trySend(Satellites(used = (0 until visible).count(status::usedInFix), visible = visible))
            }
        }
        manager.registerGnssStatusCallback(callback, Handler(Looper.getMainLooper()))
        awaitClose { manager.unregisterGnssStatusCallback(callback) }
    }

    private fun chipFixes(): Flow<PositionFix> = callbackFlow {
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                trySend(location.toFix(FixSource.GPS))
            }

            // Without these, Android before 11 crashes when GPS is switched on or off.
            override fun onProviderEnabled(provider: String) = Unit
            override fun onProviderDisabled(provider: String) = Unit

            @Deprecated("Still called by old Android versions")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        }
        if (LocationManager.GPS_PROVIDER in manager.allProviders) {
            manager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER, INTERVAL_MILLIS, 0f, listener, Looper.getMainLooper(),
            )
        }
        awaitClose { manager.removeUpdates(listener) }
    }

    private fun fusedFixes(): Flow<PositionFix> = callbackFlow {
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, INTERVAL_MILLIS)
            .setMinUpdateIntervalMillis(INTERVAL_MILLIS)
            .build()
        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.locations.forEach { trySend(it.toFix(FixSource.FUSED)) }
            }
        }
        client.requestLocationUpdates(request, callback, Looper.getMainLooper())
        awaitClose { client.removeLocationUpdates(callback) }
    }

    private fun Location.toFix(source: FixSource) = PositionFix(
        elapsedMillis = elapsedRealtimeNanos / 1_000_000,
        lat = latitude,
        lon = longitude,
        speedMps = if (hasSpeed()) speed.toDouble() else null,
        bearingDeg = if (hasBearing()) bearing.toDouble() else null,
        accuracyM = if (hasAccuracy()) accuracy.toDouble() else null,
        source = source,
        altitudeM = if (hasAltitude()) altitude else null,
    )

    private companion object {
        const val INTERVAL_MILLIS = 1_000L
    }
}
