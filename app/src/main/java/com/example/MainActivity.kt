package com.example

import android.content.pm.ActivityInfo
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.game.OpponentMode
import com.example.ui.navigation.AppRoute
import com.example.ui.screens.ArenaScreen
import com.example.ui.screens.GameModesScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ModelViewerScreen
import com.example.ui.screens.OnlineReadinessScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.RoadmapScreen
import com.example.ui.screens.RosterScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TrainingPrepScreen
import com.example.ui.theme.AnimeLegendsTheme
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianRail
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SolarCrimson
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.viewmodel.MainViewModel
import com.example.ui.viewmodel.MultiplayerViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        hideSystemBars()

        setContent {
            AnimeLegendsTheme {
                AnimeLegendsApp()
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemBars()
        }
    }

    private fun hideSystemBars() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }
}

private data class BottomNavTab(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
)

private val mainTabs = listOf(
    BottomNavTab(
        route = AppRoute.Home.route,
        labelRes = R.string.nav_home,
        selectedIcon = Icons.Filled.Home,
        unselectedIcon = Icons.Outlined.Home,
        testTag = "nav_home",
    ),
    BottomNavTab(
        route = AppRoute.Roster.route,
        labelRes = R.string.nav_roster,
        selectedIcon = Icons.Filled.Groups,
        unselectedIcon = Icons.Outlined.Groups,
        testTag = "nav_roster",
    ),
    BottomNavTab(
        route = AppRoute.Profile.route,
        labelRes = R.string.nav_profile,
        selectedIcon = Icons.Filled.Person,
        unselectedIcon = Icons.Outlined.Person,
        testTag = "nav_profile",
    ),
    BottomNavTab(
        route = AppRoute.Settings.route,
        labelRes = R.string.nav_settings,
        selectedIcon = Icons.Filled.Settings,
        unselectedIcon = Icons.Outlined.Settings,
        testTag = "nav_settings",
    ),
)

