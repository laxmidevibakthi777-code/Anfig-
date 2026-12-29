package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.auth.GoogleSignInButton
import com.example.data.GameSettings
import com.example.data.MatchRegion
import com.example.system.DeviceSpecs
import com.example.ui.components.GamingPanel
import com.example.ui.components.ScreenTopBar
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberPending
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.EmeraldOnline
import com.example.ui.theme.ImperialGold
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SolarCrimson
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.MultiplayerUiState
import java.util.Locale

@Composable
fun ProfileScreen(
    settings: GameSettings,
    deviceSpecs: DeviceSpecs,
    multiplayerState: MultiplayerUiState,
    onSignInClick: (android.content.Context) -> Unit,
    onSignOutClick: () -> Unit,
    onSaveCallsign: (String) -> Unit,
    onSelectRegion: (MatchRegion) -> Unit,
    onApplyRecommendedPreset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var draftCallsign by remember { mutableStateOf(settings.playerCallsign) }
    var savedBanner by remember { mutableStateOf(false) }

    val scrollState = rememberScrollState()
    LaunchedEffect(Unit) {
        scrollState.scrollTo(0)
    }

    LaunchedEffect(settings.playerCallsign) {
        if (draftCallsign != settings.playerCallsign) {
            draftCallsign = settings.playerCallsign
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianVoid)
            .windowInsetsPadding(WindowInsets.safeDrawing),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 1040.dp),
        ) {
            ScreenTopBar(
                title = stringResource(R.string.profile_title),
                subtitle = stringResource(R.string.profile_subtitle),
            )
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(scrollState)
                .testTag("profile_scroll_container"),
            contentAlignment = Alignment.TopCenter,
        ) {
            val useTwoColumn = maxWidth >= 600.dp

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 1040.dp)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (useTwoColumn) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            IdentityAndRegionCard(
                                settings = settings,
                                draftCallsign = draftCallsign,
                                savedBanner = savedBanner,
                                cloudConnected = multiplayerState.authUser != null,
                                onCallsignChange = {
                                    draftCallsign = it.take(18)
                                    savedBanner = false
                                },
                                onSaveCallsign = {
                                    onSaveCallsign(draftCallsign)
                                    savedBanner = true
                                },
                                onSelectRegion = onSelectRegion,
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            AccountAndCloudCard(
                                multiplayerState = multiplayerState,
                                onSignInClick = { onSignInClick(context) },
                                onSignOutClick = onSignOutClick,
                            )
                            DeviceReadinessCard(
                                settings = settings,
                                deviceSpecs = deviceSpecs,
                                onApplyRecommendedPreset = onApplyRecommendedPreset,
                            )
                        }
                    }
                } else {
                    IdentityAndRegionCard(
                        settings = settings,
                        draftCallsign = draftCallsign,
                        savedBanner = savedBanner,
                        cloudConnected = multiplayerState.authUser != null,
                        onCallsignChange = {
                            draftCallsign = it.take(18)
                            savedBanner = false
                        },
                        onSaveCallsign = {
                            onSaveCallsign(draftCallsign)
                            savedBanner = true
                        },
                        onSelectRegion = onSelectRegion,
                    )
                    AccountAndCloudCard(
                        multiplayerState = multiplayerState,
                        onSignInClick = { onSignInClick(context) },
                        onSignOutClick = onSignOutClick,
                    )
                    DeviceReadinessCard(
                        settings = settings,
                        deviceSpecs = deviceSpecs,
                        onApplyRecommendedPreset = onApplyRecommendedPreset,
                    )
                }
            }
        }
    }
}

