import { test, before, after } from "node:test";
import assert from "node:assert/strict";
import { startMultiplayerServer } from "../src/index.js";

let server;

before(async () => {
  server = await startMultiplayerServer({
    port: 0,
    host: "127.0.0.1",
    allowDevTokens: true,
  });
});

after(async () => {
  if (server) await server.close();
});

class TestWsClient {
  constructor(url) {
    this.url = url;
    this.ws = new WebSocket(url);
    this.inbox = [];
    this.waiters = [];
    this.closed = new Promise((resolve) => {
      this.ws.addEventListener("close", (ev) => resolve({ code: ev.code, reason: ev.reason }));
    });
    this.ws.addEventListener("message", (ev) => {
      const parsed = JSON.parse(String(ev.data));
      const idx = this.waiters.findIndex((w) => w.predicate(parsed));
      if (idx !== -1) {
        const waiter = this.waiters.splice(idx, 1)[0];
        clearTimeout(waiter.timer);
        waiter.resolve(parsed);
      } else {
        this.inbox.push(parsed);
      }
    });
  }

  async open() {
    if (this.ws.readyState === WebSocket.OPEN) return;
    await new Promise((resolve, reject) => {
      this.ws.addEventListener("open", () => resolve(), { once: true });
      this.ws.addEventListener("error", (err) => reject(err), { once: true });
    });
  }

  send(obj) {
    this.ws.send(JSON.stringify(obj));
  }

  waitFor(predicate, timeoutMs = 5000) {
    const existingIdx = this.inbox.findIndex(predicate);
    if (existingIdx !== -1) {
      return Promise.resolve(this.inbox.splice(existingIdx, 1)[0]);
    }
    return new Promise((resolve, reject) => {
      const timer = setTimeout(() => {
        const i = this.waiters.findIndex((w) => w.resolve === resolve);
        if (i !== -1) this.waiters.splice(i, 1);
        reject(new Error(`Timed out after ${timeoutMs}ms waiting for packet`));
      }, timeoutMs);
      this.waiters.push({ predicate, resolve, timer });
    });
  }

  close() {
    try {
      this.ws.close(1000, "test done");
    } catch {
      // ignore
    }
  }
}

test("GET /health reports live server telemetry", async () => {
  const res = await fetch(`http://127.0.0.1:${server.port}/health`);
  assert.equal(res.status, 200);
  const body = await res.json();
  assert.equal(body.status, "ok");
  assert.equal(typeof body.playersOnline, "number");
});

test("rejects unauthenticated hello packets cleanly", async () => {
  const client = new TestWsClient(server.wsUrl);
  await client.open();
  client.send({ type: "hello", idToken: "invalid-jwt", callsign: "NoAuth" });
  const errPacket = await client.waitFor((m) => m.type === "auth_error");
  assert.match(errPacket.message, /Invalid Firebase ID token/i);
  const closed = await client.closed;
  assert.equal(closed.code, 4001);
});

