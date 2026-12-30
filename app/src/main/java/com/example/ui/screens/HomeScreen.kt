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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.FighterElement
import com.example.data.GameCatalog
import com.example.data.GameSettings
import com.example.system.NetworkStatus
import com.example.ui.components.AmbientEmberOverlay
import com.example.ui.components.AnimeMenuTile
import com.example.ui.components.PrimaryActionBanner
import com.example.ui.components.StatusPill
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.CyberCyanContainer
import com.example.ui.theme.EmeraldOnline
import com.example.ui.theme.ImperialGold
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SolarCrimson
import com.example.ui.theme.SolarCrimsonDark
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun HomeScreen(
    settings: GameSettings,
    networkStatus: NetworkStatus,
    onPlay: () -> Unit,
    onPlayOnline: () -> Unit,
    onOpenRoster: () -> Unit,
    onOpenGameModes: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenProfile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val selectedFighter = GameCatalog.fighterById(settings.selectedFighterId)
    val elementAccent = when (selectedFighter.element) {
        FighterElement.SOLAR -> SolarCrimson
        FighterElement.STORM -> CyberCyan
        FighterElement.FROST -> ImperialGold
    }
    val heroPreviewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_home_hero_wide_1798512445401)
    } else {
        null
    }

    val scrollState = rememberScrollState()
    LaunchedEffect(Unit) {
        scrollState.scrollTo(0)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianVoid),
    ) {
        // Full-bleed widescreen twilight stone shrine backdrop
        AsyncImage(
            model = R.drawable.img_home_hero_wide_1798512445401,
            contentDescription = stringResource(R.string.home_hero_note),
            placeholder = heroPreviewPainter,
            error = heroPreviewPainter,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )

        // Deep black & dark navy cinematic contrast scrim
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0.0f to ObsidianVoid.copy(alpha = 0.94f),
                        0.48f to ObsidianVoid.copy(alpha = 0.78f),
                        0.78f to ObsidianVoid.copy(alpha = 0.42f),
                        1.0f to ObsidianVoid.copy(alpha = 0.62f),
                    ),
                ),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to ObsidianVoid.copy(alpha = 0.42f),
                        0.65f to Color.Transparent,
                        1.0f to ObsidianVoid.copy(alpha = 0.82f),
                    ),
                ),
        )

        AmbientEmberOverlay()

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
            contentAlignment = Alignment.TopCenter,
        ) {
            val compactHeight = maxHeight < 360.dp
            val useSingleColumn = maxWidth < 540.dp
            val isNarrowTwoCol = maxWidth < 760.dp
            val contentModifier = if (compactHeight || useSingleColumn) {
                Modifier
                    .fillMaxWidth()
                    .widthIn(max = 1080.dp)
                    .verticalScroll(scrollState)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            } else {
                Modifier
                    .fillMaxSize()
                    .widthIn(max = 1080.dp)
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            }

            Column(
                modifier = contentModifier,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                // Top Bar: Player Callsign + Season Badge + Region + Network + Settings
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Surface(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clickable(onClick = onOpenProfile)
                                .testTag("home_profile_chip"),
                            color = ObsidianCard.copy(alpha = 0.88f),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, ObsidianBorder),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Person,
                                    contentDescription = null,
                                    tint = CyberCyan,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = settings.playerCallsign,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        StatusPill(
                            label = stringResource(R.string.stage_badge_one),
                            accentColor = ImperialGold,
                            leadingIcon = Icons.Filled.Bolt,
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        StatusPill(
                            label = settings.selectedRegion.code,
                            accentColor = CyberCyan,
                        )
                        StatusPill(
                            label = if (networkStatus.isConnected) networkStatus.transportLabel.uppercase() else "OFFLINE",
                            accentColor = if (networkStatus.isConnected) EmeraldOnline else SolarCrimson,
                        )
                        IconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier.testTag("home_quick_settings_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Settings,
                                contentDescription = stringResource(R.string.nav_settings),
                                tint = TextPrimary,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                if (useSingleColumn) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        HomeBrandAndPrimaryActions(
                            isCompact = isNarrowTwoCol,
                            onPlay = onPlay,
                            onPlayOnline = onPlayOnline,
                        )
                        HomeSecondaryMenuGrid(
                            selectedFighterName = selectedFighter.name,
                            selectedFighterTitle = selectedFighter.archetype,
                            elementAccent = elementAccent,
                            targetFps = settings.targetFps,
                            onOpenRoster = onOpenRoster,
                            onOpenGameModes = onOpenGameModes,
                            onOpenSettings = onOpenSettings,
                            onOpenProfile = onOpenProfile,
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (!compactHeight) Modifier.weight(1f) else Modifier),
                        horizontalArrangement = Arrangement.spacedBy(if (isNarrowTwoCol) 12.dp else 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Left Column: Brand + Primary Play & Play Online CTAs
                        Column(
                            modifier = Modifier.weight(0.47f),
                            verticalArrangement = Arrangement.Center,
                        ) {
                            HomeBrandAndPrimaryActions(
                                isCompact = isNarrowTwoCol,
                                onPlay = onPlay,
                                onPlayOnline = onPlayOnline,
                            )
                        }

                        // Right Column: Selected Fighter Banner + 4 Main Menu Action Tiles
                        Column(
                            modifier = Modifier.weight(0.53f),
                            verticalArrangement = Arrangement.Center,
                        ) {
                            HomeSecondaryMenuGrid(
                                selectedFighterName = selectedFighter.name,
                                selectedFighterTitle = selectedFighter.archetype,
                                elementAccent = elementAccent,
                                targetFps = settings.targetFps,
                                onOpenRoster = onOpenRoster,
                                onOpenGameModes = onOpenGameModes,
                                onOpenSettings = onOpenSettings,
                                onOpenProfile = onOpenProfile,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeBrandAndPrimaryActions(
    isCompact: Boolean,
    onPlay: () -> Unit,
    onPlayOnline: () -> Unit,
) {
    val logoPreviewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_game_logo_1798550438696)
    } else {
        null
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Surface(
            modifier = Modifier
                .size(if (isCompact) 52.dp else 64.dp)
                .testTag("home_game_logo"),
            shape = CircleShape,
            color = Color(0xFF000813),
            border = BorderStroke(
                width = 1.5.dp,
                brush = Brush.linearGradient(
                    colors = listOf(ImperialGold, SolarCrimson, CyberCyan),
                ),
            ),
            shadowElevation = 8.dp,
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

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = stringResource(R.string.game_title_main),
                style = MaterialTheme.typography.displayLarge.copy(
                    fontSize = if (isCompact) 21.sp else 27.sp,
                    lineHeight = if (isCompact) 24.sp else 30.sp,
                    letterSpacing = if (isCompact) 0.6.sp else 1.2.sp,
                ),
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(14.dp)
                        .height(3.dp)
                        .background(SolarCrimson),
                )
                Text(
                    text = stringResource(R.string.game_title_sub),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = if (isCompact) 10.sp else 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = if (isCompact) 1.0.sp else 1.8.sp,
                    ),
                    color = CyberCyan,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    Spacer(modifier = Modifier.height(if (isCompact) 10.dp else 14.dp))

    PrimaryActionBanner(
        title = stringResource(R.string.home_play_label),
        subtitle = stringResource(R.string.home_play_sub),
        icon = Icons.Filled.PlayArrow,
        gradientStart = SolarCrimson,
        gradientEnd = SolarCrimsonDark,
        borderAccent = ImperialGold,
        trailingBadge = "1V1 ARENA",
        onClick = onPlay,
        testTag = "home_play_button",
    )

    Spacer(modifier = Modifier.height(8.dp))

    PrimaryActionBanner(
        title = stringResource(R.string.home_play_online),
        subtitle = stringResource(R.string.home_play_online_sub),
        icon = Icons.Filled.Public,
        gradientStart = CyberCyanContainer,
        gradientEnd = ObsidianCard,
        borderAccent = CyberCyan,
        trailingBadge = "ONLINE PVP",
        onClick = onPlayOnline,
        testTag = "play_online_button",
    )
}

@Composable
private fun HomeSecondaryMenuGrid(
    selectedFighterName: String,
    selectedFighterTitle: String,
    elementAccent: Color,
    targetFps: Int,
    onOpenRoster: () -> Unit,
    onOpenGameModes: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenProfile: () -> Unit,
) {
    // Active Fighter Banner (tap opens Character Selection)
    Surface(
        color = ObsidianVoid.copy(alpha = 0.80f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, elementAccent.copy(alpha = 0.55f)),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .clickable(onClick = onOpenRoster)
            .testTag("home_selected_fighter_banner"),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "ACTIVE FIGHTER",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = selectedFighterName,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "· $selectedFighterTitle",
                        style = MaterialTheme.typography.labelSmall,
                        color = elementAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            StatusPill(
                label = "$targetFps FPS",
                accentColor = ImperialGold,
            )
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = stringResource(R.string.home_fighters_label),
                tint = TextSecondary,
                modifier = Modifier.size(18.dp),
            )
        }
    }

    Spacer(modifier = Modifier.height(10.dp))

    // Row 1: Character Selection + Game Modes
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        AnimeMenuTile(
            title = stringResource(R.string.home_fighters_label),
            subtitle = stringResource(R.string.home_fighters_sub),
            icon = Icons.Filled.Groups,
            accent = CyberCyan,
            onClick = onOpenRoster,
            testTag = "home_fighters_tile",
            modifier = Modifier.weight(1f),
        )
        AnimeMenuTile(
            title = stringResource(R.string.home_modes_label),
            subtitle = stringResource(R.string.home_modes_sub),
            icon = Icons.Filled.SportsEsports,
            accent = SolarCrimson,
            onClick = onOpenGameModes,
            testTag = "home_modes_tile",
            modifier = Modifier.weight(1f),
        )
    }

    Spacer(modifier = Modifier.height(10.dp))

    // Row 2: Settings + Profile
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        AnimeMenuTile(
            title = stringResource(R.string.home_settings_label),
            subtitle = stringResource(R.string.home_settings_sub),
            icon = Icons.Filled.Tune,
            accent = ImperialGold,
            onClick = onOpenSettings,
            testTag = "home_settings_tile",
            modifier = Modifier.weight(1f),
        )
        AnimeMenuTile(
            title = stringResource(R.string.home_profile_label),
            subtitle = stringResource(R.string.home_profile_sub),
            icon = Icons.Filled.Person,
            accent = EmeraldOnline,
            onClick = onOpenProfile,
            testTag = "home_profile_tile",
            modifier = Modifier.weight(1f),
        )
    }
}
