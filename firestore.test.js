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

  // Valid create (no @DocumentId `id`, no email PII)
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

  // Valid partial update
  await assertSucceeds(
    aliceDb.collection("profiles").doc(ALICE_UID).update({
      nickname: "VelvetEcho",
      updatedAt: pastDate(1000),
    })
  );

  // Reject immutable createdAt mutation
  await assertFails(
    aliceDb.collection("profiles").doc(ALICE_UID).update({
      createdAt: pastDate(500),
      updatedAt: pastDate(500),
    })
  );

  // Reject ghost field / email PII injection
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

  // Reject cross-user read & write
  await assertFails(bobDb.collection("profiles").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("profiles").doc(ALICE_UID).update({ nickname: "Hacked" }));
});

test("ChatRoom & RoomCode: batch create, filtered queries, activity bump & privacy", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = pastDate();

  // Public room + lookup code created atomically
  const batch1 = aliceDb.batch();
  batch1.set(aliceDb.collection("rooms").doc("room_pub"), {
    creatorId: ALICE_UID,
    creatorNickname: "MidnightFox",
    title: "Late Night Thoughts",
    description: "Drop whatever is on your mind.",
    category: "Late Night",
    roomCode: "NIGHT1",
    privateRoom: false,
    messageCount: 0,
    lastActivityAt: now,
    createdAt: now,
    updatedAt: now,
  });
  batch1.set(aliceDb.collection("room_codes").doc("NIGHT1"), {
    roomId: "room_pub",
    creatorId: ALICE_UID,
    createdAt: now,
  });
  await assertSucceeds(batch1.commit());

  // Private room
  const batch2 = aliceDb.batch();
  batch2.set(aliceDb.collection("rooms").doc("room_priv"), {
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
  batch2.set(aliceDb.collection("room_codes").doc("PRIV99"), {
    roomId: "room_priv",
    creatorId: ALICE_UID,
    createdAt: now,
  });
  await assertSucceeds(batch2.commit());

  // Aligned public list query succeeds
  await assertSucceeds(bobDb.collection("rooms").where("privateRoom", "==", false).get());
  // Aligned creator list query succeeds
  await assertSucceeds(aliceDb.collection("rooms").where("creatorId", "==", ALICE_UID).get());
  // Unfiltered list query MUST fail
  await assertFails(bobDb.collection("rooms").get());
  // Bob cannot list room_codes, but can get a specific code
  await assertFails(bobDb.collection("room_codes").get());
  await assertSucceeds(bobDb.collection("room_codes").doc("PRIV99").get());

  // Bob can bump activity counters (+1 messageCount only)
  await assertSucceeds(
    bobDb.collection("rooms").doc("room_pub").update({
      messageCount: 1,
      lastMessagePreview: "Hey everyone!",
      lastMessageSender: "NeonDrift",
      lastActivityAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );

  // Bob cannot jump messageCount by +5 or rename Alice's room
  await assertFails(
    bobDb.collection("rooms").doc("room_pub").update({
      messageCount: 6,
      lastActivityAt: pastDate(500),
      updatedAt: pastDate(500),
    })
  );
  await assertFails(
    bobDb.collection("rooms").doc("room_pub").update({
      title: "Hijacked Room",
      updatedAt: pastDate(500),
    })
  );
  // Bob cannot delete Alice's room
  await assertFails(bobDb.collection("rooms").doc("room_pub").delete());
});

test("Messages: aligned query on empty/populated room, reply fields, immutable, sender-only delete", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = pastDate();

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("rooms").doc("room_1").set({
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

  // Aligned query on empty subcollection succeeds
  await assertSucceeds(
    bobDb.collection("rooms").doc("room_1").collection("messages").where("roomId", "==", "room_1").get()
  );
  // Unfiltered query on messages subcollection fails
  await assertFails(bobDb.collection("rooms").doc("room_1").collection("messages").get());

  // Valid message create
  await assertSucceeds(
    aliceDb.collection("rooms").doc("room_1").collection("messages").doc("msg_1").set({
      roomId: "room_1",
      senderId: ALICE_UID,
      senderNickname: "MidnightFox",
      senderAvatarKey: "mask",
      senderAvatarColor: "#38D9C0",
      text: "Welcome to the anonymous lounge!",
      createdAt: now,
    })
  );

  // Valid reply message create
  await assertSucceeds(
    bobDb.collection("rooms").doc("room_1").collection("messages").doc("msg_2").set({
      roomId: "room_1",
      senderId: BOB_UID,
      senderNickname: "NeonDrift",
      senderAvatarKey: "bolt",
      senderAvatarColor: "#7C8CFF",
      text: "Thanks, glad to be here!",
      replyToId: "msg_1",
      replyToNickname: "MidnightFox",
      replyToPreview: "Welcome to the anonymous lounge!",
      createdAt: pastDate(1000),
    })
  );

  // Spoofed senderId fails
  await assertFails(
    bobDb.collection("rooms").doc("room_1").collection("messages").doc("msg_spoof").set({
      roomId: "room_1",
      senderId: ALICE_UID,
      senderNickname: "Impostor",
      senderAvatarKey: "bolt",
      senderAvatarColor: "#7C8CFF",
      text: "Spoofed!",
      createdAt: now,
    })
  );

  // Tampered future timestamp fails
  await assertFails(
    bobDb.collection("rooms").doc("room_1").collection("messages").doc("msg_future").set({
      roomId: "room_1",
      senderId: BOB_UID,
      senderNickname: "NeonDrift",
      senderAvatarKey: "bolt",
      senderAvatarColor: "#7C8CFF",
      text: "From the future",
      createdAt: new Date(Date.now() + 60000),
    })
  );

  // Messages are immutable & only sender can delete
  await assertFails(
    aliceDb.collection("rooms").doc("room_1").collection("messages").doc("msg_1").update({ text: "Edited" })
  );
  await assertFails(
    bobDb.collection("rooms").doc("room_1").collection("messages").doc("msg_1").delete()
  );
  await assertSucceeds(
    aliceDb.collection("rooms").doc("room_1").collection("messages").doc("msg_1").delete()
  );
});

test("User room_history, blocked aliases, and write-only reports", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = pastDate();

  // Room history
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("room_history").doc("room_1").set({
      roomId: "room_1",
      roomTitle: "General Chat",
      roomCategory: "General",
      roomCode: "GEN123",
      privateRoom: false,
      joinedAt: now,
      lastVisitedAt: now,
    })
  );
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("room_history").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("room_history").get());

  // Blocked aliases (cannot block self)
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("blocked").doc(ALICE_UID).set({
      blockedUserId: ALICE_UID,
      blockedNickname: "Myself",
      createdAt: now,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("blocked").doc(BOB_UID).set({
      blockedUserId: BOB_UID,
      blockedNickname: "NeonDrift",
      createdAt: now,
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("blocked").get());

  // Write-only abuse reports
  await assertSucceeds(
    aliceDb.collection("reports").doc("rep_1").set({
      reporterId: ALICE_UID,
      roomId: "room_1",
      messageId: "msg_2",
      reportedUserId: BOB_UID,
      reportedNickname: "NeonDrift",
      reason: "Harassment",
      details: "Rude message in chat",
      createdAt: now,
    })
  );
  await assertFails(aliceDb.collection("reports").doc("rep_1").get());
  await assertFails(aliceDb.collection("reports").get());
});
