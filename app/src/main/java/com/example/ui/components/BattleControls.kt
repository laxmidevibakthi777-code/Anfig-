package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SportsMartialArts
import androidx.compose.material.icons.filled.SportsMma
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.game.CombatSimulation
import com.example.system.TiltOutput
import com.example.system.TiltSensorStatus
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.EmeraldOnline
import com.example.ui.theme.ImperialGold
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SolarCrimson
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.roundToInt

@Composable
fun VirtualMovementJoystick(
    opacity: Float,
    onMoveChanged: (Float, Float) -> Unit,
    modifier: Modifier = Modifier,
    tiltMoveX: Float = 0f,
    tiltMoveZ: Float = 0f,
    tiltActive: Boolean = false,
) {
    val outerSize = 122.dp
    val knobSize = 50.dp
    val density = LocalDensity.current
    val maxDragPx = with(density) { 36.dp.toPx() }
    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var isTouching by remember { mutableStateOf(false) }
    val latestOnMoveChanged by rememberUpdatedState(onMoveChanged)

    DisposableEffect(Unit) {
        onDispose {
            if (isTouching) {
                isTouching = false
                latestOnMoveChanged(0f, 0f)
            }
        }
    }

    val displayKnobX = if (isTouching) dragX else (tiltMoveX.coerceIn(-1f, 1f) * maxDragPx)
    val displayKnobY = if (isTouching) dragY else (tiltMoveZ.coerceIn(-1f, 1f) * maxDragPx)
    val ringAccent = when {
        isTouching -> ImperialGold
        tiltActive -> CyberCyan
        else -> CyberCyan.copy(alpha = 0.55f)
    }

    Box(
        modifier = modifier
            .size(outerSize)
            .alpha(opacity.coerceIn(0.45f, 1f))
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        ringAccent.copy(alpha = if (isTouching || tiltActive) 0.24f else 0.16f),
                        ObsidianVoid.copy(alpha = 0.72f),
                    ),
                ),
            )
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = {
                        isTouching = true
                    },
                    onDragEnd = {
                        isTouching = false
                        dragX = 0f
                        dragY = 0f
                        onMoveChanged(0f, 0f)
                    },
                    onDragCancel = {
                        isTouching = false
                        dragX = 0f
                        dragY = 0f
                        onMoveChanged(0f, 0f)
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        isTouching = true
                        var nx = dragX + dragAmount.x
                        var ny = dragY + dragAmount.y
                        val dist = kotlin.math.sqrt(nx * nx + ny * ny)
                        if (dist > maxDragPx && dist > 1e-4f) {
                            nx = (nx / dist) * maxDragPx
                            ny = (ny / dist) * maxDragPx
                        }
                        dragX = nx
                        dragY = ny
                        onMoveChanged(
                            (dragX / maxDragPx).coerceIn(-1f, 1f),
                            (dragY / maxDragPx).coerceIn(-1f, 1f),
                        )
                    },
                )
            }
            .testTag("arena_joystick"),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.size(outerSize),
            color = Color.Transparent,
            shape = CircleShape,
            border = BorderStroke(if (isTouching) 2.dp else 1.5.dp, ringAccent),
        ) {}

        // 4-way directional arrows
        Column(
            modifier = Modifier.size(outerSize).padding(vertical = 8.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("▲", color = CyberCyan.copy(alpha = 0.68f), style = MaterialTheme.typography.labelSmall)
            Text("▼", color = CyberCyan.copy(alpha = 0.68f), style = MaterialTheme.typography.labelSmall)
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("◀", color = CyberCyan.copy(alpha = 0.68f), style = MaterialTheme.typography.labelSmall)
            Text("▶", color = CyberCyan.copy(alpha = 0.68f), style = MaterialTheme.typography.labelSmall)
        }

        Surface(
            modifier = Modifier
                .offset { IntOffset(displayKnobX.roundToInt(), displayKnobY.roundToInt()) }
                .size(knobSize),
            color = ObsidianCard.copy(alpha = 0.94f),
            shape = CircleShape,
            border = BorderStroke(2.dp, if (isTouching) ImperialGold else CyberCyan),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .background(if (isTouching) ImperialGold else CyberCyan, CircleShape),
                )
            }
        }
    }
}

