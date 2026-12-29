package com.example

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import com.example.data.GameSettings
import com.example.system.NetworkStatus
import com.example.ui.components.CombatActionCluster
import com.example.ui.navigation.AppRoute
import com.example.ui.screens.GameModesScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.AnimeLegendsTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w840dp-h400dp-land")
class UiAndNavigationTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `home screen exposes all 6 main menu actions cleanly in landscape`() {
        var played = false
        var playedOnline = false
        var openedRoster = false
        var openedModes = false
        var openedSettings = false
        var openedProfile = false

        composeRule.setContent {
            AnimeLegendsTheme {
                HomeScreen(
                    settings = GameSettings(),
                    networkStatus = NetworkStatus(
                        isConnected = true,
                        transportLabel = "Wi-Fi",
                        isMetered = false,
                        downstreamKbps = 50_000,
                        upstreamKbps = 25_000,
                    ),
                    onPlay = { played = true },
                    onPlayOnline = { playedOnline = true },
                    onOpenRoster = { openedRoster = true },
                    onOpenGameModes = { openedModes = true },
                    onOpenSettings = { openedSettings = true },
                    onOpenProfile = { openedProfile = true },
                )
            }
        }

        val tags = listOf(
            "home_play_button",
            "play_online_button",
            "home_fighters_tile",
            "home_modes_tile",
            "home_settings_tile",
            "home_profile_tile",
        )
        tags.forEach { tag ->
            composeRule.onNodeWithTag(tag).assertIsDisplayed()
        }

        composeRule.onNodeWithTag("home_play_button").performClick()
        composeRule.onNodeWithTag("play_online_button").performClick()
        composeRule.onNodeWithTag("home_fighters_tile").performClick()
        composeRule.onNodeWithTag("home_modes_tile").performClick()
        composeRule.onNodeWithTag("home_settings_tile").performClick()
        composeRule.onNodeWithTag("home_profile_tile").performClick()

        assertTrue(played)
        assertTrue(playedOnline)
        assertTrue(openedRoster)
        assertTrue(openedModes)
        assertTrue(openedSettings)
        assertTrue(openedProfile)
    }

    @Test
    fun `game modes screen exposes 4 real modes and functional back button`() {
        var vsAi = false
        var training = false
        var online = false
        var studio = false
        var back = false

        composeRule.setContent {
            AnimeLegendsTheme {
                GameModesScreen(
                    settings = GameSettings(),
                    onVersusAi = { vsAi = true },
                    onFreeTraining = { training = true },
                    onPlayOnline = { online = true },
                    onFighterStudio = { studio = true },
                    onBack = { back = true },
                )
            }
        }

        composeRule.onNodeWithTag("mode_versus_ai_card").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("mode_free_training_card").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("mode_online_card").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("mode_studio_card").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("top_bar_back_button").assertIsDisplayed().performClick()

        assertTrue(vsAi)
        assertTrue(training)
        assertTrue(online)
        assertTrue(studio)
        assertTrue(back)
    }

    @Test
    fun `settings screen resets scroll when switching categories`() {
        composeRule.setContent {
            AnimeLegendsTheme {
                SettingsScreen(
                    settings = GameSettings(),
                    onSelectPreset = {},
                    onSelectFps = {},
                    onToggleDynamicRes = {},
                    onToggleBatterySaver = {},
                    onTogglePerfHud = {},
                    onMasterVolumeChange = {},
                    onMusicVolumeChange = {},
                    onSfxVolumeChange = {},
                    onToggleHaptics = {},
                    onJoystickOpacityChange = {},
                    onSelectButtonScale = {},
                    onResetDefaults = {},
                )
            }
        }

        // Scroll down inside Graphics category, switch to Audio, then back to Graphics:
        // top Graphics preset row must be visible immediately at scroll = 0.
        composeRule.onNodeWithTag("settings_detail_scroll").performTouchInput { swipeUp() }
        composeRule.onNodeWithTag("settings_tab_audio").performClick()
        composeRule.onNodeWithTag("slider_master_volume").assertIsDisplayed()

        composeRule.onNodeWithTag("settings_tab_controls").performClick()
        composeRule.onNodeWithTag("slider_joystick_opacity").assertIsDisplayed()

        composeRule.onNodeWithTag("settings_tab_system").performClick()
        composeRule.onNodeWithTag("reset_settings_button").assertIsDisplayed()

        composeRule.onNodeWithTag("settings_tab_graphics").performClick()
        composeRule.onNodeWithTag("preset_medium_button").assertIsDisplayed()
    }

    @Test
    fun `app routes include game modes and arena opponent mode route`() {
        assertEquals("game_modes", AppRoute.GameModes.route)
        assertEquals("arena?mode=dummy", AppRoute.Arena.createRoute(com.example.game.OpponentMode.DUMMY))
        assertEquals("arena?mode=local_ai", AppRoute.Arena.createRoute(com.example.game.OpponentMode.LOCAL_AI))
    }

    @Test
    fun `combat action cluster displays all 8 battle buttons with 48dp accessible touch targets`() {
        var shieldTriggered = false
        var specialTriggered = false

        composeRule.setContent {
            AnimeLegendsTheme {
                CombatActionCluster(
                    buttonScale = 0.85f,
                    hapticsEnabled = false,
                    playerEnergy = 100,
                    dodgeReady = true,
                    onJump = {},
                    onDodge = {},
                    onAttack = {},
                    onKick = {},
                    onBlockChange = {},
                    onSpecial = { specialTriggered = true },
                    onUltimate = {},
                    onShield = { shieldTriggered = true },
                )
            }
        }

        val actionTags = listOf(
            "arena_btn_shield",
            "arena_btn_ultimate",
            "arena_btn_special",
            "arena_btn_jump",
            "arena_btn_block",
            "arena_btn_dodge",
            "arena_btn_kick",
            "arena_btn_attack",
        )
        actionTags.forEach { tag ->
            composeRule.onNodeWithTag(tag)
                .assertIsDisplayed()
                .assertWidthIsAtLeast(48.dp)
                .assertHeightIsAtLeast(48.dp)
        }

        composeRule.onNodeWithTag("arena_btn_shield").performClick()
        composeRule.onNodeWithTag("arena_btn_special").performClick()
        assertTrue(shieldTriggered)
        assertTrue(specialTriggered)
    }
}
