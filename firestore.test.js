const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_reader_1";
const BOB_UID = "bob_reader_2";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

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

test("Unauthenticated user cannot read or write user books, highlights, or bookmarks", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/books`).get());
  await assertFails(
    unauthDb.collection(`users/${ALICE_UID}/books`).doc("book_1").set({
      userId: ALICE_UID,
      title: "Dom Casmurro",
      author: "Machado de Assis",
      format: "EPUB",
      totalChapters: 10,
      currentChapterIndex: 0,
      currentCharOffset: 0,
      progressPercent: 0.0,
      coverColorHex: "#1B2238",
      collectionTag: "Clássicos",
      lastReadAt: new Date(Date.now() - 1000),
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/highlights`).get());
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/bookmarks`).get());
});

test("Owner can create, list, and partially update books with Kotlin-aligned payloads", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/books`).doc("book_dom_casmurro").set({
      userId: ALICE_UID,
      title: "Dom Casmurro",
      author: "Machado de Assis",
      format: "EPUB",
      totalChapters: 12,
      currentChapterIndex: 0,
      currentCharOffset: 0,
      progressPercent: 0.0,
      coverColorHex: "#24305E",
      collectionTag: "Clássicos",
      lastReadAt: now,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Filtered/owned subcollection list succeeds
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/books`).get());

  // Progress update succeeds
  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/books`).doc("book_dom_casmurro").update({
      currentChapterIndex: 3,
      currentCharOffset: 420,
      progressPercent: 0.28,
      lastReadAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject ghost field / @DocumentId 'id' / immutable createdAt change
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/books`).doc("book_bad").set({
      id: "book_bad",
      userId: ALICE_UID,
      title: "Invalid",
      author: "Author",
      format: "EPUB",
      totalChapters: 1,
      currentChapterIndex: 0,
      currentCharOffset: 0,
      progressPercent: 0.0,
      coverColorHex: "#000000",
      collectionTag: "Todos",
      lastReadAt: now,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/books`).doc("book_dom_casmurro").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Cross-user isolation blocks Bob from reading or modifying Alice's data", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/highlights`).doc("hl_1").set({
      userId: ALICE_UID,
      bookId: "book_1",
      bookTitle: "Dom Casmurro",
      chapterIndex: 0,
      chapterTitle: "Do Título",
      startOffset: 10,
      endOffset: 42,
      selectedText: "Uma noite destas, vindo da cidade para o Engenho Novo",
      noteText: "Abertura clássica",
      colorKey: "AMBER",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertFails(bobDb.collection(`users/${ALICE_UID}/highlights`).doc("hl_1").get());
  await assertFails(bobDb.collection(`users/${ALICE_UID}/highlights`).get());
  await assertFails(
    bobDb.collection(`users/${ALICE_UID}/highlights`).doc("hl_1").update({
      noteText: "Hacked",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Alice can update her own highlight note & color
  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/highlights`).doc("hl_1").update({
      noteText: "Nota atualizada sobre Capitu",
      colorKey: "MINT",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Owner can create and delete smart bookmarks; invalid timestamps fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/bookmarks`).doc("bm_smart_1").set({
      userId: ALICE_UID,
      bookId: "book_1",
      chapterIndex: 2,
      charOffset: 120,
      title: "Ponto de virada",
      snippet: "Diálogo decisivo sobre o seminário.",
      smart: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Tampered future timestamp must fail
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/bookmarks`).doc("bm_future").set({
      userId: ALICE_UID,
      bookId: "book_1",
      chapterIndex: 0,
      charOffset: 0,
      title: "Futuro",
      snippet: "Trecho",
      smart: false,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/bookmarks`).doc("bm_smart_1").delete()
  );
});

test("Owner can sync valid app_settings and unauthorized or extra secret fields are rejected", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);
  const validPayload = JSON.stringify({ schemaVersion: 1, themeMode: "MIDNIGHT" });

  // Unauthenticated access denied
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/app_settings`).get());

  // Owner create succeeds
  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/app_settings`).doc("default").set({
      userId: ALICE_UID,
      payloadJson: validPayload,
      schemaVersion: 1,
      clientUpdatedAtMillis: Date.now() - 2000,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Other user read/write denied
  await assertFails(bobDb.collection(`users/${ALICE_UID}/app_settings`).doc("default").get());
  await assertFails(
    bobDb.collection(`users/${ALICE_UID}/app_settings`).doc("default").update({
      payloadJson: JSON.stringify({ schemaVersion: 1, themeMode: "PAPER" }),
      schemaVersion: 1,
      clientUpdatedAtMillis: Date.now() - 1000,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Extra top-level secret fields must be rejected
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/app_settings`).doc("bad_secret").set({
      userId: ALICE_UID,
      payloadJson: validPayload,
      schemaVersion: 1,
      clientUpdatedAtMillis: Date.now() - 1000,
      apiKey: "AIzaSHOULD_BE_REJECTED",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Owner update succeeds
  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/app_settings`).doc("default").update({
      payloadJson: JSON.stringify({ schemaVersion: 1, themeMode: "SEPIA" }),
      schemaVersion: 1,
      clientUpdatedAtMillis: Date.now() - 1000,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Invalid schemaVersion rejected
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/app_settings`).doc("bad_schema").set({
      userId: ALICE_UID,
      payloadJson: validPayload,
      schemaVersion: 99,
      clientUpdatedAtMillis: Date.now() - 1000,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/app_settings`).doc("default").delete()
  );
});
