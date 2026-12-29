package com.example.system

import android.app.ActivityManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.view.Display
import com.example.data.GraphicsPreset
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

data class DeviceSpecs(
    val manufacturer: String,
    val model: String,
    val androidVersion: String,
    val apiLevel: Int,
    val glEsVersionText: String,
    val supportsFilamentGles3: Boolean,
    val totalRamGb: Float,
    val availableRamGb: Float,
    val refreshRateHz: Int,
    val cpuCores: Int,
    val recommendedPreset: GraphicsPreset,
)

data class NetworkStatus(
    val isConnected: Boolean,
    val transportLabel: String,
    val isMetered: Boolean,
    val downstreamKbps: Int,
    val upstreamKbps: Int,
)

class DeviceInspector(private val context: Context) {

    fun readDeviceSpecs(): DeviceSpecs {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val configInfo = activityManager?.deviceConfigurationInfo
        val glEsMajorMinor = configInfo?.glEsVersion ?: "2.0"
        val reqGlEs = configInfo?.reqGlEsVersion ?: 0x20000
        val supportsGles3 = reqGlEs >= 0x30000

        val memInfo = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memInfo)
        val totalGb = memInfo.totalMem / (1024f * 1024f * 1024f)
        val availGb = memInfo.availMem / (1024f * 1024f * 1024f)

        val displayManager = context.getSystemService(DisplayManager::class.java)
        val refreshRate = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.refreshRate?.toInt() ?: 60

        val cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)

        val recommended = when {
            !supportsGles3 || totalGb < 3.5f -> GraphicsPreset.LOW
            totalGb >= 7.0f && cpuCores >= 8 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> GraphicsPreset.HIGH
            else -> GraphicsPreset.MEDIUM
        }

        return DeviceSpecs(
            manufacturer = Build.MANUFACTURER.replaceFirstChar { it.uppercase() },
            model = Build.MODEL,
            androidVersion = Build.VERSION.RELEASE ?: "Unknown",
            apiLevel = Build.VERSION.SDK_INT,
            glEsVersionText = glEsMajorMinor,
            supportsFilamentGles3 = supportsGles3,
            totalRamGb = totalGb,
            availableRamGb = availGb,
            refreshRateHz = refreshRate,
            cpuCores = cpuCores,
            recommendedPreset = recommended,
        )
    }

    fun observeNetworkStatus(): Flow<NetworkStatus> = callbackFlow {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm == null) {
            trySend(NetworkStatus(false, "Unavailable", true, 0, 0))
            close()
            return@callbackFlow
        }

        fun snapshot(): NetworkStatus {
            val active = cm.activeNetwork ?: return NetworkStatus(false, "Offline", false, 0, 0)
            val caps = cm.getNetworkCapabilities(active)
                ?: return NetworkStatus(false, "Offline", false, 0, 0)
            val transport = when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
                else -> "Other"
            }
            val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            return NetworkStatus(
                isConnected = validated,
                transportLabel = if (validated) transport else "No Internet",
                isMetered = cm.isActiveNetworkMetered,
                downstreamKbps = caps.linkDownstreamBandwidthKbps.coerceAtLeast(0),
                upstreamKbps = caps.linkUpstreamBandwidthKbps.coerceAtLeast(0),
            )
        }

        trySend(snapshot())

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(snapshot())
            }

            override fun onLost(network: Network) {
                trySend(snapshot())
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                trySend(snapshot())
            }
        }

        runCatching {
            cm.registerDefaultNetworkCallback(callback)
        }.onFailure {
            trySend(snapshot())
        }

        awaitClose {
            runCatching { cm.unregisterNetworkCallback(callback) }
        }
    }.distinctUntilChanged()
}
