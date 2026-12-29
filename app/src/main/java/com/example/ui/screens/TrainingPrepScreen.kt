package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.GameCatalog
import com.example.data.GameSettings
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
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SolarCrimson
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun TrainingPrepScreen(
    settings: GameSettings,
    deviceSpecs: DeviceSpecs,
    onBack: () -> Unit,
    onOpenRoster: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val selectedFighter = GameCatalog.fighterById(settings.selectedFighterId)
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_arena_bg_1798510889834)
    } else {
        null
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianVoid)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 920.dp)
                .padding(horizontal = 16.dp),
        ) {
            ScreenTopBar(
                title = stringResource(R.string.training_title),
                subtitle = stringResource(R.string.training_subtitle),
                onBack = onBack,
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(14.dp)),
            ) {
                AsyncImage(
                    model = R.drawable.img_arena_bg_1798510889834,
                    contentDescription = stringResource(R.string.training_subtitle),
                    placeholder = previewPainter,
                    error = previewPainter,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                0.0f to ObsidianVoid.copy(alpha = 0.90f),
                                0.65f to ObsidianVoid.copy(alpha = 0.48f),
                                1.0f to ObsidianVoid.copy(alpha = 0.2f),
                            ),
                        ),
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(16.dp),
                ) {
                    StatusPill(
                        label = "FILAMENT 3D · NEXT STAGE",
                        accentColor = CyberCyan,
                        leadingIcon = Icons.Filled.ViewInAr,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.training_notice_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextPrimary,
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            GamingPanel(borderColor = CyberCyan.copy(alpha = 0.35f)) {
                Text(
                    text = stringResource(R.string.training_notice_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            }

            Spacer(modifier = Modifier.height(20.dp))
            SectionHeader(stringResource(R.string.training_gpu_title), accentColor = EmeraldOnline)
            Spacer(modifier = Modifier.height(10.dp))

            GamingPanel(
                borderColor = if (deviceSpecs.supportsFilamentGles3) EmeraldOnline.copy(alpha = 0.4f) else SolarCrimson.copy(alpha = 0.5f),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (deviceSpecs.supportsFilamentGles3) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                            contentDescription = null,
                            tint = if (deviceSpecs.supportsFilamentGles3) EmeraldOnline else SolarCrimson,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "OpenGL ES ${deviceSpecs.glEsVersionText}",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                        )
                    }
                    StatusPill(
                        label = if (deviceSpecs.supportsFilamentGles3) "FILAMENT READY" else "GLES 3.0 NEEDED",
                        accentColor = if (deviceSpecs.supportsFilamentGles3) EmeraldOnline else SolarCrimson,
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = if (deviceSpecs.supportsFilamentGles3) {
                        "This device supports OpenGL ES 3.0+, meeting Google Filament's real-time PBR rendering baseline."
                    } else {
                        "Google Filament requires OpenGL ES 3.0+. Stage 2 will automatically select fallback shader paths if supported."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }

            Spacer(modifier = Modifier.height(20.dp))
            SectionHeader(stringResource(R.string.training_selected_loadout), accentColor = ImperialGold)
            Spacer(modifier = Modifier.height(10.dp))

            GamingPanel(borderColor = ImperialGold.copy(alpha = 0.35f)) {
                Text(
                    text = selectedFighter.name,
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                )
                Text(
                    text = "${selectedFighter.codename} · Preset ${settings.graphicsPreset.displayName} (${settings.targetFps} FPS target)",
                    style = MaterialTheme.typography.bodySmall,
                    color = ImperialGold,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Expected GLB: ${selectedFighter.assetPath}",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onOpenRoster,
                    colors = ButtonDefaults.buttonColors(containerColor = CyberCyan),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("training_change_fighter_button"),
                ) {
                    Text(
                        text = "INSPECT FIGHTER BLUEPRINTS",
                        style = MaterialTheme.typography.labelLarge,
                        color = ObsidianVoid,
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
            SectionHeader(stringResource(R.string.training_assets_title), accentColor = AmberPending)
            Spacer(modifier = Modifier.height(10.dp))

            GameCatalog.stage2AssetRequirements.forEach { asset ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                    color = ObsidianVoid.copy(alpha = 0.9f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, ObsidianBorder),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.HourglassTop,
                            contentDescription = null,
                            tint = AmberPending,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = asset.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary,
                                )
                                StatusPill(label = asset.stageTarget.uppercase(), accentColor = AmberPending)
                            }
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = asset.expectedPath,
                                style = MaterialTheme.typography.labelSmall,
                                color = CyberCyan,
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = asset.detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
