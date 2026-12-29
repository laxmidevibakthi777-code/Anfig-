package com.example.game

import com.example.data.FighterCombatProfile
import com.example.data.FighterElement
import com.example.data.GameCatalog
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * High-level gameplay combat state (preserved for multiplayer & simulation logic).
 */
enum class FighterCombatState {
    IDLE,
    MOVE,
    JUMP,
    LANDING,
    BLOCK,
    DODGE,
    ATTACK,
    SPECIAL,
    ULTIMATE,
    HITSTUN,
    RECOVERY,
    KO,
    VICTORY,
}

/**
 * Explicit 15-state animation state machine controlling GLB skeletal blending
 * and secondary procedural motion in the 3D engine.
 */
enum class AnimState {
    IDLE,
    WALK,
    RUN,
    SPRINT,
    JUMP,
    FALL,
    LAND,
    ATTACK,
    SPECIAL_ATTACK,
    DEFEND,
    DODGE,
    HIT_REACTION,
    RECOVERY,
    VICTORY,
    DEFEAT,
}

enum class AttackKind {
    NONE,
    COMBO_1,
    COMBO_2,
    COMBO_3,
    KICK,
    CHARGED,
    AERIAL,
    SPECIAL,
    ULTIMATE,
}

enum class AIState {
    IDLE_WATCH,
    APPROACH,
    NAVIGATE_OBSTACLE,
    SPACE_CONTROL,
    COMBO_OFFENSE,
    GUARD_SHIELD,
    EVADE,
    RECOVER,
}

enum class OpponentMode(val label: String) {
    LOCAL_AI("LOCAL AI"),
    DUMMY("DUMMY"),
}

enum class MatchPhase {
    FIGHTING,
    VICTORY,
    DEFEAT,
    DRAW,
}

enum class HitImpactType {
    NORMAL,
    KICK,
    CHARGED,
    AERIAL,
    BLOCKED,
    SHIELD_BLOCK,
    DODGED,
    SPECIAL,
    ULTIMATE,
    KO,
}

data class HitEvent(
    val id: Long,
    val damage: Int,
    val type: HitImpactType,
    val defenderIsPlayer1: Boolean,
    val comboCount: Int,
    val worldX: Float = 0f,
    val worldY: Float = 1.2f,
    val attackKind: AttackKind = AttackKind.NONE,
)

data class FighterSim(
    var fighterId: String = "kairo",
    var profile: FighterCombatProfile = GameCatalog.fighterById("kairo").combatProfile,
    val maxHp: Int = 1000,
    val maxEnergy: Int = 100,
    var hp: Int = 1000,
    var energy: Float = 35f,
    var x: Float = ArenaWorld.P1_SPAWN_X,
    var y: Float = 0f,
    var z: Float = ArenaWorld.P1_SPAWN_Z,
    var vx: Float = 0f,
    var vy: Float = 0f,
    var vz: Float = 0f,
    var facing: Float = 1f,
    var yawDeg: Float = 90f,
    var state: FighterCombatState = FighterCombatState.IDLE,
    var animState: AnimState = AnimState.IDLE,
    var attackKind: AttackKind = AttackKind.NONE,
    var comboStep: Int = 0,
    var comboWindowTimer: Float = 0f,
    var bufferedComboAttack: Boolean = false,
    var stateTimer: Float = 0f,
    var stateDuration: Float = 0f,
    var hitApplied: Boolean = false,
    var hitstunTimer: Float = 0f,
    var recoveryTimer: Float = 0f,
    var comboCount: Int = 0,
    var comboResetTimer: Float = 0f,
    var maxCombo: Int = 0,
    var isBlocking: Boolean = false,
    var shieldTimer: Float = 0f,
    var shieldCooldown: Float = 0f,
    var specialCooldown: Float = 0f,
    var isChargingAttack: Boolean = false,
    var chargeProgress: Float = 0f,
    var hurtTiltDeg: Float = 0f,
    var invulnTimer: Float = 0f,
    var dodgeCooldown: Float = 0f,
    var isKick: Boolean = false,
    var isRunning: Boolean = false,
    var isSprinting: Boolean = false,
    var sprintBuildTimer: Float = 0f,
    var turnTimer: Float = 0f,
    var landingTimer: Float = 0f,
    var isKnockback: Boolean = false,
    var isAerialAttack: Boolean = false,
)

data class CombatCommand(
    val moveX: Float = 0f,
    val moveZ: Float = 0f,
    val isBlocking: Boolean = false,
    val isSprinting: Boolean = false,
    val isChargingAttack: Boolean = false,
    val triggerJump: Boolean = false,
    val triggerDodge: Boolean = false,
    val triggerShield: Boolean = false,
    val triggerAttack: Boolean = false,
    val triggerKick: Boolean = false,
    val triggerChargedAttack: Boolean = false,
    val triggerSpecial: Boolean = false,
    val triggerUltimate: Boolean = false,
)

data class CombatHudSnapshot(
    val p1Hp: Int = 1000,
    val p1MaxHp: Int = 1000,
    val p1Energy: Int = 35,
    val p2Hp: Int = 1000,
    val p2MaxHp: Int = 1000,
    val p2Energy: Int = 35,
    val p1Combo: Int = 0,
    val p1MaxCombo: Int = 0,
    val p1ComboStep: Int = 0,
    val p1DodgeReady: Boolean = true,
    val p1ShieldCooldownSec: Float = 0f,
    val p1ShieldActive: Boolean = false,
    val p2ShieldActive: Boolean = false,
    val p1SpecialCooldownSec: Float = 0f,
    val p1ChargeProgress: Float = 0f,
    val p2ChargeProgress: Float = 0f,
    val p1AnimState: AnimState = AnimState.IDLE,
    val p2AnimState: AnimState = AnimState.IDLE,
    val p1AttackKind: AttackKind = AttackKind.NONE,
    val p2AttackKind: AttackKind = AttackKind.NONE,
    val p1Element: FighterElement = FighterElement.SOLAR,
    val p2Element: FighterElement = FighterElement.STORM,
    val p1SpecialName: String = "FLAME SURGE",
    val p1ShieldName: String = "EMBER AEGIS",
    val p1SpecialCost: Int = 35,
    val p1ScreenX: Float = 0.35f,
    val p1ScreenY: Float = 0.60f,
    val p2ScreenX: Float = 0.65f,
    val p2ScreenY: Float = 0.60f,
    val roundTimeSec: Int = 99,
    val elapsedTimeSec: Float = 0f,
    val matchPhase: MatchPhase = MatchPhase.FIGHTING,
    val activeActionLabel: String = "READY",
    val activeZoneLabel: String = ArenaWorld.Zone.CENTRAL_PLAZA.label,
    val fighterSeparation: Float = 5.2f,
    val p1X: Float = ArenaWorld.P1_SPAWN_X,
    val p1Y: Float = 0f,
    val p1Z: Float = ArenaWorld.P1_SPAWN_Z,
    val p2X: Float = ArenaWorld.P2_SPAWN_X,
    val p2Y: Float = 0f,
    val p2Z: Float = ArenaWorld.P2_SPAWN_Z,
    val lastHitEvent: HitEvent? = null,
)

