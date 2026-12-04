const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

async function setupCollegeForUser(uid, collegeId, collegeName, accessCode) {
  const db = testEnv.authenticatedContext(uid).firestore();
  await db.collection("colleges").doc(collegeId).set({
    collegeId,
    collegeName,
    description: "Engineering Campus",
    accessCode,
    ownerId: uid,
    ownerName: uid === ALICE_UID ? "Alice" : "Bob",
    createdAt: new Date(),
    updatedAt: new Date(),
  });
  await db.collection("college_codes").doc(accessCode).set({
    collegeId,
    collegeName,
    description: "Engineering Campus",
    accessCode,
    ownerId: uid,
    ownerName: uid === ALICE_UID ? "Alice" : "Bob",
    createdAt: new Date(),
  });
  await db.collection("users").doc(uid).collection("unlocked_colleges").doc(collegeId).set({
    userId: uid,
    collegeId,
    collegeName,
    description: "Engineering Campus",
    accessCode,
    ownerId: uid,
    ownerName: uid === ALICE_UID ? "Alice" : "Bob",
    unlockedAt: new Date(),
  });
  return db;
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

test("Unauthenticated user: cannot read college_codes, colleges, or study_materials", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("college_codes").doc("MIT2026").get());
  await assertFails(unauthDb.collection("colleges").doc("col_mit").get());
  await assertFails(unauthDb.collection("colleges").doc("col_mit").collection("study_materials").get());
});

test("Authenticated user: cannot list all college_codes or colleges to enumerate secrets", async () => {
  await setupCollegeForUser(ALICE_UID, "col_mit", "MIT Campus", "MIT2026");

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection("college_codes").get());
  await assertFails(bobDb.collection("colleges").get());
  await assertFails(bobDb.collection("colleges").doc("col_mit").get());
});

test("Locked college gate: Bob cannot read or upload files inside Alice's college before entering code", async () => {
  const aliceDb = await setupCollegeForUser(ALICE_UID, "col_mit", "MIT Campus", "MIT2026");
  await assertSucceeds(
    aliceDb.collection("colleges").doc("col_mit").collection("study_materials").doc("mat_1").set({
      userId: ALICE_UID,
      collegeId: "col_mit",
      userName: "Alice",
      title: "Algorithms Lecture 1",
      subject: "Computer Science",
      courseCode: "CS201",
      type: "LECTURE_NOTE",
      content: "Big O notation fundamentals",
      isShared: true,
      tags: ["algorithms", "cs201"],
      createdAt: new Date(),
      updatedAt: new Date(),
    })
  );

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(
    bobDb.collection("colleges").doc("col_mit").collection("study_materials").doc("mat_1").get()
  );
  await assertFails(
    bobDb.collection("colleges").doc("col_mit").collection("study_materials").where("isShared", "==", true).get()
  );
  await assertFails(
    bobDb.collection("colleges").doc("col_mit").collection("study_materials").doc("bob_mat").set({
      userId: BOB_UID,
      collegeId: "col_mit",
      userName: "Bob",
      title: "Unauthorized Upload",
      subject: "CS",
      courseCode: "CS101",
      type: "LECTURE_NOTE",
      isShared: true,
      createdAt: new Date(),
      updatedAt: new Date(),
    })
  );
});

test("Wrong special code: Bob cannot forge an unlocked_colleges membership without exact code", async () => {
  await setupCollegeForUser(ALICE_UID, "col_mit", "MIT Campus", "MIT2026");

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(
    bobDb.collection("users").doc(BOB_UID).collection("unlocked_colleges").doc("col_mit").set({
      userId: BOB_UID,
      collegeId: "col_mit",
      collegeName: "MIT Campus",
      accessCode: "WRONGCODE",
      ownerId: ALICE_UID,
      unlockedAt: new Date(),
    })
  );
});

