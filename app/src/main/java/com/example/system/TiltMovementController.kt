package com.example.system

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.util.Log
import android.view.Display
import android.view.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

enum class TiltSensorStatus(val badge: String, val detail: String) {
    ACTIVE("TILT", "Motion tilt active"),
    DISABLED("TOUCH", "Tilt paused — touch joystick active"),
    UNAVAILABLE("N/A · TOUCH", "Motion sensor unavailable — use touch joystick"),
    PERMISSION_DENIED("TOUCH ONLY", "Sensor access denied — use touch joystick"),
}

data class TiltOutput(
    val moveX: Float = 0f,
    val moveZ: Float = 0f,
    val status: TiltSensorStatus = TiltSensorStatus.UNAVAILABLE,
    val sensorName: String = "None",
    val isCalibrated: Boolean = false,
)

/**
 * Pure Kotlin math & signal processing for horizontal-landscape phone tilt controls.
 * Separated cleanly from Android [SensorManager] so every axis remap, wrap-around delta,
 * deadzone, and calibration behavior can be verified directly by unit tests.
 */
object TiltMath {
    const val DEADZONE_RAD = 0.075f       // ~4.3° resting hand tolerance
    const val MAX_DEFLECTION_RAD = 0.44f  // ~25.2° full sprint tilt

    fun wrapAngleDelta(currentRad: Float, neutralRad: Float): Float {
        var delta = currentRad - neutralRad
        val twoPi = (Math.PI * 2.0).toFloat()
        val pi = Math.PI.toFloat()
        while (delta > pi) delta -= twoPi
        while (delta < -pi) delta += twoPi
        return delta
    }

    /**
     * Converts raw gravity/accelerometer vector (ax, ay, az) in device coords into
     * screen-aligned (rollRad, pitchRad) taking [displayRotation] (`Surface.ROTATION_*`) into account.
     *
     * Sign convention in horizontal landscape hold:
     * - Tilting right edge of phone DOWN -> positive rollRad -> moveX > 0 (walk/run right)
     * - Tilting top edge of phone AWAY (push forward) -> negative pitchRad -> moveZ < 0 (walk/run North/forward)
     */
    fun gravityToScreenAngles(
        ax: Float,
        ay: Float,
        az: Float,
        displayRotation: Int,
    ): Pair<Float, Float> {
        val (sx, sy) = when (displayRotation) {
            Surface.ROTATION_90 -> -ay to ax
            Surface.ROTATION_180 -> -ax to -ay
            Surface.ROTATION_270 -> ay to -ax
            else -> ax to ay // Surface.ROTATION_0
        }
        // Standing phone on left edge gives +sx -> right edge down gives -sx.
        // So tiltRightRad = atan2(-sx, hypot(sy, az)).
        val rollRightRad = atan2(-sx.toDouble(), hypot(sy.toDouble(), az.toDouble())).toFloat()
        // Tilting top edge away/down moves +sy slightly earthward (sy < 0).
        val pitchScreenRad = atan2(sy.toDouble(), az.toDouble()).toFloat()
        return rollRightRad to pitchScreenRad
    }

    /**
     * Maps current (rollRad, pitchRad) relative to calibrated neutral angles into a
     * deadzone-filtered, normalized 2D movement vector `(moveX, moveZ)` with magnitude in `[0f, 1f]`.
     */
    fun computeTiltVector(
        rollRad: Float,
        pitchRad: Float,
        neutralRollRad: Float,
        neutralPitchRad: Float,
        sensitivity: Float = 1.0f,
    ): Pair<Float, Float> {
        val rawX = wrapAngleDelta(rollRad, neutralRollRad)
        val rawZ = wrapAngleDelta(pitchRad, neutralPitchRad)
        val mag = sqrt(rawX * rawX + rawZ * rawZ)
        val effectiveMax = (MAX_DEFLECTION_RAD / sensitivity.coerceIn(0.6f, 1.6f))
            .coerceAtLeast(DEADZONE_RAD + 0.08f)

        if (mag <= DEADZONE_RAD || mag < 1e-5f) {
            return 0f to 0f
        }
        val linear = ((mag - DEADZONE_RAD) / (effectiveMax - DEADZONE_RAD)).coerceIn(0f, 1f)
        // Smooth blend: gentle precision walk at low tilt, full sprint above ~0.62
        val curved = (0.68f * linear + 0.32f * linear * linear * linear).coerceIn(0f, 1f)
        val nx = rawX / mag
        val nz = rawZ / mag
        return (nx * curved).coerceIn(-1f, 1f) to (nz * curved).coerceIn(-1f, 1f)
    }

    fun smoothEma(prev: Float, target: Float, alpha: Float = 0.28f): Float {
        if (abs(target) < 1e-4f && abs(prev) < 0.02f) return 0f
        return prev + (target - prev) * alpha.coerceIn(0.05f, 1f)
    }
}

