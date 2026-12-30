// Authoritative server-side combat simulation & Sakura Sky Citadel collision rules

export const VALID_FIGHTERS = new Set([
  "kairo",
  "ryujin",
  "soren",
  "hina",
  "haruka",
  "aiko",
  "kairo_flame",
  "ryujin_storm",
  "soren_vanguard",
  "hina_sakura",
  "haruka_mech",
  "aiko_school",
]);

export function normalizeFighterId(raw) {
  if (typeof raw !== "string") return "kairo";
  switch (raw.trim().toLowerCase()) {
    case "kairo":
    case "kairo_flame":
      return "kairo";
    case "ryujin":
    case "ryujin_storm":
      return "ryujin";
    case "soren":
    case "soren_vanguard":
      return "soren";
    case "hina":
    case "hina_sakura":
      return "hina";
    case "haruka":
    case "haruka_mech":
      return "haruka";
    case "aiko":
    case "aiko_school":
      return "aiko";
    default:
      return "kairo";
  }
}

export const VALID_REGIONS = new Set(["ASIA_SE", "ASIA_EAST", "EUROPE", "NORTH_AMERICA"]);

const FIGHTER_PROFILES = {
  kairo: {
    walkSpeed: 2.65,
    runSpeed: 5.45,
    sprintSpeed: 7.55,
    accel: 28,
    decel: 22,
    jumpVel: 8.4,
    dodgeSpeed: 10.2,
    dodgeCooldown: 0.72,
    jabDmg: 90,
    combo2Dmg: 108,
    combo3Dmg: 142,
    kickDmg: 132,
    chargedDmg: 215,
    aerialDmg: 135,
    attackReach: 2.05,
    speedScale: 1.1,
    specialCost: 35,
    specialCooldown: 2.8,
    specialDmg: 208,
    specialReach: 2.95,
    specialLunge: 6.4,
    shieldCooldown: 6.5,
    shieldDuration: 2.4,
    shieldChipFactor: 0.08,
    shieldReflectDmg: 32,
    shieldSpeedBoost: 1.04,
    ultimateDmg: 350,
    ultimateReach: 4.2,
  },
  ryujin: {
    walkSpeed: 2.9,
    runSpeed: 6.05,
    sprintSpeed: 8.4,
    accel: 34,
    decel: 26,
    jumpVel: 8.9,
    dodgeSpeed: 11.6,
    dodgeCooldown: 0.52,
    jabDmg: 82,
    combo2Dmg: 98,
    combo3Dmg: 130,
    kickDmg: 122,
    chargedDmg: 195,
    aerialDmg: 128,
    attackReach: 2.15,
    speedScale: 1.2,
    specialCost: 30,
    specialCooldown: 2.3,
    specialDmg: 188,
    specialReach: 3.3,
    specialLunge: 7.4,
    shieldCooldown: 5.5,
    shieldDuration: 2.2,
    shieldChipFactor: 0.12,
    shieldReflectDmg: 0,
    shieldSpeedBoost: 1.18,
    ultimateDmg: 325,
    ultimateReach: 4.4,
  },
  soren: {
    walkSpeed: 2.45,
    runSpeed: 5.15,
    sprintSpeed: 6.95,
    accel: 24,
    decel: 20,
    jumpVel: 8.1,
    dodgeSpeed: 9.5,
    dodgeCooldown: 0.78,
    jabDmg: 96,
    combo2Dmg: 114,
    combo3Dmg: 152,
    kickDmg: 138,
    chargedDmg: 230,
    aerialDmg: 145,
    attackReach: 2.25,
    speedScale: 0.96,
    specialCost: 35,
    specialCooldown: 3.1,
    specialDmg: 222,
    specialReach: 3.15,
    specialLunge: 4.8,
    shieldCooldown: 7.0,
    shieldDuration: 3.0,
    shieldChipFactor: 0.0,
    shieldReflectDmg: 14,
    shieldSpeedBoost: 1.0,
    ultimateDmg: 345,
    ultimateReach: 4.3,
  },
  hina: {
    walkSpeed: 2.75,
    runSpeed: 5.7,
    sprintSpeed: 7.95,
    accel: 30,
    decel: 24,
    jumpVel: 8.6,
    dodgeSpeed: 10.8,
    dodgeCooldown: 0.6,
    jabDmg: 86,
    combo2Dmg: 104,
    combo3Dmg: 136,
    kickDmg: 124,
    chargedDmg: 202,
    aerialDmg: 132,
    attackReach: 2.1,
    speedScale: 1.15,
    specialCost: 30,
    specialCooldown: 2.5,
    specialDmg: 196,
    specialReach: 3.15,
    specialLunge: 6.9,
    shieldCooldown: 6.0,
    shieldDuration: 2.5,
    shieldChipFactor: 0.08,
    shieldReflectDmg: 18,
    shieldSpeedBoost: 1.12,
    ultimateDmg: 335,
    ultimateReach: 4.3,
  },
  haruka: {
    walkSpeed: 2.95,
    runSpeed: 6.1,
    sprintSpeed: 8.5,
    accel: 35,
    decel: 26,
    jumpVel: 9.0,
    dodgeSpeed: 11.8,
    dodgeCooldown: 0.5,
    jabDmg: 88,
    combo2Dmg: 105,
    combo3Dmg: 138,
    kickDmg: 128,
    chargedDmg: 208,
    aerialDmg: 136,
    attackReach: 2.15,
    speedScale: 1.22,
    specialCost: 30,
    specialCooldown: 2.4,
    specialDmg: 202,
    specialReach: 3.25,
    specialLunge: 7.6,
    shieldCooldown: 5.6,
    shieldDuration: 2.3,
    shieldChipFactor: 0.1,
    shieldReflectDmg: 20,
    shieldSpeedBoost: 1.18,
    ultimateDmg: 340,
    ultimateReach: 4.4,
  },
  aiko: {
    walkSpeed: 2.7,
    runSpeed: 5.55,
    sprintSpeed: 7.75,
    accel: 29,
    decel: 23,
    jumpVel: 8.5,
    dodgeSpeed: 10.5,
    dodgeCooldown: 0.68,
    jabDmg: 92,
    combo2Dmg: 110,
    combo3Dmg: 146,
    kickDmg: 135,
    chargedDmg: 220,
    aerialDmg: 140,
    attackReach: 2.1,
    speedScale: 1.12,
    specialCost: 35,
    specialCooldown: 2.7,
    specialDmg: 214,
    specialReach: 3.05,
    specialLunge: 6.6,
    shieldCooldown: 6.4,
    shieldDuration: 2.6,
    shieldChipFactor: 0.05,
    shieldReflectDmg: 28,
    shieldSpeedBoost: 1.06,
    ultimateDmg: 355,
    ultimateReach: 4.25,
  },
};

