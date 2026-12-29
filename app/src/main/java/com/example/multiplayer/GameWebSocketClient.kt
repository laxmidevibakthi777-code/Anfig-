package com.example.multiplayer

import android.util.Log
import com.example.data.GameCatalog
import com.example.engine.ArenaActionCommand
import com.example.game.AnimState
import com.example.game.AttackKind
import com.example.game.FighterCombatState
import com.example.game.HitEvent
import com.example.game.HitImpactType
import com.example.game.MatchPhase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlin.math.min

enum class WsConnectionState(val label: String) {
    UNCONFIGURED("NOT CONFIGURED"),
    DISCONNECTED("OFFLINE"),
    CONNECTING("CONNECTING"),
    CONNECTED("ONLINE"),
    RECONNECTING("RECONNECTING"),
    ERROR("CONNECTION FAILED"),
}

enum class OnlineFlowStage {
    LOBBY_HUB,
    MATCHMAKING,
    ROOM_LOBBY,
    MATCH_STARTING,
    IN_MATCH,
    MATCH_RESULTS,
}

data class WsTelemetry(
    val state: WsConnectionState = WsConnectionState.DISCONNECTED,
    val rttMs: Long? = null,
    val reconnectAttempt: Int = 0,
    val lastServerTick: Long = 0L,
    val statusText: String = "Connecting to multiplayer servers…",
    val errorText: String? = null,
)

data class ServerRoomSummary(
    val roomId: String,
    val roomCode: String,
    val region: String,
    val hostCallsign: String,
    val hostFighterId: String,
    val createdAtMs: Long,
)

data class RoomPlayerInfo(
    val slot: Int,
    val uid: String,
    val callsign: String,
    val fighterId: String,
    val ready: Boolean,
    val wantsRematch: Boolean,
    val connected: Boolean,
)

data class ActiveRoomState(
    val roomId: String,
    val roomCode: String,
    val region: String,
    val mode: String,
    val isPrivate: Boolean,
    val status: String,
    val hostUid: String,
    val players: List<RoomPlayerInfo>,
) {
    fun slotForUid(uid: String?): Int? = players.firstOrNull { it.uid == uid }?.slot
}

data class RemoteFighterSnapshot(
    val hp: Int = 1000,
    val maxHp: Int = 1000,
    val energy: Int = 35,
    val x: Float = 0f,
    val y: Float = 0f,
    val z: Float = 0f,
    val yawDeg: Float = 90f,
    val state: FighterCombatState = FighterCombatState.IDLE,
    val animState: AnimState = AnimState.IDLE,
    val attackKind: AttackKind = AttackKind.NONE,
    val comboStep: Int = 0,
    val isKick: Boolean = false,
    val isRunning: Boolean = false,
    val isKnockback: Boolean = false,
    val shieldActive: Boolean = false,
    val shieldCooldownSec: Float = 0f,
    val specialCooldownSec: Float = 0f,
    val chargeProgress: Float = 0f,
    val comboCount: Int = 0,
    val maxCombo: Int = 0,
    val dodgeReady: Boolean = true,
    val zone: String = "CENTRAL PLAZA",
)

data class AuthoritativeMatchSnapshot(
    val roomId: String,
    val tick: Long,
    val roundTimeSec: Int,
    val elapsedSec: Float,
    val matchPhase: MatchPhase,
    val p1: RemoteFighterSnapshot,
    val p2: RemoteFighterSnapshot,
    val lastHitEvent: HitEvent?,
)

data class OnlineMatchResult(
    val roomId: String,
    val winnerSlot: Int,
    val winnerUid: String?,
    val winnerCallsign: String?,
    val reason: String,
    val durationSec: Float,
    val p1Hp: Int,
    val p2Hp: Int,
    val p1MaxCombo: Int,
    val p2MaxCombo: Int,
    val p1Uid: String?,
    val p2Uid: String?,
)

data class OnlineMultiplayerState(
    val telemetry: WsTelemetry = WsTelemetry(),
    val stage: OnlineFlowStage = OnlineFlowStage.LOBBY_HUB,
    val sessionId: String? = null,
    val uid: String? = null,
    val openRooms: List<ServerRoomSummary> = emptyList(),
    val currentRoom: ActiveRoomState? = null,
    val matchmakingMessage: String? = null,
    val countdownSec: Int = 0,
    val matchSnapshot: AuthoritativeMatchSnapshot? = null,
    val matchResult: OnlineMatchResult? = null,
    val opponentStatusNotice: String? = null,
    val actionError: String? = null,
)

class GameWebSocketClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(15, TimeUnit.SECONDS)
        .build()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var webSocket: WebSocket? = null
    private var heartbeatJob: Job? = null
    private var reconnectJob: Job? = null

    private var activeEndpoint: String = ""
    private var activeAuthToken: String? = null
    private var activeUserId: String? = null
    private var activeCallsign: String = "StrikerZero"
    private var activeFighterId: String = "kairo"
    private var activeRegion: String = "ASIA_SE"
    private var activeSessionId: String? = null
    private var activeReconnectToken: String? = null

    private var manualDisconnect = false
    private var lastPingSentAtMs: Long = 0L

    private val _state = MutableStateFlow(OnlineMultiplayerState())
    val state: StateFlow<OnlineMultiplayerState> = _state.asStateFlow()

    fun connectConfigured(
        userId: String?,
        callsign: String,
        fighterId: String,
        region: String,
        firebaseIdToken: String?,
        endpointOverride: String? = null,
    ): Result<Unit> {
        return when (val resolution = MultiplayerServerConfig.resolve(endpointOverride)) {
            is ServerEndpointResolution.Unconfigured -> {
                disconnectInternal(clearSession = true)
                _state.update {
                    it.copy(
                        telemetry = WsTelemetry(
                            state = WsConnectionState.UNCONFIGURED,
                            statusText = resolution.playerMessage,
                            errorText = resolution.playerMessage,
                        ),
                    )
                }
                Result.failure(IllegalStateException(resolution.playerMessage))
            }
            is ServerEndpointResolution.Invalid -> {
                disconnectInternal(clearSession = true)
                _state.update {
                    it.copy(
                        telemetry = WsTelemetry(
                            state = WsConnectionState.ERROR,
                            statusText = resolution.playerMessage,
                            errorText = resolution.playerMessage,
                        ),
                    )
                }
                Result.failure(IllegalArgumentException(resolution.playerMessage))
            }
            is ServerEndpointResolution.Configured -> {
                if (firebaseIdToken.isNullOrBlank()) {
                    val msg = "Please sign in with Google to authenticate your online session."
                    _state.update {
                        it.copy(
                            telemetry = WsTelemetry(
                                state = WsConnectionState.DISCONNECTED,
                                statusText = msg,
                                errorText = msg,
                            ),
                        )
                    }
                    return Result.failure(IllegalStateException(msg))
                }

                // If already connected with the same UID & endpoint, avoid churning the live socket
                val current = _state.value
                if (webSocket != null &&
                    current.telemetry.state == WsConnectionState.CONNECTED &&
                    activeEndpoint == resolution.wsUrl &&
                    activeUserId == userId
                ) {
                    return Result.success(Unit)
                }

                manualDisconnect = false
                reconnectJob?.cancel()
                heartbeatJob?.cancel()
                webSocket?.close(1000, "Refreshing session")
                webSocket = null

                if (activeUserId != userId) {
                    activeSessionId = null
                    activeReconnectToken = null
                }

                activeEndpoint = resolution.wsUrl
                activeUserId = userId
                activeCallsign = callsign
                activeFighterId = GameCatalog.normalizeFighterId(fighterId)
                activeRegion = region
                activeAuthToken = firebaseIdToken

                openSocket(attempt = 0)
                Result.success(Unit)
            }
        }
    }

    private fun openSocket(attempt: Int) {
        val connState = if (attempt == 0) WsConnectionState.CONNECTING else WsConnectionState.RECONNECTING
        _state.update {
            it.copy(
                telemetry = it.telemetry.copy(
                    state = connState,
                    reconnectAttempt = attempt,
                    statusText = if (attempt == 0) {
                        "Connecting to multiplayer server…"
                    } else {
                        "Reconnecting to match (attempt $attempt/$MAX_RECONNECT_ATTEMPTS)…"
                    },
                    errorText = null,
                ),
            )
        }

        val requestBuilder = Request.Builder().url(activeEndpoint)
        activeAuthToken?.takeIf { it.isNotBlank() }?.let { token ->
            requestBuilder.addHeader("Authorization", "Bearer $token")
        }

        val socket = client.newWebSocket(
            requestBuilder.build(),
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    sendHandshake(webSocket)
                    startHeartbeat(webSocket)
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    handleServerPacket(text)
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(1000, null)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    heartbeatJob?.cancel()
                    if (manualDisconnect) return
                    // 4001 = rejected auth; 4002 = replaced by newer session -> don't retry automatically
                    if (code == 4001 || code == 4002) {
                        val msg = reason.ifBlank { "Session ended by server ($code)." }
                        activeSessionId = null
                        activeReconnectToken = null
                        _state.update {
                            it.copy(
                                telemetry = it.telemetry.copy(
                                    state = WsConnectionState.ERROR,
                                    rttMs = null,
                                    statusText = msg,
                                    errorText = msg,
                                ),
                            )
                        }
                        return
                    }
                    scheduleReconnect(reason.ifBlank { "Connection closed unexpectedly." })
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    heartbeatJob?.cancel()
                    val friendly = friendlyConnectionError(t, response)
                    Log.w(TAG, "WebSocket failure: $friendly", t)
                    if (manualDisconnect) return
                    scheduleReconnect(friendly)
                }
            },
        )
        webSocket = socket
    }

    private fun sendHandshake(socket: WebSocket) {
        val resumeSid = activeSessionId
        val resumeTok = activeReconnectToken
        val packet = if (!resumeSid.isNullOrBlank() && !resumeTok.isNullOrBlank()) {
            JSONObject().apply {
                put("type", "resume_session")
                put("sessionId", resumeSid)
                put("reconnectToken", resumeTok)
                put("idToken", activeAuthToken ?: JSONObject.NULL)
                put("callsign", activeCallsign)
                put("fighterId", activeFighterId)
                put("region", activeRegion)
            }
        } else {
            JSONObject().apply {
                put("type", "hello")
                put("protocolVersion", 2)
                put("idToken", activeAuthToken ?: JSONObject.NULL)
                put("callsign", activeCallsign)
                put("fighterId", activeFighterId)
                put("region", activeRegion)
            }
        }
        socket.send(packet.toString())
    }

    private fun startHeartbeat(socket: WebSocket) {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (true) {
                delay(PING_INTERVAL_MS)
                lastPingSentAtMs = System.currentTimeMillis()
                val ping = JSONObject().apply {
                    put("type", "ping")
                    put("ts", lastPingSentAtMs)
                }
                if (!socket.send(ping.toString())) break
            }
        }
    }

    fun joinQuickMatch(region: String, fighterId: String, callsign: String): Boolean {
        return sendPacket(
            JSONObject().apply {
                put("type", "matchmaking_join")
                put("region", region)
                put("fighterId", fighterId)
                put("callsign", callsign)
            },
        )
    }

    fun cancelQuickMatch(): Boolean {
        return sendPacket(JSONObject().apply { put("type", "matchmaking_cancel") })
    }

    fun createRoom(region: String, fighterId: String, callsign: String, isPrivate: Boolean): Boolean {
        return sendPacket(
            JSONObject().apply {
                put("type", "create_room")
                put("region", region)
                put("fighterId", fighterId)
                put("callsign", callsign)
                put("isPrivate", isPrivate)
            },
        )
    }

    fun joinRoomByCode(roomCode: String, fighterId: String, callsign: String): Boolean {
        return sendPacket(
            JSONObject().apply {
                put("type", "join_room")
                put("roomCode", roomCode.trim().uppercase())
                put("fighterId", fighterId)
                put("callsign", callsign)
            },
        )
    }

    fun joinRoomById(roomId: String, fighterId: String, callsign: String): Boolean {
        return sendPacket(
            JSONObject().apply {
                put("type", "join_room")
                put("roomId", roomId)
                put("fighterId", fighterId)
                put("callsign", callsign)
            },
        )
    }

    fun refreshRooms(region: String): Boolean {
        activeRegion = region
        return sendPacket(
            JSONObject().apply {
                put("type", "list_rooms")
                put("region", region)
            },
        )
    }

    fun setReady(ready: Boolean): Boolean {
        return sendPacket(
            JSONObject().apply {
                put("type", "set_ready")
                put("ready", ready)
            },
        )
    }

    fun setFighter(fighterId: String): Boolean {
        activeFighterId = fighterId
        return sendPacket(
            JSONObject().apply {
                put("type", "set_fighter")
                put("fighterId", fighterId)
            },
        )
    }

    fun leaveRoom(): Boolean {
        val sent = sendPacket(JSONObject().apply { put("type", "leave_room") })
        _state.update {
            it.copy(
                stage = OnlineFlowStage.LOBBY_HUB,
                currentRoom = null,
                countdownSec = 0,
                matchSnapshot = null,
                matchResult = null,
                opponentStatusNotice = null,
            )
        }
        return sent
    }

    fun requestRematch(): Boolean {
        return sendPacket(JSONObject().apply { put("type", "rematch_request") })
    }

    fun sendArenaInput(
        moveX: Float,
        moveZ: Float,
        isBlocking: Boolean,
        jumpToken: Int,
        dodgeToken: Int,
        actionCommand: ArenaActionCommand,
        actionToken: Int,
    ): Boolean = sendArenaInput(
        moveX = moveX,
        moveZ = moveZ,
        isBlocking = isBlocking,
        isChargingAttack = false,
        jumpToken = jumpToken,
        dodgeToken = dodgeToken,
        shieldToken = 0,
        actionCommand = actionCommand,
        actionToken = actionToken,
    )

    fun sendArenaInput(
        moveX: Float,
        moveZ: Float,
        isBlocking: Boolean,
        isChargingAttack: Boolean,
        jumpToken: Int,
        dodgeToken: Int,
        shieldToken: Int,
        actionCommand: ArenaActionCommand,
        actionToken: Int,
    ): Boolean {
        return sendPacket(
            JSONObject().apply {
                put("type", "input")
                put("moveX", moveX.toDouble())
                put("moveZ", moveZ.toDouble())
                put("isBlocking", isBlocking)
                put("isChargingAttack", isChargingAttack)
                put("jumpToken", jumpToken)
                put("dodgeToken", dodgeToken)
                put("shieldToken", shieldToken)
                put("action", actionCommand.name)
                put("actionToken", actionToken)
            },
        )
    }

    fun clearError() {
        _state.update { it.copy(actionError = null) }
    }

    private fun sendPacket(json: JSONObject): Boolean {
        val socket = webSocket ?: run {
            _state.update {
                it.copy(actionError = "Not connected to multiplayer server.")
            }
            return false
        }
        val ok = socket.send(json.toString())
        if (!ok) {
            _state.update { it.copy(actionError = "Failed to send command to server.") }
        }
        return ok
    }

    private fun handleServerPacket(rawJson: String) {
        try {
            val json = JSONObject(rawJson)
            when (json.optString("type")) {
                "welcome", "session_resumed" -> {
                    activeSessionId = json.optString("sessionId").takeIf { it.isNotBlank() }
                    activeReconnectToken = json.optString("reconnectToken").takeIf { it.isNotBlank() }
                    val uid = json.optString("uid").takeIf { it.isNotBlank() } ?: activeUserId
                    val msg = json.optString("message", "Connected to multiplayer server.")
                    _state.update {
                        it.copy(
                            sessionId = activeSessionId,
                            uid = uid,
                            telemetry = it.telemetry.copy(
                                state = WsConnectionState.CONNECTED,
                                reconnectAttempt = 0,
                                statusText = msg,
                                errorText = null,
                            ),
                            actionError = null,
                        )
                    }
                }
                "auth_error" -> {
                    val err = json.optString("message", "Server authentication failed.")
                    activeSessionId = null
                    activeReconnectToken = null
                    _state.update {
                        it.copy(
                            telemetry = it.telemetry.copy(
                                state = WsConnectionState.ERROR,
                                statusText = err,
                                errorText = err,
                            ),
                            actionError = err,
                        )
                    }
                }
                "pong" -> {
                    val sentTs = json.optLong("ts", lastPingSentAtMs)
                    val rtt = (System.currentTimeMillis() - sentTs).coerceAtLeast(0L)
                    _state.update {
                        it.copy(
                            telemetry = it.telemetry.copy(
                                rttMs = rtt,
                                statusText = "Connected (${rtt} ms)",
                            ),
                        )
                    }
                }
                "room_list" -> {
                    val roomsArr = json.optJSONArray("rooms") ?: JSONArray()
                    val parsed = buildList {
                        for (i in 0 until roomsArr.length()) {
                            val obj = roomsArr.getJSONObject(i)
                            add(
                                ServerRoomSummary(
                                    roomId = obj.optString("roomId"),
                                    roomCode = obj.optString("roomCode"),
                                    region = obj.optString("region"),
                                    hostCallsign = obj.optString("hostCallsign"),
                                    hostFighterId = obj.optString("hostFighterId"),
                                    createdAtMs = obj.optLong("createdAt", 0L),
                                ),
                            )
                        }
                    }
                    _state.update { it.copy(openRooms = parsed) }
                }
                "matchmaking_status" -> {
                    val mmState = json.optString("state", "IDLE")
                    val msg = json.optString("message")
                    _state.update {
                        it.copy(
                            stage = if (mmState == "SEARCHING") OnlineFlowStage.MATCHMAKING else OnlineFlowStage.LOBBY_HUB,
                            matchmakingMessage = msg.takeIf { s -> s.isNotBlank() },
                            actionError = null,
                        )
                    }
                }
                "room_state" -> {
                    val room = parseRoomState(json)
                    val nextStage = when (room.status) {
                        "STARTING" -> OnlineFlowStage.MATCH_STARTING
                        "IN_MATCH" -> OnlineFlowStage.IN_MATCH
                        "RESULTS" -> OnlineFlowStage.MATCH_RESULTS
                        else -> OnlineFlowStage.ROOM_LOBBY
                    }
                    _state.update {
                        it.copy(
                            stage = nextStage,
                            currentRoom = room,
                            matchmakingMessage = null,
                            actionError = null,
                        )
                    }
                }
                "room_left" -> {
                    _state.update {
                        it.copy(
                            stage = OnlineFlowStage.LOBBY_HUB,
                            currentRoom = null,
                            matchSnapshot = null,
                            matchResult = null,
                            countdownSec = 0,
                            opponentStatusNotice = null,
                        )
                    }
                }
                "match_starting" -> {
                    val sec = json.optInt("countdownSec", 3)
                    _state.update {
                        it.copy(
                            stage = OnlineFlowStage.MATCH_STARTING,
                            countdownSec = sec,
                            matchResult = null,
                            opponentStatusNotice = null,
                        )
                    }
                }
                "match_started" -> {
                    val snapJson = json.optJSONObject("snapshot")
                    val snap = snapJson?.let { parseMatchSnapshot(json.optString("roomId"), it) }
                    _state.update {
                        it.copy(
                            stage = OnlineFlowStage.IN_MATCH,
                            countdownSec = 0,
                            matchSnapshot = snap,
                            matchResult = null,
                            opponentStatusNotice = null,
                            telemetry = it.telemetry.copy(lastServerTick = snap?.tick ?: 0L),
                        )
                    }
                }
                "match_snapshot" -> {
                    val snap = parseMatchSnapshot(json.optString("roomId"), json)
                    _state.update {
                        it.copy(
                            stage = if (snap.matchPhase == MatchPhase.FIGHTING) OnlineFlowStage.IN_MATCH else it.stage,
                            matchSnapshot = snap,
                            telemetry = it.telemetry.copy(lastServerTick = snap.tick),
                        )
                    }
                }
                "match_results" -> {
                    val res = OnlineMatchResult(
                        roomId = json.optString("roomId"),
                        winnerSlot = json.optInt("winnerSlot", 0),
                        winnerUid = json.optString("winnerUid").takeIf { it.isNotBlank() && it != "null" },
                        winnerCallsign = json.optString("winnerCallsign").takeIf { it.isNotBlank() && it != "null" },
                        reason = json.optString("reason", "KO"),
                        durationSec = json.optDouble("durationSec", 0.0).toFloat(),
                        p1Hp = json.optInt("p1Hp", 0),
                        p2Hp = json.optInt("p2Hp", 0),
                        p1MaxCombo = json.optInt("p1MaxCombo", 0),
                        p2MaxCombo = json.optInt("p2MaxCombo", 0),
                        p1Uid = json.optString("p1Uid").takeIf { it.isNotBlank() && it != "null" },
                        p2Uid = json.optString("p2Uid").takeIf { it.isNotBlank() && it != "null" },
                    )
                    _state.update {
                        it.copy(
                            stage = OnlineFlowStage.MATCH_RESULTS,
                            matchResult = res,
                        )
                    }
                }
                "opponent_connection_status" -> {
                    val reconnecting = json.optBoolean("reconnecting", false)
                    val msg = json.optString("message")
                    _state.update {
                        it.copy(
                            opponentStatusNotice = if (reconnecting) msg else null,
                        )
                    }
                }
                "error" -> {
                    val msg = json.optString("message", "Server request rejected.")
                    _state.update { it.copy(actionError = msg) }
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed parsing server packet", t)
        }
    }

    private fun parseRoomState(json: JSONObject): ActiveRoomState {
        val arr = json.optJSONArray("players") ?: JSONArray()
        val players = buildList {
            for (i in 0 until arr.length()) {
                val p = arr.getJSONObject(i)
                add(
                    RoomPlayerInfo(
                        slot = p.optInt("slot", i + 1),
                        uid = p.optString("uid"),
                        callsign = p.optString("callsign"),
                        fighterId = GameCatalog.normalizeFighterId(p.optString("fighterId", "kairo")),
                        ready = p.optBoolean("ready", false),
                        wantsRematch = p.optBoolean("wantsRematch", false),
                        connected = p.optBoolean("connected", true),
                    ),
                )
            }
        }
        return ActiveRoomState(
            roomId = json.optString("roomId"),
            roomCode = json.optString("roomCode"),
            region = json.optString("region"),
            mode = json.optString("mode"),
            isPrivate = json.optBoolean("isPrivate", false),
            status = json.optString("status", "WAITING"),
            hostUid = json.optString("hostUid"),
            players = players,
        )
    }

    private fun parseMatchSnapshot(roomId: String, json: JSONObject): AuthoritativeMatchSnapshot {
        fun parseFighter(obj: JSONObject?): RemoteFighterSnapshot {
            if (obj == null) return RemoteFighterSnapshot()
            val rawState = obj.optString("state", "IDLE")
            val parsedState = runCatching { FighterCombatState.valueOf(rawState) }
                .getOrDefault(FighterCombatState.IDLE)
            val rawAnim = obj.optString("animState", "IDLE")
            val parsedAnim = runCatching { AnimState.valueOf(rawAnim) }
                .getOrDefault(AnimState.IDLE)
            val rawAttack = obj.optString("attackKind", "NONE")
            val parsedAttack = runCatching { AttackKind.valueOf(rawAttack) }
                .getOrDefault(AttackKind.NONE)
            return RemoteFighterSnapshot(
                hp = obj.optInt("hp", 1000),
                maxHp = obj.optInt("maxHp", 1000),
                energy = obj.optInt("energy", 35),
                x = obj.optDouble("x", 0.0).toFloat(),
                y = obj.optDouble("y", 0.0).toFloat(),
                z = obj.optDouble("z", 0.0).toFloat(),
                yawDeg = obj.optDouble("yawDeg", 90.0).toFloat(),
                state = parsedState,
                animState = parsedAnim,
                attackKind = parsedAttack,
                comboStep = obj.optInt("comboStep", 0),
                isKick = obj.optBoolean("isKick", false),
                isRunning = obj.optBoolean("isRunning", false),
                isKnockback = obj.optBoolean("isKnockback", false),
                shieldActive = obj.optBoolean("shieldActive", false),
                shieldCooldownSec = obj.optDouble("shieldCooldownSec", 0.0).toFloat(),
                specialCooldownSec = obj.optDouble("specialCooldownSec", 0.0).toFloat(),
                chargeProgress = obj.optDouble("chargeProgress", 0.0).toFloat(),
                comboCount = obj.optInt("comboCount", 0),
                maxCombo = obj.optInt("maxCombo", 0),
                dodgeReady = obj.optBoolean("dodgeReady", true),
                zone = obj.optString("zone", "CENTRAL PLAZA"),
            )
        }

        val hitObj = json.optJSONObject("lastHitEvent")
        val hitEvent = hitObj?.let { h ->
            val typeStr = h.optString("type", "NORMAL")
            val impactType = runCatching { HitImpactType.valueOf(typeStr) }
                .getOrDefault(HitImpactType.NORMAL)
            HitEvent(
                id = h.optLong("id", 0L),
                damage = h.optInt("damage", 0),
                type = impactType,
                defenderIsPlayer1 = h.optInt("defenderSlot", 2) == 1,
                comboCount = h.optInt("comboCount", 0),
                worldX = h.optDouble("worldX", 0.0).toFloat(),
                worldY = h.optDouble("worldY", 1.2).toFloat(),
            )
        }

        val phaseStr = json.optString("matchPhase", "FIGHTING")
        val matchPhase = runCatching { MatchPhase.valueOf(phaseStr) }.getOrDefault(MatchPhase.FIGHTING)

        return AuthoritativeMatchSnapshot(
            roomId = roomId,
            tick = json.optLong("tick", 0L),
            roundTimeSec = json.optInt("roundTimeSec", 99),
            elapsedSec = json.optDouble("elapsedSec", 0.0).toFloat(),
            matchPhase = matchPhase,
            p1 = parseFighter(json.optJSONObject("p1")),
            p2 = parseFighter(json.optJSONObject("p2")),
            lastHitEvent = hitEvent,
        )
    }

    private fun friendlyConnectionError(t: Throwable, response: Response?): String {
        if (response != null) {
            return when (response.code) {
                401, 403 -> "Authentication rejected by game server (HTTP ${response.code})."
                404 -> "Multiplayer WebSocket endpoint not found (HTTP 404)."
                502, 503, 504 -> "Multiplayer server is temporarily unavailable (HTTP ${response.code})."
                else -> "Server handshake failed (HTTP ${response.code})."
            }
        }
        return when (t) {
            is UnknownHostException -> "Could not resolve multiplayer server address. Check your internet connection."
            is ConnectException -> "Could not connect to multiplayer server. Server may be offline."
            is SocketTimeoutException -> "Connection to multiplayer server timed out."
            else -> "Network error: ${t.message ?: t.javaClass.simpleName}"
        }
    }

    private fun scheduleReconnect(reason: String) {
        val nextAttempt = _state.value.telemetry.reconnectAttempt + 1
        if (nextAttempt > MAX_RECONNECT_ATTEMPTS || activeEndpoint.isBlank()) {
            _state.update {
                it.copy(
                    telemetry = it.telemetry.copy(
                        state = WsConnectionState.ERROR,
                        rttMs = null,
                        statusText = reason,
                        errorText = reason,
                    ),
                )
            }
            return
        }
        val backoffMs = min(10_000L, 1_000L shl (nextAttempt - 1))
        _state.update {
            it.copy(
                telemetry = it.telemetry.copy(
                    state = WsConnectionState.RECONNECTING,
                    reconnectAttempt = nextAttempt,
                    rttMs = null,
                    statusText = "Reconnecting in ${backoffMs / 1000}s…",
                    errorText = reason,
                ),
            )
        }
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(backoffMs)
            if (!manualDisconnect) {
                openSocket(nextAttempt)
            }
        }
    }

    private fun disconnectInternal(clearSession: Boolean) {
        manualDisconnect = true
        reconnectJob?.cancel()
        heartbeatJob?.cancel()
        webSocket?.close(1000, "Client disconnected")
        webSocket = null
        if (clearSession) {
            activeSessionId = null
            activeReconnectToken = null
        }
    }

    fun disconnect() {
        disconnectInternal(clearSession = true)
        _state.value = OnlineMultiplayerState(
            telemetry = WsTelemetry(
                state = WsConnectionState.DISCONNECTED,
                statusText = "Disconnected from multiplayer server.",
            ),
        )
    }

    fun release() {
        disconnect()
        scope.cancel()
        client.dispatcher.executorService.shutdown()
    }

    private companion object {
        const val TAG = "GameWebSocketClient"
        const val PING_INTERVAL_MS = 5_000L
        const val MAX_RECONNECT_ATTEMPTS = 4
    }
}
