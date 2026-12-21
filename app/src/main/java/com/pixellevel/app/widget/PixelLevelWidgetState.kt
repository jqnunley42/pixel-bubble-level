package com.pixellevel.app.widget

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import com.pixellevel.app.data.PixelLevelSettings
import com.pixellevel.app.sensor.LevelMath
import com.pixellevel.app.sensor.LevelMath.LevelMeasurement
import com.pixellevel.app.sensor.LevelMath.OrientationState
import com.pixellevel.app.sensor.LevelMath.SensorSource

object WidgetStateKeys {
    val HAS_MEASUREMENT = booleanPreferencesKey("has_measurement")
    val IS_STABILIZING = booleanPreferencesKey("is_stabilizing")
    val PITCH_DEG = doublePreferencesKey("pitch_deg")
    val ROLL_DEG = doublePreferencesKey("roll_deg")
    val TOTAL_TILT_DEG = doublePreferencesKey("total_tilt_deg")
    val RAW_PITCH_DEG = doublePreferencesKey("raw_pitch_deg")
    val RAW_ROLL_DEG = doublePreferencesKey("raw_roll_deg")
    val Z_PLUMB_DEG = doublePreferencesKey("z_plumb_deg")
    val ORIENTATION = stringPreferencesKey("orientation")
    val SENSOR_SOURCE = stringPreferencesKey("sensor_source")
    val TIMESTAMP_MS = longPreferencesKey("timestamp_ms")
    val ERROR_MSG = stringPreferencesKey("error_msg")
    val TRANSLUCENCY_PERCENT = intPreferencesKey("translucency_percent")
    val STABILIZATION_DELAY_MS = longPreferencesKey("stabilization_delay_ms")
}

data class WidgetUiState(
    val hasMeasurement: Boolean,
    val isStabilizing: Boolean,
    val pitchDeg: Double,
    val rollDeg: Double,
    val totalTiltDeg: Double,
    val rawPitchDeg: Double,
    val rawRollDeg: Double,
    val zPlumbDeg: Double,
    val orientation: OrientationState,
    val sensorSource: SensorSource,
    val timestampMs: Long,
    val errorMsg: String?,
    val translucencyPercent: Int,
    val stabilizationDelayMs: Long,
) {
    val isAllLevel: Boolean
        get() = hasMeasurement && !isStabilizing &&
            LevelMath.isLevel(pitchDeg) && LevelMath.isLevel(rollDeg)
}

fun Preferences.toWidgetUiState(fallbackSettings: PixelLevelSettings): WidgetUiState {
    val orientationName = this[WidgetStateKeys.ORIENTATION]
    val orientation = OrientationState.entries.firstOrNull { it.name == orientationName }
        ?: OrientationState.FACE_UP

    val sourceName = this[WidgetStateKeys.SENSOR_SOURCE]
    val sensorSource = SensorSource.entries.firstOrNull { it.name == sourceName }
        ?: SensorSource.ROTATION_VECTOR

    return WidgetUiState(
        hasMeasurement = this[WidgetStateKeys.HAS_MEASUREMENT] ?: false,
        isStabilizing = this[WidgetStateKeys.IS_STABILIZING] ?: false,
        pitchDeg = this[WidgetStateKeys.PITCH_DEG] ?: 0.0,
        rollDeg = this[WidgetStateKeys.ROLL_DEG] ?: 0.0,
        totalTiltDeg = this[WidgetStateKeys.TOTAL_TILT_DEG] ?: 0.0,
        rawPitchDeg = this[WidgetStateKeys.RAW_PITCH_DEG] ?: 0.0,
        rawRollDeg = this[WidgetStateKeys.RAW_ROLL_DEG] ?: 0.0,
        zPlumbDeg = this[WidgetStateKeys.Z_PLUMB_DEG] ?: 90.0,
        orientation = orientation,
        sensorSource = sensorSource,
        timestampMs = this[WidgetStateKeys.TIMESTAMP_MS] ?: 0L,
        errorMsg = this[WidgetStateKeys.ERROR_MSG],
        translucencyPercent = (this[WidgetStateKeys.TRANSLUCENCY_PERCENT]
            ?: fallbackSettings.translucencyPercent)
            .coerceIn(
                PixelLevelSettings.MIN_TRANSLUCENCY_PERCENT,
                PixelLevelSettings.MAX_TRANSLUCENCY_PERCENT,
            ),
        stabilizationDelayMs = this[WidgetStateKeys.STABILIZATION_DELAY_MS]
            ?: fallbackSettings.stabilizationDelayMs,
    )
}

object WidgetStateUpdater {

    suspend fun setStabilizing(
        context: Context,
        delayMs: Long,
        translucencyPercent: Int,
    ) {
        val appContext = context.applicationContext
        val widget = PixelLevelWidget()
        val glanceIds = GlanceAppWidgetManager(appContext)
            .getGlanceIds(PixelLevelWidget::class.java)

        glanceIds.forEach { glanceId ->
            updateAppWidgetState(
                context = appContext,
                definition = PreferencesGlanceStateDefinition,
                glanceId = glanceId,
            ) { prefs ->
                prefs.toMutablePreferences().apply {
                    this[WidgetStateKeys.IS_STABILIZING] = true
                    this.remove(WidgetStateKeys.ERROR_MSG)
                    this[WidgetStateKeys.STABILIZATION_DELAY_MS] = delayMs
                    this[WidgetStateKeys.TRANSLUCENCY_PERCENT] = translucencyPercent
                }
            }
            widget.update(appContext, glanceId)
        }
    }