const P1_SPAWN_X = -2.6;
const P1_SPAWN_Z = 0.0;
const P2_SPAWN_X = 2.6;
const P2_SPAWN_Z = 0.0;
const FIGHTER_RADIUS = 0.48;
const MIN_BODY_SEP = 1.05;
const GRAVITY = 20.0;
const ROUND_DURATION_SEC = 99;
const ULTIMATE_COST = 100;

const CIRCLE_OBSTACLES = [
  [-5.0, -5.0, 0.45],
  [5.0, -5.0, 0.45],
  [-5.0, 5.0, 0.45],
  [5.0, 5.0, 0.45],
  [-14.8, 3.6, 1.25],
  [-13.9, 4.2, 0.72],
  [-11.4, 2.35, 0.42],
  [-11.4, -2.35, 0.42],
  [14.8, 3.6, 1.25],
  [13.9, 4.2, 0.72],
  [11.4, 2.35, 0.42],
  [11.4, -2.35, 0.42],
  [-2.6, -10.9, 0.42],
  [2.6, -10.9, 0.42],
  [-6.8, -12.6, 1.45],
  [6.8, -12.6, 1.45],
  [-3.4, 10.6, 0.42],
  [3.4, 10.6, 0.42],
];

const BOX_OBSTACLES = [
  [-16.5, -12.8, -4.9, -1.0],
  [12.8, 16.5, -4.9, -1.0],
  [-4.1, 4.1, -18.8, -14.3],
];

function bridgeArchY(t, yStart, yEnd, crest = 0.58) {
  const clamped = Math.max(0, Math.min(1, t));
  const base = yStart + (yEnd - yStart) * clamped;
  const mid = (yStart + yEnd) * 0.5;
  return base + Math.sin(clamped * Math.PI) * (crest - mid);
}

export function isWalkable(x, z) {
  const ap = 7.05;
  const diag = ap * 1.4142;
  if (Math.abs(x) <= ap && Math.abs(z) <= ap && Math.abs(x) + Math.abs(z) <= diag) return true;
  if (x >= -10.85 && x <= -6.75 && Math.abs(z) <= 1.5) return true;
  if (x >= -16.15 && x <= -10.75 && Math.abs(z) <= 5.05) return true;
  if (x >= 6.75 && x <= 10.85 && Math.abs(z) <= 1.5) return true;
  if (x >= 10.75 && x <= 16.15 && Math.abs(z) <= 5.05) return true;
  if (Math.abs(x) <= 2.52 && z >= -10.85 && z <= -6.75) return true;
  if (Math.abs(x) <= 9.05 && z >= -17.85 && z <= -10.75) return true;
  if (Math.abs(x) <= 2.5 && z >= 6.75 && z <= 9.65) return true;
  if (Math.abs(x) <= 5.75 && z >= 9.55 && z <= 14.05) return true;
  return false;
}

export function sampleGroundHeight(x, z) {
  if (x >= -10.8 && x <= -6.8 && Math.abs(z) <= 1.9) {
    return bridgeArchY((-6.8 - x) / 4.0, 0.0, 0.28, 0.58);
  }
  if (x < -10.8) return 0.28;
  if (x >= 6.8 && x <= 10.8 && Math.abs(z) <= 1.9) {
    return bridgeArchY((x - 6.8) / 4.0, 0.0, 0.28, 0.58);
  }
  if (x > 10.8) return 0.28;
  if (z >= -10.8 && z <= -6.8 && Math.abs(x) <= 2.9) {
    return Math.max(0, Math.min(1, (-6.8 - z) / 4.0)) * 1.35;
  }
  if (z < -10.8) return 1.35;
  if (z >= 6.8 && z <= 9.6 && Math.abs(x) <= 2.9) {
    return -0.32 * Math.max(0, Math.min(1, (z - 6.8) / 2.8));
  }
  if (z > 9.6) return -0.32;
  return 0.0;
}

export function zoneAt(x, z) {
  if (z < -10.8) return "SKY SANCTUARY";
  if (z < -6.8 && Math.abs(x) <= 2.9) return "GRAND STAIRS";
  if (x < -10.8) return "SAKURA TERRACE";
  if (x < -6.8 && Math.abs(z) <= 2.0) return "CRIMSON BRIDGE";
  if (x > 10.8) return "AUTUMN DOJO";
  if (x > 6.8 && Math.abs(z) <= 2.0) return "JADE BRIDGE";
  if (z > 9.6) return "SOUTH GATE";
  if (z > 6.8 && Math.abs(x) <= 2.9) return "SOUTH STEPS";
  return "CENTRAL PLAZA";
}

