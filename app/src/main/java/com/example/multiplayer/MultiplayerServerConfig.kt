package com.example.multiplayer

import com.example.BuildConfig
import java.net.URI

sealed class ServerEndpointResolution {
    data class Configured(val wsUrl: String) : ServerEndpointResolution()
    data class Unconfigured(val playerMessage: String) : ServerEndpointResolution()
    data class Invalid(val playerMessage: String) : ServerEndpointResolution()
}

/**
 * Resolves and validates the developer-configured authoritative multiplayer WebSocket URL
 * from `BuildConfig.MULTIPLAYER_WS_URL` (populated by the Secrets Gradle Plugin from
 * AI Studio Secrets / `.env` / `.env.example`).
 *
 * Players never configure or enter server URLs manually.
 */
object MultiplayerServerConfig {
    private val WSS_HOST_REGEX = Regex("^[a-zA-Z0-9.-]+(:[0-9]{1,5})?(/.*)?$")
    private val LOCAL_DEBUG_HOSTS = setOf("127.0.0.1", "localhost", "10.0.2.2")

    fun resolve(overrideEndpoint: String? = null): ServerEndpointResolution {
        val raw = (overrideEndpoint ?: BuildConfig.MULTIPLAYER_WS_URL)
            .trim()
            .removeSurrounding("\"")
        if (raw.isEmpty() || raw.equals("UNCONFIGURED", ignoreCase = true)) {
            return ServerEndpointResolution.Unconfigured(
                playerMessage = "Online battle servers are not configured for this build yet. " +
                    "Deploy the authoritative server in /server and configure MULTIPLAYER_WS_URL in Secrets.",
            )
        }
        if (raw.length > 256) {
            return ServerEndpointResolution.Invalid("Multiplayer server configuration exceeds allowed length.")
        }
        val parsed = runCatching { URI(raw) }.getOrNull()
            ?: return ServerEndpointResolution.Invalid("Invalid multiplayer server configuration.")

        if (!parsed.userInfo.isNullOrBlank()) {
            return ServerEndpointResolution.Invalid("Server URL must not contain embedded credentials.")
        }

        val scheme = parsed.scheme?.lowercase().orEmpty()
        val host = parsed.host?.lowercase().orEmpty()
        if (host.isEmpty()) {
            return ServerEndpointResolution.Invalid("Multiplayer server host is missing.")
        }

        return when (scheme) {
            "wss" -> {
                val remainder = raw.removePrefix("wss://")
                if (!WSS_HOST_REGEX.matches(remainder)) {
                    ServerEndpointResolution.Invalid("Multiplayer server URL format is invalid.")
                } else {
                    ServerEndpointResolution.Configured(raw)
                }
            }
            "ws" -> {
                // Plain ws:// is permitted strictly for local debug/integration targets
                if (BuildConfig.DEBUG && host in LOCAL_DEBUG_HOSTS) {
                    ServerEndpointResolution.Configured(raw)
                } else {
                    ServerEndpointResolution.Invalid("Production multiplayer requires a secure wss:// server endpoint.")
                }
            }
            else -> ServerEndpointResolution.Invalid("Multiplayer server must use the wss:// protocol.")
        }
    }
}
