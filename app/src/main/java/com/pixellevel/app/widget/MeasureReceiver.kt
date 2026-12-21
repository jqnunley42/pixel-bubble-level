package com.pixellevel.app.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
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

/**
 * Backward-compatible trampoline for already-placed v1.0.0 widget PendingIntents.
 * Forwards to [MeasureService] so SensorService receives UID-active priority; falls back to
 * goAsync() only if starting the shortService foreground service is unexpectedly rejected.
 */
class MeasureReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_MEASURE) return

        val appContext = context.applicationContext
        val forwarded = runCatching {
            ContextCompat.startForegroundService(appContext, MeasureService.createIntent(appContext))
        }.isSuccess
        if (forwarded) return

        if (!isFallbackMeasuring.compareAndSet(false, true)) return
        val pendingResult = goAsync()

        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            var latestSettings = SettingsRepository.getSettings(appContext)
            try {
                WidgetStateUpdater.setStabilizing(
                    context = appContext,
                    delayMs = latestSettings.stabilizationDelayMs,
                    translucencyPercent = latestSettings.translucencyPercent,
                )

                delay(latestSettings.stabilizationDelayMs)
                latestSettings = SettingsRepository.getSettings(appContext)

                val rawReading = LevelSensorSampler.measureOnce(
                    context = appContext,
                    sampleWindowMs = 250L,
                    minSamples = 15,
                    hardTimeoutMs = 1200L,
                )

                if (rawReading == null) {
                    WidgetStateUpdater.saveError(
                        context = appContext,
                        message = "Sensor unavailable",
                        settings = latestSettings,
                    )
                    return@launch
                }

                val measurement = LevelMath.applyCalibration(
                    raw = rawReading,
                    pitchOffsetDeg = latestSettings.calibrationPitchDeg,
                    rollOffsetDeg = latestSettings.calibrationRollDeg,
                    timestampMs = System.currentTimeMillis(),
                )

                HapticFeedbackHelper.triggerMeasurementCompleteClick(appContext)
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
                isFallbackMeasuring.set(false)
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_MEASURE = MeasureService.ACTION_MEASURE
        private val isFallbackMeasuring = AtomicBoolean(false)
    }
}