function resolvePosition(nextX, nextZ, prevX, prevZ, radius = FIGHTER_RADIUS) {
  let rx = nextX;
  let rz = nextZ;
  if (!isWalkable(rx, rz)) {
    if (isWalkable(rx, prevZ)) rz = prevZ;
    else if (isWalkable(prevX, rz)) rx = prevX;
    else {
      let lo = 0;
      let hi = 1;
      for (let i = 0; i < 6; i++) {
        const mid = (lo + hi) * 0.5;
        const tx = prevX + (rx - prevX) * mid;
        const tz = prevZ + (rz - prevZ) * mid;
        if (isWalkable(tx, tz)) lo = mid;
        else hi = mid;
      }
      rx = prevX + (rx - prevX) * lo;
      rz = prevZ + (rz - prevZ) * lo;
    }
  }
  for (const [cx, cz, r] of CIRCLE_OBSTACLES) {
    const dx = rx - cx;
    const dz = rz - cz;
    const minD = r + radius;
    const d2 = dx * dx + dz * dz;
    if (d2 < minD * minD) {
      const d = Math.sqrt(d2);
      if (d > 1e-4) {
        const push = minD - d;
        rx += (dx / d) * push;
        rz += (dz / d) * push;
      } else {
        rx += minD;
      }
    }
  }
  for (const [minX, maxX, minZ, maxZ] of BOX_OBSTACLES) {
    const cx = Math.max(minX, Math.min(rx, maxX));
    const cz = Math.max(minZ, Math.min(rz, maxZ));
    const dx = rx - cx;
    const dz = rz - cz;
    const d2 = dx * dx + dz * dz;
    if (d2 < radius * radius) {
      const d = Math.sqrt(d2);
      if (d > 1e-4) {
        const push = radius - d;
        rx += (dx / d) * push;
        rz += (dz / d) * push;
      } else {
        rx = prevX;
        rz = prevZ;
      }
    }
  }
  return isWalkable(rx, rz) ? [rx, rz] : [prevX, prevZ];
}

function moveToward(cur, target, maxDelta) {
  const diff = target - cur;
  if (Math.abs(diff) <= maxDelta) return target;
  return cur + (diff > 0 ? maxDelta : -maxDelta);
}

function createFighter(fighterId, x, z, yawDeg) {
  const canonical = normalizeFighterId(fighterId);
  return {
    fighterId: canonical,
    profile: FIGHTER_PROFILES[canonical] || FIGHTER_PROFILES.kairo,
    hp: 1000,
    maxHp: 1000,
    energy: 35,
    x,
    y: sampleGroundHeight(x, z),
    z,
    vx: 0,
    vy: 0,
    vz: 0,
    facing: Math.sin((yawDeg * Math.PI) / 180) >= 0 ? 1 : -1,
    yawDeg,
    state: "IDLE",
    animState: "IDLE",
    attackKind: "NONE",
    comboStep: 0,
    comboWindowTimer: 0,
    bufferedCombo: false,
    stateTimer: 0,
    stateDuration: 0,
    hitApplied: false,
    hitstunTimer: 0,
    recoveryTimer: 0,
    comboCount: 0,
    comboResetTimer: 0,
    maxCombo: 0,
    isBlocking: false,
    shieldTimer: 0,
    shieldCooldown: 0,
    specialCooldown: 0,
    isChargingAttack: false,
    chargeProgress: 0,
    invulnTimer: 0,
    dodgeCooldown: 0,
    isKick: false,
    isRunning: false,
    isSprinting: false,
    sprintBuildTimer: 0,
    landingTimer: 0,
    isKnockback: false,
    isAerialAttack: false,
  };
}

export class ArenaMatchSim {
  constructor(p1FighterId = "kairo", p2FighterId = "ryujin") {
    this.reset(p1FighterId, p2FighterId);
  }

  reset(p1FighterId = this.p1?.fighterId || "kairo", p2FighterId = this.p2?.fighterId || "ryujin") {
    this.p1 = createFighter(p1FighterId, P1_SPAWN_X, P1_SPAWN_Z, 90);
    this.p2 = createFighter(p2FighterId, P2_SPAWN_X, P2_SPAWN_Z, -90);
    this.tick = 0;
    this.roundTimerSec = ROUND_DURATION_SEC;
    this.elapsedSec = 0;
    this.matchPhase = "FIGHTING";
    this.winnerSlot = null;
    this.finishReason = null;
    this.lastHitEvent = null;
    this.nextHitId = 1;
    this.p1Cmd = { moveX: 0, moveZ: 0 };
    this.p2Cmd = { moveX: 0, moveZ: 0 };
    this.p1LastActionToken = 0;
    this.p2LastActionToken = 0;
    this.p1LastJumpToken = 0;
    this.p2LastJumpToken = 0;
    this.p1LastDodgeToken = 0;
    this.p2LastDodgeToken = 0;
    this.p1LastShieldToken = 0;
    this.p2LastShieldToken = 0;
  }

