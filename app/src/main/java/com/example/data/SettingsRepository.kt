package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.gameSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "anime_legends_settings",
)

class SettingsRepository(private val context: Context) {
    private object Keys {
        val GRAPHICS_PRESET = stringPreferencesKey("graphics_preset")
        val TARGET_FPS = intPreferencesKey("target_fps")
        val DYNAMIC_RES = booleanPreferencesKey("dynamic_resolution")
        val BATTERY_SAVER = booleanPreferencesKey("battery_saver")
        val PERF_HUD = booleanPreferencesKey("show_performance_hud")
        val MASTER_VOL = floatPreferencesKey("master_volume")
        val MUSIC_VOL = floatPreferencesKey("music_volume")
        val SFX_VOL = floatPreferencesKey("sfx_volume")
        val HAPTICS = booleanPreferencesKey("haptics_enabled")
        val JOYSTICK_OPACITY = floatPreferencesKey("joystick_opacity")
        val BUTTON_SCALE = stringPreferencesKey("button_scale")
        val TILT_MOVEMENT_ENABLED = booleanPreferencesKey("tilt_movement_enabled")
        val TILT_SENSITIVITY = floatPreferencesKey("tilt_sensitivity")
        val CALLSIGN = stringPreferencesKey("player_callsign")
        val REGION = stringPreferencesKey("selected_region")
        val FIGHTER_ID = stringPreferencesKey("selected_fighter_id")
        val ARENA_ID = stringPreferencesKey("selected_arena_id")
    }

    val settingsFlow: Flow<GameSettings> = context.gameSettingsDataStore.data
        .catch { err ->
            if (err is IOException) {
                emit(emptyPreferences())
            } else {
                throw err
            }
        }
        .map { prefs ->
        val preset = prefs[Keys.GRAPHICS_PRESET]?.let { raw ->
            GraphicsPreset.entries.firstOrNull { it.name == raw }
        } ?: GraphicsPreset.MEDIUM

        val scale = prefs[Keys.BUTTON_SCALE]?.let { raw ->
            ButtonScale.entries.firstOrNull { it.name == raw }
        } ?: ButtonScale.STANDARD

        val region = prefs[Keys.REGION]?.let { raw ->
            MatchRegion.entries.firstOrNull { it.name == raw }
        } ?: MatchRegion.ASIA_SE

        GameSettings(
            graphicsPreset = preset,
            targetFps = prefs[Keys.TARGET_FPS] ?: preset.defaultFps,
            dynamicResolution = prefs[Keys.DYNAMIC_RES] ?: false,
            batterySaver = prefs[Keys.BATTERY_SAVER] ?: false,
            showPerformanceHud = prefs[Keys.PERF_HUD] ?: false,
            masterVolume = prefs[Keys.MASTER_VOL] ?: 0.85f,
            musicVolume = prefs[Keys.MUSIC_VOL] ?: 0.65f,
            sfxVolume = prefs[Keys.SFX_VOL] ?: 0.90f,
            hapticsEnabled = prefs[Keys.HAPTICS] ?: true,
            joystickOpacity = prefs[Keys.JOYSTICK_OPACITY] ?: 0.75f,
            buttonScale = scale,
            tiltMovementEnabled = prefs[Keys.TILT_MOVEMENT_ENABLED] ?: true,
            tiltSensitivity = prefs[Keys.TILT_SENSITIVITY] ?: 1.0f,
            playerCallsign = prefs[Keys.CALLSIGN]?.takeIf { it.isNotBlank() } ?: "StrikerZero",
            selectedRegion = region,
            selectedFighterId = prefs[Keys.FIGHTER_ID] ?: "kairo",
            selectedArenaId = GameCatalog.normalizeArenaId(prefs[Keys.ARENA_ID]),
        )
    }

    suspend fun setGraphicsPreset(preset: GraphicsPreset) {
        context.gameSettingsDataStore.edit { prefs ->
            prefs[Keys.GRAPHICS_PRESET] = preset.name
            prefs[Keys.TARGET_FPS] = preset.defaultFps
            if (preset == GraphicsPreset.LOW) {
                prefs[Keys.DYNAMIC_RES] = true
            }
        }
    }

    suspend fun setTargetFps(fps: Int) {
        context.gameSettingsDataStore.edit { it[Keys.TARGET_FPS] = fps.coerceIn(30, 90) }
    }

    suspend fun setDynamicResolution(enabled: Boolean) {
        context.gameSettingsDataStore.edit { it[Keys.DYNAMIC_RES] = enabled }
    }

    suspend fun setBatterySaver(enabled: Boolean) {
        context.gameSettingsDataStore.edit { prefs ->
            prefs[Keys.BATTERY_SAVER] = enabled
            if (enabled) {
                prefs[Keys.TARGET_FPS] = 30
            }
        }
    }

    suspend fun setShowPerformanceHud(enabled: Boolean) {
        context.gameSettingsDataStore.edit { it[Keys.PERF_HUD] = enabled }
    }

    suspend fun setMasterVolume(value: Float) {
        context.gameSettingsDataStore.edit { it[Keys.MASTER_VOL] = value.coerceIn(0f, 1f) }
    }

    suspend fun setMusicVolume(value: Float) {
        context.gameSettingsDataStore.edit { it[Keys.MUSIC_VOL] = value.coerceIn(0f, 1f) }
    }

    suspend fun setSfxVolume(value: Float) {
        context.gameSettingsDataStore.edit { it[Keys.SFX_VOL] = value.coerceIn(0f, 1f) }
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        context.gameSettingsDataStore.edit { it[Keys.HAPTICS] = enabled }
    }

    suspend fun setJoystickOpacity(value: Float) {
        context.gameSettingsDataStore.edit { it[Keys.JOYSTICK_OPACITY] = value.coerceIn(0.3f, 1f) }
    }

    suspend fun setButtonScale(scale: ButtonScale) {
        context.gameSettingsDataStore.edit { it[Keys.BUTTON_SCALE] = scale.name }
    }

    suspend fun setTiltMovementEnabled(enabled: Boolean) {
        context.gameSettingsDataStore.edit { it[Keys.TILT_MOVEMENT_ENABLED] = enabled }
    }

    suspend fun setTiltSensitivity(value: Float) {
        context.gameSettingsDataStore.edit { it[Keys.TILT_SENSITIVITY] = value.coerceIn(0.6f, 1.6f) }
    }

    suspend fun setCallsign(callsign: String) {
        val cleaned = callsign.trim().take(18).ifBlank { "StrikerZero" }
        context.gameSettingsDataStore.edit { it[Keys.CALLSIGN] = cleaned }
    }

    suspend fun setRegion(region: MatchRegion) {
        context.gameSettingsDataStore.edit { it[Keys.REGION] = region.name }
    }

    suspend fun setSelectedFighter(fighterId: String) {
        context.gameSettingsDataStore.edit { it[Keys.FIGHTER_ID] = fighterId }
    }

    suspend fun setSelectedArena(arenaId: String) {
        context.gameSettingsDataStore.edit {
            it[Keys.ARENA_ID] = GameCatalog.normalizeArenaId(arenaId)
        }
    }

    suspend fun resetDefaults() {
        context.gameSettingsDataStore.edit { prefs ->
            val currentCallsign = prefs[Keys.CALLSIGN]
            val currentRegion = prefs[Keys.REGION]
            prefs.clear()
            if (!currentCallsign.isNullOrBlank()) prefs[Keys.CALLSIGN] = currentCallsign
            if (!currentRegion.isNullOrBlank()) prefs[Keys.REGION] = currentRegion
        }
    }
}
