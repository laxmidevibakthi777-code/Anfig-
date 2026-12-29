package com.example.ui.navigation

import com.example.game.OpponentMode

sealed class AppRoute(val route: String) {
    data object Home : AppRoute(ROUTE_HOME)
    data object Roster : AppRoute(ROUTE_ROSTER)
    data object Profile : AppRoute(ROUTE_PROFILE)
    data object Settings : AppRoute(ROUTE_SETTINGS)
    data object GameModes : AppRoute(ROUTE_GAME_MODES)
    data object OnlineReadiness : AppRoute(ROUTE_ONLINE_READINESS)
    data object TrainingPrep : AppRoute(ROUTE_TRAINING_PREP)
    data object ModelViewer : AppRoute(ROUTE_MODEL_VIEWER)
    data object Arena : AppRoute(ROUTE_ARENA) {
        const val ARG_MODE = "mode"
        const val ROUTE_PATTERN = "arena?mode={mode}"

        fun createRoute(mode: OpponentMode = OpponentMode.LOCAL_AI): String =
            "arena?mode=${mode.name.lowercase()}"
    }
    data object OnlineArena : AppRoute(ROUTE_ONLINE_ARENA)
    data object Roadmap : AppRoute(ROUTE_ROADMAP)

    companion object {
        const val ROUTE_HOME = "home"
        const val ROUTE_ROSTER = "roster"
        const val ROUTE_PROFILE = "profile"
        const val ROUTE_SETTINGS = "settings"
        const val ROUTE_GAME_MODES = "game_modes"
        const val ROUTE_ONLINE_READINESS = "online_readiness"
        const val ROUTE_TRAINING_PREP = "training_prep"
        const val ROUTE_MODEL_VIEWER = "model_viewer"
        const val ROUTE_ARENA = "arena"
        const val ROUTE_ONLINE_ARENA = "online_arena"
        const val ROUTE_ROADMAP = "roadmap"

        val topLevelRoutes: Set<String> = setOf(
            ROUTE_HOME,
            ROUTE_ROSTER,
            ROUTE_PROFILE,
            ROUTE_SETTINGS,
        )
    }
}
