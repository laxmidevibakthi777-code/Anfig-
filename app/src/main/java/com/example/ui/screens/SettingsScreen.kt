package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.DisplaySettings
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.data.ButtonScale
import com.example.data.GameSettings
import com.example.data.GraphicsPreset
import com.example.ui.components.GamingPanel
import com.example.ui.components.ScreenTopBar
import com.example.ui.components.SectionHeader
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.ImperialGold
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SolarCrimson
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.roundToInt

private enum class SettingsCategory(
    val label: String,
    val icon: ImageVector,
    val accent: Color,
    val testTag: String,
) {
    GRAPHICS("GRAPHICS", Icons.Filled.DisplaySettings, CyberCyan, "settings_tab_graphics"),
    AUDIO("AUDIO & HAPTICS", Icons.AutoMirrored.Filled.VolumeUp, ImperialGold, "settings_tab_audio"),
    CONTROLS("CONTROLS", Icons.Filled.Gamepad, SolarCrimson, "settings_tab_controls"),
    SYSTEM("SYSTEM", Icons.Filled.Tune, TextSecondary, "settings_tab_system"),
}

@Composable
fun SettingsScreen(
    settings: GameSettings,
    onSelectPreset: (GraphicsPreset) -> Unit,
    onSelectFps: (Int) -> Unit,
    onToggleDynamicRes: (Boolean) -> Unit,
    onToggleBatterySaver: (Boolean) -> Unit,
    onTogglePerfHud: (Boolean) -> Unit,
    onMasterVolumeChange: (Float) -> Unit,
    onMusicVolumeChange: (Float) -> Unit,
    onSfxVolumeChange: (Float) -> Unit,
    onToggleHaptics: (Boolean) -> Unit,
    onJoystickOpacityChange: (Float) -> Unit,
    onSelectButtonScale: (ButtonScale) -> Unit,
    onResetDefaults: () -> Unit,
    modifier: Modifier = Modifier,
    onToggleTiltMovement: (Boolean) -> Unit = {},
    onTiltSensitivityChange: (Float) -> Unit = {},
) {
    val haptics = LocalHapticFeedback.current
    var showResetDialog by remember { mutableStateOf(false) }
    var selectedCategory by remember { mutableStateOf(SettingsCategory.GRAPHICS) }
    val detailScrollState = rememberScrollState()

    LaunchedEffect(Unit, selectedCategory) {
        detailScrollState.scrollTo(0)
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
                title = stringResource(R.string.settings_title),
                subtitle = stringResource(R.string.settings_subtitle),
            )
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.TopCenter,
        ) {
            val useSplitLayout = maxWidth >= 560.dp

            if (useSplitLayout) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 1040.dp)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    // Left Category Menu (console-style vertical rail)
                    Surface(
                        color = ObsidianSurface,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ObsidianBorder),
                        modifier = Modifier
                            .width(196.dp)
                            .fillMaxHeight(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SettingsCategory.entries.forEach { category ->
                                val active = category == selectedCategory
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .clickable { selectedCategory = category }
                                        .testTag(category.testTag),
                                    color = if (active) category.accent.copy(alpha = 0.16f) else ObsidianCard,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(
                                        width = if (active) 1.4.dp else 1.dp,
                                        color = if (active) category.accent else ObsidianBorder.copy(alpha = 0.6f),
                                    ),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = category.icon,
                                            contentDescription = null,
                                            tint = if (active) category.accent else TextMuted,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = category.label,
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                            ),
                                            color = if (active) TextPrimary else TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Right Category Detail Panel (resets scroll on every category switch)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(detailScrollState)
                            .testTag("settings_detail_scroll"),
                    ) {
                        SettingsCategoryDetail(
                            category = selectedCategory,
                            settings = settings,
                            onSelectPreset = { preset ->
                                if (settings.hapticsEnabled) {
                                    runCatching { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                                }
                                onSelectPreset(preset)
                            },
                            onSelectFps = onSelectFps,
                            onToggleDynamicRes = onToggleDynamicRes,
                            onToggleBatterySaver = onToggleBatterySaver,
                            onTogglePerfHud = onTogglePerfHud,
                            onMasterVolumeChange = onMasterVolumeChange,
                            onMusicVolumeChange = onMusicVolumeChange,
                            onSfxVolumeChange = onSfxVolumeChange,
                            onToggleHaptics = { enabled ->
                                onToggleHaptics(enabled)
                                if (enabled) {
                                    runCatching { haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
                                }
                            },
                            onJoystickOpacityChange = onJoystickOpacityChange,
                            onSelectButtonScale = onSelectButtonScale,
                            onToggleTiltMovement = onToggleTiltMovement,
                            onTiltSensitivityChange = onTiltSensitivityChange,
                            onRequestResetDialog = { showResetDialog = true },
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SettingsCategory.entries.forEach { category ->
                            val active = category == selectedCategory
                            Surface(
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clickable { selectedCategory = category }
                                    .testTag(category.testTag),
                                color = if (active) category.accent.copy(alpha = 0.2f) else ObsidianCard,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, if (active) category.accent else ObsidianBorder),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(category.icon, null, tint = if (active) category.accent else TextMuted, modifier = Modifier.size(16.dp))
                                    Text(category.label, style = MaterialTheme.typography.labelMedium, color = if (active) TextPrimary else TextSecondary)
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(detailScrollState)
                            .testTag("settings_detail_scroll"),
                    ) {
                        SettingsCategoryDetail(
                            category = selectedCategory,
                            settings = settings,
                            onSelectPreset = onSelectPreset,
                            onSelectFps = onSelectFps,
                            onToggleDynamicRes = onToggleDynamicRes,
                            onToggleBatterySaver = onToggleBatterySaver,
                            onTogglePerfHud = onTogglePerfHud,
                            onMasterVolumeChange = onMasterVolumeChange,
                            onMusicVolumeChange = onMusicVolumeChange,
                            onSfxVolumeChange = onSfxVolumeChange,
                            onToggleHaptics = onToggleHaptics,
                            onJoystickOpacityChange = onJoystickOpacityChange,
                            onSelectButtonScale = onSelectButtonScale,
                            onToggleTiltMovement = onToggleTiltMovement,
                            onTiltSensitivityChange = onTiltSensitivityChange,
                            onRequestResetDialog = { showResetDialog = true },
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }
            }
        }
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            containerColor = ObsidianElevated,
            title = {
                Text(
                    text = stringResource(R.string.settings_reset_dialog_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.settings_reset_dialog_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetDialog = false
                        onResetDefaults()
                    },
                    modifier = Modifier.testTag("confirm_reset_button"),
                ) {
                    Text(
                        text = stringResource(R.string.action_reset),
                        color = SolarCrimson,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text(
                        text = stringResource(R.string.action_cancel),
                        color = TextSecondary,
                    )
                }
            },
        )
    }
}

@Composable
private fun SettingsCategoryDetail(
    category: SettingsCategory,
    settings: GameSettings,
    onSelectPreset: (GraphicsPreset) -> Unit,
    onSelectFps: (Int) -> Unit,
    onToggleDynamicRes: (Boolean) -> Unit,
    onToggleBatterySaver: (Boolean) -> Unit,
    onTogglePerfHud: (Boolean) -> Unit,
    onMasterVolumeChange: (Float) -> Unit,
    onMusicVolumeChange: (Float) -> Unit,
    onSfxVolumeChange: (Float) -> Unit,
    onToggleHaptics: (Boolean) -> Unit,
    onJoystickOpacityChange: (Float) -> Unit,
    onSelectButtonScale: (ButtonScale) -> Unit,
    onToggleTiltMovement: (Boolean) -> Unit,
    onTiltSensitivityChange: (Float) -> Unit,
    onRequestResetDialog: () -> Unit,
) {
    when (category) {
        SettingsCategory.GRAPHICS -> {
            SectionHeader(stringResource(R.string.settings_graphics_section), accentColor = CyberCyan)
            Spacer(modifier = Modifier.height(10.dp))
            GamingPanel(borderColor = CyberCyan.copy(alpha = 0.35f)) {
                Text(
                    text = stringResource(R.string.settings_graphics_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GraphicsPreset.entries.forEach { preset ->
                        val selected = preset == settings.graphicsPreset
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clickable { onSelectPreset(preset) }
                                .testTag("preset_${preset.name.lowercase()}_button"),
                            color = if (selected) SolarCrimson else ObsidianElevated,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(
                                1.dp,
                                if (selected) ImperialGold else ObsidianBorder,
                            ),
                        ) {
                            Box(
                                modifier = Modifier.padding(vertical = 14.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = preset.displayName,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) TextPrimary else TextSecondary,
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = settings.graphicsPreset.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextPrimary,
                )
                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SpecMiniTile("SHADOWS", settings.graphicsPreset.shadowMapSize, Modifier.weight(1f))
                    SpecMiniTile("MSAA", settings.graphicsPreset.msaaSamples, Modifier.weight(1f))
                    SpecMiniTile("TEX CAP", settings.graphicsPreset.textureCap, Modifier.weight(1f))
                    SpecMiniTile("POLY CAP", settings.graphicsPreset.maxTrianglesPerFighter, Modifier.weight(1f))
                }

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = ObsidianBorder)
                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = stringResource(R.string.settings_target_fps),
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(30, 60, 90).forEach { fps ->
                        val selected = settings.targetFps == fps
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clickable { onSelectFps(fps) }
                                .testTag("fps_${fps}_button"),
                            color = if (selected) CyberCyan.copy(alpha = 0.2f) else ObsidianElevated,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(
                                1.dp,
                                if (selected) CyberCyan else ObsidianBorder,
                            ),
                        ) {
                            Box(
                                modifier = Modifier.padding(vertical = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "$fps FPS",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) CyberCyan else TextSecondary,
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                SettingToggleRow(
                    title = stringResource(R.string.settings_dynamic_res),
                    description = stringResource(R.string.settings_dynamic_res_desc),
                    checked = settings.dynamicResolution,
                    onCheckedChange = onToggleDynamicRes,
                    testTag = "toggle_dynamic_resolution",
                )
                HorizontalDivider(color = ObsidianBorder.copy(alpha = 0.6f))
                SettingToggleRow(
                    title = stringResource(R.string.settings_battery_saver),
                    description = stringResource(R.string.settings_battery_saver_desc),
                    checked = settings.batterySaver,
                    onCheckedChange = onToggleBatterySaver,
                    testTag = "toggle_battery_saver",
                )
                HorizontalDivider(color = ObsidianBorder.copy(alpha = 0.6f))
                SettingToggleRow(
                    title = stringResource(R.string.settings_perf_overlay),
                    description = stringResource(R.string.settings_perf_overlay_desc),
                    checked = settings.showPerformanceHud,
                    onCheckedChange = onTogglePerfHud,
                    testTag = "toggle_perf_hud",
                )
            }
        }

        SettingsCategory.AUDIO -> {
            SectionHeader(stringResource(R.string.settings_audio_section), accentColor = ImperialGold)
            Spacer(modifier = Modifier.height(10.dp))
            GamingPanel(borderColor = ImperialGold.copy(alpha = 0.35f)) {
                SettingSliderRow(
                    title = stringResource(R.string.settings_master_vol),
                    value = settings.masterVolume,
                    onValueChange = onMasterVolumeChange,
                    testTag = "slider_master_volume",
                )
                SettingSliderRow(
                    title = stringResource(R.string.settings_music_vol),
                    value = settings.musicVolume,
                    onValueChange = onMusicVolumeChange,
                    testTag = "slider_music_volume",
                )
                SettingSliderRow(
                    title = stringResource(R.string.settings_sfx_vol),
                    value = settings.sfxVolume,
                    onValueChange = onSfxVolumeChange,
                    testTag = "slider_sfx_volume",
                )
                HorizontalDivider(color = ObsidianBorder.copy(alpha = 0.6f))
                SettingToggleRow(
                    title = stringResource(R.string.settings_haptics),
                    description = stringResource(R.string.settings_haptics_desc),
                    checked = settings.hapticsEnabled,
                    onCheckedChange = onToggleHaptics,
                    testTag = "toggle_haptics",
                )
            }
        }

        SettingsCategory.CONTROLS -> {
            SectionHeader(stringResource(R.string.settings_controls_section), accentColor = SolarCrimson)
            Spacer(modifier = Modifier.height(10.dp))
            GamingPanel(borderColor = SolarCrimson.copy(alpha = 0.35f)) {
                SettingSliderRow(
                    title = stringResource(R.string.settings_joystick_opacity),
                    value = settings.joystickOpacity,
                    valueRange = 0.3f..1.0f,
                    onValueChange = onJoystickOpacityChange,
                    testTag = "slider_joystick_opacity",
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.settings_button_scale),
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ButtonScale.entries.forEach { scale ->
                        val selected = scale == settings.buttonScale
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clickable { onSelectButtonScale(scale) }
                                .testTag("button_scale_${scale.name.lowercase()}"),
                            color = if (selected) SolarCrimson.copy(alpha = 0.22f) else ObsidianElevated,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(
                                1.dp,
                                if (selected) SolarCrimson else ObsidianBorder,
                            ),
                        ) {
                            Box(
                                modifier = Modifier.padding(vertical = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = scale.displayName,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) TextPrimary else TextSecondary,
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = ObsidianBorder.copy(alpha = 0.6f))
                SettingToggleRow(
                    title = "Phone-Tilt Movement",
                    description = "Tilt phone horizontally in landscape to move; touch joystick always overrides cleanly.",
                    checked = settings.tiltMovementEnabled,
                    onCheckedChange = onToggleTiltMovement,
                    testTag = "toggle_tilt_movement",
                )
                SettingSliderRow(
                    title = "Tilt Sensitivity",
                    value = settings.tiltSensitivity,
                    valueRange = 0.6f..1.6f,
                    onValueChange = onTiltSensitivityChange,
                    testTag = "slider_tilt_sensitivity",
                )
            }
        }

        SettingsCategory.SYSTEM -> {
            SectionHeader(stringResource(R.string.settings_system_section), accentColor = TextSecondary)
            Spacer(modifier = Modifier.height(10.dp))
            GamingPanel {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Game Version",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                    Text(
                        text = BuildConfig.VERSION_NAME,
                        style = MaterialTheme.typography.labelMedium,
                        color = CyberCyan,
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Settings Storage",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                    Text(
                        text = "On-Device Sync",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                OutlinedButton(
                    onClick = onRequestResetDialog,
                    border = BorderStroke(1.dp, SolarCrimson.copy(alpha = 0.7f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = SolarCrimson),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("reset_settings_button"),
                ) {
                    Text(
                        text = stringResource(R.string.settings_reset_btn),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

@Composable
private fun SpecMiniTile(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        color = ObsidianVoid.copy(alpha = 0.75f),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, ObsidianBorder),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                maxLines = 1,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                color = CyberCyan,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
            colors = SwitchDefaults.colors(
                checkedThumbColor = TextPrimary,
                checkedTrackColor = SolarCrimson,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = ObsidianVoid,
                uncheckedBorderColor = ObsidianBorder,
            ),
        )
    }
}

@Composable
private fun SettingSliderRow(
    title: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    testTag: String,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
            )
            Text(
                text = "${(value * 100f).roundToInt()}%",
                style = MaterialTheme.typography.labelMedium,
                color = ImperialGold,
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            modifier = Modifier.testTag(testTag),
            colors = SliderDefaults.colors(
                thumbColor = CyberCyan,
                activeTrackColor = CyberCyan,
                inactiveTrackColor = Color(0xFF232B45),
            ),
        )
    }
}
