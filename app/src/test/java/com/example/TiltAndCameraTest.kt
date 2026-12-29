package com.example

import android.view.Surface
import com.example.data.GameSettings
import com.example.data.GraphicsPreset
import com.example.game.ArenaWorld
import com.example.system.TiltMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

class TiltAndCameraTest {

    @Test
    fun `gravityToScreenAngles produces right-positive and forward-negative motion in ROTATION_90`() {
        // Horizontal landscape (ROTATION_90): device +X points down (gravity ay=0, ax=2.8 when tilted right edge down?
        // Let's verify: in ROTATION_90, sx = -ay, sy = ax.
        // Resting flat facing up: (0, 0, +9.81) -> (0, 0)
        val (restRoll, restPitch) = TiltMath.gravityToScreenAngles(0f, 0f, 9.81f, Surface.ROTATION_90)
        assertEquals(0f, restRoll, 0.001f)
        assertEquals(0f, restPitch, 0.001f)

        // Tilting RIGHT edge down in ROTATION_90: gravity shifts toward +ay (+3.2 m/s^2) -> sx = -3.2 -> rollRightRad > 0
        val (rightRoll, rightPitch) = TiltMath.gravityToScreenAngles(0f, 3.2f, 9.27f, Surface.ROTATION_90)
        assertTrue("Expected positive rollRightRad when tilting right in ROTATION_90, got $rightRoll", rightRoll > 0.25f)
        assertEquals(0f, rightPitch, 0.001f)

        // Tilting TOP edge away/forward in ROTATION_90: gravity shifts toward -ax (-3.2 m/s^2) -> sy = -3.2 -> pitchScreenRad < 0
        val (fwdRoll, fwdPitch) = TiltMath.gravityToScreenAngles(-3.2f, 0f, 9.27f, Surface.ROTATION_90)
        assertEquals(0f, fwdRoll, 0.001f)
        assertTrue("Expected negative pitchScreenRad when tilting top away in ROTATION_90, got $fwdPitch", fwdPitch < -0.25f)
    }

    @Test
    fun `gravityToScreenAngles preserves direction in reverse landscape ROTATION_270`() {
        // In ROTATION_270, device is rotated 180 deg relative to ROTATION_90:
        // Tilting player's RIGHT edge down shifts gravity toward -ay (-3.2) -> sx = ay = -3.2 -> rollRightRad > 0
        val (rightRoll, _) = TiltMath.gravityToScreenAngles(0f, -3.2f, 9.27f, Surface.ROTATION_270)
        assertTrue("Expected positive rollRightRad in ROTATION_270, got $rightRoll", rightRoll > 0.25f)

        // Tilting player's TOP edge away shifts gravity toward +ax (+3.2) -> sy = -ax = -3.2 -> pitchScreenRad < 0
        val (_, fwdPitch) = TiltMath.gravityToScreenAngles(3.2f, 0f, 9.27f, Surface.ROTATION_270)
        assertTrue("Expected negative pitchScreenRad in ROTATION_270, got $fwdPitch", fwdPitch < -0.25f)
    }

    @Test
    fun `computeTiltVector honors calibrated neutral hold angle and radial deadzone`() {
        // Player holds phone tilted comfortably at 35 deg (~0.61 rad) pitch neutral
        val neutralPitch = 0.61f
        val neutralRoll = -0.04f

        // Small micro-jitter within deadzone produces exact zero movement
        val (jitterX, jitterZ) = TiltMath.computeTiltVector(
            rollRad = neutralRoll + 0.04f,
            pitchRad = neutralPitch + 0.04f,
            neutralRollRad = neutralRoll,
            neutralPitchRad = neutralPitch,
            sensitivity = 1.0f,
        )
        assertEquals(0f, jitterX, 1e-5f)
        assertEquals(0f, jitterZ, 1e-5f)

        // Tilting 16 deg (0.28 rad) right from neutral moves cleanly right
        val (moveX, moveZ) = TiltMath.computeTiltVector(
            rollRad = neutralRoll + 0.28f,
            pitchRad = neutralPitch,
            neutralRollRad = neutralRoll,
            neutralPitchRad = neutralPitch,
            sensitivity = 1.0f,
        )
        assertTrue("Expected positive moveX > 0.4, got $moveX", moveX > 0.4f)
        assertEquals(0f, moveZ, 1e-4f)
    }

