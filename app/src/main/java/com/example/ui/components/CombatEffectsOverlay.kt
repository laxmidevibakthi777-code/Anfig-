package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.example.data.FighterElement
import com.example.game.AnimState
import com.example.game.AttackKind
import com.example.game.CombatHudSnapshot
import com.example.game.HitImpactType
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.EmeraldOnline
import com.example.ui.theme.ImperialGold
import com.example.ui.theme.SolarCrimson
import kotlin.math.cos
import kotlin.math.sin

private const val MAX_PARTICLES = 64
private const val MAX_SHOCKWAVES = 8
private const val MAX_SLASH_ARCS = 6
private const val AMBIENT_MOTES = 16

private class AmbientMote(
    var xNorm: Float,
    var yNorm: Float,
    val speedX: Float,
    val speedY: Float,
    val radius: Float,
    val alpha: Float,
    val isGold: Boolean,
)

private class FxParticle {
    var active = false
    var xNorm = 0.5f
    var yNorm = 0.5f
    var vx = 0f
    var vy = 0f
    var life = 0f
    var maxLife = 0.4f
    var radius = 5f
    var color = Color.White
    var isDust = false
}

private class FxShockwave {
    var active = false
    var xNorm = 0.5f
    var yNorm = 0.5f
    var life = 0f
    var maxLife = 0.32f
    var maxRadiusFrac = 0.14f
    var color = CyberCyan
    var strokeWidth = 5f
}

private class FxSlashArc {
    var active = false
    var xNorm = 0.5f
    var yNorm = 0.5f
    var startAngle = -60f
    var sweepAngle = 140f
    var radiusFrac = 0.11f
    var life = 0f
    var maxLife = 0.24f
    var color = ImperialGold
    var strokeWidth = 7f
}

private fun elementColors(element: FighterElement): Pair<Color, Color> = when (element) {
    FighterElement.SOLAR -> SolarCrimson to ImperialGold
    FighterElement.STORM -> CyberCyan to Color(0xFF8BE9FF)
    FighterElement.FROST -> Color(0xFF7CE7FF) to ImperialGold
}

/**
 * Zero-GC pooled anime combat VFX overlay locked to 3D-projected fighter coordinates:
 * - Hexagonal energy shields & guard rings
 * - Charge buildup cores & elemental aura
 * - Motion slash arcs & special bursts
 * - Ground dust & shockwaves
 */
