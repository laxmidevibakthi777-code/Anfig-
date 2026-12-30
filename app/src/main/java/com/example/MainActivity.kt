package com.example

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
        runCatching {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }.onFailure { err ->
            Log.w(MAIN_TAG, "Unable to hide system bars", err)
        }
    }
}

private const val MAIN_TAG = "MainActivity"

private fun isThreeDRelatedRoute(route: String?): Boolean {
    if (route == null) return false
    return route == AppRoute.Roster.route ||
        route == AppRoute.ModelViewer.route ||
        route == AppRoute.OnlineArena.route ||
        route.startsWith(AppRoute.ROUTE_ARENA)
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
    var crashReport by remember { mutableStateOf(AnimeLegendsApplication.readLastCrash(context)) }
    var crashReportCopied by remember { mutableStateOf(false) }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: AppRoute.Home.route
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val networkStatus by viewModel.networkStatus.collectAsStateWithLifecycle()
    val multiplayerState by multiplayerViewModel.uiState.collectAsStateWithLifecycle()
    val showTopLevelNav = currentRoute in AppRoute.topLevelRoutes

    // Do not invoke CredentialManager automatically on cold launch (avoids HyperOS/Play Services crashes).
    // Existing signed-in Firebase users are restored from cache in MultiplayerViewModel.init.
    LaunchedEffect(settings.selectedRegion) {
        multiplayerViewModel.updateRegion(settings.selectedRegion)
    }

    val safeNavigate: (String) -> Unit = { target ->
        runCatching {
            val activeRoute = navController.currentBackStackEntry?.destination?.route
            if (activeRoute != target) {
                navController.navigate(target) {
                    launchSingleTop = true
                }
            }
        }.onFailure { err ->
            Log.e(MAIN_TAG, "Navigation failed for route '$target'", err)
        }
    }

    // Never retain/restore stale tab scroll or sub-state: every screen opens cleanly at its top position
    val navigateToTab: (String) -> Unit = { target ->
        runCatching {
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
        }.onFailure { err ->
            Log.e(MAIN_TAG, "Tab navigation failed for route '$target'", err)
        }
    }

    val safePopBack: () -> Unit = {
        runCatching {
            if (navController.previousBackStackEntry != null) {
                navController.popBackStack()
            } else {
                navigateToTab(AppRoute.Home.route)
            }
        }.onFailure { err ->
            Log.e(MAIN_TAG, "popBackStack failed", err)
            navigateToTab(AppRoute.Home.route)
        }
    }

    crashReport?.let { reportText ->
        AlertDialog(
            onDismissRequest = {
                AnimeLegendsApplication.clearLastCrash(context)
                crashReport = null
            },
            containerColor = ObsidianSurface,
            titleContentColor = SolarCrimson,
            textContentColor = TextPrimary,
            title = {
                Text(
                    text = stringResource(R.string.crash_dialog_title),
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.crash_dialog_intro),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                    Box(
                        modifier = Modifier
                            .heightIn(min = 100.dp, max = 220.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(ObsidianVoid)
                            .verticalScroll(rememberScrollState())
                            .padding(10.dp),
                    ) {
                        Text(
                            text = reportText,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                lineHeight = 14.sp,
                            ),
                            color = TextPrimary,
                            modifier = Modifier.testTag("crash_report_text"),
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        runCatching {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("Anime Legends Crash Report", reportText))
                            crashReportCopied = true
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CyberCyan, contentColor = ObsidianVoid),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("crash_report_copy_button"),
                ) {
                    Text(
                        text = stringResource(
                            if (crashReportCopied) R.string.crash_dialog_copied else R.string.crash_dialog_copy,
                        ),
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        AnimeLegendsApplication.clearLastCrash(context)
                        crashReport = null
                        crashReportCopied = false
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("crash_report_dismiss_button"),
                ) {
                    Text(
                        text = stringResource(R.string.crash_dialog_dismiss),
                        color = TextPrimary,
                    )
                }
            },
        )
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
                    val railScroll = rememberScrollState()
                    Column(
                        modifier = Modifier
                            .width(68.dp)
                            .fillMaxHeight()
                            .background(ObsidianRail)
                            .windowInsetsPadding(
                                WindowInsets.safeDrawing.only(
                                    WindowInsetsSides.Vertical + WindowInsetsSides.Start,
                                ),
                            )
                            .verticalScroll(railScroll)
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                    ) {
                        mainTabs.forEach { tab ->
                            val selected = currentRoute == tab.route
                            val bg = if (selected) SolarCrimson.copy(alpha = 0.28f) else androidx.compose.ui.graphics.Color.Transparent
                            val tint = if (selected) CyberCyan else TextMuted
                            Column(
                                modifier = Modifier
                                    .width(60.dp)
                                    .heightIn(min = 52.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { navigateToTab(tab.route) }
                                    .padding(vertical = 4.dp)
                                    .testTag(tab.testTag),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(46.dp)
                                        .height(28.dp)
                                        .background(bg, RoundedCornerShape(14.dp)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes),
                                        tint = tint,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = stringResource(tab.labelRes),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 9.5.sp,
                                        letterSpacing = 0.1.sp,
                                    ),
                                    color = tint,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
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
                    enterTransition = {
                        if (isThreeDRelatedRoute(initialState.destination.route) ||
                            isThreeDRelatedRoute(targetState.destination.route)
                        ) {
                            EnterTransition.None
                        } else {
                            fadeIn(tween(150))
                        }
                    },
                    exitTransition = {
                        if (isThreeDRelatedRoute(initialState.destination.route) ||
                            isThreeDRelatedRoute(targetState.destination.route)
                        ) {
                            ExitTransition.None
                        } else {
                            fadeOut(tween(110))
                        }
                    },
                    popEnterTransition = {
                        if (isThreeDRelatedRoute(initialState.destination.route) ||
                            isThreeDRelatedRoute(targetState.destination.route)
                        ) {
                            EnterTransition.None
                        } else {
                            fadeIn(tween(150))
                        }
                    },
                    popExitTransition = {
                        if (isThreeDRelatedRoute(initialState.destination.route) ||
                            isThreeDRelatedRoute(targetState.destination.route)
                        ) {
                            ExitTransition.None
                        } else {
                            fadeOut(tween(110))
                        }
                    },
                    modifier = Modifier.weight(1f).fillMaxSize(),
                ) {
                    composable(AppRoute.Home.route) {
                        HomeScreen(
                            settings = settings,
                            networkStatus = networkStatus,
                            onPlay = {
                                safeNavigate(AppRoute.Arena.createRoute(OpponentMode.LOCAL_AI))
                            },
                            onPlayOnline = { safeNavigate(AppRoute.OnlineReadiness.route) },
                            onOpenRoster = { navigateToTab(AppRoute.Roster.route) },
                            onOpenGameModes = { safeNavigate(AppRoute.GameModes.route) },
                            onOpenSettings = { navigateToTab(AppRoute.Settings.route) },
                            onOpenProfile = { navigateToTab(AppRoute.Profile.route) },
                        )
                    }

                    composable(AppRoute.GameModes.route) {
                        GameModesScreen(
                            settings = settings,
                            onSelectArena = viewModel::setSelectedArena,
                            onVersusAi = {
                                safeNavigate(AppRoute.Arena.createRoute(OpponentMode.LOCAL_AI))
                            },
                            onFreeTraining = {
                                safeNavigate(AppRoute.Arena.createRoute(OpponentMode.DUMMY))
                            },
                            onPlayOnline = { safeNavigate(AppRoute.OnlineReadiness.route) },
                            onFighterStudio = { safeNavigate(AppRoute.ModelViewer.route) },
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
                                safeNavigate(AppRoute.ModelViewer.route)
                            },
                            onConfirmFight = { fighterId ->
                                viewModel.setSelectedFighter(fighterId)
                                safeNavigate(AppRoute.Arena.createRoute(OpponentMode.LOCAL_AI))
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
                                safeNavigate(AppRoute.OnlineArena.route)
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
