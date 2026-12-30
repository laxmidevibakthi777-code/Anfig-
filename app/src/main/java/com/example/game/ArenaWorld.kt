package com.example.game

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Single source of truth for playable walkable surfaces, multi-elevation
 * height sampling, map boundaries, obstacle colliders, and player spawn
 * points matching `app/src/main/assets/environments/ancient_sky_temple.glb`
 * ("Sakura Sky Citadel").
 */
object ArenaWorld {
    // Player spawn coordinates on opposite sides of the central medallion
    const val P1_SPAWN_X = -2.6f
    const val P1_SPAWN_Z = 0.0f
    const val P2_SPAWN_X = 2.6f
    const val P2_SPAWN_Z = 0.0f

    const val FIGHTER_RADIUS = 0.48f

    @Volatile
    var activeArenaId: String = "sakura_citadel"
        private set

    fun setActiveArena(arenaId: String) {
        activeArenaId = when (arenaId.trim().lowercase()) {
            "chinese_palace", "chinese-palace-hall", "palace" -> "chinese_palace"
            "metro_skyline", "anime_metro_skyline", "city" -> "metro_skyline"
            else -> "sakura_citadel"
        }
    }

    enum class Zone(val label: String) {
        CENTRAL_PLAZA("CENTRAL PLAZA"),
        WEST_BRIDGE("CRIMSON BRIDGE"),
        WEST_SAKURA_TERRACE("SAKURA TERRACE"),
        EAST_BRIDGE("JADE BRIDGE"),
        EAST_AUTUMN_TERRACE("AUTUMN DOJO"),
        NORTH_STAIRS("GRAND STAIRS"),
        NORTH_SANCTUARY("SKY SANCTUARY"),
        SOUTH_STAIRS("SOUTH STEPS"),
        SOUTH_COURTYARD("SOUTH GATE"),
    }

    private data class CircleCollider(val cx: Float, val cz: Float, val radius: Float)
    private data class BoxCollider(val minX: Float, val maxX: Float, val minZ: Float, val maxZ: Float)

    private val circleObstacles = listOf(
        // Central plaza corner stone toro lanterns
        CircleCollider(-5.0f, -5.0f, 0.45f),
        CircleCollider(5.0f, -5.0f, 0.45f),
        CircleCollider(-5.0f, 5.0f, 0.45f),
        CircleCollider(5.0f, 5.0f, 0.45f),
        // West terrace boulders & bridge lanterns
        CircleCollider(-14.8f, 3.6f, 1.25f),
        CircleCollider(-13.9f, 4.2f, 0.72f),
        CircleCollider(-11.4f, 2.35f, 0.42f),
        CircleCollider(-11.4f, -2.35f, 0.42f),
        // East terrace boulders & bridge lanterns
        CircleCollider(14.8f, 3.6f, 1.25f),
        CircleCollider(13.9f, 4.2f, 0.72f),
        CircleCollider(11.4f, 2.35f, 0.42f),
        CircleCollider(11.4f, -2.35f, 0.42f),
        // North Torii gate twin pillars (fighters walk cleanly between them!)
        CircleCollider(-2.6f, -10.9f, 0.42f),
        CircleCollider(2.6f, -10.9f, 0.42f),
        // Twin colossal guardian stone fist statues on upper sanctuary
        CircleCollider(-6.8f, -12.6f, 1.45f),
        CircleCollider(6.8f, -12.6f, 1.45f),
        // South approach stone lanterns
        CircleCollider(-3.4f, 10.6f, 0.42f),
        CircleCollider(3.4f, 10.6f, 0.42f),
    )

    private val boxObstacles = listOf(
        // West Sakura Shrine Pavilion
        BoxCollider(-16.5f, -12.8f, -4.9f, -1.0f),
        // East Autumn Tea-House / Dojo
        BoxCollider(12.8f, 16.5f, -4.9f, -1.0f),
        // North Grand Two-Tier Pagoda Shrine (players can battle right in front of the veranda!)
        BoxCollider(-4.1f, 4.1f, -18.8f, -14.3f),
    )

    private fun bridgeArchY(t: Float, yStart: Float, yEnd: Float, crest: Float = 0.58f): Float {
        val clamped = t.coerceIn(0f, 1f)
        val base = yStart + (yEnd - yStart) * clamped
        val mid = (yStart + yEnd) * 0.5f
        return base + sin(clamped * PI).toFloat() * (crest - mid)
    }

