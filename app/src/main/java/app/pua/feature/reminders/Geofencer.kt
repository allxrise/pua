package app.pua.feature.reminders

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices

/** Registers one geofence per active place reminder (request id = reminder id). */
class Geofencer(private val context: Context) {
    private val client = LocationServices.getGeofencingClient(context)

    private val pending: PendingIntent by lazy {
        PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, GeofenceReceiver::class.java),
            // Play Services fills in the triggering geofences, so this one must be mutable.
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
    }

    fun hasPermissions(): Boolean =
        granted(Manifest.permission.ACCESS_FINE_LOCATION) && granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION)

    private fun granted(p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun register(r: Reminder, place: Place) {
        if (!hasPermissions()) {
            Log.w(TAG, "Missing location permission; reminder ${r.id} not armed")
            return
        }
        val fence = Geofence.Builder()
            .setRequestId(r.id.toString())
            .setCircularRegion(place.lat, place.lng, place.radiusM.coerceAtLeast(100f))
            .setExpirationDuration(Geofence.NEVER_EXPIRE)
            .setTransitionTypes(
                if (r.placeEvent == PlaceEvent.EXIT) Geofence.GEOFENCE_TRANSITION_EXIT else Geofence.GEOFENCE_TRANSITION_ENTER,
            )
            .build()
        val request = GeofencingRequest.Builder()
            .setInitialTrigger(0) // don't fire just because you're already there when saving
            .addGeofence(fence)
            .build()
        client.addGeofences(request, pending)
            .addOnFailureListener { Log.w(TAG, "addGeofences failed for ${r.id}", it) }
    }

    fun unregister(id: Long) {
        client.removeGeofences(listOf(id.toString()))
    }

    companion object { const val TAG = "PuaGeofence" }
}
