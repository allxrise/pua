package app.pua.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "settings")

/**
 * The phone's right edge doesn't register touches. [deadFraction] is the share of the screen
 * width (from the right) that can't be touched. Controls are kept left of it.
 *
 * [reserveStrip] off (default): the app draws full width; only controls are inset.
 * [reserveStrip] on: the whole app shrinks to the touchable part and the strip shows a clock.
 */
data class TouchZone(
    val enabled: Boolean = true,
    val deadFraction: Float = DEFAULT_DEAD_FRACTION,
    val reserveStrip: Boolean = false,
    val showRail: Boolean = true,
    val debugTint: Boolean = false,
) {
    companion object {
        const val DEFAULT_DEAD_FRACTION = 0.22f
        const val MAX_DEAD_FRACTION = 0.5f
    }
}

class SettingsRepository(private val context: Context) {
    internal val store get() = context.dataStore

    private object Keys {
        val zoneEnabled = booleanPreferencesKey("touch_zone_enabled")
        val deadFraction = floatPreferencesKey("touch_zone_dead_fraction")
        val reserveStrip = booleanPreferencesKey("touch_zone_reserve_strip")
        val showRail = booleanPreferencesKey("touch_zone_show_rail")
        val debugTint = booleanPreferencesKey("touch_zone_debug_tint")
    }

    private fun Preferences.toZone() = TouchZone(
        enabled = this[Keys.zoneEnabled] ?: true,
        deadFraction = (this[Keys.deadFraction] ?: TouchZone.DEFAULT_DEAD_FRACTION)
            .coerceIn(0f, TouchZone.MAX_DEAD_FRACTION),
        reserveStrip = this[Keys.reserveStrip] ?: false,
        showRail = this[Keys.showRail] ?: true,
        debugTint = this[Keys.debugTint] ?: false,
    )

    val touchZone: Flow<TouchZone> = context.dataStore.data.map { it.toZone() }

    suspend fun update(transform: (TouchZone) -> TouchZone) {
        context.dataStore.edit { p ->
            val next = transform(p.toZone())
            p[Keys.zoneEnabled] = next.enabled
            p[Keys.deadFraction] = next.deadFraction.coerceIn(0f, TouchZone.MAX_DEAD_FRACTION)
            p[Keys.reserveStrip] = next.reserveStrip
            p[Keys.showRail] = next.showRail
            p[Keys.debugTint] = next.debugTint
        }
    }
}

/** App-wide preferences that aren't about the touch zone. */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class AppPrefs(
    val currency: String,
    val hiddenModules: Set<String> = emptySet(),
    val theme: ThemeMode = ThemeMode.SYSTEM,
    /** Null until loaded, so first-run setup doesn't flash for existing users. */
    val setupDone: Boolean? = null,
)

private val currencyKey = androidx.datastore.preferences.core.stringPreferencesKey("currency")
private val hiddenKey = androidx.datastore.preferences.core.stringSetPreferencesKey("hidden_modules")

private val themeKey = androidx.datastore.preferences.core.stringPreferencesKey("theme")
private val setupKey = androidx.datastore.preferences.core.booleanPreferencesKey("setup_done")

fun SettingsRepository.prefs(defaultCurrency: String): Flow<AppPrefs> = store.data.map {
    AppPrefs(
        currency = it[currencyKey] ?: defaultCurrency,
        hiddenModules = it[hiddenKey].orEmpty(),
        theme = it[themeKey]?.let { t -> runCatching { ThemeMode.valueOf(t) }.getOrNull() } ?: ThemeMode.SYSTEM,
        setupDone = it[setupKey] ?: false,
    )
}

suspend fun SettingsRepository.setTheme(mode: ThemeMode) { store.edit { it[themeKey] = mode.name } }

suspend fun SettingsRepository.setSetupDone(done: Boolean) { store.edit { it[setupKey] = done } }

private val vaultKey = androidx.datastore.preferences.core.stringPreferencesKey("vault_uri")

/** The user-picked notes folder (a SAF tree URI), or null for app storage. */
fun SettingsRepository.vaultUri(): Flow<String?> = store.data.map { it[vaultKey] }

suspend fun SettingsRepository.setVaultUri(uri: String?) {
    store.edit { if (uri == null) it.remove(vaultKey) else it[vaultKey] = uri }
}

suspend fun SettingsRepository.setCurrency(code: String) { store.edit { it[currencyKey] = code } }

suspend fun SettingsRepository.setModuleVisible(module: String, visible: Boolean) {
    store.edit { p -> p[hiddenKey] = p[hiddenKey].orEmpty().let { if (visible) it - module else it + module } }
}