    private val palaceCircleObstacles = listOf(
        CircleCollider(-9.5f, -9.0f, 0.52f),
        CircleCollider(9.5f, -9.0f, 0.52f),
        CircleCollider(-9.5f, 9.0f, 0.52f),
        CircleCollider(9.5f, 9.0f, 0.52f),
    )

    private val metroCircleObstacles = listOf(
        CircleCollider(-9.5f, -9.5f, 0.62f),
        CircleCollider(9.5f, -9.5f, 0.62f),
        CircleCollider(-9.5f, 9.5f, 0.62f),
        CircleCollider(9.5f, 9.5f, 0.62f),
    )

    private fun currentCircleObstacles(): List<CircleCollider> = when (activeArenaId) {
        "chinese_palace" -> palaceCircleObstacles
        "metro_skyline" -> metroCircleObstacles
        else -> circleObstacles
    }

    private fun currentBoxObstacles(): List<BoxCollider> = when (activeArenaId) {
        "chinese_palace" -> listOf(BoxCollider(-10.5f, 10.5f, -19.5f, -14.2f))
        "metro_skyline" -> emptyList()
        else -> boxObstacles
    }

    /** Exact walkable check mirroring the active 3D arena geometry. */
    fun isWalkable(x: Float, z: Float, margin: Float = 0.0f): Boolean {
        if (activeArenaId == "chinese_palace") {
            if (x in (-13.4f + margin)..(13.4f - margin) && z in (-10.9f + margin)..(12.4f - margin)) {
                return true
            }
            if (x in (-7.1f + margin)..(7.1f - margin) && z in (-14.1f + margin)..(-10.7f - margin)) {
                return true
            }
            return false
        }
        if (activeArenaId == "metro_skyline") {
            return x in (-11.1f + margin)..(11.1f - margin) && z in (-11.1f + margin)..(11.1f - margin)
        }
        // Central octagonal plaza (approximated with apothem 7.10 m inside railings)
        val ap = 7.05f - margin
        val diag = (ap * 1.4142f)
        if (abs(x) <= ap && abs(z) <= ap && (abs(x) + abs(z)) <= diag) {
            return true
        }
        // West Crimson Bridge
        if (x in (-10.85f + margin)..(-6.75f - margin) && abs(z) <= (1.50f - margin)) {
            return true
        }
        // West Sakura Terrace
        if (x in (-16.15f + margin)..(-10.75f - margin) && abs(z) <= (5.05f - margin)) {
            return true
        }
        // East Jade Bridge
        if (x in (6.75f + margin)..(10.85f - margin) && abs(z) <= (1.50f - margin)) {
            return true
        }
        // East Autumn Terrace
        if (x in (10.75f + margin)..(16.15f - margin) && abs(z) <= (5.05f - margin)) {
            return true
        }
        // North Grand Staircase
        if (abs(x) <= (2.52f - margin) && z in (-10.85f + margin)..(-6.75f - margin)) {
            return true
        }
        // North Upper Sky Sanctuary Terrace
        if (abs(x) <= (9.05f - margin) && z in (-17.85f + margin)..(-10.75f - margin)) {
            return true
        }
        // South Stepped Ramp
        if (abs(x) <= (2.50f - margin) && z in (6.75f + margin)..(9.65f - margin)) {
            return true
        }
        // South Courtyard Plaza
        if (abs(x) <= (5.75f - margin) && z in (9.55f + margin)..(14.05f - margin)) {
            return true
        }
        return false
    }

    /** Returns the named map region containing world coordinate (x, z). */
    fun zoneAt(x: Float, z: Float): Zone = when (activeArenaId) {
        "chinese_palace" -> when {
            z < -11.5f -> Zone.NORTH_SANCTUARY
            z < -9.8f -> Zone.NORTH_STAIRS
            else -> Zone.CENTRAL_PLAZA
        }
        "metro_skyline" -> Zone.CENTRAL_PLAZA
        else -> when {
            z < -10.8f -> Zone.NORTH_SANCTUARY
            z < -6.8f && abs(x) <= 2.9f -> Zone.NORTH_STAIRS
            x < -10.8f -> Zone.WEST_SAKURA_TERRACE
            x < -6.8f && abs(z) <= 2.0f -> Zone.WEST_BRIDGE
            x > 10.8f -> Zone.EAST_AUTUMN_TERRACE
            x > 6.8f && abs(z) <= 2.0f -> Zone.EAST_BRIDGE
            z > 9.6f -> Zone.SOUTH_COURTYARD
            z > 6.8f && abs(x) <= 2.9f -> Zone.SOUTH_STAIRS
            else -> Zone.CENTRAL_PLAZA
        }
    }

