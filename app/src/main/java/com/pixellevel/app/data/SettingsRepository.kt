package com.pixellevel.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "pixel_level_settings",
)

data class PixelLevelSettings(
    val translucencyPercent: Int = DEFAULT_TRANSLUCENCY_PERCENT,
    val stabilizationDelayMs: Long = DEFAULT_STABILIZATION_DELAY_MS,
    val calibrationPitchDeg: Double = 0.0,
    val calibrationRollDeg: Double = 0.0,
) {
    val isCalibrated: Boolean
        get() = kotlin.math.abs(calibrationPitchDeg) >= 0.05 ||
            kotlin.math.abs(calibrationRollDeg) >= 0.05

    companion object {
        const val MIN_TRANSLUCENCY_PERCENT = 20
        const val MAX_TRANSLUCENCY_PERCENT = 100
        const val DEFAULT_TRANSLUCENCY_PERCENT = 70
        const val DEFAULT_STABILIZATION_DELAY_MS = 1000L
        val STABILIZATION_OPTIONS_MS = listOf(500L, 1000L, 1500L, 2000L)
    }
}

object SettingsRepository {

    private val KEY_TRANSLUCENCY = intPreferencesKey("translucency_percent")
    private val KEY_STABILIZATION_DELAY_MS = longPreferencesKey("stabilization_delay_ms")
    private val KEY_CALIBRATION_PITCH_DEG = doublePreferencesKey("calibration_pitch_deg")
    private val KEY_CALIBRATION_ROLL_DEG = doublePreferencesKey("calibration_roll_deg")

    fun settingsFlow(context: Context): Flow<PixelLevelSettings> {
        return context.applicationContext.settingsDataStore.data.map { prefs ->
            PixelLevelSettings(
                translucencyPercent = (prefs[KEY_TRANSLUCENCY]
                    ?: PixelLevelSettings.DEFAULT_TRANSLUCENCY_PERCENT)
                    .coerceIn(
                        PixelLevelSettings.MIN_TRANSLUCENCY_PERCENT,
                        PixelLevelSettings.MAX_TRANSLUCENCY_PERCENT,
                    ),
                stabilizationDelayMs = prefs[KEY_STABILIZATION_DELAY_MS]
                    ?: PixelLevelSettings.DEFAULT_STABILIZATION_DELAY_MS,
                calibrationPitchDeg = prefs[KEY_CALIBRATION_PITCH_DEG] ?: 0.0,
                calibrationRollDeg = prefs[KEY_CALIBRATION_ROLL_DEG] ?: 0.0,
            )
        }
    }

    suspend fun getSettings(context: Context): PixelLevelSettings {
        return settingsFlow(context).first()
    }

    suspend fun setTranslucencyPercent(context: Context, percent: Int): PixelLevelSettings {
        val clamped = percent.coerceIn(
            PixelLevelSettings.MIN_TRANSLUCENCY_PERCENT,
            PixelLevelSettings.MAX_TRANSLUCENCY_PERCENT,
        )
        context.applicationContext.settingsDataStore.edit { prefs ->
            prefs[KEY_TRANSLUCENCY] = clamped
        }
        return getSettings(context)
    }

    suspend fun setStabilizationDelayMs(context: Context, delayMs: Long): PixelLevelSettings {
        val clamped = delayMs.coerceIn(250L, 3000L)
        context.applicationContext.settingsDataStore.edit { prefs ->
            prefs[KEY_STABILIZATION_DELAY_MS] = clamped
        }
        return getSettings(context)
    }

    suspend fun setCalibration(
        context: Context,
        pitchOffsetDeg: Double,
        rollOffsetDeg: Double,
    ): PixelLevelSettings {
        context.applicationContext.settingsDataStore.edit { prefs ->
            prefs[KEY_CALIBRATION_PITCH_DEG] = pitchOffsetDeg.coerceIn(-45.0, 45.0)
            prefs[KEY_CALIBRATION_ROLL_DEG] = rollOffsetDeg.coerceIn(-45.0, 45.0)
        }
        return getSettings(context)
    }

    suspend fun resetCalibration(context: Context): PixelLevelSettings {
        context.applicationContext.settingsDataStore.edit { prefs ->
            prefs[KEY_CALIBRATION_PITCH_DEG] = 0.0
            prefs[KEY_CALIBRATION_ROLL_DEG] = 0.0
        }
        return getSettings(context)
    }
}
