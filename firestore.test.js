const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_101";
const BOB_UID = "bob_uid_202";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

const pastDate = (msAgo = 2000) => new Date(Date.now() - msAgo);
const futureDate = () => new Date(Date.now() + 60000);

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

// --- 1. UNAUTHENTICATED ACCESS ---
test("Unauthenticated users cannot read or write any TEACHER collection", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  const ts = pastDate();

  await assertFails(unauth.collection("users").doc(ALICE_UID).get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("documents").get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("conversations").get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("study_decks").get());

  await assertFails(
    unauth.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Anon",
      teachingMode: "detailed",
      topK: 4,
      chunkSize: 700,
      strictGrounding: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

// --- 2. USER SETTINGS ---
test("UserSettings: owner create, partial update, shadow field & future timestamp rejection", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastDate(5000);

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Ayşe Yılmaz",
      teachingMode: "detailed",
      topK: 4,
      chunkSize: 700,
      strictGrounding: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Valid partial update matching TeacherRepository.updateUserSettings
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).update({
      displayName: "Ayşe Y.",
      teachingMode: "socratic",
      topK: 6,
      chunkSize: 900,
      strictGrounding: false,
      updatedAt: pastDate(1000),
    })
  );

  // Cross-user isolation
  await assertFails(bob.collection("users").doc(ALICE_UID).get());
  await assertFails(bob.collection("users").doc(ALICE_UID).update({ topK: 3, updatedAt: pastDate(500) }));

  // Shadow/ghost field injection
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: pastDate(500),
    })
  );

  // Out-of-bounds topK
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      topK: 20,
      updatedAt: pastDate(500),
    })
  );

  // Immutable createdAt tampering
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      createdAt: pastDate(500),
      updatedAt: pastDate(500),
    })
  );

  // Future timestamp rejected
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      topK: 5,
      updatedAt: futureDate(),
    })
  );
});