class CombatSimulation(
    p1FighterId: String = "kairo",
    p2FighterId: String = "ryujin",
) {
    companion object {
        const val MIN_BODY_SEP = 1.05f
        const val MOVE_SPEED = 5.4f
        const val JUMP_VEL = 8.2f
        const val GRAVITY = 20.0f
        const val ROUND_DURATION_SEC = 99f

        const val SPECIAL_COST = 35f
        const val ULTIMATE_COST = 100f
    }

    val p1 = FighterSim(x = ArenaWorld.P1_SPAWN_X, z = ArenaWorld.P1_SPAWN_Z, facing = 1f, yawDeg = 90f)
    val p2 = FighterSim(x = ArenaWorld.P2_SPAWN_X, z = ArenaWorld.P2_SPAWN_Z, facing = -1f, yawDeg = -90f)

    var roundTimerSec: Float = ROUND_DURATION_SEC
        private set
    var elapsedSec: Float = 0f
        private set
    var matchPhase: MatchPhase = MatchPhase.FIGHTING
        private set
    var hitstopTimer: Float = 0f
        private set
    var screenShake: Float = 0f
        private set
    var ultimateCamTimer: Float = 0f
        private set
    var lastHitEvent: HitEvent? = null
        private set
    var aiState: AIState = AIState.IDLE_WATCH
        private set

    private var nextHitId = 1L
    private var aiDecisionTimer = 0.25f
    private var aiCurrentMoveX = 0f
    private var aiCurrentMoveZ = 0f
    private var aiBlocking = false
    private var aiCircleDir = 1f

    init {
        reset(p1FighterId, p2FighterId)
    }

    fun configureFighters(p1FighterId: String, p2FighterId: String) {
        val bp1 = GameCatalog.fighterById(p1FighterId)
        val bp2 = GameCatalog.fighterById(p2FighterId)
        p1.fighterId = bp1.id
        p1.profile = bp1.combatProfile
        p2.fighterId = bp2.id
        p2.profile = bp2.combatProfile
    }

    fun reset(
        p1FighterId: String = p1.fighterId,
        p2FighterId: String = p2.fighterId,
    ) {
        configureFighters(p1FighterId, p2FighterId)
        resetFighter(p1, ArenaWorld.P1_SPAWN_X, ArenaWorld.P1_SPAWN_Z, facing = 1f, yawDeg = 90f, startEnergy = 35f)
        resetFighter(p2, ArenaWorld.P2_SPAWN_X, ArenaWorld.P2_SPAWN_Z, facing = -1f, yawDeg = -90f, startEnergy = 25f)

        roundTimerSec = ROUND_DURATION_SEC
        elapsedSec = 0f
        matchPhase = MatchPhase.FIGHTING
        hitstopTimer = 0f
        screenShake = 0f
        ultimateCamTimer = 0f
        lastHitEvent = null
        aiState = AIState.IDLE_WATCH
        aiDecisionTimer = 0.28f
        aiCurrentMoveX = 0f
        aiCurrentMoveZ = 0f
        aiBlocking = false
        aiCircleDir = 1f
    }

    private fun resetFighter(
        f: FighterSim,
        spawnX: Float,
        spawnZ: Float,
        facing: Float,
        yawDeg: Float,
        startEnergy: Float,
    ) {
        f.hp = f.maxHp
        f.energy = startEnergy
        f.x = spawnX
        f.y = ArenaWorld.sampleGroundHeight(spawnX, spawnZ)
        f.z = spawnZ
        f.vx = 0f
        f.vy = 0f
        f.vz = 0f
        f.facing = facing
        f.yawDeg = yawDeg
        f.state = FighterCombatState.IDLE
        f.animState = AnimState.IDLE
        f.attackKind = AttackKind.NONE
        f.comboStep = 0
        f.comboWindowTimer = 0f
        f.bufferedComboAttack = false
        f.stateTimer = 0f
        f.stateDuration = 0f
        f.hitApplied = false
        f.hitstunTimer = 0f
        f.recoveryTimer = 0f
        f.comboCount = 0
        f.comboResetTimer = 0f
        f.maxCombo = 0
        f.isBlocking = false
        f.shieldTimer = 0f
        f.shieldCooldown = 0f
        f.specialCooldown = 0f
        f.isChargingAttack = false
        f.chargeProgress = 0f
        f.hurtTiltDeg = 0f
        f.invulnTimer = 0f
        f.dodgeCooldown = 0f
        f.isKick = false
        f.isRunning = false
        f.isSprinting = false
        f.sprintBuildTimer = 0f
        f.turnTimer = 0f
        f.landingTimer = 0f
        f.isKnockback = false
        f.isAerialAttack = false
    }

    fun step(dtRaw: Float, p1Cmd: CombatCommand, opponentMode: OpponentMode) {
        val dt = dtRaw.coerceIn(0.001f, 0.05f)
        screenShake = max(0f, screenShake - dt * 2.8f)
        ultimateCamTimer = max(0f, ultimateCamTimer - dt)

        if (hitstopTimer > 0f) {
            hitstopTimer = max(0f, hitstopTimer - dt)
            return
        }

        if (matchPhase != MatchPhase.FIGHTING) {
            updatePhysics(p1, dt)
            updatePhysics(p2, dt)
            updateHurtTilt(p1, dt)
            updateHurtTilt(p2, dt)
            refreshAnimState(p1)
            refreshAnimState(p2)
            return
        }

        elapsedSec += dt
        roundTimerSec = max(0f, roundTimerSec - dt)

        // Passive energy generation scales gently
        p1.energy = min(p1.maxEnergy.toFloat(), p1.energy + dt * 2.4f)
        p2.energy = min(p2.maxEnergy.toFloat(), p2.energy + dt * 1.9f)

        val p2Cmd = computeOpponentCommand(dt, opponentMode)

        updateFacing()
        applyCommand(p1, p1Cmd, isPlayer1 = true, dt = dt)
        applyCommand(p2, p2Cmd, isPlayer1 = false, dt = dt)

        advanceFighter(p1, dt)
        advanceFighter(p2, dt)

        resolveBodySeparation()

        // Hit detection (both directions)
        checkHit(attacker = p1, defender = p2, defenderIsPlayer1 = false)
        checkHit(attacker = p2, defender = p1, defenderIsPlayer1 = true)

        refreshAnimState(p1)
        refreshAnimState(p2)

        // Check KO or Round Timeout
        when {
            p2.hp <= 0 && p1.hp <= 0 -> {
                p1.state = FighterCombatState.KO
                p2.state = FighterCombatState.KO
                p1.animState = AnimState.DEFEAT
                p2.animState = AnimState.DEFEAT
                matchPhase = MatchPhase.DRAW
            }
            p2.hp <= 0 -> {
                p2.state = FighterCombatState.KO
                p1.state = FighterCombatState.VICTORY
                p2.animState = AnimState.DEFEAT
                p1.animState = AnimState.VICTORY
                matchPhase = MatchPhase.VICTORY
            }
            p1.hp <= 0 -> {
                p1.state = FighterCombatState.KO
                p2.state = FighterCombatState.VICTORY
                p1.animState = AnimState.DEFEAT
                p2.animState = AnimState.VICTORY
                matchPhase = MatchPhase.DEFEAT
            }
            roundTimerSec <= 0f -> {
                matchPhase = when {
                    p1.hp > p2.hp -> {
                        p1.state = FighterCombatState.VICTORY
                        p2.state = FighterCombatState.KO
                        p1.animState = AnimState.VICTORY
                        p2.animState = AnimState.DEFEAT
                        MatchPhase.VICTORY
                    }
                    p2.hp > p1.hp -> {
                        p2.state = FighterCombatState.VICTORY
                        p1.state = FighterCombatState.KO
                        p2.animState = AnimState.VICTORY
                        p1.animState = AnimState.DEFEAT
                        MatchPhase.DEFEAT
                    }
                    else -> MatchPhase.DRAW
                }
            }
        }
    }

    private fun yawToDegrees(dx: Float, dz: Float): Float =
        (atan2(dx.toDouble(), dz.toDouble()) * 180.0 / Math.PI).toFloat()

    private fun moveToward(current: Float, target: Float, maxDelta: Float): Float {
        val diff = target - current
        return when {
            abs(diff) <= maxDelta -> target
            diff > 0f -> current + maxDelta
            else -> current - maxDelta
        }
    }

    private fun approachYaw(currentDeg: Float, targetDeg: Float, maxDeltaDeg: Float): Float {
        val delta = ((targetDeg - currentDeg + 540f).mod(360f)) - 180f
        return if (abs(delta) <= maxDeltaDeg) {
            targetDeg
        } else {
            currentDeg + if (delta > 0f) maxDeltaDeg else -maxDeltaDeg
        }
    }

    private fun updateFacing() {
        val dx12 = p2.x - p1.x
        val dz12 = p2.z - p1.z
        val dist = sqrt(dx12 * dx12 + dz12 * dz12)
        if (!isAttackLocked(p1) && p1.state != FighterCombatState.KO && p1.state != FighterCombatState.RECOVERY) {
            val next = if (p1.x <= p2.x) 1f else -1f
            if (next != p1.facing) {
                p1.facing = next
                p1.turnTimer = 0.24f
            }
            if (dist < 7.5f && dist > 0.05f && p1.state != FighterCombatState.MOVE) {
                p1.yawDeg = yawToDegrees(dx12, dz12)
            }
        }
        if (!isAttackLocked(p2) && p2.state != FighterCombatState.KO && p2.state != FighterCombatState.RECOVERY) {
            val next = if (p2.x <= p1.x) 1f else -1f
            if (next != p2.facing) {
                p2.facing = next
                p2.turnTimer = 0.24f
            }
            if (dist > 0.05f) {
                p2.yawDeg = yawToDegrees(-dx12, -dz12)
            }
        }
    }

    private fun isAttackLocked(f: FighterSim): Boolean {
        return f.state == FighterCombatState.ATTACK ||
            f.state == FighterCombatState.SPECIAL ||
            f.state == FighterCombatState.ULTIMATE ||
            f.state == FighterCombatState.DODGE ||
            f.state == FighterCombatState.HITSTUN
    }

    private fun startAttack(
        f: FighterSim,
        kind: AttackKind,
        duration: Float,
        lungeSpeed: Float,
        fwdX: Float,
        fwdZ: Float,
        isAerial: Boolean = false,
    ) {
        f.state = FighterCombatState.ATTACK
        f.attackKind = kind
        f.isKick = (kind == AttackKind.KICK || kind == AttackKind.COMBO_3)
        f.isAerialAttack = isAerial
        f.isBlocking = false
        f.isChargingAttack = false
        f.stateTimer = 0f
        f.stateDuration = duration
        f.hitApplied = false
        f.bufferedComboAttack = false
        if (lungeSpeed > 0f) {
            f.vx = fwdX * lungeSpeed
            f.vz = fwdZ * lungeSpeed
        }
    }

    private fun applyCommand(f: FighterSim, cmd: CombatCommand, isPlayer1: Boolean, dt: Float) {
        if (f.state == FighterCombatState.KO || f.state == FighterCombatState.VICTORY) return
        if (f.hitstunTimer > 0f || f.state == FighterCombatState.RECOVERY) return

        val profile = f.profile
        val groundY = ArenaWorld.sampleGroundHeight(f.x, f.z)
        val grounded = f.y <= groundY + 0.05f && abs(f.vy) < 1.1f

        val rawMag = sqrt(cmd.moveX * cmd.moveX + cmd.moveZ * cmd.moveZ)
        val mag = rawMag.coerceAtMost(1f)
        val dirX = if (mag > 0.1f) cmd.moveX / rawMag else sin(Math.toRadians(f.yawDeg.toDouble())).toFloat()
        val dirZ = if (mag > 0.1f) cmd.moveZ / rawMag else cos(Math.toRadians(f.yawDeg.toDouble())).toFloat()
        val fwdX = sin(Math.toRadians(f.yawDeg.toDouble())).toFloat()
        val fwdZ = cos(Math.toRadians(f.yawDeg.toDouble())).toFloat()

        // Combo queue buffering while inside active basic attack
        if (f.state == FighterCombatState.ATTACK && !f.isAerialAttack &&
            (f.attackKind == AttackKind.COMBO_1 || f.attackKind == AttackKind.COMBO_2)
        ) {
            if (cmd.triggerAttack && f.stateTimer >= 0.06f) {
                f.bufferedComboAttack = true
            }
            if ((f.bufferedComboAttack || cmd.triggerAttack) && f.stateTimer >= f.stateDuration * 0.52f) {
                val nextKind = if (f.attackKind == AttackKind.COMBO_1) AttackKind.COMBO_2 else AttackKind.COMBO_3
                val nextStep = if (nextKind == AttackKind.COMBO_2) 2 else 3
                val spd = profile.attackSpeedScale
                val dur = if (nextKind == AttackKind.COMBO_2) 0.42f / spd else 0.52f / spd
                f.comboStep = nextStep
                f.comboWindowTimer = 0.34f
                startAttack(f, nextKind, dur, if (nextKind == AttackKind.COMBO_3) 3.4f else 2.4f, fwdX, fwdZ)
                return
            }
        }

        val canStartAction = f.state != FighterCombatState.ATTACK &&
            f.state != FighterCombatState.SPECIAL &&
            f.state != FighterCombatState.ULTIMATE &&
            f.state != FighterCombatState.DODGE

        // Active Defensive Protection / Energy Shield Ability (can cancel normal movement/block)
        if (canStartAction && cmd.triggerShield && f.shieldCooldown <= 0f) {
            f.shieldTimer = profile.shieldDurationSec
            f.shieldCooldown = profile.shieldCooldownSec
            f.isChargingAttack = false
            f.chargeProgress = 0f
            f.isBlocking = true
            f.state = FighterCombatState.BLOCK
            lastHitEvent = HitEvent(
                id = nextHitId++,
                damage = 0,
                type = HitImpactType.SHIELD_BLOCK,
                defenderIsPlayer1 = isPlayer1,
                comboCount = 0,
                worldX = f.x,
                worldY = f.y + 1.15f,
            )
            return
        }

        if (canStartAction) {
            // Charged energy attack buildup & release
            if (cmd.isChargingAttack && grounded) {
                f.isChargingAttack = true
                f.isBlocking = false
                f.chargeProgress = (f.chargeProgress + dt / 0.85f).coerceIn(0f, 1f)
                f.vx = moveToward(f.vx, 0f, profile.deceleration * dt)
                f.vz = moveToward(f.vz, 0f, profile.deceleration * dt)
                f.state = FighterCombatState.BLOCK // windup brace stance until release
                return
            } else if (f.isChargingAttack && (cmd.triggerChargedAttack || !cmd.isChargingAttack)) {
                val releaseCharge = f.chargeProgress
                f.isChargingAttack = false
                if (releaseCharge >= 0.22f) {
                    f.chargeProgress = releaseCharge
                    startAttack(
                        f = f,
                        kind = AttackKind.CHARGED,
                        duration = 0.54f,
                        lungeSpeed = 5.4f + releaseCharge * 3.0f,
                        fwdX = fwdX,
                        fwdZ = fwdZ,
                    )
                    return
                }
                f.chargeProgress = 0f
            } else if (cmd.triggerChargedAttack && grounded) {
                f.chargeProgress = 0.75f
                startAttack(f, AttackKind.CHARGED, 0.54f, 6.8f, fwdX, fwdZ)
                return
            }

            if (cmd.triggerDodge && f.dodgeCooldown <= 0f) {
                val dashX = if (mag > 0.15f) dirX else -fwdX
                val dashZ = if (mag > 0.15f) dirZ else -fwdZ
                f.state = FighterCombatState.DODGE
                f.attackKind = AttackKind.NONE
                f.stateTimer = 0f
                f.stateDuration = 0.28f
                f.invulnTimer = 0.24f
                f.dodgeCooldown = profile.dodgeCooldownSec
                f.isBlocking = false
                f.isChargingAttack = false
                f.chargeProgress = 0f
                f.vx = dashX * profile.dodgeSpeed
                f.vz = dashZ * profile.dodgeSpeed
                if (mag > 0.15f) f.yawDeg = yawToDegrees(dashX, dashZ)
                lastHitEvent = HitEvent(
                    id = nextHitId++,
                    damage = 0,
                    type = HitImpactType.DODGED,
                    defenderIsPlayer1 = isPlayer1,
                    comboCount = 0,
                    worldX = f.x,
                    worldY = f.y + 0.9f,
                )
                return
            }

            when {
                cmd.triggerUltimate && f.energy >= ULTIMATE_COST -> {
                    f.energy = 0f
                    f.state = FighterCombatState.ULTIMATE
                    f.attackKind = AttackKind.ULTIMATE
                    f.stateTimer = 0f
                    f.stateDuration = 1.05f
                    f.hitApplied = false
                    f.isBlocking = false
                    f.isChargingAttack = false
                    f.chargeProgress = 0f
                    if (isPlayer1) ultimateCamTimer = 1.15f
                    screenShake = max(screenShake, 0.22f)
                    return
                }
                cmd.triggerSpecial && f.energy >= profile.specialCost && f.specialCooldown <= 0f -> {
                    f.energy -= profile.specialCost
                    f.specialCooldown = profile.specialCooldownSec
                    f.state = FighterCombatState.SPECIAL
                    f.attackKind = AttackKind.SPECIAL
                    f.stateTimer = 0f
                    f.stateDuration = 0.70f
                    f.hitApplied = false
                    f.isBlocking = false
                    f.isChargingAttack = false
                    f.chargeProgress = 0f
                    f.vx = fwdX * profile.specialLungeSpeed
                    f.vz = fwdZ * profile.specialLungeSpeed
                    return
                }
                !grounded && (cmd.triggerAttack || cmd.triggerKick) -> {
                    // Aerial Dive / Air-Slash Attack while airborne
                    f.vy = max(f.vy, -1.6f)
                    f.comboStep = 1
                    startAttack(
                        f = f,
                        kind = AttackKind.AERIAL,
                        duration = 0.48f,
                        lungeSpeed = 4.6f,
                        fwdX = fwdX,
                        fwdZ = fwdZ,
                        isAerial = true,
                    )
                    return
                }
                cmd.triggerKick -> {
                    f.comboStep = 0
                    startAttack(
                        f = f,
                        kind = AttackKind.KICK,
                        duration = 0.48f / profile.attackSpeedScale,
                        lungeSpeed = 2.4f,
                        fwdX = fwdX,
                        fwdZ = fwdZ,
                    )
                    return
                }
                cmd.triggerAttack -> {
                    val spd = profile.attackSpeedScale
                    val useNextStep = f.comboWindowTimer > 0f && f.comboStep in 1..2
                    val nextStep = if (useNextStep) f.comboStep + 1 else 1
                    val kind = when (nextStep) {
                        2 -> AttackKind.COMBO_2
                        3 -> AttackKind.COMBO_3
                        else -> AttackKind.COMBO_1
                    }
                    f.comboStep = nextStep
                    f.comboWindowTimer = 0.36f
                    val dur = when (kind) {
                        AttackKind.COMBO_2 -> 0.42f / spd
                        AttackKind.COMBO_3 -> 0.50f / spd
                        else -> 0.40f / spd
                    }
                    startAttack(f, kind, dur, if (nextStep == 3) 3.2f else 1.7f, fwdX, fwdZ)
                    return
                }
            }
        }

        if (isAttackLocked(f)) return

        if (cmd.triggerJump && grounded) {
            f.vy = profile.jumpVelocity
            f.state = FighterCombatState.JUMP
            f.isBlocking = false
            f.isRunning = false
            f.isSprinting = false
            f.sprintBuildTimer = 0f
            return
        }

        f.isBlocking = cmd.isBlocking && grounded
        val canLeaveLanding = f.state != FighterCombatState.LANDING || f.landingTimer <= 0.08f
        val shieldSpeedMultiplier = if (f.shieldTimer > 0f) profile.shieldSpeedBoost else 1.0f

        if (mag > 0.08f) {
            val targetYaw = yawToDegrees(dirX, dirZ)
            val yawDiff = abs(((targetYaw - f.yawDeg + 540f).mod(360f)) - 180f)
            if (yawDiff > 110f && hypot(f.vx, f.vz) > 1.2f) {
                f.turnTimer = 0.20f
            }
            f.yawDeg = approachYaw(f.yawDeg, targetYaw, dt * 780f)

            if (!f.isBlocking && (cmd.isSprinting || mag > 0.84f)) {
                f.sprintBuildTimer += dt
            } else {
                f.sprintBuildTimer = max(0f, f.sprintBuildTimer - dt * 2f)
            }
            f.isRunning = !f.isBlocking && mag > 0.62f
            f.isSprinting = !f.isBlocking && (cmd.isSprinting || (mag > 0.86f && f.sprintBuildTimer >= 0.26f))

            val targetSpeed = when {
                f.isBlocking -> profile.walkSpeed * 0.48f
                f.state == FighterCombatState.LANDING -> profile.walkSpeed * 0.72f
                f.isSprinting -> profile.sprintSpeed
                f.isRunning -> profile.runSpeed
                else -> profile.walkSpeed * (mag / 0.62f).coerceIn(0.45f, 1.0f)
            } * shieldSpeedMultiplier

            val targetVx = dirX * targetSpeed
            val targetVz = dirZ * targetSpeed
            val maxStep = profile.acceleration * dt
            f.vx = moveToward(f.vx, targetVx, maxStep)
            f.vz = moveToward(f.vz, targetVz, maxStep)

            if (grounded && canLeaveLanding) {
                f.state = if (f.isBlocking) FighterCombatState.BLOCK else FighterCombatState.MOVE
            }
        } else {
            // Smooth stopping deceleration
            f.vx = moveToward(f.vx, 0f, profile.deceleration * dt)
            f.vz = moveToward(f.vz, 0f, profile.deceleration * dt)
            f.isRunning = false
            f.isSprinting = false
            f.sprintBuildTimer = 0f
            if (grounded && canLeaveLanding) {
                f.state = if (f.isBlocking) FighterCombatState.BLOCK else FighterCombatState.IDLE
            }
        }
    }

    private fun advanceFighter(f: FighterSim, dt: Float) {
        if (f.invulnTimer > 0f) f.invulnTimer = max(0f, f.invulnTimer - dt)
        if (f.dodgeCooldown > 0f) f.dodgeCooldown = max(0f, f.dodgeCooldown - dt)
        if (f.shieldTimer > 0f) f.shieldTimer = max(0f, f.shieldTimer - dt)
        if (f.shieldCooldown > 0f) f.shieldCooldown = max(0f, f.shieldCooldown - dt)
        if (f.specialCooldown > 0f) f.specialCooldown = max(0f, f.specialCooldown - dt)
        if (f.turnTimer > 0f) f.turnTimer = max(0f, f.turnTimer - dt)

        if (f.comboWindowTimer > 0f) {
            f.comboWindowTimer = max(0f, f.comboWindowTimer - dt)
            if (f.comboWindowTimer <= 0f && f.state != FighterCombatState.ATTACK) {
                f.comboStep = 0
            }
        }

        if (f.landingTimer > 0f) {
            f.landingTimer = max(0f, f.landingTimer - dt)
            if (f.landingTimer <= 0f && f.state == FighterCombatState.LANDING) {
                f.state = FighterCombatState.IDLE
            }
        }

        if (f.comboResetTimer > 0f) {
            f.comboResetTimer -= dt
            if (f.comboResetTimer <= 0f) {
                f.comboCount = 0
            }
        }

        if (f.recoveryTimer > 0f) {
            f.recoveryTimer = max(0f, f.recoveryTimer - dt)
            f.state = FighterCombatState.RECOVERY
            f.vx = moveToward(f.vx, 0f, f.profile.deceleration * dt)
            f.vz = moveToward(f.vz, 0f, f.profile.deceleration * dt)
            if (f.recoveryTimer <= 0f && f.hp > 0) {
                f.state = FighterCombatState.IDLE
            }
        } else if (f.hitstunTimer > 0f) {
            f.hitstunTimer = max(0f, f.hitstunTimer - dt)
            f.state = FighterCombatState.HITSTUN
            f.vx *= 0.86f
            f.vz *= 0.86f
            if (f.hitstunTimer <= 0f && f.hp > 0) {
                if (f.isKnockback) {
                    f.isKnockback = false
                    f.recoveryTimer = 0.28f
                    f.invulnTimer = max(f.invulnTimer, 0.22f)
                    f.state = FighterCombatState.RECOVERY
                } else {
                    f.state = FighterCombatState.IDLE
                }
            }
        } else if (
            f.state == FighterCombatState.ATTACK ||
            f.state == FighterCombatState.SPECIAL ||
            f.state == FighterCombatState.ULTIMATE ||
            f.state == FighterCombatState.DODGE
        ) {
            f.stateTimer += dt
            val damp = if (f.state == FighterCombatState.DODGE) 0.90f else 0.86f
            f.vx *= damp
            f.vz *= damp
            if (f.isAerialAttack && f.stateTimer > 0.14f) {
                // Dive sharply during aerial cleave
                f.vy = min(f.vy, -7.2f)
            }
            if (f.stateTimer >= f.stateDuration) {
                val finishedAerial = f.isAerialAttack
                val groundY = ArenaWorld.sampleGroundHeight(f.x, f.z)
                f.state = if (finishedAerial && f.y > groundY + 0.08f) FighterCombatState.JUMP else FighterCombatState.IDLE
                f.attackKind = AttackKind.NONE
                f.stateTimer = 0f
                f.hitApplied = false
                f.isKick = false
                f.isAerialAttack = false
                f.chargeProgress = 0f
            }
        }

        updatePhysics(f, dt)
        updateHurtTilt(f, dt)
    }

    private fun updatePhysics(f: FighterSim, dt: Float) {
        val nextX = f.x + f.vx * dt
        val nextZ = f.z + f.vz * dt
        val (rx, rz) = ArenaWorld.resolvePosition(nextX, nextZ, f.x, f.z)
        f.x = rx
        f.z = rz

        val groundY = ArenaWorld.sampleGroundHeight(f.x, f.z)
        val prevY = f.y
        val prevVy = f.vy
        if (f.y > groundY || f.vy > 0f) {
            f.y += f.vy * dt
            f.vy -= GRAVITY * dt
            if (f.y <= groundY) {
                f.y = groundY
                val wasAirborne = prevY > groundY + 0.06f || prevVy < -2.0f || f.state == FighterCombatState.JUMP || f.isAerialAttack
                f.vy = 0f
                if (wasAirborne && (f.state == FighterCombatState.JUMP || f.isAerialAttack)) {
                    f.landingTimer = 0.24f
                    f.state = FighterCombatState.LANDING
                    f.attackKind = AttackKind.NONE
                    f.isAerialAttack = false
                } else if (f.state == FighterCombatState.JUMP) {
                    f.state = FighterCombatState.IDLE
                }
            }
        } else {
            f.y = groundY
        }
        if (f.state == FighterCombatState.KO) {
            f.vx *= 0.82f
            f.vz *= 0.82f
        }
    }

    private fun refreshAnimState(f: FighterSim) {
        val groundY = ArenaWorld.sampleGroundHeight(f.x, f.z)
        val airborne = f.y > groundY + 0.12f
        val horizSpeed = hypot(f.vx, f.vz)
        f.animState = when (f.state) {
            FighterCombatState.KO -> AnimState.DEFEAT
            FighterCombatState.VICTORY -> AnimState.VICTORY
            FighterCombatState.RECOVERY -> AnimState.RECOVERY
            FighterCombatState.HITSTUN -> AnimState.HIT_REACTION
            FighterCombatState.DODGE -> AnimState.DODGE
            FighterCombatState.SPECIAL, FighterCombatState.ULTIMATE -> AnimState.SPECIAL_ATTACK
            FighterCombatState.ATTACK -> when {
                f.attackKind == AttackKind.CHARGED && f.chargeProgress >= 0.65f -> AnimState.SPECIAL_ATTACK
                else -> AnimState.ATTACK
            }
            FighterCombatState.BLOCK -> if (f.isChargingAttack) AnimState.ATTACK else AnimState.DEFEND
            FighterCombatState.LANDING -> AnimState.LAND
            FighterCombatState.JUMP -> if (f.vy < -0.9f && airborne) AnimState.FALL else AnimState.JUMP
            FighterCombatState.MOVE -> when {
                f.isBlocking -> AnimState.DEFEND
                airborne && f.vy < -0.9f -> AnimState.FALL
                airborne -> AnimState.JUMP
                f.isSprinting -> AnimState.SPRINT
                f.isRunning || horizSpeed > f.profile.walkSpeed * 1.15f -> AnimState.RUN
                else -> AnimState.WALK
            }
            FighterCombatState.IDLE -> when {
                airborne && f.vy < -0.9f -> AnimState.FALL
                airborne -> AnimState.JUMP
                f.shieldTimer > 0f && f.isBlocking -> AnimState.DEFEND
                horizSpeed > 0.35f -> AnimState.WALK
                else -> AnimState.IDLE
            }
        }
    }

    private fun updateHurtTilt(f: FighterSim, dt: Float) {
        val targetTilt = when {
            f.state == FighterCombatState.KO -> -f.facing * 82f
            f.state == FighterCombatState.HITSTUN -> -f.facing * 22f
            f.state == FighterCombatState.RECOVERY -> -f.facing * 8f
            f.state == FighterCombatState.DODGE -> if (f.vx >= 0f) -18f else 18f
            f.isChargingAttack -> -f.facing * (10f * f.chargeProgress)
            f.isAerialAttack -> f.facing * 18f
            f.state == FighterCombatState.ATTACK -> f.facing * if (f.comboStep == 3) 14f else 9f
            f.state == FighterCombatState.SPECIAL -> f.facing * 16f
            f.state == FighterCombatState.ULTIMATE -> f.facing * 6f
            f.animState == AnimState.SPRINT -> f.facing * 9f
            else -> 0f
        }
        f.hurtTiltDeg += (targetTilt - f.hurtTiltDeg) * (dt * 12f).coerceIn(0f, 1f)
    }

    private fun resolveBodySeparation() {
        val dx = p2.x - p1.x
        val dz = p2.z - p1.z
        val dist = sqrt(dx * dx + dz * dz)
        if (dist < MIN_BODY_SEP && abs(p1.y - p2.y) < 1.5f) {
            val needed = MIN_BODY_SEP - dist
            val half = needed * 0.5f
            val nx = if (dist > 1e-4f) dx / dist else 1f
            val nz = if (dist > 1e-4f) dz / dist else 0f
            val (n1x, n1z) = ArenaWorld.resolvePosition(p1.x - nx * half, p1.z - nz * half, p1.x, p1.z)
            val (n2x, n2z) = ArenaWorld.resolvePosition(p2.x + nx * half, p2.z + nz * half, p2.x, p2.z)
            p1.x = n1x
            p1.z = n1z
            p2.x = n2x
            p2.z = n2z
        }
    }

    private fun resolveHitSpec(attacker: FighterSim): HitSpec? {
        val p = attacker.profile
        return when (attacker.state) {
            FighterCombatState.ATTACK -> when (attacker.attackKind) {
                AttackKind.COMBO_2 -> HitSpec(0.08f, 0.28f, p.attackReach + 0.15f, p.combo2Damage, 4.4f, 0.30f, 15f, HitImpactType.NORMAL)
                AttackKind.COMBO_3 -> HitSpec(0.12f, 0.36f, p.attackReach + 0.32f, p.combo3Damage, 6.4f, 0.42f, 18f, HitImpactType.KICK)
                AttackKind.KICK -> HitSpec(0.12f, 0.34f, p.attackReach + 0.25f, p.kickDamage, 5.6f, 0.38f, 18f, HitImpactType.KICK)
                AttackKind.CHARGED -> {
                    val mult = 0.78f + 0.42f * attacker.chargeProgress.coerceIn(0f, 1f)
                    HitSpec(0.14f, 0.38f, p.attackReach + 0.65f, (p.chargedDamage * mult).toInt(), 7.8f, 0.50f, 14f, HitImpactType.CHARGED)
                }
                AttackKind.AERIAL -> HitSpec(0.08f, 0.36f, p.attackReach + 0.45f, p.aerialDamage, 5.2f, 0.36f, 16f, HitImpactType.AERIAL)
                else -> {
                    if (attacker.isKick) {
                        HitSpec(0.12f, 0.34f, p.attackReach + 0.25f, p.kickDamage, 5.6f, 0.38f, 18f, HitImpactType.KICK)
                    } else {
                        HitSpec(0.08f, 0.28f, p.attackReach, p.jabDamage, 3.8f, 0.28f, 16f, HitImpactType.NORMAL)
                    }
                }
            }
            FighterCombatState.SPECIAL -> HitSpec(0.12f, 0.44f, p.specialReach, p.specialDamage, 6.8f, 0.46f, 8f, HitImpactType.SPECIAL)
            FighterCombatState.ULTIMATE -> HitSpec(0.20f, 0.65f, p.ultimateReach, p.ultimateDamage, 9.2f, 0.65f, 0f, HitImpactType.ULTIMATE)
            else -> null
        }
    }

    private fun checkHit(attacker: FighterSim, defender: FighterSim, defenderIsPlayer1: Boolean) {
        if (attacker.hitApplied || defender.state == FighterCombatState.KO) return
        val spec = resolveHitSpec(attacker) ?: return

        if (attacker.stateTimer < spec.startWin || attacker.stateTimer > spec.endWin) return

        val dx = defender.x - attacker.x
        val dz = defender.z - attacker.z
        val dist = sqrt(dx * dx + dz * dz)
        val dy = abs(defender.y - attacker.y)
        val fwdX = sin(Math.toRadians(attacker.yawDeg.toDouble())).toFloat()
        val fwdZ = cos(Math.toRadians(attacker.yawDeg.toDouble())).toFloat()
        val dot = if (dist > 1e-3f) (dx * fwdX + dz * fwdZ) / dist else 1f
        val inFront = dot >= -0.25f
        if (dist <= spec.reach && dy <= 2.3f && inFront) {
            if (defender.invulnTimer > 0f && spec.type != HitImpactType.ULTIMATE) {
                attacker.hitApplied = true
                lastHitEvent = HitEvent(
                    id = nextHitId++,
                    damage = 0,
                    type = HitImpactType.DODGED,
                    defenderIsPlayer1 = defenderIsPlayer1,
                    comboCount = 0,
                    worldX = defender.x,
                    worldY = defender.y + 1.1f,
                    attackKind = attacker.attackKind,
                )
                return
            }
            attacker.hitApplied = true

            val shieldActive = defender.shieldTimer > 0f && spec.type != HitImpactType.ULTIMATE
            val guardBreak = spec.type == HitImpactType.CHARGED && attacker.chargeProgress >= 0.60f
            val blocked = (defender.isBlocking && !guardBreak && spec.type != HitImpactType.ULTIMATE) || shieldActive

            val finalDamage = when {
                shieldActive -> (spec.rawDmg * defender.profile.shieldChipFactor).toInt()
                blocked -> (spec.rawDmg * 0.22f).toInt().coerceAtLeast(10)
                else -> spec.rawDmg
            }
            defender.hp = max(0, defender.hp - finalDamage)

            // Reflective flame shield counters close attackers
            if (shieldActive && defender.profile.shieldReflectDamage > 0 && dist <= 2.6f && spec.type != HitImpactType.ULTIMATE) {
                attacker.hp = max(1, attacker.hp - defender.profile.shieldReflectDamage)
            }

            attacker.energy = min(attacker.maxEnergy.toFloat(), attacker.energy + spec.energyGain)
            defender.energy = min(defender.maxEnergy.toFloat(), defender.energy + if (blocked) 10f else 12f)

            val kbScale = when {
                shieldActive && defender.profile.shieldChipFactor == 0f -> 0.0f // Soren Royal Bastion knockback immunity
                shieldActive -> 0.25f
                blocked -> 0.45f
                else -> 1.0f
            }
            val kbMag = spec.knockback * kbScale
            val kbX = if (dist > 1e-3f) dx / dist else fwdX
            val kbZ = if (dist > 1e-3f) dz / dist else fwdZ
            if (kbMag > 0f) {
                defender.vx = kbX * kbMag
                defender.vz = kbZ * kbMag
            }

            if (!blocked) {
                defender.hitstunTimer = spec.hitstun
                defender.state = FighterCombatState.HITSTUN
                defender.isChargingAttack = false
                defender.chargeProgress = 0f
                defender.isKnockback = (
                    spec.type == HitImpactType.KICK ||
                        spec.type == HitImpactType.CHARGED ||
                        spec.type == HitImpactType.AERIAL ||
                        spec.type == HitImpactType.SPECIAL ||
                        spec.type == HitImpactType.ULTIMATE
                    )
                if (spec.type == HitImpactType.SPECIAL || spec.type == HitImpactType.ULTIMATE || spec.type == HitImpactType.CHARGED) {
                    defender.vy = 3.2f
                }
                attacker.comboCount += 1
                attacker.comboResetTimer = 2.4f
                attacker.maxCombo = max(attacker.maxCombo, attacker.comboCount)
            }

            hitstopTimer = when {
                defender.hp <= 0 -> 0.14f
                spec.type == HitImpactType.ULTIMATE -> 0.10f
                spec.type == HitImpactType.SPECIAL || spec.type == HitImpactType.CHARGED -> 0.07f
                blocked -> 0.03f
                else -> 0.045f
            }
            screenShake = max(
                screenShake,
                when {
                    defender.hp <= 0 -> 0.65f
                    spec.type == HitImpactType.ULTIMATE -> 0.55f
                    spec.type == HitImpactType.SPECIAL || spec.type == HitImpactType.CHARGED -> 0.34f
                    blocked -> 0.10f
                    else -> 0.18f
                },
            )

            lastHitEvent = HitEvent(
                id = nextHitId++,
                damage = finalDamage,
                type = when {
                    defender.hp <= 0 -> HitImpactType.KO
                    shieldActive -> HitImpactType.SHIELD_BLOCK
                    blocked -> HitImpactType.BLOCKED
                    else -> spec.type
                },
                defenderIsPlayer1 = defenderIsPlayer1,
                comboCount = attacker.comboCount,
                worldX = (attacker.x + defender.x) * 0.5f,
                worldY = defender.y + 1.15f,
                attackKind = attacker.attackKind,
            )
        }
    }

    /**
     * Map-aware obstacle avoidance steering vector: casts short lookahead feelers
     * against ArenaWorld walkable bounds, pillars, statues, and shrines.
     */
    private fun steerAroundObstacles(x: Float, z: Float, goalDirX: Float, goalDirZ: Float): Pair<Float, Float> {
        val baseAngle = atan2(goalDirX.toDouble(), goalDirZ.toDouble())
        val offsets = doubleArrayOf(0.0, 0.55 * aiCircleDir, -0.55 * aiCircleDir, 1.05 * aiCircleDir, -1.05 * aiCircleDir, 1.55 * aiCircleDir, -1.55 * aiCircleDir)
        val probeDists = floatArrayOf(1.1f, 2.0f)
        for (offset in offsets) {
            val ang = baseAngle + offset
            val sx = sin(ang).toFloat()
            val sz = cos(ang).toFloat()
            var clear = true
            for (d in probeDists) {
                val tx = x + sx * d
                val tz = z + sz * d
                val (rx, rz) = ArenaWorld.resolvePosition(tx, tz, x, z)
                if (!ArenaWorld.isWalkable(tx, tz, margin = 0.25f) || hypot(rx - tx, rz - tz) > 0.35f) {
                    clear = false
                    break
                }
            }
            if (clear) return sx to sz
        }
        return goalDirX to goalDirZ
    }

    private fun computeOpponentCommand(dt: Float, mode: OpponentMode): CombatCommand {
        if (mode == OpponentMode.DUMMY) {
            aiState = AIState.IDLE_WATCH
            return CombatCommand()
        }

        if (p2.hitstunTimer > 0f || p2.state == FighterCombatState.RECOVERY) {
            aiState = AIState.RECOVER
            aiBlocking = false
            return CombatCommand()
        }

        val dx = p1.x - p2.x
        val dz = p1.z - p2.z
        val dist = sqrt(dx * dx + dz * dz)
        val dirX = if (dist > 1e-3f) dx / dist else -1f
        val dirZ = if (dist > 1e-3f) dz / dist else 0f
        aiDecisionTimer -= dt

        var atk = false
        var kick = false
        var spc = false
        var ult = false
        var jmp = false
        var dodge = false
        var shield = false
        var sprint = false

        val playerThreatening = (p1.state == FighterCombatState.ATTACK || p1.state == FighterCombatState.SPECIAL || p1.isChargingAttack) && dist < 3.1f

        if (aiDecisionTimer <= 0f) {
            val hash = ((elapsedSec * 100f).toInt() * 31 + p2.hp + p1.hp) and 0xFF
            aiDecisionTimer = 0.18f + (hash % 24) / 100f
            if (hash % 13 == 0) aiCircleDir = -aiCircleDir

            // React defensively to incoming attacks / charged attacks
            if (playerThreatening) {
                aiBlocking = false
                if (p2.shieldCooldown <= 0f && hash % 5 == 0) {
                    aiState = AIState.GUARD_SHIELD
                    shield = true
                } else if (p1.isChargingAttack || hash % 4 == 0) {
                    if (p2.dodgeCooldown <= 0f) {
                        aiState = AIState.EVADE
                        dodge = true
                        aiCurrentMoveX = -dz * aiCircleDir / dist.coerceAtLeast(1f)
                        aiCurrentMoveZ = dx * aiCircleDir / dist.coerceAtLeast(1f)
                    } else {
                        aiState = AIState.GUARD_SHIELD
                        aiBlocking = true
                    }
                } else {
                    aiState = AIState.GUARD_SHIELD
                    aiBlocking = true
                }
            } else {
                aiBlocking = false
                when {
                    dist > 3.6f -> {
                        val (sx, sz) = steerAroundObstacles(p2.x, p2.z, dirX, dirZ)
                        val deviated = abs(sx * dirX + sz * dirZ) < 0.92f
                        aiState = if (deviated) AIState.NAVIGATE_OBSTACLE else AIState.APPROACH
                        aiCurrentMoveX = sx
                        aiCurrentMoveZ = sz
                        sprint = dist > 5.0f
                        // Jump onto stairs/platforms or mix aerial entry
                        if (abs(p1.y - p2.y) > 0.45f && hash % 7 == 0) jmp = true
                    }
                    dist > 2.05f -> {
                        aiState = AIState.SPACE_CONTROL
                        val (sx, sz) = steerAroundObstacles(p2.x, p2.z, dirX, dirZ)
                        val strafeX = -dirZ * aiCircleDir * 0.45f
                        val strafeZ = dirX * aiCircleDir * 0.45f
                        val mixX = sx * 0.72f + strafeX
                        val mixZ = sz * 0.72f + strafeZ
                        val len = hypot(mixX, mixZ).coerceAtLeast(1e-3f)
                        aiCurrentMoveX = (mixX / len) * 0.85f
                        aiCurrentMoveZ = (mixZ / len) * 0.85f
                        if (p2.energy >= ULTIMATE_COST && hash % 3 == 0) {
                            ult = true
                        } else if (p2.energy >= p2.profile.specialCost && p2.specialCooldown <= 0f && hash % 4 == 0) {
                            spc = true
                        } else if (hash % 9 == 0) {
                            jmp = true
                        }
                    }
                    else -> {
                        aiState = AIState.COMBO_OFFENSE
                        aiCurrentMoveX = 0f
                        aiCurrentMoveZ = 0f
                        when {
                            p2.energy >= ULTIMATE_COST -> ult = true
                            p2.energy >= p2.profile.specialCost && p2.specialCooldown <= 0f && hash % 6 == 0 -> spc = true
                            p2.state == FighterCombatState.JUMP -> atk = true // Aerial dive slash
                            p2.comboStep in 1..2 && p2.state == FighterCombatState.ATTACK -> atk = true // Link 3-hit combo
                            hash % 3 == 0 -> kick = true
                            else -> atk = true
                        }
                    }
                }
            }
        } else if (p2.state == FighterCombatState.ATTACK && p2.comboStep in 1..2 && p2.stateTimer >= p2.stateDuration * 0.55f && dist <= 2.1f) {
            // Fluidly advance AI combo chain without waiting for next full tick
            atk = true
        }

        return CombatCommand(
            moveX = if (aiBlocking) 0f else aiCurrentMoveX,
            moveZ = if (aiBlocking) 0f else aiCurrentMoveZ,
            isBlocking = aiBlocking,
            isSprinting = sprint,
            triggerJump = jmp,
            triggerDodge = dodge,
            triggerShield = shield,
            triggerAttack = atk,
            triggerKick = kick,
            triggerSpecial = spc,
            triggerUltimate = ult,
        )
    }

    fun snapshot(): CombatHudSnapshot {
        val statusLabel = when {
            matchPhase == MatchPhase.VICTORY -> "K.O. · VICTORY"
            matchPhase == MatchPhase.DEFEAT -> "K.O. · DEFEAT"
            matchPhase == MatchPhase.DRAW -> "DRAW"
            ultimateCamTimer > 0f -> p1.profile.ultimateName
            p1.shieldTimer > 0f -> p1.profile.shieldName
            p1.isChargingAttack -> "CHARGING ${((p1.chargeProgress * 100f).toInt())}%"
            p1.animState == AnimState.SPECIAL_ATTACK -> p1.profile.specialName
            p1.animState == AnimState.DODGE -> "EVADE"
            p1.animState == AnimState.ATTACK -> when (p1.attackKind) {
                AttackKind.AERIAL -> "AERIAL SLASH"
                AttackKind.COMBO_3 -> "COMBO FINISHER"
                AttackKind.COMBO_2 -> "COMBO II"
                AttackKind.KICK -> "HEAVY KICK"
                else -> "STRIKE"
            }
            p1.animState == AnimState.HIT_REACTION -> "HIT!"
            p1.animState == AnimState.RECOVERY -> "RECOVER"
            p1.animState == AnimState.DEFEND -> "GUARD"
            p1.animState == AnimState.JUMP -> "AIRBORNE"
            p1.animState == AnimState.FALL -> "FALLING"
            p1.animState == AnimState.LAND -> "LANDED"
            p1.animState == AnimState.SPRINT -> "SPRINT"
            p1.animState == AnimState.RUN -> "RUNNING"
            p1.animState == AnimState.WALK -> "WALKING"
            else -> "READY"
        }
        val dx = p2.x - p1.x
        val dz = p2.z - p1.z
        return CombatHudSnapshot(
            p1Hp = p1.hp,
            p1MaxHp = p1.maxHp,
            p1Energy = p1.energy.toInt(),
            p2Hp = p2.hp,
            p2MaxHp = p2.maxHp,
            p2Energy = p2.energy.toInt(),
            p1Combo = p1.comboCount,
            p1MaxCombo = p1.maxCombo,
            p1ComboStep = p1.comboStep,
            p1DodgeReady = p1.dodgeCooldown <= 0f,
            p1ShieldCooldownSec = p1.shieldCooldown,
            p1ShieldActive = p1.shieldTimer > 0f,
            p2ShieldActive = p2.shieldTimer > 0f,
            p1SpecialCooldownSec = p1.specialCooldown,
            p1ChargeProgress = p1.chargeProgress,
            p2ChargeProgress = p2.chargeProgress,
            p1AnimState = p1.animState,
            p2AnimState = p2.animState,
            p1AttackKind = p1.attackKind,
            p2AttackKind = p2.attackKind,
            p1Element = GameCatalog.fighterById(p1.fighterId).element,
            p2Element = GameCatalog.fighterById(p2.fighterId).element,
            p1SpecialName = p1.profile.specialName,
            p1ShieldName = p1.profile.shieldName,
            p1SpecialCost = p1.profile.specialCost.toInt(),
            roundTimeSec = roundTimerSec.toInt(),
            elapsedTimeSec = elapsedSec,
            matchPhase = matchPhase,
            activeActionLabel = statusLabel,
            activeZoneLabel = ArenaWorld.zoneAt(p1.x, p1.z).label,
            fighterSeparation = sqrt(dx * dx + dz * dz),
            p1X = p1.x,
            p1Y = p1.y,
            p1Z = p1.z,
            p2X = p2.x,
            p2Y = p2.y,
            p2Z = p2.z,
            lastHitEvent = lastHitEvent,
        )
    }

    private data class HitSpec(
        val startWin: Float,
        val endWin: Float,
        val reach: Float,
        val rawDmg: Int,
        val knockback: Float,
        val hitstun: Float,
        val energyGain: Float,
        val type: HitImpactType,
    )
}
