package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Login
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SyncProblem
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.GameCatalog
import com.example.multiplayer.RoomPlayerInfo
import com.example.multiplayer.ServerRoomSummary
import com.example.multiplayer.WsConnectionState
import com.example.multiplayer.WsTelemetry
import com.example.ui.theme.AmberPending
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

@Composable
fun ServerConnectionStatusBar(
    telemetry: WsTelemetry,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val (accent, icon) = when (telemetry.state) {
        WsConnectionState.CONNECTED -> EmeraldOnline to Icons.Filled.CloudDone
        WsConnectionState.CONNECTING, WsConnectionState.RECONNECTING -> AmberPending to Icons.Filled.HourglassTop
        WsConnectionState.UNCONFIGURED -> AmberPending to Icons.Filled.CloudOff
        WsConnectionState.ERROR, WsConnectionState.DISCONNECTED -> SolarCrimson to Icons.Filled.SyncProblem
    }

    GamingPanel(
        modifier = modifier,
        borderColor = accent.copy(alpha = 0.55f),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = telemetry.state.label,
                    tint = accent,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        StatusPill(
                            label = if (telemetry.state == WsConnectionState.CONNECTED && telemetry.rttMs != null) {
                                "${telemetry.state.label} · ${telemetry.rttMs} ms"
                            } else {
                                telemetry.state.label
                            },
                            accentColor = accent,
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = telemetry.errorText ?: telemetry.statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (telemetry.errorText != null) accent else TextSecondary,
                    )
                }
            }

            if (telemetry.state == WsConnectionState.ERROR || telemetry.state == WsConnectionState.DISCONNECTED) {
                Spacer(modifier = Modifier.width(10.dp))
                OutlinedButton(
                    onClick = onRetry,
                    border = BorderStroke(1.dp, CyberCyan.copy(alpha = 0.7f)),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("online_retry_connection_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "Retry server connection",
                        tint = CyberCyan,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("RETRY", style = MaterialTheme.typography.labelLarge, color = CyberCyan)
                }
            }
        }
    }
}

@Composable
fun ServerRoomCard(
    room: ServerRoomSummary,
    enabled: Boolean,
    onJoin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fighter = GameCatalog.fighterById(room.hostFighterId)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("server_room_${room.roomCode}"),
        color = ObsidianVoid.copy(alpha = 0.92f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, CyberCyan.copy(alpha = 0.4f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = room.hostCallsign.ifBlank { "Host" },
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    StatusPill(label = room.roomCode, accentColor = ImperialGold)
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${fighter.name} · ${room.region}",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(modifier = Modifier.width(10.dp))
            Button(
                onClick = onJoin,
                enabled = enabled,
                colors = ButtonDefaults.buttonColors(containerColor = CyberCyan),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("join_room_${room.roomCode}"),
            ) {
                Icon(
                    imageVector = Icons.Filled.Login,
                    contentDescription = null,
                    tint = ObsidianVoid,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("JOIN", style = MaterialTheme.typography.labelLarge, color = ObsidianVoid)
            }
        }
    }
}

@Composable
fun LobbyPlayerSlotCard(
    slotNumber: Int,
    player: RoomPlayerInfo?,
    isLocalPlayer: Boolean,
    modifier: Modifier = Modifier,
) {
    val border = when {
        player == null -> ObsidianBorder
        player.ready -> EmeraldOnline
        isLocalPlayer -> CyberCyan
        else -> ImperialGold.copy(alpha = 0.65f)
    }

    Surface(
        modifier = modifier,
        color = ObsidianCard.copy(alpha = 0.9f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.5.dp, border),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (slotNumber == 1) "PLAYER 1 · HOST" else "PLAYER 2 · CHALLENGER",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isLocalPlayer) CyberCyan else TextMuted,
                )
                if (player != null) {
                    StatusPill(
                        label = when {
                            !player.connected -> "RECONNECTING"
                            player.ready -> "READY"
                            else -> "PREPARING"
                        },
                        accentColor = when {
                            !player.connected -> AmberPending
                            player.ready -> EmeraldOnline
                            else -> TextSecondary
                        },
                        leadingIcon = if (player.ready && player.connected) Icons.Filled.CheckCircle else null,
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            if (player == null) {
                Text(
                    text = "Waiting for opponent…",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextMuted,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Share the room code so another player can join.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            } else {
                val fighter = GameCatalog.fighterById(player.fighterId)
                Text(
                    text = if (isLocalPlayer) "${player.callsign} (YOU)" else player.callsign,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${fighter.name} · ${fighter.codename}",
                    style = MaterialTheme.typography.bodySmall,
                    color = CyberCyan,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
