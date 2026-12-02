package com.example.rag

import android.graphics.Bitmap
import android.util.Log
import com.example.data.model.ChatMessage
import com.example.data.model.RetrievedChunk
import com.example.data.model.StudyCard
import com.example.data.model.TeachingMode
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "TeacherAiService"
private const val DEFAULT_MODEL = "gemini-3.8-flash"

data class ExtractedDocumentResult(
    val suggestedTitle: String,
    val extractedText: String
)

class TeacherAiService {

    private val chatModel by lazy {
        Firebase.ai.generativeModel(modelName = DEFAULT_MODEL)
    }

    private val flashcardModel by lazy {
        val cardSchema = Schema.obj(
            properties = mapOf(
                "question" to Schema.string(description = "Kartın ön yüzündeki net soru veya kavram"),
                "answer" to Schema.string(description = "Kartın arka yüzündeki anlaşılır, kaynak temelli cevap"),
                "sourceExcerpt" to Schema.string(description = "Bilginin alındığı kaynak belge adı veya kısa alıntı")
            )
        )
        val deckSchema = Schema.obj(
            properties = mapOf(
                "deckTitle" to Schema.string(description = "Çalışma seti için kısa ve açıklayıcı Türkçe başlık"),
                "cards" to Schema.array(
                    items = cardSchema,
                    description = "Kaynaklara dayalı 6 adet bilgi kartı"
                )
            )
        )
        Firebase.ai.generativeModel(
            modelName = DEFAULT_MODEL,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = deckSchema
            }
        )
    }

    private val quizModel by lazy {
        val questionSchema = Schema.obj(
            properties = mapOf(
                "question" to Schema.string(description = "Çoktan seçmeli soru metni"),
                "options" to Schema.array(
                    items = Schema.string(),
                    description = "Tam 4 adet cevap şıkkı"
                ),
                "correctIndex" to Schema.integer(description = "Doğru şıkkın 0-3 arası indeksi"),
                "explanation" to Schema.string(description = "Doğru cevabın kısa ve öğretici açıklaması"),
                "sourceExcerpt" to Schema.string(description = "İlgili kaynak belge adı veya kısa alıntı")
            )
        )
        val quizSchema = Schema.obj(
            properties = mapOf(
                "quizTitle" to Schema.string(description = "Test için kısa Türkçe başlık"),
                "questions" to Schema.array(
                    items = questionSchema,
                    description = "Kaynaklara dayalı 5 adet çoktan seçmeli soru"
                )
            )
        )
        Firebase.ai.generativeModel(
            modelName = DEFAULT_MODEL,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = quizSchema
            }
        )
    }

    private val extractionModel by lazy {
        val extractSchema = Schema.obj(
            properties = mapOf(
                "suggestedTitle" to Schema.string(description = "Belge için kısa ve açıklayıcı başlık"),
                "extractedText" to Schema.string(description = "Belgedeki veya fotoğraftaki tüm metnin düzenli, temiz transkripsiyonu")
            )
        )
        Firebase.ai.generativeModel(
            modelName = DEFAULT_MODEL,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = extractSchema
            }
        )
    }

    fun streamRagAnswer(
        question: String,
        retrievedChunks: List<RetrievedChunk>,
        recentHistory: List<ChatMessage>,
        teachingMode: TeachingMode,
        strictGrounding: Boolean
    ): Flow<String> = flow {
        val prompt = buildRagPrompt(
            question = question,
            retrievedChunks = retrievedChunks,
            recentHistory = recentHistory,
            teachingMode = teachingMode,
            strictGrounding = strictGrounding
        )
        val accumulated = StringBuilder()
        try {
            withTimeout(60_000L) {
                chatModel.generateContentStream(prompt).collect { chunk ->
                    val piece = chunk.text.orEmpty()
                    if (piece.isNotEmpty()) {
                        accumulated.append(piece)
                        emit(accumulated.toString())
                    }
                }
            }
            if (accumulated.isBlank()) {
                throw IllegalStateException("Yapay zeka boş yanıt döndürdü. Lütfen tekrar deneyin.")
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "RAG stream timed out", e)
            throw IllegalStateException("Yanıt 60 saniye içinde tamamlanamadı. Lütfen tekrar deneyin.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "RAG streaming failed", e)
            throw e
        }
    }

    suspend fun generateFlashcards(
        sourceTitle: String,
        contextText: String
    ): Pair<String, List<StudyCard>> {
        val prompt = """
            Sen TEACHER adlı kişisel bir RAG öğretmenisin.
            Aşağıdaki kişisel bilgi tabanı içeriğine dayanarak öğrencinin konuyu pekiştirmesi için 6 adet yüksek kaliteli bilgi kartı (flashcard) oluştur.
            Tüm sorular ve cevaplar Türkçe ve yalnızca verilen kaynak içeriğine sadık olmalıdır.

            Kaynak: $sourceTitle
            İçerik:
            ${contextText.take(18000)}
        """.trimIndent()

        try {
            val response = withTimeout(60_000L) {
                flashcardModel.generateContent(prompt)
            }
            val jsonStr = response.text ?: throw IllegalStateException("Boş çalışma seti döndü.")
            val json = JSONObject(jsonStr)
            val deckTitle = json.optString("deckTitle", "$sourceTitle • Bilgi Kartları")
            val arr = json.getJSONArray("cards")
            val cards = buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        StudyCard(
                            question = obj.optString("question").trim(),
                            answer = obj.optString("answer").trim(),
                            sourceExcerpt = obj.optString("sourceExcerpt", sourceTitle).trim(),
                            mastered = false
                        )
                    )
                }
            }.filter { it.question.isNotBlank() && it.answer.isNotBlank() }
            if (cards.isEmpty()) throw IllegalStateException("Kartlar oluşturulamadı.")
            return deckTitle to cards
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Flashcard generation timed out", e)
            throw IllegalStateException("Bilgi kartı oluşturma zaman aşımına uğradı.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Flashcard generation failed", e)
            throw e
        }
    }

    suspend fun generateQuiz(
        sourceTitle: String,
        contextText: String
    ): Pair<String, List<StudyCard>> {
        val prompt = """
            Sen TEACHER adlı kişisel bir RAG öğretmenisin.
            Aşağıdaki kişisel kaynak içeriğinden öğrencinin kavrama düzeyini ölçecek 5 adet çoktan seçmeli soru (her biri tam 4 şıklı) oluştur.
            Tüm sorular, şıklar ve açıklamalar Türkçe ve verilen metne dayalı olmalıdır.

            Kaynak: $sourceTitle
            İçerik:
            ${contextText.take(18000)}
        """.trimIndent()

        try {
            val response = withTimeout(60_000L) {
                quizModel.generateContent(prompt)
            }
            val jsonStr = response.text ?: throw IllegalStateException("Boş test yanıtı döndü.")
            val json = JSONObject(jsonStr)
            val quizTitle = json.optString("quizTitle", "$sourceTitle • Hızlı Test")
            val arr = json.getJSONArray("questions")
            val cards = buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val optArr = obj.optJSONArray("options")
                    val options = buildList {
                        if (optArr != null) {
                            for (j in 0 until optArr.length()) {
                                add(optArr.optString(j).trim())
                            }
                        }
                    }
                    if (options.size >= 2) {
                        add(
                            StudyCard(
                                question = obj.optString("question").trim(),
                                answer = obj.optString("explanation").trim(),
                                sourceExcerpt = obj.optString("sourceExcerpt", sourceTitle).trim(),
                                options = options.take(4),
                                correctIndex = obj.optInt("correctIndex", 0).coerceIn(0, options.size - 1),
                                mastered = false
                            )
                        )
                    }
                }
            }.filter { it.question.isNotBlank() }
            if (cards.isEmpty()) throw IllegalStateException("Test soruları oluşturulamadı.")
            return quizTitle to cards
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Quiz generation timed out", e)
            throw IllegalStateException("Test oluşturma zaman aşımına uğradı.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Quiz generation failed", e)
            throw e
        }
    }

    suspend fun extractTextFromPdf(pdfBytes: ByteArray, fileName: String): ExtractedDocumentResult {
        try {
            val response = withTimeout(60_000L) {
                extractionModel.generateContent(
                    content {
                        inlineData(pdfBytes, "application/pdf")
                        text(
                            "Bu PDF dosyasındaki ($fileName) tüm metni, başlıkları, maddeleri ve önemli tabloları eksiksiz ve temiz düz metin olarak çıkar. " +
                                "Her sayfanın başına mutlaka '[Sayfa 1]', '[Sayfa 2]' şeklinde sayfa etiketi ekle ki sayfa numaraları korunabilsin. " +
                                "Yorum ekleme, yalnızca belgenin gerçek içeriğini düzenli satırlar halinde aktar."
                        )
                    }
                )
            }
            return parseExtractionJson(response.text, fileName)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "PDF extraction timed out", e)
            throw IllegalStateException("PDF okuma işlemi zaman aşımına uğradı.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "PDF extraction failed", e)
            throw e
        }
    }

    suspend fun extractTextFromImage(bitmap: Bitmap): ExtractedDocumentResult {
        try {
            val response = withTimeout(60_000L) {
                extractionModel.generateContent(
                    content {
                        image(bitmap)
                        text(
                            "Bu fotoğraftaki el yazısı veya basılı ders notlarını, slaytları ya da belge metnini eksiksiz ve okunaklı biçimde metne dönüştür. " +
                                "Kısa bir başlık öner ve tüm metni düzenli paragraflar halinde çıkar."
                        )
                    }
                )
            }
            return parseExtractionJson(response.text, "Taranan Not")
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Image OCR timed out", e)
            throw IllegalStateException("Görsel metin okuma zaman aşımına uğradı.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Image OCR failed", e)
            throw e
        }
    }

    suspend fun extractTextFromVideo(
        videoBytes: ByteArray,
        mimeType: String,
        fileName: String
    ): ExtractedDocumentResult {
        val safeMime = if (mimeType.startsWith("video/", ignoreCase = true)) mimeType else "video/mp4"
        try {
            val response = withTimeout(60_000L) {
                extractionModel.generateContent(
                    content {
                        inlineData(videoBytes, safeMime)
                        text(
                            "Bu video dosyasındaki ($fileName) konuşmaları, ekrandaki slayt/tahta yazılarını ve temel kavramları eksiksiz biçimde Türkçe (veya videonun orijinal dilinde) metne dönüştür. " +
                                "Önemli konu geçişlerini zaman damgalı satırlar halinde ([00:00], [01:30] gibi) ve başlıklar altında düzenli biçimde aktar ki kişisel RAG bilgi tabanında kaynak gösterilebilsin."
                        )
                    }
                )
            }
            return parseExtractionJson(response.text, fileName.substringBeforeLast(".").ifBlank { "Video Notu" })
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Video extraction timed out", e)
            throw IllegalStateException("Video analizi 60 saniye içinde tamamlanamadı.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Video extraction failed", e)
            throw e
        }
    }

    private fun parseExtractionJson(raw: String?, fallbackTitle: String): ExtractedDocumentResult {
        val jsonStr = raw ?: throw IllegalStateException("Belgeden metin çıkarılamadı.")
        val json = JSONObject(jsonStr)
        val title = json.optString("suggestedTitle", fallbackTitle).trim().ifEmpty { fallbackTitle }
        val text = json.optString("extractedText").trim()
        if (text.isBlank()) throw IllegalStateException("Belgede okunabilir metin bulunamadı.")
        return ExtractedDocumentResult(suggestedTitle = title.take(180), extractedText = text.take(120000))
    }

    private fun buildRagPrompt(
        question: String,
        retrievedChunks: List<RetrievedChunk>,
        recentHistory: List<ChatMessage>,
        teachingMode: TeachingMode,
        strictGrounding: Boolean
    ): String {
        val personaInstruction = when (teachingMode) {
            TeachingMode.SOCRATIC ->
                "Sokratik bir öğretmen gibi davran: Önce kaynaklardaki temel kavramı netleştir, sonra öğrencinin kavramı derinleştirmesi için sonunda 1-2 düşündürücü kontrol sorusu sor."
            TeachingMode.DETAILED ->
                "Anlaşılır, sabırlı ve kapsamlı bir kişisel öğretmen gibi davran: Konuyu adım adım, düzenli başlıklar/maddeler ve kaynaklardan somut örneklerle açıkla."
            TeachingMode.CONCISE ->
                "Kısa, öz ve doğrudan yanıt ver: En önemli noktaları net maddeler halinde özetle, gereksiz uzatma yapma."
            TeachingMode.ACADEMIC ->
                "Akademik ve analitik bir üslup kullan: Kavramlar arasındaki ilişkileri, tanımları ve kritik ayrıntıları yüksek doğrulukla sentezle."
        }

        val groundingRule = if (strictGrounding) {
            "SIKI KAYNAK KURALI: Yanıtını YALNIZCA aşağıda verilen [Referans N] parçalarına dayandır. Kaynaklarda yer almayan bir bilgi sorulursa bunu açıkça belirt ('Yüklediğiniz belgelerde bu bilgiye rastlanmadı') ve asla uydurma."
        } else {
            "HİBRİT KAYNAK KURALI: Öncelikle aşağıda verilen [Referans N] parçalarını esas al ve bunlara atıf yap. Kendi genel öğretmen bilginle ek açıklama yaparsan, hangi kısmın belgelerden hangi kısmın genel açıklamadan geldiğini açıkça ayır."
        }

        val sourcesBlock = if (retrievedChunks.isEmpty()) {
            "(Kullanıcının aktif bilgi tabanında henüz belge bulunmuyor.)"
        } else {
            retrievedChunks.mapIndexed { idx, item ->
                val loc = if (item.chunk.startLine == item.chunk.endLine) {
                    "Sayfa ${item.chunk.pageNumber}, Satır ${item.chunk.startLine}"
                } else {
                    "Sayfa ${item.chunk.pageNumber}, Satır ${item.chunk.startLine}-${item.chunk.endLine}"
                }
                """
                [Referans ${idx + 1}: ${item.chunk.docTitle} | $loc | Eşleşme: %${item.scorePercent}]
                ${item.chunk.text}
                """.trimIndent()
            }.joinToString("\n\n---\n\n")
        }

        val historyBlock = if (recentHistory.isEmpty()) {
            ""
        } else {
            val formatted = recentHistory.takeLast(6).joinToString("\n") { msg ->
                val speaker = if (msg.role == "user") "Öğrenci" else "TEACHER"
                "$speaker: ${msg.text.take(600)}"
            }
            "\nSON SOHBET GEÇMİŞİ:\n$formatted\n"
        }

        return """
            Sen TEACHER — kullanıcının kişisel belgelerinden öğrenen yapay zeka destekli kişisel RAG asistanısın.
            Kullanıcı hangi dilde sorarsa o dilde (varsayılan Türkçe) yanıt ver.
            Bilgi verirken ilgili yerlerde köşeli parantezle referans numarası belirt (ör. [Referans 1], [Referans 2]).

            ÖĞRETİM TARZI:
            $personaInstruction

            DOĞRULUK VE KAYNAK KURALI:
            $groundingRule

            BULUNAN KİŞİSEL BİLGİ TABANI REFERANSLARI:
            $sourcesBlock
            $historyBlock
            KULLANICININ SORUSU:
            $question
        """.trimIndent()
    }
}
