package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.auth.GoogleSignInButton
import com.example.data.GameCatalog
import com.example.data.GameSettings
import com.example.multiplayer.OnlineFlowStage
import com.example.multiplayer.WsConnectionState
import com.example.system.NetworkStatus
import com.example.ui.components.GamingPanel
import com.example.ui.components.LobbyPlayerSlotCard
import com.example.ui.components.ScreenTopBar
import com.example.ui.components.SectionHeader
import com.example.ui.components.ServerConnectionStatusBar
import com.example.ui.components.ServerRoomCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.EmeraldOnline
import com.example.ui.theme.ImperialGold
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SolarCrimson
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.MultiplayerUiState

@Composable
fun OnlineReadinessScreen(
    settings: GameSettings,
    networkStatus: NetworkStatus,
    multiplayerState: MultiplayerUiState,
    onSignInClick: (android.content.Context) -> Unit,
    onSignOutClick: () -> Unit,
    onEnsureConnected: () -> Unit,
    onRetryConnection: () -> Unit,
    onQuickMatch: () -> Unit,
    onCancelQuickMatch: () -> Unit,
    onCreateRoom: (isPrivate: Boolean) -> Unit,
    onRoomCodeChange: (String) -> Unit,
    onJoinByCode: () -> Unit,
    onJoinOpenRoom: (String) -> Unit,
    onRefreshRooms: () -> Unit,
    onToggleReady: (Boolean) -> Unit,
    onLeaveRoom: () -> Unit,
    onEnterOnlineArena: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val user = multiplayerState.authUser
    val online = multiplayerState.onlineState
    val isServerConnected = online.telemetry.state == WsConnectionState.CONNECTED
    val fighter = GameCatalog.fighterById(settings.selectedFighterId)

    val scrollState = rememberScrollState()
    LaunchedEffect(Unit, online.stage, user?.uid) {
        scrollState.scrollTo(0)
    }

    LaunchedEffect(user?.uid) {
        if (user != null) {
            onEnsureConnected()
        }
    }

    LaunchedEffect(online.stage) {
        if (online.stage == OnlineFlowStage.IN_MATCH) {
            onEnterOnlineArena()
        }
    }

    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_online_bg_1798510889037)
    } else {
        null
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianVoid),
    ) {
        AsyncImage(
            model = R.drawable.img_online_bg_1798510889037,
            contentDescription = null,
            placeholder = previewPainter,
            error = previewPainter,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to ObsidianVoid.copy(alpha = 0.88f),
                        0.5f to ObsidianVoid.copy(alpha = 0.80f),
                        1.0f to ObsidianVoid.copy(alpha = 0.94f),
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 1040.dp),
            ) {
                ScreenTopBar(
                    title = stringResource(R.string.online_title),
                    subtitle = "${settings.selectedRegion.displayName} · 1v1 Authoritative Multiplayer",
                    onBack = onBack,
                    trailingContent = {
                        StatusPill(
                            label = if (networkStatus.isConnected) networkStatus.transportLabel.uppercase() else "OFFLINE",
                            accentColor = if (networkStatus.isConnected) EmeraldOnline else SolarCrimson,
                        )
                    },
                )
            }

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(scrollState),
                contentAlignment = Alignment.TopCenter,
            ) {
                val twoColumns = maxWidth >= 600.dp
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 1040.dp)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    if (user == null) {
                        GamingPanel(borderColor = CyberCyan.copy(alpha = 0.55f)) {
                            StatusPill(label = "SIGN IN REQUIRED", accentColor = ImperialGold)
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Sign in with Google to connect to live multiplayer servers in ${settings.selectedRegion.displayName}.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            GoogleSignInButton(
                                isLoading = multiplayerState.authBusy,
                                onClick = { onSignInClick(context) },
                                testTag = "online_google_sign_in_button",
                            )
                            multiplayerState.authError?.let { err ->
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(text = err, style = MaterialTheme.typography.bodySmall, color = SolarCrimson)
                            }
                        }
                    } else {
                        // Server Connection & Active Fighter Strip
                        ServerConnectionStatusBar(
                            telemetry = online.telemetry,
                            onRetry = onRetryConnection,
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        GamingPanel(borderColor = ObsidianBorder) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = multiplayerState.cloudProfile?.callsign ?: settings.playerCallsign,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = TextPrimary,
                                    )
                                    Text(
                                        text = "${fighter.name} · ${settings.selectedRegion.displayName} · ${if (networkStatus.isConnected) networkStatus.transportLabel else "No Network"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary,
                                    )
                                }
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = if (networkStatus.isConnected) Icons.Filled.Wifi else Icons.Filled.WifiOff,
                                        contentDescription = null,
                                        tint = if (networkStatus.isConnected) EmeraldOnline else SolarCrimson,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    OutlinedButton(
                                        onClick = onSignOutClick,
                                        border = BorderStroke(1.dp, ObsidianBorder),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("online_sign_out_button"),
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Sign out", tint = TextSecondary, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("SIGN OUT", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                                    }
                                }
                            }
                        }

                        online.actionError?.let { err ->
                            Spacer(modifier = Modifier.height(10.dp))
                            Surface(
                                color = SolarCrimson.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, SolarCrimson),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = err,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SolarCrimson,
                                    modifier = Modifier.padding(12.dp),
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        when (online.stage) {
                            OnlineFlowStage.LOBBY_HUB -> {
                                if (twoColumns) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                                        verticalAlignment = Alignment.Top,
                                    ) {
                                        QuickMatchAndHostingSection(
                                            regionCode = settings.selectedRegion.code,
                                            isServerConnected = isServerConnected,
                                            onQuickMatch = onQuickMatch,
                                            onCreateRoom = onCreateRoom,
                                            modifier = Modifier.weight(1f),
                                        )
                                        JoinAndOpenRoomsSection(
                                            regionDisplayName = settings.selectedRegion.displayName,
                                            isServerConnected = isServerConnected,
                                            roomCodeDraft = multiplayerState.roomCodeDraft,
                                            openRooms = online.openRooms,
                                            onRoomCodeChange = onRoomCodeChange,
                                            onJoinByCode = onJoinByCode,
                                            onJoinOpenRoom = onJoinOpenRoom,
                                            onRefreshRooms = onRefreshRooms,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        QuickMatchAndHostingSection(
                                            regionCode = settings.selectedRegion.code,
                                            isServerConnected = isServerConnected,
                                            onQuickMatch = onQuickMatch,
                                            onCreateRoom = onCreateRoom,
                                        )
                                        JoinAndOpenRoomsSection(
                                            regionDisplayName = settings.selectedRegion.displayName,
                                            isServerConnected = isServerConnected,
                                            roomCodeDraft = multiplayerState.roomCodeDraft,
                                            openRooms = online.openRooms,
                                            onRoomCodeChange = onRoomCodeChange,
                                            onJoinByCode = onJoinByCode,
                                            onJoinOpenRoom = onJoinOpenRoom,
                                            onRefreshRooms = onRefreshRooms,
                                        )
                                    }
                                }
                            }

                            OnlineFlowStage.MATCHMAKING -> {
                                GamingPanel(borderColor = CyberCyan) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 18.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        CircularProgressIndicator(color = CyberCyan)
                                        Spacer(modifier = Modifier.height(12.dp))
                                        StatusPill(label = "MATCHMAKING · ${settings.selectedRegion.code}", accentColor = CyberCyan)
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Text(
                                            text = online.matchmakingMessage ?: "Searching for an opponent in ${settings.selectedRegion.displayName}…",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = TextPrimary,
                                        )
                                        Spacer(modifier = Modifier.height(16.dp))
                                        OutlinedButton(
                                            onClick = onCancelQuickMatch,
                                            border = BorderStroke(1.dp, SolarCrimson),
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier
                                                .height(48.dp)
                                                .testTag("cancel_matchmaking_button"),
                                        ) {
                                            Icon(Icons.Filled.Cancel, contentDescription = null, tint = SolarCrimson, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("CANCEL SEARCH", style = MaterialTheme.typography.labelLarge, color = SolarCrimson)
                                        }
                                    }
                                }
                            }

                            OnlineFlowStage.ROOM_LOBBY, OnlineFlowStage.MATCH_STARTING, OnlineFlowStage.IN_MATCH, OnlineFlowStage.MATCH_RESULTS -> {
                                val room = online.currentRoom
                                val localPlayer = room?.players?.firstOrNull { it.uid == user.uid }
                                val p1 = room?.players?.firstOrNull { it.slot == 1 }
                                val p2 = room?.players?.firstOrNull { it.slot == 2 }

                                GamingPanel(borderColor = if (online.stage == OnlineFlowStage.MATCH_STARTING) ImperialGold else CyberCyan) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column {
                                            StatusPill(
                                                label = if (online.stage == OnlineFlowStage.MATCH_STARTING) {
                                                    "MATCH STARTING IN ${online.countdownSec}…"
                                                } else {
                                                    "VERSUS LOBBY · ${room?.region ?: settings.selectedRegion.code}"
                                                },
                                                accentColor = if (online.stage == OnlineFlowStage.MATCH_STARTING) ImperialGold else CyberCyan,
                                            )
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Text(
                                                text = "ROOM CODE: ${room?.roomCode ?: "——"}",
                                                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                                                color = ImperialGold,
                                            )
                                        }
                                        if (online.stage == OnlineFlowStage.MATCH_STARTING) {
                                            Surface(
                                                color = ImperialGold,
                                                shape = CutCornerShape(10.dp),
                                            ) {
                                                Text(
                                                    text = "${online.countdownSec}",
                                                    style = MaterialTheme.typography.displayMedium.copy(
                                                        fontSize = 32.sp,
                                                        fontWeight = FontWeight.Bold,
                                                    ),
                                                    color = ObsidianVoid,
                                                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                                                )
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(14.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        LobbyPlayerSlotCard(
                                            slotNumber = 1,
                                            player = p1,
                                            isLocalPlayer = p1?.uid == user.uid,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Surface(
                                            color = SolarCrimson.copy(alpha = 0.2f),
                                            shape = CutCornerShape(8.dp),
                                            border = BorderStroke(1.dp, SolarCrimson),
                                        ) {
                                            Text(
                                                text = "VS",
                                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                                color = SolarCrimson,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            )
                                        }
                                        LobbyPlayerSlotCard(
                                            slotNumber = 2,
                                            player = p2,
                                            isLocalPlayer = p2?.uid == user.uid,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(14.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        val isReady = localPlayer?.ready == true
                                        Button(
                                            onClick = { onToggleReady(!isReady) },
                                            enabled = online.stage == OnlineFlowStage.ROOM_LOBBY && p2 != null,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = if (isReady) EmeraldOnline else CyberCyan,
                                            ),
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .testTag("room_ready_button"),
                                        ) {
                                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = ObsidianVoid, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = when {
                                                    p2 == null -> "WAITING FOR PLAYER 2"
                                                    isReady -> "READY ✓ (TAP TO CANCEL)"
                                                    else -> "READY UP"
                                                },
                                                style = MaterialTheme.typography.labelLarge,
                                                color = ObsidianVoid,
                                            )
                                        }

                                        if (online.stage == OnlineFlowStage.IN_MATCH || online.stage == OnlineFlowStage.MATCH_RESULTS) {
                                            Button(
                                                onClick = onEnterOnlineArena,
                                                colors = ButtonDefaults.buttonColors(containerColor = ImperialGold),
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier
                                                    .height(48.dp)
                                                    .testTag("reenter_online_arena_button"),
                                            ) {
                                                Text("RE-ENTER ARENA", style = MaterialTheme.typography.labelLarge, color = ObsidianVoid)
                                            }
                                        }

                                        OutlinedButton(
                                            onClick = onLeaveRoom,
                                            border = BorderStroke(1.dp, SolarCrimson),
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier
                                                .height(48.dp)
                                                .testTag("leave_room_button"),
                                        ) {
                                            Icon(Icons.Filled.Cancel, contentDescription = null, tint = SolarCrimson, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("LEAVE", style = MaterialTheme.typography.labelLarge, color = SolarCrimson)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
private fun QuickMatchAndHostingSection(
    regionCode: String,
    isServerConnected: Boolean,
    onQuickMatch: () -> Unit,
    onCreateRoom: (isPrivate: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        SectionHeader("QUICK MATCH & HOSTING", accentColor = CyberCyan)
        Spacer(modifier = Modifier.height(8.dp))
        GamingPanel(borderColor = CyberCyan.copy(alpha = 0.45f)) {
            Button(
                onClick = onQuickMatch,
                enabled = isServerConnected,
                colors = ButtonDefaults.buttonColors(containerColor = SolarCrimson),
                shape = CutCornerShape(topStart = 12.dp, bottomEnd = 12.dp, topEnd = 4.dp, bottomStart = 4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("quick_match_button"),
            ) {
                Icon(Icons.Filled.Bolt, contentDescription = null, tint = TextPrimary)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "QUICK MATCH ($regionCode)",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary,
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = { onCreateRoom(false) },
                    enabled = isServerConnected,
                    colors = ButtonDefaults.buttonColors(containerColor = CyberCyan),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("create_public_room_button"),
                ) {
                    Icon(Icons.Filled.Public, contentDescription = null, tint = ObsidianVoid, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("CREATE ROOM", style = MaterialTheme.typography.labelMedium, color = ObsidianVoid)
                }

                OutlinedButton(
                    onClick = { onCreateRoom(true) },
                    enabled = isServerConnected,
                    border = BorderStroke(1.dp, ImperialGold.copy(alpha = 0.65f)),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("create_private_room_button"),
                ) {
                    Icon(Icons.Filled.Lock, contentDescription = null, tint = ImperialGold, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("PRIVATE ROOM", style = MaterialTheme.typography.labelMedium, color = ImperialGold)
                }
            }
        }
    }
}

@Composable
private fun JoinAndOpenRoomsSection(
    regionDisplayName: String,
    isServerConnected: Boolean,
    roomCodeDraft: String,
    openRooms: List<com.example.multiplayer.ServerRoomSummary>,
    onRoomCodeChange: (String) -> Unit,
    onJoinByCode: () -> Unit,
    onJoinOpenRoom: (String) -> Unit,
    onRefreshRooms: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionHeader("JOIN ROOM", accentColor = ImperialGold)
            IconButton(
                onClick = onRefreshRooms,
                enabled = isServerConnected,
                modifier = Modifier.testTag("refresh_rooms_button"),
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = "Refresh rooms", tint = CyberCyan)
            }
        }
        GamingPanel(borderColor = ObsidianBorder) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = roomCodeDraft,
                    onValueChange = onRoomCodeChange,
                    label = { Text("Room Code (e.g. K9P4X2)") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CyberCyan,
                        unfocusedBorderColor = ObsidianBorder,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedLabelColor = CyberCyan,
                        unfocusedLabelColor = TextMuted,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("room_code_input"),
                )
                Button(
                    onClick = onJoinByCode,
                    enabled = isServerConnected && roomCodeDraft.length >= 4,
                    colors = ButtonDefaults.buttonColors(containerColor = ImperialGold),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("join_room_code_button"),
                ) {
                    Icon(Icons.AutoMirrored.Filled.Login, contentDescription = null, tint = ObsidianVoid, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("JOIN", style = MaterialTheme.typography.labelLarge, color = ObsidianVoid)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            if (!isServerConnected) {
                Text(
                    text = "Connect to the game server to view active public rooms.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
            } else if (openRooms.isEmpty()) {
                Text(
                    text = "No public rooms waiting in $regionDisplayName. Create a room or queue Quick Match.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    openRooms.forEach { room ->
                        ServerRoomCard(
                            room = room,
                            enabled = isServerConnected,
                            onJoin = { onJoinOpenRoom(room.roomId) },
                        )
                    }
                }
            }
        }
    }
}
