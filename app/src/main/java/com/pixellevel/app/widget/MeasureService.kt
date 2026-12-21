package com.pixellevel.app.widget

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import com.pixellevel.app.R
import com.pixellevel.app.data.SettingsRepository
import com.pixellevel.app.sensor.HapticFeedbackHelper
import com.pixellevel.app.sensor.LevelMath
import com.pixellevel.app.sensor.LevelSensorSampler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Ephemeral shortService foreground service used strictly for a single tap-to-measure cycle.
 *
 * Promoting to foreground moves the app UID out of Android's background-idle state so
 * SensorService delivers motion events reliably even long after leaving MainActivity.
 * Using FOREGROUND_SERVICE_DEFERRED on an IMPORTANCE_MIN channel keeps notifications invisible
 * because the measurement finishes and stops itself in ~1.3–2.3s (well under the 10s delay).
 */
class MeasureService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Always satisfy startForeground() on every startForegroundService() call, even duplicate taps.
        promoteToForeground()

        if (intent != null && intent.action != null && intent.action != ACTION_MEASURE) {
            stopSelfCleanly(startId)
            return START_NOT_STICKY
        }

        if (!isMeasuring.compareAndSet(false, true)) {
            return START_NOT_STICKY
        }

        val appContext = applicationContext
        serviceScope.launch {
            var latestSettings = SettingsRepository.getSettings(appContext)
            try {
                // 1. Immediate visual "Stabilizing…" feedback while UID is already ACTIVE.
                WidgetStateUpdater.setStabilizing(
                    context = appContext,
                    delayMs = latestSettings.stabilizationDelayMs,
                    translucencyPercent = latestSettings.translucencyPercent,
                )

                // 2. Wait stabilization delay (default 1,000 ms) so tap vibrations settle.
                delay(latestSettings.stabilizationDelayMs)

                // Refresh settings in case user adjusted calibration just before sampling.
                latestSettings = SettingsRepository.getSettings(appContext)

                // 3. Burst-sample best available motion sensor with runtime fallback chain.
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
            } catch (e: CancellationException) {
                throw e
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
                stopSelfCleanly()
            }
        }

        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int) {
        handleTimeout(startId)
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        handleTimeout(startId)
    }

    private fun handleTimeout(startId: Int) {
        serviceScope.coroutineContext.cancelChildren()
        isMeasuring.set(false)
        stopSelfCleanly(startId)
    }

    override fun onDestroy() {
        serviceScope.cancel()
        isMeasuring.set(false)
        super.onDestroy()
    }

    private fun promoteToForeground() {
        ensureNotificationChannel()
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle("Pixel Level")
            .setContentText("Measuring level…")
            .setOngoing(true)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_DEFERRED)
            .build()

        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
    }

    private fun ensureNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return

        val channel = NotificationChannel(
            CHANNEL_ID,
            "Quick Measurements",
            NotificationManager.IMPORTANCE_MIN,
        ).apply {
            description = "Transient channel used while taking a tap-to-measure level reading."
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        manager.createNotificationChannel(channel)
    }

    private fun stopSelfCleanly(startId: Int? = null) {
        stopForeground(STOP_FOREGROUND_REMOVE)
        if (startId != null) {
            stopSelf(startId)
        } else {
            stopSelf()
        }
    }

    companion object {
        const val ACTION_MEASURE = "com.pixellevel.app.ACTION_MEASURE"
        private const val CHANNEL_ID = "pixel_level_measurement"
        private const val NOTIFICATION_ID = 1001
        private val isMeasuring = AtomicBoolean(false)

        fun createIntent(context: Context): Intent {
            return Intent(context, MeasureService::class.java).apply {
                action = ACTION_MEASURE
            }
        }
    }
}