@Composable
private fun IdentityAndRegionCard(
    settings: GameSettings,
    draftCallsign: String,
    savedBanner: Boolean,
    cloudConnected: Boolean,
    onCallsignChange: (String) -> Unit,
    onSaveCallsign: () -> Unit,
    onSelectRegion: (MatchRegion) -> Unit,
) {
    GamingPanel(borderColor = CyberCyan.copy(alpha = 0.4f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(
                modifier = Modifier.size(52.dp),
                shape = CircleShape,
                color = SolarCrimson.copy(alpha = 0.18f),
                border = BorderStroke(2.dp, CyberCyan),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.Person,
                        contentDescription = null,
                        tint = CyberCyan,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = settings.playerCallsign,
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary,
                )
                Text(
                    text = "Region: ${settings.selectedRegion.displayName} (${settings.selectedRegion.code})",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
        OutlinedTextField(
            value = draftCallsign,
            onValueChange = onCallsignChange,
            label = { Text(stringResource(R.string.profile_callsign_label)) },
            placeholder = { Text(stringResource(R.string.profile_callsign_hint)) },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = CyberCyan,
                unfocusedBorderColor = ObsidianBorder,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
                focusedLabelColor = CyberCyan,
                unfocusedLabelColor = TextMuted,
                cursorColor = CyberCyan,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("profile_callsign_input"),
        )

        Spacer(modifier = Modifier.height(10.dp))
        Button(
            onClick = onSaveCallsign,
            colors = ButtonDefaults.buttonColors(containerColor = CyberCyan),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("profile_save_callsign_button"),
        ) {
            if (savedBanner) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = ObsidianVoid,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = if (savedBanner) {
                    if (cloudConnected) "SAVED & CLOUD SYNCED" else "CALLSIGN SAVED LOCALLY"
                } else {
                    stringResource(R.string.action_save).uppercase()
                },
                style = MaterialTheme.typography.labelLarge,
                color = ObsidianVoid,
            )
        }

        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = stringResource(R.string.profile_region_label),
            style = MaterialTheme.typography.titleSmall,
            color = TextPrimary,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MatchRegion.entries.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    pair.forEach { region ->
                        val selected = region == settings.selectedRegion
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clickable { onSelectRegion(region) }
                                .testTag("region_${region.name.lowercase()}"),
                            color = if (selected) SolarCrimson.copy(alpha = 0.22f) else ObsidianElevated,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(
                                1.dp,
                                if (selected) SolarCrimson else ObsidianBorder,
                            ),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = region.displayName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (selected) TextPrimary else TextSecondary,
                                )
                                Text(
                                    text = region.code,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) ImperialGold else TextMuted,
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
private fun AccountAndCloudCard(
    multiplayerState: MultiplayerUiState,
    onSignInClick: () -> Unit,
    onSignOutClick: () -> Unit,
) {
    val authUser = multiplayerState.authUser
    val cloudProfile = multiplayerState.cloudProfile

    GamingPanel(
        borderColor = if (authUser != null) EmeraldOnline.copy(alpha = 0.45f) else AmberPending.copy(alpha = 0.45f),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Security,
                    contentDescription = null,
                    tint = if (authUser != null) EmeraldOnline else AmberPending,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.profile_auth_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
            }
            StatusPill(
                label = if (authUser != null) "CLOUD LIVE" else "SIGNED OUT",
                accentColor = if (authUser != null) EmeraldOnline else AmberPending,
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        if (authUser == null) {
            Text(
                text = stringResource(R.string.profile_auth_desc),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
            )
            Spacer(modifier = Modifier.height(10.dp))
            GoogleSignInButton(
                isLoading = multiplayerState.authBusy,
                onClick = onSignInClick,
                testTag = "profile_google_sign_in_button",
            )
            multiplayerState.authError?.let { err ->
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = SolarCrimson,
                )
            }
        } else {
            Text(
                text = "${authUser.displayName}${authUser.email?.let { " · $it" }.orEmpty()}",
                style = MaterialTheme.typography.bodySmall,
                color = TextPrimary,
            )
            Spacer(modifier = Modifier.height(8.dp))
            SpecRow("Wins / Losses", "${cloudProfile?.wins ?: 0}W / ${cloudProfile?.losses ?: 0}L", EmeraldOnline)
            SpecRow("Arena Rating", "${cloudProfile?.rating ?: 1000} MMR", ImperialGold)
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = onSignOutClick,
                border = BorderStroke(1.dp, ObsidianBorder),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("profile_sign_out_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Logout,
                    contentDescription = "Sign out",
                    tint = TextSecondary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "SIGN OUT",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextSecondary,
                )
            }
        }
    }
}

@Composable
private fun DeviceReadinessCard(
    settings: GameSettings,
    deviceSpecs: DeviceSpecs,
    onApplyRecommendedPreset: () -> Unit,
) {
    SectionHeader(stringResource(R.string.profile_hardware_title), accentColor = EmeraldOnline)
    GamingPanel(borderColor = EmeraldOnline.copy(alpha = 0.35f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Filled.Memory,
                contentDescription = null,
                tint = EmeraldOnline,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "${deviceSpecs.manufacturer} ${deviceSpecs.model}",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        SpecRow("Android OS", "Android ${deviceSpecs.androidVersion} (API ${deviceSpecs.apiLevel})")
        SpecRow(
            "OpenGL ES",
            deviceSpecs.glEsVersionText,
            highlightColor = if (deviceSpecs.supportsFilamentGles3) EmeraldOnline else SolarCrimson,
        )
        SpecRow(
            "Memory (RAM)",
            String.format(Locale.US, "%.1f GB / %.1f GB", deviceSpecs.totalRamGb, deviceSpecs.availableRamGb),
        )
        SpecRow("CPU & Display", "${deviceSpecs.cpuCores} cores · ${deviceSpecs.refreshRateHz} Hz")
        SpecRow(
            "Recommended Preset",
            deviceSpecs.recommendedPreset.displayName,
            highlightColor = ImperialGold,
        )

        Spacer(modifier = Modifier.height(12.dp))
        val alreadyApplied = settings.graphicsPreset == deviceSpecs.recommendedPreset
        Button(
            onClick = onApplyRecommendedPreset,
            enabled = !alreadyApplied,
            colors = ButtonDefaults.buttonColors(
                containerColor = SolarCrimson,
                disabledContainerColor = ObsidianElevated,
            ),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("apply_recommended_preset_button"),
        ) {
            Text(
                text = if (alreadyApplied) {
                    "RECOMMENDED PRESET ACTIVE (${deviceSpecs.recommendedPreset.displayName})"
                } else {
                    stringResource(R.string.profile_apply_recommended)
                },
                style = MaterialTheme.typography.labelLarge,
                color = if (alreadyApplied) EmeraldOnline else TextPrimary,
            )
        }
    }
}

@Composable
private fun SpecRow(
    label: String,
    value: String,
    highlightColor: Color = TextPrimary,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = highlightColor,
        )
    }
}