test("Valid special code unlocks college card and grants isolated read/download + chunk access", async () => {
  const aliceDb = await setupCollegeForUser(ALICE_UID, "col_mit", "MIT Campus", "MIT2026");
  await setupCollegeForUser(ALICE_UID, "col_stan", "Stanford Campus", "STAN99");

  await assertSucceeds(
    aliceDb.collection("colleges").doc("col_mit").collection("study_materials").doc("mat_mit").set({
      userId: ALICE_UID,
      collegeId: "col_mit",
      userName: "Alice",
      title: "MIT Signals Notes",
      subject: "EE",
      courseCode: "EE201",
      type: "LECTURE_NOTE",
      isShared: true,
      createdAt: new Date(),
      updatedAt: new Date(),
    })
  );
  await assertSucceeds(
    aliceDb.collection("colleges").doc("col_mit").collection("study_materials").doc("mat_mit")
      .collection("file_chunks").doc("chunk_0").set({
        chunkIndex: 0,
        data: "JVBERi0xLjQK",
      })
  );
  await assertSucceeds(
    aliceDb.collection("colleges").doc("col_stan").collection("study_materials").doc("mat_stan").set({
      userId: ALICE_UID,
      collegeId: "col_stan",
      userName: "Alice",
      title: "Stanford AI Paper",
      subject: "AI",
      courseCode: "CS229",
      type: "QUESTION_PAPER",
      isShared: true,
      createdAt: new Date(),
      updatedAt: new Date(),
    })
  );

  // Bob looks up MIT2026 directly and unlocks col_mit ONLY
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const codeSnap = await assertSucceeds(bobDb.collection("college_codes").doc("MIT2026").get());
  const codeData = codeSnap.data();

  await assertSucceeds(
    bobDb.collection("users").doc(BOB_UID).collection("unlocked_colleges").doc(codeData.collegeId).set({
      userId: BOB_UID,
      collegeId: codeData.collegeId,
      collegeName: codeData.collegeName,
      description: codeData.description,
      accessCode: "MIT2026",
      ownerId: codeData.ownerId,
      ownerName: codeData.ownerName,
      unlockedAt: new Date(),
    })
  );

  // Bob can list & download shared materials and chunks inside col_mit
  await assertSucceeds(
    bobDb.collection("colleges").doc("col_mit").collection("study_materials").where("isShared", "==", true).get()
  );
  await assertSucceeds(
    bobDb.collection("colleges").doc("col_mit").collection("study_materials").doc("mat_mit").collection("file_chunks").get()
  );

  // Bob CANNOT edit or delete Alice's material inside col_mit
  await assertFails(
    bobDb.collection("colleges").doc("col_mit").collection("study_materials").doc("mat_mit").delete()
  );

  // Bob STILL cannot access Stanford (col_stan) materials because he has not unlocked STAN99
  await assertFails(
    bobDb.collection("colleges").doc("col_stan").collection("study_materials").where("isShared", "==", true).get()
  );
});

test("Shadow update & private isolation: Bob cannot inject ghost fields or read private materials", async () => {
  const aliceDb = await setupCollegeForUser(ALICE_UID, "col_mit", "MIT Campus", "MIT2026");

  // Ghost field on create should be rejected by hasOnly()
  await assertFails(
    aliceDb.collection("colleges").doc("col_mit").collection("study_materials").doc("ghost_mat").set({
      userId: ALICE_UID,
      collegeId: "col_mit",
      title: "Notes",
      subject: "Math",
      courseCode: "M101",
      type: "LECTURE_NOTE",
      isShared: false,
      isAdminVerified: true,
      createdAt: new Date(),
      updatedAt: new Date(),
    })
  );

  // Private material cannot be read by Bob even after unlocking col_mit
  await assertSucceeds(
    aliceDb.collection("colleges").doc("col_mit").collection("study_materials").doc("priv_mat").set({
      userId: ALICE_UID,
      collegeId: "col_mit",
      title: "Private Draft",
      subject: "Math",
      courseCode: "M101",
      type: "LECTURE_NOTE",
      isShared: false,
      createdAt: new Date(),
      updatedAt: new Date(),
    })
  );

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertSucceeds(
    bobDb.collection("users").doc(BOB_UID).collection("unlocked_colleges").doc("col_mit").set({
      userId: BOB_UID,
      collegeId: "col_mit",
      collegeName: "MIT Campus",
      accessCode: "MIT2026",
      ownerId: ALICE_UID,
      unlockedAt: new Date(),
    })
  );
  await assertFails(
    bobDb.collection("colleges").doc("col_mit").collection("study_materials").doc("priv_mat").get()
  );
});