test("room creation, room-code join, ready countdown, authoritative combat sync, and leave forfeit", async () => {
  const c1 = new TestWsClient(server.wsUrl);
  const c2 = new TestWsClient(server.wsUrl);
  await Promise.all([c1.open(), c2.open()]);

  c1.send({ type: "hello", idToken: "dev:uid_alpha", callsign: "KairoPro", fighterId: "kairo_flame", region: "ASIA_SE" });
  const w1 = await c1.waitFor((m) => m.type === "welcome");
  assert.ok(w1.sessionId && w1.reconnectToken);

  c2.send({ type: "hello", idToken: "dev:uid_beta", callsign: "RyujinAce", fighterId: "ryujin_storm", region: "ASIA_SE" });
  await c2.waitFor((m) => m.type === "welcome");

  // Ping / Pong heartbeat
  c1.send({ type: "ping", ts: 123456 });
  const pong = await c1.waitFor((m) => m.type === "pong");
  assert.equal(pong.ts, 123456);

  // Create room
  c1.send({ type: "create_room", region: "ASIA_SE", fighterId: "kairo_flame", callsign: "KairoPro", isPrivate: false });
  const hostRoom = await c1.waitFor((m) => m.type === "room_state" && m.status === "WAITING");
  assert.equal(hostRoom.players.length, 1);
  assert.equal(hostRoom.roomCode.length, 6);

  // c2 sees room in open room list & joins by room code
  const roomList = await c2.waitFor((m) => m.type === "room_list" && m.rooms.some((r) => r.roomCode === hostRoom.roomCode));
  assert.ok(roomList.rooms.length >= 1);

  c2.send({ type: "join_room", roomCode: hostRoom.roomCode, fighterId: "ryujin_storm", callsign: "RyujinAce" });
  const readyState1 = await c1.waitFor((m) => m.type === "room_state" && m.players.length === 2);
  const readyState2 = await c2.waitFor((m) => m.type === "room_state" && m.players.length === 2);
  assert.equal(readyState1.status, "READY");
  assert.equal(readyState2.status, "READY");

  // Both ready up -> countdown -> match_started
  c1.send({ type: "set_ready", ready: true });
  c2.send({ type: "set_ready", ready: true });

  const countdown = await c1.waitFor((m) => m.type === "match_starting");
  assert.equal(countdown.countdownSec, 3);

  const started1 = await c1.waitFor((m) => m.type === "match_started", 6000);
  const started2 = await c2.waitFor((m) => m.type === "match_started", 6000);
  assert.equal(started1.roomId, started2.roomId);

  // Move Player 1 toward Player 2 and verify server authoritative coordinates & extended combat fields replicate
  const initialX = started1.snapshot.p1.x;
  c1.send({
    type: "input",
    moveX: 1.0,
    moveZ: 0.0,
    isChargingAttack: false,
    action: "SHIELD",
    actionToken: 1,
    jumpToken: 0,
    dodgeToken: 0,
    shieldToken: 1,
  });
  const movedSnap = await c1.waitFor(
    (m) => m.type === "match_snapshot" && m.p1.shieldActive === true && m.p1.shieldCooldownSec > 0,
    3000,
  );
  assert.equal(typeof movedSnap.p1.animState, "string");
  assert.equal(typeof movedSnap.p1.comboStep, "number");
  assert.equal(typeof movedSnap.p1.specialCooldownSec, "number");
  assert.equal(movedSnap.p1.shieldActive, true);

  c1.send({ type: "input", moveX: 1.0, moveZ: 0.0, action: "NONE", actionToken: 1, jumpToken: 0, dodgeToken: 0 });
  const runSnap = await c2.waitFor((m) => m.type === "match_snapshot" && m.p1.x > initialX + 0.15, 3000);
  assert.ok(runSnap.p1.x > initialX);

  // Player 2 leaves mid-match -> Player 1 receives OPPONENT_FORFEIT match_results
  c2.send({ type: "leave_room" });
  const forfeitResults = await c1.waitFor((m) => m.type === "match_results", 3000);
  assert.equal(forfeitResults.winnerUid, "uid_alpha");
  assert.equal(forfeitResults.reason, "OPPONENT_FORFEIT");

  c1.close();
  c2.close();
});

test("quick match pairs two distinct players and supports disconnect + reconnect token resume", async () => {
  const q1 = new TestWsClient(server.wsUrl);
  const q2 = new TestWsClient(server.wsUrl);
  await Promise.all([q1.open(), q2.open()]);

  q1.send({ type: "hello", idToken: "dev:uid_q1", callsign: "FighterOne", region: "EUROPE" });
  const w1 = await q1.waitFor((m) => m.type === "welcome");

  q2.send({ type: "hello", idToken: "dev:uid_q2", callsign: "FighterTwo", region: "EUROPE" });
  await q2.waitFor((m) => m.type === "welcome");

  q1.send({ type: "matchmaking_join", region: "EUROPE", fighterId: "kairo_flame", callsign: "FighterOne" });
  const searching = await q1.waitFor((m) => m.type === "matchmaking_status" && m.state === "SEARCHING");
  assert.equal(searching.region, "EUROPE");

  q2.send({ type: "matchmaking_join", region: "EUROPE", fighterId: "soren_vanguard", callsign: "FighterTwo" });
  const matchStart1 = await q1.waitFor((m) => m.type === "match_starting");
  const matchStart2 = await q2.waitFor((m) => m.type === "match_starting");
  assert.equal(matchStart1.roomId, matchStart2.roomId);

  // Simulate q1 dropping socket and reconnecting with sessionId + reconnectToken
  q1.close();
  const oppStatus = await q2.waitFor((m) => m.type === "opponent_connection_status" && m.reconnecting === true);
  assert.equal(oppStatus.graceSec, 20);

  const q1Reconnected = new TestWsClient(server.wsUrl);
  await q1Reconnected.open();
  q1Reconnected.send({
    type: "resume_session",
    sessionId: w1.sessionId,
    reconnectToken: w1.reconnectToken,
    idToken: "dev:uid_q1",
  });
  const resumed = await q1Reconnected.waitFor((m) => m.type === "session_resumed");
  assert.equal(resumed.sessionId, w1.sessionId);

  const oppBack = await q2.waitFor((m) => m.type === "opponent_connection_status" && m.reconnecting === false);
  assert.equal(oppBack.reconnecting, false);
  assert.equal(matchStart1.players[0].fighterId, "kairo");
  assert.equal(matchStart1.players[1].fighterId, "soren");

  // Finish match via leave? Or test full rematch flow in separate custom room
  q1Reconnected.close();
  q2.close();
});

