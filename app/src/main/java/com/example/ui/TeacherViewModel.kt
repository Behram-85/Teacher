package com.example.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.unwrapFirestoreException
import com.example.data.model.ChatConversation
import com.example.data.model.ChatMessage
import com.example.data.model.DocumentCategory
import com.example.data.model.KnowledgeDocument
import com.example.data.model.RagCitation
import com.example.data.model.RetrievedChunk
import com.example.data.model.SourceType
import com.example.data.model.StudyCard
import com.example.data.model.StudyDeck
import com.example.data.model.TeachingMode
import com.example.data.model.UserSettings
import com.example.data.repository.TeacherRepository
import com.example.rag.RagEngine
import com.example.rag.TeacherAiService
import com.example.rag.WebPageFetcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "TeacherViewModel"
private const val STOP_TIMEOUT_MS = 5000L

sealed interface DataUiState<out T> {
    data object Loading : DataUiState<Nothing>
    data class Success<T>(val data: T) : DataUiState<T>
    data class Error(val message: String) : DataUiState<Nothing>
}

enum class RagPipelineStage {
    IDLE,
    SEARCHING,
    GENERATING
}

data class ChatComposerState(
    val activeConversationId: String? = null,
    val selectedMode: TeachingMode = TeachingMode.DETAILED,
    val scopeDocId: String = "",
    val pipelineStage: RagPipelineStage = RagPipelineStage.IDLE,
    val streamingText: String = "",
    val activeCitations: List<RagCitation> = emptyList(),
    val pendingUserMessage: String? = null,
    val errorMessage: String? = null
)

data class IngestionState(
    val isProcessing: Boolean = false,
    val statusMessage: String? = null,
    val extractedTitle: String = "",
    val extractedContent: String = "",
    val extractedSourceType: SourceType = SourceType.NOTE,
    val errorMessage: String? = null
)

data class StudyGenerationState(
    val isGenerating: Boolean = false,
    val generatingType: String = "",
    val errorMessage: String? = null
)

enum class UploadStage(val labelTr: String) {
    READING("Dosya okunuyor…"),
    ANALYZING("Yapay zeka içeriği çözümlüyor…"),
    CHUNKING("RAG parçalarına ayrılıyor…"),
    SAVING("Bilgi tabanına kaydediliyor…"),
    COMPLETED("İndekslendi"),
    FAILED("Yükleme başarısız")
}

