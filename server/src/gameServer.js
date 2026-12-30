import crypto from "node:crypto";
import { ArenaMatchSim, VALID_FIGHTERS, VALID_REGIONS, normalizeFighterId } from "./arenaWorldSim.js";
import { TeamArenaMatchSim } from "./teamArenaSim.js";

const normalizeMatchSize = (raw) => (String(raw || "").toUpperCase() === "2V2" ? "2V2" : "1V1");
const maxPlayersForSize = (matchSize) => (matchSize === "2V2" ? 4 : 2);

const ROOM_CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
const RECONNECT_GRACE_MS = 20_000;
const STALE_SOCKET_MS = 25_000;
const SIM_TICK_MS = 50; // 20 Hz authoritative simulation tick
const COUNTDOWN_SEC = 3;
const MAX_MESSAGES_PER_SEC = 120;

export class GameServer {
  constructor({ authVerifier }) {
    this.authVerifier = authVerifier;
    this.sessions = new Map(); // sessionId -> session
    this.uidToSessionId = new Map(); // uid -> sessionId
    this.rooms = new Map(); // roomId -> room
    this.codeToRoomId = new Map(); // roomCode -> roomId
    this.queues = new Map(); // region -> [sessionId]
    this.sweepTimer = null;
  }

  start() {
    if (this.sweepTimer) return;
    this.sweepTimer = setInterval(() => this.#tickMaintenance(), 1000);
  }

  stop() {
    if (this.sweepTimer) {
      clearInterval(this.sweepTimer);
      this.sweepTimer = null;
    }
    for (const room of this.rooms.values()) {
      this.#stopRoomLoop(room);
    }
    for (const session of this.sessions.values()) {
      session.socket?.close(1001, "Server shutting down");
    }
    this.sessions.clear();
    this.uidToSessionId.clear();
    this.rooms.clear();
    this.codeToRoomId.clear();
    this.queues.clear();
  }

  getHealthStats() {
    let onlineCount = 0;
    for (const s of this.sessions.values()) {
      if (s.connected) onlineCount++;
    }
    let queuedCount = 0;
    for (const q of this.queues.values()) queuedCount += q.length;
    return {
      status: "ok",
      playersOnline: onlineCount,
      activeRooms: this.rooms.size,
      queuedPlayers: queuedCount,
      uptimeSec: Math.floor(process.uptime()),
    };
  }

  attachConnection(ws, req) {
    let boundSessionId = null;
    let msgWindowStart = Date.now();
    let msgCount = 0;
    const headerToken = req.headers?.authorization || null;

    ws.onMessage = async (rawText) => {
      const now = Date.now();
      if (now - msgWindowStart > 1000) {
        msgWindowStart = now;
        msgCount = 0;
      }
      msgCount += 1;
      if (msgCount > MAX_MESSAGES_PER_SEC) {
        ws.sendJson({ type: "error", code: "RATE_LIMIT", message: "Message rate limit exceeded." });
        ws.close(1008, "Rate limit exceeded");
        return;
      }

      let msg;
      try {
        msg = JSON.parse(rawText);
      } catch {
        ws.sendJson({ type: "error", code: "INVALID_JSON", message: "Malformed JSON payload." });
        return;
      }

      if (!msg || typeof msg !== "object" || typeof msg.type !== "string") {
        ws.sendJson({ type: "error", code: "INVALID_PACKET", message: "Missing packet type." });
        return;
      }

      if (msg.type === "ping") {
        if (boundSessionId && this.sessions.has(boundSessionId)) {
          this.sessions.get(boundSessionId).lastSeenAt = now;
        }
        ws.sendJson({ type: "pong", ts: typeof msg.ts === "number" ? msg.ts : now, serverTimeMs: now });
        return;
      }

      if (msg.type === "hello") {
        const sid = await this.#handleHello(ws, msg, headerToken);
        if (sid) boundSessionId = sid;
        return;
      }

      if (msg.type === "resume_session") {
        const sid = await this.#handleResumeSession(ws, msg, headerToken);
        if (sid) boundSessionId = sid;
        return;
      }

      const session = boundSessionId ? this.sessions.get(boundSessionId) : null;
      if (!session) {
        ws.sendJson({
          type: "auth_error",
          message: "Session not authenticated. Please sign in and retry.",
        });
        ws.close(4001, "Unauthenticated session");
        return;
      }
      session.lastSeenAt = now;

      switch (msg.type) {
        case "matchmaking_join":
          this.#handleMatchmakingJoin(session, msg);
          break;
        case "matchmaking_cancel":
          this.#handleMatchmakingCancel(session);
          break;
        case "create_room":
          this.#handleCreateRoom(session, msg);
          break;
        case "join_room":
          this.#handleJoinRoom(session, msg);
          break;
        case "list_rooms":
          this.#handleListRooms(session, msg);
          break;
        case "set_ready":
          this.#handleSetReady(session, msg);
          break;
        case "set_fighter":
          this.#handleSetFighter(session, msg);
          break;
        case "leave_room":
          this.#handleLeaveRoom(session);
          break;
        case "input":
          this.#handleCombatInput(session, msg);
          break;
        case "rematch_request":
          this.#handleRematchRequest(session);
          break;
        default:
          ws.sendJson({
            type: "error",
            code: "UNKNOWN_PACKET",
            message: `Unsupported action '${msg.type}'.`,
          });
      }
    };

    ws.onPong = () => {
      if (boundSessionId && this.sessions.has(boundSessionId)) {
        this.sessions.get(boundSessionId).lastSeenAt = Date.now();
      }
    };

    ws.onClose = () => {
      if (!boundSessionId) return;
      const session = this.sessions.get(boundSessionId);
      if (!session || session.socket !== ws) return;
      this.#handleSessionDisconnect(session);
    };
  }

  async #handleHello(ws, msg, headerToken) {
    const authResult = await this.authVerifier.verifyToken(msg.idToken || headerToken);
    if (!authResult.ok) {
      ws.sendJson({ type: "auth_error", message: authResult.error });
      ws.close(4001, "Unauthorized");
      return null;
    }

    const uid = authResult.uid;
    const callsign = this.#sanitizeCallsign(msg.callsign);
    const fighterId = normalizeFighterId(msg.fighterId);
    const region = VALID_REGIONS.has(msg.region) ? msg.region : "ASIA_SE";

    // Supersede older stale socket for same UID cleanly
    const existingSid = this.uidToSessionId.get(uid);
    if (existingSid && this.sessions.has(existingSid)) {
      const oldSession = this.sessions.get(existingSid);
      this.#removeFromQueue(oldSession);
      if (oldSession.socket && oldSession.socket !== ws) {
        oldSession.socket.close(4002, "Session replaced by new login");
      }
      this.#cleanupSessionRoomOnReplace(oldSession);
      this.sessions.delete(existingSid);
    }

    const sessionId = `ses_${crypto.randomBytes(12).toString("hex")}`;
    const reconnectToken = crypto.randomBytes(24).toString("hex");
    const session = {
      sessionId,
      reconnectToken,
      uid,
      callsign,
      fighterId,
      region,
      socket: ws,
      connected: true,
      disconnectedAt: null,
      lastSeenAt: Date.now(),
      roomId: null,
    };

    this.sessions.set(sessionId, session);
    this.uidToSessionId.set(uid, sessionId);

    ws.sendJson({
      type: "welcome",
      sessionId,
      reconnectToken,
      uid,
      callsign,
      region,
      message: "Authenticated session ready.",
    });

    this.#sendRoomList(session, region);
    return sessionId;
  }

