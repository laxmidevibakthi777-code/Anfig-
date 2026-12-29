package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import com.example.auth.AuthUserSnapshot
import com.example.data.GameSettings
import com.example.data.MatchRegion
import com.example.engine.ArenaActionCommand
import com.example.multiplayer.GameWebSocketClient
import com.example.multiplayer.MultiplayerServerConfig
import com.example.multiplayer.OnlineFlowStage
import com.example.multiplayer.OnlineMultiplayerState
import com.example.multiplayer.ServerEndpointResolution
import com.example.multiplayer.WsConnectionState
import com.example.multiplayer.WsTelemetry
import com.example.system.NetworkStatus
import com.example.ui.screens.OnlineReadinessScreen
import com.example.ui.theme.AnimeLegendsTheme
import com.example.ui.viewmodel.MultiplayerUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w840dp-h400dp-land")
class MultiplayerClientServerTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `server endpoint config enforces wss in prod and rejects manual placeholders`() {
        assertTrue(MultiplayerServerConfig.resolve("") is ServerEndpointResolution.Unconfigured)
        assertTrue(MultiplayerServerConfig.resolve("UNCONFIGURED") is ServerEndpointResolution.Unconfigured)
        assertTrue(MultiplayerServerConfig.resolve("\"\"") is ServerEndpointResolution.Unconfigured)
        assertTrue(MultiplayerServerConfig.resolve("http://arena.example.com") is ServerEndpointResolution.Invalid)
        assertTrue(MultiplayerServerConfig.resolve("wss://user:pass@arena.example.com/ws") is ServerEndpointResolution.Invalid)
        assertTrue(MultiplayerServerConfig.resolve("ws://remote.example.com/ws") is ServerEndpointResolution.Invalid)

        val wss = MultiplayerServerConfig.resolve("wss://arena.example.com/ws")
        assertTrue(wss is ServerEndpointResolution.Configured)
        assertEquals("wss://arena.example.com/ws", (wss as ServerEndpointResolution.Configured).wsUrl)

