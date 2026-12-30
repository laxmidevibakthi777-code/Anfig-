import { normalizeFighterId } from "./arenaWorldSim.js";

const ROUND_DURATION_SEC = 99;
const MAX_HP = 1000;
const MAX_ENERGY = 100;
const MOVE_SPEED = 5.4;
const GRAVITY = 20.0;
const JUMP_VEL = 8.4;

const TEAM_SPAWNS = [
  { slot: 1, team: 1, x: -2.8, z: -1.6, yawDeg: 90 },
  { slot: 2, team: 1, x: -2.8, z: 1.6, yawDeg: 90 },
  { slot: 3, team: 2, x: 2.8, z: -1.6, yawDeg: -90 },
  { slot: 4, team: 2, x: 2.8, z: 1.6, yawDeg: -90 },
];

function clamp(v, lo, hi) {
  return Math.max(lo, Math.min(hi, v));
}

function sampleGroundHeight(x, z) {
  if (x >= -10.8 && x <= -6.8 && Math.abs(z) <= 1.9) {
    const t = clamp((-6.8 - x) / 4.0, 0, 1);
    return 0.28 * t + Math.sin(t * Math.PI) * 0.44;
  }
  if (x < -10.8) return 0.28;
  if (x >= 6.8 && x <= 10.8 && Math.abs(z) <= 1.9) {
    const t = clamp((x - 6.8) / 4.0, 0, 1);
    return 0.28 * t + Math.sin(t * Math.PI) * 0.44;
  }
  if (x > 10.8) return 0.28;
  if (z >= -10.8 && z <= -6.8 && Math.abs(x) <= 2.9) {
    return clamp((-6.8 - z) / 4.0, 0, 1) * 1.35;
  }
  if (z < -10.8) return 1.35;
  if (z >= 6.8 && z <= 9.6 && Math.abs(x) <= 2.9) {
    return -0.32 * clamp((z - 6.8) / 2.8, 0, 1);
  }
  if (z > 9.6) return -0.32;
  return 0.0;
}

/**
 * Authoritative 2v2 (4-player, Team 1 vs Team 2) simulation with friendly-fire disabled.
 * Mirrors the snapshot contract used by Unity and existing Node WebSocket clients.
 */
export class TeamArenaMatchSim {
  constructor(playerDefs) {
    this.tick = 0;
    this.elapsedSec = 0;
    this.roundTimeSec = ROUND_DURATION_SEC;
    this.matchPhase = "FIGHTING";
    this.winnerSlot = 0;
    this.winnerTeam = 0;
    this.finishReason = null;
    this.lastHitId = 0;
    this.lastHitEvent = null;

    this.fighters = TEAM_SPAWNS.map((spawn, idx) => {
      const def = playerDefs.find((p) => p.slot === spawn.slot) || playerDefs[idx];
      return {
        slot: spawn.slot,
        team: def?.team || spawn.team,
        fighterId: normalizeFighterId(def?.fighterId || "kairo"),
        hp: MAX_HP,
        maxHp: MAX_HP,
        energy: MAX_ENERGY,
        x: spawn.x,
        y: sampleGroundHeight(spawn.x, spawn.z),
        z: spawn.z,
        vy: 0,
        yawDeg: spawn.yawDeg,
        state: "IDLE",
        animState: "IDLE",
        actionTimer: 0,
        dodgeCooldown: 0,
        specialCooldown: 0,
        comboStep: 0,
        comboCount: 0,
        maxCombo: 0,
        shieldActive: false,
        shieldCooldownSec: 0,
        isBlocking: false,
        isGrounded: true,
        isKnockback: false,
        lastActionToken: 0,
        lastJumpToken: 0,
        lastDodgeToken: 0,
        lastShieldToken: 0,
        input: { moveX: 0, moveZ: 0, isBlocking: false, action: "NONE" },
        swingHit: false,
      };
    });
  }

