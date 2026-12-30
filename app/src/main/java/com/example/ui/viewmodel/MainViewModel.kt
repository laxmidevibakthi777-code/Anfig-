package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ButtonScale
import com.example.data.GameSettings
import com.example.data.GraphicsPreset
import com.example.data.MatchRegion
import com.example.data.SettingsRepository
import com.example.system.DeviceInspector
import com.example.system.DeviceSpecs
import com.example.system.NetworkStatus
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val settingsRepository = SettingsRepository(application.applicationContext)
    private val deviceInspector = DeviceInspector(application.applicationContext)

    val settings: StateFlow<GameSettings> = settingsRepository.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = GameSettings(),
    )

    val networkStatus: StateFlow<NetworkStatus> = deviceInspector.observeNetworkStatus().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = NetworkStatus(
            isConnected = false,
            transportLabel = "Checking…",
            isMetered = false,
            downstreamKbps = 0,
            upstreamKbps = 0,
        ),
    )

    val deviceSpecs: DeviceSpecs = deviceInspector.readDeviceSpecs()

    fun setGraphicsPreset(preset: GraphicsPreset) {
        viewModelScope.launch { settingsRepository.setGraphicsPreset(preset) }
    }

    fun applyRecommendedPreset() {
        setGraphicsPreset(deviceSpecs.recommendedPreset)
    }

    fun setTargetFps(fps: Int) {
        viewModelScope.launch { settingsRepository.setTargetFps(fps) }
    }

    fun setDynamicResolution(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setDynamicResolution(enabled) }
    }

    fun setBatterySaver(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setBatterySaver(enabled) }
    }

    fun setShowPerformanceHud(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setShowPerformanceHud(enabled) }
    }

    fun setMasterVolume(value: Float) {
        viewModelScope.launch { settingsRepository.setMasterVolume(value) }
    }

    fun setMusicVolume(value: Float) {
        viewModelScope.launch { settingsRepository.setMusicVolume(value) }
    }

    fun setSfxVolume(value: Float) {
        viewModelScope.launch { settingsRepository.setSfxVolume(value) }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setHapticsEnabled(enabled) }
    }

    fun setJoystickOpacity(value: Float) {
        viewModelScope.launch { settingsRepository.setJoystickOpacity(value) }
    }

    fun setButtonScale(scale: ButtonScale) {
        viewModelScope.launch { settingsRepository.setButtonScale(scale) }
    }

    fun setTiltMovementEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setTiltMovementEnabled(enabled) }
    }

    fun setTiltSensitivity(value: Float) {
        viewModelScope.launch { settingsRepository.setTiltSensitivity(value) }
    }

    fun setCallsign(callsign: String) {
        viewModelScope.launch { settingsRepository.setCallsign(callsign) }
    }

    fun setRegion(region: MatchRegion) {
        viewModelScope.launch { settingsRepository.setRegion(region) }
    }

    fun setSelectedFighter(fighterId: String) {
        viewModelScope.launch { settingsRepository.setSelectedFighter(fighterId) }
    }

    fun setSelectedArena(arenaId: String) {
        viewModelScope.launch { settingsRepository.setSelectedArena(arenaId) }
    }

    fun resetSettings() {
        viewModelScope.launch { settingsRepository.resetDefaults() }
    }
}
