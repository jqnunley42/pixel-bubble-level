package com.pixellevel.app.sensor

import java.util.Locale
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.round
import kotlin.math.sqrt

/**
 * Pure Kotlin tilt geometry and formatting helpers.
 *
 * Sign conventions (device coordinates, portrait natural orientation):
 * - +X points to the right edge of the phone.
 * - +Y points to the top edge of the phone.
 * - +Z points out of the screen toward the viewer.
 *
 * All input vectors represent the sky-up direction expressed in device coordinates:
 * - Flat face-up: (0, 0, +1) -> pitch 0°, roll 0°, zPlumb 90°
 * - Top edge raised: +Y > 0 -> positive Pitch (X)
 * - Right edge raised: +X > 0 -> positive Roll (Y)
 */
object LevelMath {

    const val LEVEL_THRESHOLD_DEG: Double = 0.5
    const val FULL_SCALE_DEG: Double = 15.0
    private const val FACE_THRESHOLD_Z: Double = 0.70710678 // cos(45°)
    private const val EPSILON: Double = 1e-6

    enum class LevelAxis(val shortLabel: String, val fullLabel: String) {
        PITCH_X("X", "Pitch X"),
        ROLL_Y("Y", "Roll Y"),
    }

    enum class OrientationState(val displayName: String) {
        FACE_UP("Face up"),
        FACE_DOWN("Face down"),
        PLUMB_PORTRAIT("Portrait"),
        PLUMB_LANDSCAPE("Landscape"),
    }

    enum class SensorSource(val displayName: String) {
        ROTATION_VECTOR("Rotation Vector"),
        GAME_ROTATION_VECTOR("Game Rotation Vector"),
        GRAVITY("Gravity"),
        ACCELEROMETER("Accelerometer"),
    }

    data class Vec3(val x: Double, val y: Double, val z: Double)

    data class RawLevelReading(
        val rawPitchDeg: Double,
        val rawRollDeg: Double,
        val zPlumbDeg: Double,
        val orientation: OrientationState,
        val sensorSource: SensorSource,
        val sampleCount: Int,
    )

    data class LevelMeasurement(
        val pitchDeg: Double,
        val rollDeg: Double,
        val totalTiltDeg: Double,
        val rawPitchDeg: Double,
        val rawRollDeg: Double,
        val zPlumbDeg: Double,
        val orientation: OrientationState,
        val sensorSource: SensorSource,
        val timestampMs: Long,
    )

    fun normalize(v: Vec3): Vec3 {
        val mag = sqrt(v.x * v.x + v.y * v.y + v.z * v.z)
        if (!mag.isFinite() || mag < EPSILON) {
            return Vec3(0.0, 0.0, 1.0)
        }
        return Vec3(v.x / mag, v.y / mag, v.z / mag)
    }

    /**
     * Averages a collection of 3D direction vectors on the unit sphere to suppress micro-jitter.
     * Invalid / near-zero samples are ignored; falls back to (0, 0, +1) if degenerate.
     */
    fun averageUnitVectors(samples: List<Vec3>): Vec3 {
        var sx = 0.0
        var sy = 0.0
        var sz = 0.0
        var count = 0

        for (s in samples) {
            val mag = sqrt(s.x * s.x + s.y * s.y + s.z * s.z)
            if (mag.isFinite() && mag >= EPSILON) {
                sx += s.x / mag
                sy += s.y / mag
                sz += s.z / mag
                count++
            }
        }

        if (count == 0) return Vec3(0.0, 0.0, 1.0)
        val avgMag = sqrt(sx * sx + sy * sy + sz * sz)
        if (!avgMag.isFinite() || avgMag < EPSILON) return Vec3(0.0, 0.0, 1.0)
        return Vec3(sx / avgMag, sy / avgMag, sz / avgMag)
    }

    fun fromUpVector(
        up: Vec3,
        sensorSource: SensorSource,
        sampleCount: Int,
    ): RawLevelReading {
        val u = normalize(up)
        val rawPitchDeg = Math.toDegrees(atan2(u.y, hypot(u.x, u.z)))
        val rawRollDeg = Math.toDegrees(atan2(u.x, hypot(u.y, u.z)))
        val zPlumbDeg = Math.toDegrees(asin(abs(u.z).coerceIn(0.0, 1.0)))

        val orientation = when {
            u.z >= FACE_THRESHOLD_Z -> OrientationState.FACE_UP
            u.z <= -FACE_THRESHOLD_Z -> OrientationState.FACE_DOWN
            abs(u.y) >= abs(u.x) -> OrientationState.PLUMB_PORTRAIT
            else -> OrientationState.PLUMB_LANDSCAPE
        }

        return RawLevelReading(
            rawPitchDeg = rawPitchDeg,
            rawRollDeg = rawRollDeg,
            zPlumbDeg = zPlumbDeg,
            orientation = orientation,
            sensorSource = sensorSource,
            sampleCount = sampleCount,
        )
    }

    fun applyCalibration(
        raw: RawLevelReading,
        pitchOffsetDeg: Double,
        rollOffsetDeg: Double,
        timestampMs: Long,
    ): LevelMeasurement {
        val pitchDeg = (raw.rawPitchDeg - pitchOffsetDeg).coerceIn(-90.0, 90.0)
        val rollDeg = (raw.rawRollDeg - rollOffsetDeg).coerceIn(-90.0, 90.0)
        val totalTiltDeg = hypot(pitchDeg, rollDeg).coerceAtMost(90.0)

        return LevelMeasurement(
            pitchDeg = pitchDeg,
            rollDeg = rollDeg,
            totalTiltDeg = totalTiltDeg,
            rawPitchDeg = raw.rawPitchDeg,
            rawRollDeg = raw.rawRollDeg,
            zPlumbDeg = raw.zPlumbDeg,
            orientation = raw.orientation,
            sensorSource = raw.sensorSource,
            timestampMs = timestampMs,
        )
    }

    /**
     * Selects whichever axis (Pitch X or Roll Y) is closest to 0° for compact single-axis widgets.
     */
    fun nearestLevelAxis(pitchDeg: Double, rollDeg: Double): Pair<LevelAxis, Double> {
        return if (abs(pitchDeg) <= abs(rollDeg)) {
            LevelAxis.PITCH_X to pitchDeg
        } else {
            LevelAxis.ROLL_Y to rollDeg
        }
    }

    fun isLevel(angleDeg: Double): Boolean {
        return abs(roundToTenth(angleDeg)) <= LEVEL_THRESHOLD_DEG
    }

    fun roundToTenth(angleDeg: Double): Double {
        if (!angleDeg.isFinite()) return 0.0
        val rounded = round(angleDeg * 10.0) / 10.0
        return if (rounded == 0.0) 0.0 else rounded // eliminates -0.0
    }

    fun formatSignedDegrees(angleDeg: Double): String {
        val rounded = roundToTenth(angleDeg)
        return when {
            rounded > 0.0 -> String.format(Locale.US, "+%.1f°", rounded)
            rounded < 0.0 -> String.format(Locale.US, "%.1f°", rounded)
            else -> "0.0°"
        }
    }

    fun formatUnsignedDegrees(angleDeg: Double): String {
        val rounded = abs(roundToTenth(angleDeg))
        return String.format(Locale.US, "%.1f°", rounded)
    }
}