  sanitizeInput(slot, msg) {
    const f = this.fighters.find((x) => x.slot === slot);
    if (!f || f.hp <= 0 || this.matchPhase !== "FIGHTING") return;

    f.input.moveX = clamp(Number(msg.moveX) || 0, -1, 1);
    f.input.moveZ = clamp(Number(msg.moveZ) || 0, -1, 1);
    f.input.isBlocking = Boolean(msg.isBlocking ?? msg.block);

    const jumpTok = Number.isFinite(msg.jumpToken) ? msg.jumpToken : 0;
    if (jumpTok > f.lastJumpToken && f.isGrounded) {
      f.lastJumpToken = jumpTok;
      f.vy = JUMP_VEL;
      f.isGrounded = false;
      f.state = "JUMP";
      f.animState = "JUMP";
    }

    const dodgeTok = Number.isFinite(msg.dodgeToken) ? msg.dodgeToken : 0;
    if (dodgeTok > f.lastDodgeToken && f.dodgeCooldown <= 0) {
      f.lastDodgeToken = dodgeTok;
      f.dodgeCooldown = 0.65;
      f.actionTimer = 0.28;
      f.state = "DODGE";
      f.animState = "DODGE";
      const mag = Math.hypot(f.input.moveX, f.input.moveZ);
      const dx = mag > 0.1 ? f.input.moveX / mag : Math.sin((f.yawDeg * Math.PI) / 180);
      const dz = mag > 0.1 ? f.input.moveZ / mag : Math.cos((f.yawDeg * Math.PI) / 180);
      f.x = clamp(f.x + dx * 2.1, -15.5, 15.5);
      f.z = clamp(f.z + dz * 2.1, -17.0, 13.5);
    }

    const shieldTok = Number.isFinite(msg.shieldToken) ? msg.shieldToken : 0;
    if (shieldTok > f.lastShieldToken && f.shieldCooldownSec <= 0) {
      f.lastShieldToken = shieldTok;
      f.shieldActive = true;
      f.shieldCooldownSec = 6.0;
    }

    const actTok = Number.isFinite(msg.actionToken) ? msg.actionToken : 0;
    const action = typeof msg.action === "string" ? msg.action.toUpperCase() : "NONE";
    if (actTok > f.lastActionToken && action !== "NONE" && action !== "SHIELD") {
      f.lastActionToken = actTok;
      if (action === "SPECIAL" && f.energy >= 35 && f.specialCooldown <= 0) {
        f.energy -= 35;
        f.specialCooldown = 2.6;
        f.actionTimer = 0.55;
        f.state = "SPECIAL";
        f.animState = "SPECIAL_ATTACK";
        f.swingHit = false;
      } else if (action === "ULTIMATE" && f.energy >= 80) {
        f.energy -= 80;
        f.actionTimer = 0.72;
        f.state = "ULTIMATE";
        f.animState = "SPECIAL_ATTACK";
        f.swingHit = false;
      } else if (action === "ATTACK" || action === "KICK" || action === "CHARGED_RELEASE") {
        f.comboStep = (f.comboStep % 3) + 1;
        f.actionTimer = 0.34;
        f.state = "ATTACK";
        f.animState = "ATTACK";
        f.swingHit = false;
      }
    }
  }

  step(dtSec) {
    if (this.matchPhase !== "FIGHTING") return;
    const dt = clamp(dtSec, 0.001, 0.1);
    this.tick += 1;
    this.elapsedSec += dt;
    this.roundTimeSec = Math.max(0, ROUND_DURATION_SEC - this.elapsedSec);

    for (const f of this.fighters) {
      if (f.hp <= 0) {
        f.state = "KO";
        f.animState = "DEFEAT";
        continue;
      }

      f.energy = Math.min(MAX_ENERGY, f.energy + dt * 9.0);
      f.dodgeCooldown = Math.max(0, f.dodgeCooldown - dt);
      f.specialCooldown = Math.max(0, f.specialCooldown - dt);
      f.shieldCooldownSec = Math.max(0, f.shieldCooldownSec - dt);
      if (f.shieldCooldownSec < 3.6) f.shieldActive = false;

      if (f.actionTimer > 0) {
        f.actionTimer = Math.max(0, f.actionTimer - dt);
        if ((f.state === "ATTACK" || f.state === "SPECIAL" || f.state === "ULTIMATE") && !f.swingHit) {
          this.#resolveAttack(f);
        }
        if (f.actionTimer === 0) {
          f.state = "IDLE";
          f.animState = "IDLE";
          f.isKnockback = false;
        }
      } else if (f.input.isBlocking) {
        f.isBlocking = true;
        f.state = "BLOCK";
        f.animState = "DEFEND";
      } else {
        f.isBlocking = false;
        const mag = Math.hypot(f.input.moveX, f.input.moveZ);
        if (mag > 0.06) {
          const nx = f.input.moveX / Math.max(1, mag);
          const nz = f.input.moveZ / Math.max(1, mag);
          f.x = clamp(f.x + nx * MOVE_SPEED * dt, -15.5, 15.5);
          f.z = clamp(f.z + nz * MOVE_SPEED * dt, -17.0, 13.5);
          f.yawDeg = (Math.atan2(nx, nz) * 180) / Math.PI;
          f.state = "MOVE";
          f.animState = mag > 0.85 ? "SPRINT" : "RUN";
        } else {
          f.state = "IDLE";
          f.animState = "IDLE";
        }
      }

      const groundY = sampleGroundHeight(f.x, f.z);
      if (!f.isGrounded || f.y > groundY + 0.02) {
        f.vy -= GRAVITY * dt;
        f.y += f.vy * dt;
        if (f.y <= groundY) {
          f.y = groundY;
          f.vy = 0;
          f.isGrounded = true;
        }
      } else {
        f.y = groundY;
      }
    }

    const team1Alive = this.fighters.some((f) => f.team === 1 && f.hp > 0);
    const team2Alive = this.fighters.some((f) => f.team === 2 && f.hp > 0);

    if (!team1Alive || !team2Alive) {
      this.matchPhase = "FINISHED";
      this.finishReason = "KO";
      this.winnerTeam = team1Alive && !team2Alive ? 1 : (team2Alive && !team1Alive ? 2 : 0);
      this.winnerSlot = this.fighters.find((f) => f.team === this.winnerTeam && f.hp > 0)?.slot || 0;
    } else if (this.roundTimeSec <= 0) {
      const hp1 = this.fighters.filter((f) => f.team === 1).reduce((s, f) => s + f.hp, 0);
      const hp2 = this.fighters.filter((f) => f.team === 2).reduce((s, f) => s + f.hp, 0);
      this.matchPhase = "FINISHED";
      this.finishReason = "TIME_UP";
      this.winnerTeam = hp1 > hp2 ? 1 : (hp2 > hp1 ? 2 : 0);
      this.winnerSlot = this.fighters.find((f) => f.team === this.winnerTeam)?.slot || 0;
    }
  }

