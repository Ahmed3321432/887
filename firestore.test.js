const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_1";
const BOB_UID = "bob_uid_2";
const CHARLIE_UID = "charlie_uid_3";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validSlot(uid, callsign, team = "ALPHA") {
  return {
    uid,
    callsign,
    team,
    ready: false,
    alive: true,
    hp: 100,
    armor: 0,
    credits: 800,
    weaponId: "PISTOL",
    kills: 0,
    deaths: 0,
    streak: 0,
    posX: -12.0,
    posZ: 0.0,
    yaw: 0.0,
    lastShotSeq: 0,
    lastShotHitUid: "",
  };
}

function validRoom(hostId, callsign, now) {
  return {
    hostId,
    roomName: "Dust Sector Match",
    status: "WAITING",
    currentRound: 1,
    alphaScore: 0,
    bravoScore: 0,
    phaseEndsAtMs: 0,
    lastRoundWinner: "",
    lastRoundReason: "",
    memberUids: [hostId],
    players: {
      [hostId]: validSlot(hostId, callsign, "ALPHA"),
    },
    createdAt: now,
    updatedAt: now,
  };
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated users cannot read or write profiles, history, or rooms", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const past = new Date(Date.now() - 2000);
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("rooms").doc("K7M9P2").get());
  await assertFails(
    unauthDb.collection("rooms").doc("K7M9P2").set(validRoom(ALICE_UID, "Alice", past))
  );
});

test("User profile & match history enforce strict owner isolation and validation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      callsign: "Viper01",
      matchesPlayed: 0,
      matchesWon: 0,
      totalKills: 0,
      totalDeaths: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Partial update preserving createdAt succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      matchesPlayed: 1,
      matchesWon: 1,
      totalKills: 12,
      totalDeaths: 4,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Cross-user read/write fails
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({ callsign: "Hacked" })
  );

  // Match history create + scoped list succeed for owner, fail for Bob
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("matchHistory")
      .doc("match_1")
      .set({
        userId: ALICE_UID,
        roomCode: "BOT5V5",
        mode: "BOT_MATCH",
        alphaScore: 7,
        bravoScore: 4,
        playerTeam: "ALPHA",
        won: true,
        kills: 12,
        deaths: 4,
        finalCredits: 4200,
        createdAt: created,
      })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("matchHistory").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("matchHistory").get()
  );

  // Reject ghost ID field
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("matchHistory")
      .doc("match_bad")
      .set({
        id: "match_bad",
        userId: ALICE_UID,
        roomCode: "BOT5V5",
        mode: "BOT_MATCH",
        alphaScore: 7,
        bravoScore: 4,
        playerTeam: "ALPHA",
        won: true,
        kills: 5,
        deaths: 2,
        finalCredits: 2000,
        createdAt: created,
      })
  );
});

test("Room create, join by code, player slot sync, host round transitions, and terminal lock", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const created = new Date(Date.now() - 10000);

  // Invalid room code rejected
  await assertFails(
    aliceDb.collection("rooms").doc("abc").set(validRoom(ALICE_UID, "Alice", created))
  );

  // Valid 6-char room code create succeeds
  await assertSucceeds(
    aliceDb.collection("rooms").doc("K7M9P2").set(validRoom(ALICE_UID, "Alice", created))
  );

  // Bob looks up room by exact code and joins
  await assertSucceeds(bobDb.collection("rooms").doc("K7M9P2").get());
  await assertSucceeds(
    bobDb
      .collection("rooms")
      .doc("K7M9P2")
      .update({
        memberUids: [ALICE_UID, BOB_UID],
        "players.bob_uid_2": validSlot(BOB_UID, "Bob", "BRAVO"),
        updatedAt: new Date(Date.now() - 3000),
      })
  );

  // Scoped list query succeeds for member; unfiltered list query fails
  await assertSucceeds(
    bobDb.collection("rooms").where("memberUids", "array-contains", BOB_UID).get()
  );
  await assertFails(bobDb.collection("rooms").get());

  // Non-member Charlie cannot update player slots
  await assertFails(
    charlieDb
      .collection("rooms")
      .doc("K7M9P2")
      .update({
        "players.charlie_uid_3": validSlot(CHARLIE_UID, "Charlie", "ALPHA"),
        updatedAt: new Date(Date.now() - 2000),
      })
  );

  // Bob cannot tamper with Alice's player slot or cheat HP > 100
  await assertFails(
    bobDb
      .collection("rooms")
      .doc("K7M9P2")
      .update({
        "players.alice_uid_1": validSlot(ALICE_UID, "Hacked", "ALPHA"),
        updatedAt: new Date(Date.now() - 2000),
      })
  );
  await assertFails(
    bobDb
      .collection("rooms")
      .doc("K7M9P2")
      .update({
        "players.bob_uid_2.hp": 999,
        updatedAt: new Date(Date.now() - 2000),
      })
  );

  // Bob updates own slot (ready + weapon buy)
  await assertSucceeds(
    bobDb
      .collection("rooms")
      .doc("K7M9P2")
      .update({
        "players.bob_uid_2.ready": true,
        "players.bob_uid_2.weaponId": "SMG",
        updatedAt: new Date(Date.now() - 2000),
      })
  );

  // Non-host Bob cannot change match status
  await assertFails(
    bobDb
      .collection("rooms")
      .doc("K7M9P2")
      .update({
        status: "COMBAT",
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  // Host Alice advances match to COMBAT, then FINISHED
  await assertSucceeds(
    aliceDb
      .collection("rooms")
      .doc("K7M9P2")
      .update({
        status: "COMBAT",
        phaseEndsAtMs: Date.now() + 60000,
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("rooms")
      .doc("K7M9P2")
      .update({
        status: "FINISHED",
        alphaScore: 7,
        bravoScore: 5,
        lastRoundWinner: "ALPHA",
        lastRoundReason: "ELIMINATION",
        updatedAt: new Date(Date.now() - 500),
      })
  );

  // Terminal state lock: once FINISHED, no further updates allowed
  await assertFails(
    aliceDb
      .collection("rooms")
      .doc("K7M9P2")
      .update({
        status: "WAITING",
        updatedAt: new Date(Date.now() - 100),
      })
  );
});