@Composable
fun TiltCalibrationHud(
    tiltOutput: TiltOutput,
    tiltEnabled: Boolean,
    touchOverrideActive: Boolean,
    calibratedFeedbackVisible: Boolean,
    onToggleTilt: () -> Unit,
    onCalibrate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sensorAvailable = tiltOutput.status != TiltSensorStatus.UNAVAILABLE &&
        tiltOutput.status != TiltSensorStatus.PERMISSION_DENIED
    val statusAccent = when {
        touchOverrideActive -> ImperialGold
        tiltOutput.status == TiltSensorStatus.ACTIVE && tiltEnabled -> EmeraldOnline
        !sensorAvailable -> SolarCrimson
        else -> TextSecondary
    }
    val statusText = when {
        touchOverrideActive -> "TOUCH STICK"
        calibratedFeedbackVisible -> "CALIBRATED ✓"
        tiltOutput.status == TiltSensorStatus.ACTIVE && tiltEnabled -> "TILT ACTIVE"
        tiltOutput.status == TiltSensorStatus.UNAVAILABLE -> "NO SENSOR · TOUCH"
        tiltOutput.status == TiltSensorStatus.PERMISSION_DENIED -> "TOUCH ONLY"
        else -> "TILT PAUSED"
    }

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Tilt / Touch mode indicator (tap to toggle when hardware sensor exists)
        Surface(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .then(
                    if (sensorAvailable) {
                        Modifier.clickable(onClick = onToggleTilt)
                    } else {
                        Modifier
                    },
                )
                .testTag("arena_toggle_tilt_button"),
            color = ObsidianVoid.copy(alpha = 0.80f),
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, statusAccent.copy(alpha = 0.7f)),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (sensorAvailable && tiltEnabled && !touchOverrideActive) {
                    // Live mini tilt level bubble reticle
                    val density = LocalDensity.current
                    val bubbleMaxPx = with(density) { 8.dp.toPx() }
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(ObsidianCard)
                            .padding(1.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Surface(
                            modifier = Modifier.size(20.dp),
                            color = Color.Transparent,
                            shape = CircleShape,
                            border = BorderStroke(1.dp, CyberCyan.copy(alpha = 0.45f)),
                        ) {}
                        Box(
                            modifier = Modifier
                                .offset {
                                    IntOffset(
                                        (tiltOutput.moveX * bubbleMaxPx).roundToInt(),
                                        (tiltOutput.moveZ * bubbleMaxPx).roundToInt(),
                                    )
                                }
                                .size(7.dp)
                                .background(statusAccent, CircleShape),
                        )
                    }
                } else {
                    Icon(
                        imageVector = if (sensorAvailable) Icons.Filled.ScreenRotation else Icons.Filled.TouchApp,
                        contentDescription = tiltOutput.status.detail,
                        tint = statusAccent,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = statusAccent,
                )
            }
        }

        // Dedicated 48dp touch-target Calibrate button when sensor is active
        if (sensorAvailable) {
            Surface(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clickable(onClick = onCalibrate)
                    .testTag("arena_calibrate_tilt_button"),
                color = if (calibratedFeedbackVisible) {
                    EmeraldOnline.copy(alpha = 0.24f)
                } else {
                    ObsidianVoid.copy(alpha = 0.80f)
                },
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(
                    1.dp,
                    if (calibratedFeedbackVisible) EmeraldOnline else CyberCyan.copy(alpha = 0.7f),
                ),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Filled.MyLocation,
                        contentDescription = "Calibrate phone tilt neutral position",
                        tint = if (calibratedFeedbackVisible) EmeraldOnline else CyberCyan,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "CAL",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = if (calibratedFeedbackVisible) EmeraldOnline else CyberCyan,
                    )
                }
            }
        }
    }
}

