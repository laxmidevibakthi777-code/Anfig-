package com.example.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.SportsMma
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.FighterBlueprint
import com.example.data.FighterElement
import com.example.data.GameCatalog
import com.example.data.GameSettings
import com.example.engine.FilamentViewport
import com.example.engine.ModelSource
import com.example.system.DeviceSpecs
import com.example.ui.components.StatusPill
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.EmeraldOnline
import com.example.ui.theme.ImperialGold
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SolarCrimson
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

private data class PreviewClip(val label: String, val index: Int)

private val previewClips = listOf(
    PreviewClip("IDLE", 0),
    PreviewClip("WALK", 1),
    PreviewClip("RUN", 2),
    PreviewClip("TURN", 3),
    PreviewClip("PUNCH", 4),
    PreviewClip("KICK", 5),
    PreviewClip("BLOCK", 6),
    PreviewClip("DODGE", 7),
    PreviewClip("JUMP", 8),
    PreviewClip("LAND", 9),
    PreviewClip("HIT", 10),
    PreviewClip("SPECIAL", 12),
    PreviewClip("VICTORY", 13),
    PreviewClip("DEFEAT", 14),
)

@Composable
fun RosterScreen(
    settings: GameSettings,
    deviceSpecs: DeviceSpecs,
    onSelectFighter: (String) -> Unit,
    onPreview3D: (String) -> Unit,
    onConfirmFight: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeFighter = GameCatalog.fighterById(settings.selectedFighterId)
    val (accent, elementIcon) = elementStyle(activeFighter.element)

    var selectedAnimIdx by remember { mutableIntStateOf(0) }
    var modelLoaded by remember { mutableStateOf(false) }
    var loadedAnimNames by remember { mutableStateOf<List<String>>(emptyList()) }
    var renderError by remember { mutableStateOf<String?>(null) }

    val rightPaneScroll = rememberScrollState()
    val compactScroll = rememberScrollState()

    LaunchedEffect(Unit) {
        rightPaneScroll.scrollTo(0)
        compactScroll.scrollTo(0)
    }

    LaunchedEffect(activeFighter.id) {
        modelLoaded = false
        loadedAnimNames = emptyList()
        renderError = null
        selectedAnimIdx = 0
        rightPaneScroll.scrollTo(0)
    }

    val modelSource = remember(activeFighter.id) {
        ModelSource.Asset(
            assetPath = activeFighter.rigAssetPath,
            label = activeFighter.name,
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianVoid)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        val useTwoPane = maxWidth >= 600.dp

        if (useTwoPane) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Left: Interactive 3D Rotating Character Stage
                FighterStageViewport(
                    fighter = activeFighter,
                    accent = accent,
                    modelSource = modelSource,
                    settings = settings,
                    deviceSpecs = deviceSpecs,
                    selectedAnimIdx = selectedAnimIdx,
                    modelLoaded = modelLoaded,
                    loadedAnimNames = loadedAnimNames,
                    renderError = renderError,
                    onAnimSelect = { selectedAnimIdx = it },
                    onModelLoaded = { animNames ->
                        modelLoaded = true
                        loadedAnimNames = animNames
                    },
                    onError = { renderError = it },
                    modifier = Modifier
                        .weight(0.54f)
                        .fillMaxHeight(),
                )

                // Right: Sleek Console Fighter Picker, Stats, Abilities & Battle CTA
                Column(
                    modifier = Modifier
                        .weight(0.46f)
                        .fillMaxHeight()
                        .verticalScroll(rightPaneScroll),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FighterSelectHeader(activeFighter = activeFighter, accent = accent, elementIcon = elementIcon)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        GameCatalog.fighters.forEach { fighter ->
                            FighterSwitchCard(
                                fighter = fighter,
                                isSelected = fighter.id == activeFighter.id,
                                onSelect = { onSelectFighter(fighter.id) },
                                modifier = Modifier.widthIn(min = 136.dp, max = 166.dp),
                            )
                        }
                    }

                    FighterDetailCard(
                        fighter = activeFighter,
                        accent = accent,
                        onPreview3D = { onPreview3D(activeFighter.id) },
                        onConfirmFight = { onConfirmFight(activeFighter.id) },
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(compactScroll)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FighterSelectHeader(activeFighter = activeFighter, accent = accent, elementIcon = elementIcon)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GameCatalog.fighters.forEach { fighter ->
                        FighterSwitchCard(
                            fighter = fighter,
                            isSelected = fighter.id == activeFighter.id,
                            onSelect = { onSelectFighter(fighter.id) },
                            modifier = Modifier.widthIn(min = 136.dp, max = 166.dp),
                        )
                    }
                }

                FighterStageViewport(
                    fighter = activeFighter,
                    accent = accent,
                    modelSource = modelSource,
                    settings = settings,
                    deviceSpecs = deviceSpecs,
                    selectedAnimIdx = selectedAnimIdx,
                    modelLoaded = modelLoaded,
                    loadedAnimNames = loadedAnimNames,
                    renderError = renderError,
                    onAnimSelect = { selectedAnimIdx = it },
                    onModelLoaded = { animNames ->
                        modelLoaded = true
                        loadedAnimNames = animNames
                    },
                    onError = { renderError = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(250.dp),
                )

                FighterDetailCard(
                    fighter = activeFighter,
                    accent = accent,
                    onPreview3D = { onPreview3D(activeFighter.id) },
                    onConfirmFight = { onConfirmFight(activeFighter.id) },
                )
                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }
}

private fun elementStyle(element: FighterElement): Pair<Color, ImageVector> = when (element) {
    FighterElement.SOLAR -> SolarCrimson to Icons.Filled.Whatshot
    FighterElement.FROST -> ImperialGold to Icons.Outlined.AcUnit
    FighterElement.STORM -> CyberCyan to Icons.Filled.Bolt
}

@Composable
private fun FighterSelectHeader(
    activeFighter: FighterBlueprint,
    accent: Color,
    elementIcon: ImageVector,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.roster_title),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.roster_subtitle),
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        StatusPill(
            label = activeFighter.element.name,
            accentColor = accent,
            leadingIcon = elementIcon,
        )
    }
}

