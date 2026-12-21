package com.nauka.yonimda.data.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Looper
import androidx.core.content.ContextCompat
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

data class LatLng(val lat: Double, val lng: Double)

/** One live fix: [bearing] (degrees from north) and [speed] (m/s) when the device reports them. */
data class LocationFix(
    val position: LatLng,
    val bearing: Float? = null,
    val speed: Float? = null,
    val accuracy: Float? = null,
)

/** Urganch centre — use only when the real location is unknown (e.g. map camera default). */
val URGANCH_CENTER = LatLng(41.5500, 60.6310)

class LocationProvider(context: Context) {

    private val appContext = context.applicationContext
    private val client by lazy { LocationServices.getFusedLocationProviderClient(appContext) }

    @Volatile
    var lastKnown: LatLng? = null
        private set

    fun hasPermission(): Boolean =
        granted(Manifest.permission.ACCESS_FINE_LOCATION) || granted(Manifest.permission.ACCESS_COARSE_LOCATION)

    /**
     * Current position: a recent cached fix if available, else a fresh balanced-accuracy fix
     * (≤ ~5 s). Null without permission, with location off, or on timeout/error.
     */
    @SuppressLint("MissingPermission")
    suspend fun current(timeoutMs: Long = 5_000): LatLng? {
        if (!hasPermission()) return null
        return try {
            val last = runCatching { client.lastLocation.await() }.getOrNull()
            val fresh = if (last != null && System.currentTimeMillis() - last.time < MAX_CACHED_AGE_MS) {
                last
            } else {
                val cts = CancellationTokenSource()
                val request = CurrentLocationRequest.Builder()
                    .setPriority(Priority.PRIORITY_BALANCED_POWER_ACCURACY)
                    .setMaxUpdateAgeMillis(MAX_CACHED_AGE_MS)
                    .setDurationMillis(timeoutMs)
                    .build()
                withTimeoutOrNull(timeoutMs) {
                    try {
                        client.getCurrentLocation(request, cts.token).await()
                    } finally {
                        cts.cancel()
                    }
                } ?: last
            }
            fresh?.let { LatLng(it.latitude, it.longitude) }?.also { lastKnown = it }
        } catch (e: SecurityException) {
            null
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            lastKnown
        }
    }

    /**
     * Continuous high-accuracy fixes (≈ every [intervalMs]) while collected; updates are removed
     * when the collector is cancelled. Completes immediately without permission.
     */
    @SuppressLint("MissingPermission")
    fun updates(intervalMs: Long = 1000): Flow<LocationFix> = callbackFlow {
        if (!hasPermission()) {
            close()
            return@callbackFlow
        }
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, intervalMs)
            .setMinUpdateIntervalMillis(intervalMs / 2)
            .build()
        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val l = result.lastLocation ?: return
                val p = LatLng(l.latitude, l.longitude)
                lastKnown = p
                trySend(
                    LocationFix(
                        position = p,
                        bearing = if (l.hasBearing()) l.bearing else null,
                        speed = if (l.hasSpeed()) l.speed else null,
                        accuracy = if (l.hasAccuracy()) l.accuracy else null,
                    )
                )
            }
        }
        try {
            client.requestLocationUpdates(request, callback, Looper.getMainLooper())
        } catch (e: SecurityException) {
            close()
            return@callbackFlow
        }
        awaitClose { client.removeLocationUpdates(callback) }
    }

    private fun granted(p: String) =
        ContextCompat.checkSelfPermission(appContext, p) == PackageManager.PERMISSION_GRANTED

    private companion object {
        const val MAX_CACHED_AGE_MS = 2 * 60 * 1000L
    }
}