  async #handleResumeSession(ws, msg, headerToken) {
    const { sessionId, reconnectToken } = msg;
    const session = typeof sessionId === "string" ? this.sessions.get(sessionId) : null;
    if (!session || typeof reconnectToken !== "string") {
      return this.#handleHello(ws, msg, headerToken);
    }

    const tokenBuf = Buffer.from(reconnectToken, "utf8");
    const expectedBuf = Buffer.from(session.reconnectToken, "utf8");
    const tokensMatch =
      tokenBuf.length === expectedBuf.length && crypto.timingSafeEqual(tokenBuf, expectedBuf);

    if (!tokensMatch) {
      ws.sendJson({ type: "auth_error", message: "Invalid reconnect token." });
      ws.close(4001, "Invalid reconnect token");
      return null;
    }

    if (session.socket && session.socket !== ws) {
      session.socket.close(4002, "Resumed on new connection");
    }
    session.socket = ws;
    session.connected = true;
    session.disconnectedAt = null;
    session.lastSeenAt = Date.now();

    ws.sendJson({
      type: "session_resumed",
      sessionId: session.sessionId,
      reconnectToken: session.reconnectToken,
      uid: session.uid,
      message: "Session restored seamlessly.",
    });

    if (session.roomId && this.rooms.has(session.roomId)) {
      const room = this.rooms.get(session.roomId);
      this.#broadcastRoomState(room);
      this.#notifyOpponentConnection(room, session.uid, false);
      if (room.status === "IN_MATCH" && room.sim) {
        ws.sendJson({
          type: "match_snapshot",
          roomId: room.roomId,
          ...room.sim.snapshot(),
        });
      }
    }
    return session.sessionId;
  }

  #handleSessionDisconnect(session) {
    session.connected = false;
    session.disconnectedAt = Date.now();
    session.socket = null;
    this.#removeFromQueue(session);

    const room = session.roomId ? this.rooms.get(session.roomId) : null;
    if (!room) return;

    this.#notifyOpponentConnection(room, session.uid, true);
    this.#broadcastRoomState(room);
  }

  #notifyOpponentConnection(room, uid, isReconnecting) {
    const opp = room.players.find((p) => p.uid !== uid);
    if (!opp) return;
    const oppSession = this.sessions.get(opp.sessionId);
    if (!oppSession?.connected) return;
    oppSession.socket?.sendJson({
      type: "opponent_connection_status",
      roomId: room.roomId,
      reconnecting: isReconnecting,
      graceSec: Math.ceil(RECONNECT_GRACE_MS / 1000),
      message: isReconnecting
        ? `${this.#getPlayerCallsign(room, uid)} disconnected. Waiting up to 20s for reconnect…`
        : `${this.#getPlayerCallsign(room, uid)} reconnected!`,
    });
  }

  #handleMatchmakingJoin(session, msg) {
    if (session.roomId) {
      this.#handleLeaveRoom(session);
    }
    const region = VALID_REGIONS.has(msg.region) ? msg.region : session.region;
    const matchSize = normalizeMatchSize(msg.matchSize);
    const needed = maxPlayersForSize(matchSize);
    const queueKey = `${region}:${matchSize}`;
    session.region = region;
    if (VALID_FIGHTERS.has(msg.fighterId)) session.fighterId = normalizeFighterId(msg.fighterId);
    if (typeof msg.callsign === "string") session.callsign = this.#sanitizeCallsign(msg.callsign);

    this.#removeFromQueue(session);
    const queue = (this.queues.get(queueKey) || []).filter((id) => {
      const s = this.sessions.get(id);
      return Boolean(s && s.connected && !s.roomId && s.uid !== session.uid);
    });

    if (queue.length >= needed - 1) {
      const pickedIds = queue.splice(0, needed - 1);
      this.queues.set(queueKey, queue);
      const pickedSessions = pickedIds.map((id) => this.sessions.get(id)).filter(Boolean);

      const room = this.#createRoomInternal({
        hostSession: pickedSessions[0],
        region,
        isPrivate: true,
        mode: "QUICK_MATCH",
        matchSize,
      });
      for (let i = 1; i < pickedSessions.length; i++) {
        this.#addGuestToRoom(room, pickedSessions[i]);
      }
      this.#addGuestToRoom(room, session);

      room.players.forEach((p) => {
        p.ready = true;
      });
      this.#broadcastRoomState(room);
      this.#startMatchCountdown(room);
      return;
    }

    queue.push(session.sessionId);
    this.queues.set(queueKey, queue);
    session.socket?.sendJson({
      type: "matchmaking_status",
      state: "SEARCHING",
      region,
      matchSize,
      queuePosition: queue.length,
      message: `Searching ${region} (${matchSize}) for real players (${queue.length}/${needed})…`,
    });
  }

  #handleMatchmakingCancel(session) {
    this.#removeFromQueue(session);
    session.socket?.sendJson({
      type: "matchmaking_status",
      state: "IDLE",
      region: session.region,
      message: "Matchmaking cancelled.",
    });
  }

  #handleCreateRoom(session, msg) {
    if (session.roomId) {
      this.#handleLeaveRoom(session);
    }
    this.#removeFromQueue(session);

    const region = VALID_REGIONS.has(msg.region) ? msg.region : session.region;
    session.region = region;
    if (VALID_FIGHTERS.has(msg.fighterId)) session.fighterId = normalizeFighterId(msg.fighterId);
    if (typeof msg.callsign === "string") session.callsign = this.#sanitizeCallsign(msg.callsign);

    const isPrivate = Boolean(msg.isPrivate);
    const matchSize = normalizeMatchSize(msg.matchSize);
    const room = this.#createRoomInternal({
      hostSession: session,
      region,
      isPrivate,
      mode: "CUSTOM_ROOM",
      matchSize,
    });

    this.#broadcastRoomState(room);
    if (!isPrivate) this.#broadcastOpenRoomList(region);
  }

  #handleJoinRoom(session, msg) {
    const rawCode = typeof msg.roomCode === "string" ? msg.roomCode.trim().toUpperCase() : "";
    const rawRoomId = typeof msg.roomId === "string" ? msg.roomId.trim() : "";

    const targetRoomId = rawRoomId || this.codeToRoomId.get(rawCode);
    const room = targetRoomId ? this.rooms.get(targetRoomId) : null;

    if (!room) {
      session.socket?.sendJson({
        type: "error",
        code: "ROOM_NOT_FOUND",
        message: "Room not found or has already closed.",
      });
      return;
    }
    if (room.status !== "WAITING" || room.players.length >= room.maxPlayers) {
      session.socket?.sendJson({
        type: "error",
        code: "ROOM_FULL",
        message: `This room already has ${room.maxPlayers} players or is already in battle.`,
      });
      return;
    }
    if (room.players.some((p) => p.uid === session.uid)) {
      session.socket?.sendJson({
        type: "error",
        code: "ALREADY_IN_ROOM",
        message: "You cannot join your own room.",
      });
      return;
    }

    if (session.roomId) {
      this.#handleLeaveRoom(session);
    }
    this.#removeFromQueue(session);

    if (VALID_FIGHTERS.has(msg.fighterId)) session.fighterId = normalizeFighterId(msg.fighterId);
    if (typeof msg.callsign === "string") session.callsign = this.#sanitizeCallsign(msg.callsign);

    this.#addGuestToRoom(room, session);
    this.#broadcastRoomState(room);
    this.#broadcastOpenRoomList(room.region);
  }

  #handleListRooms(session, msg) {
    const region = VALID_REGIONS.has(msg.region) ? msg.region : session.region;
    this.#sendRoomList(session, region);
  }

  #handleSetReady(session, msg) {
    const room = session.roomId ? this.rooms.get(session.roomId) : null;
    if (!room) return;
    if (room.status !== "WAITING" && room.status !== "READY") return;
    const player = room.players.find((p) => p.sessionId === session.sessionId);
    if (!player) return;

    player.ready = Boolean(msg.ready);
    this.#broadcastRoomState(room);

    if (room.players.length === room.maxPlayers && room.players.every((p) => p.ready)) {
      this.#startMatchCountdown(room);
    }
  }

  #handleSetFighter(session, msg) {
    if (!VALID_FIGHTERS.has(msg.fighterId)) return;
    const canonicalFighter = normalizeFighterId(msg.fighterId);
    session.fighterId = canonicalFighter;
    const room = session.roomId ? this.rooms.get(session.roomId) : null;
    if (!room || room.status === "IN_MATCH" || room.status === "STARTING") return;
    const player = room.players.find((p) => p.sessionId === session.sessionId);
    if (!player) return;
    player.fighterId = canonicalFighter;
    this.#broadcastRoomState(room);
  }

  #handleLeaveRoom(session) {
    const room = session.roomId ? this.rooms.get(session.roomId) : null;
    session.roomId = null;
    if (!room) return;

    const leavingPlayer = room.players.find((p) => p.sessionId === session.sessionId);
    const remainingPlayer = room.players.find((p) => p.sessionId !== session.sessionId);
    const wasInBattle = room.status === "IN_MATCH" || room.status === "STARTING";

    if (wasInBattle) {
      this.#stopRoomLoop(room);
      if (remainingPlayer) {
        this.#finishRoomMatch(room, {
          winnerSlot: remainingPlayer.slot,
          reason: "OPPONENT_FORFEIT",
        });
      }
    }

    room.players = room.players.filter((p) => p.sessionId !== session.sessionId);

    if (room.players.length === 0) {
      this.#destroyRoom(room);
    } else if (wasInBattle) {
      room.status = "RESULTS";
      room.hostUid = room.players[0].uid;
      this.#broadcastRoomState(room);
    } else {
      room.status = "WAITING";
      room.players[0].slot = 1;
      room.players[0].ready = false;
      room.players[0].wantsRematch = false;
      room.hostUid = room.players[0].uid;
      this.#broadcastRoomState(room);
    }

    session.socket?.sendJson({ type: "room_left", roomId: room.roomId });
    if (leavingPlayer && !room.isPrivate) {
      this.#broadcastOpenRoomList(room.region);
    }
  }

  #handleCombatInput(session, msg) {
    const room = session.roomId ? this.rooms.get(session.roomId) : null;
    if (!room || room.status !== "IN_MATCH" || !room.sim) return;
    const player = room.players.find((p) => p.sessionId === session.sessionId);
    if (!player) return;
    room.sim.sanitizeInput(player.slot, msg);
  }

  #handleRematchRequest(session) {
    const room = session.roomId ? this.rooms.get(session.roomId) : null;
    if (!room || room.status !== "RESULTS") return;
    const player = room.players.find((p) => p.sessionId === session.sessionId);
    if (!player) return;

    player.wantsRematch = true;
    this.#broadcastRoomState(room);

    if (room.players.length === room.maxPlayers && room.players.every((p) => p.wantsRematch)) {
      room.players.forEach((p) => {
        p.wantsRematch = false;
        p.ready = true;
      });
      this.#startMatchCountdown(room);
    }
  }

  #createRoomInternal({ hostSession, region, isPrivate, mode, matchSize = "1V1" }) {
    const resolvedSize = normalizeMatchSize(matchSize);
    const maxPlayers = maxPlayersForSize(resolvedSize);
    const roomId = `room_${crypto.randomBytes(6).toString("hex")}`;
    let roomCode;
    do {
      roomCode = Array.from({ length: 6 }, () =>
        ROOM_CODE_ALPHABET[crypto.randomInt(ROOM_CODE_ALPHABET.length)],
      ).join("");
    } while (this.codeToRoomId.has(roomCode));

    const room = {
      roomId,
      roomCode,
      region,
      isPrivate,
      mode,
      matchSize: resolvedSize,
      maxPlayers,
      status: "WAITING",
      hostUid: hostSession.uid,
      createdAt: Date.now(),
      countdownSec: 0,
      countdownTimer: null,
      simTimer: null,
      sim: null,
      players: [
        {
          slot: 1,
          team: 1,
          sessionId: hostSession.sessionId,
          uid: hostSession.uid,
          callsign: hostSession.callsign,
          fighterId: hostSession.fighterId,
          ready: false,
          wantsRematch: false,
        },
      ],
    };

    hostSession.roomId = roomId;
    this.rooms.set(roomId, room);
    this.codeToRoomId.set(roomCode, roomId);
    return room;
  }

  #addGuestToRoom(room, guestSession) {
    guestSession.roomId = room.roomId;
    const usedSlots = new Set(room.players.map((p) => p.slot));
    let nextSlot = 1;
    while (usedSlots.has(nextSlot)) nextSlot++;
    const team = room.matchSize === "2V2" ? (nextSlot <= 2 ? 1 : 2) : (nextSlot === 1 ? 1 : 2);
    room.players.push({
      slot: nextSlot,
      team,
      sessionId: guestSession.sessionId,
      uid: guestSession.uid,
      callsign: guestSession.callsign,
      fighterId: guestSession.fighterId,
      ready: false,
      wantsRematch: false,
    });
    room.status = room.players.length >= room.maxPlayers ? "READY" : "WAITING";
  }

  #startMatchCountdown(room) {
    if (room.status === "STARTING" || room.status === "IN_MATCH") return;
    this.#stopRoomLoop(room);
    room.status = "STARTING";
    room.countdownSec = COUNTDOWN_SEC;

    const emitTick = () => {
      this.#broadcastToRoom(room, {
        type: "match_starting",
        roomId: room.roomId,
        countdownSec: room.countdownSec,
        players: this.#serializeRoomPlayers(room),
      });
    };
    emitTick();

    room.countdownTimer = setInterval(() => {
      if (room.players.length < room.maxPlayers) {
        this.#stopRoomLoop(room);
        room.status = "WAITING";
        this.#broadcastRoomState(room);
        return;
      }
      room.countdownSec -= 1;
      if (room.countdownSec <= 0) {
        clearInterval(room.countdownTimer);
        room.countdownTimer = null;
        this.#beginAuthoritativeMatch(room);
      } else {
        emitTick();
      }
    }, 1000);
  }

  #beginAuthoritativeMatch(room) {
    room.status = "IN_MATCH";
    if (room.matchSize === "2V2") {
      room.sim = new TeamArenaMatchSim(room.players);
    } else {
      const p1 = room.players.find((p) => p.slot === 1);
      const p2 = room.players.find((p) => p.slot === 2);
      room.sim = new ArenaMatchSim(p1?.fighterId || "kairo", p2?.fighterId || "ryujin");
    }
    this.#broadcastToRoom(room, {
      type: "match_started",
      roomId: room.roomId,
      matchSize: room.matchSize,
      players: this.#serializeRoomPlayers(room),
      snapshot: room.sim.snapshot(),
    });

    let lastStepAt = Date.now();
    room.simTimer = setInterval(() => {
      if (room.status !== "IN_MATCH" || !room.sim) return;
      const now = Date.now();
      const dt = (now - lastStepAt) / 1000;
      lastStepAt = now;

      // Pause combat physics briefly if one combatant is inside a reconnect grace window
      const anyReconnecting = room.players.some((p) => {
        const s = this.sessions.get(p.sessionId);
        return !s || !s.connected;
      });
      if (anyReconnecting) return;

      room.sim.step(dt);
      const snap = room.sim.snapshot();
      this.#broadcastToRoom(room, {
        type: "match_snapshot",
        roomId: room.roomId,
        ...snap,
      });

      if (snap.matchPhase !== "FIGHTING") {
        this.#stopRoomLoop(room);
        this.#finishRoomMatch(room, {
          winnerSlot: snap.winnerSlot,
          reason: snap.finishReason || "KO",
        });
      }
    }, SIM_TICK_MS);
  }

  #finishRoomMatch(room, { winnerSlot, reason }) {
    room.status = "RESULTS";
    const p1 = room.players.find((p) => p.slot === 1);
    const p2 = room.players.find((p) => p.slot === 2);
    const winnerPlayer = room.players.find((p) => p.slot === winnerSlot) || null;
    const snap = room.sim ? room.sim.snapshot() : null;

    this.#broadcastToRoom(room, {
      type: "match_results",
      roomId: room.roomId,
      matchSize: room.matchSize,
      winnerSlot,
      winnerTeam: snap?.winnerTeam || (winnerPlayer ? winnerPlayer.team : 0),
      winnerUid: winnerPlayer ? winnerPlayer.uid : null,
      winnerCallsign: winnerPlayer ? winnerPlayer.callsign : null,
      reason,
      durationSec: snap ? snap.elapsedSec : 0,
      p1Hp: snap ? snap.p1.hp : 0,
      p2Hp: snap ? snap.p2.hp : 0,
      p1MaxCombo: snap ? snap.p1.maxCombo : 0,
      p2MaxCombo: snap ? snap.p2.maxCombo : 0,
      p1Uid: p1?.uid || null,
      p2Uid: p2?.uid || null,
    });
    this.#broadcastRoomState(room);
  }

  #tickMaintenance() {
    const now = Date.now();
    for (const session of Array.from(this.sessions.values())) {
      if (session.connected) {
        if (now - session.lastSeenAt > STALE_SOCKET_MS) {
          session.socket?.close(4003, "Heartbeat timeout");
          this.#handleSessionDisconnect(session);
        }
        continue;
      }

      if (session.disconnectedAt && now - session.disconnectedAt >= RECONNECT_GRACE_MS) {
        // Reconnection window expired -> clean up session & forfeit active match
        this.#removeFromQueue(session);
        this.#handleLeaveRoom(session);
        this.sessions.delete(session.sessionId);
        if (this.uidToSessionId.get(session.uid) === session.sessionId) {
          this.uidToSessionId.delete(session.uid);
        }
      }
    }

    // Prune any disconnected or already-matched sessions from matchmaking queues
    for (const [region, queue] of this.queues.entries()) {
      const cleaned = queue.filter((id) => {
        const s = this.sessions.get(id);
        return Boolean(s && s.connected && !s.roomId);
      });
      if (cleaned.length !== queue.length) {
        this.queues.set(region, cleaned);
      }
    }
  }

  #cleanupSessionRoomOnReplace(session) {
    if (!session.roomId) return;
    this.#handleLeaveRoom(session);
  }

  #stopRoomLoop(room) {
    if (room.countdownTimer) {
      clearInterval(room.countdownTimer);
      room.countdownTimer = null;
    }
    if (room.simTimer) {
      clearInterval(room.simTimer);
      room.simTimer = null;
    }
  }

  #destroyRoom(room) {
    this.#stopRoomLoop(room);
    this.rooms.delete(room.roomId);
    this.codeToRoomId.delete(room.roomCode);
  }

  #removeFromQueue(session) {
    for (const [region, queue] of this.queues.entries()) {
      const next = queue.filter((id) => id !== session.sessionId);
      this.queues.set(region, next);
    }
  }

  #serializeRoomPlayers(room) {
    return room.players.map((p) => {
      const s = this.sessions.get(p.sessionId);
      return {
        slot: p.slot,
        team: p.team || (p.slot <= 1 ? 1 : 2),
        uid: p.uid,
        callsign: p.callsign,
        fighterId: p.fighterId,
        ready: p.ready,
        wantsRematch: p.wantsRematch,
        connected: Boolean(s && s.connected),
      };
    });
  }

  #broadcastRoomState(room) {
    this.#broadcastToRoom(room, {
      type: "room_state",
      roomId: room.roomId,
      roomCode: room.roomCode,
      region: room.region,
      mode: room.mode,
      matchSize: room.matchSize,
      maxPlayers: room.maxPlayers,
      isPrivate: room.isPrivate,
      status: room.status,
      hostUid: room.hostUid,
      players: this.#serializeRoomPlayers(room),
    });
  }

  #broadcastToRoom(room, payload) {
    for (const p of room.players) {
      const s = this.sessions.get(p.sessionId);
      if (s?.connected) {
        s.socket?.sendJson(payload);
      }
    }
  }

  #sendRoomList(session, region) {
    const publicRooms = [];
    for (const room of this.rooms.values()) {
      if (room.region === region && !room.isPrivate && room.status === "WAITING" && room.players.length < room.maxPlayers) {
        publicRooms.push({
          roomId: room.roomId,
          roomCode: room.roomCode,
          region: room.region,
          matchSize: room.matchSize,
          playerCount: room.players.length,
          maxPlayers: room.maxPlayers,
          hostCallsign: room.players[0].callsign,
          hostFighterId: room.players[0].fighterId,
          createdAt: room.createdAt,
        });
      }
    }
    session.socket?.sendJson({
      type: "room_list",
      region,
      rooms: publicRooms,
    });
  }

  #broadcastOpenRoomList(region) {
    for (const s of this.sessions.values()) {
      if (s.connected && s.region === region && !s.roomId) {
        this.#sendRoomList(s, region);
      }
    }
  }

  #getPlayerCallsign(room, uid) {
    return room.players.find((p) => p.uid === uid)?.callsign || "Opponent";
  }

  #sanitizeCallsign(raw) {
    if (typeof raw !== "string") return "StrikerZero";
    const clean = raw.replace(/[\x00-\x1F\x7F]/g, "").trim().slice(0, 18);
    return clean || "StrikerZero";
  }
}