@Composable
private fun FighterStageViewport(
    fighter: FighterBlueprint,
    accent: Color,
    modelSource: ModelSource,
    settings: GameSettings,
    deviceSpecs: DeviceSpecs,
    selectedAnimIdx: Int,
    modelLoaded: Boolean,
    loadedAnimNames: List<String>,
    renderError: String?,
    onAnimSelect: (Int) -> Unit,
    onModelLoaded: (List<String>) -> Unit,
    onError: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.testTag("character_select_3d_stage"),
        color = ObsidianSurface,
        shape = CutCornerShape(topStart = 18.dp, bottomEnd = 18.dp, topEnd = 6.dp, bottomStart = 6.dp),
        border = BorderStroke(1.5.dp, accent.copy(alpha = 0.65f)),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (deviceSpecs.supportsFilamentGles3 && renderError == null) {
                FilamentViewport(
                    modelSource = modelSource,
                    settings = settings,
                    selectedAnimationIndex = selectedAnimIdx,
                    isPlaying = true,
                    playbackSpeed = 1.0f,
                    cameraResetToken = 0,
                    onModelLoaded = { loaded -> onModelLoaded(loaded.animationNames) },
                    onError = onError,
                    onPerfStats = {},
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(Icons.Filled.ViewInAr, null, tint = accent, modifier = Modifier.size(32.dp))
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = renderError ?: "OpenGL ES 3.0+ required for live 3D preview.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                }
            }

            if (!modelLoaded && renderError == null && deviceSpecs.supportsFilamentGles3) {
                CircularProgressIndicator(
                    color = accent,
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            // Top overlay: Selected Fighter Title & 360 Hint
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0f to ObsidianVoid.copy(alpha = 0.82f),
                            1f to Color.Transparent,
                        ),
                    )
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .align(Alignment.TopCenter),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = fighter.name,
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = TextPrimary,
                    )
                    Text(
                        text = fighter.codename,
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                    )
                }
                Surface(
                    color = ObsidianVoid.copy(alpha = 0.78f),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, ObsidianBorder),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.TouchApp,
                            contentDescription = "Drag to rotate 3D fighter",
                            tint = CyberCyan,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = "DRAG 360°",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                            color = TextSecondary,
                        )
                    }
                }
            }

            // Bottom overlay: Live animation clip preview chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            1f to ObsidianVoid.copy(alpha = 0.88f),
                        ),
                    )
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .align(Alignment.BottomCenter),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (fighter.animationClipsRequired.size >= 14) {
                    previewClips.forEach { clip ->
                        val active = selectedAnimIdx == clip.index
                        Surface(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clickable { onAnimSelect(clip.index) }
                                .testTag("preview_clip_${clip.label.lowercase()}"),
                            color = if (active) accent else ObsidianVoid.copy(alpha = 0.80f),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, if (active) ImperialGold else ObsidianBorder),
                        ) {
                            Text(
                                text = clip.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                ),
                                color = if (active) ObsidianVoid else TextPrimary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                } else if (loadedAnimNames.isNotEmpty()) {
                    loadedAnimNames.forEachIndexed { idx, clipName ->
                        val active = selectedAnimIdx == idx
                        Surface(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clickable { onAnimSelect(idx) }
                                .testTag("preview_clip_custom_$idx"),
                            color = if (active) accent else ObsidianVoid.copy(alpha = 0.80f),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, if (active) ImperialGold else ObsidianBorder),
                        ) {
                            Text(
                                text = clipName.uppercase().replace("_", " "),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                ),
                                color = if (active) ObsidianVoid else TextPrimary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                } else {
                    StatusPill(
                        label = "COMBAT STANCE · PROCEDURAL ARENA MOTION",
                        accentColor = accent,
                    )
                }
            }
        }
    }
}

