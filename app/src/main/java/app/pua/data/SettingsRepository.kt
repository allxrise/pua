package app.pua.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "settings")

/**
 * The phone's right edge doesn't register touches. [deadFraction] is the share of the screen
 * width (from the right) that can't be touched. Everything interactive is laid out left of it.
 */
data class TouchZone(
    val enabled: Boolean = true,
    val deadFraction: Float = DEFAULT_DEAD_FRACTION,
    val showRail: Boolean = true,
    val debugTint: Boolean = false,
) {
    companion object {
        const val DEFAULT_DEAD_FRACTION = 0.22f
        const val MAX_DEAD_FRACTION = 0.5f
    }
}

class SettingsRepository(private val context: Context) {
    private object Keys {
        val zoneEnabled = booleanPreferencesKey("touch_zone_enabled")
        val deadFraction = floatPreferencesKey("touch_zone_dead_fraction")
        val showRail = booleanPreferencesKey("touch_zone_show_rail")
        val debugTint = booleanPreferencesKey("touch_zone_debug_tint")
    }

    val touchZone: Flow<TouchZone> = context.dataStore.data.map { p ->
        TouchZone(
            enabled = p[Keys.zoneEnabled] ?: true,
            deadFraction = (p[Keys.deadFraction] ?: TouchZone.DEFAULT_DEAD_FRACTION)
                .coerceIn(0f, TouchZone.MAX_DEAD_FRACTION),
            showRail = p[Keys.showRail] ?: true,
            debugTint = p[Keys.debugTint] ?: false,
        )
    }

    suspend fun update(transform: (TouchZone) -> TouchZone) {
        context.dataStore.edit { p ->
            val current = TouchZone(
                enabled = p[Keys.zoneEnabled] ?: true,
                deadFraction = p[Keys.deadFraction] ?: TouchZone.DEFAULT_DEAD_FRACTION,
                showRail = p[Keys.showRail] ?: true,
                debugTint = p[Keys.debugTint] ?: false,
            )
            val next = transform(current)
            p[Keys.zoneEnabled] = next.enabled
            p[Keys.deadFraction] = next.deadFraction.coerceIn(0f, TouchZone.MAX_DEAD_FRACTION)
            p[Keys.showRail] = next.showRail
            p[Keys.debugTint] = next.debugTint
        }
    }
}
