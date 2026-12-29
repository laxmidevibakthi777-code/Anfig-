package com.example.ui.viewmodel

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.auth.AuthManager
import com.example.auth.AuthUserSnapshot
import com.example.auth.toSnapshot
import com.example.data.MatchRegion
import com.example.data.MultiplayerRepository
import com.example.data.PlayerProfile
import com.example.engine.ArenaActionCommand
import com.example.multiplayer.GameWebSocketClient
import com.example.multiplayer.OnlineFlowStage
import com.example.multiplayer.OnlineMultiplayerState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

data class MultiplayerUiState(
    val authUser: AuthUserSnapshot? = null,
    val authBusy: Boolean = false,
    val authError: String? = null,
    val cloudProfile: PlayerProfile? = null,
    val selectedRegion: MatchRegion = MatchRegion.ASIA_SE,
    val roomCodeDraft: String = "",
    val onlineState: OnlineMultiplayerState = OnlineMultiplayerState(),
)

class MultiplayerViewModel(application: Application) : AndroidViewModel(application) {
    private val authManager = AuthManager(application.applicationContext)
    private val repository = MultiplayerRepository(application.applicationContext)
    private val wsClient = GameWebSocketClient()

    private val _uiState = MutableStateFlow(
        MultiplayerUiState(
            authUser = authManager.currentUser()?.toSnapshot(),
        ),
    )
    val uiState: StateFlow<MultiplayerUiState> = _uiState.asStateFlow()

    private var profileJob: Job? = null
    private var activeWatchedUid: String? = null

    init {
        viewModelScope.launch {
            wsClient.state.collect { serverState ->
                _uiState.update { it.copy(onlineState = serverState) }
            }
        }
        _uiState.value.authUser?.let { user ->
            startProfileStream(user.uid)
        }
    }

    fun updateRegion(region: MatchRegion) {
        if (_uiState.value.selectedRegion == region) return
        _uiState.update { it.copy(selectedRegion = region) }
        if (_uiState.value.authUser != null) {
            wsClient.refreshRooms(region.name)
        }
    }

    fun updateRoomCodeDraft(code: String) {
        val cleaned = code.uppercase().filter { it.isLetterOrDigit() }.take(6)
        _uiState.update { it.copy(roomCodeDraft = cleaned) }
    }

    fun attemptAutoSignIn(activityContext: Context) {
        if (_uiState.value.authUser != null || _uiState.value.authBusy) return
        viewModelScope.launch {
            val result = authManager.attemptAutoSignIn(activityContext)
            val user = result.getOrNull()
            if (user != null) {
                _uiState.update { it.copy(authUser = user, authError = null) }
                startProfileStream(user.uid)
            }
        }
    }

    fun signInWithGoogle(
        activityContext: Context,
        callsign: String,
        region: MatchRegion,
        selectedFighterId: String,
    ) {
        if (_uiState.value.authBusy) return
        _uiState.update { it.copy(authBusy = true, authError = null, selectedRegion = region) }
        viewModelScope.launch {
            val result = authManager.onGoogleSignInClicked(activityContext)
            result.fold(
                onSuccess = { user ->
                    _uiState.update {
                        it.copy(
                            authUser = user,
                            authBusy = false,
                            authError = null,
                        )
                    }
                    startProfileStream(user.uid)
                    syncCloudProfile(callsign, region, selectedFighterId)
                    ensureServerConnected(callsign, region, selectedFighterId)
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            authBusy = false,
                            authError = error.message ?: "Google Sign-In failed.",
                        )
                    }
                },
            )
        }
    }

    fun signOut() {
        stopProfileStream()
        wsClient.disconnect()
        viewModelScope.launch {
            authManager.signOut()
            _uiState.update {
                MultiplayerUiState(selectedRegion = it.selectedRegion)
            }
        }
    }

    fun syncCloudProfile(
        callsign: String,
        region: MatchRegion,
        selectedFighterId: String,
    ) {
        if (_uiState.value.authUser == null) return
        viewModelScope.launch {
            repository.upsertOwnProfile(callsign, region, selectedFighterId)
                .onSuccess { profile ->
                    _uiState.update { it.copy(cloudProfile = profile) }
                }
        }
    }

    /**
     * Automatically establishes an authenticated WebSocket session with the
     * developer-configured server URL (players never configure URLs manually).
     */
    fun ensureServerConnected(
        callsign: String,
        region: MatchRegion,
        fighterId: String,
    ) {
        val user = _uiState.value.authUser ?: return
        viewModelScope.launch {
            val token = try {
                authManager.currentUser()?.getIdToken(false)?.await()?.token
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            wsClient.connectConfigured(
                userId = user.uid,
                callsign = callsign,
                fighterId = fighterId,
                region = region.name,
                firebaseIdToken = token,
            )
        }
    }

    fun retryServerConnection(
        callsign: String,
        region: MatchRegion,
        fighterId: String,
    ) {
        wsClient.disconnect()
        ensureServerConnected(callsign, region, fighterId)
    }

    fun quickMatch(
        callsign: String,
        fighterId: String,
        region: MatchRegion,
    ) {
        wsClient.joinQuickMatch(region.name, fighterId, callsign)
    }

    fun cancelQuickMatch() {
        wsClient.cancelQuickMatch()
    }

    fun createRoom(
        callsign: String,
        fighterId: String,
        region: MatchRegion,
        isPrivate: Boolean,
    ) {
        wsClient.createRoom(region.name, fighterId, callsign, isPrivate)
    }

    fun joinRoomByCode(
        callsign: String,
        fighterId: String,
    ) {
        val code = _uiState.value.roomCodeDraft.trim()
        if (code.length < 4) return
        wsClient.joinRoomByCode(code, fighterId, callsign)
    }

    fun joinOpenRoom(
        roomId: String,
        callsign: String,
        fighterId: String,
    ) {
        wsClient.joinRoomById(roomId, fighterId, callsign)
    }

    fun refreshRooms(region: MatchRegion) {
        wsClient.refreshRooms(region.name)
    }

    fun toggleReady(ready: Boolean) {
        wsClient.setReady(ready)
    }

    fun updateRoomFighter(fighterId: String) {
        wsClient.setFighter(fighterId)
    }

    fun leaveRoom() {
        wsClient.leaveRoom()
    }

    fun requestRematch() {
        wsClient.requestRematch()
    }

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
    ) {
        if (_uiState.value.onlineState.stage != OnlineFlowStage.IN_MATCH) return
        wsClient.sendArenaInput(
            moveX = moveX,
            moveZ = moveZ,
            isBlocking = isBlocking,
            isChargingAttack = isChargingAttack,
            jumpToken = jumpToken,
            dodgeToken = dodgeToken,
            shieldToken = shieldToken,
            actionCommand = actionCommand,
            actionToken = actionToken,
        )
    }

    fun dismissError() {
        _uiState.update { it.copy(authError = null) }
        wsClient.clearError()
    }

    private fun startProfileStream(uid: String) {
        if (activeWatchedUid == uid) return
        stopProfileStream()
        activeWatchedUid = uid
        profileJob = viewModelScope.launch {
            repository.observeProfile(uid).collect { result ->
                result.onSuccess { profile ->
                    _uiState.update { it.copy(cloudProfile = profile) }
                }
            }
        }
    }

    private fun stopProfileStream() {
        profileJob?.cancel()
        profileJob = null
        activeWatchedUid = null
    }

    override fun onCleared() {
        stopProfileStream()
        wsClient.release()
        super.onCleared()
    }
}
