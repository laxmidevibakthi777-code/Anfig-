const { test, before, after, beforeEach } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails,
} = require("@firebase/rules-unit-testing");

const PROJECT_ID = "gen-lang-client-0072261309";
const RULES = fs.readFileSync("firestore.rules", "utf8");

let testEnv;

function nowTs() {
  return new Date(Date.now() - 1000);
}

function futureTs() {
  return new Date(Date.now() + 3600 * 1000);
}

function validProfile(uid, overrides = {}) {
  const ts = nowTs();
  return {
    userId: uid,
    callsign: "StrikerZero",
    region: "ASIA_SE",
    selectedFighterId: "kazuya_ren",
    wins: 0,
    losses: 0,
    rating: 1000,
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

function validLobby(hostUid, overrides = {}) {
  const ts = nowTs();
  return {
    hostUid,
    hostCallsign: "StrikerZero",
    hostFighterId: "kazuya_ren",
    region: "ASIA_SE",
    status: "WAITING",
    guestUid: null,
    guestCallsign: null,
    guestFighterId: null,
    memberUids: [hostUid],
    serverEndpoint: "",
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

before(async () => {
  const [host, port] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules: RULES,
      host,
      port: Number(port),
    },
  });
});

beforeEach(async () => {
  await testEnv.clearFirestore();
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

test("unauthenticated users cannot read or write profiles or lobbies", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc("u1").get());
  await assertFails(unauth.collection("users").doc("u1").set(validProfile("u1")));
  await assertFails(unauth.collection("lobbies").where("status", "==", "WAITING").get());
  await assertFails(unauth.collection("lobbies").doc("lob1").set(validLobby("u1")));
});

test("profile owner can create, read, update allowed fields, and delete own profile", async () => {
  const alice = testEnv.authenticatedContext("alice").firestore();
  const ref = alice.collection("users").doc("alice");

  await assertSucceeds(ref.set(validProfile("alice")));
  await assertSucceeds(ref.get());
  await assertSucceeds(
    ref.update({
      callsign: "CrimsonBlade",
      region: "ASIA_EAST",
      selectedFighterId: "yuki_shiro",
      updatedAt: nowTs(),
    })
  );
  await assertSucceeds(ref.delete());
});

test("profile blocks cross-user access, list, ghost fields, future timestamps, and stat tampering", async () => {
  const alice = testEnv.authenticatedContext("alice").firestore();
  const bob = testEnv.authenticatedContext("bob").firestore();
  const aliceRef = alice.collection("users").doc("alice");

  await assertSucceeds(aliceRef.set(validProfile("alice")));
  await assertFails(bob.collection("users").doc("alice").get());
  await assertFails(bob.collection("users").doc("alice").update({ callsign: "Hacked", updatedAt: nowTs() }));
  await assertFails(alice.collection("users").get());
  await assertFails(aliceRef.update({ wins: 99, updatedAt: nowTs() }));
  await assertFails(aliceRef.update({ rating: 9999, updatedAt: nowTs() }));
  await assertFails(aliceRef.update({ extraField: true, updatedAt: nowTs() }));
  await assertFails(alice.collection("users").doc("alice").set(validProfile("bob")));
  await assertFails(alice.collection("users").doc("bad id!").set(validProfile("bad id!")));
  await assertFails(
    bob.collection("users").doc("bob").set(validProfile("bob", { wins: 10 }))
  );
  await assertFails(
    bob.collection("users").doc("bob").set(validProfile("bob", { createdAt: futureTs(), updatedAt: futureTs() }))
  );
});

test("lobby lifecycle: create, query open lobbies, join, update endpoint, cancel, delete", async () => {
  const alice = testEnv.authenticatedContext("alice").firestore();
  const bob = testEnv.authenticatedContext("bob").firestore();
  const charlie = testEnv.authenticatedContext("charlie").firestore();
  const lobbyRefAlice = alice.collection("lobbies").doc("lobby_01");
  const lobbyRefBob = bob.collection("lobbies").doc("lobby_01");

  // Create
  await assertSucceeds(
    lobbyRefAlice.set(validLobby("alice", { serverEndpoint: "wss://game.example.com/ws" }))
  );

  // Open lobby list query matches rule
  await assertSucceeds(
    bob.collection("lobbies").where("status", "==", "WAITING").where("region", "==", "ASIA_SE").get()
  );

  // Blanket unfiltered list fails
  await assertFails(bob.collection("lobbies").get());

  // Host cannot join own lobby
  await assertFails(
    lobbyRefAlice.update({
      guestUid: "alice",
      guestCallsign: "Self",
      guestFighterId: "yuki_shiro",
      memberUids: ["alice", "alice"],
      status: "MATCHED",
      updatedAt: nowTs(),
    })
  );

  // Bob joins lobby
  await assertSucceeds(
    lobbyRefBob.update({
      guestUid: "bob",
      guestCallsign: "FrostZero",
      guestFighterId: "yuki_shiro",
      memberUids: ["alice", "bob"],
      status: "MATCHED",
      updatedAt: nowTs(),
    })
  );

  // Charlie cannot read or tamper with MATCHED lobby
  await assertFails(charlie.collection("lobbies").doc("lobby_01").get());
  await assertFails(
    charlie.collection("lobbies").doc("lobby_01").update({
      status: "CANCELLED",
      updatedAt: nowTs(),
    })
  );

  // My lobbies query succeeds for participant
  await assertSucceeds(
    bob.collection("lobbies").where("memberUids", "array-contains", "bob").get()
  );

  // Host updates wss endpoint on matched lobby
  await assertSucceeds(
    lobbyRefAlice.update({
      serverEndpoint: "wss://tokyo.example.com:8443/arena",
      updatedAt: nowTs(),
    })
  );

  // Reject insecure ws:// endpoint
  await assertFails(
    lobbyRefAlice.update({
      serverEndpoint: "ws://insecure.example.com/arena",
      updatedAt: nowTs(),
    })
  );

  // Participant cancels MATCHED lobby
  await assertSucceeds(
    lobbyRefBob.update({
      status: "CANCELLED",
      updatedAt: nowTs(),
    })
  );

  // Terminal state lock: cannot reopen cancelled lobby
  await assertFails(
    lobbyRefAlice.update({
      status: "WAITING",
      updatedAt: nowTs(),
    })
  );

  // Host can delete cancelled lobby
  await assertSucceeds(lobbyRefAlice.delete());
});

test("lobby create rejects malformed IDs, wrong hostUid, and invalid fighter/region", async () => {
  const alice = testEnv.authenticatedContext("alice").firestore();
  await assertFails(alice.collection("lobbies").doc("bad id!").set(validLobby("alice")));
  await assertFails(alice.collection("lobbies").doc("spoof_1").set(validLobby("bob")));
  await assertFails(alice.collection("lobbies").doc("reg_1").set(validLobby("alice", { region: "MARS" })));
  await assertFails(alice.collection("lobbies").doc("fgt_1").set(validLobby("alice", { hostFighterId: "unknown" })));
  await assertFails(alice.collection("lobbies").doc("ws_1").set(validLobby("alice", { serverEndpoint: "http://evil.com" })));
  await assertFails(alice.collection("lobbies").doc("ghost_1").set(validLobby("alice", { injected: 1 })));
});
