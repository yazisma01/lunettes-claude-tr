package com.keonyrus.tupovision

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** Where the phone is, for notes. Null when permission is missing or location is off. */
object Places {
  data class Where(val lat: Double, val lon: Double, val accuracyM: Float, val address: String?)

  val PERMISSIONS =
      arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

  private fun permitted(context: Context): Boolean =
      PERMISSIONS.any { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

  suspend fun current(context: Context): Where? {
    if (!permitted(context)) return null
    val manager = context.getSystemService(LocationManager::class.java) ?: return null
    if (!manager.isLocationEnabled) return null
    val provider =
        listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.FUSED_PROVIDER)
            .firstOrNull { runCatching { manager.isProviderEnabled(it) }.getOrDefault(false) }
            ?: return null
    val fresh = withTimeoutOrNull(8_000) { fix(manager, provider) }
    val location =
        fresh
            ?: try {
              listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
                  .mapNotNull { manager.getLastKnownLocation(it) }
                  .maxByOrNull { it.time }
            } catch (e: SecurityException) {
              null
            }
            ?: return null
    return Where(location.latitude, location.longitude, location.accuracy, address(context, location))
  }

  private suspend fun fix(manager: LocationManager, provider: String): Location? =
      suspendCancellableCoroutine { continuation ->
        val signal = CancellationSignal()
        continuation.invokeOnCancellation { signal.cancel() }
        try {
          manager.getCurrentLocation(provider, signal, Executors.newSingleThreadExecutor()) { location ->
            if (continuation.isActive) continuation.resume(location)
          }
        } catch (e: SecurityException) {
          if (continuation.isActive) continuation.resume(null)
        }
      }

  @Suppress("DEPRECATION")
  private fun address(context: Context, location: Location): String? =
      runCatching {
            if (!Geocoder.isPresent()) return null
            val found =
                Geocoder(context, Locale.forLanguageTag("tr-TR"))
                    .getFromLocation(location.latitude, location.longitude, 1)
                    ?.firstOrNull()
                    ?: return null
            found.getAddressLine(0)
          }
          .getOrNull()
}