test("College-scoped schedules and discussions work for unlocked members and isolate properly", async () => {
  const aliceDb = await setupCollegeForUser(ALICE_UID, "col_mit", "MIT Campus", "MIT2026");

  await assertSucceeds(
    aliceDb.collection("colleges").doc("col_mit").collection("schedules").doc("sched_1").set({
      userId: ALICE_UID,
      collegeId: "col_mit",
      title: "Midterm Exam",
      courseCode: "CS201",
      type: "EXAM",
      createdAt: new Date(),
      updatedAt: new Date(),
    })
  );

  await assertSucceeds(
    aliceDb.collection("colleges").doc("col_mit").collection("discussion_messages").doc("msg_1").set({
      userId: ALICE_UID,
      collegeId: "col_mit",
      userName: "Alice",
      channel: "CS201",
      text: "Hello MIT peers!",
      createdAt: new Date(),
    })
  );

  // Bob (not yet unlocked) cannot read discussions or Alice's schedule
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(
    bobDb.collection("colleges").doc("col_mit").collection("discussion_messages").get()
  );
  await assertFails(
    bobDb.collection("colleges").doc("col_mit").collection("schedules").doc("sched_1").get()
  );

  // After unlocking, Bob can read/write discussions, still cannot read Alice's personal schedule
  await assertSucceeds(
    bobDb.collection("users").doc(BOB_UID).collection("unlocked_colleges").doc("col_mit").set({
      userId: BOB_UID,
      collegeId: "col_mit",
      collegeName: "MIT Campus",
      accessCode: "MIT2026",
      ownerId: ALICE_UID,
      unlockedAt: new Date(),
    })
  );
  await assertSucceeds(
    bobDb.collection("colleges").doc("col_mit").collection("discussion_messages").get()
  );
  await assertFails(
    bobDb.collection("colleges").doc("col_mit").collection("schedules").doc("sched_1").get()
  );
});

test("Flashcard decks: enforce owner isolation, schema validation, and college unlock", async () => {
  const aliceDb = await setupCollegeForUser(ALICE_UID, "col_mit", "MIT Campus", "MIT2026");

  // Unauthenticated cannot read flashcard_decks
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    unauthDb.collection("colleges").doc("col_mit").collection("flashcard_decks").get()
  );

  // Alice can create a valid flashcard deck
  await assertSucceeds(
    aliceDb.collection("colleges").doc("col_mit").collection("flashcard_decks").doc("deck_1").set({
      userId: ALICE_UID,
      collegeId: "col_mit",
      title: "OS Concurrency Flashcards",
      subject: "Operating Systems",
      courseCode: "CS301",
      sourceNoteId: "mat_1",
      sourceNoteTitle: "Concurrency Notes",
      sourceExcerpt: "A semaphore is a synchronization variable.",
      cardsCount: 1,
      masteredCount: 0,
      cardsJson: '[{"id":"c1","front":"What is a semaphore?","back":"A synchronization primitive."}]',
      createdAt: new Date(),
      updatedAt: new Date(),
    })
  );

  // Alice can update masteredCount/cardsJson
  await assertSucceeds(
    aliceDb.collection("colleges").doc("col_mit").collection("flashcard_decks").doc("deck_1").update({
      masteredCount: 1,
      updatedAt: new Date(),
    })
  );

  // Shadow update with unknown field must fail
  await assertFails(
    aliceDb.collection("colleges").doc("col_mit").collection("flashcard_decks").doc("deck_1").update({
      isVerified: true,
      updatedAt: new Date(),
    })
  );

  // Bob cannot read Alice's flashcard deck even after unlocking the college
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(
    bobDb.collection("colleges").doc("col_mit").collection("flashcard_decks").doc("deck_1").get()
  );
  await assertSucceeds(
    bobDb.collection("users").doc(BOB_UID).collection("unlocked_colleges").doc("col_mit").set({
      userId: BOB_UID,
      collegeId: "col_mit",
      collegeName: "MIT Campus",
      accessCode: "MIT2026",
      ownerId: ALICE_UID,
      unlockedAt: new Date(),
    })
  );
  await assertFails(
    bobDb.collection("colleges").doc("col_mit").collection("flashcard_decks").doc("deck_1").get()
  );
  await assertFails(
    bobDb.collection("colleges").doc("col_mit").collection("flashcard_decks").where("userId", "==", ALICE_UID).get()
  );
  await assertSucceeds(
    bobDb.collection("colleges").doc("col_mit").collection("flashcard_decks").where("userId", "==", BOB_UID).get()
  );
  await assertSucceeds(
    aliceDb.collection("colleges").doc("col_mit").collection("flashcard_decks").where("userId", "==", ALICE_UID).get()
  );
});