@Composable
fun CombatActionCluster(
    buttonScale: Float,
    hapticsEnabled: Boolean,
    playerEnergy: Int,
    dodgeReady: Boolean,
    onJump: () -> Unit,
    onDodge: () -> Unit,
    onAttack: () -> Unit,
    onKick: () -> Unit,
    onBlockChange: (Boolean) -> Unit,
    onSpecial: () -> Unit,
    onUltimate: () -> Unit,
    modifier: Modifier = Modifier,
    specialCost: Int = CombatSimulation.SPECIAL_COST.toInt(),
    specialCooldownSec: Float = 0f,
    shieldCooldownSec: Float = 0f,
    shieldActive: Boolean = false,
    isAirborne: Boolean = false,
    comboStep: Int = 0,
    chargeProgress: Float = 0f,
    onShield: () -> Unit = {},
    onChargeChange: (Boolean) -> Unit = {},
    onChargedRelease: () -> Unit = {},
) {
    val haptics = LocalHapticFeedback.current
    val base = buttonScale.coerceIn(0.85f, 1.15f)
    val mainSize = (64f * base).dp
    val kickSize = (50f * base).dp.coerceAtLeast(48.dp)
    val secSize = (48f * base).dp.coerceAtLeast(48.dp)
    val specialReady = playerEnergy >= specialCost && specialCooldownSec <= 0.05f
    val ultimateReady = playerEnergy >= CombatSimulation.ULTIMATE_COST.toInt()
    val shieldReady = shieldCooldownSec <= 0.05f && !shieldActive

    fun buzz(strong: Boolean = false) {
        if (hapticsEnabled) {
            runCatching {
                haptics.performHapticFeedback(
                    if (strong) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove,
                )
            }
        }
    }

    // Ergonomic landscape right-thumb fighting-game arc
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        // Upper arc: SHD (Protection Ability), ULT, SPC, JMP
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ActionRoundButton(
                label = when {
                    shieldActive -> "ON"
                    shieldReady -> "SHD"
                    else -> "${kotlin.math.ceil(shieldCooldownSec).toInt()}s"
                },
                icon = Icons.Filled.Shield,
                accent = if (shieldActive) EmeraldOnline else CyberCyan,
                sizeDp = secSize,
                filled = shieldActive,
                enabledVisual = shieldReady || shieldActive,
                testTag = "arena_btn_shield",
                onPress = {
                    if (shieldReady) {
                        buzz(strong = true)
                        onShield()
                    }
                },
            )
            ActionRoundButton(
                label = if (ultimateReady) "ULT" else "$playerEnergy%",
                icon = Icons.Filled.AutoAwesome,
                accent = ImperialGold,
                sizeDp = secSize,
                filled = ultimateReady,
                enabledVisual = ultimateReady,
                testTag = "arena_btn_ultimate",
                onPress = {
                    if (ultimateReady) {
                        buzz(strong = true)
                        onUltimate()
                    }
                },
            )
            ActionRoundButton(
                label = when {
                    specialCooldownSec > 0.05f -> "${kotlin.math.ceil(specialCooldownSec).toInt()}s"
                    specialReady -> "SPC"
                    else -> "${specialCost}%"
                },
                icon = Icons.Filled.Bolt,
                accent = CyberCyan,
                sizeDp = secSize,
                filled = specialReady,
                enabledVisual = specialReady,
                testTag = "arena_btn_special",
                onPress = {
                    if (specialReady) {
                        buzz()
                        onSpecial()
                    }
                },
            )
            ActionRoundButton(
                label = "JMP",
                icon = Icons.Filled.ArrowUpward,
                accent = CyberCyan,
                sizeDp = secSize,
                testTag = "arena_btn_jump",
                onPress = {
                    buzz()
                    onJump()
                },
            )
        }

        // Lower primary row: BLK (hold), DDG (evade), KCK (heavy kick), PNC (tap combo/air, hold charge)
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            HoldBlockButton(
                sizeDp = secSize,
                onBlockChange = { blocking ->
                    if (blocking) buzz()
                    onBlockChange(blocking)
                },
            )
            ActionRoundButton(
                label = "DDG",
                icon = Icons.Filled.DirectionsRun,
                accent = EmeraldOnline,
                sizeDp = secSize,
                enabledVisual = dodgeReady,
                testTag = "arena_btn_dodge",
                onPress = {
                    if (dodgeReady) {
                        buzz()
                        onDodge()
                    }
                },
            )
            ActionRoundButton(
                label = if (isAirborne) "DIVE" else "KCK",
                icon = Icons.Filled.SportsMartialArts,
                accent = ImperialGold,
                sizeDp = kickSize,
                testTag = "arena_btn_kick",
                onPress = {
                    buzz(strong = true)
                    onKick()
                },
            )
            PrimaryChargeAttackButton(
                label = when {
                    chargeProgress > 0.05f -> "CHG"
                    isAirborne -> "AIR"
                    comboStep == 1 -> "C-II"
                    comboStep == 2 -> "FIN"
                    else -> "PNC"
                },
                chargeProgress = chargeProgress,
                sizeDp = mainSize,
                onTapAttack = {
                    buzz(strong = true)
                    onAttack()
                },
                onChargeChange = onChargeChange,
                onChargedRelease = {
                    buzz(strong = true)
                    onChargedRelease()
                },
            )
        }
    }
}

