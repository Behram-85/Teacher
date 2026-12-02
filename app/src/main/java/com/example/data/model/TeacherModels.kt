package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class TeachingMode(val wireValue: String, val labelTr: String, val subtitleTr: String) {
    SOCRATIC("socratic", "Sokratik", "Yönlendirici sorularla düşündürerek öğretir"),
    DETAILED("detailed", "Detaylı Ders", "Adım adım örneklerle kapsamlı anlatır"),
    CONCISE("concise", "Hızlı Özet", "Kısa, net ve maddeli yanıtlar verir"),
    ACADEMIC("academic", "Akademik", "Kavramsal derinlik ve teknik titizlikle açıklar");

    companion object {
        fun fromWire(value: String?): TeachingMode =
            entries.firstOrNull { it.wireValue == value } ?: DETAILED
    }
}

enum class DocumentCategory(val wireValue: String, val labelTr: String) {
    LECTURE("lecture", "Ders Notu"),
    ARTICLE("article", "Makale"),
    BOOK("book", "Kitap"),
    TECHNICAL("technical", "Kod & Teknik"),
    OTHER("other", "Diğer");

    companion object {
        fun fromWire(value: String?): DocumentCategory =
            entries.firstOrNull { it.wireValue == value } ?: LECTURE
    }
}

enum class SourceType(val wireValue: String, val labelTr: String) {
    NOTE("note", "Not"),
    FILE("file", "Dosya"),
    PDF("pdf", "PDF"),
    IMAGE("image", "Görsel OCR"),
    VIDEO("video", "Video"),
    WEB("web", "Web");

    companion object {
        fun fromWire(value: String?): SourceType =
            entries.firstOrNull { it.wireValue == value } ?: NOTE
    }
}

@Keep
@IgnoreExtraProperties
data class UserSettings(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val teachingMode: String = TeachingMode.DETAILED.wireValue,
    val topK: Long = 4L,
    val chunkSize: Long = 700L,
    val strictGrounding: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun teachingModeEnum(): TeachingMode = TeachingMode.fromWire(teachingMode)
    fun topKInt(): Int = topK.toInt().coerceIn(2, 8)
    fun chunkSizeInt(): Int = chunkSize.toInt().coerceIn(400, 1200)
}

@Keep
@IgnoreExtraProperties
data class KnowledgeDocument(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val content: String = "",
    val summary: String = "",
    val category: String = DocumentCategory.LECTURE.wireValue,
    val sourceType: String = SourceType.NOTE.wireValue,
    val tags: List<String> = emptyList(),
    val chunkCount: Long = 1L,
    val wordCount: Long = 0L,
    val activeInRag: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun categoryEnum(): DocumentCategory = DocumentCategory.fromWire(category)
    fun sourceTypeEnum(): SourceType = SourceType.fromWire(sourceType)
}

@Keep
@IgnoreExtraProperties
data class ChatConversation(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val lastMessagePreview: String = "",
    val teachingMode: String = TeachingMode.DETAILED.wireValue,
    val scopeDocId: String = "",
    val messageCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun teachingModeEnum(): TeachingMode = TeachingMode.fromWire(teachingMode)
}

@Keep
@IgnoreExtraProperties
data class RagCitation(
    val docId: String = "",
    val docTitle: String = "",
    val chunkIndex: Long = 0L,
    val pageNumber: Long = 1L,
    val startLine: Long = 1L,
    val endLine: Long = 1L,
    val scorePercent: Long = 0L,
    val snippet: String = ""
) {
    fun formatLocationLabel(): String =
        if (startLine == endLine) {
            "Sayfa $pageNumber • Satır $startLine"
        } else {
            "Sayfa $pageNumber • Satır $startLine-$endLine"
        }

    fun toFirestoreMap(): Map<String, Any> = mapOf(
        "docId" to docId.take(128),
        "docTitle" to docTitle.take(180),
        "chunkIndex" to chunkIndex,
        "pageNumber" to pageNumber.coerceAtLeast(1L),
        "startLine" to startLine.coerceAtLeast(1L),
        "endLine" to endLine.coerceAtLeast(startLine.coerceAtLeast(1L)),
        "scorePercent" to scorePercent.coerceIn(0L, 100L),
        "snippet" to snippet.take(400)
    )

    companion object {
        fun fromMap(map: Map<*, *>): RagCitation {
            val start = (map["startLine"] as? Number)?.toLong()?.coerceAtLeast(1L) ?: 1L
            val end = (map["endLine"] as? Number)?.toLong()?.coerceAtLeast(start) ?: start
            return RagCitation(
                docId = (map["docId"] as? String).orEmpty(),
                docTitle = (map["docTitle"] as? String).orEmpty(),
                chunkIndex = (map["chunkIndex"] as? Number)?.toLong() ?: 0L,
                pageNumber = (map["pageNumber"] as? Number)?.toLong()?.coerceAtLeast(1L) ?: 1L,
                startLine = start,
                endLine = end,
                scorePercent = (map["scorePercent"] as? Number)?.toLong() ?: 0L,
                snippet = (map["snippet"] as? String).orEmpty()
            )
        }
    }
}

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val conversationId: String = "",
    val role: String = "user",
    val text: String = "",
    val citations: List<Map<String, Any>> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    fun parsedCitations(): List<RagCitation> =
        citations.map { RagCitation.fromMap(it) }
}

@Keep
@IgnoreExtraProperties
data class StudyCard(
    val question: String = "",
    val answer: String = "",
    val sourceExcerpt: String = "",
    val options: List<String> = emptyList(),
    val correctIndex: Int = 0,
    val mastered: Boolean = false
) {
    fun toFirestoreMap(): Map<String, Any> = mapOf(
        "question" to question.take(400),
        "answer" to answer.take(1000),
        "sourceExcerpt" to sourceExcerpt.take(350),
        "options" to options.take(4).map { it.take(240) },
        "correctIndex" to correctIndex.toLong(),
        "mastered" to mastered
    )

    companion object {
        fun fromMap(map: Map<*, *>): StudyCard {
            val rawOptions = (map["options"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
            return StudyCard(
                question = (map["question"] as? String).orEmpty(),
                answer = (map["answer"] as? String).orEmpty(),
                sourceExcerpt = (map["sourceExcerpt"] as? String).orEmpty(),
                options = rawOptions,
                correctIndex = (map["correctIndex"] as? Number)?.toInt() ?: 0,
                mastered = (map["mastered"] as? Boolean) ?: false
            )
        }
    }
}

@Keep
@IgnoreExtraProperties
data class StudyDeck(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val sourceDocTitle: String = "",
    val deckType: String = "flashcards",
    val cards: List<Map<String, Any>> = emptyList(),
    val masteredCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun parsedCards(): List<StudyCard> = cards.map { StudyCard.fromMap(it) }
}

data class DocumentChunk(
    val docId: String,
    val docTitle: String,
    val category: String,
    val tags: List<String>,
    val chunkIndex: Int,
    val totalChunks: Int,
    val pageNumber: Int,
    val startLine: Int,
    val endLine: Int,
    val text: String
)

data class RetrievedChunk(
    val chunk: DocumentChunk,
    val rawScore: Double,
    val scorePercent: Int,
    val matchedTerms: List<String>
)