@Composable
private fun FighterSwitchCard(
    fighter: FighterBlueprint,
    isSelected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val (accent, elementIcon) = elementStyle(fighter.element)
    Surface(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clickable(onClick = onSelect)
            .testTag("fighter_card_${fighter.id}"),
        color = if (isSelected) accent.copy(alpha = 0.18f) else ObsidianCard,
        shape = CutCornerShape(topStart = 10.dp, bottomEnd = 10.dp, topEnd = 4.dp, bottomStart = 4.dp),
        border = BorderStroke(
            width = if (isSelected) 2.dp else 1.dp,
            color = if (isSelected) accent else ObsidianBorder,
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = elementIcon,
                contentDescription = fighter.element.name,
                tint = accent,
                modifier = Modifier.size(18.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = fighter.name,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = fighter.archetype,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    color = if (isSelected) accent else TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (isSelected) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = stringResource(R.string.roster_selected_badge),
                    tint = EmeraldOnline,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun FighterDetailCard(
    fighter: FighterBlueprint,
    accent: Color,
    onPreview3D: () -> Unit,
    onConfirmFight: () -> Unit,
) {
    Surface(
        color = ObsidianCard,
        shape = CutCornerShape(topStart = 12.dp, bottomEnd = 12.dp, topEnd = 4.dp, bottomStart = 4.dp),
        border = BorderStroke(1.dp, ObsidianBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = fighter.archetype.uppercase(),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = accent,
                )
                StatusPill(label = stringResource(R.string.roster_asset_pending), accentColor = EmeraldOnline)
            }

            // Animated Combat Stats
            StatBar("ATK", fighter.attackRating, SolarCrimson)
            StatBar("SPD", fighter.speedRating, CyberCyan)
            StatBar("DEF", fighter.defenseRating, ImperialGold)

            // Signature abilities
            if (fighter.abilities.isNotEmpty()) {
                Text(
                    text = "SIGNATURE MOVES",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    color = TextMuted,
                )
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    fighter.abilities.forEach { ability ->
                        Text(
                            text = "• $ability",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onPreview3D,
                    border = BorderStroke(1.dp, CyberCyan.copy(alpha = 0.65f)),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("preview_3d_${fighter.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.ViewInAr,
                        contentDescription = "Open full 3D studio",
                        tint = CyberCyan,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "3D STUDIO",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        maxLines = 1,
                    )
                }

                Button(
                    onClick = onConfirmFight,
                    colors = ButtonDefaults.buttonColors(containerColor = accent),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("confirm_fight_${fighter.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.SportsMma,
                        contentDescription = null,
                        tint = ObsidianVoid,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "CONFIRM & FIGHT",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = ObsidianVoid,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun StatBar(label: String, value: Int, color: Color) {
    val animatedProgress by animateFloatAsState(
        targetValue = (value / 100f).coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 360),
        label = "stat_bar_$label",
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            modifier = Modifier.width(30.dp),
        )
        LinearProgressIndicator(
            progress = { animatedProgress },
            color = color,
            trackColor = ObsidianVoid,
            modifier = Modifier
                .weight(1f)
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp)),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "$value",
            style = MaterialTheme.typography.labelSmall,
            color = TextPrimary,
            modifier = Modifier.width(24.dp),
        )
    }
}