    @Test
    fun `computeTiltVector scales deflection with user sensitivity setting`() {
        val (lowSensX, _) = TiltMath.computeTiltVector(
            rollRad = 0.22f,
            pitchRad = 0f,
            neutralRollRad = 0f,
            neutralPitchRad = 0f,
            sensitivity = 0.65f,
        )
        val (highSensX, _) = TiltMath.computeTiltVector(
            rollRad = 0.22f,
            pitchRad = 0f,
            neutralRollRad = 0f,
            neutralPitchRad = 0f,
            sensitivity = 1.5f,
        )
        assertTrue(
            "Higher sensitivity ($highSensX) should exceed lower sensitivity ($lowSensX) for equal tilt angle",
            highSensX > lowSensX,
        )
        assertTrue(highSensX <= 1.0f && lowSensX >= 0f)
    }

    @Test
    fun `wrapAngleDelta handles pi wraparound smoothly`() {
        val delta = TiltMath.wrapAngleDelta(
            currentRad = (-PI + 0.05).toFloat(),
            neutralRad = (PI - 0.05).toFloat(),
        )
        assertEquals(0.10f, delta, 0.002f)
    }

    @Test
    fun `resolveCameraPosition prevents clipping into North Grand Pagoda and Guardian Statues`() {
        // Target standing in front of Pagoda veranda (0, 2.6, -12.5); camera desired deep inside Pagoda (-16.5)
        val pagodaResolved = ArenaWorld.resolveCameraPosition(
            targetX = 0f,
            targetY = 2.6f,
            targetZ = -12.5f,
            desiredX = 0f,
            desiredY = 3.2f,
            desiredZ = -16.8f,
        )
        assertTrue(
            "Camera Z (${pagodaResolved.z}) must stop outside padded North Pagoda wall (-13.68)",
            pagodaResolved.z >= -13.8f,
        )

        // Target near left Guardian Fist statue (-6.8, -12.6); camera desired inside statue core
        val statueResolved = ArenaWorld.resolveCameraPosition(
            targetX = -3.8f,
            targetY = 2.6f,
            targetZ = -12.6f,
            desiredX = -6.8f,
            desiredY = 3.0f,
            desiredZ = -12.6f,
        )
        val distToStatue = hypot(statueResolved.x - (-6.8f), statueResolved.z - (-12.6f))
        assertTrue(
            "Camera must stay outside padded guardian statue collider (dist=$distToStatue)",
            distToStatue >= 1.9f,
        )
    }

    @Test
    fun `resolveCameraPosition enforces floor clearance and sky dome boundary`() {
        // Camera desired underground beneath North Sanctuary (y=1.35 terrace floor)
        val floorResolved = ArenaWorld.resolveCameraPosition(
            targetX = 0f,
            targetY = 2.5f,
            targetZ = -12.0f,
            desiredX = 0f,
            desiredY = 0.4f,
            desiredZ = -12.5f,
        )
        assertTrue(
            "Camera Y (${floorResolved.y}) must remain well above North Sanctuary floor (1.35 + 0.78)",
            floorResolved.y >= 1.35f + 0.72f,
        )

        // Camera desired outside the 48m sky dome radius
        val domeResolved = ArenaWorld.clampCameraClearance(x = 52f, y = 10f, z = 52f)
        val radius = sqrt(domeResolved.x * domeResolved.x + domeResolved.z * domeResolved.z)
        assertTrue("Camera radius ($radius) must clamp safely inside sky dome <= 41.55m", radius <= 41.6f)
    }

    @Test
    fun `default game settings enable landscape phone tilt without altering manual presets`() {
        val defaults = GameSettings()
        assertTrue("Phone-tilt movement should be enabled by default", defaults.tiltMovementEnabled)
        assertEquals(1.0f, defaults.tiltSensitivity, 1e-4f)
        assertEquals(GraphicsPreset.MEDIUM, defaults.graphicsPreset)
    }
}
