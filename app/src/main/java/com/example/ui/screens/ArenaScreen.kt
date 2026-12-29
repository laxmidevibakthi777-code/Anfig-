package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.FighterElement
import com.example.data.GameCatalog
import com.example.data.GameSettings
import com.example.engine.ArenaActionCommand
import com.example.engine.ArenaCameraMode
import com.example.engine.ArenaFilamentViewport
import com.example.engine.ArenaInputState
import com.example.engine.ArenaTelemetry
import com.example.game.AnimState
import com.example.game.HitEvent
import com.example.game.HitImpactType
import com.example.game.MatchPhase
import com.example.game.OpponentMode
import androidx.activity.compose.BackHandler
import com.example.multiplayer.OnlineFlowStage
import com.example.multiplayer.OnlineMultiplayerState
import com.example.multiplayer.WsConnectionState
import com.example.system.DeviceSpecs
import com.example.system.TiltSensorStatus
import com.example.system.rememberTiltController
import com.example.ui.components.CombatActionCluster
import com.example.ui.components.CombatEffectsOverlay
import com.example.ui.components.StatusPill
import com.example.ui.components.TiltCalibrationHud
import com.example.ui.components.VirtualMovementJoystick
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.EmeraldOnline
import com.example.ui.theme.ImperialGold
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SolarCrimson
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs

