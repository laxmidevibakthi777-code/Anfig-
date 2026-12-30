package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.core.app.ApplicationProvider
import com.example.engine.HdrEnvironmentBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w840dp-h400dp-land")
class AppNavigationCrashTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private fun pumpFrames(durationMs: Long = 350L) {
        var remaining = durationMs
        while (remaining > 0L) {
            val step = minOf(remaining, 50L)
            composeRule.mainClock.advanceTimeBy(step)
            remaining -= step
        }
        composeRule.runOnIdle { }
    }

    @Test
    fun `clicking every home button and nav rail tab does not crash`() {
        composeRule.mainClock.autoAdvance = false
        pumpFrames(300L)
        composeRule.onNodeWithTag("home_play_button").assertIsDisplayed()

        // 1. Game Modes -> select submitted arenas -> 3D Studio -> back -> back
        composeRule.onNodeWithTag("home_modes_tile").performClick()
        pumpFrames(300L)
        composeRule.onNodeWithTag("arena_map_card_chinese_palace").performClick()
        pumpFrames(150L)
        composeRule.onNodeWithTag("arena_map_card_chinese_palace").performTouchInput { swipeLeft() }
        pumpFrames(150L)
        composeRule.onNodeWithTag("arena_map_card_metro_skyline").performClick()
        pumpFrames(150L)
        composeRule.onNodeWithTag("arena_map_card_sakura_citadel").performClick()
        pumpFrames(150L)
        composeRule.onNodeWithTag("mode_studio_card").assertIsDisplayed().performClick()
        pumpFrames(300L)
        composeRule.onNodeWithTag("viewer_fighter_haruka").performClick()
        pumpFrames(150L)
        composeRule.onNodeWithTag("viewer_back_button").assertIsDisplayed().performClick()
        pumpFrames(300L)
        composeRule.onNodeWithTag("top_bar_back_button").assertIsDisplayed().performClick()
        pumpFrames(300L)

        // 2. Online Readiness -> back
        composeRule.onNodeWithTag("play_online_button").performClick()
        pumpFrames(300L)
        composeRule.onNodeWithTag("top_bar_back_button").assertIsDisplayed().performClick()
        pumpFrames(300L)

        // 3. Roster (switch across submitted fighters) -> Profile -> Settings -> Home
        composeRule.onNodeWithTag("home_fighters_tile").performClick()
        pumpFrames(300L)
        composeRule.onNodeWithTag("fighter_card_kairo").performTouchInput { swipeLeft() }
        pumpFrames(150L)
        composeRule.onNodeWithTag("fighter_card_hina").performClick()
        pumpFrames(150L)
        composeRule.onNodeWithTag("fighter_card_hina").performTouchInput { swipeLeft() }
        pumpFrames(150L)
        composeRule.onNodeWithTag("fighter_card_aiko").performClick()
        pumpFrames(150L)
        composeRule.onNodeWithTag("nav_profile").performClick()
        pumpFrames(300L)
        composeRule.onNodeWithTag("nav_settings").performClick()
        pumpFrames(300L)
        composeRule.onNodeWithTag("nav_home").performClick()
        pumpFrames(300L)

        // 4. Settings & Profile tiles from Home
        composeRule.onNodeWithTag("home_settings_tile").performClick()
        pumpFrames(300L)
        composeRule.onNodeWithTag("nav_home").performClick()
        pumpFrames(300L)
        composeRule.onNodeWithTag("home_profile_tile").performClick()
        pumpFrames(300L)
        composeRule.onNodeWithTag("nav_home").performClick()
        pumpFrames(300L)

        // 5. Play -> Arena (continuous animation loop safe with autoAdvance = false)
        composeRule.onNodeWithTag("home_play_button").performClick()
        pumpFrames(350L)
        val hasBack = composeRule.onAllNodesWithTag("arena_back_button").fetchSemanticsNodes().isNotEmpty()
        val hasErrorBack = composeRule.onAllNodesWithTag("arena_error_back_button").fetchSemanticsNodes().isNotEmpty()
        assertTrue("Expected Arena back control to be visible", hasBack || hasErrorBack)
    }

    @Test
    fun `crash report logger writes reads and clears report`() {
        val appContext = ApplicationProvider.getApplicationContext<AnimeLegendsApplication>()
        AnimeLegendsApplication.clearLastCrash(appContext)
        assertNull(AnimeLegendsApplication.readLastCrash(appContext))

        AnimeLegendsApplication.writeCrashReport(
            context = appContext,
            thread = Thread.currentThread(),
            throwable = IllegalStateException("Synthetic test crash"),
        )
        val saved = AnimeLegendsApplication.readLastCrash(appContext)
        assertNotNull(saved)
        assertTrue(saved!!.contains("Synthetic test crash"))
        assertTrue(saved.contains("ANIME LEGENDS CRASH REPORT"))

        AnimeLegendsApplication.clearLastCrash(appContext)
        assertNull(AnimeLegendsApplication.readLastCrash(appContext))
        assertFalse(File(appContext.filesDir, "last_crash.txt").exists())
    }

    @Test
    fun `equirectangular mipmap level calculation matches Filament expectations`() {
        assertEquals(9, HdrEnvironmentBuilder.maxMipLevels(256, 128))
        assertEquals(8, HdrEnvironmentBuilder.maxMipLevels(192, 96))
        assertEquals(1, HdrEnvironmentBuilder.maxMipLevels(1, 1))
    }
}
