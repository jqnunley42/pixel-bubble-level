package com.pixellevel.app.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.pixellevel.app.data.SettingsRepository
import com.pixellevel.app.sensor.HapticFeedbackHelper
import com.pixellevel.app.sensor.LevelMath
import com.pixellevel.app.sensor.LevelSensorSampler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

class MeasureReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_MEASURE) return
        if (!isMeasuring.compareAndSet(false, true)) return

        val appContext = context.applicationContext
        val pendingResult = goAsync()

        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            var latestSettings = SettingsRepository.getSettings(appContext)
            try {
                // 1. Immediate visual "Stabilizing…" feedback.
                WidgetStateUpdater.setStabilizing(
                    context = appContext,
                    delayMs = latestSettings.stabilizationDelayMs,
                    translucencyPercent = latestSettings.translucencyPercent,
                )

                // 2. Wait stabilization delay (default 1,000 ms) so tap vibrations settle.
                delay(latestSettings.stabilizationDelayMs)

                // Refresh settings in case user adjusted calibration just before reading.
                latestSettings = SettingsRepository.getSettings(appContext)

                // 3. Burst-sample best sensor for ~250 ms at SENSOR_DELAY_FASTEST and immediately unregister.
                val rawReading = LevelSensorSampler.measureOnce(
                    context = appContext,
                    sampleWindowMs = 250L,
                    minSamples = 15,
                    hardTimeoutMs = 650L,
                )

                if (rawReading == null) {
                    WidgetStateUpdater.saveError(
                        context = appContext,
                        message = "Sensor unavailable",
                        settings = latestSettings,
                    )
                    return@launch
                }

                // 4. Compute calibrated Pitch (X), Roll (Y), and total tilt.
                val measurement = LevelMath.applyCalibration(
                    raw = rawReading,
                    pitchOffsetDeg = latestSettings.calibrationPitchDeg,
                    rollOffsetDeg = latestSettings.calibrationRollDeg,
                    timestampMs = System.currentTimeMillis(),
                )

                // 5. Subtle tactile click when locked in.
                HapticFeedbackHelper.triggerMeasurementCompleteClick(appContext)

                // 6. Persist into PreferencesGlanceStateDefinition and redraw widgets.
                WidgetStateUpdater.saveMeasurement(
                    context = appContext,
                    measurement = measurement,
                    settings = latestSettings,
                )
            } catch (_: Throwable) {
                runCatching {
                    WidgetStateUpdater.saveError(
                        context = appContext,
                        message = "Tap to retry",
                        settings = latestSettings,
                    )
                }
            } finally {
                isMeasuring.set(false)
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_MEASURE = "com.pixellevel.app.ACTION_MEASURE"
        private val isMeasuring = AtomicBoolean(false)
    }
}