    suspend fun saveMeasurement(
        context: Context,
        measurement: LevelMeasurement,
        settings: PixelLevelSettings,
    ) {
        val appContext = context.applicationContext
        val widget = PixelLevelWidget()
        val glanceIds = GlanceAppWidgetManager(appContext)
            .getGlanceIds(PixelLevelWidget::class.java)

        glanceIds.forEach { glanceId ->
            updateAppWidgetState(
                context = appContext,
                definition = PreferencesGlanceStateDefinition,
                glanceId = glanceId,
            ) { prefs ->
                prefs.toMutablePreferences().apply {
                    this[WidgetStateKeys.HAS_MEASUREMENT] = true
                    this[WidgetStateKeys.IS_STABILIZING] = false
                    this[WidgetStateKeys.PITCH_DEG] = measurement.pitchDeg
                    this[WidgetStateKeys.ROLL_DEG] = measurement.rollDeg
                    this[WidgetStateKeys.TOTAL_TILT_DEG] = measurement.totalTiltDeg
                    this[WidgetStateKeys.RAW_PITCH_DEG] = measurement.rawPitchDeg
                    this[WidgetStateKeys.RAW_ROLL_DEG] = measurement.rawRollDeg
                    this[WidgetStateKeys.Z_PLUMB_DEG] = measurement.zPlumbDeg
                    this[WidgetStateKeys.ORIENTATION] = measurement.orientation.name
                    this[WidgetStateKeys.SENSOR_SOURCE] = measurement.sensorSource.name
                    this[WidgetStateKeys.TIMESTAMP_MS] = measurement.timestampMs
                    this.remove(WidgetStateKeys.ERROR_MSG)
                    this[WidgetStateKeys.TRANSLUCENCY_PERCENT] = settings.translucencyPercent
                    this[WidgetStateKeys.STABILIZATION_DELAY_MS] = settings.stabilizationDelayMs
                }
            }
            widget.update(appContext, glanceId)
        }
    }

    suspend fun saveError(
        context: Context,
        message: String,
        settings: PixelLevelSettings,
    ) {
        val appContext = context.applicationContext
        val widget = PixelLevelWidget()
        val glanceIds = GlanceAppWidgetManager(appContext)
            .getGlanceIds(PixelLevelWidget::class.java)

        glanceIds.forEach { glanceId ->
            updateAppWidgetState(
                context = appContext,
                definition = PreferencesGlanceStateDefinition,
                glanceId = glanceId,
            ) { prefs ->
                prefs.toMutablePreferences().apply {
                    this[WidgetStateKeys.IS_STABILIZING] = false
                    this[WidgetStateKeys.ERROR_MSG] = message
                    this[WidgetStateKeys.TRANSLUCENCY_PERCENT] = settings.translucencyPercent
                    this[WidgetStateKeys.STABILIZATION_DELAY_MS] = settings.stabilizationDelayMs
                }
            }
            widget.update(appContext, glanceId)
        }
    }

    suspend fun syncSettingsToAllWidgets(
        context: Context,
        settings: PixelLevelSettings,
    ) {
        val appContext = context.applicationContext
        val widget = PixelLevelWidget()
        val glanceIds = GlanceAppWidgetManager(appContext)
            .getGlanceIds(PixelLevelWidget::class.java)

        glanceIds.forEach { glanceId ->
            updateAppWidgetState(
                context = appContext,
                definition = PreferencesGlanceStateDefinition,
                glanceId = glanceId,
            ) { prefs ->
                prefs.toMutablePreferences().apply {
                    this[WidgetStateKeys.TRANSLUCENCY_PERCENT] = settings.translucencyPercent
                    this[WidgetStateKeys.STABILIZATION_DELAY_MS] = settings.stabilizationDelayMs

                    if (this[WidgetStateKeys.HAS_MEASUREMENT] == true) {
                        val rawPitch = this[WidgetStateKeys.RAW_PITCH_DEG] ?: 0.0
                        val rawRoll = this[WidgetStateKeys.RAW_ROLL_DEG] ?: 0.0
                        val calibratedPitch = (rawPitch - settings.calibrationPitchDeg).coerceIn(-90.0, 90.0)
                        val calibratedRoll = (rawRoll - settings.calibrationRollDeg).coerceIn(-90.0, 90.0)
                        val totalTilt = kotlin.math.hypot(calibratedPitch, calibratedRoll).coerceAtMost(90.0)

                        this[WidgetStateKeys.PITCH_DEG] = calibratedPitch
                        this[WidgetStateKeys.ROLL_DEG] = calibratedRoll
                        this[WidgetStateKeys.TOTAL_TILT_DEG] = totalTilt
                    }
                }
            }
            widget.update(appContext, glanceId)
        }
    }
}
