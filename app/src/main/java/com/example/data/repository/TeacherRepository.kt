package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.core.unwrapFirestoreException
import com.example.data.model.ChatConversation
import com.example.data.model.ChatMessage
import com.example.data.model.DocumentCategory
import com.example.data.model.KnowledgeDocument
import com.example.data.model.RagCitation
import com.example.data.model.SourceType
import com.example.data.model.StudyCard
import com.example.data.model.StudyDeck
import com.example.data.model.TeachingMode
import com.example.data.model.UserSettings
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class TeacherRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Firestore erişimi için Google ile giriş yapmalısınız.")

    private fun userDoc(uid: String) = db.collection("users").document(uid)

    // --- USER SETTINGS ---
    fun observeUserSettings(userId: String): Flow<UserSettings> = flow {
        val path = "users/$userId"
        emitAll(
            userDoc(userId)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserSettings::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        ) ?: UserSettings(userId = userId)
                    } else {
                        UserSettings(
                            userId = userId,
                            displayName = auth.currentUser?.displayName.orEmpty().take(100)
                        )
                    }
                }
                .catch { error ->
                    val firestoreError = error.unwrapFirestoreException()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun ensureUserSettings(displayName: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Oturum açık değil."))
        val path = "users/$uid"
        return try {
            val docRef = userDoc(uid)
            val snap = docRef.get().await()
            if (!snap.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to displayName.trim().take(100),
                    "teachingMode" to TeachingMode.DETAILED.wireValue,
                    "topK" to 4L,
                    "chunkSize" to 700L,
                    "strictGrounding" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateUserSettings(
        teachingMode: TeachingMode,
        topK: Int,
        chunkSize: Int,
        strictGrounding: Boolean,
        displayName: String
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Oturum açık değil."))
        val path = "users/$uid"
        return try {
            val docRef = userDoc(uid)
            val snap = docRef.get().await()
            val clampedTopK = topK.coerceIn(2, 8).toLong()
            val clampedChunk = chunkSize.coerceIn(400, 1200).toLong()
            val safeName = displayName.trim().take(100)
            if (!snap.exists()) {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "displayName" to safeName,
                        "teachingMode" to teachingMode.wireValue,
                        "topK" to clampedTopK,
                        "chunkSize" to clampedChunk,
                        "strictGrounding" to strictGrounding,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.update(
                    mapOf(
                        "displayName" to safeName,
                        "teachingMode" to teachingMode.wireValue,
                        "topK" to clampedTopK,
                        "chunkSize" to clampedChunk,
                        "strictGrounding" to strictGrounding,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- KNOWLEDGE BASE DOCUMENTS ---
    fun observeDocuments(userId: String): Flow<List<KnowledgeDocument>> = flow {
        val path = "users/$userId/documents"
        emitAll(
            userDoc(userId).collection("documents")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        KnowledgeDocument::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = error.unwrapFirestoreException()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun addDocument(
        title: String,
        content: String,
        category: DocumentCategory,
        sourceType: SourceType,
        tags: List<String>,
        chunkCount: Int
    ): Result<String> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/documents"
        return try {
            val uid = requireUserId()
            val cleanTitle = title.trim().take(180)
            val cleanContent = content.trim().take(120000)
            require(cleanTitle.isNotEmpty()) { "Belge başlığı boş olamaz." }
            require(cleanContent.isNotEmpty()) { "Belge içeriği boş olamaz." }
            val cleanTags = tags.map { it.trim().take(40) }.filter { it.isNotEmpty() }.distinct().take(10)
            val summary = cleanContent.replace(Regex("\\s+"), " ").take(240)
            val wordCount = cleanContent.split(Regex("\\s+")).count { it.isNotBlank() }.coerceIn(0, 50000)
            val safeChunks = chunkCount.coerceIn(1, 500)

            val docRef = userDoc(uid).collection("documents").document()
            path = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "title" to cleanTitle,
                "content" to cleanContent,
                "summary" to summary,
                "category" to category.wireValue,
                "sourceType" to sourceType.wireValue,
                "tags" to cleanTags,
                "chunkCount" to safeChunks.toLong(),
                "wordCount" to wordCount.toLong(),
                "activeInRag" to true,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateDocument(
        documentId: String,
        title: String,
        content: String,
        category: DocumentCategory,
        tags: List<String>,
        chunkCount: Int
    ): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/documents/$documentId"
        return try {
            val uid = requireUserId()
            require(documentId.isNotBlank()) { "Belge kimliği geçersiz." }
            val cleanTitle = title.trim().take(180)
            val cleanContent = content.trim().take(120000)
            require(cleanTitle.isNotEmpty()) { "Belge başlığı boş olamaz." }
            require(cleanContent.isNotEmpty()) { "Belge içeriği boş olamaz." }
            val cleanTags = tags.map { it.trim().take(40) }.filter { it.isNotEmpty() }.distinct().take(10)
            val summary = cleanContent.replace(Regex("\\s+"), " ").take(240)
            val wordCount = cleanContent.split(Regex("\\s+")).count { it.isNotBlank() }.coerceIn(0, 50000)

            val docRef = userDoc(uid).collection("documents").document(documentId)
            path = docRef.path
            docRef.update(
                mapOf(
                    "title" to cleanTitle,
                    "content" to cleanContent,
                    "summary" to summary,
                    "category" to category.wireValue,
                    "tags" to cleanTags,
                    "chunkCount" to chunkCount.coerceIn(1, 500).toLong(),
                    "wordCount" to wordCount.toLong(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleDocumentActiveInRag(documentId: String, activeInRag: Boolean): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/documents/$documentId"
        return try {
            val uid = requireUserId()
            require(documentId.isNotBlank()) { "Belge kimliği geçersiz." }
            val docRef = userDoc(uid).collection("documents").document(documentId)
            path = docRef.path
            docRef.update(
                mapOf(
                    "activeInRag" to activeInRag,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteDocument(documentId: String): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/documents/$documentId"
        return try {
            val uid = requireUserId()
            require(documentId.isNotBlank()) { "Belge kimliği geçersiz." }
            val docRef = userDoc(uid).collection("documents").document(documentId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- CONVERSATIONS & MESSAGES ---
    fun observeConversations(userId: String): Flow<List<ChatConversation>> = flow {
        val path = "users/$userId/conversations"
        emitAll(
            userDoc(userId).collection("conversations")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ChatConversation::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = error.unwrapFirestoreException()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeMessages(userId: String, conversationId: String): Flow<List<ChatMessage>> = flow {
        if (conversationId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/conversations/$conversationId/messages"
        emitAll(
            userDoc(userId).collection("conversations").document(conversationId)
                .collection("messages")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ChatMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = error.unwrapFirestoreException()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createConversation(
        title: String,
        teachingMode: TeachingMode,
        scopeDocId: String = ""
    ): Result<String> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/conversations"
        return try {
            val uid = requireUserId()
            val cleanTitle = title.trim().ifEmpty { "Yeni Sohbet" }.take(140)
            val docRef = userDoc(uid).collection("conversations").document()
            path = docRef.path
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "title" to cleanTitle,
                    "lastMessagePreview" to "",
                    "teachingMode" to teachingMode.wireValue,
                    "scopeDocId" to scopeDocId.take(128),
                    "messageCount" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateConversationModeAndScope(
        conversationId: String,
        teachingMode: TeachingMode,
        scopeDocId: String
    ): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/conversations/$conversationId"
        return try {
            val uid = requireUserId()
            require(conversationId.isNotBlank())
            val docRef = userDoc(uid).collection("conversations").document(conversationId)
            path = docRef.path
            docRef.update(
                mapOf(
                    "teachingMode" to teachingMode.wireValue,
                    "scopeDocId" to scopeDocId.take(128),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun appendMessage(
        conversationId: String,
        role: String,
        text: String,
        citations: List<RagCitation>,
        updatedTitle: String? = null
    ): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/conversations/$conversationId/messages"
        return try {
            val uid = requireUserId()
            require(conversationId.isNotBlank()) { "Sohbet kimliği geçersiz." }
            val cleanText = text.trim().take(40000)
            require(cleanText.isNotEmpty()) { "Mesaj metni boş olamaz." }
            val convRef = userDoc(uid).collection("conversations").document(conversationId)
            val msgRef = convRef.collection("messages").document()
            path = msgRef.path

            val msgPayload = mapOf(
                "userId" to uid,
                "conversationId" to conversationId,
                "role" to if (role == "assistant") "assistant" else "user",
                "text" to cleanText,
                "citations" to citations.take(10).map { it.toFirestoreMap() },
                "createdAt" to FieldValue.serverTimestamp()
            )
            msgRef.set(msgPayload).await()

            val convUpdate = mutableMapOf<String, Any>(
                "lastMessagePreview" to cleanText.replace(Regex("\\s+"), " ").take(280),
                "messageCount" to FieldValue.increment(1L),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!updatedTitle.isNullOrBlank()) {
                convUpdate["title"] = updatedTitle.trim().take(140)
            }
            convRef.update(convUpdate).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteConversation(conversationId: String): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/conversations/$conversationId"
        return try {
            val uid = requireUserId()
            require(conversationId.isNotBlank())
            val convRef = userDoc(uid).collection("conversations").document(conversationId)
            path = convRef.path
            val messages = convRef.collection("messages").get().await()
            for (doc in messages.documents) {
                doc.reference.delete().await()
            }
            convRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- STUDY DECKS ---
    fun observeStudyDecks(userId: String): Flow<List<StudyDeck>> = flow {
        val path = "users/$userId/study_decks"
        emitAll(
            userDoc(userId).collection("study_decks")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        StudyDeck::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = error.unwrapFirestoreException()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveStudyDeck(
        title: String,
        sourceDocTitle: String,
        deckType: String,
        cards: List<StudyCard>
    ): Result<String> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/study_decks"
        return try {
            val uid = requireUserId()
            val safeCards = cards.take(20)
            require(safeCards.isNotEmpty()) { "Çalışma seti en az 1 kart içermelidir." }
            val docRef = userDoc(uid).collection("study_decks").document()
            path = docRef.path
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "title" to title.trim().ifEmpty { "Çalışma Seti" }.take(180),
                    "sourceDocTitle" to sourceDocTitle.trim().ifEmpty { "Tüm Bilgi Tabanı" }.take(180),
                    "deckType" to if (deckType == "quiz") "quiz" else "flashcards",
                    "cards" to safeCards.map { it.toFirestoreMap() },
                    "masteredCount" to safeCards.count { it.mastered }.toLong(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateStudyDeckProgress(deckId: String, cards: List<StudyCard>): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/study_decks/$deckId"
        return try {
            val uid = requireUserId()
            require(deckId.isNotBlank())
            val safeCards = cards.take(20)
            require(safeCards.isNotEmpty())
            val docRef = userDoc(uid).collection("study_decks").document(deckId)
            path = docRef.path
            docRef.update(
                mapOf(
                    "cards" to safeCards.map { it.toFirestoreMap() },
                    "masteredCount" to safeCards.count { it.mastered }.coerceIn(0, 20).toLong(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteStudyDeck(deckId: String): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/study_decks/$deckId"
        return try {
            val uid = requireUserId()
            require(deckId.isNotBlank())
            val docRef = userDoc(uid).collection("study_decks").document(deckId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
