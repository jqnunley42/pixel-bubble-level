package com.pixellevel.app.sensor

import com.pixellevel.app.sensor.LevelMath.LevelAxis
import com.pixellevel.app.sensor.LevelMath.OrientationState
import com.pixellevel.app.sensor.LevelMath.SensorSource
import com.pixellevel.app.sensor.LevelMath.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class LevelMathTest {

    @Test
    fun flatFaceUpProducesZeroTilt() {
        val reading = LevelMath.fromUpVector(Vec3(0.0, 0.0, 1.0), SensorSource.ROTATION_VECTOR, 20)
        assertEquals(0.0, reading.rawPitchDeg, 1e-4)
        assertEquals(0.0, reading.rawRollDeg, 1e-4)
        assertEquals(90.0, reading.zPlumbDeg, 1e-4)
        assertEquals(OrientationState.FACE_UP, reading.orientation)
    }

    @Test
    fun flatFaceDownDetectedProperly() {
        val reading = LevelMath.fromUpVector(Vec3(0.0, 0.0, -9.81), SensorSource.GRAVITY, 18)
        assertEquals(0.0, reading.rawPitchDeg, 1e-4)
        assertEquals(0.0, reading.rawRollDeg, 1e-4)
        assertEquals(90.0, reading.zPlumbDeg, 1e-4)
        assertEquals(OrientationState.FACE_DOWN, reading.orientation)
    }

    @Test
    fun positiveAndNegativePitchAndRollSigns() {
        val angleRad = Math.toRadians(10.0)
        val pitchUp = LevelMath.fromUpVector(
            Vec3(0.0, sin(angleRad), cos(angleRad)),
            SensorSource.ROTATION_VECTOR,
            16,
        )
        assertEquals(10.0, pitchUp.rawPitchDeg, 1e-3)
        assertEquals(0.0, pitchUp.rawRollDeg, 1e-3)

        val pitchDown = LevelMath.fromUpVector(
            Vec3(0.0, -sin(angleRad), cos(angleRad)),
            SensorSource.ROTATION_VECTOR,
            16,
        )
        assertEquals(-10.0, pitchDown.rawPitchDeg, 1e-3)

        val rollRightUp = LevelMath.fromUpVector(
            Vec3(sin(angleRad), 0.0, cos(angleRad)),
            SensorSource.ROTATION_VECTOR,
            16,
        )
        assertEquals(10.0, rollRightUp.rawRollDeg, 1e-3)
        assertEquals(0.0, rollRightUp.rawPitchDeg, 1e-3)

        val rollLeftUp = LevelMath.fromUpVector(
            Vec3(-sin(angleRad), 0.0, cos(angleRad)),
            SensorSource.ROTATION_VECTOR,
            16,
        )
        assertEquals(-10.0, rollLeftUp.rawRollDeg, 1e-3)
    }

    @Test
    fun plumbOrientationsAndNearestLevelAxis() {
        // Portrait vertical edge resting on table (tilted 2° in X).
        val tiltRad = Math.toRadians(2.0)
        val portrait = LevelMath.fromUpVector(
            Vec3(sin(tiltRad), cos(tiltRad), 0.0),
            SensorSource.ROTATION_VECTOR,
            20,
        )
        assertEquals(OrientationState.PLUMB_PORTRAIT, portrait.orientation)
        assertEquals(0.0, portrait.zPlumbDeg, 1e-3)
        val nearestPortrait = LevelMath.nearestLevelAxis(portrait.rawPitchDeg, portrait.rawRollDeg)
        assertEquals(LevelAxis.ROLL_Y, nearestPortrait.first)
        assertEquals(2.0, nearestPortrait.second, 1e-3)

        // Landscape edge resting on table (tilted 0.4° in Y).
        val smallRad = Math.toRadians(0.4)
        val landscape = LevelMath.fromUpVector(
            Vec3(cos(smallRad), sin(smallRad), 0.0),
            SensorSource.ACCELEROMETER,
            20,
        )
        assertEquals(OrientationState.PLUMB_LANDSCAPE, landscape.orientation)
        val nearestLandscape = LevelMath.nearestLevelAxis(landscape.rawPitchDeg, landscape.rawRollDeg)
        assertEquals(LevelAxis.PITCH_X, nearestLandscape.first)
        assertEquals(0.4, nearestLandscape.second, 1e-3)
    }

    @Test
    fun calibrationCompensatesCameraBarOffsetAndResets() {
        val raw = LevelMath.fromUpVector(
            Vec3(sin(Math.toRadians(-0.6)), sin(Math.toRadians(1.8)), cos(Math.toRadians(1.9))),
            SensorSource.ROTATION_VECTOR,
            20,
        )
        val calibrated = LevelMath.applyCalibration(
            raw = raw,
            pitchOffsetDeg = raw.rawPitchDeg,
            rollOffsetDeg = raw.rawRollDeg,
            timestampMs = 12345L,
        )
        assertEquals(0.0, calibrated.pitchDeg, 1e-4)
        assertEquals(0.0, calibrated.rollDeg, 1e-4)
        assertEquals(0.0, calibrated.totalTiltDeg, 1e-4)
        assertTrue(LevelMath.isLevel(calibrated.pitchDeg))
        assertTrue(LevelMath.isLevel(calibrated.rollDeg))

        val reset = LevelMath.applyCalibration(
            raw = raw,
            pitchOffsetDeg = 0.0,
            rollOffsetDeg = 0.0,
            timestampMs = 12346L,
        )
        assertEquals(raw.rawPitchDeg, reset.pitchDeg, 1e-4)
        assertEquals(raw.rawRollDeg, reset.rollDeg, 1e-4)
    }

    @Test
    fun levelThresholdAndRoundingEliminateNegativeZero() {
        assertTrue(LevelMath.isLevel(0.0))
        assertTrue(LevelMath.isLevel(0.5))
        assertTrue(LevelMath.isLevel(-0.5))
        assertTrue(LevelMath.isLevel(0.54)) // rounds to 0.5
        assertFalse(LevelMath.isLevel(0.56)) // rounds to 0.6
        assertFalse(LevelMath.isLevel(-0.6))

        assertEquals("0.0°", LevelMath.formatSignedDegrees(-0.04))
        assertEquals("0.0°", LevelMath.formatUnsignedDegrees(-0.04))
        assertEquals("+0.3°", LevelMath.formatSignedDegrees(0.28))
        assertEquals("-1.4°", LevelMath.formatSignedDegrees(-1.42))
    }

    @Test
    fun averageUnitVectorsCancelsSymmetricJitter() {
        val samples = listOf(
            Vec3(0.04, -0.02, 1.0),
            Vec3(-0.04, 0.02, 1.0),
            Vec3(0.02, 0.04, 1.0),
            Vec3(-0.02, -0.04, 1.0),
            Vec3(0.0, 0.0, 0.0), // degenerate ignored
        )
        val avg = LevelMath.averageUnitVectors(samples)
        assertEquals(0.0, avg.x, 1e-4)
        assertEquals(0.0, avg.y, 1e-4)
        assertEquals(1.0, avg.z, 1e-4)

        val degenerate = LevelMath.averageUnitVectors(emptyList())
        assertEquals(Vec3(0.0, 0.0, 1.0), degenerate)
    }

    @Test
    fun gameRotationVectorReadingMatchesRotationVector() {
        val tiltRad = Math.toRadians(6.5)
        val up = Vec3(sin(tiltRad), 0.0, cos(tiltRad))
        val rv = LevelMath.fromUpVector(up, SensorSource.ROTATION_VECTOR, 18)
        val grv = LevelMath.fromUpVector(up, SensorSource.GAME_ROTATION_VECTOR, 18)

        assertEquals(SensorSource.GAME_ROTATION_VECTOR, grv.sensorSource)
        assertEquals("Game Rotation Vector", grv.sensorSource.displayName)
        assertEquals(rv.rawPitchDeg, grv.rawPitchDeg, 1e-6)
        assertEquals(rv.rawRollDeg, grv.rawRollDeg, 1e-6)
        assertEquals(rv.zPlumbDeg, grv.zPlumbDeg, 1e-6)
        assertEquals(rv.orientation, grv.orientation)
    }
}
