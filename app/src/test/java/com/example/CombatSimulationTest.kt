package com.example

import com.example.game.AIState
import com.example.game.AnimState
import com.example.game.AttackKind
import com.example.game.CombatCommand
import com.example.game.CombatSimulation
import com.example.game.FighterCombatState
import com.example.game.HitImpactType
import com.example.game.MatchPhase
import com.example.game.OpponentMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CombatSimulationTest {

    private fun advance(
        sim: CombatSimulation,
        seconds: Float,
        cmd: CombatCommand = CombatCommand(),
        mode: OpponentMode = OpponentMode.DUMMY,
    ) {
        val dt = 1f / 60f
        val steps = (seconds / dt).toInt().coerceAtLeast(1)
        repeat(steps) {
            sim.step(dt, cmd, mode)
        }
    }

    @Test
    fun `movement crosses bridges, respects walkable boundaries, and prevents fighter overlap`() {
        val sim = CombatSimulation()
        // Walk west across Crimson Arched Bridge onto Sakura Terrace
        advance(sim, 3.2f, CombatCommand(moveX = -1f))
        assertTrue(
            "P1 should cross west bridge onto Sakura Terrace, got x=${sim.p1.x}",
            sim.p1.x < -10.8f,
        )
        assertTrue(
            "P1 must stay strictly inside walkable map boundaries",
            com.example.game.ArenaWorld.isWalkable(sim.p1.x, sim.p1.z),
        )
        assertEquals(
            "P1 should be grounded at West Sakura Terrace elevation",
            0.28f,
            sim.p1.y,
            0.05f,
        )

        // Reset and walk right into dummy
        sim.reset()
        advance(sim, 2.5f, CombatCommand(moveX = 1f))
        val dx = sim.p2.x - sim.p1.x
        val dz = sim.p2.z - sim.p1.z
        val sep = kotlin.math.sqrt(dx * dx + dz * dz)
        assertTrue(
            "Fighters must maintain minimum body separation, got $sep",
            sep >= CombatSimulation.MIN_BODY_SEP - 0.05f,
        )
    }

    @Test
    fun `north grand stairs elevate fighter smoothly onto upper sky sanctuary`() {
        val sim = CombatSimulation()
        sim.p1.x = 0.0f
        sim.p1.z = -5.5f
        sim.p2.x = 5.0f
        sim.p2.z = 5.0f

        advance(sim, 1.5f, CombatCommand(moveZ = -1f))
        assertTrue("P1 should climb onto North Sanctuary, got z=${sim.p1.z}", sim.p1.z < -10.8f)
        assertEquals(
            "P1 should be grounded on upper sky sanctuary at y=1.35",
            1.35f,
            sim.p1.y,
            0.05f,
        )
        assertEquals(
            com.example.game.ArenaWorld.Zone.NORTH_SANCTUARY,
            com.example.game.ArenaWorld.zoneAt(sim.p1.x, sim.p1.z),
        )
    }

    @Test
    fun `arena world blocks walking through pagoda, guardian statues, and off bridges`() {
        // Attempt to walk directly into North Pagoda footprint
        val (px, pz) = com.example.game.ArenaWorld.resolvePosition(0.0f, -15.5f, 0.0f, -13.0f)
        assertTrue("Fighter must be pushed outside North Pagoda veranda, got z=$pz", pz >= -14.3f)

        // Attempt to walk off side edge of West Crimson Bridge into river
        val (_, bz) = com.example.game.ArenaWorld.resolvePosition(-8.8f, 3.0f, -8.8f, 0.0f)
        assertTrue("Bridge railings must hold fighter inside bridge width, got z=$bz", kotlin.math.abs(bz) <= 1.55f)

        // Bridge crest height must be higher than plaza (0.0) and terrace (0.28)
        val crestY = com.example.game.ArenaWorld.sampleGroundHeight(-8.8f, 0.0f)
        assertTrue("Bridge arch crest should rise above plaza and terrace, got $crestY", crestY > 0.50f)
    }

    @Test
    fun `normal attack deals damage, builds energy and increments combo`() {
        val sim = CombatSimulation()
        sim.p1.x = 0.8f
        sim.p2.x = 2.0f
        val initialHp = sim.p2.hp
        val initialEnergy = sim.p1.energy

        sim.step(1f / 60f, CombatCommand(triggerAttack = true), OpponentMode.DUMMY)
        advance(sim, 0.35f, CombatCommand(), OpponentMode.DUMMY)

        assertTrue("Attack should reduce opponent HP", sim.p2.hp < initialHp)
        assertTrue("Attack should build attacker energy", sim.p1.energy > initialEnergy)
        assertEquals(1, sim.p1.comboCount)
        assertEquals(HitImpactType.NORMAL, sim.lastHitEvent?.type)
    }

    @Test
    fun `blocking reduces incoming damage to chip damage`() {
        val sim = CombatSimulation()
        sim.p1.x = 0.8f
        sim.p2.x = 2.0f
        sim.p1.isBlocking = true
        sim.p2.state = FighterCombatState.ATTACK
        sim.p2.stateTimer = 0.12f
        sim.p2.stateDuration = 0.44f
        sim.p2.facing = -1f

        val startHp = sim.p1.hp
        sim.step(1f / 60f, CombatCommand(isBlocking = true), OpponentMode.DUMMY)
        val dmgTaken = startHp - sim.p1.hp
        assertTrue("Expected chip damage > 0 and < 40, got $dmgTaken", dmgTaken in 10..39)
        assertEquals(HitImpactType.BLOCKED, sim.lastHitEvent?.type)
    }

    @Test
    fun `dodge grants invulnerability and starts cooldown`() {
        val sim = CombatSimulation()
        sim.p1.x = 0.8f
        sim.p2.x = 2.0f

        sim.step(1f / 60f, CombatCommand(triggerDodge = true, moveX = -1f), OpponentMode.DUMMY)
        assertEquals(FighterCombatState.DODGE, sim.p1.state)
        assertTrue("Dodge must grant i-frames", sim.p1.invulnTimer > 0f)
        assertTrue("Dodge must trigger cooldown", sim.p1.dodgeCooldown > 0f)

        // Incoming normal attack during i-frames should register DODGED with 0 damage
        val hpBefore = sim.p1.hp
        sim.p2.state = FighterCombatState.ATTACK
        sim.p2.stateTimer = 0.14f
        sim.p2.stateDuration = 0.44f
        sim.p2.facing = -1f
        sim.p2.hitApplied = false
        sim.step(1f / 60f, CombatCommand(), OpponentMode.DUMMY)

        assertEquals(hpBefore, sim.p1.hp)
        assertEquals(HitImpactType.DODGED, sim.lastHitEvent?.type)
    }

    @Test
    fun `special requires character specialCost energy and ultimate breaks guard`() {
        val sim = CombatSimulation("kairo", "ryujin")
        sim.p1.energy = 10f
        sim.step(1f / 60f, CombatCommand(triggerSpecial = true), OpponentMode.DUMMY)
        assertEquals("Special must not trigger below energy threshold", FighterCombatState.IDLE, sim.p1.state)

        // Grant full energy for Ultimate vs blocking dummy
        sim.p1.x = 0.5f
        sim.p2.x = 2.0f
        sim.p1.energy = 100f
        sim.p2.isBlocking = true
        sim.step(1f / 60f, CombatCommand(triggerUltimate = true), OpponentMode.DUMMY)
        assertEquals(FighterCombatState.ULTIMATE, sim.p1.state)
        assertEquals(0f, sim.p1.energy, 0.001f)

        advance(sim, 0.45f, CombatCommand(), OpponentMode.DUMMY)
        assertNotNull(sim.lastHitEvent)
        assertEquals(HitImpactType.ULTIMATE, sim.lastHitEvent?.type)
        assertTrue("Ultimate must deal heavy damage through block", sim.p2.hp <= 670)
    }

    @Test
    fun `ko transitions to victory and rematch reset restores full state`() {
        val sim = CombatSimulation()
        sim.p1.x = 0.8f
        sim.p2.x = 2.0f
        sim.p2.hp = 50

        sim.step(1f / 60f, CombatCommand(triggerAttack = true), OpponentMode.DUMMY)
        advance(sim, 0.40f, CombatCommand(), OpponentMode.DUMMY)

        assertEquals(MatchPhase.VICTORY, sim.matchPhase)
        assertEquals(FighterCombatState.KO, sim.p2.state)
        assertEquals(FighterCombatState.VICTORY, sim.p1.state)
        assertEquals(AnimState.DEFEAT, sim.p2.animState)
        assertEquals(AnimState.VICTORY, sim.p1.animState)

        sim.reset()
        assertEquals(MatchPhase.FIGHTING, sim.matchPhase)
        assertEquals(sim.p1.maxHp, sim.p1.hp)
        assertEquals(sim.p2.maxHp, sim.p2.hp)
        assertEquals(FighterCombatState.IDLE, sim.p1.state)
        assertEquals(FighterCombatState.IDLE, sim.p2.state)
        assertEquals(AnimState.IDLE, sim.p1.animState)
    }

    @Test
    fun `kick deals heavier damage with knockback and transitions defender to recovery`() {
        val sim = CombatSimulation()
        sim.p1.x = 0.6f
        sim.p2.x = 2.1f
        val startHp = sim.p2.hp

        sim.step(1f / 60f, CombatCommand(triggerKick = true), OpponentMode.DUMMY)
        assertTrue("Kick sub-state should be active", sim.p1.isKick)
        assertEquals(AttackKind.KICK, sim.p1.attackKind)

        var sawHitReact = false
        var sawRecovery = false
        repeat(60) {
            sim.step(1f / 60f, CombatCommand(), OpponentMode.DUMMY)
            if (sim.p2.animState == AnimState.HIT_REACTION) sawHitReact = true
            if (sim.p2.animState == AnimState.RECOVERY) sawRecovery = true
        }

        val dmg = startHp - sim.p2.hp
        assertTrue("Kick should deal heavy damage (>= 110), got $dmg", dmg >= 110)
        assertEquals(HitImpactType.KICK, sim.lastHitEvent?.type)
        assertTrue("Defender must show HIT_REACTION", sawHitReact)
        assertTrue("Knockback must transition defender into RECOVERY", sawRecovery)
    }

    @Test
    fun `movement smoothly accelerates through walk, run, sprint and decelerates to idle`() {
        val sim = CombatSimulation()
        sim.p1.x = -4.0f
        sim.p2.x = 6.0f

        // Smooth acceleration (does not jump instantaneously to full sprint speed on frame 1)
        sim.step(1f / 60f, CombatCommand(moveX = 1f), OpponentMode.DUMMY)
        val firstFrameSpeed = kotlin.math.hypot(sim.p1.vx, sim.p1.vz)
        assertTrue("Initial speed should accelerate gradually, got $firstFrameSpeed", firstFrameSpeed < 1.5f)

        // Sustained high stick enters RUN then SPRINT
        advance(sim, 0.12f, CombatCommand(moveX = 1f), OpponentMode.DUMMY)
        assertEquals(AnimState.RUN, sim.p1.animState)

        advance(sim, 0.30f, CombatCommand(moveX = 1f), OpponentMode.DUMMY)
        assertEquals(AnimState.SPRINT, sim.p1.animState)

        // Release stick -> smooth deceleration rather than instant zero snap, settling cleanly to IDLE
        sim.step(1f / 60f, CombatCommand(), OpponentMode.DUMMY)
        assertTrue("Deceleration should carry momentum briefly after release", kotlin.math.hypot(sim.p1.vx, sim.p1.vz) > 1.0f)

        advance(sim, 0.45f, CombatCommand(), OpponentMode.DUMMY)
        assertEquals(AnimState.IDLE, sim.p1.animState)
        assertEquals(0f, sim.p1.vx, 0.05f)
    }

    @Test
    fun `jump cycles cleanly through JUMP, FALL, LAND, and IDLE anim states`() {
        val sim = CombatSimulation()
        sim.step(1f / 60f, CombatCommand(triggerJump = true), OpponentMode.DUMMY)
        assertEquals(AnimState.JUMP, sim.p1.animState)

        var sawFall = false
        var sawLand = false
        repeat(120) {
            sim.step(1f / 60f, CombatCommand(), OpponentMode.DUMMY)
            if (sim.p1.animState == AnimState.FALL) sawFall = true
            if (sim.p1.animState == AnimState.LAND) sawLand = true
        }
        assertTrue("Downward airborne arc must enter FALL animState", sawFall)
        assertTrue("Touchdown must enter LAND animState", sawLand)
        assertEquals(AnimState.IDLE, sim.p1.animState)
    }

    @Test
    fun `three-hit combo chains COMBO_1 to COMBO_2 to COMBO_3`() {
        val sim = CombatSimulation("kairo", "ryujin")
        sim.p1.x = 0.8f
        sim.p2.x = 2.0f

        // Hit 1
        sim.step(1f / 60f, CombatCommand(triggerAttack = true), OpponentMode.DUMMY)
        assertEquals(AttackKind.COMBO_1, sim.p1.attackKind)
        advance(sim, 0.28f, CombatCommand(), OpponentMode.DUMMY)

        // Hit 2 queued during combo cancel / follow-up window
        sim.step(1f / 60f, CombatCommand(triggerAttack = true), OpponentMode.DUMMY)
        assertEquals(AttackKind.COMBO_2, sim.p1.attackKind)
        advance(sim, 0.30f, CombatCommand(), OpponentMode.DUMMY)

        // Hit 3 finisher queued during combo cancel / follow-up window
        sim.step(1f / 60f, CombatCommand(triggerAttack = true), OpponentMode.DUMMY)
        assertEquals(AttackKind.COMBO_3, sim.p1.attackKind)
        advance(sim, 0.42f, CombatCommand(), OpponentMode.DUMMY)

        assertTrue("Full 3-hit combo should land multiple hits", sim.p1.comboCount >= 3)
        assertTrue("Combo 3 should inflict strong total damage", sim.p2.hp <= 750)
    }

    @Test
    fun `charged energy attack builds charge and releases guard-breaking burst`() {
        val sim = CombatSimulation()
        sim.p1.x = 0.8f
        sim.p2.x = 2.0f

        // Hold attack to charge for 0.6s
        advance(sim, 0.60f, CombatCommand(isChargingAttack = true), OpponentMode.DUMMY)
        assertTrue("Charge progress should build above 0.5", sim.p1.chargeProgress > 0.5f)
        assertEquals(AnimState.ATTACK, sim.p1.animState)

        // Release vs blocking dummy
        val hpBefore = sim.p2.hp
        sim.step(1f / 60f, CombatCommand(isBlocking = false, triggerChargedAttack = true), OpponentMode.DUMMY)
        assertEquals(AttackKind.CHARGED, sim.p1.attackKind)

        advance(sim, 0.35f, CombatCommand(isBlocking = true), OpponentMode.DUMMY)
        assertEquals(HitImpactType.CHARGED, sim.lastHitEvent?.type)
        assertTrue("Charged attack must deal heavy damage (>= 130)", hpBefore - sim.p2.hp >= 130)
    }

    @Test
    fun `aerial attack mid-air performs AERIAL plunge strike`() {
        val sim = CombatSimulation()
        sim.p1.x = 0.6f
        sim.p2.x = 1.9f

        sim.step(1f / 60f, CombatCommand(triggerJump = true), OpponentMode.DUMMY)
        advance(sim, 0.16f, CombatCommand(), OpponentMode.DUMMY)

        val hpBefore = sim.p2.hp
        sim.step(1f / 60f, CombatCommand(triggerAttack = true), OpponentMode.DUMMY)
        assertEquals(AttackKind.AERIAL, sim.p1.attackKind)

        advance(sim, 0.45f, CombatCommand(), OpponentMode.DUMMY)
        assertTrue("Aerial strike should hit grounded opponent", sim.p2.hp < hpBefore)
        assertEquals(HitImpactType.AERIAL, sim.lastHitEvent?.type)
    }

    @Test
    fun `defensive energy shield kits differ across kairo, ryujin, and soren`() {
        // Kairo's Ember Aegis reflects chip damage back onto attacker
        val kairoSim = CombatSimulation("kairo", "ryujin")
        kairoSim.p1.x = 0.8f
        kairoSim.p2.x = 2.0f
        kairoSim.step(1f / 60f, CombatCommand(triggerShield = true), OpponentMode.DUMMY)
        assertTrue(kairoSim.p1.shieldTimer > 0f)
        assertTrue(kairoSim.p1.shieldCooldown > 0f)

        val p2HpBefore = kairoSim.p2.hp
        kairoSim.p2.state = FighterCombatState.ATTACK
        kairoSim.p2.attackKind = AttackKind.COMBO_1
        kairoSim.p2.stateTimer = 0.12f
        kairoSim.p2.stateDuration = 0.40f
        kairoSim.p2.facing = -1f
        kairoSim.step(1f / 60f, CombatCommand(), OpponentMode.DUMMY)
        assertEquals(HitImpactType.SHIELD_BLOCK, kairoSim.lastHitEvent?.type)
        assertTrue("Kairo Ember Aegis should reflect damage to attacker", kairoSim.p2.hp < p2HpBefore)

        // Soren's Royal Bastion grants 0% chip damage
        val sorenSim = CombatSimulation("soren", "kairo")
        sorenSim.p1.x = 0.8f
        sorenSim.p2.x = 2.0f
        sorenSim.step(1f / 60f, CombatCommand(triggerShield = true), OpponentMode.DUMMY)
        val sorenHpBefore = sorenSim.p1.hp
        sorenSim.p2.state = FighterCombatState.ATTACK
        sorenSim.p2.attackKind = AttackKind.COMBO_1
        sorenSim.p2.stateTimer = 0.12f
        sorenSim.p2.stateDuration = 0.40f
        sorenSim.p2.facing = -1f
        sorenSim.step(1f / 60f, CombatCommand(), OpponentMode.DUMMY)
        assertEquals("Soren Royal Bastion must negate 100% chip damage", sorenHpBefore, sorenSim.p1.hp)
        assertEquals(HitImpactType.SHIELD_BLOCK, sorenSim.lastHitEvent?.type)

        // Ryujin has faster walk/run speeds & lower 30-cost Tempest Slash than Soren
        assertTrue(
            com.example.data.GameCatalog.fighterById("ryujin").combatProfile.runSpeed >
                com.example.data.GameCatalog.fighterById("soren").combatProfile.runSpeed,
        )
        assertEquals(30f, com.example.data.GameCatalog.fighterById("ryujin").combatProfile.specialCost, 0.01f)
    }

    @Test
    fun `state-based AI steers around pillars, pursues player, and reacts defensively`() {
        val sim = CombatSimulation("kairo", "ryujin")
        // Place Pillar 1 (at 6.2, -5.6) directly between P2 and P1 so AI must steer around it
        sim.p1.x = 8.2f
        sim.p1.z = -7.2f
        sim.p2.x = 4.2f
        sim.p2.z = -4.0f

        var sawAvoidOrApproach = false
        var sawDefense = false
        val dt = 1f / 60f
        repeat(60) {
            sim.step(dt, CombatCommand(), OpponentMode.LOCAL_AI)
            if (sim.aiState == AIState.NAVIGATE_OBSTACLE || sim.aiState == AIState.APPROACH) {
                sawAvoidOrApproach = true
            }
        }
        assertTrue("AI should enter APPROACH or NAVIGATE_OBSTACLE when closing distance", sawAvoidOrApproach)

        // Threaten AI up close -> AI should transition to GUARD_SHIELD or EVADE
        sim.p1.x = 1.0f
        sim.p1.z = 0.0f
        sim.p2.x = 2.4f
        sim.p2.z = 0.0f
        repeat(35) {
            sim.step(
                dt,
                CombatCommand(isChargingAttack = true),
                OpponentMode.LOCAL_AI,
            )
            if (sim.aiState == AIState.GUARD_SHIELD || sim.aiState == AIState.EVADE) {
                sawDefense = true
            }
        }
        assertTrue("AI must react defensively with GUARD_SHIELD or EVADE against close threats", sawDefense)
    }

    @Test
    fun `high jump clears opponent vertically without horizontal body push`() {
        val sim = CombatSimulation()
        sim.p1.x = 0.0f
        sim.p2.x = 0.1f
        sim.p1.y = 2.0f
        sim.p2.y = 0.0f
        sim.p1.vy = 2.0f

        sim.step(1f / 60f, CombatCommand(), OpponentMode.DUMMY)
        assertTrue(
            "Airborne fighter 2m above opponent should not be pushed horizontally, got p1.x=${sim.p1.x}",
            kotlin.math.abs(sim.p1.x) < 0.05f,
        )
    }
}