  #resolveAttack(attacker) {
    const reach = attacker.state === "ULTIMATE" ? 4.2 : attacker.state === "SPECIAL" ? 3.2 : 2.3;
    const baseDmg = attacker.state === "ULTIMATE" ? 320 : attacker.state === "SPECIAL" ? 195 : 95;
    let hitAny = false;

    for (const def of this.fighters) {
      if (def.slot === attacker.slot || def.team === attacker.team || def.hp <= 0) continue;
      const dist = Math.hypot(def.x - attacker.x, def.z - attacker.z);
      if (dist > reach) continue;

      hitAny = true;
      if (def.state === "DODGE") {
        this.#emitHit("DODGED", 0, def, attacker);
        continue;
      }

      const dmg = def.shieldActive ? Math.round(baseDmg * 0.1) : def.isBlocking ? Math.round(baseDmg * 0.2) : baseDmg;
      def.hp = Math.max(0, def.hp - dmg);
      if (!def.isBlocking && !def.shieldActive) {
        def.state = def.hp <= 0 ? "KO" : "HITSTUN";
        def.animState = def.hp <= 0 ? "DEFEAT" : "HIT_REACTION";
        def.actionTimer = def.hp <= 0 ? 0 : 0.26;
        attacker.comboCount += 1;
        attacker.maxCombo = Math.max(attacker.maxCombo, attacker.comboCount);
      }
      this.#emitHit(
        def.hp <= 0 ? "KO" : def.shieldActive ? "SHIELD_BLOCK" : def.isBlocking ? "BLOCKED" : attacker.state === "SPECIAL" ? "SPECIAL" : "NORMAL",
        dmg,
        def,
        attacker,
      );
    }

    if (hitAny) attacker.swingHit = true;
  }

  #emitHit(type, damage, defender, attacker) {
    this.lastHitId += 1;
    this.lastHitEvent = {
      id: this.lastHitId,
      damage,
      type,
      defenderSlot: defender.slot,
      comboCount: attacker.comboCount,
      worldX: defender.x,
      worldY: defender.y,
    };
  }

  snapshot() {
    const serialized = this.fighters.map((f) => ({
      slot: f.slot,
      team: f.team,
      fighterId: f.fighterId,
      hp: Math.round(f.hp),
      maxHp: f.maxHp,
      energy: Math.round(f.energy),
      x: Number(f.x.toFixed(3)),
      y: Number(f.y.toFixed(3)),
      z: Number(f.z.toFixed(3)),
      yawDeg: Number(f.yawDeg.toFixed(1)),
      state: f.state,
      animState: f.animState,
      comboStep: f.comboStep,
      isKnockback: f.isKnockback,
      shieldActive: f.shieldActive,
      shieldCooldownSec: Number(f.shieldCooldownSec.toFixed(2)),
      specialCooldownSec: Number(f.specialCooldown.toFixed(2)),
      comboCount: f.comboCount,
      maxCombo: f.maxCombo,
      dodgeReady: f.dodgeCooldown <= 0,
    }));

    return {
      tick: this.tick,
      roundTimeSec: Math.ceil(this.roundTimeSec),
      elapsedSec: Number(this.elapsedSec.toFixed(2)),
      matchPhase: this.matchPhase,
      winnerSlot: this.winnerSlot,
      winnerTeam: this.winnerTeam,
      finishReason: this.finishReason,
      p1: serialized[0],
      p2: serialized[2] || serialized[1],
      fighters: serialized,
      lastHitEvent: this.lastHitEvent,
    };
  }
}
