package com.zenithsky.wallpaper.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

data class ObserverLocation(
    val latitude: Double,
    val longitude: Double,
    val label: String
)

/**
 * Resolves the user's real geographic location using Google Play Services FusedLocationProvider
 * with a clean fallback to Android's native LocationManager (GPS / Network / Passive).
 */
class LocationRepository(private val context: Context) {

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    /**
     * True when location may be read while the app is not in the foreground (wallpaper service,
     * WorkManager). Before Android 10 the foreground permission already covers this.
     */
    fun hasBackgroundLocationPermission(): Boolean {
        if (!hasLocationPermission()) return false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return true
        return ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_BACKGROUND_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * Decides whether a background component should re-detect location now, given the user's
     * chosen interval, the background permission and the age of the last saved fix.
     */
    fun shouldRefreshInBackground(settings: SkySettings, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (settings.useManualLocation) return false
        val interval = settings.backgroundLocationInterval
        if (interval == BackgroundLocationInterval.OFF) return false
        if (!hasBackgroundLocationPermission()) return false
        return nowMs - settings.lastLocationFixMs >= interval.minutes * 60_000L
    }

    @SuppressLint("MissingPermission")
    suspend fun fetchCurrentLocation(): ObserverLocation? {
        if (!hasLocationPermission()) return null

        val location = tryFusedLocation() ?: tryAndroidLocationManager() ?: return null
        val label = reverseGeocodeLabel(location.latitude, location.longitude)
        return ObserverLocation(
            latitude = location.latitude,
            longitude = location.longitude,
            label = label
        )
    }

    @SuppressLint("MissingPermission")
    private suspend fun tryFusedLocation(): Location? {
        return try {
            val client = LocationServices.getFusedLocationProviderClient(context)
            // First try a fresh fix (with a 6-second timeout)
            val fresh = withTimeoutOrNull(6_000L) {
                suspendCancellableCoroutine<Location?> { cont ->
                    val cts = CancellationTokenSource()
                    cont.invokeOnCancellation { cts.cancel() }
                    client.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, cts.token)
                        .addOnSuccessListener { loc ->
                            if (cont.isActive) cont.resume(loc)
                        }
                        .addOnFailureListener {
                            if (cont.isActive) cont.resume(null)
                        }
                }
            }
            if (fresh != null) return fresh

            // Fallback to Fused lastLocation
            withTimeoutOrNull(3_000L) {
                suspendCancellableCoroutine<Location?> { cont ->
                    client.lastLocation
                        .addOnSuccessListener { loc -> if (cont.isActive) cont.resume(loc) }
                        .addOnFailureListener { if (cont.isActive) cont.resume(null) }
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    @SuppressLint("MissingPermission")
    private fun tryAndroidLocationManager(): Location? {
        return try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
                ?: return null
            val providers = listOf(
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER
            )
            providers
                .mapNotNull { provider ->
                    runCatching { lm.getLastKnownLocation(provider) }.getOrNull()
                }
                .maxByOrNull { it.time }
        } catch (_: Throwable) {
            null
        }
    }

    private suspend fun reverseGeocodeLabel(lat: Double, lon: Double): String =
        withContext(Dispatchers.IO) {
            val coordFallback = formatCoords(lat, lon)
            if (!Geocoder.isPresent()) return@withContext coordFallback
            try {
                val geocoder = Geocoder(context, Locale.getDefault())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val addr = withTimeoutOrNull(3_000L) {
                        suspendCancellableCoroutine { cont ->
                            geocoder.getFromLocation(lat, lon, 1) { list ->
                                if (cont.isActive) cont.resume(list.firstOrNull())
                            }
                        }
                    }
                    formatAddress(addr) ?: coordFallback
                } else {
                    @Suppress("DEPRECATION")
                    val list = geocoder.getFromLocation(lat, lon, 1)
                    formatAddress(list?.firstOrNull()) ?: coordFallback
                }
            } catch (_: Throwable) {
                coordFallback
            }
        }

    private fun formatAddress(addr: android.location.Address?): String? {
        if (addr == null) return null
        val city = addr.locality ?: addr.subAdminArea ?: addr.adminArea
        val region = addr.adminArea ?: addr.countryName
        return when {
            !city.isNullOrBlank() && !region.isNullOrBlank() && city != region -> "$city, $region"
            !city.isNullOrBlank() -> city
            !region.isNullOrBlank() -> region
            else -> null
        }
    }

    companion object {
        fun formatCoords(lat: Double, lon: Double): String {
            val ns = if (lat >= 0) "N" else "S"
            val ew = if (lon >= 0) "E" else "W"
            return String.format(
                Locale.US,
                "%.2f°%s, %.2f°%s",
                kotlin.math.abs(lat), ns,
                kotlin.math.abs(lon), ew
            )
        }
    }
}
