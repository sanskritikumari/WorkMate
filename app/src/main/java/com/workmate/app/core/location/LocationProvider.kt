package com.workmate.app.core.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal
import com.workmate.app.core.model.GeoPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.Executors
import javax.inject.Inject
import kotlin.coroutines.resume

/** Where the device is now (null when unknown). Swapped for a simulated provider in the demo flavor. */
interface LocationProvider {
    fun hasPermission(): Boolean
    suspend fun current(): GeoPoint?
}

/** Real location from the platform LocationManager: no Google Play services required. */
class DeviceLocationProvider @Inject constructor(@ApplicationContext private val context: Context) : LocationProvider {
    private val manager = context.getSystemService(LocationManager::class.java)

    override fun hasPermission() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    override suspend fun current(): GeoPoint? {
        if (!hasPermission() || manager == null) return null
        val provider = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .firstOrNull { runCatching { manager.isProviderEnabled(it) }.getOrDefault(false) } ?: return lastKnown()
        val fix = withTimeoutOrNull(10_000) {
            suspendCancellableCoroutine<Location?> { cont ->
                val signal = CancellationSignal()
                cont.invokeOnCancellation { signal.cancel() }
                LocationManagerCompat.getCurrentLocation(manager, provider, signal, Executors.newSingleThreadExecutor()) { cont.resume(it) }
            }
        }
        return fix?.let { GeoPoint(it.latitude, it.longitude) } ?: lastKnown()
    }

    @SuppressLint("MissingPermission")
    private fun lastKnown(): GeoPoint? = manager?.getProviders(true)
        ?.mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }
        ?.maxByOrNull { it.time }
        ?.let { GeoPoint(it.latitude, it.longitude) }
}