  sanitizeInput(slot, raw) {
    if (!raw || typeof raw !== "object") return;
    const mx = Number.isFinite(raw.moveX) ? Math.max(-1, Math.min(1, raw.moveX)) : 0;
    const mz = Number.isFinite(raw.moveZ) ? Math.max(-1, Math.min(1, raw.moveZ)) : 0;
    const mag = Math.hypot(mx, mz);
    const moveX = mag > 1 ? mx / mag : mx;
    const moveZ = mag > 1 ? mz / mag : mz;
    const isBlocking = Boolean(raw.isBlocking || raw.block);
    const isChargingAttack = Boolean(raw.isChargingAttack);

    const prevActionToken = slot === 1 ? this.p1LastActionToken : this.p2LastActionToken;
    const prevJumpToken = slot === 1 ? this.p1LastJumpToken : this.p2LastJumpToken;
    const prevDodgeToken = slot === 1 ? this.p1LastDodgeToken : this.p2LastDodgeToken;
    const prevShieldToken = slot === 1 ? this.p1LastShieldToken : this.p2LastShieldToken;

    const actionToken = Number.isInteger(raw.actionToken) ? raw.actionToken : prevActionToken;
    const jumpToken = Number.isInteger(raw.jumpToken) ? raw.jumpToken : prevJumpToken;
    const dodgeToken = Number.isInteger(raw.dodgeToken) ? raw.dodgeToken : prevDodgeToken;
    const shieldToken = Number.isInteger(raw.shieldToken) ? raw.shieldToken : prevShieldToken;

    let action = "NONE";
    if (actionToken > prevActionToken) {
      action = typeof raw.action === "string" ? raw.action : "NONE";
      if (slot === 1) this.p1LastActionToken = actionToken;
      else this.p2LastActionToken = actionToken;
    } else if (raw.ultimate) action = "ULTIMATE";
    else if (raw.special) action = "SPECIAL";
    else if (raw.attack) action = "ATTACK";

    let triggerJump = false;
    if (jumpToken > prevJumpToken || raw.jump === true) {
      triggerJump = true;
      if (slot === 1) this.p1LastJumpToken = Math.max(prevJumpToken, jumpToken);
      else this.p2LastJumpToken = Math.max(prevJumpToken, jumpToken);
    }

    let triggerDodge = false;
    if (dodgeToken > prevDodgeToken) {
      triggerDodge = true;
      if (slot === 1) this.p1LastDodgeToken = dodgeToken;
      else this.p2LastDodgeToken = dodgeToken;
    }

    let triggerShield = false;
    if (shieldToken > prevShieldToken || action === "SHIELD") {
      triggerShield = true;
      if (slot === 1) this.p1LastShieldToken = Math.max(prevShieldToken, shieldToken);
      else this.p2LastShieldToken = Math.max(prevShieldToken, shieldToken);
    }

    const cmd = {
      moveX,
      moveZ,
      isBlocking,
      isChargingAttack,
      triggerJump,
      triggerDodge,
      triggerShield,
      triggerAttack: action === "ATTACK",
      triggerKick: action === "KICK",
      triggerChargedAttack: action === "CHARGED_RELEASE",
      triggerSpecial: action === "SPECIAL",
      triggerUltimate: action === "ULTIMATE",
    };
    if (slot === 1) {
      this.p1Cmd = { ...this.p1Cmd, ...cmd };
    } else {
      this.p2Cmd = { ...this.p2Cmd, ...cmd };
    }
  }

  step(dtRaw) {
    if (this.matchPhase !== "FIGHTING") return;
    const dt = Math.max(0.001, Math.min(0.05, dtRaw));
    this.tick += 1;
    this.elapsedSec += dt;
    this.roundTimerSec = Math.max(0, this.roundTimerSec - dt);

    this.p1.energy = Math.min(100, this.p1.energy + dt * 2.2);
    this.p2.energy = Math.min(100, this.p2.energy + dt * 2.2);

    this.#stepFighter(this.p1, this.p2, this.p1Cmd, 1, dt);
    this.#stepFighter(this.p2, this.p1, this.p2Cmd, 2, dt);

    for (const cmd of [this.p1Cmd, this.p2Cmd]) {
      cmd.triggerJump = false;
      cmd.triggerDodge = false;
      cmd.triggerShield = false;
      cmd.triggerAttack = false;
      cmd.triggerKick = false;
      cmd.triggerChargedAttack = false;
      cmd.triggerSpecial = false;
      cmd.triggerUltimate = false;
    }

    const dx = this.p2.x - this.p1.x;
    const dz = this.p2.z - this.p1.z;
    const dist = Math.hypot(dx, dz);
    if (dist < MIN_BODY_SEP && Math.abs(this.p1.y - this.p2.y) < 1.3) {
      const nx = dist > 1e-4 ? dx / dist : 1;
      const nz = dist > 1e-4 ? dz / dist : 0;
      const push = (MIN_BODY_SEP - dist) * 0.5;
      const [x1, z1] = resolvePosition(this.p1.x - nx * push, this.p1.z - nz * push, this.p1.x, this.p1.z);
      const [x2, z2] = resolvePosition(this.p2.x + nx * push, this.p2.z + nz * push, this.p2.x, this.p2.z);
      this.p1.x = x1;
      this.p1.z = z1;
      this.p2.x = x2;
      this.p2.z = z2;
    }

    this.#resolveHit(this.p1, this.p2, 2);
    this.#resolveHit(this.p2, this.p1, 1);

    this.#refreshAnimState(this.p1);
    this.#refreshAnimState(this.p2);

    if (this.p1.hp <= 0 || this.p2.hp <= 0) {
      if (this.p1.hp <= 0 && this.p2.hp <= 0) {
        this.matchPhase = "DRAW";
        this.winnerSlot = 0;
        this.p1.state = "KO";
        this.p2.state = "KO";
        this.p1.animState = "DEFEAT";
        this.p2.animState = "DEFEAT";
      } else if (this.p2.hp <= 0) {
        this.matchPhase = "VICTORY";
        this.winnerSlot = 1;
        this.p2.state = "KO";
        this.p1.state = "VICTORY";
        this.p2.animState = "DEFEAT";
        this.p1.animState = "VICTORY";
      } else {
        this.matchPhase = "DEFEAT";
        this.winnerSlot = 2;
        this.p1.state = "KO";
        this.p2.state = "VICTORY";
        this.p1.animState = "DEFEAT";
        this.p2.animState = "VICTORY";
      }
      this.finishReason = "KO";
    } else if (this.roundTimerSec <= 0) {
      this.finishReason = "TIME_UP";
      if (this.p1.hp > this.p2.hp) {
        this.matchPhase = "VICTORY";
        this.winnerSlot = 1;
        this.p1.state = "VICTORY";
        this.p2.state = "KO";
        this.p1.animState = "VICTORY";
        this.p2.animState = "DEFEAT";
      } else if (this.p2.hp > this.p1.hp) {
        this.matchPhase = "DEFEAT";
        this.winnerSlot = 2;
        this.p2.state = "VICTORY";
        this.p1.state = "KO";
        this.p2.animState = "VICTORY";
        this.p1.animState = "DEFEAT";
      } else {
        this.matchPhase = "DRAW";
        this.winnerSlot = 0;
      }
    }
  }