        val localDebug = MultiplayerServerConfig.resolve("ws://127.0.0.1:8080/ws")
        assertTrue(localDebug is ServerEndpointResolution.Configured)
    }

    @Test
    fun `play online screen never exposes manual websocket url input`() {
        val state = MultiplayerUiState(
            authUser = AuthUserSnapshot(
                uid = "uid_123",
                displayName = "KairoPlayer",
                email = "kairo@example.com",
            ),
            onlineState = OnlineMultiplayerState(
                telemetry = WsTelemetry(
                    state = WsConnectionState.CONNECTED,
                    rttMs = 24L,
                    statusText = "Connected (24 ms)",
                ),
                stage = OnlineFlowStage.LOBBY_HUB,
                uid = "uid_123",
            ),
        )

        composeRule.setContent {
            AnimeLegendsTheme {
                OnlineReadinessScreen(
                    settings = GameSettings(),
                    networkStatus = NetworkStatus(
                        isConnected = true,
                        transportLabel = "Wi-Fi",
                        isMetered = false,
                        downstreamKbps = 50_000,
                        upstreamKbps = 25_000,
                    ),
                    multiplayerState = state,
                    onSignInClick = {},
                    onSignOutClick = {},
                    onEnsureConnected = {},
                    onRetryConnection = {},
                    onQuickMatch = {},
                    onCancelQuickMatch = {},
                    onCreateRoom = {},
                    onRoomCodeChange = {},
                    onJoinByCode = {},
                    onJoinOpenRoom = {},
                    onRefreshRooms = {},
                    onToggleReady = {},
                    onLeaveRoom = {},
                    onEnterOnlineArena = {},
                    onBack = {},
                )
            }
        }

        // Players must never configure networking infrastructure manually
        assertEquals(0, composeRule.onAllNodesWithTag("ws_endpoint_input").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("quick_match_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("create_public_room_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("create_private_room_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("room_code_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("join_room_code_button").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `android GameWebSocketClient completes full online room match against live Node server`() {
        val serverScript = listOf(
            File("server/src/index.js"),
            File("../server/src/index.js"),
        ).firstOrNull { it.exists() }
            ?: error("Could not locate server/src/index.js from ${File(".").absolutePath}")

        val pb = ProcessBuilder("node", serverScript.absolutePath)
            .redirectErrorStream(true)
        pb.environment()["PORT"] = "0"
        pb.environment()["ALLOW_DEV_TOKENS"] = "true"
        pb.environment()["FIREBASE_PROJECT_ID"] = "gen-lang-client-0072261309"

        val process = pb.start()
        val client1 = GameWebSocketClient()
        val client2 = GameWebSocketClient()

        try {
            val reader = BufferedReader(InputStreamReader(process.inputStream))
            val serverLogs = StringBuilder()
            var boundPort: Int? = null
            val portRegex = Regex("""Listening on 0\.0\.0\.0:(\d+)""")
            val deadline = System.currentTimeMillis() + 15_000L
            while (System.currentTimeMillis() < deadline) {
                val line = reader.readLine() ?: break
                serverLogs.appendLine(line)
                val match = portRegex.find(line)
                if (match != null) {
                    boundPort = match.groupValues[1].toInt()
                    break
                }
            }
            assertNotNull("Node server failed to log bound port. Output:\n$serverLogs", boundPort)
            val wsUrl = "ws://127.0.0.1:$boundPort/ws"

            val res1 = client1.connectConfigured(
                userId = "client_one",
                callsign = "KairoOne",
                fighterId = "kairo",
                region = MatchRegion.ASIA_SE.name,
                firebaseIdToken = "dev:client_one",
                endpointOverride = wsUrl,
            )
            val res2 = client2.connectConfigured(
                userId = "client_two",
                callsign = "RyujinTwo",
                fighterId = "ryujin",
                region = MatchRegion.ASIA_SE.name,
                firebaseIdToken = "dev:client_two",
                endpointOverride = wsUrl,
            )
            assertTrue(res1.isSuccess)
            assertTrue(res2.isSuccess)

            awaitCondition(12_000L, "Both clients authenticate and reach CONNECTED") {
                client1.state.value.telemetry.state == WsConnectionState.CONNECTED &&
                    client2.state.value.telemetry.state == WsConnectionState.CONNECTED &&
                    client1.state.value.sessionId != null &&
                    client2.state.value.sessionId != null
            }

            assertTrue(client1.createRoom(MatchRegion.ASIA_SE.name, "kairo", "KairoOne", isPrivate = false))
            awaitCondition(8_000L, "Client 1 enters ROOM_LOBBY with 6-char room code") {
                client1.state.value.stage == OnlineFlowStage.ROOM_LOBBY &&
                    (client1.state.value.currentRoom?.roomCode?.length ?: 0) == 6
            }

            val roomCode = client1.state.value.currentRoom!!.roomCode
            assertTrue(client2.joinRoomByCode(roomCode, "ryujin", "RyujinTwo"))

            awaitCondition(8_000L, "Both clients see 2 players in ROOM_LOBBY") {
                client1.state.value.currentRoom?.players?.size == 2 &&
                    client2.state.value.currentRoom?.players?.size == 2
            }

            val roomPlayers = client1.state.value.currentRoom!!.players
            assertEquals("kairo", roomPlayers.first { it.slot == 1 }.fighterId)
            assertEquals("ryujin", roomPlayers.first { it.slot == 2 }.fighterId)

            assertTrue(client1.setReady(true))
            assertTrue(client2.setReady(true))

            awaitCondition(12_000L, "Match countdown finishes and both enter IN_MATCH") {
                client1.state.value.stage == OnlineFlowStage.IN_MATCH &&
                    client2.state.value.stage == OnlineFlowStage.IN_MATCH &&
                    client1.state.value.matchSnapshot != null &&
                    client2.state.value.matchSnapshot != null
            }

            val startX = client1.state.value.matchSnapshot!!.p1.x
            client1.sendArenaInput(
                moveX = 1f,
                moveZ = 0f,
                isBlocking = false,
                jumpToken = 0,
                dodgeToken = 0,
                actionCommand = ArenaActionCommand.ATTACK,
                actionToken = 1,
            )

            awaitCondition(5_000L, "Server simulates movement and replicates to client 2") {
                val p1FromClient2 = client2.state.value.matchSnapshot?.p1
                p1FromClient2 != null && abs(p1FromClient2.x - startX) > 0.05f
            }

            assertTrue(client2.leaveRoom())
            awaitCondition(5_000L, "Client 1 receives authoritative OPPONENT_FORFEIT victory") {
                val result = client1.state.value.matchResult
                client1.state.value.stage == OnlineFlowStage.MATCH_RESULTS &&
                    result?.reason == "OPPONENT_FORFEIT" &&
                    result.winnerSlot == 1
            }
        } finally {
            client1.release()
            client2.release()
            process.destroy()
            process.waitFor(3, TimeUnit.SECONDS)
            if (process.isAlive) {
                process.destroyForcibly()
            }
        }
    }

    private fun awaitCondition(timeoutMs: Long, message: String, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (predicate()) return
            Thread.sleep(40L)
        }
        assertTrue("Timed out after ${timeoutMs}ms: $message", predicate())
    }
}