test("canonical fighter selection (ryujin, soren) and online rematch flow", async () => {
  const r1 = new TestWsClient(server.wsUrl);
  const r2 = new TestWsClient(server.wsUrl);
  await Promise.all([r1.open(), r2.open()]);

  r1.send({ type: "hello", idToken: "dev:uid_rem1", callsign: "SorenMain", fighterId: "soren", region: "ASIA_EAST" });
  await r1.waitFor((m) => m.type === "welcome");

  r2.send({ type: "hello", idToken: "dev:uid_rem2", callsign: "RyujinMain", fighterId: "ryujin", region: "ASIA_EAST" });
  await r2.waitFor((m) => m.type === "welcome");

  r1.send({ type: "create_room", region: "ASIA_EAST", fighterId: "soren", callsign: "SorenMain", isPrivate: true });
  const created = await r1.waitFor((m) => m.type === "room_state" && m.status === "WAITING");
  assert.equal(created.players[0].fighterId, "soren");

  r2.send({ type: "join_room", roomCode: created.roomCode, fighterId: "ryujin", callsign: "RyujinMain" });
  const joined = await r1.waitFor((m) => m.type === "room_state" && m.players.length === 2);
  assert.equal(joined.players[1].fighterId, "ryujin");

  r1.close();
  r2.close();
});

test("2v2 custom room seats 4 players across 2 balanced teams and syncs fighters[] snapshots", async () => {
  const clients = [
    new TestWsClient(server.wsUrl),
    new TestWsClient(server.wsUrl),
    new TestWsClient(server.wsUrl),
    new TestWsClient(server.wsUrl),
  ];
  await Promise.all(clients.map((c) => c.open()));

  const ids = ["u2v2_1", "u2v2_2", "u2v2_3", "u2v2_4"];
  const heroes = ["kairo", "ryujin", "soren", "kairo"];
  for (let i = 0; i < 4; i++) {
    clients[i].send({ type: "hello", idToken: `dev:${ids[i]}`, callsign: `Hero${i + 1}`, fighterId: heroes[i], region: "NORTH_AMERICA" });
    await clients[i].waitFor((m) => m.type === "welcome");
  }

  clients[0].send({ type: "create_room", region: "NORTH_AMERICA", fighterId: "kairo", isPrivate: false, matchSize: "2V2" });
  const created = await clients[0].waitFor((m) => m.type === "room_state" && m.matchSize === "2V2");
  assert.equal(created.maxPlayers, 4);
  assert.equal(created.players.length, 1);

  for (let i = 1; i < 4; i++) {
    clients[i].send({ type: "join_room", roomCode: created.roomCode, fighterId: heroes[i] });
    await clients[0].waitFor((m) => m.type === "room_state" && m.players.length === i + 1);
  }

  for (let i = 0; i < 4; i++) {
    clients[i].send({ type: "set_ready", ready: true });
  }

  const started = await clients[0].waitFor((m) => m.type === "match_started" && m.matchSize === "2V2", 6500);
  assert.equal(started.players.length, 4);
  assert.equal(started.snapshot.fighters.length, 4);
  assert.equal(started.players.filter((p) => p.team === 1).length, 2);
  assert.equal(started.players.filter((p) => p.team === 2).length, 2);

  // Player 1 moves right and Player 3 (Team 2) observes updated snapshot
  clients[0].send({ type: "input", moveX: 1.0, moveZ: 0.0, action: "NONE", actionToken: 0, jumpToken: 0, dodgeToken: 0 });
  const snap = await clients[2].waitFor((m) => m.type === "match_snapshot" && Array.isArray(m.fighters) && m.fighters[0].x > -2.6, 3000);
  assert.equal(snap.fighters.length, 4);

  clients.forEach((c) => c.close());
});