    /** Smoothly samples ground elevation Y for character grounding at world (x, z). */
    fun sampleGroundHeight(x: Float, z: Float): Float = when (activeArenaId) {
        "chinese_palace" -> when {
            z < -11.8f -> 0.85f
            z in -11.8f..-9.8f && abs(x) <= 8.5f -> {
                val t = ((-9.8f - z) / 2.0f).coerceIn(0f, 1f)
                t * 0.85f
            }
            else -> 0.0f
        }
        "metro_skyline" -> 0.0f
        else -> when {
            // West Crimson Arched Bridge: x from -6.8 (y=0.0) -> -10.8 (y=0.28), crest 0.58
            x in -10.8f..-6.8f && abs(z) <= 1.9f -> {
                val t = (-6.8f - x) / 4.0f
                bridgeArchY(t, 0.0f, 0.28f, 0.58f)
            }
            // West Sakura Terrace
            x < -10.8f -> 0.28f
            // East Jade Arched Bridge: x from 6.8 (y=0.0) -> 10.8 (y=0.28), crest 0.58
            x in 6.8f..10.8f && abs(z) <= 1.9f -> {
                val t = (x - 6.8f) / 4.0f
                bridgeArchY(t, 0.0f, 0.28f, 0.58f)
            }
            // East Autumn Terrace
            x > 10.8f -> 0.28f
            // North Grand Staircase: z from -6.8 (y=0.0) -> -10.8 (y=1.35)
            z in -10.8f..-6.8f && abs(x) <= 2.9f -> {
                val t = ((-6.8f - z) / 4.0f).coerceIn(0f, 1f)
                t * 1.35f
            }
            // North Upper Sky Sanctuary
            z < -10.8f -> 1.35f
            // South Stepped Approach: z from 6.8 (y=0.0) -> 9.6 (y=-0.32)
            z in 6.8f..9.6f && abs(x) <= 2.9f -> {
                val t = ((z - 6.8f) / 2.8f).coerceIn(0f, 1f)
                -0.32f * t
            }
            // South Courtyard
            z > 9.6f -> -0.32f
            // Central Octagonal Tournament Plaza
            else -> 0.0f
        }
    }

    /**
     * Resolves a desired move from (prevX, prevZ) to (nextX, nextZ) against
     * walkable map boundaries (allowing axis sliding along railings/cliffs)
     * and all environmental solid obstacles (pillars, statues, pavilions, rocks).
     */
    fun resolvePosition(
        nextX: Float,
        nextZ: Float,
        prevX: Float,
        prevZ: Float,
        radius: Float = FIGHTER_RADIUS,
    ): Pair<Float, Float> {
        var rx = nextX
        var rz = nextZ

        // 1. Keep fighter inside interconnected walkable zones (with smooth wall-sliding)
        if (!isWalkable(rx, rz)) {
            when {
                isWalkable(rx, prevZ) -> rz = prevZ
                isWalkable(prevX, rz) -> rx = prevX
                else -> {
                    // Binary search closest valid point along the move vector
                    var lo = 0f
                    var hi = 1f
                    for (i in 0 until 6) {
                        val mid = (lo + hi) * 0.5f
                        val tx = prevX + (rx - prevX) * mid
                        val tz = prevZ + (rz - prevZ) * mid
                        if (isWalkable(tx, tz)) lo = mid else hi = mid
                    }
                    rx = prevX + (rx - prevX) * lo
                    rz = prevZ + (rz - prevZ) * lo
                }
            }
        }

        // 2. Push out of circular obstacles (lanterns, pillars, statues, boulders)
        for (c in currentCircleObstacles()) {
            val dx = rx - c.cx
            val dz = rz - c.cz
            val minD = c.radius + radius
            val d2 = dx * dx + dz * dz
            if (d2 < minD * minD) {
                val d = sqrt(d2)
                if (d > 1e-4f) {
                    val push = minD - d
                    rx += (dx / d) * push
                    rz += (dz / d) * push
                } else {
                    rx += minD
                }
            }
        }

        // 3. Push out of rectangular building footprints (shrines, pagoda, dojo)
        for (b in currentBoxObstacles()) {
            val closestX = max(b.minX, min(rx, b.maxX))
            val closestZ = max(b.minZ, min(rz, b.maxZ))
            val dx = rx - closestX
            val dz = rz - closestZ
            val d2 = dx * dx + dz * dz
            if (d2 < radius * radius) {
                val d = sqrt(d2)
                if (d > 1e-4f) {
                    val push = radius - d
                    rx += (dx / d) * push
                    rz += (dz / d) * push
                } else {
                    // Inside box: exit via shallowest edge
                    val dLeft = abs(rx - b.minX)
                    val dRight = abs(b.maxX - rx)
                    val dTop = abs(rz - b.minZ)
                    val dBot = abs(b.maxZ - rz)
                    when (minOf(dLeft, dRight, dTop, dBot)) {
                        dLeft -> rx = b.minX - radius
                        dRight -> rx = b.maxX + radius
                        dTop -> rz = b.minZ - radius
                        else -> rz = b.maxZ + radius
                    }
                }
            }
        }

        // Final boundary safety check
        return if (isWalkable(rx, rz)) rx to rz else prevX to prevZ
    }

