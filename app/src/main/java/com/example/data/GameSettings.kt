package com.example.data

enum class GraphicsPreset(
    val displayName: String,
    val defaultFps: Int,
    val shadowMapSize: String,
    val msaaSamples: String,
    val textureCap: String,
    val maxTrianglesPerFighter: String,
    val bloomEnabled: Boolean,
    val summary: String,
) {
    LOW(
        displayName = "LOW",
        defaultFps = 30,
        shadowMapSize = "Off / Blob",
        msaaSamples = "1x",
        textureCap = "512 px",
        maxTrianglesPerFighter = "8K tris",
        bloomEnabled = false,
        summary = "Best battery life and smooth thermals on entry-level GPUs.",
    ),
    MEDIUM(
        displayName = "MEDIUM",
        defaultFps = 60,
        shadowMapSize = "1024 px",
        msaaSamples = "2x",
        textureCap = "1024 px",
        maxTrianglesPerFighter = "18K tris",
        bloomEnabled = true,
        summary = "Balanced fidelity and 60 FPS target for mid-range phones.",
    ),
    HIGH(
        displayName = "HIGH",
        defaultFps = 60,
        shadowMapSize = "2048 px",
        msaaSamples = "4x",
        textureCap = "2048 px",
        maxTrianglesPerFighter = "32K tris",
        bloomEnabled = true,
        summary = "Full PBR shadows, sharp textures, and cinematic bloom.",
    ),
}

enum class ButtonScale(val displayName: String, val multiplier: Float) {
    COMPACT("COMPACT", 0.85f),
    STANDARD("STANDARD", 1.0f),
    LARGE("LARGE", 1.15f),
}

enum class MatchRegion(val code: String, val displayName: String) {
    ASIA_SE("SG", "Asia-Southeast"),
    ASIA_EAST("JP", "Asia-East"),
    EUROPE("EU", "Europe"),
    NORTH_AMERICA("NA", "North America"),
}

data class GameSettings(
    val graphicsPreset: GraphicsPreset = GraphicsPreset.MEDIUM,
    val targetFps: Int = 60,
    val dynamicResolution: Boolean = false,
    val batterySaver: Boolean = false,
    val showPerformanceHud: Boolean = false,
    val masterVolume: Float = 0.85f,
    val musicVolume: Float = 0.65f,
    val sfxVolume: Float = 0.90f,
    val hapticsEnabled: Boolean = true,
    val joystickOpacity: Float = 0.75f,
    val buttonScale: ButtonScale = ButtonScale.STANDARD,
    val tiltMovementEnabled: Boolean = true,
    val tiltSensitivity: Float = 1.0f,
    val playerCallsign: String = "StrikerZero",
    val selectedRegion: MatchRegion = MatchRegion.ASIA_SE,
    val selectedFighterId: String = "kairo",
    val selectedArenaId: String = "sakura_citadel",
)