@Composable
fun ArenaScreen(
    settings: GameSettings,
    deviceSpecs: DeviceSpecs,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onToggleTilt: (Boolean) -> Unit = {},
    onlineState: OnlineMultiplayerState? = null,
    onSendOnlineInput: ((Float, Float, Boolean, Boolean, Int, Int, Int, ArenaActionCommand, Int) -> Unit)? = null,
    onRequestRematch: (() -> Unit)? = null,
    onLeaveOnlineMatch: (() -> Unit)? = null,
    initialOpponentMode: OpponentMode = OpponentMode.LOCAL_AI,
) {
    val isOnlineMatch = onlineState != null
    val p1RoomPlayer = onlineState?.currentRoom?.players?.firstOrNull { it.slot == 1 }
    val p2RoomPlayer = onlineState?.currentRoom?.players?.firstOrNull { it.slot == 2 }
    val localSlot = onlineState?.currentRoom?.slotForUid(onlineState.uid) ?: 1

    val p1 = GameCatalog.fighterById(
        if (isOnlineMatch) p1RoomPlayer?.fighterId ?: settings.selectedFighterId else settings.selectedFighterId,
    )
    val availableOpponents = remember(p1.id) {
        GameCatalog.fighters.filter { it.id != p1.id }.ifEmpty { GameCatalog.fighters }
    }
    var opponentIdx by remember(p1.id) { mutableIntStateOf(0) }
    val p2 = if (isOnlineMatch) {
        GameCatalog.fighterById(p2RoomPlayer?.fighterId ?: availableOpponents.first().id)
    } else {
        availableOpponents[opponentIdx % availableOpponents.size]
    }

    val exitMatchAction: () -> Unit = {
        if (isOnlineMatch) {
            onLeaveOnlineMatch?.invoke() ?: onBack()
        } else {
            onBack()
        }
    }

    BackHandler(enabled = isOnlineMatch) {
        exitMatchAction()
    }

    var cameraMode by remember { mutableStateOf(ArenaCameraMode.FIGHT) }
    var opponentMode by remember(initialOpponentMode) { mutableStateOf(initialOpponentMode) }
    var inputState by remember { mutableStateOf(ArenaInputState()) }
    var telemetry by remember { mutableStateOf(ArenaTelemetry()) }
    var arenaReady by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var jumpToken by remember { mutableIntStateOf(0) }
    var dodgeToken by remember { mutableIntStateOf(0) }
    var shieldToken by remember { mutableIntStateOf(0) }
    var actionToken by remember { mutableIntStateOf(0) }
    var rematchToken by remember { mutableIntStateOf(0) }
    var retryToken by remember { mutableIntStateOf(0) }

    var touchMoveX by remember { mutableFloatStateOf(0f) }
    var touchMoveZ by remember { mutableFloatStateOf(0f) }
    var calibrationToken by remember { mutableIntStateOf(0) }
    var calibratedFeedbackVisible by remember { mutableStateOf(false) }
    var orbitYawDeg by remember { mutableFloatStateOf(0f) }
    var orbitPitchDeg by remember { mutableFloatStateOf(0f) }

    var activeHitBanner by remember { mutableStateOf<HitEvent?>(null) }
    var flashColor by remember { mutableStateOf(Color.Transparent) }

    val hud = telemetry.hud
    val effectiveMatchPhase = when {
        isOnlineMatch && onlineState.stage == OnlineFlowStage.MATCH_STARTING -> MatchPhase.FIGHTING
        isOnlineMatch && onlineState.matchResult != null -> {
            when (onlineState.matchResult.winnerSlot) {
                localSlot -> MatchPhase.VICTORY
                0 -> MatchPhase.DRAW
                else -> MatchPhase.DEFEAT
            }
        }
        isOnlineMatch && hud.matchPhase != MatchPhase.FIGHTING -> {
            when (hud.matchPhase) {
                MatchPhase.VICTORY -> if (localSlot == 2) MatchPhase.DEFEAT else MatchPhase.VICTORY
                MatchPhase.DEFEAT -> if (localSlot == 2) MatchPhase.VICTORY else MatchPhase.DEFEAT
                else -> hud.matchPhase
            }
        }
        else -> hud.matchPhase
    }
    val controlsActive = effectiveMatchPhase == MatchPhase.FIGHTING &&
        (!isOnlineMatch || onlineState.stage == OnlineFlowStage.IN_MATCH)

    val tiltOutput = rememberTiltController(
        enabled = settings.tiltMovementEnabled && controlsActive,
        sensitivity = settings.tiltSensitivity,
        calibrationToken = calibrationToken,
    )
    val touchOverrideActive = abs(touchMoveX) > 0.02f || abs(touchMoveZ) > 0.02f
    val effectiveMoveX = if (touchOverrideActive) touchMoveX else tiltOutput.moveX
    val effectiveMoveZ = if (touchOverrideActive) touchMoveZ else tiltOutput.moveZ

    LaunchedEffect(onlineState?.stage) {
        if (isOnlineMatch && onlineState.stage == OnlineFlowStage.MATCH_STARTING) {
            jumpToken = 0
            dodgeToken = 0
            shieldToken = 0
            actionToken = 0
            touchMoveX = 0f
            touchMoveZ = 0f
            inputState = ArenaInputState(cameraOrbitYawDeg = orbitYawDeg, cameraOrbitPitchDeg = orbitPitchDeg)
            rematchToken++
        }
    }

    LaunchedEffect(calibrationToken) {
        if (calibrationToken > 0) {
            calibratedFeedbackVisible = true
            delay(1500)
            calibratedFeedbackVisible = false
        }
    }

    LaunchedEffect(effectiveMoveX, effectiveMoveZ, orbitYawDeg, orbitPitchDeg, controlsActive) {
        inputState = if (!controlsActive) {
            inputState.copy(
                moveX = 0f,
                moveZ = 0f,
                isBlocking = false,
                cameraOrbitYawDeg = orbitYawDeg,
                cameraOrbitPitchDeg = orbitPitchDeg,
            )
        } else {
            inputState.copy(
                moveX = effectiveMoveX,
                moveZ = effectiveMoveZ,
                cameraOrbitYawDeg = orbitYawDeg,
                cameraOrbitPitchDeg = orbitPitchDeg,
            )
        }
    }

    LaunchedEffect(hud.lastHitEvent?.id) {
        val evt = hud.lastHitEvent ?: return@LaunchedEffect
        activeHitBanner = evt
        flashColor = when (evt.type) {
            HitImpactType.ULTIMATE, HitImpactType.KO -> ImperialGold.copy(alpha = 0.24f)
            HitImpactType.SPECIAL -> CyberCyan.copy(alpha = 0.16f)
            HitImpactType.CHARGED -> Color(0xFFFF8F36).copy(alpha = 0.22f)
            HitImpactType.AERIAL -> CyberCyan.copy(alpha = 0.18f)
            HitImpactType.KICK -> ImperialGold.copy(alpha = 0.16f)
            HitImpactType.SHIELD_BLOCK -> CyberCyan.copy(alpha = 0.18f)
            HitImpactType.DODGED -> EmeraldOnline.copy(alpha = 0.12f)
            HitImpactType.BLOCKED -> CyberCyan.copy(alpha = 0.10f)
            HitImpactType.NORMAL -> SolarCrimson.copy(alpha = 0.14f)
        }
        delay(100)
        flashColor = Color.Transparent
        delay(680)
        if (activeHitBanner?.id == evt.id) activeHitBanner = null
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianVoid),
    ) {
        // Live multi-asset Filament 3D Battle Arena (edge-to-edge under cutouts)
        if (errorMsg == null && deviceSpecs.supportsFilamentGles3) {
            key(retryToken, p1.id, p2.id) {
                ArenaFilamentViewport(
                    player1AssetPath = p1.rigAssetPath,
                    player2AssetPath = p2.rigAssetPath,
                    p1FighterId = p1.id,
                    p2FighterId = p2.id,
                    settings = settings,
                    cameraMode = cameraMode,
                    opponentMode = opponentMode,
                    inputState = inputState,
                    rematchToken = rematchToken,
                    onTelemetry = { telemetry = it },
                    onReady = { arenaReady = true },
                    onError = { errorMsg = it },
                    onlineSnapshot = onlineState?.matchSnapshot,
                    localSlot = localSlot,
                    onOnlineInput = onSendOnlineInput,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        // Interactive arena camera drag-to-orbit & double-tap reset surface (under HUD controls)
        if (controlsActive && errorMsg == null && deviceSpecs.supportsFilamentGles3) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            orbitYawDeg = ((orbitYawDeg - dragAmount.x * 0.26f + 180f).mod(360f)) - 180f
                            orbitPitchDeg = (orbitPitchDeg + dragAmount.y * 0.16f).coerceIn(-12f, 26f)
                        }
                    }
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = {
                                orbitYawDeg = 0f
                                orbitPitchDeg = 0f
                            },
                        )
                    }
                    .testTag("arena_camera_drag_surface"),
            )
        }

        // Mobile-optimized Anime Combat VFX Overlay (slashes, shields, charge aura, shockwaves)
        CombatEffectsOverlay(
            hud = hud,
            batterySaver = settings.batterySaver,
            modifier = Modifier.fillMaxSize(),
        )

        // Subtle screen-edge impact pulse (never obscures center fighters)
        if (flashColor != Color.Transparent) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(Color.Transparent, Color.Transparent, flashColor),
                        ),
                    ),
            )
        }

        // Loading indicator with official game emblem
        if (!arenaReady && errorMsg == null && deviceSpecs.supportsFilamentGles3) {
            val logoPreviewPainter = if (LocalInspectionMode.current) {
                painterResource(R.drawable.img_game_logo_1798550438696)
            } else {
                null
            }
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Surface(
                    modifier = Modifier.size(80.dp),
                    shape = CircleShape,
                    color = Color(0xFF000813),
                    border = BorderStroke(
                        width = 1.5.dp,
                        brush = Brush.linearGradient(listOf(ImperialGold, SolarCrimson, CyberCyan)),
                    ),
                ) {
                    AsyncImage(
                        model = R.drawable.img_game_logo_1798550438696,
                        contentDescription = stringResource(R.string.game_logo_cd),
                        placeholder = logoPreviewPainter,
                        error = logoPreviewPainter,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape),
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                CircularProgressIndicator(color = CyberCyan, modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "LOADING SAKURA SKY CITADEL…",
                    style = MaterialTheme.typography.labelMedium,
                    color = CyberCyan,
                )
            }
        }

        // Error card
        if (errorMsg != null || !deviceSpecs.supportsFilamentGles3) {
            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
                color = ObsidianCard,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, SolarCrimson.copy(alpha = 0.6f)),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(Icons.Filled.ErrorOutline, null, tint = SolarCrimson, modifier = Modifier.size(34.dp))
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = if (!deviceSpecs.supportsFilamentGles3) "OpenGL ES 3.0+ Required" else "3D Arena Error",
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = errorMsg ?: "Detected OpenGL ES ${deviceSpecs.glEsVersionText}.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (deviceSpecs.supportsFilamentGles3) {
                            Button(
                                onClick = {
                                    errorMsg = null
                                    arenaReady = false
                                    jumpToken = 0
                                    dodgeToken = 0
                                    shieldToken = 0
                                    actionToken = 0
                                    inputState = ArenaInputState()
                                    retryToken++
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = CyberCyan),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("arena_retry_button"),
                            ) {
                                Icon(Icons.Filled.Replay, contentDescription = null, tint = ObsidianVoid, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("RETRY", style = MaterialTheme.typography.labelLarge, color = ObsidianVoid)
                            }
                        }
                        OutlinedButton(
                            onClick = exitMatchAction,
                            border = BorderStroke(1.dp, ObsidianBorder),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("arena_error_back_button"),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("BACK", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                        }
                    }
                }
            }
        }

        // Premium Landscape Top Battle HUD (respects display cutouts & keeps center clear)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        0.0f to ObsidianVoid.copy(alpha = 0.84f),
                        0.72f to ObsidianVoid.copy(alpha = 0.35f),
                        1.0f to Color.Transparent,
                    ),
                )
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 14.dp, vertical = 6.dp)
                .align(Alignment.TopCenter),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Top-Left: Player 1 Health + Energy Cluster
                FighterGaugeCluster(
                    tag = if (isOnlineMatch) (if (localSlot == 1) "YOU" else "P1") else "P1",
                    name = if (isOnlineMatch) {
                        p1RoomPlayer?.callsign?.ifBlank { p1.name } ?: p1.name
                    } else {
                        p1.name
                    },
                    hp = hud.p1Hp,
                    maxHp = hud.p1MaxHp,
                    energy = hud.p1Energy,
                    barColor = when (p1.element) {
                        FighterElement.SOLAR -> Color(0xFFFF5A36)
                        FighterElement.FROST -> Color(0xFF7FD9FF)
                        FighterElement.STORM -> CyberCyan
                    },
                    reverseAlign = false,
                    dodgeReady = if (!isOnlineMatch || localSlot == 1) hud.p1DodgeReady else null,
                    modifier = Modifier.weight(1f),
                )

                // Top-Center: Compact Angled Round Timer + Utility Micro-Row
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Surface(
                        color = ObsidianVoid.copy(alpha = 0.92f),
                        shape = CutCornerShape(8.dp),
                        border = BorderStroke(
                            1.5.dp,
                            if (hud.roundTimeSec <= 15) SolarCrimson else ImperialGold,
                        ),
                        modifier = Modifier.width(62.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = String.format(Locale.US, "%02d", hud.roundTimeSec),
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = if (hud.roundTimeSec <= 15) SolarCrimson else TextPrimary,
                            )
                            Text(
                                text = if (isOnlineMatch) "LIVE" else "TIME",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                                color = if (isOnlineMatch) EmeraldOnline else TextMuted,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = exitMatchAction,
                            modifier = Modifier.testTag("arena_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.action_back),
                                tint = TextPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        if (!isOnlineMatch) {
                            Surface(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clickable {
                                        opponentMode = if (opponentMode == OpponentMode.LOCAL_AI) {
                                            OpponentMode.DUMMY
                                        } else {
                                            OpponentMode.LOCAL_AI
                                        }
                                    }
                                    .testTag("arena_opponent_mode_button"),
                                color = ObsidianCard.copy(alpha = 0.88f),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, ImperialGold.copy(alpha = 0.55f)),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(Icons.Filled.SmartToy, contentDescription = "Toggle AI or Dummy", tint = ImperialGold, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        if (opponentMode == OpponentMode.LOCAL_AI) "AI" else "DMY",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ImperialGold,
                                    )
                                }
                            }
                        } else {
                            val rttLabel = onlineState.telemetry.rttMs?.let { "$it ms" }
                                ?: if (onlineState.telemetry.state == WsConnectionState.RECONNECTING) "RECON…" else "ONLINE"
                            val rttTint = if (onlineState.telemetry.state == WsConnectionState.RECONNECTING) {
                                ImperialGold
                            } else {
                                EmeraldOnline
                            }
                            StatusPill(label = rttLabel, accentColor = rttTint)
                        }
                        Surface(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clickable {
                                    cameraMode = when (cameraMode) {
                                        ArenaCameraMode.FIGHT -> ArenaCameraMode.CHASE
                                        ArenaCameraMode.CHASE -> ArenaCameraMode.OVERVIEW
                                        ArenaCameraMode.OVERVIEW -> ArenaCameraMode.FIGHT
                                    }
                                }
                                .testTag("arena_camera_mode_button"),
                            color = ObsidianCard.copy(alpha = 0.88f),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, CyberCyan.copy(alpha = 0.55f)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Filled.Videocam, contentDescription = "Toggle camera mode", tint = CyberCyan, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    cameraMode.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CyberCyan,
                                )
                            }
                        }
                        if (abs(orbitYawDeg) > 1.5f || abs(orbitPitchDeg) > 1.5f) {
                            Surface(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clickable {
                                        orbitYawDeg = 0f
                                        orbitPitchDeg = 0f
                                    }
                                    .testTag("arena_reset_camera_button"),
                                color = ObsidianCard.copy(alpha = 0.88f),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, EmeraldOnline.copy(alpha = 0.6f)),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.CenterFocusStrong,
                                        contentDescription = "Reset camera angle",
                                        tint = EmeraldOnline,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        text = "RST",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = EmeraldOnline,
                                    )
                                }
                            }
                        }
                        if (!isOnlineMatch && availableOpponents.size > 1) {
                            Surface(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clickable {
                                        arenaReady = false
                                        jumpToken = 0
                                        dodgeToken = 0
                                        shieldToken = 0
                                        actionToken = 0
                                        touchMoveX = 0f
                                        touchMoveZ = 0f
                                        inputState = ArenaInputState()
                                        opponentIdx = (opponentIdx + 1) % availableOpponents.size
                                    }
                                    .testTag("arena_cycle_opponent_button"),
                                color = ObsidianCard.copy(alpha = 0.88f),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, SolarCrimson.copy(alpha = 0.55f)),
                            ) {
                                Text(
                                    text = "VS ${p2.name}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextPrimary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }
                }

                // Top-Right: Opponent Health + Energy Cluster
                FighterGaugeCluster(
                    tag = if (isOnlineMatch) {
                        if (localSlot == 2) "YOU" else "P2"
                    } else if (opponentMode == OpponentMode.LOCAL_AI) {
                        "AI"
                    } else {
                        "DUMMY"
                    },
                    name = if (isOnlineMatch) {
                        p2RoomPlayer?.callsign?.ifBlank { p2.name } ?: p2.name
                    } else {
                        p2.name
                    },
                    hp = hud.p2Hp,
                    maxHp = hud.p2MaxHp,
                    energy = hud.p2Energy,
                    barColor = when (p2.element) {
                        FighterElement.SOLAR -> Color(0xFFFF5A36)
                        FighterElement.FROST -> Color(0xFF7FD9FF)
                        FighterElement.STORM -> CyberCyan
                    },
                    reverseAlign = true,
                    dodgeReady = if (isOnlineMatch && localSlot == 2) hud.p1DodgeReady else null,
                    modifier = Modifier.weight(1f),
                )
            }

            // Minimal edge-tucked HUD row: combo counter, optional FPS telemetry, and active ability states (sky & pagoda remain clear)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AnimatedVisibility(
                        visible = hud.p1Combo >= 2,
                        enter = scaleIn() + fadeIn(),
                        exit = fadeOut(),
                    ) {
                        StatusPill(label = "${hud.p1Combo} HIT COMBO!", accentColor = ImperialGold)
                    }
                    if (telemetry.fps > 0 && settings.showPerformanceHud) {
                        StatusPill(
                            label = "${telemetry.fps} FPS · ${String.format(Locale.US, "%.1f", telemetry.frameTimeMs)} ms",
                            accentColor = EmeraldOnline,
                        )
                    }
                }
                val isLocalP2 = isOnlineMatch && localSlot == 2
                val localEnergy = if (isLocalP2) hud.p2Energy else hud.p1Energy
                val localShieldActive = if (isLocalP2) hud.p2ShieldActive else hud.p1ShieldActive
                val localCharge = if (isLocalP2) hud.p2ChargeProgress else hud.p1ChargeProgress
                val localProfile = if (isLocalP2) p2.combatProfile else p1.combatProfile
                val activeCue: Pair<String, Color>? = when {
                    localCharge > 0.05f -> "CHARGING ${(localCharge * 100).toInt()}%" to Color(0xFFFF9B3D)
                    localShieldActive -> "${localProfile.shieldName.uppercase()} ON" to CyberCyan
                    localEnergy >= 100 -> "ULTIMATE READY" to ImperialGold
                    else -> null
                }
                if (activeCue != null) {
                    StatusPill(label = activeCue.first, accentColor = activeCue.second)
                }
            }
            // Opponent connection / reconnect status notice during live online play
            val opponentNotice = onlineState?.opponentStatusNotice
            if (isOnlineMatch && !opponentNotice.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Surface(
                        color = ImperialGold.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, ImperialGold.copy(alpha = 0.7f)),
                        modifier = Modifier.testTag("online_opponent_notice_banner"),
                    ) {
                        Text(
                            text = opponentNotice,
                            style = MaterialTheme.typography.labelMedium,
                            color = ImperialGold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        )
                    }
                }
            }
            // Rematch countdown banner when server transitions into MATCH_STARTING
            if (isOnlineMatch && onlineState.stage == OnlineFlowStage.MATCH_STARTING) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Surface(
                        color = ObsidianVoid.copy(alpha = 0.86f),
                        shape = CutCornerShape(8.dp),
                        border = BorderStroke(1.5.dp, CyberCyan),
                        modifier = Modifier.testTag("online_rematch_countdown_banner"),
                    ) {
                        Text(
                            text = "REMATCH STARTING IN ${onlineState.countdownSec}…",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = CyberCyan,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                    }
                }
            }
            // Upper-center floating combat callout directly beneath utility row (no overlap on short phones)
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.TopCenter,
            ) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = activeHitBanner != null && controlsActive,
                    enter = scaleIn(tween(100)) + fadeIn(tween(80)),
                    exit = fadeOut(tween(220)),
                ) {
                    activeHitBanner?.let { hit ->
                        val (label, accent) = when (hit.type) {
                            HitImpactType.ULTIMATE -> "ULTIMATE! -${hit.damage}" to ImperialGold
                            HitImpactType.CHARGED -> "CHARGED! -${hit.damage}" to Color(0xFFFF9B3D)
                            HitImpactType.SPECIAL -> "SPECIAL! -${hit.damage}" to CyberCyan
                            HitImpactType.AERIAL -> "AIR STRIKE! -${hit.damage}" to CyberCyan
                            HitImpactType.KICK -> "KICK! -${hit.damage}" to ImperialGold
                            HitImpactType.SHIELD_BLOCK ->
                                (if (hit.damage > 0) "AEGIS GUARD -${hit.damage}" else "AEGIS PARRY!") to CyberCyan
                            HitImpactType.DODGED -> "EVADE!" to EmeraldOnline
                            HitImpactType.BLOCKED -> "GUARD -${hit.damage}" to Color(0xFF9FB2D9)
                            HitImpactType.KO -> "K.O.!" to SolarCrimson
                            HitImpactType.NORMAL -> "-${hit.damage}" to SolarCrimson
                        }
                        Surface(
                            color = ObsidianVoid.copy(alpha = 0.78f),
                            shape = CutCornerShape(8.dp),
                            border = BorderStroke(1.5.dp, accent),
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = accent,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
            }
        }

        // Bottom-Left Tilt + Joystick & Bottom-Right Ergonomic Action Cluster (hidden on results)
        if (controlsActive) {
            val isLocalP2 = isOnlineMatch && localSlot == 2
            val localEnergy = if (isLocalP2) hud.p2Energy else hud.p1Energy
            val localProfile = if (isLocalP2) p2.combatProfile else p1.combatProfile
            val localAnimState = if (isLocalP2) hud.p2AnimState else hud.p1AnimState
            val localShieldActive = if (isLocalP2) hud.p2ShieldActive else hud.p1ShieldActive
            val localChargeProgress = if (isLocalP2) hud.p2ChargeProgress else hud.p1ChargeProgress

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalAlignment = Alignment.Start,
                ) {
                    TiltCalibrationHud(
                        tiltOutput = tiltOutput,
                        tiltEnabled = settings.tiltMovementEnabled,
                        touchOverrideActive = touchOverrideActive,
                        calibratedFeedbackVisible = calibratedFeedbackVisible,
                        onToggleTilt = { onToggleTilt(!settings.tiltMovementEnabled) },
                        onCalibrate = { calibrationToken++ },
                    )
                    VirtualMovementJoystick(
                        opacity = settings.joystickOpacity,
                        tiltMoveX = tiltOutput.moveX,
                        tiltMoveZ = tiltOutput.moveZ,
                        tiltActive = settings.tiltMovementEnabled &&
                            tiltOutput.status == TiltSensorStatus.ACTIVE &&
                            (abs(tiltOutput.moveX) > 0.05f || abs(tiltOutput.moveZ) > 0.05f),
                        onMoveChanged = { mx, mz ->
                            touchMoveX = mx
                            touchMoveZ = mz
                        },
                    )
                }

                CombatActionCluster(
                    buttonScale = settings.buttonScale.multiplier,
                    hapticsEnabled = settings.hapticsEnabled,
                    playerEnergy = localEnergy,
                    specialCost = localProfile.specialCost.toInt(),
                    specialCooldownSec = hud.p1SpecialCooldownSec,
                    dodgeReady = hud.p1DodgeReady,
                    shieldCooldownSec = hud.p1ShieldCooldownSec,
                    shieldActive = localShieldActive,
                    isAirborne = localAnimState == AnimState.JUMP || localAnimState == AnimState.FALL,
                    comboStep = hud.p1ComboStep,
                    chargeProgress = localChargeProgress,
                    onJump = {
                        jumpToken++
                        inputState = inputState.copy(jumpToken = jumpToken)
                    },
                    onDodge = {
                        dodgeToken++
                        inputState = inputState.copy(dodgeToken = dodgeToken)
                    },
                    onShield = {
                        shieldToken++
                        actionToken++
                        inputState = inputState.copy(
                            shieldToken = shieldToken,
                            actionCommand = ArenaActionCommand.SHIELD,
                            actionToken = actionToken,
                        )
                    },
                    onAttack = {
                        actionToken++
                        inputState = inputState.copy(
                            isChargingAttack = false,
                            actionCommand = ArenaActionCommand.ATTACK,
                            actionToken = actionToken,
                        )
                    },
                    onChargeChange = { charging ->
                        inputState = inputState.copy(isChargingAttack = charging)
                    },
                    onChargedRelease = {
                        actionToken++
                        inputState = inputState.copy(
                            isChargingAttack = false,
                            actionCommand = ArenaActionCommand.CHARGED_RELEASE,
                            actionToken = actionToken,
                        )
                    },
                    onKick = {
                        actionToken++
                        inputState = inputState.copy(
                            actionCommand = ArenaActionCommand.KICK,
                            actionToken = actionToken,
                        )
                    },
                    onBlockChange = { blocking ->
                        inputState = inputState.copy(isBlocking = blocking)
                    },
                    onSpecial = {
                        actionToken++
                        inputState = inputState.copy(
                            actionCommand = ArenaActionCommand.SPECIAL,
                            actionToken = actionToken,
                        )
                    },
                    onUltimate = {
                        actionToken++
                        inputState = inputState.copy(
                            actionCommand = ArenaActionCommand.ULTIMATE,
                            actionToken = actionToken,
                        )
                    },
                )
            }
        }

        // Compact Widescreen Landscape Victory / Defeat / Draw Overlay
        AnimatedVisibility(
            visible = effectiveMatchPhase != MatchPhase.FIGHTING,
            enter = fadeIn(tween(240)) + scaleIn(tween(240)),
            exit = fadeOut(tween(150)),
            modifier = Modifier.fillMaxSize(),
        ) {
            val (headline, accent) = when (effectiveMatchPhase) {
                MatchPhase.VICTORY -> "VICTORY" to ImperialGold
                MatchPhase.DEFEAT -> "DEFEAT" to SolarCrimson
                else -> "DRAW" to CyberCyan
            }
            val onlineRes = onlineState?.matchResult
            val resultReasonText = when {
                isOnlineMatch && onlineRes != null -> {
                    val winnerNote = onlineRes.winnerCallsign?.let { " · $it" } ?: ""
                    "ONLINE ${onlineRes.reason}$winnerNote"
                }
                isOnlineMatch -> "ONLINE MATCH COMPLETE"
                else -> "MATCH COMPLETE · ${opponentMode.label}"
            }
            val shownHp = when {
                isOnlineMatch && onlineRes != null -> if (localSlot == 2) onlineRes.p2Hp else onlineRes.p1Hp
                isOnlineMatch && localSlot == 2 -> hud.p2Hp
                else -> hud.p1Hp
            }
            val shownCombo = when {
                isOnlineMatch && onlineRes != null -> if (localSlot == 2) onlineRes.p2MaxCombo else onlineRes.p1MaxCombo
                else -> hud.p1MaxCombo
            }
            val shownDuration = if (isOnlineMatch && onlineRes != null) onlineRes.durationSec else hud.elapsedTimeSec
            val localVotedRematch = isOnlineMatch &&
                onlineState.currentRoom?.players?.firstOrNull { it.slot == localSlot }?.wantsRematch == true
            val opponentPresentForRematch = !isOnlineMatch || (
                onlineRes?.reason != "OPPONENT_FORFEIT" &&
                    (onlineState.currentRoom?.players?.size ?: 0) >= 2
                )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ObsidianVoid.copy(alpha = 0.78f))
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(20.dp),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    color = ObsidianCard,
                    shape = CutCornerShape(topStart = 20.dp, bottomEnd = 20.dp, topEnd = 6.dp, bottomStart = 6.dp),
                    border = BorderStroke(2.dp, accent),
                    modifier = Modifier.fillMaxWidth().widthIn(max = 560.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(24.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.Start,
                        ) {
                            StatusPill(label = resultReasonText, accentColor = accent)
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = headline,
                                style = MaterialTheme.typography.displayLarge.copy(fontSize = 38.sp),
                                color = accent,
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(18.dp),
                            ) {
                                ResultStat("HP", "$shownHp")
                                ResultStat("COMBO", "$shownCombo")
                                ResultStat("TIME", String.format(Locale.US, "%.1fs", shownDuration))
                            }
                        }

                        Column(
                            modifier = Modifier.width(180.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Button(
                                onClick = {
                                    jumpToken = 0
                                    dodgeToken = 0
                                    shieldToken = 0
                                    actionToken = 0
                                    touchMoveX = 0f
                                    touchMoveZ = 0f
                                    inputState = ArenaInputState(
                                        cameraOrbitYawDeg = orbitYawDeg,
                                        cameraOrbitPitchDeg = orbitPitchDeg,
                                    )
                                    if (isOnlineMatch) {
                                        onRequestRematch?.invoke()
                                    } else {
                                        rematchToken++
                                    }
                                },
                                enabled = opponentPresentForRematch && !localVotedRematch,
                                colors = ButtonDefaults.buttonColors(containerColor = accent),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("arena_rematch_button"),
                            ) {
                                Icon(Icons.Filled.Replay, null, tint = ObsidianVoid, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = when {
                                        !opponentPresentForRematch -> "OPP. LEFT"
                                        localVotedRematch -> "VOTED ✓"
                                        else -> "REMATCH"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = ObsidianVoid,
                                )
                            }
                            OutlinedButton(
                                onClick = exitMatchAction,
                                border = BorderStroke(1.dp, ObsidianBorder),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("arena_exit_button"),
                            ) {
                                Icon(Icons.Filled.Home, null, tint = TextPrimary, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (isOnlineMatch) "LOBBY" else "MENU",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = TextPrimary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FighterGaugeCluster(
    tag: String,
    name: String,
    hp: Int,
    maxHp: Int,
    energy: Int,
    barColor: Color,
    reverseAlign: Boolean,
    modifier: Modifier = Modifier,
    dodgeReady: Boolean? = null,
) {
    val hpFrac = (hp.toFloat() / maxHp.coerceAtLeast(1)).coerceIn(0f, 1f)
    val trailFrac by animateFloatAsState(
        targetValue = hpFrac,
        animationSpec = tween(durationMillis = 520),
        label = "hp_trail",
    )
    val energyFrac = (energy / 100f).coerceIn(0f, 1f)
    val alignment = if (reverseAlign) Alignment.End else Alignment.Start
    val barAlign = if (reverseAlign) Alignment.CenterEnd else Alignment.CenterStart

    Column(modifier = modifier, horizontalAlignment = alignment) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!reverseAlign) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = barColor.copy(alpha = 0.22f),
                        shape = RoundedCornerShape(4.dp),
                        border = BorderStroke(1.dp, barColor.copy(alpha = 0.7f)),
                    ) {
                        Text(
                            tag,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                            color = barColor,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                    }
                    Text(name, style = MaterialTheme.typography.titleSmall, color = TextPrimary, maxLines = 1)
                }
                Text("$hp", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
            } else {
                Text("$hp", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, style = MaterialTheme.typography.titleSmall, color = TextPrimary, maxLines = 1)
                    Surface(
                        color = barColor.copy(alpha = 0.22f),
                        shape = RoundedCornerShape(4.dp),
                        border = BorderStroke(1.dp, barColor.copy(alpha = 0.7f)),
                    ) {
                        Text(
                            tag,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                            color = barColor,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(3.dp))
        // Angled Fighting-Game Health Bar with Delayed Damage Trail
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(ObsidianVoid.copy(alpha = 0.88f)),
            contentAlignment = barAlign,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(trailFrac)
                    .fillMaxHeight()
                    .background(Color.White.copy(alpha = 0.72f)),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(hpFrac)
                    .fillMaxHeight()
                    .background(if (hpFrac <= 0.25f) SolarCrimson else barColor),
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        // Energy / Ultimate Meter + optional Dodge ready micro indicator
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (reverseAlign) Arrangement.End else Arrangement.Start,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.72f)
                    .height(6.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(ObsidianVoid.copy(alpha = 0.82f)),
                contentAlignment = barAlign,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(energyFrac)
                        .fillMaxHeight()
                        .background(if (energy >= 100) ImperialGold else CyberCyan),
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (energy >= 100) "ULT" else "$energy%",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                color = if (energy >= 100) ImperialGold else TextMuted,
            )
            if (dodgeReady != null) {
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (dodgeReady) "EVD" else "···",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    color = if (dodgeReady) EmeraldOnline else TextMuted,
                )
            }
        }
    }
}

@Composable
private fun ResultStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = TextMuted)
        Spacer(modifier = Modifier.height(1.dp))
        Text(value, style = MaterialTheme.typography.titleLarge, color = TextPrimary)
    }
}