// --- 3. KNOWLEDGE DOCUMENTS ---
test("KnowledgeDocument: Kotlin create, toggle activeInRag, edit, list, and cross-user denial", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastDate(6000);

  // Mirror TeacherRepository.addDocument payload (NO "id" field)
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("documents").doc("doc_1").set({
      userId: ALICE_UID,
      title: "Yapay Zeka ve RAG Mimarisi",
      content: "Retrieval-Augmented Generation belgelerden bilgi getirerek dil modellerini güçlendirir.",
      summary: "Retrieval-Augmented Generation belgelerden bilgi getirerek dil modellerini güçlendirir.",
      category: "lecture",
      sourceType: "note",
      tags: ["rag", "yapay zeka"],
      chunkCount: 1,
      wordCount: 9,
      activeInRag: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  // List subcollection (mirrors observeDocuments)
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("documents").get());

  // Toggle activeInRag (mirrors toggleDocumentActiveInRag)
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("documents").doc("doc_1").update({
      activeInRag: false,
      updatedAt: pastDate(1000),
    })
  );

  // Edit content & metadata (mirrors updateDocument)
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("documents").doc("doc_1").update({
      title: "RAG Mimarisi Güncel Notlar",
      content: "Güncellenmiş RAG ders notu içeriği.",
      summary: "Güncellenmiş RAG ders notu içeriği.",
      category: "technical",
      tags: ["rag", "bm25"],
      chunkCount: 2,
      wordCount: 5,
      updatedAt: pastDate(500),
    })
  );

  // Reject @DocumentId "id" key in payload
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("documents").doc("doc_2").set({
      id: "doc_2",
      userId: ALICE_UID,
      title: "Hatalı Belge",
      content: "Test",
      summary: "Test",
      category: "lecture",
      sourceType: "note",
      tags: [],
      chunkCount: 1,
      wordCount: 1,
      activeInRag: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject cross-user read, list, update, delete
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("documents").get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("documents").doc("doc_1").get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("documents").doc("doc_1").delete());

  // Owner delete succeeds
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("documents").doc("doc_1").delete());

  // Video sourceType succeeds; unsupported sourceType fails
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("documents").doc("doc_video").set({
      userId: ALICE_UID,
      title: "Ders Kaydı Videosu",
      content: "[00:00] Yapay zeka temelleri anlatımı.",
      summary: "[00:00] Yapay zeka temelleri anlatımı.",
      category: "lecture",
      sourceType: "video",
      tags: ["video"],
      chunkCount: 1,
      wordCount: 5,
      activeInRag: true,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("documents").doc("doc_web").set({
      userId: ALICE_UID,
      title: "Web Makalesi",
      content: "Kaynak Web Adresi: https://example.com\nRAG mimarisi web kaynaklarını da destekler.",
      summary: "RAG mimarisi web kaynaklarını da destekler.",
      category: "article",
      sourceType: "web",
      tags: ["web", "example.com"],
      chunkCount: 1,
      wordCount: 8,
      activeInRag: true,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("documents").doc("doc_bad_src").set({
      userId: ALICE_UID,
      title: "Geçersiz Tür",
      content: "Test",
      summary: "Test",
      category: "lecture",
      sourceType: "exe",
      tags: [],
      chunkCount: 1,
      wordCount: 1,
      activeInRag: true,
      createdAt: created,
      updatedAt: created,
    })
  );
});

// --- 4. CONVERSATIONS & MESSAGES ---
test("Conversations & Messages: parent existence check, append-only messages, and isolation", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastDate(8000);

  // Orphaned message before conversation exists MUST fail
  await assertFails(
    alice
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .doc("conv_missing")
      .collection("messages")
      .doc("msg_orphan")
      .set({
        userId: ALICE_UID,
        conversationId: "conv_missing",
        role: "user",
        text: "Yetim mesaj",
        citations: [],
        createdAt: created,
      })
  );

  // Create conversation (mirrors createConversation)
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("conversations").doc("conv_1").set({
      userId: ALICE_UID,
      title: "RAG Mimarisi Soruları",
      lastMessagePreview: "",
      teachingMode: "socratic",
      scopeDocId: "",
      messageCount: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Append user & assistant messages with citations (mirrors appendMessage)
  await assertSucceeds(
    alice
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .doc("conv_1")
      .collection("messages")
      .doc("msg_1")
      .set({
        userId: ALICE_UID,
        conversationId: "conv_1",
        role: "assistant",
        text: "RAG sistemi belgelerinizi parçalara ayırır [Kaynak 1].",
        citations: [
          {
            docId: "doc_1",
            docTitle: "Yapay Zeka ve RAG",
            chunkIndex: 1,
            pageNumber: 2,
            startLine: 14,
            endLine: 26,
            scorePercent: 92,
            snippet: "Retrieval-Augmented Generation...",
          },
        ],
        createdAt: pastDate(2000),
      })
  );

  // Messages are immutable (update rejected)
  await assertFails(
    alice
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .doc("conv_1")
      .collection("messages")
      .doc("msg_1")
      .update({ text: "Değiştirilmiş" })
  );

  // Conversation preview/count update succeeds
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("conversations").doc("conv_1").update({
      title: "RAG Nedir?",
      lastMessagePreview: "RAG sistemi belgelerinizi parçalara ayırır...",
      messageCount: 1,
      updatedAt: pastDate(1000),
    })
  );

  // List messages & conversations
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("conversations").get());
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("conversations").doc("conv_1").collection("messages").get()
  );

  // Cross-user isolation
  await assertFails(
    bob.collection("users").doc(ALICE_UID).collection("conversations").doc("conv_1").collection("messages").get()
  );
});

// --- 5. STUDY DECKS ---
test("StudyDeck: create, update progress, bounds check, and isolation", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastDate(5000);

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("study_decks").doc("deck_1").set({
      userId: ALICE_UID,
      title: "RAG Bilgi Kartları",
      sourceDocTitle: "Yapay Zeka Notları",
      deckType: "flashcards",
      cards: [
        {
          question: "RAG nedir?",
          answer: "Belgelerden ilgili parçaları bulup LLM yanıtını güçlendiren yöntemdir.",
          sourceExcerpt: "Yapay Zeka Notları",
          options: [],
          correctIndex: 0,
          mastered: false,
        },
      ],
      masteredCount: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("study_decks").doc("deck_1").update({
      cards: [
        {
          question: "RAG nedir?",
          answer: "Belgelerden ilgili parçaları bulup LLM yanıtını güçlendiren yöntemdir.",
          sourceExcerpt: "Yapay Zeka Notları",
          options: [],
          correctIndex: 0,
          mastered: true,
        },
      ],
      masteredCount: 1,
      updatedAt: pastDate(1000),
    })
  );

  // Empty cards array rejected
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("study_decks").doc("deck_empty").set({
      userId: ALICE_UID,
      title: "Boş Set",
      sourceDocTitle: "Kaynak",
      deckType: "flashcards",
      cards: [],
      masteredCount: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertFails(bob.collection("users").doc(ALICE_UID).collection("study_decks").get());
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("study_decks").doc("deck_1").delete());
});
