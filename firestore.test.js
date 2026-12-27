const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_001";
const BOB_UID = "bob_uid_002";
const EVE_UID = "eve_uid_003";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(msAgo = 5000) {
  return new Date(Date.now() - msAgo);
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

test("Unauthenticated users are denied across all collections", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("profiles").doc(ALICE_UID).get());
  await assertFails(unauth.collection("rooms").where("privateRoom", "==", false).get());
  await assertFails(unauth.collection("room_codes").doc("ABC123").get());
  await assertFails(
    unauth.collection("reports").doc("rep_1").set({
      reporterId: ALICE_UID,
      roomId: "room_1",
      messageId: "msg_1",
      reportedUserId: BOB_UID,
      reportedNickname: "Shadow",
      reason: "Spam",
      createdAt: pastDate(),
    })
  );
});

test("AliasProfile: owner create/update succeeds; cross-user & ghost fields fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = pastDate();

  await assertSucceeds(
    aliceDb.collection("profiles").doc(ALICE_UID).set({
      userId: ALICE_UID,
      nickname: "MidnightFox",
      avatarKey: "mask",
      avatarColor: "#38D9C0",
      bio: "Quiet night owl",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    aliceDb.collection("profiles").doc(ALICE_UID).update({
      nickname: "VelvetEcho",
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(bobDb.collection("profiles").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("profiles").doc(BOB_UID).set({
      userId: BOB_UID,
      nickname: "BadGuy",
      avatarKey: "spark",
      avatarColor: "#7C8CFF",
      email: "bob@example.com",
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Atomic room creation (room + code + member + history), private room gate, and ordered pagination queries", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const eveDb = testEnv.authenticatedContext(EVE_UID).firestore();
  const now = pastDate();

  // Atomic 4-doc batch for private room
  const batch = aliceDb.batch();
  batch.set(aliceDb.collection("rooms").doc("room_priv"), {
    creatorId: ALICE_UID,
    creatorNickname: "MidnightFox",
    title: "Secret Circle",
    category: "Random",
    roomCode: "PRIV99",
    privateRoom: true,
    messageCount: 0,
    lastActivityAt: now,
    createdAt: now,
    updatedAt: now,
  });
  batch.set(aliceDb.collection("room_codes").doc("PRIV99"), {
    roomId: "room_priv",
    creatorId: ALICE_UID,
    createdAt: now,
  });
  batch.set(aliceDb.collection("rooms").doc("room_priv").collection("members").doc(ALICE_UID), {
    userId: ALICE_UID,
    roomId: "room_priv",
    joinCode: "PRIV99",
    joinedAt: now,
  });
  batch.set(aliceDb.collection("users").doc(ALICE_UID).collection("room_history").doc("room_priv"), {
    roomId: "room_priv",
    roomTitle: "Secret Circle",
    roomCategory: "Random",
    roomCode: "PRIV99",
    privateRoom: true,
    joinedAt: now,
    lastVisitedAt: now,
  });
  await assertSucceeds(batch.commit());

  // Eve (non-member) CANNOT read private room, spoof a member with wrong code, or hijack room_codes
  await assertFails(eveDb.collection("rooms").doc("room_priv").get());
  await assertFails(
    eveDb.collection("rooms").doc("room_priv").collection("members").doc(EVE_UID).set({
      userId: EVE_UID,
      roomId: "room_priv",
      joinCode: "WRONG1",
      joinedAt: now,
    })
  );
  await assertFails(
    eveDb.collection("room_codes").doc("HIJACK").set({
      roomId: "room_priv",
      creatorId: EVE_UID,
      createdAt: now,
    })
  );

  // Eve CANNOT post a message to private room or bump its counter
  await assertFails(
    eveDb.collection("rooms").doc("room_priv").collection("messages").doc("m_eve").set({
      roomId: "room_priv",
      senderId: EVE_UID,
      senderNickname: "Intruder",
      senderAvatarKey: "bolt",
      senderAvatarColor: "#FF6B81",
      text: "Sneaking in",
      createdAt: pastDate(1000),
    })
  );

  // Bob joins with valid invite code -> now Bob can read private room & send messages
  await assertSucceeds(bobDb.collection("room_codes").doc("PRIV99").get());
  await assertSucceeds(
    bobDb.collection("rooms").doc("room_priv").collection("members").doc(BOB_UID).set({
      userId: BOB_UID,
      roomId: "room_priv",
      joinCode: "PRIV99",
      joinedAt: now,
    })
  );
  await assertSucceeds(bobDb.collection("rooms").doc("room_priv").get());

  // Members list is blocked (no scraping)
  await assertFails(bobDb.collection("rooms").doc("room_priv").collection("members").get());

  // Ordered paginated queries match composite indexes
  await assertSucceeds(
    bobDb.collection("rooms").where("privateRoom", "==", false).orderBy("lastActivityAt", "desc").limit(20).get()
  );
  await assertSucceeds(
    aliceDb.collection("rooms").where("creatorId", "==", ALICE_UID).orderBy("lastActivityAt", "desc").limit(20).get()
  );
});

test("Messages: ordered pagination, all-or-nothing replies, counter bump guards, and private enforcement", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = pastDate();

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("rooms").doc("room_pub").set({
      creatorId: ALICE_UID,
      creatorNickname: "MidnightFox",
      title: "General Chat",
      category: "General",
      roomCode: "GEN123",
      privateRoom: false,
      messageCount: 0,
      lastActivityAt: now,
      createdAt: now,
      updatedAt: now,
    });
  });

  // Aligned ordered descending paginated query succeeds
  await assertSucceeds(
    bobDb.collection("rooms").doc("room_pub").collection("messages")
      .where("roomId", "==", "room_pub")
      .orderBy("createdAt", "desc")
      .limit(30)
      .get()
  );

  // Partial/dangling reply metadata MUST fail
  await assertFails(
    aliceDb.collection("rooms").doc("room_pub").collection("messages").doc("bad_reply").set({
      roomId: "room_pub",
      senderId: ALICE_UID,
      senderNickname: "MidnightFox",
      senderAvatarKey: "mask",
      senderAvatarColor: "#38D9C0",
      text: "Missing reply preview",
      replyToId: "msg_0",
      createdAt: now,
    })
  );

  // Complete reply metadata succeeds
  await assertSucceeds(
    aliceDb.collection("rooms").doc("room_pub").collection("messages").doc("msg_1").set({
      roomId: "room_pub",
      senderId: ALICE_UID,
      senderNickname: "MidnightFox",
      senderAvatarKey: "mask",
      senderAvatarColor: "#38D9C0",
      text: "Hello everyone!",
      replyToId: "msg_0",
      replyToNickname: "NeonDrift",
      replyToPreview: "Original message",
      createdAt: now,
    })
  );

  // Counter bump missing lastMessagePreview MUST fail
  await assertFails(
    bobDb.collection("rooms").doc("room_pub").update({
      messageCount: 1,
      lastActivityAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );

  // Complete counter bump succeeds
  await assertSucceeds(
    bobDb.collection("rooms").doc("room_pub").update({
      messageCount: 1,
      lastMessagePreview: "Hey there!",
      lastMessageSender: "NeonDrift",
      lastActivityAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );
});

test("Room history, blocked aliases, and write-only reports stay strictly owner-scoped", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = pastDate();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("room_history").doc("room_pub").set({
      roomId: "room_pub",
      roomTitle: "General Chat",
      roomCategory: "General",
      roomCode: "GEN123",
      privateRoom: false,
      joinedAt: now,
      lastVisitedAt: now,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("room_history").orderBy("lastVisitedAt", "desc").limit(25).get()
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("room_history").get());

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("blocked").doc(BOB_UID).set({
      blockedUserId: BOB_UID,
      blockedNickname: "NeonDrift",
      createdAt: now,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("blocked").orderBy("createdAt", "desc").limit(50).get()
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("blocked").get());

  await assertSucceeds(
    aliceDb.collection("reports").doc("rep_1").set({
      reporterId: ALICE_UID,
      roomId: "room_pub",
      messageId: "msg_1",
      reportedUserId: BOB_UID,
      reportedNickname: "NeonDrift",
      reason: "Spam",
      createdAt: now,
    })
  );
  await assertFails(aliceDb.collection("reports").doc("rep_1").get());
});
