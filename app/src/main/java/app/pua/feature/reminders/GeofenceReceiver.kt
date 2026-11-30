package app.pua.feature.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import app.pua.PuaApp
import com.google.android.gms.location.GeofencingEvent
import kotlinx.coroutines.launch

class GeofenceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent) ?: return
        if (event.hasError()) {
            Log.w(Geofencer.TAG, "Geofence error ${event.errorCode}")
            return
        }
        val ids = event.triggeringGeofences.orEmpty().mapNotNull { it.requestId.toLongOrNull() }
        val app = context.applicationContext as PuaApp
        val pending = goAsync()
        app.appScope.launch {
            try {
                ids.forEach { app.reminders.fireAtPlace(it) }
            } finally {
                pending.finish()
            }
        }
    }
}
