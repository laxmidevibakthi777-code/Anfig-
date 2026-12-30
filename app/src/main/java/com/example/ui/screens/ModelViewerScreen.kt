package com.example.ui.screens

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.GameCatalog
import com.example.data.GameSettings
import com.example.engine.FilamentViewport
import com.example.engine.LoadedModelTelemetry
import com.example.engine.ModelSource
import com.example.engine.RenderPerfStats
import com.example.system.DeviceSpecs
import com.example.ui.components.StatusPill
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
import java.util.Locale

@Composable
fun ModelViewerScreen(
    settings: GameSettings,
    deviceSpecs: DeviceSpecs,
    onSelectFighter: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val activeFighter = GameCatalog.fighterById(settings.selectedFighterId)

    var customSource by remember { mutableStateOf<ModelSource.ContentUri?>(null) }
    var telemetry by remember { mutableStateOf<LoadedModelTelemetry?>(null) }
    var renderError by remember { mutableStateOf<String?>(null) }
    var perfStats by remember { mutableStateOf(RenderPerfStats()) }
    var selectedAnimIdx by remember { mutableIntStateOf(0) }
    var isPlaying by remember { mutableStateOf(true) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var cameraResetToken by remember { mutableIntStateOf(0) }
    var showInfoNote by remember { mutableStateOf(false) }

    val modelSource: ModelSource = remember(customSource, activeFighter.id, activeFighter.rigAssetPath, activeFighter.name) {
        customSource ?: ModelSource.Asset(
            assetPath = activeFighter.rigAssetPath,
            label = "${activeFighter.name} · 3D Fighter Studio",
        )
    }

    // Zero-permission Android document picker for loading external .glb anime models
    val glbPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            val displayName = resolveDisplayName(context, uri) ?: "custom_model.glb"
            renderError = null
            selectedAnimIdx = 0
            customSource = ModelSource.ContentUri(uri = uri, label = displayName)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianVoid),
    ) {
        // Real-time Google Filament 3D GLB Viewport
        if (renderError == null && deviceSpecs.supportsFilamentGles3) {
            FilamentViewport(
                modelSource = modelSource,
                settings = settings,
                selectedAnimationIndex = selectedAnimIdx,
                isPlaying = isPlaying,
                playbackSpeed = playbackSpeed,
                cameraResetToken = cameraResetToken,
                onModelLoaded = { loaded ->
                    telemetry = loaded
                    if (selectedAnimIdx >= loaded.animationNames.size) {
                        selectedAnimIdx = 0
                    }
                },
                onError = { message -> renderError = message },
                onPerfStats = { stats -> perfStats = stats },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            // Honest error state if GLES 3.0 missing or GLB fails to decode
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ObsidianVoid)
                    .padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    color = ObsidianCard,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, SolarCrimson.copy(alpha = 0.6f)),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ErrorOutline,
                            contentDescription = null,
                            tint = SolarCrimson,
                            modifier = Modifier.size(36.dp),
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = if (!deviceSpecs.supportsFilamentGles3) {
                                "OpenGL ES 3.0+ Required"
                            } else {
                                "3D Model Load Failed"
                            },
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = renderError
                                ?: "Google Filament requires OpenGL ES 3.0+. Detected: ${deviceSpecs.glEsVersionText}.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                        if (customSource != null) {
                            Spacer(modifier = Modifier.height(14.dp))
                            Button(
                                onClick = {
                                    customSource = null
                                    renderError = null
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = CyberCyan),
                                modifier = Modifier.height(48.dp),
                            ) {
                                Text("RETURN TO BUNDLED RIG", color = ObsidianVoid)
                            }
                        }
                    }
                }
            }
        }

        // Top HUD Gradient & Controls
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        0.0f to ObsidianVoid.copy(alpha = 0.88f),
                        1.0f to Color.Transparent,
                    ),
                )
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .align(Alignment.TopCenter),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("viewer_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                        tint = TextPrimary,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = telemetry?.sourceLabel ?: activeFighter.name,
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "FILAMENT 1.82 · ${settings.graphicsPreset.displayName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = CyberCyan,
                        )
                        if (perfStats.fps > 0 && settings.showPerformanceHud) {
                            Text(
                                text = String.format(Locale.US, "%d FPS · %.1f ms", perfStats.fps, perfStats.frameTimeMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldOnline,
                            )
                        }
                    }
                }
                IconButton(
                    onClick = { showInfoNote = !showInfoNote },
                    modifier = Modifier.testTag("viewer_info_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Info,
                        contentDescription = "Model Asset Info",
                        tint = if (showInfoNote) ImperialGold else TextSecondary,
                    )
                }
                IconButton(
                    onClick = { cameraResetToken++ },
                    modifier = Modifier.testTag("viewer_reset_camera_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.CenterFocusStrong,
                        contentDescription = "Reset Camera",
                        tint = CyberCyan,
                    )
                }
            }
        }

        // Optional expandable Asset Info Card
        AnimatedVisibility(
            visible = showInfoNote,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(top = 58.dp, start = 16.dp, end = 16.dp),
        ) {
            Surface(
                color = ObsidianCard.copy(alpha = 0.94f),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, AmberPending.copy(alpha = 0.5f)),
                modifier = Modifier.widthIn(max = 520.dp),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    StatusPill(
                        label = if (telemetry?.isCustomImport == true) {
                            "CUSTOM IMPORTED GLB"
                        } else {
                            "3D FIGHTER STUDIO"
                        },
                        accentColor = if (telemetry?.isCustomImport == true) EmeraldOnline else ImperialGold,
                        leadingIcon = Icons.Filled.ViewInAr,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (telemetry?.isCustomImport == true) {
                            "Loaded directly from your device storage. Drag to orbit in 360°, pinch to zoom."
                        } else {
                            "Inspect every combat animation in real-time 3D or tap GLB below to import a custom character model."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                    telemetry?.let { t ->
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = String.format(
                                Locale.US,
                                "Size: %.1f KB · Entities: %d · Clips: %d",
                                t.sizeBytes / 1024f,
                                t.renderableCount,
                                t.animationNames.size,
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = CyberCyan,
                        )
                    }
                }
            }
        }

        // Bottom Floating 3D Controls Dock
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.32f to ObsidianVoid.copy(alpha = 0.85f),
                        1.0f to ObsidianVoid.copy(alpha = 0.98f),
                    ),
                )
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .align(Alignment.BottomCenter),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 860.dp),
            ) {
                // Drag / Zoom Gesture Hint
                Text(
                    text = "DRAG TO ORBIT · PINCH TO ZOOM · REAL-TIME FILAMENT PBR",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    modifier = Modifier.padding(bottom = 8.dp),
                )

                // Animation Clip Selector
                val anims = telemetry?.animationNames ?: if (activeFighter.animationClipsRequired.size >= 14) {
                    listOf(
                        "idle", "walk", "run", "turn", "punch", "kick", "block",
                        "dodge", "jump", "landing", "hit_react", "knockback",
                        "special", "victory", "defeat",
                    )
                } else {
                    emptyList()
                }
                if (anims.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        anims.forEachIndexed { idx, name ->
                            val selected = idx == selectedAnimIdx
                            Surface(
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clickable {
                                        selectedAnimIdx = idx
                                        isPlaying = true
                                    }
                                    .testTag("anim_chip_$idx"),
                                color = if (selected) SolarCrimson else ObsidianCard.copy(alpha = 0.92f),
                                shape = CutCornerShape(topStart = 8.dp, bottomEnd = 8.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) ImperialGold else ObsidianBorder,
                                ),
                            ) {
                                Text(
                                    text = name.uppercase().replace("_", " "),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) TextPrimary else TextSecondary,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                } else if (telemetry != null) {
                    StatusPill(
                        label = "PROCEDURAL COMBAT STANCE · REACTIVE ARENA MOTION",
                        accentColor = ImperialGold,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                }

                // Playback & Speed Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clickable { isPlaying = !isPlaying }
                            .testTag("viewer_play_pause_button"),
                        color = CyberCyan,
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (isPlaying) "Pause animation" else "Play animation",
                                tint = ObsidianVoid,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isPlaying) "PAUSE" else "PLAY",
                                style = MaterialTheme.typography.labelLarge,
                                color = ObsidianVoid,
                            )
                        }
                    }

                    listOf(0.5f, 1.0f, 1.5f).forEach { speed ->
                        val selected = playbackSpeed == speed
                        Surface(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clickable { playbackSpeed = speed }
                                .testTag("speed_${speed}x"),
                            color = if (selected) CyberCyan.copy(alpha = 0.2f) else ObsidianCard,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, if (selected) CyberCyan else ObsidianBorder),
                        ) {
                            Text(
                                text = "${speed}x",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) CyberCyan else TextSecondary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 13.dp),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    // Zero-Permission Custom .GLB Importer
                    Surface(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clickable { glbPicker.launch(arrayOf("*/*")) }
                            .testTag("import_glb_button"),
                        color = ImperialGold.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, ImperialGold.copy(alpha = 0.7f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.FileOpen,
                                contentDescription = "Import GLB",
                                tint = ImperialGold,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "GLB",
                                style = MaterialTheme.typography.labelLarge,
                                color = ImperialGold,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Quick Fighter Rig Switcher
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GameCatalog.fighters.forEach { fighter ->
                        val active = customSource == null && fighter.id == activeFighter.id
                        Surface(
                            modifier = Modifier
                                .widthIn(min = 90.dp)
                                .heightIn(min = 48.dp)
                                .clickable {
                                    customSource = null
                                    telemetry = null
                                    renderError = null
                                    selectedAnimIdx = 0
                                    onSelectFighter(fighter.id)
                                }
                                .testTag("viewer_fighter_${fighter.id}"),
                            color = if (active) ObsidianCard else ObsidianVoid.copy(alpha = 0.7f),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(
                                1.dp,
                                if (active) CyberCyan else ObsidianBorder,
                            ),
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = fighter.name.substringBefore(" "),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (active) CyberCyan else TextSecondary,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun resolveDisplayName(context: android.content.Context, uri: Uri): String? {
    return runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
    }.getOrNull()
}
