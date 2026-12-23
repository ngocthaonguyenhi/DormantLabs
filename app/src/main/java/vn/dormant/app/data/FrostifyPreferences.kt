package vn.dormant.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import vn.dormant.app.model.EngineMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.frostifyDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "frostify_preferences"
)

data class UserSettingsSnapshot(
    val engineMode: EngineMode = EngineMode.ACCESSIBILITY,
    val targetedPackages: Set<String> = emptySet(),
    val whitelistedPackages: Set<String> = emptySet(),
    val useCurtainOverlay: Boolean = true,
    val showSystemApps: Boolean = false,
    val autoHibernateOnScreenOff: Boolean = false,
    val screenOffDelaySeconds: Int = 45,
    /** Root-exclusive feature: blocks RUN_ANY_IN_BACKGROUND & WAKE_LOCK via AppOps while keeping launcher icon */
    val rootDeepFreeze: Boolean = true,
    val rootPreviouslyGranted: Boolean = false
)

class FrostifyPreferences(private val context: Context) {

    companion object {
        // Default engine is strictly EngineMode.ACCESSIBILITY (non-intrusive standalone mode)
        private val KEY_ENGINE_MODE = stringPreferencesKey("engine_mode")
        private val KEY_TARGETED_PACKAGES = stringSetPreferencesKey("targeted_packages")
        private val KEY_WHITELISTED_PACKAGES = stringSetPreferencesKey("whitelisted_packages")
        private val KEY_USE_CURTAIN_OVERLAY = booleanPreferencesKey("use_curtain_overlay")
        private val KEY_SHOW_SYSTEM_APPS = booleanPreferencesKey("show_system_apps")
        private val KEY_AUTO_SCREEN_OFF = booleanPreferencesKey("auto_screen_off")
        private val KEY_SCREEN_OFF_DELAY_SEC = intPreferencesKey("screen_off_delay_sec")
        private val KEY_ROOT_DEEP_FREEZE = booleanPreferencesKey("root_deep_freeze")
        private val KEY_ROOT_PREV_GRANTED = booleanPreferencesKey("root_prev_granted")
    }

    val settingsFlow: Flow<UserSettingsSnapshot> = context.frostifyDataStore.data.map { prefs ->
        UserSettingsSnapshot(
            engineMode = EngineMode.fromKey(prefs[KEY_ENGINE_MODE]),
            targetedPackages = prefs[KEY_TARGETED_PACKAGES] ?: emptySet(),
            whitelistedPackages = prefs[KEY_WHITELISTED_PACKAGES] ?: emptySet(),
            useCurtainOverlay = prefs[KEY_USE_CURTAIN_OVERLAY] ?: true,
            showSystemApps = prefs[KEY_SHOW_SYSTEM_APPS] ?: false,
            autoHibernateOnScreenOff = prefs[KEY_AUTO_SCREEN_OFF] ?: false,
            screenOffDelaySeconds = prefs[KEY_SCREEN_OFF_DELAY_SEC] ?: 45,
            rootDeepFreeze = prefs[KEY_ROOT_DEEP_FREEZE] ?: true,
            rootPreviouslyGranted = prefs[KEY_ROOT_PREV_GRANTED] ?: false
        )
    }

    suspend fun setEngineMode(mode: EngineMode) {
        context.frostifyDataStore.edit { prefs ->
            prefs[KEY_ENGINE_MODE] = mode.storageKey
        }
    }

    /**
     * Toggles target status; returns `true` if added to targets, `false` if removed.
     */
    suspend fun toggleTargetedPackage(packageName: String): Boolean {
        var added = false
        context.frostifyDataStore.edit { prefs ->
            val current = prefs[KEY_TARGETED_PACKAGES]?.toMutableSet() ?: mutableSetOf()
            added = current.add(packageName)
            if (!added) {
                current.remove(packageName)
            }
            prefs[KEY_TARGETED_PACKAGES] = current
        }
        return added
    }

    suspend fun addTargetedPackages(packages: Collection<String>) {
        context.frostifyDataStore.edit { prefs ->
            val current = prefs[KEY_TARGETED_PACKAGES]?.toMutableSet() ?: mutableSetOf()
            current.addAll(packages)
            prefs[KEY_TARGETED_PACKAGES] = current
        }
    }

    /**
     * Toggles whitelist status; returns `true` if added to whitelist, `false` if removed.
     */
    suspend fun toggleWhitelistedPackage(packageName: String): Boolean {
        var whitelisted = false
        context.frostifyDataStore.edit { prefs ->
            val whitelist = prefs[KEY_WHITELISTED_PACKAGES]?.toMutableSet() ?: mutableSetOf()
            val targets = prefs[KEY_TARGETED_PACKAGES]?.toMutableSet() ?: mutableSetOf()
            whitelisted = whitelist.add(packageName)
            if (whitelisted) {
                targets.remove(packageName)
            } else {
                whitelist.remove(packageName)
            }
            prefs[KEY_WHITELISTED_PACKAGES] = whitelist
            prefs[KEY_TARGETED_PACKAGES] = targets
        }
        return whitelisted
    }

    suspend fun setUseCurtainOverlay(enabled: Boolean) {
        context.frostifyDataStore.edit { it[KEY_USE_CURTAIN_OVERLAY] = enabled }
    }

    suspend fun setShowSystemApps(enabled: Boolean) {
        context.frostifyDataStore.edit { it[KEY_SHOW_SYSTEM_APPS] = enabled }
    }

    suspend fun setAutoHibernateOnScreenOff(enabled: Boolean) {
        context.frostifyDataStore.edit { it[KEY_AUTO_SCREEN_OFF] = enabled }
    }

    suspend fun setScreenOffDelaySeconds(seconds: Int) {
        context.frostifyDataStore.edit { it[KEY_SCREEN_OFF_DELAY_SEC] = seconds.coerceIn(10, 600) }
    }

    suspend fun setRootDeepFreeze(enabled: Boolean) {
        context.frostifyDataStore.edit { it[KEY_ROOT_DEEP_FREEZE] = enabled }
    }

    suspend fun setRootPreviouslyGranted(granted: Boolean) {
        context.frostifyDataStore.edit { it[KEY_ROOT_PREV_GRANTED] = granted }
    }
}