@Composable
fun rememberTiltController(
    enabled: Boolean,
    sensitivity: Float,
    calibrationToken: Int,
): TiltOutput {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestEnabled by rememberUpdatedState(enabled)
    val latestSensitivity by rememberUpdatedState(sensitivity)

    var output by remember { mutableStateOf(TiltOutput()) }
    var calibrationTrigger by remember { mutableIntStateOf(calibrationToken) }

    var hasBaseline by remember { mutableStateOf(false) }
    var needsRecalibrate by remember { mutableStateOf(true) }
    var neutralRoll by remember { mutableFloatStateOf(0f) }
    var neutralPitch by remember { mutableFloatStateOf(0f) }
    var smoothX by remember { mutableFloatStateOf(0f) }
    var smoothZ by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(calibrationToken) {
        if (calibrationToken != calibrationTrigger) {
            calibrationTrigger = calibrationToken
            needsRecalibrate = true
            smoothX = 0f
            smoothZ = 0f
        }
    }

    LaunchedEffect(enabled) {
        if (!enabled) {
            smoothX = 0f
            smoothZ = 0f
            output = output.copy(
                moveX = 0f,
                moveZ = 0f,
                status = if (output.status == TiltSensorStatus.ACTIVE) TiltSensorStatus.DISABLED else output.status,
            )
        } else {
            needsRecalibrate = true
        }
    }

    DisposableEffect(context, lifecycleOwner) {
        val sensorManager = runCatching {
            context.getSystemService(SensorManager::class.java)
        }.getOrNull()
        val displayManager = runCatching {
            context.getSystemService(DisplayManager::class.java)
        }.getOrNull()

        val chosenSensor: Sensor? = sensorManager?.let { sm ->
            runCatching {
                sm.getDefaultSensor(Sensor.TYPE_GRAVITY)
                    ?: sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
                    ?: sm.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
                    ?: sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            }.getOrNull()
        }

        if (sensorManager == null || chosenSensor == null) {
            output = TiltOutput(
                moveX = 0f,
                moveZ = 0f,
                status = TiltSensorStatus.UNAVAILABLE,
                sensorName = "Unavailable",
                isCalibrated = false,
            )
            onDispose {}
        } else {
            val rotMatrix = FloatArray(9)
            val remappedMatrix = FloatArray(9)
            val orientation = FloatArray(3)
            var isRegistered = false

            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    val displayRotation = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation
                        ?: Surface.ROTATION_90

                    val (rollRad, pitchRad) = when (event.sensor.type) {
                        Sensor.TYPE_GAME_ROTATION_VECTOR,
                        Sensor.TYPE_ROTATION_VECTOR -> {
                            SensorManager.getRotationMatrixFromVector(rotMatrix, event.values)
                            val (axX, axY) = when (displayRotation) {
                                Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
                                Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
                                Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
                                else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
                            }
                            SensorManager.remapCoordinateSystem(rotMatrix, axX, axY, remappedMatrix)
                            SensorManager.getOrientation(remappedMatrix, orientation)
                            // orientation[2] = roll, orientation[1] = pitch
                            orientation[2] to -orientation[1]
                        }
                        else -> {
                            // TYPE_GRAVITY or TYPE_ACCELEROMETER
                            if (event.values.size < 3) return
                            TiltMath.gravityToScreenAngles(
                                ax = event.values[0],
                                ay = event.values[1],
                                az = event.values[2],
                                displayRotation = displayRotation,
                            )
                        }
                    }

                    if (needsRecalibrate || !hasBaseline) {
                        neutralRoll = rollRad
                        neutralPitch = pitchRad
                        hasBaseline = true
                        needsRecalibrate = false
                    }

                    if (!latestEnabled) {
                        smoothX = 0f
                        smoothZ = 0f
                        if (output.status != TiltSensorStatus.DISABLED || output.moveX != 0f || output.moveZ != 0f) {
                            output = TiltOutput(
                                moveX = 0f,
                                moveZ = 0f,
                                status = TiltSensorStatus.DISABLED,
                                sensorName = chosenSensor.name,
                                isCalibrated = hasBaseline,
                            )
                        }
                        return
                    }

                    val (targetX, targetZ) = TiltMath.computeTiltVector(
                        rollRad = rollRad,
                        pitchRad = pitchRad,
                        neutralRollRad = neutralRoll,
                        neutralPitchRad = neutralPitch,
                        sensitivity = latestSensitivity,
                    )
                    smoothX = TiltMath.smoothEma(smoothX, targetX, alpha = 0.28f)
                    smoothZ = TiltMath.smoothEma(smoothZ, targetZ, alpha = 0.28f)

                    output = TiltOutput(
                        moveX = smoothX,
                        moveZ = smoothZ,
                        status = TiltSensorStatus.ACTIVE,
                        sensorName = chosenSensor.name,
                        isCalibrated = hasBaseline,
                    )
                }

                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }

            fun registerSensor() {
                if (isRegistered) return
                runCatching {
                    val ok = sensorManager.registerListener(
                        listener,
                        chosenSensor,
                        SensorManager.SENSOR_DELAY_GAME,
                    )
                    if (ok) {
                        isRegistered = true
                        output = output.copy(
                            status = if (latestEnabled) TiltSensorStatus.ACTIVE else TiltSensorStatus.DISABLED,
                            sensorName = chosenSensor.name,
                        )
                    } else {
                        output = TiltOutput(
                            status = TiltSensorStatus.UNAVAILABLE,
                            sensorName = chosenSensor.name,
                        )
                    }
                }.onFailure { err ->
                    Log.w("TiltController", "Sensor registration failed", err)
                    val denied = err is SecurityException
                    output = TiltOutput(
                        status = if (denied) TiltSensorStatus.PERMISSION_DENIED else TiltSensorStatus.UNAVAILABLE,
                        sensorName = chosenSensor.name,
                    )
                }
            }

            fun unregisterSensor() {
                if (!isRegistered) return
                runCatching { sensorManager.unregisterListener(listener) }
                isRegistered = false
            }

            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> {
                        needsRecalibrate = true
                        registerSensor()
                    }
                    Lifecycle.Event.ON_PAUSE -> {
                        unregisterSensor()
                        smoothX = 0f
                        smoothZ = 0f
                    }
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                registerSensor()
            }

            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
                unregisterSensor()
            }
        }
    }

    return output
}