data class UploadTaskItem(
    val taskId: String,
    val fileName: String,
    val sourceType: SourceType,
    val fileSizeLabel: String,
    val progress: Float,
    val stage: UploadStage,
    val detailMessage: String = "",
    val isError: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
class TeacherViewModel(
    private val repository: TeacherRepository,
    private val aiService: TeacherAiService,
    val currentUserId: String,
    val userDisplayName: String,
    val userEmail: String,
    val userPhotoUrl: String?
) : ViewModel() {

    val settingsState: StateFlow<DataUiState<UserSettings>> = repository.observeUserSettings(currentUserId)
        .map<UserSettings, DataUiState<UserSettings>> { DataUiState.Success(it) }
        .catch { error ->
            val firestoreError = error.unwrapFirestoreException()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w(TAG, "Failed observing settings", root)
            emit(DataUiState.Error(root.localizedMessage ?: "Ayarlar yüklenemedi."))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), DataUiState.Loading)

    val documentsState: StateFlow<DataUiState<List<KnowledgeDocument>>> = repository.observeDocuments(currentUserId)
        .map<List<KnowledgeDocument>, DataUiState<List<KnowledgeDocument>>> { DataUiState.Success(it) }
        .catch { error ->
            val firestoreError = error.unwrapFirestoreException()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w(TAG, "Failed observing documents", root)
            emit(DataUiState.Error(root.localizedMessage ?: "Belgeler yüklenemedi."))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), DataUiState.Loading)

    val conversationsState: StateFlow<DataUiState<List<ChatConversation>>> = repository.observeConversations(currentUserId)
        .map<List<ChatConversation>, DataUiState<List<ChatConversation>>> { DataUiState.Success(it) }
        .catch { error ->
            val firestoreError = error.unwrapFirestoreException()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w(TAG, "Failed observing conversations", root)
            emit(DataUiState.Error(root.localizedMessage ?: "Sohbet geçmişi yüklenemedi."))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), DataUiState.Loading)

    val studyDecksState: StateFlow<DataUiState<List<StudyDeck>>> = repository.observeStudyDecks(currentUserId)
        .map<List<StudyDeck>, DataUiState<List<StudyDeck>>> { DataUiState.Success(it) }
        .catch { error ->
            val firestoreError = error.unwrapFirestoreException()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w(TAG, "Failed observing study decks", root)
            emit(DataUiState.Error(root.localizedMessage ?: "Çalışma setleri yüklenemedi."))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), DataUiState.Loading)

    private val _composerState = MutableStateFlow(ChatComposerState())
    val composerState: StateFlow<ChatComposerState> = _composerState.asStateFlow()

    val messagesState: StateFlow<DataUiState<List<ChatMessage>>> = _composerState
        .map { it.activeConversationId }
        .flatMapLatest { convId ->
            if (convId.isNullOrBlank()) {
                flowOf(DataUiState.Success(emptyList()))
            } else {
                repository.observeMessages(currentUserId, convId)
                    .map<List<ChatMessage>, DataUiState<List<ChatMessage>>> { DataUiState.Success(it) }
                    .catch { error ->
                        val firestoreError = error.unwrapFirestoreException()
                        if (firestoreError == null && error is CancellationException) throw error
                        val root = firestoreError ?: error
                        Log.w(TAG, "Failed observing messages", root)
                        emit(DataUiState.Error(root.localizedMessage ?: "Mesajlar yüklenemedi."))
                    }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), DataUiState.Success(emptyList()))

    private val _ingestionState = MutableStateFlow(IngestionState())
    val ingestionState: StateFlow<IngestionState> = _ingestionState.asStateFlow()

    private val _uploadTasks = MutableStateFlow<List<UploadTaskItem>>(emptyList())
    val uploadTasks: StateFlow<List<UploadTaskItem>> = _uploadTasks.asStateFlow()

    private val _studyGenState = MutableStateFlow(StudyGenerationState())
    val studyGenState: StateFlow<StudyGenerationState> = _studyGenState.asStateFlow()

    private val _retrievalTestResults = MutableStateFlow<List<RetrievedChunk>>(emptyList())
    val retrievalTestResults: StateFlow<List<RetrievedChunk>> = _retrievalTestResults.asStateFlow()

    private val _bannerMessage = MutableStateFlow<String?>(null)
    val bannerMessage: StateFlow<String?> = _bannerMessage.asStateFlow()

    private var activeGenerationJob: Job? = null

    init {
        viewModelScope.launch {
            repository.ensureUserSettings(userDisplayName.ifBlank { "TEACHER Kullanıcısı" })
        }
        viewModelScope.launch {
            settingsState.collect { state ->
                if (state is DataUiState.Success && _composerState.value.activeConversationId == null) {
                    _composerState.update { it.copy(selectedMode = state.data.teachingModeEnum()) }
                }
            }
        }
    }

    fun clearBanner() {
        _bannerMessage.value = null
    }

    fun currentSettings(): UserSettings =
        (settingsState.value as? DataUiState.Success)?.data ?: UserSettings(userId = currentUserId)

    fun currentDocuments(): List<KnowledgeDocument> =
        (documentsState.value as? DataUiState.Success)?.data ?: emptyList()

    // --- CHAT & RAG FLOW ---

    fun startNewConversation(scopeDocId: String = "") {
        activeGenerationJob?.cancel()
        val defaultMode = currentSettings().teachingModeEnum()
        _composerState.value = ChatComposerState(
            activeConversationId = null,
            selectedMode = defaultMode,
            scopeDocId = scopeDocId
        )
    }

    fun selectConversation(conversation: ChatConversation) {
        activeGenerationJob?.cancel()
        _composerState.value = ChatComposerState(
            activeConversationId = conversation.id,
            selectedMode = conversation.teachingModeEnum(),
            scopeDocId = conversation.scopeDocId
        )
    }

    fun updateTeachingMode(mode: TeachingMode) {
        _composerState.update { it.copy(selectedMode = mode) }
        val convId = _composerState.value.activeConversationId
        if (!convId.isNullOrBlank()) {
            viewModelScope.launch {
                repository.updateConversationModeAndScope(convId, mode, _composerState.value.scopeDocId)
            }
        }
    }

    fun updateKnowledgeScope(docId: String) {
        _composerState.update { it.copy(scopeDocId = docId) }
        val convId = _composerState.value.activeConversationId
        if (!convId.isNullOrBlank()) {
            viewModelScope.launch {
                repository.updateConversationModeAndScope(convId, _composerState.value.selectedMode, docId)
            }
        }
    }

    fun deleteConversation(conversationId: String) {
        viewModelScope.launch {
            val result = repository.deleteConversation(conversationId)
            if (result.isSuccess) {
                if (_composerState.value.activeConversationId == conversationId) {
                    startNewConversation()
                }
                _bannerMessage.value = "Sohbet silindi."
            } else {
                _bannerMessage.value = result.exceptionOrNull()?.localizedMessage ?: "Sohbet silinemedi."
            }
        }
    }

    fun stopGenerating() {
        activeGenerationJob?.cancel()
        _composerState.update {
            it.copy(
                pipelineStage = RagPipelineStage.IDLE,
                streamingText = "",
                pendingUserMessage = null
            )
        }
    }

    fun sendQuestion(rawQuestion: String) {
        val question = rawQuestion.trim()
        if (question.isEmpty() || _composerState.value.pipelineStage != RagPipelineStage.IDLE) return

        activeGenerationJob?.cancel()
        activeGenerationJob = viewModelScope.launch {
            val settings = currentSettings()
            val docs = currentDocuments()
            val currentComposer = _composerState.value
            val priorMessages = (messagesState.value as? DataUiState.Success)?.data ?: emptyList()

            _composerState.update {
                it.copy(
                    pipelineStage = RagPipelineStage.SEARCHING,
                    streamingText = "",
                    activeCitations = emptyList(),
                    pendingUserMessage = question,
                    errorMessage = null
                )
            }

            // 1. Ensure conversation exists in Firestore
            var convId = currentComposer.activeConversationId
            var isFirstTurn = false
            if (convId.isNullOrBlank()) {
                val created = repository.createConversation(
                    title = question.take(72),
                    teachingMode = currentComposer.selectedMode,
                    scopeDocId = currentComposer.scopeDocId
                )
                if (created.isFailure) {
                    _composerState.update {
                        it.copy(
                            pipelineStage = RagPipelineStage.IDLE,
                            pendingUserMessage = null,
                            errorMessage = created.exceptionOrNull()?.localizedMessage
                                ?: "Sohbet başlatılamadı."
                        )
                    }
                    return@launch
                }
                convId = created.getOrThrow()
                isFirstTurn = true
                _composerState.update { it.copy(activeConversationId = convId) }
            }

            // 2. Persist user question immediately
            val userSave = repository.appendMessage(
                conversationId = convId,
                role = "user",
                text = question,
                citations = emptyList(),
                updatedTitle = if (isFirstTurn) question.take(72) else null
            )
            if (userSave.isFailure) {
                _composerState.update {
                    it.copy(
                        pipelineStage = RagPipelineStage.IDLE,
                        pendingUserMessage = null,
                        errorMessage = userSave.exceptionOrNull()?.localizedMessage ?: "Soru kaydedilemedi."
                    )
                }
                return@launch
            }

            // 3. Run local hybrid RAG retrieval on background dispatcher
            val retrieved = withContext(Dispatchers.Default) {
                RagEngine.retrieve(
                    query = question,
                    documents = docs,
                    topK = settings.topKInt(),
                    chunkSize = settings.chunkSizeInt(),
                    scopeDocId = currentComposer.scopeDocId
                )
            }

            val citations = retrieved.map { item ->
                RagCitation(
                    docId = item.chunk.docId,
                    docTitle = item.chunk.docTitle,
                    chunkIndex = item.chunk.chunkIndex.toLong(),
                    pageNumber = item.chunk.pageNumber.toLong(),
                    startLine = item.chunk.startLine.toLong(),
                    endLine = item.chunk.endLine.toLong(),
                    scorePercent = item.scorePercent.toLong(),
                    snippet = item.chunk.text.take(360)
                )
            }

            _composerState.update {
                it.copy(
                    pipelineStage = RagPipelineStage.GENERATING,
                    activeCitations = citations,
                    pendingUserMessage = null
                )
            }

            // 4. Stream grounded response via Firebase AI Logic (gemini-3.8-flash)
            var finalResponseText = ""
            try {
                aiService.streamRagAnswer(
                    question = question,
                    retrievedChunks = retrieved,
                    recentHistory = priorMessages,
                    teachingMode = currentComposer.selectedMode,
                    strictGrounding = settings.strictGrounding
                ).collect { partial ->
                    finalResponseText = partial
                    _composerState.update { it.copy(streamingText = partial) }
                }

                // 5. Persist completed assistant message + citations
                val assistantSave = repository.appendMessage(
                    conversationId = convId,
                    role = "assistant",
                    text = finalResponseText,
                    citations = citations
                )
                if (assistantSave.isFailure) {
                    _bannerMessage.value = assistantSave.exceptionOrNull()?.localizedMessage
                        ?: "Yanıt kaydedilirken bir sorun oluştu."
                }
                _composerState.update {
                    it.copy(
                        pipelineStage = RagPipelineStage.IDLE,
                        streamingText = "",
                        activeCitations = emptyList()
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "RAG generation error", e)
                _composerState.update {
                    it.copy(
                        pipelineStage = RagPipelineStage.IDLE,
                        streamingText = "",
                        errorMessage = e.localizedMessage
                            ?: "Yanıt üretilirken bir hata oluştu. Lütfen tekrar deneyin."
                    )
                }
            }
        }
    }

    // --- KNOWLEDGE BASE INGESTION & MANAGEMENT ---

    fun resetIngestionState() {
        _ingestionState.value = IngestionState()
    }

    fun saveDocument(
        editingDocId: String?,
        title: String,
        content: String,
        category: DocumentCategory,
        sourceType: SourceType,
        tagsRaw: String,
        onComplete: () -> Unit
    ) {
        val cleanTitle = title.trim()
        val cleanContent = content.trim()
        if (cleanTitle.isEmpty() || cleanContent.isEmpty()) {
            _ingestionState.update { it.copy(errorMessage = "Başlık ve içerik alanları boş bırakılamaz.") }
            return
        }

        viewModelScope.launch {
            _ingestionState.update { it.copy(isProcessing = true, errorMessage = null, statusMessage = "Parçalara ayrılıyor ve indeksleniyor…") }
            val chunkSize = currentSettings().chunkSizeInt()
            val chunkCount = withContext(Dispatchers.Default) {
                RagEngine.chunkText(cleanContent, targetChunkSize = chunkSize).size.coerceAtLeast(1)
            }
            val tags = tagsRaw.split(",", ";", "#")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .take(10)

            val result = if (editingDocId.isNullOrBlank()) {
                repository.addDocument(
                    title = cleanTitle,
                    content = cleanContent,
                    category = category,
                    sourceType = sourceType,
                    tags = tags,
                    chunkCount = chunkCount
                ).map { Unit }
            } else {
                repository.updateDocument(
                    documentId = editingDocId,
                    title = cleanTitle,
                    content = cleanContent,
                    category = category,
                    tags = tags,
                    chunkCount = chunkCount
                )
            }

            if (result.isSuccess) {
                _ingestionState.value = IngestionState()
                _bannerMessage.value = if (editingDocId.isNullOrBlank()) {
                    "\"$cleanTitle\" ($chunkCount RAG parçası) bilgi tabanına eklendi."
                } else {
                    "\"$cleanTitle\" güncellendi ($chunkCount parça)."
                }
                onComplete()
            } else {
                _ingestionState.update {
                    it.copy(
                        isProcessing = false,
                        statusMessage = null,
                        errorMessage = result.exceptionOrNull()?.localizedMessage ?: "Belge kaydedilemedi."
                    )
                }
            }
        }
    }

    fun importFileFromUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            _ingestionState.update {
                it.copy(
                    isProcessing = true,
                    statusMessage = "Dosya okunuyor…",
                    errorMessage = null
                )
            }
            try {
                val appContext = context.applicationContext
                val mimeType = appContext.contentResolver.getType(uri).orEmpty()
                val fileName = resolveFileName(appContext, uri) ?: "İçe Aktarılan Belge"
                val isPdf = mimeType.contains("pdf", ignoreCase = true) || fileName.endsWith(".pdf", ignoreCase = true)

                if (isPdf) {
                    _ingestionState.update { it.copy(statusMessage = "PDF içeriği yapay zeka ile çözümleniyor…") }
                    val bytes = withContext(Dispatchers.IO) {
                        appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            ?: throw IllegalStateException("PDF dosyası okunamadı.")
                    }
                    if (bytes.size > 15 * 1024 * 1024) {
                        throw IllegalStateException("PDF dosyası 15 MB sınırını aşıyor.")
                    }
                    val extracted = aiService.extractTextFromPdf(bytes, fileName)
                    _ingestionState.update {
                        it.copy(
                            isProcessing = false,
                            statusMessage = "PDF başarıyla metne dönüştürüldü. İnceleyip kaydedebilirsiniz.",
                            extractedTitle = extracted.suggestedTitle,
                            extractedContent = extracted.extractedText,
                            extractedSourceType = SourceType.PDF
                        )
                    }
                } else {
                    val text = withContext(Dispatchers.IO) {
                        appContext.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                            ?: throw IllegalStateException("Dosya metni okunamadı.")
                    }
                    val clean = text.trim().take(120000)
                    if (clean.isEmpty()) throw IllegalStateException("Seçilen dosya boş görünüyor.")
                    val cleanTitle = fileName.substringBeforeLast(".").ifBlank { fileName }.take(180)
                    _ingestionState.update {
                        it.copy(
                            isProcessing = false,
                            statusMessage = "Dosya yüklendi. İnceleyip bilgi tabanına ekleyin.",
                            extractedTitle = cleanTitle,
                            extractedContent = clean,
                            extractedSourceType = SourceType.FILE
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "File import error", e)
                _ingestionState.update {
                    it.copy(
                        isProcessing = false,
                        statusMessage = null,
                        errorMessage = e.localizedMessage ?: "Dosya içe aktarılamadı."
                    )
                }
            }
        }
    }

    fun importNoteFromImageUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            _ingestionState.update {
                it.copy(
                    isProcessing = true,
                    statusMessage = "Görseldeki notlar yapay zeka ile taranıyor (OCR)…",
                    errorMessage = null
                )
            }
            try {
                val appContext = context.applicationContext
                val bitmap = withContext(Dispatchers.IO) {
                    appContext.contentResolver.openInputStream(uri)?.use { stream ->
                        val options = BitmapFactory.Options().apply { inSampleSize = 2 }
                        BitmapFactory.decodeStream(stream, null, options)
                    } ?: throw IllegalStateException("Görsel açılamadı.")
                }
                val extracted = aiService.extractTextFromImage(bitmap)
                _ingestionState.update {
                    it.copy(
                        isProcessing = false,
                        statusMessage = "Notlar başarıyla okundu! Kontrol edip kaydedebilirsiniz.",
                        extractedTitle = extracted.suggestedTitle,
                        extractedContent = extracted.extractedText,
                        extractedSourceType = SourceType.IMAGE
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Image OCR error", e)
                _ingestionState.update {
                    it.copy(
                        isProcessing = false,
                        statusMessage = null,
                        errorMessage = e.localizedMessage ?: "Görselden metin okunamadı."
                    )
                }
            }
        }
    }

    fun importFromWebUrl(rawUrl: String) {
        viewModelScope.launch {
            _ingestionState.update {
                it.copy(
                    isProcessing = true,
                    statusMessage = "Web sayfası indiriliyor ve metni ayrıştırılıyor…",
                    errorMessage = null
                )
            }
            try {
                val fetched = WebPageFetcher.fetchWebPage(rawUrl)
                _ingestionState.update {
                    it.copy(
                        isProcessing = false,
                        statusMessage = "Web sayfası okundu (${fetched.host}). İnceleyip kaydedebilirsiniz.",
                        extractedTitle = fetched.title,
                        extractedContent = fetched.content,
                        extractedSourceType = SourceType.WEB
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Web URL import error", e)
                _ingestionState.update {
                    it.copy(
                        isProcessing = false,
                        statusMessage = null,
                        errorMessage = e.localizedMessage ?: "Web adresi okunamadı."
                    )
                }
            }
        }
    }

    fun toggleDocumentActive(doc: KnowledgeDocument) {
        viewModelScope.launch {
            val res = repository.toggleDocumentActiveInRag(doc.id, !doc.activeInRag)
            if (res.isFailure) {
                _bannerMessage.value = res.exceptionOrNull()?.localizedMessage ?: "Durum güncellenemedi."
            }
        }
    }

    fun deleteDocument(doc: KnowledgeDocument) {
        viewModelScope.launch {
            val res = repository.deleteDocument(doc.id)
            if (res.isSuccess) {
                if (_composerState.value.scopeDocId == doc.id) {
                    updateKnowledgeScope("")
                }
                _bannerMessage.value = "\"${doc.title}\" silindi."
            } else {
                _bannerMessage.value = res.exceptionOrNull()?.localizedMessage ?: "Belge silinemedi."
            }
        }
    }

    // --- STUDY STUDIO (FLASHCARDS & QUIZ) ---

    fun generateStudySet(scopeDocId: String, deckType: String) {
        if (_studyGenState.value.isGenerating) return
        val docs = currentDocuments().filter { doc ->
            doc.activeInRag && (scopeDocId.isBlank() || doc.id == scopeDocId)
        }
        if (docs.isEmpty()) {
            _studyGenState.value = StudyGenerationState(
                errorMessage = "Çalışma seti oluşturmak için önce Kütüphane'ye en az bir aktif kaynak ekleyin."
            )
            return
        }

        viewModelScope.launch {
            _studyGenState.value = StudyGenerationState(isGenerating = true, generatingType = deckType)
            try {
                val sourceTitle = if (scopeDocId.isBlank()) {
                    "Tüm Bilgi Tabanı (${docs.size} Kaynak)"
                } else {
                    docs.first().title
                }
                val combinedContext = docs.joinToString("\n\n---\n\n") { d ->
                    "BAŞLIK: ${d.title}\n${d.content.take(6000)}"
                }
                val (generatedTitle, cards) = if (deckType == "quiz") {
                    aiService.generateQuiz(sourceTitle, combinedContext)
                } else {
                    aiService.generateFlashcards(sourceTitle, combinedContext)
                }

                val saved = repository.saveStudyDeck(
                    title = generatedTitle,
                    sourceDocTitle = sourceTitle,
                    deckType = deckType,
                    cards = cards
                )
                if (saved.isSuccess) {
                    _studyGenState.value = StudyGenerationState()
                    _bannerMessage.value = if (deckType == "quiz") {
                        "\"$generatedTitle\" testi hazır!"
                    } else {
                        "\"$generatedTitle\" bilgi kartları oluşturuldu!"
                    }
                } else {
                    _studyGenState.value = StudyGenerationState(
                        errorMessage = saved.exceptionOrNull()?.localizedMessage ?: "Set kaydedilemedi."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Study set generation error", e)
                _studyGenState.value = StudyGenerationState(
                    errorMessage = e.localizedMessage ?: "Çalışma seti oluşturulamadı."
                )
            }
        }
    }

    fun clearStudyError() {
        _studyGenState.update { it.copy(errorMessage = null) }
    }

    fun updateDeckCards(deckId: String, updatedCards: List<StudyCard>) {
        viewModelScope.launch {
            val res = repository.updateStudyDeckProgress(deckId, updatedCards)
            if (res.isFailure) {
                _bannerMessage.value = res.exceptionOrNull()?.localizedMessage ?: "İlerleme kaydedilemedi."
            }
        }
    }

    fun deleteStudyDeck(deckId: String) {
        viewModelScope.launch {
            val res = repository.deleteStudyDeck(deckId)
            if (res.isSuccess) {
                _bannerMessage.value = "Çalışma seti silindi."
            } else {
                _bannerMessage.value = res.exceptionOrNull()?.localizedMessage ?: "Set silinemedi."
            }
        }
    }

    // --- SETTINGS & RAG DIAGNOSTICS ---

    fun saveRagSettings(
        teachingMode: TeachingMode,
        topK: Int,
        chunkSize: Int,
        strictGrounding: Boolean
    ) {
        viewModelScope.launch {
            val name = currentSettings().displayName.ifBlank { userDisplayName.ifBlank { "TEACHER Kullanıcısı" } }
            val res = repository.updateUserSettings(
                teachingMode = teachingMode,
                topK = topK,
                chunkSize = chunkSize,
                strictGrounding = strictGrounding,
                displayName = name
            )
            if (res.isSuccess) {
                _composerState.update { it.copy(selectedMode = teachingMode) }
                _bannerMessage.value = "RAG motoru ayarları kaydedildi."
            } else {
                _bannerMessage.value = res.exceptionOrNull()?.localizedMessage ?: "Ayarlar kaydedilemedi."
            }
        }
    }

    fun testRagRetrieval(query: String) {
        val clean = query.trim()
        if (clean.isEmpty()) {
            _retrievalTestResults.value = emptyList()
            return
        }
        viewModelScope.launch {
            val settings = currentSettings()
            val docs = currentDocuments()
            val results = withContext(Dispatchers.Default) {
                RagEngine.retrieve(
                    query = clean,
                    documents = docs,
                    topK = settings.topKInt(),
                    chunkSize = settings.chunkSizeInt()
                )
            }
            _retrievalTestResults.value = results
        }
    }

    fun dismissUploadTask(taskId: String) {
        _uploadTasks.update { list -> list.filterNot { it.taskId == taskId } }
    }

    fun clearCompletedUploads() {
        _uploadTasks.update { list ->
            list.filter { it.stage != UploadStage.COMPLETED && it.stage != UploadStage.FAILED }
        }
    }

    /**
     * End-to-end multimodal RAG ingestion with live stage & percentage progress tracking
     * for Video, Image, PDF, and Text files.
     */
    fun enqueueDocumentUpload(
        context: Context,
        uri: Uri,
        preferredType: SourceType
    ) {
        val appContext = context.applicationContext
        val taskId = "upload_${System.currentTimeMillis()}_${(100..999).random()}"

        viewModelScope.launch {
            val (resolvedName, sizeBytes) = withContext(Dispatchers.IO) {
                resolveFileMeta(appContext, uri)
            }
            val mimeType = appContext.contentResolver.getType(uri).orEmpty()
            val detectedType = when {
                preferredType == SourceType.VIDEO || mimeType.startsWith("video/", true) -> SourceType.VIDEO
                preferredType == SourceType.IMAGE || mimeType.startsWith("image/", true) -> SourceType.IMAGE
                preferredType == SourceType.PDF || mimeType.contains("pdf", true) ||
                    resolvedName.endsWith(".pdf", true) -> SourceType.PDF
                else -> SourceType.FILE
            }
            val displayFileName = resolvedName.ifBlank {
                when (detectedType) {
                    SourceType.VIDEO -> "Video Kaydı"
                    SourceType.IMAGE -> "Taranan Görüntü"
                    SourceType.PDF -> "PDF Dokümanı"
                    else -> "Metin Belgesi"
                }
            }
            val sizeLabel = formatFileSize(sizeBytes)

            fun updateTask(
                progress: Float,
                stage: UploadStage,
                detail: String = "",
                isError: Boolean = false
            ) {
                _uploadTasks.update { current ->
                    val updated = UploadTaskItem(
                        taskId = taskId,
                        fileName = displayFileName,
                        sourceType = detectedType,
                        fileSizeLabel = sizeLabel,
                        progress = progress.coerceIn(0f, 1f),
                        stage = stage,
                        detailMessage = detail,
                        isError = isError
                    )
                    if (current.any { it.taskId == taskId }) {
                        current.map { if (it.taskId == taskId) updated else it }
                    } else {
                        listOf(updated) + current
                    }
                }
            }

            updateTask(0.12f, UploadStage.READING, "Kaynak cihaza okunuyor…")

            try {
                val (finalTitle, extractedText, defaultTags) = when (detectedType) {
                    SourceType.VIDEO -> {
                        val bytes = withContext(Dispatchers.IO) {
                            appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                                ?: throw IllegalStateException("Video dosyası açılamadı.")
                        }
                        if (bytes.size > 18 * 1024 * 1024) {
                            throw IllegalStateException("Video boyutu 18 MB sınırını aşıyor. Daha kısa bir klip seçin.")
                        }
                        updateTask(0.38f, UploadStage.ANALYZING, "Konuşma ve slayt içeriği çözümleniyor…")
                        val extracted = aiService.extractTextFromVideo(bytes, mimeType, displayFileName)
                        Triple(extracted.suggestedTitle, extracted.extractedText, listOf("video", "transkript"))
                    }
                    SourceType.IMAGE -> {
                        val bitmap = withContext(Dispatchers.IO) {
                            appContext.contentResolver.openInputStream(uri)?.use { stream ->
                                val options = BitmapFactory.Options().apply { inSampleSize = 2 }
                                BitmapFactory.decodeStream(stream, null, options)
                            } ?: throw IllegalStateException("Görüntü dosyası açılamadı.")
                        }
                        updateTask(0.42f, UploadStage.ANALYZING, "Görüntüdeki metin OCR ile okunuyor…")
                        val extracted = aiService.extractTextFromImage(bitmap)
                        Triple(extracted.suggestedTitle, extracted.extractedText, listOf("görsel", "ocr"))
                    }
                    SourceType.PDF -> {
                        val bytes = withContext(Dispatchers.IO) {
                            appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                                ?: throw IllegalStateException("PDF dosyası açılamadı.")
                        }
                        if (bytes.size > 15 * 1024 * 1024) {
                            throw IllegalStateException("PDF boyutu 15 MB sınırını aşıyor.")
                        }
                        updateTask(0.40f, UploadStage.ANALYZING, "PDF sayfaları ve metinleri çıkarılıyor…")
                        val extracted = aiService.extractTextFromPdf(bytes, displayFileName)
                        Triple(extracted.suggestedTitle, extracted.extractedText, listOf("pdf"))
                    }
                    else -> {
                        updateTask(0.45f, UploadStage.ANALYZING, "Metin içeriği ayrıştırılıyor…")
                        val rawText = withContext(Dispatchers.IO) {
                            appContext.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                                ?: throw IllegalStateException("Metin dosyası okunamadı.")
                        }.trim().take(120000)
                        if (rawText.isEmpty()) throw IllegalStateException("Seçilen metin dosyası boş.")
                        val cleanTitle = displayFileName.substringBeforeLast(".").ifBlank { displayFileName }.take(180)
                        Triple(cleanTitle, rawText, listOf("metin"))
                    }
                }

                updateTask(0.76f, UploadStage.CHUNKING, "Sayfa ve satır indeksleri oluşturuluyor…")
                val chunkSize = currentSettings().chunkSizeInt()
                val chunkCount = withContext(Dispatchers.Default) {
                    RagEngine.chunkText(extractedText, targetChunkSize = chunkSize).size.coerceAtLeast(1)
                }

                updateTask(0.90f, UploadStage.SAVING, "$chunkCount RAG parçası buluta yazılıyor…")
                val category = when (detectedType) {
                    SourceType.VIDEO -> DocumentCategory.LECTURE
                    SourceType.PDF -> DocumentCategory.ARTICLE
                    SourceType.IMAGE -> DocumentCategory.LECTURE
                    else -> DocumentCategory.OTHER
                }
                val saveRes = repository.addDocument(
                    title = finalTitle,
                    content = extractedText,
                    category = category,
                    sourceType = detectedType,
                    tags = defaultTags,
                    chunkCount = chunkCount
                )

                if (saveRes.isSuccess) {
                    updateTask(
                        progress = 1.0f,
                        stage = UploadStage.COMPLETED,
                        detail = "\"$finalTitle\" • $chunkCount parça RAG indeksine eklendi"
                    )
                    _bannerMessage.value = "\"$finalTitle\" bilgi tabanına eklendi ($chunkCount parça)."
                } else {
                    val err = saveRes.exceptionOrNull()?.localizedMessage ?: "Buluta kaydedilemedi."
                    updateTask(progress = 1.0f, stage = UploadStage.FAILED, detail = err, isError = true)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Direct upload pipeline failed", e)
                updateTask(
                    progress = 1.0f,
                    stage = UploadStage.FAILED,
                    detail = e.localizedMessage ?: "Dosya işlenemedi.",
                    isError = true
                )
            }
        }
    }

    /**
     * Fetches a public HTTP/HTTPS web page, extracts clean readable text, chunks it for RAG,
     * and saves it into the user's knowledge base with live upload progress updates.
     */
    fun enqueueWebUrlUpload(rawUrl: String) {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return
        val taskId = "web_${System.currentTimeMillis()}_${(100..999).random()}"

        viewModelScope.launch {
            var displayName = trimmed.removePrefix("https://").removePrefix("http://").take(64)
            var sizeLabel = "Web"

            fun updateTask(
                progress: Float,
                stage: UploadStage,
                detail: String = "",
                isError: Boolean = false
            ) {
                _uploadTasks.update { current ->
                    val updated = UploadTaskItem(
                        taskId = taskId,
                        fileName = displayName,
                        sourceType = SourceType.WEB,
                        fileSizeLabel = sizeLabel,
                        progress = progress.coerceIn(0f, 1f),
                        stage = stage,
                        detailMessage = detail,
                        isError = isError
                    )
                    if (current.any { it.taskId == taskId }) {
                        current.map { if (it.taskId == taskId) updated else it }
                    } else {
                        listOf(updated) + current
                    }
                }
            }

            updateTask(0.14f, UploadStage.READING, "Web adresi doğrulanıyor ve bağlanılıyor…")

            try {
                val validated = WebPageFetcher.normalizeAndValidateUrl(trimmed)
                displayName = validated.host?.lowercase() ?: displayName
                updateTask(0.42f, UploadStage.ANALYZING, "Web sayfası indiriliyor ve metin ayıklanıyor…")

                val fetched = WebPageFetcher.fetchWebPage(trimmed)
                displayName = fetched.title
                sizeLabel = formatFileSize(fetched.byteCount)

                updateTask(0.76f, UploadStage.CHUNKING, "Sayfa ve satır indeksleri oluşturuluyor…")
                val chunkSize = currentSettings().chunkSizeInt()
                val chunkCount = withContext(Dispatchers.Default) {
                    RagEngine.chunkText(fetched.content, targetChunkSize = chunkSize).size.coerceAtLeast(1)
                }

                updateTask(0.90f, UploadStage.SAVING, "$chunkCount RAG parçası buluta yazılıyor…")
                val cleanHostTag = fetched.host.removePrefix("www.").take(36)
                val tags = listOfNotNull("web", cleanHostTag.ifBlank { null }).distinct()

                val saveRes = repository.addDocument(
                    title = fetched.title,
                    content = fetched.content,
                    category = DocumentCategory.ARTICLE,
                    sourceType = SourceType.WEB,
                    tags = tags,
                    chunkCount = chunkCount
                )

                if (saveRes.isSuccess) {
                    updateTask(
                        progress = 1.0f,
                        stage = UploadStage.COMPLETED,
                        detail = "\"${fetched.title}\" • $chunkCount parça RAG indeksine eklendi"
                    )
                    _bannerMessage.value = "\"${fetched.title}\" bilgi tabanına eklendi ($chunkCount parça)."
                } else {
                    val err = saveRes.exceptionOrNull()?.localizedMessage ?: "Buluta kaydedilemedi."
                    updateTask(progress = 1.0f, stage = UploadStage.FAILED, detail = err, isError = true)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Web URL upload pipeline failed", e)
                updateTask(
                    progress = 1.0f,
                    stage = UploadStage.FAILED,
                    detail = e.localizedMessage ?: "Web sayfası okunamadı.",
                    isError = true
                )
            }
        }
    }

    private fun resolveFileName(context: Context, uri: Uri): String? =
        resolveFileMeta(context, uri).first.ifBlank { null }

    private fun resolveFileMeta(context: Context, uri: Uri): Pair<String, Long> {
        return try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                    val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else -1L
                    name to size
                } else {
                    "" to -1L
                }
            } ?: ("" to -1L)
        } catch (_: Exception) {
            "" to -1L
        }
    }

    private fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "Dosya"
        val kb = bytes / 1024.0
        return if (kb < 1024.0) {
            "${kb.toInt().coerceAtLeast(1)} KB"
        } else {
            String.format(java.util.Locale.US, "%.1f MB", kb / 1024.0)
        }
    }
}