  #startAttack(f, kind, duration, lungeSpeed, fwdX, fwdZ, isAerial = false) {
    f.state = "ATTACK";
    f.attackKind = kind;
    f.isKick = kind === "KICK" || kind === "COMBO_3";
    f.isAerialAttack = isAerial;
    f.isBlocking = false;
    f.isChargingAttack = false;
    f.stateTimer = 0;
    f.stateDuration = duration;
    f.hitApplied = false;
    f.bufferedCombo = false;
    if (lungeSpeed > 0) {
      f.vx = fwdX * lungeSpeed;
      f.vz = fwdZ * lungeSpeed;
    }
  }

  #stepFighter(f, opp, cmd, slot, dt) {
    const p = f.profile;
    if (f.invulnTimer > 0) f.invulnTimer = Math.max(0, f.invulnTimer - dt);
    if (f.dodgeCooldown > 0) f.dodgeCooldown = Math.max(0, f.dodgeCooldown - dt);
    if (f.shieldTimer > 0) f.shieldTimer = Math.max(0, f.shieldTimer - dt);
    if (f.shieldCooldown > 0) f.shieldCooldown = Math.max(0, f.shieldCooldown - dt);
    if (f.specialCooldown > 0) f.specialCooldown = Math.max(0, f.specialCooldown - dt);
    if (f.landingTimer > 0) f.landingTimer = Math.max(0, f.landingTimer - dt);
    if (f.comboWindowTimer > 0) {
      f.comboWindowTimer = Math.max(0, f.comboWindowTimer - dt);
      if (f.comboWindowTimer <= 0 && f.state !== "ATTACK") f.comboStep = 0;
    }
    if (f.comboResetTimer > 0) {
      f.comboResetTimer -= dt;
      if (f.comboResetTimer <= 0) f.comboCount = 0;
    }

    const groundY = sampleGroundHeight(f.x, f.z);
    const grounded = f.y <= groundY + 0.05 && Math.abs(f.vy) < 1.1;
    const fwdX = Math.sin((f.yawDeg * Math.PI) / 180);
    const fwdZ = Math.cos((f.yawDeg * Math.PI) / 180);

    if (f.recoveryTimer > 0) {
      f.recoveryTimer = Math.max(0, f.recoveryTimer - dt);
      f.state = "RECOVERY";
      f.vx = moveToward(f.vx, 0, p.decel * dt);
      f.vz = moveToward(f.vz, 0, p.decel * dt);
      if (f.recoveryTimer <= 0 && f.hp > 0) f.state = "IDLE";
    } else if (f.state === "HITSTUN") {
      f.hitstunTimer -= dt;
      f.vx *= 0.85;
      f.vz *= 0.85;
      if (f.hitstunTimer <= 0) {
        if (f.isKnockback) {
          f.isKnockback = false;
          f.recoveryTimer = 0.28;
          f.invulnTimer = Math.max(f.invulnTimer, 0.22);
          f.state = "RECOVERY";
        } else {
          f.state = "IDLE";
        }
      }
    } else if (f.state === "ATTACK" || f.state === "SPECIAL" || f.state === "ULTIMATE" || f.state === "DODGE") {
      if (f.state === "ATTACK" && !f.isAerialAttack && (f.attackKind === "COMBO_1" || f.attackKind === "COMBO_2")) {
        if (cmd.triggerAttack && f.stateTimer >= 0.06) f.bufferedCombo = true;
        if ((f.bufferedCombo || cmd.triggerAttack) && f.stateTimer >= f.stateDuration * 0.52) {
          const nextKind = f.attackKind === "COMBO_1" ? "COMBO_2" : "COMBO_3";
          const nextStep = nextKind === "COMBO_2" ? 2 : 3;
          const dur = (nextKind === "COMBO_2" ? 0.42 : 0.52) / p.speedScale;
          f.comboStep = nextStep;
          f.comboWindowTimer = 0.34;
          this.#startAttack(f, nextKind, dur, nextKind === "COMBO_3" ? 3.4 : 2.4, fwdX, fwdZ);
        }
      }
      f.stateTimer += dt;
      f.vx *= f.state === "DODGE" ? 0.9 : 0.86;
      f.vz *= f.state === "DODGE" ? 0.9 : 0.86;
      if (f.isAerialAttack && f.stateTimer > 0.14) {
        f.vy = Math.min(f.vy, -7.2);
      }
      if (f.stateTimer >= f.stateDuration) {
        const wasAerial = f.isAerialAttack;
        f.state = wasAerial && f.y > groundY + 0.08 ? "JUMP" : "IDLE";
        f.attackKind = "NONE";
        f.stateTimer = 0;
        f.hitApplied = false;
        f.isKick = false;
        f.isAerialAttack = false;
        f.chargeProgress = 0;
      }
    } else if (cmd.triggerShield && f.shieldCooldown <= 0) {
      f.shieldTimer = p.shieldDuration;
      f.shieldCooldown = p.shieldCooldown;
      f.isChargingAttack = false;
      f.chargeProgress = 0;
      f.isBlocking = true;
      f.state = "BLOCK";
      this.lastHitEvent = {
        id: this.nextHitId++,
        damage: 0,
        type: "SHIELD_BLOCK",
        defenderSlot: slot,
        comboCount: 0,
        worldX: f.x,
        worldY: f.y + 1.15,
      };
    } else if (cmd.isChargingAttack && grounded) {
      f.isChargingAttack = true;
      f.isBlocking = false;
      f.chargeProgress = Math.min(1, f.chargeProgress + dt / 0.85);
      f.vx = moveToward(f.vx, 0, p.decel * dt);
      f.vz = moveToward(f.vz, 0, p.decel * dt);
      f.state = "BLOCK";
    } else if (f.isChargingAttack && (cmd.triggerChargedAttack || !cmd.isChargingAttack)) {
      const releaseCharge = f.chargeProgress;
      f.isChargingAttack = false;
      if (releaseCharge >= 0.22) {
        f.chargeProgress = releaseCharge;
        this.#startAttack(f, "CHARGED", 0.54, 5.4 + releaseCharge * 3.0, fwdX, fwdZ);
      } else {
        f.chargeProgress = 0;
      }
    } else if (cmd.triggerChargedAttack && grounded) {
      f.chargeProgress = 0.75;
      this.#startAttack(f, "CHARGED", 0.54, 6.8, fwdX, fwdZ);
    } else if (cmd.triggerUltimate && f.energy >= ULTIMATE_COST && grounded) {
      f.energy = 0;
      f.state = "ULTIMATE";
      f.attackKind = "ULTIMATE";
      f.stateTimer = 0;
      f.stateDuration = 1.05;
      f.hitApplied = false;
      f.isBlocking = false;
    } else if (cmd.triggerSpecial && f.energy >= p.specialCost && f.specialCooldown <= 0) {
      f.energy = Math.max(0, f.energy - p.specialCost);
      f.specialCooldown = p.specialCooldown;
      f.state = "SPECIAL";
      f.attackKind = "SPECIAL";
      f.stateTimer = 0;
      f.stateDuration = 0.7;
      f.hitApplied = false;
      f.isBlocking = false;
      f.vx = fwdX * p.specialLunge;
      f.vz = fwdZ * p.specialLunge;
    } else if (!grounded && (cmd.triggerAttack || cmd.triggerKick)) {
      f.vy = Math.max(f.vy, -1.6);
      f.comboStep = 1;
      this.#startAttack(f, "AERIAL", 0.48, 4.6, fwdX, fwdZ, true);
    } else if (cmd.triggerKick && grounded) {
      f.comboStep = 0;
      this.#startAttack(f, "KICK", 0.48 / p.speedScale, 2.4, fwdX, fwdZ);
    } else if (cmd.triggerAttack) {
      const useNext = f.comboWindowTimer > 0 && (f.comboStep === 1 || f.comboStep === 2);
      const nextStep = useNext ? f.comboStep + 1 : 1;
      const kind = nextStep === 2 ? "COMBO_2" : nextStep === 3 ? "COMBO_3" : "COMBO_1";
      f.comboStep = nextStep;
      f.comboWindowTimer = 0.36;
      const dur = (kind === "COMBO_2" ? 0.42 : kind === "COMBO_3" ? 0.5 : 0.4) / p.speedScale;
      this.#startAttack(f, kind, dur, nextStep === 3 ? 3.2 : 1.7, fwdX, fwdZ);
    } else if (cmd.triggerDodge && f.dodgeCooldown <= 0 && grounded) {
      f.state = "DODGE";
      f.attackKind = "NONE";
      f.stateTimer = 0;
      f.stateDuration = 0.28;
      f.invulnTimer = 0.24;
      f.dodgeCooldown = p.dodgeCooldown;
      f.isBlocking = false;
      const mag = Math.hypot(cmd.moveX, cmd.moveZ);
      if (mag > 0.15) {
        f.vx = (cmd.moveX / mag) * p.dodgeSpeed;
        f.vz = (cmd.moveZ / mag) * p.dodgeSpeed;
      } else {
        f.vx = -fwdX * p.dodgeSpeed;
        f.vz = -fwdZ * p.dodgeSpeed;
      }
      this.lastHitEvent = {
        id: this.nextHitId++,
        damage: 0,
        type: "DODGED",
        defenderSlot: slot,
        comboCount: 0,
        worldX: f.x,
        worldY: f.y + 0.9,
      };
    } else {
      f.isBlocking = Boolean(cmd.isBlocking) && grounded;
      const mag = Math.min(1, Math.hypot(cmd.moveX, cmd.moveZ));
      const shieldBoost = f.shieldTimer > 0 ? p.shieldSpeedBoost : 1.0;

      if (cmd.triggerJump && grounded) {
        f.vy = p.jumpVel;
        f.state = "JUMP";
        f.isBlocking = false;
        f.isRunning = false;
        f.isSprinting = false;
        f.sprintBuildTimer = 0;
      } else if (f.isBlocking) {
        f.state = "BLOCK";
        f.vx = moveToward(f.vx, 0, p.decel * dt);
        f.vz = moveToward(f.vz, 0, p.decel * dt);
      } else if (mag > 0.08) {
        const dirX = cmd.moveX / mag;
        const dirZ = cmd.moveZ / mag;
        f.yawDeg = (Math.atan2(dirX, dirZ) * 180) / Math.PI;
        if (mag > 0.84) f.sprintBuildTimer += dt;
        else f.sprintBuildTimer = Math.max(0, f.sprintBuildTimer - dt * 2);
        f.isRunning = mag > 0.62;
        f.isSprinting = mag > 0.86 && f.sprintBuildTimer >= 0.26;
        const tgtSpeed =
          (f.isSprinting ? p.sprintSpeed : f.isRunning ? p.runSpeed : p.walkSpeed * Math.max(0.45, mag / 0.62)) *
          shieldBoost;
        f.vx = moveToward(f.vx, dirX * tgtSpeed, p.accel * dt);
        f.vz = moveToward(f.vz, dirZ * tgtSpeed, p.accel * dt);
        if (grounded) f.state = "MOVE";
      } else {
        f.vx = moveToward(f.vx, 0, p.decel * dt);
        f.vz = moveToward(f.vz, 0, p.decel * dt);
        f.isRunning = false;
        f.isSprinting = false;
        f.sprintBuildTimer = 0;
        const dxOpp = opp.x - f.x;
        const dzOpp = opp.z - f.z;
        f.yawDeg = (Math.atan2(dxOpp, dzOpp) * 180) / Math.PI;
        if (grounded) f.state = f.landingTimer > 0 ? "LANDING" : "IDLE";
      }
    }

    const [nx, nz] = resolvePosition(f.x + f.vx * dt, f.z + f.vz * dt, f.x, f.z);
    f.x = nx;
    f.z = nz;

    const newGroundY = sampleGroundHeight(f.x, f.z);
    const prevY = f.y;
    const prevVy = f.vy;
    if (f.y > newGroundY || f.vy > 0) {
      f.y += f.vy * dt;
      f.vy -= GRAVITY * dt;
      if (f.y <= newGroundY) {
        const wasAir = prevY > newGroundY + 0.06 || prevVy < -2.0 || f.state === "JUMP" || f.isAerialAttack;
        f.y = newGroundY;
        f.vy = 0;
        if (wasAir && (f.state === "JUMP" || f.isAerialAttack)) {
          f.landingTimer = 0.24;
          f.state = "LANDING";
          f.attackKind = "NONE";
          f.isAerialAttack = false;
        }
      }
    } else {
      f.y = newGroundY;
    }
    f.facing = opp.x >= f.x ? 1 : -1;
  }

  #refreshAnimState(f) {
    const groundY = sampleGroundHeight(f.x, f.z);
    const airborne = f.y > groundY + 0.12;
    const speed = Math.hypot(f.vx, f.vz);
    switch (f.state) {
      case "KO":
        f.animState = "DEFEAT";
        break;
      case "VICTORY":
        f.animState = "VICTORY";
        break;
      case "RECOVERY":
        f.animState = "RECOVERY";
        break;
      case "HITSTUN":
        f.animState = "HIT_REACTION";
        break;
      case "DODGE":
        f.animState = "DODGE";
        break;
      case "SPECIAL":
      case "ULTIMATE":
        f.animState = "SPECIAL_ATTACK";
        break;
      case "ATTACK":
        f.animState = f.attackKind === "CHARGED" && f.chargeProgress >= 0.65 ? "SPECIAL_ATTACK" : "ATTACK";
        break;
      case "BLOCK":
        f.animState = f.isChargingAttack ? "ATTACK" : "DEFEND";
        break;
      case "LANDING":
        f.animState = "LAND";
        break;
      case "JUMP":
        f.animState = f.vy < -0.9 && airborne ? "FALL" : "JUMP";
        break;
      case "MOVE":
        if (airborne) f.animState = f.vy < -0.9 ? "FALL" : "JUMP";
        else if (f.isSprinting) f.animState = "SPRINT";
        else if (f.isRunning || speed > f.profile.walkSpeed * 1.15) f.animState = "RUN";
        else f.animState = "WALK";
        break;
      default:
        if (airborne) f.animState = f.vy < -0.9 ? "FALL" : "JUMP";
        else if (speed > 0.35) f.animState = "WALK";
        else f.animState = "IDLE";
    }
  }

  #resolveHit(att, def, defenderSlot) {
    if (att.hitApplied || def.state === "KO") return;
    if (att.state !== "ATTACK" && att.state !== "SPECIAL" && att.state !== "ULTIMATE") return;

    const p = att.profile;
    let spec;
    if (att.state === "ATTACK") {
      if (att.attackKind === "COMBO_2") {
        spec = { s: 0.08, e: 0.28, reach: p.attackReach + 0.15, dmg: p.combo2Dmg, kb: 4.4, stun: 0.3, gain: 15, type: "NORMAL" };
      } else if (att.attackKind === "COMBO_3") {
        spec = { s: 0.12, e: 0.36, reach: p.attackReach + 0.32, dmg: p.combo3Dmg, kb: 6.4, stun: 0.42, gain: 18, type: "KICK" };
      } else if (att.attackKind === "CHARGED") {
        const mult = 0.78 + 0.42 * Math.max(0, Math.min(1, att.chargeProgress));
        spec = { s: 0.14, e: 0.38, reach: p.attackReach + 0.65, dmg: Math.round(p.chargedDmg * mult), kb: 7.8, stun: 0.5, gain: 14, type: "CHARGED" };
      } else if (att.attackKind === "AERIAL") {
        spec = { s: 0.08, e: 0.36, reach: p.attackReach + 0.45, dmg: p.aerialDmg, kb: 5.2, stun: 0.36, gain: 16, type: "AERIAL" };
      } else if (att.isKick || att.attackKind === "KICK") {
        spec = { s: 0.12, e: 0.34, reach: p.attackReach + 0.25, dmg: p.kickDmg, kb: 5.6, stun: 0.38, gain: 18, type: "KICK" };
      } else {
        spec = { s: 0.08, e: 0.28, reach: p.attackReach, dmg: p.jabDmg, kb: 3.8, stun: 0.28, gain: 16, type: "NORMAL" };
      }
    } else if (att.state === "SPECIAL") {
      spec = { s: 0.12, e: 0.44, reach: p.specialReach, dmg: p.specialDmg, kb: 6.8, stun: 0.46, gain: 8, type: "SPECIAL" };
    } else {
      spec = { s: 0.2, e: 0.65, reach: p.ultimateReach, dmg: p.ultimateDmg, kb: 9.2, stun: 0.65, gain: 0, type: "ULTIMATE" };
    }

    if (att.stateTimer < spec.s || att.stateTimer > spec.e) return;
    const dx = def.x - att.x;
    const dz = def.z - att.z;
    const dist = Math.hypot(dx, dz);
    if (dist > spec.reach || Math.abs(def.y - att.y) > 2.3) return;

    att.hitApplied = true;

    if (def.invulnTimer > 0 && spec.type !== "ULTIMATE") {
      this.lastHitEvent = {
        id: this.nextHitId++,
        damage: 0,
        type: "DODGED",
        defenderSlot,
        comboCount: att.comboCount,
        worldX: def.x,
        worldY: def.y + 1.2,
      };
      return;
    }

    const shieldActive = def.shieldTimer > 0 && spec.type !== "ULTIMATE";
    const guardBreak = spec.type === "CHARGED" && att.chargeProgress >= 0.6;
    const blocked = (def.isBlocking && !guardBreak && spec.type !== "ULTIMATE") || shieldActive;
    const dmg = shieldActive
      ? Math.round(spec.dmg * def.profile.shieldChipFactor)
      : blocked
        ? Math.max(10, Math.round(spec.dmg * 0.22))
        : spec.dmg;
    def.hp = Math.max(0, def.hp - dmg);

    if (shieldActive && def.profile.shieldReflectDmg > 0 && dist <= 2.6 && spec.type !== "ULTIMATE") {
      att.hp = Math.max(1, att.hp - def.profile.shieldReflectDmg);
    }

    att.energy = Math.min(100, att.energy + (blocked ? spec.gain * 0.5 : spec.gain));
    def.energy = Math.min(100, def.energy + 10);

    const nx = dist > 1e-4 ? dx / dist : att.facing;
    const nz = dist > 1e-4 ? dz / dist : 0;
    const kbScale = shieldActive && def.profile.shieldChipFactor === 0 ? 0 : shieldActive ? 0.25 : blocked ? 0.45 : 1.0;
    const kb = spec.kb * kbScale;
    if (kb > 0) {
      def.vx = nx * kb;
      def.vz = nz * kb;
    }

    if (!blocked) {
      def.state = "HITSTUN";
      def.hitstunTimer = spec.stun;
      def.isChargingAttack = false;
      def.chargeProgress = 0;
      def.isKnockback = spec.kb >= 5.0;
      if (spec.type === "SPECIAL" || spec.type === "ULTIMATE" || spec.type === "CHARGED") {
        def.vy = 3.2;
      }
      att.comboCount += 1;
      att.comboResetTimer = 2.4;
      att.maxCombo = Math.max(att.maxCombo, att.comboCount);
    }

    this.lastHitEvent = {
      id: this.nextHitId++,
      damage: dmg,
      type: def.hp <= 0 ? "KO" : shieldActive ? "SHIELD_BLOCK" : blocked ? "BLOCKED" : spec.type,
      defenderSlot,
      comboCount: blocked ? 0 : att.comboCount,
      worldX: def.x,
      worldY: def.y + 1.2,
      attackKind: att.attackKind,
    };
  }

  snapshot() {
    const serializeFighter = (f) => ({
      fighterId: f.fighterId,
      hp: f.hp,
      maxHp: f.maxHp,
      energy: Math.round(f.energy),
      x: Number(f.x.toFixed(3)),
      y: Number(f.y.toFixed(3)),
      z: Number(f.z.toFixed(3)),
      yawDeg: Number(f.yawDeg.toFixed(1)),
      state: f.state,
      animState: f.animState,
      attackKind: f.attackKind,
      comboStep: f.comboStep,
      isKick: f.isKick,
      isRunning: f.isRunning,
      isKnockback: f.isKnockback,
      shieldActive: f.shieldTimer > 0,
      shieldCooldownSec: Number(f.shieldCooldown.toFixed(2)),
      specialCooldownSec: Number(f.specialCooldown.toFixed(2)),
      chargeProgress: Number(f.chargeProgress.toFixed(2)),
      comboCount: f.comboCount,
      maxCombo: f.maxCombo,
      dodgeReady: f.dodgeCooldown <= 0,
      zone: zoneAt(f.x, f.z),
    });

    return {
      tick: this.tick,
      roundTimeSec: Math.ceil(this.roundTimerSec),
      elapsedSec: Number(this.elapsedSec.toFixed(2)),
      matchPhase: this.matchPhase,
      winnerSlot: this.winnerSlot,
      finishReason: this.finishReason,
      p1: serializeFighter(this.p1),
      p2: serializeFighter(this.p2),
      lastHitEvent: this.lastHitEvent,
    };
  }
}