    data class CameraPos(val x: Float, val y: Float, val z: Float)

    private fun isCameraBlocked(x: Float, y: Float, z: Float): Boolean {
        val floorY = max(sampleGroundHeight(x, z), -0.35f)
        if (y < floorY + 0.72f) return true
        // Stay comfortably inside the 48m sky dome
        if (x * x + z * z > 41.5f * 41.5f) return true

        // Solid architectural buildings (pagoda, shrines, palace hall)
        val boxPad = 0.62f
        val activeBoxes = currentBoxObstacles()
        for (i in activeBoxes.indices) {
            val b = activeBoxes[i]
            val obsHeight = if (activeArenaId == "chinese_palace") 16.0f else if (i == 2) 9.2f else 4.6f
            val baseFloor = if (activeArenaId == "chinese_palace") 0.0f else if (i == 2) 1.35f else 0.28f
            if (x in (b.minX - boxPad)..(b.maxX + boxPad) &&
                z in (b.minZ - boxPad)..(b.maxZ + boxPad) &&
                y < baseFloor + obsHeight
            ) {
                return true
            }
        }

        // Giant guardian statues, Torii pillars, and terrace boulders
        for (c in currentCircleObstacles()) {
            val (obsHeight, baseFloor) = when {
                c.radius >= 1.4f -> 5.6f to 1.35f // Twin colossal guardian fist statues
                c.radius >= 1.0f -> 3.0f to 0.28f // Large rocks
                abs(c.cx) == 2.6f && c.cz < -10f -> 5.2f to 1.35f // Torii gate pillars
                else -> continue // Low lanterns/beacons don't block high camera sightlines
            }
            val padR = c.radius + 0.55f
            val dx = x - c.cx
            val dz = z - c.cz
            if (dx * dx + dz * dz < padR * padR && y < baseFloor + obsHeight) {
                return true
            }
        }
        return false
    }

    /**
     * Prevents the 3D camera from clipping through terrain, bridges, sky dome walls,
     * guardian statues, or temple buildings by pulling forward along the target->camera
     * sightline and lifting smoothly above any terrain below.
     */
    fun resolveCameraPosition(
        targetX: Float,
        targetY: Float,
        targetZ: Float,
        desiredX: Float,
        desiredY: Float,
        desiredZ: Float,
    ): CameraPos {
        val steps = 14
        var lastSafeX = desiredX
        var lastSafeY = desiredY
        var lastSafeZ = desiredZ
        var blockedFound = false

        for (step in 1..steps) {
            val t = step.toFloat() / steps.toFloat()
            val sx = targetX + (desiredX - targetX) * t
            val sy = targetY + (desiredY - targetY) * t
            val sz = targetZ + (desiredZ - targetZ) * t
            if (isCameraBlocked(sx, sy, sz)) {
                blockedFound = true
                break
            }
            lastSafeX = sx
            lastSafeY = sy
            lastSafeZ = sz
        }

        val resolved = if (blockedFound) {
            // Ensure minimum pull-in distance from target while clearing terrain/roofs
            val minFloorY = max(sampleGroundHeight(lastSafeX, lastSafeZ), -0.35f) + 0.78f
            CameraPos(lastSafeX, max(lastSafeY, minFloorY), lastSafeZ)
        } else {
            clampCameraClearance(desiredX, desiredY, desiredZ)
        }
        return resolved
    }

    fun clampCameraClearance(x: Float, y: Float, z: Float): CameraPos {
        val rSq = x * x + z * z
        var cx = x
        var cz = z
        if (rSq > 41.5f * 41.5f) {
            val scale = 41.5f / sqrt(rSq)
            cx *= scale
            cz *= scale
        }
        val minFloorY = max(sampleGroundHeight(cx, cz), -0.35f) + 0.78f
        return CameraPos(cx, max(y, minFloorY), cz)
    }
}
