package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.SportsMma
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ArenaMapBlueprint
import com.example.data.GameCatalog
import com.example.data.GameSettings
import com.example.ui.components.ScreenTopBar
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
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
fun GameModesScreen(
    settings: GameSettings,
    onVersusAi: () -> Unit,
    onFreeTraining: () -> Unit,
    onPlayOnline: () -> Unit,
    onFighterStudio: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onSelectArena: (String) -> Unit = {},
) {
    val activeFighter = GameCatalog.fighterById(settings.selectedFighterId)
    val activeArena = GameCatalog.arenaById(settings.selectedArenaId)
    val scrollState = rememberScrollState()
    LaunchedEffect(Unit) {
        scrollState.scrollTo(0)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianVoid),
    ) {
        Image(
            painter = painterResource(R.drawable.img_arena_bg_1798510889834),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to ObsidianVoid.copy(alpha = 0.88f),
                        0.5f to ObsidianVoid.copy(alpha = 0.78f),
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
                    title = stringResource(R.string.modes_title),
                    subtitle = stringResource(R.string.modes_subtitle),
                    onBack = onBack,
                    trailingContent = {
                        StatusPill(
                            label = "${activeFighter.name} · ${activeArena.name}",
                            accentColor = CyberCyan,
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
                val twoColumns = maxWidth >= 580.dp
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 1040.dp)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SectionHeader(
                        title = stringResource(R.string.modes_arena_section),
                        accentColor = ImperialGold,
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        GameCatalog.arenas.forEach { arena ->
                            ArenaMapSelectCard(
                                arena = arena,
                                isSelected = arena.id == activeArena.id,
                                onSelect = { onSelectArena(arena.id) },
                            )
                        }
                    }

                    if (twoColumns) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            ModeSelectCard(
                                title = "1V1 VERSUS AI",
                                subtitle = "Battle an active AI opponent in ${activeArena.name}.",
                                badge = "ARCADE DUEL",
                                icon = Icons.Filled.SportsMma,
                                accent = SolarCrimson,
                                onClick = onVersusAi,
                                testTag = "mode_versus_ai_card",
                                modifier = Modifier.weight(1f),
                            )
                            ModeSelectCard(
                                title = "FREE TRAINING",
                                subtitle = "Practice combos, specials & tilt movement vs a sparring dummy.",
                                badge = "PRACTICE",
                                icon = Icons.Filled.FitnessCenter,
                                accent = ImperialGold,
                                onClick = onFreeTraining,
                                testTag = "mode_free_training_card",
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            ModeSelectCard(
                                title = "ONLINE MULTIPLAYER",
                                subtitle = "Quick Match or Custom Rooms against real fighters worldwide.",
                                badge = "LIVE PVP",
                                icon = Icons.Filled.Public,
                                accent = CyberCyan,
                                onClick = onPlayOnline,
                                testTag = "mode_online_card",
                                modifier = Modifier.weight(1f),
                            )
                            ModeSelectCard(
                                title = "3D FIGHTER STUDIO",
                                subtitle = "Inspect fighter animations in 360° or import custom .GLB models.",
                                badge = "360° VIEWER",
                                icon = Icons.Filled.ViewInAr,
                                accent = EmeraldOnline,
                                onClick = onFighterStudio,
                                testTag = "mode_studio_card",
                                modifier = Modifier.weight(1f),
                            )
                        }
                    } else {
                        ModeSelectCard(
                            title = "1V1 VERSUS AI",
                            subtitle = "Battle an active AI opponent in ${activeArena.name}.",
                            badge = "ARCADE DUEL",
                            icon = Icons.Filled.SportsMma,
                            accent = SolarCrimson,
                            onClick = onVersusAi,
                            testTag = "mode_versus_ai_card",
                        )
                        ModeSelectCard(
                            title = "FREE TRAINING",
                            subtitle = "Practice combos, specials & tilt movement vs a sparring dummy.",
                            badge = "PRACTICE",
                            icon = Icons.Filled.FitnessCenter,
                            accent = ImperialGold,
                            onClick = onFreeTraining,
                            testTag = "mode_free_training_card",
                        )
                        ModeSelectCard(
                            title = "ONLINE MULTIPLAYER",
                            subtitle = "Quick Match or Custom Rooms against real fighters worldwide.",
                            badge = "LIVE PVP",
                            icon = Icons.Filled.Public,
                            accent = CyberCyan,
                            onClick = onPlayOnline,
                            testTag = "mode_online_card",
                        )
                        ModeSelectCard(
                            title = "3D FIGHTER STUDIO",
                            subtitle = "Inspect fighter animations in 360° or import custom .GLB models.",
                            badge = "360° VIEWER",
                            icon = Icons.Filled.ViewInAr,
                            accent = EmeraldOnline,
                            onClick = onFighterStudio,
                            testTag = "mode_studio_card",
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ArenaMapSelectCard(
    arena: ArenaMapBlueprint,
    isSelected: Boolean,
    onSelect: () -> Unit,
) {
    val (accent, icon) = when (arena.id) {
        "chinese_palace" -> ImperialGold to Icons.Filled.AccountBalance
        "metro_skyline" -> CyberCyan to Icons.Filled.LocationCity
        else -> SolarCrimson to Icons.Filled.Landscape
    }
    Surface(
        modifier = Modifier
            .widthIn(min = 216.dp, max = 264.dp)
            .heightIn(min = 56.dp)
            .clickable(onClick = onSelect)
            .testTag("arena_map_card_${arena.id}"),
        color = if (isSelected) accent.copy(alpha = 0.18f) else ObsidianCard.copy(alpha = 0.90f),
        shape = CutCornerShape(topStart = 12.dp, bottomEnd = 12.dp, topEnd = 4.dp, bottomStart = 4.dp),
        border = BorderStroke(
            width = if (isSelected) 2.dp else 1.dp,
            color = if (isSelected) accent else ObsidianBorder,
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(accent.copy(alpha = 0.16f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = arena.name,
                    tint = accent,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = arena.name,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = arena.subtitle,
                    style = MaterialTheme.typography.labelSmall,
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
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun ModeSelectCard(
    title: String,
    subtitle: String,
    badge: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 96.dp)
            .clickable(onClick = onClick)
            .testTag(testTag),
        color = ObsidianCard.copy(alpha = 0.92f),
        shape = CutCornerShape(topStart = 16.dp, bottomEnd = 16.dp, topEnd = 4.dp, bottomStart = 4.dp),
        border = BorderStroke(1.3.dp, accent.copy(alpha = 0.65f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .background(accent.copy(alpha = 0.16f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(28.dp),
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                StatusPill(label = badge, accentColor = accent)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = "Launch $title",
                tint = accent,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}