@Composable
fun AnimeLegendsApp(
    viewModel: MainViewModel = viewModel(),
    multiplayerViewModel: MultiplayerViewModel = viewModel(),
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: AppRoute.Home.route
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val networkStatus by viewModel.networkStatus.collectAsStateWithLifecycle()
    val multiplayerState by multiplayerViewModel.uiState.collectAsStateWithLifecycle()
    val showTopLevelNav = currentRoute in AppRoute.topLevelRoutes

    LaunchedEffect(Unit) {
        multiplayerViewModel.attemptAutoSignIn(context)
    }
    LaunchedEffect(settings.selectedRegion) {
        multiplayerViewModel.updateRegion(settings.selectedRegion)
    }

    // Never retain/restore stale tab scroll or sub-state: every screen opens cleanly at its top position
    val navigateToTab: (String) -> Unit = { target ->
        if (currentRoute != target) {
            navController.navigate(target) {
                popUpTo(navController.graph.findStartDestination().id) {
                    inclusive = false
                    saveState = false
                }
                launchSingleTop = true
                restoreState = false
            }
        }
    }

    val safePopBack: () -> Unit = {
        if (navController.previousBackStackEntry != null) {
            navController.popBackStack()
        } else {
            navigateToTab(AppRoute.Home.route)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 560.dp && showTopLevelNav

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = ObsidianVoid,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (showTopLevelNav && !useNavRail) {
                    NavigationBar(
                        containerColor = ObsidianSurface,
                        contentColor = TextPrimary,
                        tonalElevation = 0.dp,
                        windowInsets = WindowInsets.navigationBars,
                    ) {
                        mainTabs.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateToTab(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes),
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(tab.labelRes),
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = CyberCyan,
                                    selectedTextColor = CyberCyan,
                                    indicatorColor = SolarCrimson.copy(alpha = 0.25f),
                                    unselectedIconColor = TextMuted,
                                    unselectedTextColor = TextMuted,
                                ),
                                modifier = Modifier.testTag(tab.testTag),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = ObsidianRail,
                        contentColor = TextPrimary,
                        windowInsets = WindowInsets.safeDrawing.only(
                            WindowInsetsSides.Vertical + WindowInsetsSides.Start,
                        ),
                    ) {
                        mainTabs.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTab(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes),
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(tab.labelRes),
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = CyberCyan,
                                    selectedTextColor = CyberCyan,
                                    indicatorColor = SolarCrimson.copy(alpha = 0.28f),
                                    unselectedIconColor = TextMuted,
                                    unselectedTextColor = TextMuted,
                                ),
                                modifier = Modifier.testTag(tab.testTag),
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(ObsidianBorder.copy(alpha = 0.5f)),
                    )
                }

                NavHost(
                    navController = navController,
                    startDestination = AppRoute.Home.route,
                    enterTransition = { fadeIn(tween(180)) },
                    exitTransition = { fadeOut(tween(130)) },
                    popEnterTransition = { fadeIn(tween(160)) },
                    popExitTransition = { fadeOut(tween(130)) },
                    modifier = Modifier.weight(1f).fillMaxSize(),
                ) {
                    composable(AppRoute.Home.route) {
                        HomeScreen(
                            settings = settings,
                            networkStatus = networkStatus,
                            onPlay = {
                                navController.navigate(AppRoute.Arena.createRoute(OpponentMode.LOCAL_AI))
                            },
                            onPlayOnline = { navController.navigate(AppRoute.OnlineReadiness.route) },
                            onOpenRoster = { navigateToTab(AppRoute.Roster.route) },
                            onOpenGameModes = { navController.navigate(AppRoute.GameModes.route) },
                            onOpenSettings = { navigateToTab(AppRoute.Settings.route) },
                            onOpenProfile = { navigateToTab(AppRoute.Profile.route) },
                        )
                    }

                    composable(AppRoute.GameModes.route) {
                        GameModesScreen(
                            settings = settings,
                            onVersusAi = {
                                navController.navigate(AppRoute.Arena.createRoute(OpponentMode.LOCAL_AI))
                            },
                            onFreeTraining = {
                                navController.navigate(AppRoute.Arena.createRoute(OpponentMode.DUMMY))
                            },
                            onPlayOnline = { navController.navigate(AppRoute.OnlineReadiness.route) },
                            onFighterStudio = { navController.navigate(AppRoute.ModelViewer.route) },
                            onBack = safePopBack,
                        )
                    }

                    composable(AppRoute.Roster.route) {
                        RosterScreen(
                            settings = settings,
                            deviceSpecs = viewModel.deviceSpecs,
                            onSelectFighter = viewModel::setSelectedFighter,
                            onPreview3D = { fighterId ->
                                viewModel.setSelectedFighter(fighterId)
                                navController.navigate(AppRoute.ModelViewer.route)
                            },
                            onConfirmFight = { fighterId ->
                                viewModel.setSelectedFighter(fighterId)
                                navController.navigate(AppRoute.Arena.createRoute(OpponentMode.LOCAL_AI))
                            },
                        )
                    }

                    composable(AppRoute.Profile.route) {
                        ProfileScreen(
                            settings = settings,
                            deviceSpecs = viewModel.deviceSpecs,
                            multiplayerState = multiplayerState,
                            onSignInClick = { ctx ->
                                multiplayerViewModel.signInWithGoogle(
                                    activityContext = ctx,
                                    callsign = settings.playerCallsign,
                                    region = settings.selectedRegion,
                                    selectedFighterId = settings.selectedFighterId,
                                )
                            },
                            onSignOutClick = multiplayerViewModel::signOut,
                            onSaveCallsign = { newCallsign ->
                                viewModel.setCallsign(newCallsign)
                                multiplayerViewModel.syncCloudProfile(
                                    callsign = newCallsign,
                                    region = settings.selectedRegion,
                                    selectedFighterId = settings.selectedFighterId,
                                )
                            },
                            onSelectRegion = { newRegion ->
                                viewModel.setRegion(newRegion)
                                multiplayerViewModel.syncCloudProfile(
                                    callsign = settings.playerCallsign,
                                    region = newRegion,
                                    selectedFighterId = settings.selectedFighterId,
                                )
                            },
                            onApplyRecommendedPreset = viewModel::applyRecommendedPreset,
                        )
                    }

                    composable(AppRoute.Settings.route) {
                        SettingsScreen(
                            settings = settings,
                            onSelectPreset = viewModel::setGraphicsPreset,
                            onSelectFps = viewModel::setTargetFps,
                            onToggleDynamicRes = viewModel::setDynamicResolution,
                            onToggleBatterySaver = viewModel::setBatterySaver,
                            onTogglePerfHud = viewModel::setShowPerformanceHud,
                            onMasterVolumeChange = viewModel::setMasterVolume,
                            onMusicVolumeChange = viewModel::setMusicVolume,
                            onSfxVolumeChange = viewModel::setSfxVolume,
                            onToggleHaptics = viewModel::setHapticsEnabled,
                            onJoystickOpacityChange = viewModel::setJoystickOpacity,
                            onSelectButtonScale = viewModel::setButtonScale,
                            onToggleTiltMovement = viewModel::setTiltMovementEnabled,
                            onTiltSensitivityChange = viewModel::setTiltSensitivity,
                            onResetDefaults = viewModel::resetSettings,
                        )
                    }

                    composable(AppRoute.OnlineReadiness.route) {
                        OnlineReadinessScreen(
                            settings = settings,
                            networkStatus = networkStatus,
                            multiplayerState = multiplayerState,
                            onSignInClick = { ctx ->
                                multiplayerViewModel.signInWithGoogle(
                                    activityContext = ctx,
                                    callsign = settings.playerCallsign,
                                    region = settings.selectedRegion,
                                    selectedFighterId = settings.selectedFighterId,
                                )
                            },
                            onSignOutClick = multiplayerViewModel::signOut,
                            onEnsureConnected = {
                                multiplayerViewModel.ensureServerConnected(
                                    callsign = settings.playerCallsign,
                                    region = settings.selectedRegion,
                                    fighterId = settings.selectedFighterId,
                                )
                            },
                            onRetryConnection = {
                                multiplayerViewModel.retryServerConnection(
                                    callsign = settings.playerCallsign,
                                    region = settings.selectedRegion,
                                    fighterId = settings.selectedFighterId,
                                )
                            },
                            onQuickMatch = {
                                multiplayerViewModel.quickMatch(
                                    callsign = settings.playerCallsign,
                                    fighterId = settings.selectedFighterId,
                                    region = settings.selectedRegion,
                                )
                            },
                            onCancelQuickMatch = multiplayerViewModel::cancelQuickMatch,
                            onCreateRoom = { isPrivate ->
                                multiplayerViewModel.createRoom(
                                    callsign = settings.playerCallsign,
                                    fighterId = settings.selectedFighterId,
                                    region = settings.selectedRegion,
                                    isPrivate = isPrivate,
                                )
                            },
                            onRoomCodeChange = multiplayerViewModel::updateRoomCodeDraft,
                            onJoinByCode = {
                                multiplayerViewModel.joinRoomByCode(
                                    callsign = settings.playerCallsign,
                                    fighterId = settings.selectedFighterId,
                                )
                            },
                            onJoinOpenRoom = { roomId ->
                                multiplayerViewModel.joinOpenRoom(
                                    roomId = roomId,
                                    callsign = settings.playerCallsign,
                                    fighterId = settings.selectedFighterId,
                                )
                            },
                            onRefreshRooms = {
                                multiplayerViewModel.refreshRooms(settings.selectedRegion)
                            },
                            onToggleReady = multiplayerViewModel::toggleReady,
                            onLeaveRoom = multiplayerViewModel::leaveRoom,
                            onEnterOnlineArena = {
                                navController.navigate(AppRoute.OnlineArena.route) {
                                    launchSingleTop = true
                                }
                            },
                            onBack = safePopBack,
                        )
                    }

                    composable(AppRoute.TrainingPrep.route) {
                        TrainingPrepScreen(
                            settings = settings,
                            deviceSpecs = viewModel.deviceSpecs,
                            onBack = safePopBack,
                            onOpenRoster = {
                                safePopBack()
                                navigateToTab(AppRoute.Roster.route)
                            },
                        )
                    }

                    composable(AppRoute.ModelViewer.route) {
                        ModelViewerScreen(
                            settings = settings,
                            deviceSpecs = viewModel.deviceSpecs,
                            onSelectFighter = viewModel::setSelectedFighter,
                            onBack = safePopBack,
                        )
                    }

                    composable(
                        route = AppRoute.Arena.ROUTE_PATTERN,
                        arguments = listOf(
                            navArgument(AppRoute.Arena.ARG_MODE) {
                                defaultValue = OpponentMode.LOCAL_AI.name.lowercase()
                            },
                        ),
                    ) { entry ->
                        val rawMode = entry.arguments?.getString(AppRoute.Arena.ARG_MODE)
                        val mode = if (rawMode.equals(OpponentMode.DUMMY.name, ignoreCase = true)) {
                            OpponentMode.DUMMY
                        } else {
                            OpponentMode.LOCAL_AI
                        }
                        ArenaScreen(
                            settings = settings,
                            deviceSpecs = viewModel.deviceSpecs,
                            initialOpponentMode = mode,
                            onBack = safePopBack,
                            onToggleTilt = viewModel::setTiltMovementEnabled,
                        )
                    }

                    composable(AppRoute.OnlineArena.route) {
                        val leaveAndPop: () -> Unit = {
                            multiplayerViewModel.leaveRoom()
                            safePopBack()
                        }
                        ArenaScreen(
                            settings = settings,
                            deviceSpecs = viewModel.deviceSpecs,
                            onBack = leaveAndPop,
                            onToggleTilt = viewModel::setTiltMovementEnabled,
                            onlineState = multiplayerState.onlineState,
                            onSendOnlineInput = multiplayerViewModel::sendArenaInput,
                            onRequestRematch = multiplayerViewModel::requestRematch,
                            onLeaveOnlineMatch = leaveAndPop,
                        )
                    }

                    composable(AppRoute.Roadmap.route) {
                        RoadmapScreen(
                            onBack = safePopBack,
                        )
                    }
                }
            }
        }
    }
}