test("AI chat sessions: enforce owner isolation, schema validation, immutable createdAt, and college unlock", async () => {
  const aliceDb = await setupCollegeForUser(ALICE_UID, "col_mit", "MIT Campus", "MIT2026");

  // Unauthenticated cannot read or write ai_chat_sessions
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    unauthDb.collection("colleges").doc("col_mit").collection("ai_chat_sessions").get()
  );

  const created = new Date(Date.now() - 5000);
  // Alice can create a valid AI chat session matching Kotlin repository payload
  await assertSucceeds(
    aliceDb.collection("colleges").doc("col_mit").collection("ai_chat_sessions").doc("chat_1").set({
      userId: ALICE_UID,
      collegeId: "col_mit",
      title: "Explain Banker's Algorithm",
      lastMessagePreview: "Banker's algorithm tests for safe resource allocation sequences.",
      messageCount: 2,
      messagesJson: '[{"id":"m1","sender":"user","text":"Explain Banker\'s Algorithm","isError":false,"timestamp":1700000000000}]',
      createdAt: created,
      updatedAt: created,
    })
  );

  // Alice can update conversation messages and preview while preserving createdAt
  await assertSucceeds(
    aliceDb.collection("colleges").doc("col_mit").collection("ai_chat_sessions").doc("chat_1").update({
      title: "Explain Banker's Algorithm",
      lastMessagePreview: "Here is an example with 3 processes.",
      messageCount: 4,
      messagesJson: '[{"id":"m1","sender":"user","text":"Explain Banker\'s Algorithm","isError":false,"timestamp":1700000000000}]',
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Immutable createdAt mutation must fail
  await assertFails(
    aliceDb.collection("colleges").doc("col_mit").collection("ai_chat_sessions").doc("chat_1").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Ghost field injection on create must fail
  await assertFails(
    aliceDb.collection("colleges").doc("col_mit").collection("ai_chat_sessions").doc("chat_ghost").set({
      userId: ALICE_UID,
      collegeId: "col_mit",
      title: "Ghost chat",
      messagesJson: "[]",
      isAdmin: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Bob cannot read, list, update, or delete Alice's AI chat history even after unlocking col_mit
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(
    bobDb.collection("colleges").doc("col_mit").collection("ai_chat_sessions").doc("chat_1").get()
  );
  await assertSucceeds(
    bobDb.collection("users").doc(BOB_UID).collection("unlocked_colleges").doc("col_mit").set({
      userId: BOB_UID,
      collegeId: "col_mit",
      collegeName: "MIT Campus",
      accessCode: "MIT2026",
      ownerId: ALICE_UID,
      unlockedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    bobDb.collection("colleges").doc("col_mit").collection("ai_chat_sessions").doc("chat_1").get()
  );
  await assertFails(
    bobDb.collection("colleges").doc("col_mit").collection("ai_chat_sessions").where("userId", "==", ALICE_UID).get()
  );
  await assertFails(
    bobDb.collection("colleges").doc("col_mit").collection("ai_chat_sessions").doc("chat_1").delete()
  );

  // Scoped queries succeed for each user; unfiltered list fails
  await assertSucceeds(
    bobDb.collection("colleges").doc("col_mit").collection("ai_chat_sessions").where("userId", "==", BOB_UID).get()
  );
  await assertSucceeds(
    aliceDb.collection("colleges").doc("col_mit").collection("ai_chat_sessions").where("userId", "==", ALICE_UID).get()
  );
  await assertFails(
    aliceDb.collection("colleges").doc("col_mit").collection("ai_chat_sessions").get()
  );

  // Alice can delete her own chat session
  await assertSucceeds(
    aliceDb.collection("colleges").doc("col_mit").collection("ai_chat_sessions").doc("chat_1").delete()
  );
});

test("Discuss messages: owner can edit (with isEdited/editedAt) and delete own messages; peers cannot edit or delete", async () => {
  const aliceDb = await setupCollegeForUser(ALICE_UID, "col_mit", "MIT Campus", "MIT2026");
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("colleges").doc("col_mit").collection("discussion_messages").doc("msg_edit").set({
      userId: ALICE_UID,
      collegeId: "col_mit",
      userName: "Alice",
      channel: "CS201",
      text: "Original message",
      createdAt: created,
    })
  );

  // Alice can edit her own message with isEdited + editedAt
  await assertSucceeds(
    aliceDb.collection("colleges").doc("col_mit").collection("discussion_messages").doc("msg_edit").update({
      text: "Edited message text",
      isEdited: true,
      editedAt: new Date(Date.now() - 1000),
    })
  );

  // Alice cannot change immutable createdAt or inject unknown field
  await assertFails(
    aliceDb.collection("colleges").doc("col_mit").collection("discussion_messages").doc("msg_edit").update({
      text: "Tampered",
      createdAt: new Date(Date.now() - 500),
    })
  );

  // Bob unlocks col_mit, can read, but CANNOT edit or delete Alice's message
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertSucceeds(
    bobDb.collection("users").doc(BOB_UID).collection("unlocked_colleges").doc("col_mit").set({
      userId: BOB_UID,
      collegeId: "col_mit",
      collegeName: "MIT Campus",
      accessCode: "MIT2026",
      ownerId: ALICE_UID,
      unlockedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    bobDb.collection("colleges").doc("col_mit").collection("discussion_messages").doc("msg_edit").update({
      text: "Bob hijack",
      isEdited: true,
      editedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    bobDb.collection("colleges").doc("col_mit").collection("discussion_messages").doc("msg_edit").delete()
  );

  // Alice can delete her own message
  await assertSucceeds(
    aliceDb.collection("colleges").doc("col_mit").collection("discussion_messages").doc("msg_edit").delete()
  );
});

test("College edit & delete: owner can update collegeName and rotate accessCode, and delete college & code; non-owner denied", async () => {
  const aliceDb = await setupCollegeForUser(ALICE_UID, "col_mit", "MIT Campus", "MIT2026");

  // Bob unlocks MIT2026
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertSucceeds(
    bobDb.collection("users").doc(BOB_UID).collection("unlocked_colleges").doc("col_mit").set({
      userId: BOB_UID,
      collegeId: "col_mit",
      collegeName: "MIT Campus",
      accessCode: "MIT2026",
      ownerId: ALICE_UID,
      unlockedAt: new Date(Date.now() - 2000),
    })
  );

  // Bob CANNOT edit college name/code or delete college or code
  await assertFails(
    bobDb.collection("colleges").doc("col_mit").update({
      collegeName: "Hacked College",
      accessCode: "HACK99",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(bobDb.collection("college_codes").doc("MIT2026").delete());
  await assertFails(bobDb.collection("colleges").doc("col_mit").delete());

  // Alice updates collegeName only first -> also updates college_codes/MIT2026 & unlocked_colleges
  await assertSucceeds(
    aliceDb.collection("colleges").doc("col_mit").update({
      collegeName: "MIT Engineering Institute",
      description: "CS & EE Department",
      updatedAt: new Date(Date.now() - 1500),
    })
  );
  await assertSucceeds(
    aliceDb.collection("college_codes").doc("MIT2026").update({
      collegeName: "MIT Engineering Institute",
      description: "CS & EE Department",
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("unlocked_colleges").doc("col_mit").update({
      collegeName: "MIT Engineering Institute",
      description: "CS & EE Department",
    })
  );

  // Alice rotates accessCode from MIT2026 -> MIT2027
  await assertSucceeds(
    aliceDb.collection("colleges").doc("col_mit").update({
      collegeName: "MIT Engineering Institute",
      accessCode: "MIT2027",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(
    aliceDb.collection("college_codes").doc("MIT2027").set({
      collegeId: "col_mit",
      collegeName: "MIT Engineering Institute",
      description: "CS & EE Department",
      accessCode: "MIT2027",
      ownerId: ALICE_UID,
      ownerName: "Alice",
      createdAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(aliceDb.collection("college_codes").doc("MIT2026").delete());
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("unlocked_colleges").doc("col_mit").update({
      collegeName: "MIT Engineering Institute",
      accessCode: "MIT2027",
    })
  );

  // Bob CANNOT forge a mismatched code in unlocked_colleges
  await assertFails(
    bobDb.collection("users").doc(BOB_UID).collection("unlocked_colleges").doc("col_mit").update({
      accessCode: "WRONG99",
    })
  );

  // Alice deletes college code, college document, and her unlocked_colleges entry
  await assertSucceeds(aliceDb.collection("college_codes").doc("MIT2027").delete());
  await assertSucceeds(aliceDb.collection("colleges").doc("col_mit").delete());
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("unlocked_colleges").doc("col_mit").delete()
  );
});

test("App update config: signed-in users can get latest_release; unauth, list, and all client writes denied", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context.firestore().collection("app_config").doc("latest_release").set({
      versionCode: 2,
      versionName: "1.1.0",
      releaseNotes: "Performance improvements",
      releaseUrl: "https://play.google.com/store/apps/details?id=com.aistudio.univault.kzjqr",
      isMandatory: false,
    });
  });

  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("app_config").doc("latest_release").get());

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertSucceeds(aliceDb.collection("app_config").doc("latest_release").get());
  await assertFails(aliceDb.collection("app_config").get());
  await assertFails(
    aliceDb.collection("app_config").doc("latest_release").update({
      releaseUrl: "https://malicious.example.com",
    })
  );
  await assertFails(aliceDb.collection("app_config").doc("latest_release").delete());
});

test("Custom Discuss channels: only college owner can rename/delete custom channels; default channels protected; normal messaging intact", async () => {
  const aliceDb = await setupCollegeForUser(ALICE_UID, "col_mit", "MIT Campus", "MIT2026");
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  // Bob unlocks col_mit
  await assertSucceeds(
    bobDb.collection("users").doc(BOB_UID).collection("unlocked_colleges").doc("col_mit").set({
      userId: BOB_UID,
      collegeId: "col_mit",
      collegeName: "MIT Campus",
      accessCode: "MIT2026",
      ownerId: ALICE_UID,
      unlockedAt: created,
    })
  );

  // Both Alice (owner) and Bob (member) can post in custom and default channels
  await assertSucceeds(
    aliceDb.collection("colleges").doc("col_mit").collection("discussion_messages").doc("msg_alice_custom").set({
      userId: ALICE_UID,
      collegeId: "col_mit",
      userName: "Alice",
      channel: "cs-301",
      text: "Welcome to CS 301!",
      createdAt: created,
    })
  );
  await assertSucceeds(
    bobDb.collection("colleges").doc("col_mit").collection("discussion_messages").doc("msg_bob_custom").set({
      userId: BOB_UID,
      collegeId: "col_mit",
      userName: "Bob",
      channel: "cs-301",
      text: "Thanks Alice!",
      createdAt: created,
    })
  );
  await assertSucceeds(
    bobDb.collection("colleges").doc("col_mit").collection("discussion_messages").doc("msg_bob_general").set({
      userId: BOB_UID,
      collegeId: "col_mit",
      userName: "Bob",
      channel: "General",
      text: "Hello General!",
      createdAt: created,
    })
  );

  // Normal member messaging: Bob can still edit his own message text
  await assertSucceeds(
    bobDb.collection("colleges").doc("col_mit").collection("discussion_messages").doc("msg_bob_custom").update({
      text: "Thanks Alice! Updated.",
      isEdited: true,
      editedAt: new Date(Date.now() - 2000),
    })
  );

  // Non-owner (Bob) CANNOT rename channel on ANY message (even his own!)
  await assertFails(
    bobDb.collection("colleges").doc("col_mit").collection("discussion_messages").doc("msg_bob_custom").update({
      channel: "cs-301-hijack",
    })
  );
  await assertFails(
    bobDb.collection("colleges").doc("col_mit").collection("discussion_messages").doc("msg_alice_custom").update({
      channel: "cs-301-hijack",
    })
  );

  // College owner (Alice) CAN rename custom channel on both her own and Bob's messages
  await assertSucceeds(
    aliceDb.collection("colleges").doc("col_mit").collection("discussion_messages").doc("msg_alice_custom").update({
      channel: "cs-301-advanced",
    })
  );
  await assertSucceeds(
    aliceDb.collection("colleges").doc("col_mit").collection("discussion_messages").doc("msg_bob_custom").update({
      channel: "cs-301-advanced",
    })
  );

  // Owner CANNOT tamper with Bob's message text while renaming channel
  await assertFails(
    aliceDb.collection("colleges").doc("col_mit").collection("discussion_messages").doc("msg_bob_custom").update({
      channel: "cs-301-v2",
      text: "Tampered text",
    })
  );

  // Protected defaults: even owner CANNOT rename messages out of or into default channels, or delete Bob's General message
  await assertFails(
    aliceDb.collection("colleges").doc("col_mit").collection("discussion_messages").doc("msg_bob_general").update({
      channel: "archived-general",
    })
  );
  await assertFails(
    aliceDb.collection("colleges").doc("col_mit").collection("discussion_messages").doc("msg_bob_custom").update({
      channel: "exam-prep",
    })
  );
  await assertFails(
    aliceDb.collection("colleges").doc("col_mit").collection("discussion_messages").doc("msg_bob_general").delete()
  );

  // Owner CAN delete messages inside a custom channel when deleting that channel; non-owner cannot delete others' messages
  await assertFails(
    bobDb.collection("colleges").doc("col_mit").collection("discussion_messages").doc("msg_alice_custom").delete()
  );
  await assertSucceeds(
    aliceDb.collection("colleges").doc("col_mit").collection("discussion_messages").doc("msg_bob_custom").delete()
  );
  await assertSucceeds(
    aliceDb.collection("colleges").doc("col_mit").collection("discussion_messages").doc("msg_alice_custom").delete()
  );

  // discussion_channels metadata collection: unlocked member can create custom channel, but ONLY owner can rename/delete
  await assertSucceeds(
    bobDb.collection("colleges").doc("col_mit").collection("discussion_channels").doc("chan_ml").set({
      collegeId: "col_mit",
      name: "ml-club",
      createdBy: BOB_UID,
      createdAt: created,
      updatedAt: created,
    })
  );
  // Creating a protected default channel doc is forbidden
  await assertFails(
    aliceDb.collection("colleges").doc("col_mit").collection("discussion_channels").doc("chan_gen").set({
      collegeId: "col_mit",
      name: "notes-exchange",
      createdBy: ALICE_UID,
      createdAt: created,
    })
  );
  // Bob (even though he created it!) CANNOT rename or delete custom channel metadata
  await assertFails(
    bobDb.collection("colleges").doc("col_mit").collection("discussion_channels").doc("chan_ml").update({
      name: "ml-club-2",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    bobDb.collection("colleges").doc("col_mit").collection("discussion_channels").doc("chan_ml").delete()
  );
  // Alice (college owner) CAN rename (to non-protected name) and delete custom channel metadata
  await assertFails(
    aliceDb.collection("colleges").doc("col_mit").collection("discussion_channels").doc("chan_ml").update({
      name: "General",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(
    aliceDb.collection("colleges").doc("col_mit").collection("discussion_channels").doc("chan_ml").update({
      name: "deep-learning-club",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(
    aliceDb.collection("colleges").doc("col_mit").collection("discussion_channels").doc("chan_ml").delete()
  );
});

test("Quiz visibility: PUBLIC quizzes visible to unlocked college members; PRIVATE quizzes readable/modifiable only by creator", async () => {
  const aliceDb = await setupCollegeForUser(ALICE_UID, "col_mit", "MIT Campus", "MIT2026");
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  // Alice creates a PUBLIC quiz, a PRIVATE quiz, and a legacy quiz (without visibility field)
  await assertSucceeds(
    aliceDb.collection("colleges").doc("col_mit").collection("quizzes").doc("quiz_public").set({
      userId: ALICE_UID,
      createdBy: ALICE_UID,
      authorId: ALICE_UID,
      collegeId: "col_mit",
      title: "Algorithms Public Mock",
      subject: "Computer Science",
      courseCode: "CS201",
      visibility: "PUBLIC",
      positiveMarks: 4,
      negativeMarks: 1.0,
      durationMinutes: 20,
      questionsCount: 1,
      questionsJson: "[]",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("colleges").doc("col_mit").collection("quizzes").doc("quiz_private").set({
      userId: ALICE_UID,
      createdBy: ALICE_UID,
      authorId: ALICE_UID,
      collegeId: "col_mit",
      title: "Personal Revision Only",
      subject: "Operating Systems",
      courseCode: "CS301",
      visibility: "PRIVATE",
      positiveMarks: 4,
      negativeMarks: 0.0,
      durationMinutes: 10,
      questionsCount: 1,
      questionsJson: "[]",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("colleges").doc("col_mit").collection("quizzes").doc("quiz_legacy").set({
      userId: ALICE_UID,
      collegeId: "col_mit",
      title: "Legacy Quiz Without Visibility",
      subject: "Databases",
      courseCode: "CS305",
      questionsJson: "[]",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Invalid visibility or forged createdBy must be rejected
  await assertFails(
    aliceDb.collection("colleges").doc("col_mit").collection("quizzes").doc("quiz_bad_vis").set({
      userId: ALICE_UID,
      createdBy: ALICE_UID,
      authorId: ALICE_UID,
      collegeId: "col_mit",
      title: "Invalid Vis",
      subject: "CS",
      visibility: "EVERYONE",
      questionsJson: "[]",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertFails(
    aliceDb.collection("colleges").doc("col_mit").collection("quizzes").doc("quiz_spoof").set({
      userId: ALICE_UID,
      createdBy: BOB_UID,
      authorId: ALICE_UID,
      collegeId: "col_mit",
      title: "Spoof Creator",
      subject: "CS",
      visibility: "PRIVATE",
      questionsJson: "[]",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Before unlocking col_mit, Bob cannot read any quiz (even PUBLIC)
  await assertFails(
    bobDb.collection("colleges").doc("col_mit").collection("quizzes").doc("quiz_public").get()
  );

  // Bob unlocks col_mit
  await assertSucceeds(
    bobDb.collection("users").doc(BOB_UID).collection("unlocked_colleges").doc("col_mit").set({
      userId: BOB_UID,
      collegeId: "col_mit",
      collegeName: "MIT Campus",
      accessCode: "MIT2026",
      ownerId: ALICE_UID,
      unlockedAt: created,
    })
  );

  // Unlocked Bob CAN get PUBLIC and legacy quizzes, and CAN list PUBLIC quizzes
  await assertSucceeds(
    bobDb.collection("colleges").doc("col_mit").collection("quizzes").doc("quiz_public").get()
  );
  await assertSucceeds(
    bobDb.collection("colleges").doc("col_mit").collection("quizzes").doc("quiz_legacy").get()
  );
  await assertSucceeds(
    bobDb.collection("colleges").doc("col_mit").collection("quizzes").where("visibility", "==", "PUBLIC").get()
  );

  // Unlocked Bob CANNOT read Alice's PRIVATE quiz, list PRIVATE/Alice's quizzes, or run unfiltered list
  await assertFails(
    bobDb.collection("colleges").doc("col_mit").collection("quizzes").doc("quiz_private").get()
  );
  await assertFails(
    bobDb.collection("colleges").doc("col_mit").collection("quizzes").where("visibility", "==", "PRIVATE").get()
  );
  await assertFails(
    bobDb.collection("colleges").doc("col_mit").collection("quizzes").where("createdBy", "==", ALICE_UID).get()
  );
  await assertFails(
    bobDb.collection("colleges").doc("col_mit").collection("quizzes").get()
  );

  // Unlocked Bob CANNOT update or delete Alice's PUBLIC or PRIVATE quizzes
  await assertFails(
    bobDb.collection("colleges").doc("col_mit").collection("quizzes").doc("quiz_public").update({
      title: "Hijacked Public Quiz",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    bobDb.collection("colleges").doc("col_mit").collection("quizzes").doc("quiz_private").update({
      visibility: "PUBLIC",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    bobDb.collection("colleges").doc("col_mit").collection("quizzes").doc("quiz_private").delete()
  );

  // Creator Alice CAN read, list by createdBy/userId, update visibility, and delete her PRIVATE quiz
  await assertSucceeds(
    aliceDb.collection("colleges").doc("col_mit").collection("quizzes").doc("quiz_private").get()
  );
  await assertSucceeds(
    aliceDb.collection("colleges").doc("col_mit").collection("quizzes").where("createdBy", "==", ALICE_UID).get()
  );
  await assertSucceeds(
    aliceDb.collection("colleges").doc("col_mit").collection("quizzes").where("userId", "==", ALICE_UID).get()
  );
  await assertSucceeds(
    aliceDb.collection("colleges").doc("col_mit").collection("quizzes").doc("quiz_private").update({
      title: "Personal Revision Updated",
      visibility: "PUBLIC",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(
    aliceDb.collection("colleges").doc("col_mit").collection("quizzes").doc("quiz_private").delete()
  );
});