@Composable
private fun PrimaryChargeAttackButton(
    label: String,
    chargeProgress: Float,
    sizeDp: Dp,
    onTapAttack: () -> Unit,
    onChargeChange: (Boolean) -> Unit,
    onChargedRelease: () -> Unit,
) {
    val safeSize = sizeDp.coerceAtLeast(48.dp)
    var pressed by remember { mutableStateOf(false) }
    var charging by remember { mutableStateOf(false) }
    val latestOnTap by rememberUpdatedState(onTapAttack)
    val latestOnChargeChange by rememberUpdatedState(onChargeChange)
    val latestOnChargedRelease by rememberUpdatedState(onChargedRelease)

    DisposableEffect(Unit) {
        onDispose {
            if (charging) {
                charging = false
                latestOnChargeChange(false)
            }
        }
    }

    val scale by animateFloatAsState(
        targetValue = when {
            charging -> 1.04f
            pressed -> 0.90f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 700f),
        label = "primary_attack_scale",
    )

    val borderAccent = when {
        charging || chargeProgress > 0.05f -> ImperialGold
        else -> ImperialGold.copy(alpha = 0.92f)
    }

    Box(
        modifier = Modifier.size(safeSize),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .size(safeSize)
                .scale(scale)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            pressed = true
                            val releasedQuickly = try {
                                kotlinx.coroutines.withTimeoutOrNull(180L) {
                                    tryAwaitRelease()
                                } != null
                            } catch (_: Throwable) {
                                true
                            }
                            if (releasedQuickly) {
                                pressed = false
                                latestOnTap()
                            } else {
                                charging = true
                                latestOnChargeChange(true)
                                tryAwaitRelease()
                                charging = false
                                pressed = false
                                latestOnChargeChange(false)
                                latestOnChargedRelease()
                            }
                        },
                    )
                }
                .testTag("arena_btn_attack"),
            shape = CircleShape,
            color = when {
                charging -> ImperialGold.copy(alpha = 0.94f)
                pressed -> SolarCrimson
                else -> SolarCrimson.copy(alpha = 0.90f)
            },
            border = BorderStroke(
                width = if (charging || pressed) 3.dp else 1.8.dp,
                color = borderAccent,
            ),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.SportsMma,
                    contentDescription = "Attack (tap combo or hold charge)",
                    tint = if (charging) ObsidianVoid else TextPrimary,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = if (charging) "${(chargeProgress * 100f).toInt()}%" else label,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (charging) ObsidianVoid else TextPrimary,
                )
            }
        }
    }
}

@Composable
private fun ActionRoundButton(
    label: String,
    icon: ImageVector,
    accent: Color,
    sizeDp: Dp,
    testTag: String,
    filled: Boolean = false,
    enabledVisual: Boolean = true,
    onPress: () -> Unit,
) {
    val safeSize = sizeDp.coerceAtLeast(48.dp)
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabledVisual) 0.90f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 700f),
        label = "btn_press_scale",
    )

    Surface(
        modifier = Modifier
            .size(safeSize)
            .scale(scale)
            .alpha(if (enabledVisual) 1f else 0.45f)
            .pointerInput(enabledVisual) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        onPress()
                        tryAwaitRelease()
                        pressed = false
                    },
                )
            }
            .testTag(testTag),
        shape = CircleShape,
        color = when {
            filled && pressed && enabledVisual -> accent
            filled && enabledVisual -> accent.copy(alpha = 0.88f)
            pressed && enabledVisual -> accent.copy(alpha = 0.36f)
            else -> ObsidianVoid.copy(alpha = 0.72f)
        },
        border = BorderStroke(
            width = if (pressed && enabledVisual) 2.5.dp else 1.5.dp,
            color = if (filled && enabledVisual) ImperialGold else accent.copy(alpha = if (enabledVisual) 0.85f else 0.35f),
        ),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (enabledVisual) {
                    if (filled && (accent == ImperialGold || accent == EmeraldOnline)) ObsidianVoid else TextPrimary
                } else {
                    TextMuted
                },
                modifier = Modifier.size(if (filled) 22.dp else 18.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (enabledVisual) {
                    if (filled && (accent == ImperialGold || accent == EmeraldOnline)) ObsidianVoid else TextPrimary
                } else {
                    TextMuted
                },
            )
        }
    }
}

@Composable
private fun HoldBlockButton(
    sizeDp: Dp,
    onBlockChange: (Boolean) -> Unit,
) {
    val safeSize = sizeDp.coerceAtLeast(48.dp)
    var holding by remember { mutableStateOf(false) }
    val latestOnBlockChange by rememberUpdatedState(onBlockChange)

    DisposableEffect(Unit) {
        onDispose {
            if (holding) {
                holding = false
                latestOnBlockChange(false)
            }
        }
    }

    val scale by animateFloatAsState(
        targetValue = if (holding) 0.92f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 700f),
        label = "block_press_scale",
    )

    Surface(
        modifier = Modifier
            .size(safeSize)
            .scale(scale)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        holding = true
                        onBlockChange(true)
                        tryAwaitRelease()
                        holding = false
                        onBlockChange(false)
                    },
                )
            }
            .testTag("arena_btn_block"),
        shape = CircleShape,
        color = if (holding) Color(0xFF284166) else ObsidianVoid.copy(alpha = 0.72f),
        border = BorderStroke(
            width = if (holding) 2.5.dp else 1.5.dp,
            color = if (holding) CyberCyan else Color(0xFF7B8FB8),
        ),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Shield,
                contentDescription = "Block",
                tint = if (holding) CyberCyan else TextPrimary,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = "BLK",
                style = MaterialTheme.typography.labelSmall,
                color = if (holding) CyberCyan else TextPrimary,
            )
        }
    }
}