@Composable
fun CombatEffectsOverlay(
    hud: CombatHudSnapshot,
    modifier: Modifier = Modifier,
    batterySaver: Boolean = false,
) {
    val particlePool = remember { Array(MAX_PARTICLES) { FxParticle() } }
    val wavePool = remember { Array(MAX_SHOCKWAVES) { FxShockwave() } }
    val slashPool = remember { Array(MAX_SLASH_ARCS) { FxSlashArc() } }
    val ambientMotes = remember {
        Array(AMBIENT_MOTES) { i ->
            AmbientMote(
                xNorm = ((i * 37) % 100) / 100f,
                yNorm = 0.14f + (((i * 53) % 72) / 100f),
                speedX = 0.018f + (i % 4) * 0.006f,
                speedY = 0.010f + (i % 3) * 0.005f,
                radius = 2.0f + (i % 3) * 1.1f,
                alpha = 0.26f + (i % 4) * 0.05f,
                isGold = i % 3 == 0,
            )
        }
    }

    var particleCursor by remember { mutableLongStateOf(0L) }
    var waveCursor by remember { mutableLongStateOf(0L) }
    var slashCursor by remember { mutableLongStateOf(0L) }
    var clockSec by remember { mutableFloatStateOf(0f) }
    val latestHud by rememberUpdatedState(hud)
    val latestBatterySaver by rememberUpdatedState(batterySaver)

    fun spawnBurstNorm(
        xNorm: Float,
        yNorm: Float,
        count: Int,
        color: Color,
        secondary: Color,
        speed: Float,
        isDust: Boolean = false,
    ) {
        val actualCount = if (latestBatterySaver) (count / 2).coerceAtLeast(3) else count
        for (i in 0 until actualCount) {
            val idx = ((particleCursor++) % MAX_PARTICLES).toInt()
            val p = particlePool[idx]
            val angle = (i.toFloat() / actualCount.coerceAtLeast(1)) * (Math.PI.toFloat() * 2f) + (idx * 0.37f)
            val mag = speed * (0.55f + (idx % 5) * 0.14f)
            p.active = true
            p.xNorm = xNorm.coerceIn(0.08f, 0.92f)
            p.yNorm = yNorm.coerceIn(0.14f, 0.90f)
            p.vx = cos(angle) * mag
            p.vy = sin(angle) * mag - (if (isDust) 0.08f else 0.04f)
            p.life = 0f
            p.maxLife = if (isDust) 0.40f else 0.26f + (idx % 3) * 0.06f
            p.radius = if (isDust) 10f + (idx % 4) * 3f else 3.5f + (idx % 3) * 1.8f
            p.color = if (i % 2 == 0) color else secondary
            p.isDust = isDust
        }
    }

    fun spawnWaveNorm(
        xNorm: Float,
        yNorm: Float,
        color: Color,
        maxRadiusFrac: Float,
        maxLife: Float,
        strokeWidth: Float,
    ) {
        val idx = ((waveCursor++) % MAX_SHOCKWAVES).toInt()
        val w = wavePool[idx]
        w.active = true
        w.xNorm = xNorm.coerceIn(0.08f, 0.92f)
        w.yNorm = yNorm.coerceIn(0.14f, 0.90f)
        w.life = 0f
        w.maxLife = maxLife
        w.maxRadiusFrac = maxRadiusFrac
        w.color = color
        w.strokeWidth = strokeWidth
    }

    fun spawnSlashArc(
        xNorm: Float,
        yNorm: Float,
        color: Color,
        facingRight: Boolean,
        radiusFrac: Float,
        sweepAngle: Float,
        strokeWidth: Float,
    ) {
        val idx = ((slashCursor++) % MAX_SLASH_ARCS).toInt()
        val s = slashPool[idx]
        s.active = true
        s.xNorm = xNorm.coerceIn(0.08f, 0.92f)
        s.yNorm = yNorm.coerceIn(0.14f, 0.90f)
        s.startAngle = if (facingRight) -68f else 112f
        s.sweepAngle = if (facingRight) sweepAngle else -sweepAngle
        s.radiusFrac = radiusFrac
        s.life = 0f
        s.maxLife = 0.22f
        s.color = color
        s.strokeWidth = strokeWidth
    }

    // Spawn hit sparks, slash trails, guard ripples & knockback waves on new combat HitEvents
    LaunchedEffect(hud.lastHitEvent?.id) {
        val evt = hud.lastHitEvent ?: return@LaunchedEffect
        val targetSx = if (evt.defenderIsPlayer1) latestHud.p1ScreenX else latestHud.p2ScreenX
        val targetSy = if (evt.defenderIsPlayer1) latestHud.p1ScreenY else latestHud.p2ScreenY
        val attSx = if (evt.defenderIsPlayer1) latestHud.p2ScreenX else latestHud.p1ScreenX
        val attSy = if (evt.defenderIsPlayer1) latestHud.p2ScreenY else latestHud.p1ScreenY
        val midSx = (targetSx + attSx) * 0.5f
        val midSy = (targetSy + attSy) * 0.5f
        val facingRight = targetSx >= attSx

        when (evt.type) {
            HitImpactType.NORMAL -> {
                spawnBurstNorm(midSx, midSy, 10, SolarCrimson, Color.White, 0.58f)
                spawnWaveNorm(midSx, midSy, SolarCrimson, 0.085f, 0.22f, 3.5f)
                spawnSlashArc(midSx, midSy, ImperialGold, facingRight, 0.09f, 130f, 6f)
            }
            HitImpactType.KICK -> {
                spawnBurstNorm(midSx, midSy, 14, ImperialGold, SolarCrimson, 0.72f)
                spawnBurstNorm(targetSx, targetSy + 0.12f, 5, Color(0xFFD6CEBE), ImperialGold.copy(alpha = 0.45f), 0.30f, isDust = true)
                spawnWaveNorm(midSx, midSy, ImperialGold, 0.115f, 0.28f, 4.8f)
                spawnSlashArc(midSx, midSy, SolarCrimson, facingRight, 0.12f, 165f, 7.5f)
            }
            HitImpactType.CHARGED -> {
                spawnBurstNorm(midSx, midSy, 18, ImperialGold, SolarCrimson, 0.88f)
                spawnWaveNorm(midSx, midSy, ImperialGold, 0.16f, 0.34f, 6.5f)
                spawnWaveNorm(midSx, midSy, SolarCrimson, 0.11f, 0.26f, 4.5f)
                spawnSlashArc(midSx, midSy, ImperialGold, facingRight, 0.14f, 195f, 9f)
            }
            HitImpactType.AERIAL -> {
                spawnBurstNorm(midSx, midSy, 14, CyberCyan, ImperialGold, 0.76f)
                spawnWaveNorm(targetSx, targetSy + 0.10f, CyberCyan, 0.14f, 0.30f, 5.5f)
                spawnSlashArc(midSx, midSy, CyberCyan, facingRight, 0.12f, 175f, 8f)
            }
            HitImpactType.BLOCKED -> {
                spawnBurstNorm(targetSx, targetSy, 7, CyberCyan, Color.White, 0.44f)
                spawnWaveNorm(targetSx, targetSy, CyberCyan, 0.08f, 0.24f, 4.5f)
            }
            HitImpactType.SHIELD_BLOCK -> {
                spawnBurstNorm(targetSx, targetSy, 12, EmeraldOnline, CyberCyan, 0.56f)
                spawnWaveNorm(targetSx, targetSy, EmeraldOnline, 0.12f, 0.30f, 5.5f)
            }
            HitImpactType.DODGED -> {
                spawnBurstNorm(targetSx, targetSy + 0.12f, 6, Color(0xFFB6C2D9), EmeraldOnline.copy(alpha = 0.7f), 0.30f, isDust = true)
                spawnWaveNorm(targetSx, targetSy, EmeraldOnline, 0.07f, 0.20f, 3.0f)
            }
            HitImpactType.SPECIAL -> {
                spawnBurstNorm(midSx, midSy, 16, CyberCyan, ImperialGold, 0.82f)
                spawnBurstNorm(targetSx, targetSy + 0.12f, 6, Color(0xFF9EA6B8), CyberCyan.copy(alpha = 0.4f), 0.34f, isDust = true)
                spawnWaveNorm(midSx, midSy, CyberCyan, 0.15f, 0.34f, 6.0f)
                spawnSlashArc(midSx, midSy, CyberCyan, facingRight, 0.15f, 200f, 9f)
            }
            HitImpactType.ULTIMATE, HitImpactType.KO -> {
                spawnBurstNorm(midSx, midSy, 22, ImperialGold, SolarCrimson, 0.96f)
                spawnBurstNorm(targetSx, targetSy + 0.12f, 8, Color(0xFFB0B7C6), ImperialGold.copy(alpha = 0.5f), 0.42f, isDust = true)
                spawnWaveNorm(midSx, midSy, ImperialGold, 0.24f, 0.46f, 8.0f)
                spawnWaveNorm(midSx, midSy, SolarCrimson, 0.17f, 0.36f, 5.0f)
                spawnSlashArc(midSx, midSy, ImperialGold, facingRight, 0.18f, 220f, 10f)
            }
        }
    }

    // Spawn motion arc when P1 or P2 swings even before contact
    LaunchedEffect(hud.p1AnimState, hud.p1AttackKind) {
        if (hud.p1AnimState == AnimState.ATTACK || hud.p1AnimState == AnimState.SPECIAL_ATTACK) {
            val (c1, _) = elementColors(hud.p1Element)
            val right = hud.p2ScreenX >= hud.p1ScreenX
            val sweep = when (hud.p1AttackKind) {
                AttackKind.COMBO_3, AttackKind.CHARGED, AttackKind.SPECIAL -> 170f
                AttackKind.AERIAL -> 150f
                else -> 115f
            }
            spawnSlashArc(hud.p1ScreenX, hud.p1ScreenY, c1, right, 0.085f, sweep, 5.5f)
        } else if (hud.p1AnimState == AnimState.LAND) {
            spawnBurstNorm(hud.p1ScreenX, hud.p1ScreenY + 0.11f, 5, Color(0xFFD6CEBE), Color.White, 0.24f, isDust = true)
        }
    }

    LaunchedEffect(hud.p2AnimState, hud.p2AttackKind) {
        if (hud.p2AnimState == AnimState.ATTACK || hud.p2AnimState == AnimState.SPECIAL_ATTACK) {
            val (c2, _) = elementColors(hud.p2Element)
            val right = hud.p1ScreenX >= hud.p2ScreenX
            spawnSlashArc(hud.p2ScreenX, hud.p2ScreenY, c2, right, 0.085f, 120f, 5.5f)
        } else if (hud.p2AnimState == AnimState.LAND) {
            spawnBurstNorm(hud.p2ScreenX, hud.p2ScreenY + 0.11f, 5, Color(0xFFD6CEBE), Color.White, 0.24f, isDust = true)
        }
    }

    LaunchedEffect(Unit) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { nanos ->
                val dt = if (lastNanos == 0L) 1f / 60f else ((nanos - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                lastNanos = nanos
                clockSec += dt
                for (i in 0 until MAX_PARTICLES) {
                    val p = particlePool[i]
                    if (!p.active) continue
                    p.life += dt
                    if (p.life >= p.maxLife) {
                        p.active = false
                    } else {
                        p.xNorm += p.vx * dt
                        p.yNorm += p.vy * dt
                        if (p.isDust) {
                            p.vx *= 0.92f
                            p.vy *= 0.94f
                        } else {
                            p.vy += 0.95f * dt
                        }
                    }
                }
                for (i in 0 until MAX_SHOCKWAVES) {
                    val w = wavePool[i]
                    if (!w.active) continue
                    w.life += dt
                    if (w.life >= w.maxLife) w.active = false
                }
                for (i in 0 until MAX_SLASH_ARCS) {
                    val s = slashPool[i]
                    if (!s.active) continue
                    s.life += dt
                    if (s.life >= s.maxLife) s.active = false
                }
                for (i in 0 until AMBIENT_MOTES) {
                    val m = ambientMotes[i]
                    m.xNorm += m.speedX * dt
                    m.yNorm += m.speedY * dt
                    if (m.xNorm > 1.04f) m.xNorm = -0.04f
                    if (m.yNorm > 0.96f) m.yNorm = 0.04f
                }
            }
        }
    }

    Canvas(modifier = modifier) {
        val now = clockSec
        val w = size.width
        val h = size.height
        val minDim = minOf(w, h)

        // Ambient sakura petals & golden sunlight motes
        val moteLimit = if (batterySaver) AMBIENT_MOTES / 2 else AMBIENT_MOTES
        for (i in 0 until moteLimit) {
            val m = ambientMotes[i]
            drawCircle(
                color = (if (m.isGold) ImperialGold else Color(0xFFFFB2C8)).copy(alpha = m.alpha),
                radius = m.radius,
                center = Offset(m.xNorm * w, m.yNorm * h),
            )
        }

        // Per-fighter elemental aura, charge orb, sprint trails, recovery glow, and hexagonal shields
        drawFighterEffects(
            w = w,
            h = h,
            minDim = minDim,
            clockSec = now,
            sx = hud.p1ScreenX,
            sy = hud.p1ScreenY,
            element = hud.p1Element,
            animState = hud.p1AnimState,
            shieldActive = hud.p1ShieldActive,
            chargeProgress = hud.p1ChargeProgress,
        )
        drawFighterEffects(
            w = w,
            h = h,
            minDim = minDim,
            clockSec = now + 1.3f,
            sx = hud.p2ScreenX,
            sy = hud.p2ScreenY,
            element = hud.p2Element,
            animState = hud.p2AnimState,
            shieldActive = hud.p2ShieldActive,
            chargeProgress = hud.p2ChargeProgress,
        )

        // Motion slash arcs (subtle accent behind 3D slash crescent)
        for (i in 0 until MAX_SLASH_ARCS) {
            val s = slashPool[i]
            if (!s.active) continue
            val t = (s.life / s.maxLife).coerceIn(0f, 1f)
            val alpha = (1f - t) * 0.62f
            val r = s.radiusFrac * minDim * (0.9f + t * 0.35f)
            val cx = s.xNorm * w
            val cy = s.yNorm * h
            drawArc(
                color = s.color.copy(alpha = alpha),
                startAngle = s.startAngle + t * 28f,
                sweepAngle = s.sweepAngle,
                useCenter = false,
                topLeft = Offset(cx - r, cy - r),
                size = Size(r * 2f, r * 2f),
                style = Stroke(width = s.strokeWidth * (1f - t * 0.5f), cap = StrokeCap.Round),
            )
        }

        // Impact shockwave rings (lightweight screen accent around 3D shockwave ring)
        for (i in 0 until MAX_SHOCKWAVES) {
            val sw = wavePool[i]
            if (!sw.active) continue
            val t = (sw.life / sw.maxLife).coerceIn(0f, 1f)
            val alpha = (1f - t) * 0.54f
            val center = Offset(sw.xNorm * w, sw.yNorm * h)
            val radius = (0.015f + t * sw.maxRadiusFrac) * minDim * 2f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(sw.color.copy(alpha = alpha * 0.14f), Color.Transparent),
                    center = center,
                    radius = radius.coerceAtLeast(1f),
                ),
                radius = radius.coerceAtLeast(1f),
                center = center,
            )
            drawCircle(
                color = sw.color.copy(alpha = alpha),
                radius = radius.coerceAtLeast(1f),
                center = center,
                style = Stroke(width = sw.strokeWidth * (1f - t * 0.65f)),
            )
        }

        // Spark & dust particles
        for (i in 0 until MAX_PARTICLES) {
            val p = particlePool[i]
            if (!p.active) continue
            val t = (p.life / p.maxLife).coerceIn(0f, 1f)
            val alpha = (1f - t) * (if (p.isDust) 0.42f else 0.92f)
            val cx = p.xNorm * w
            val cy = p.yNorm * h
            if (p.isDust) {
                drawCircle(
                    color = p.color.copy(alpha = alpha),
                    radius = p.radius * (0.8f + t * 1.4f),
                    center = Offset(cx, cy),
                )
            } else {
                val tail = Offset(cx - p.vx * minDim * 0.06f, cy - p.vy * minDim * 0.06f)
                drawLine(
                    color = p.color.copy(alpha = alpha),
                    start = tail,
                    end = Offset(cx, cy),
                    strokeWidth = p.radius * (1f - t * 0.5f),
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}

private fun DrawScope.drawFighterEffects(
    w: Float,
    h: Float,
    minDim: Float,
    clockSec: Float,
    sx: Float,
    sy: Float,
    element: FighterElement,
    animState: AnimState,
    shieldActive: Boolean,
    chargeProgress: Float,
) {
    val cx = sx * w
    val cy = sy * h
    val (primary, secondary) = elementColors(element)

    // 1. Subtle ground glow only during Special or Sprint (idle grounding comes from real PCF shadows + 3D aura)
    if (animState == AnimState.SPECIAL_ATTACK || animState == AnimState.SPRINT) {
        val auraAlpha = if (animState == AnimState.SPECIAL_ATTACK) 0.20f else 0.12f
        val groundCenter = Offset(cx, (cy + minDim * 0.11f).coerceAtMost(h * 0.94f))
        val auraRadius = (minDim * 0.085f).coerceAtLeast(10f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(primary.copy(alpha = auraAlpha), Color.Transparent),
                center = groundCenter,
                radius = auraRadius,
            ),
            radius = auraRadius,
            center = groundCenter,
        )
    }

    // 2. Sprint anime speed streaks
    if (animState == AnimState.SPRINT) {
        for (i in 0 until 4) {
            val yOff = (i - 1.5f) * minDim * 0.035f
            val phase = ((clockSec * 5f + i * 0.25f) % 1f)
            val x1 = cx - (0.04f + phase * 0.08f) * minDim
            val x2 = x1 - minDim * 0.06f
            drawLine(
                color = secondary.copy(alpha = (1f - phase) * 0.55f),
                start = Offset(x1, cy + yOff),
                end = Offset(x2, cy + yOff),
                strokeWidth = 2.5f,
                cap = StrokeCap.Round,
            )
        }
    }

    // 3. Charged Energy Attack rising core & converging sparks (complements 3D vfx_aura)
    if (chargeProgress > 0.05f) {
        val r = minDim * (0.04f + chargeProgress * 0.05f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.36f * chargeProgress),
                    secondary.copy(alpha = 0.28f * chargeProgress),
                    Color.Transparent,
                ),
                center = Offset(cx, cy),
                radius = r.coerceAtLeast(4f),
            ),
            radius = r.coerceAtLeast(4f),
            center = Offset(cx, cy),
        )
        drawCircle(
            color = ImperialGold.copy(alpha = 0.65f),
            radius = r * 0.78f,
            center = Offset(cx, cy),
            style = Stroke(width = 2.2f),
        )
    }

    // 4. Recovery shimmer
    if (animState == AnimState.RECOVERY) {
        val r = minDim * 0.11f
        drawCircle(
            color = EmeraldOnline.copy(alpha = 0.42f),
            radius = r,
            center = Offset(cx, cy),
            style = Stroke(width = 2.2f),
        )
    }

    // 5. Crisp Hexagonal Shield UI Accent (surrounds the 3D faceted energy shield dome without obscuring the fighter)
    if (shieldActive || animState == AnimState.DEFEND) {
        val shieldRadius = minDim * if (shieldActive) 0.135f else 0.105f
        val shieldColor = if (shieldActive) primary else CyberCyan
        val accentColor = if (shieldActive) secondary else Color.White

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    shieldColor.copy(alpha = if (shieldActive) 0.09f else 0.05f),
                    shieldColor.copy(alpha = 0.02f),
                    Color.Transparent,
                ),
                center = Offset(cx, cy),
                radius = shieldRadius,
            ),
            radius = shieldRadius,
            center = Offset(cx, cy),
        )

        val hexPath = Path()
        val rotOffset = clockSec * (if (shieldActive) 1.4f else 0.5f)
        for (k in 0 until 6) {
            val angle = rotOffset + (k * Math.PI.toFloat() / 3f)
            val vx = cx + cos(angle) * shieldRadius
            val vy = cy + sin(angle) * shieldRadius
            if (k == 0) hexPath.moveTo(vx, vy) else hexPath.lineTo(vx, vy)
        }
        hexPath.close()
        drawPath(
            path = hexPath,
            color = accentColor.copy(alpha = if (shieldActive) 0.68f else 0.48f),
            style = Stroke(width = if (shieldActive) 2.4f else 1.8f),
        )
        drawCircle(
            color = shieldColor.copy(alpha = if (shieldActive) 0.40f else 0.25f),
            radius = shieldRadius * 0.90f,
            center = Offset(cx, cy),
            style = Stroke(width = 1.4f),
        )
    }
}
