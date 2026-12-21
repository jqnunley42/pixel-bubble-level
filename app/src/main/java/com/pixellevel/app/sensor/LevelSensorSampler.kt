package com.pixellevel.app.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import com.pixellevel.app.sensor.LevelMath.RawLevelReading
import com.pixellevel.app.sensor.LevelMath.SensorSource
import com.pixellevel.app.sensor.LevelMath.Vec3
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * One-shot and UI-lifecycle-only sensor sampling.
 * Never runs continuously in the background.
 */
object LevelSensorSampler {

    private const val LIVE_SMOOTHING_ALPHA = 0.25

    private data class SelectedSensor(
        val sensor: Sensor,
        val source: SensorSource,
    )

    private fun pickSensorCandidates(sensorManager: SensorManager): List<SelectedSensor> {
        val candidates = ArrayList<SelectedSensor>(4)
        sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)?.let {
            candidates.add(SelectedSensor(it, SensorSource.ROTATION_VECTOR))
        }
        sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)?.let {
            candidates.add(SelectedSensor(it, SensorSource.GAME_ROTATION_VECTOR))
        }
        sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY)?.let {
            candidates.add(SelectedSensor(it, SensorSource.GRAVITY))
        }
        sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
            candidates.add(SelectedSensor(it, SensorSource.ACCELEROMETER))
        }
        return candidates
    }

    private fun extractUpVector(event: SensorEvent, source: SensorSource, rotMatrix: FloatArray): Vec3 {
        return when (source) {
            SensorSource.ROTATION_VECTOR,
            SensorSource.GAME_ROTATION_VECTOR,
            -> {
                SensorManager.getRotationMatrixFromVector(rotMatrix, event.values)
                // Third row of device->world rotation matrix is world +Z (sky up) in device coords.
                Vec3(
                    x = rotMatrix[6].toDouble(),
                    y = rotMatrix[7].toDouble(),
                    z = rotMatrix[8].toDouble(),
                )
            }
            SensorSource.GRAVITY, SensorSource.ACCELEROMETER -> {
                LevelMath.normalize(
                    Vec3(
                        x = event.values[0].toDouble(),
                        y = event.values[1].toDouble(),
                        z = event.values[2].toDouble(),
                    ),
                )
            }
        }
    }

    /**
     * Tries each available motion sensor in priority order (Rotation Vector -> Game Rotation
     * Vector -> Gravity -> Accelerometer), burst-sampling for ~[sampleWindowMs] to suppress
     * micro-jitter. Falls back cleanly if a sensor stalls, produces no samples, or throws
     * [SecurityException] due to rate-limiting.
     */
    suspend fun measureOnce(
        context: Context,
        sampleWindowMs: Long = 250L,
        minSamples: Int = 15,
        hardTimeoutMs: Long = 1200L,
    ): RawLevelReading? {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            ?: return null
        val candidates = pickSensorCandidates(sensorManager)
        if (candidates.isEmpty()) return null

        for ((index, selected) in candidates.withIndex()) {
            val timeoutMs = if (index == 0) hardTimeoutMs else minOf(hardTimeoutMs, 800L)
            val reading = sampleSingleSensor(
                sensorManager = sensorManager,
                selected = selected,
                sampleWindowMs = sampleWindowMs,
                minSamples = minSamples,
                hardTimeoutMs = timeoutMs,
            )
            if (reading != null) return reading
        }
        return null
    }

    private suspend fun sampleSingleSensor(
        sensorManager: SensorManager,
        selected: SelectedSensor,
        sampleWindowMs: Long,
        minSamples: Int,
        hardTimeoutMs: Long,
    ): RawLevelReading? {
        val collectedSamples = ArrayList<Vec3>(32)
        val lock = Any()
        val handlerThread = HandlerThread("PixelLevelSensor").apply { start() }
        val handler = Handler(handlerThread.looper)
        var activeListener: SensorEventListener? = null

        try {
            val result = withTimeoutOrNull(hardTimeoutMs) {
                suspendCancellableCoroutine<RawLevelReading?> { cont ->
                    val completed = AtomicBoolean(false)
                    val rotMatrix = FloatArray(9)
                    val startMs = SystemClock.elapsedRealtime()

                    val listener = object : SensorEventListener {
                        override fun onSensorChanged(event: SensorEvent) {
                            if (completed.get()) return
                            val vec = extractUpVector(event, selected.source, rotMatrix)
                            val done = synchronized(lock) {
                                collectedSamples.add(vec)
                                val elapsed = SystemClock.elapsedRealtime() - startMs
                                elapsed >= sampleWindowMs && collectedSamples.size >= minSamples
                            }
                            if (done && completed.compareAndSet(false, true)) {
                                sensorManager.unregisterListener(this)
                                val snapshot = synchronized(lock) { collectedSamples.toList() }
                                cont.resume(buildAveragedReading(snapshot, selected.source))
                            }
                        }

                        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
                    }
                    activeListener = listener

                    val registered = registerWithRateFallback(
                        sensorManager = sensorManager,
                        listener = listener,
                        sensor = selected.sensor,
                        preferredDelay = SensorManager.SENSOR_DELAY_FASTEST,
                        fallbackDelay = SensorManager.SENSOR_DELAY_GAME,
                        handler = handler,
                    )

                    if (!registered) {
                        if (completed.compareAndSet(false, true)) {
                            cont.resume(null)
                        }
                        return@suspendCancellableCoroutine
                    }

                    cont.invokeOnCancellation {
                        completed.set(true)
                        sensorManager.unregisterListener(listener)
                    }
                }
            }

            if (result != null) return result

            // Hard timeout hit: use whatever samples were collected so slower sensors still succeed.
            val fallbackSnapshot = synchronized(lock) { collectedSamples.toList() }
            return if (fallbackSnapshot.isNotEmpty()) {
                buildAveragedReading(fallbackSnapshot, selected.source)
            } else {
                null
            }
        } finally {
            activeListener?.let { sensorManager.unregisterListener(it) }
            handlerThread.quitSafely()
        }
    }

    private fun registerWithRateFallback(
        sensorManager: SensorManager,
        listener: SensorEventListener,
        sensor: Sensor,
        preferredDelay: Int,
        fallbackDelay: Int,
        handler: Handler,
    ): Boolean {
        return try {
            sensorManager.registerListener(listener, sensor, preferredDelay, handler)
        } catch (_: SecurityException) {
            // Rate-limited (e.g., mic/sensor privacy toggle or strict OEM cap): retry at lower rate.
            try {
                sensorManager.registerListener(listener, sensor, fallbackDelay, handler)
            } catch (_: SecurityException) {
                false
            }
        }
    }

    private fun buildAveragedReading(samples: List<Vec3>, source: SensorSource): RawLevelReading {
        val usable = if (samples.size > 6) samples.drop(2) else samples
        val avgUp = LevelMath.averageUnitVectors(usable)
        return LevelMath.fromUpVector(
            up = avgUp,
            sensorSource = source,
            sampleCount = usable.size,
        )
    }

    /**
     * Live sensor stream exclusively for the foreground companion Settings quick-test screen.
     * Automatically unregisters when the flow collector cancels (e.g., Activity pauses).
     */
    fun observeLiveReadings(context: Context): Flow<RawLevelReading> = callbackFlow {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val selected = sensorManager?.let { pickSensorCandidates(it).firstOrNull() }
        if (sensorManager == null || selected == null) {
            close()
            return@callbackFlow
        }

        val handlerThread = HandlerThread("PixelLevelLiveSensor").apply { start() }
        val handler = Handler(handlerThread.looper)
        val rotMatrix = FloatArray(9)
        var smoothed: Vec3? = null

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val rawVec = extractUpVector(event, selected.source, rotMatrix)
                val prev = smoothed
                val next = if (prev == null) {
                    rawVec
                } else {
                    LevelMath.normalize(
                        Vec3(
                            x = prev.x + LIVE_SMOOTHING_ALPHA * (rawVec.x - prev.x),
                            y = prev.y + LIVE_SMOOTHING_ALPHA * (rawVec.y - prev.y),
                            z = prev.z + LIVE_SMOOTHING_ALPHA * (rawVec.z - prev.z),
                        ),
                    )
                }
                smoothed = next
                trySend(
                    LevelMath.fromUpVector(
                        up = next,
                        sensorSource = selected.source,
                        sampleCount = 1,
                    ),
                )
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        val registered = registerWithRateFallback(
            sensorManager = sensorManager,
            listener = listener,
            sensor = selected.sensor,
            preferredDelay = SensorManager.SENSOR_DELAY_UI,
            fallbackDelay = SensorManager.SENSOR_DELAY_NORMAL,
            handler = handler,
        )

        if (!registered) {
            handlerThread.quitSafely()
            close()
            return@callbackFlow
        }

        awaitClose {
            sensorManager.unregisterListener(listener)
            handlerThread.quitSafely()
        }
    }
}
