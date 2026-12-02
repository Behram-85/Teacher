package com.example.rag

import com.example.data.model.DocumentChunk
import com.example.data.model.KnowledgeDocument
import com.example.data.model.RetrievedChunk
import java.util.Locale
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Local hybrid RAG indexing & retrieval engine tuned for Turkish + English text.
 * Performs sentence-aware overlapping chunking and Okapi BM25 + Turkish prefix-stem + phrase + title retrieval.
 */
object RagEngine {

    private val TURKISH_LOCALE = Locale.forLanguageTag("tr-TR")

    private val STOP_WORDS = setOf(
        // Turkish stop words
        "ve", "veya", "ile", "bir", "bu", "şu", "o", "da", "de", "ki", "mi", "mı", "mu", "mü",
        "için", "gibi", "daha", "çok", "az", "en", "her", "hiç", "ama", "fakat", "ancak", "lakin",
        "ya", "ne", "nasıl", "neden", "niçin", "kim", "hangi", "nerede", "olarak", "kadar", "sonra",
        "önce", "üzere", "olan", "oldu", "olur", "olmak", "vardır", "var", "yok", "ise", "diye",
        "ben", "sen", "biz", "siz", "onlar", "bunu", "şunu", "bunun", "onun", "beni", "bana",
        // English stop words
        "the", "and", "for", "that", "this", "with", "from", "are", "was", "were", "have", "has",
        "had", "not", "but", "what", "which", "who", "how", "why", "when", "where", "can", "will",
        "just", "into", "about", "than", "then", "also", "more", "some", "such", "only", "very"
    )

    private data class LocatedChunk(
        val text: String,
        val pageNumber: Int,
        val startLine: Int,
        val endLine: Int
    )

    private val PAGE_MARKER_REGEX = Regex("""(?i)\[\s*(?:sayfa|page)\s*(\d+)\s*]""")

    fun chunkText(text: String, targetChunkSize: Int = 700, overlap: Int = 120): List<String> =
        chunkTextWithLocations(text, targetChunkSize, overlap).map { it.text }

    private fun chunkTextWithLocations(
        text: String,
        targetChunkSize: Int = 700,
        overlap: Int = 120
    ): List<LocatedChunk> {
        val normalized = text.replace("\r\n", "\n").trim()
        if (normalized.isEmpty()) return emptyList()

        val rawLines = normalized.split("\n")
        val linePages = IntArray(rawLines.size)
        var detectedPage = 1
        var hasExplicitMarkers = false

        rawLines.forEachIndexed { idx, line ->
            val match = PAGE_MARKER_REGEX.find(line)
            if (match != null) {
                hasExplicitMarkers = true
                detectedPage = match.groupValues[1].toIntOrNull()?.coerceAtLeast(1) ?: detectedPage
            } else if (line.contains('\u000C')) {
                hasExplicitMarkers = true
                detectedPage += 1
            }
            linePages[idx] = if (hasExplicitMarkers) detectedPage else ((idx / 35) + 1)
        }

        val chunks = mutableListOf<LocatedChunk>()
        val currentText = StringBuilder()
        var currentStartLine = 1
        var currentEndLine = 1
        var currentPage = linePages.firstOrNull() ?: 1

        fun flushChunk(nextLineIndex: Int) {
            val content = currentText.toString().trim()
            if (content.isNotEmpty()) {
                chunks.add(
                    LocatedChunk(
                        text = content,
                        pageNumber = currentPage,
                        startLine = currentStartLine,
                        endLine = currentEndLine.coerceAtLeast(currentStartLine)
                    )
                )
            }
            currentText.clear()
            if (nextLineIndex < rawLines.size) {
                // Keep 1 line of overlap when possible for smooth semantic continuity
                val overlapLineIdx = (nextLineIndex - 1).coerceAtLeast(0)
                val overlapCandidate = rawLines[overlapLineIdx].trim()
                if (overlapCandidate.isNotEmpty() && overlapCandidate.length <= overlap && chunks.isNotEmpty()) {
                    currentText.append(overlapCandidate)
                    currentStartLine = overlapLineIdx + 1
                    currentEndLine = overlapLineIdx + 1
                    currentPage = linePages[overlapLineIdx]
                } else {
                    currentStartLine = nextLineIndex + 1
                    currentEndLine = nextLineIndex + 1
                    currentPage = linePages[nextLineIndex]
                }
            }
        }

        rawLines.forEachIndexed { lineIdx, rawLine ->
            val lineNum = lineIdx + 1
            val cleanLine = rawLine.replace('\u000C', ' ').trim()
            if (cleanLine.isEmpty()) {
                if (currentText.isNotEmpty() && currentText.length >= targetChunkSize * 0.75) {
                    flushChunk(lineIdx + 1)
                }
                return@forEachIndexed
            }

            // If a single line is very long (e.g., dense paragraph without newlines), split by sentences
            if (cleanLine.length > targetChunkSize) {
                if (currentText.isNotEmpty()) {
                    flushChunk(lineIdx)
                }
                val sentences = cleanLine.split(Regex("(?<=[.!?])\\s+"))
                val sentenceBuf = StringBuilder()
                for (sentence in sentences) {
                    if (sentenceBuf.length + sentence.length + 1 > targetChunkSize && sentenceBuf.isNotEmpty()) {
                        chunks.add(
                            LocatedChunk(
                                text = sentenceBuf.toString().trim(),
                                pageNumber = linePages[lineIdx],
                                startLine = lineNum,
                                endLine = lineNum
                            )
                        )
                        sentenceBuf.clear()
                    }
                    if (sentence.length > targetChunkSize) {
                        var start = 0
                        while (start < sentence.length) {
                            val end = min(start + targetChunkSize, sentence.length)
                            chunks.add(
                                LocatedChunk(
                                    text = sentence.substring(start, end).trim(),
                                    pageNumber = linePages[lineIdx],
                                    startLine = lineNum,
                                    endLine = lineNum
                                )
                            )
                            if (end == sentence.length) break
                            start = (end - overlap).coerceAtLeast(start + 1)
                        }
                    } else {
                        if (sentenceBuf.isNotEmpty()) sentenceBuf.append(' ')
                        sentenceBuf.append(sentence)
                    }
                }
                if (sentenceBuf.isNotEmpty()) {
                    chunks.add(
                        LocatedChunk(
                            text = sentenceBuf.toString().trim(),
                            pageNumber = linePages[lineIdx],
                            startLine = lineNum,
                            endLine = lineNum
                        )
                    )
                }
                currentStartLine = (lineIdx + 2).coerceAtMost(rawLines.size)
                currentEndLine = currentStartLine
                currentPage = linePages.getOrElse(lineIdx + 1) { linePages[lineIdx] }
                return@forEachIndexed
            }

            if (currentText.isEmpty()) {
                currentStartLine = lineNum
                currentPage = linePages[lineIdx]
            } else if (currentText.length + cleanLine.length + 1 > targetChunkSize) {
                flushChunk(lineIdx)
                if (currentText.isEmpty()) {
                    currentStartLine = lineNum
                    currentPage = linePages[lineIdx]
                }
            }

            if (currentText.isNotEmpty()) currentText.append('\n')
            currentText.append(cleanLine)
            currentEndLine = lineNum
        }

        if (currentText.isNotBlank()) {
            chunks.add(
                LocatedChunk(
                    text = currentText.toString().trim(),
                    pageNumber = currentPage,
                    startLine = currentStartLine,
                    endLine = currentEndLine.coerceAtLeast(currentStartLine)
                )
            )
        }

        return chunks.take(500)
    }

    fun chunkDocument(doc: KnowledgeDocument, targetChunkSize: Int = 700): List<DocumentChunk> {
        val overlap = (targetChunkSize / 6).coerceIn(80, 180)
        val pieces = chunkTextWithLocations(doc.content, targetChunkSize = targetChunkSize, overlap = overlap)
        return pieces.mapIndexed { idx, piece ->
            DocumentChunk(
                docId = doc.id,
                docTitle = doc.title,
                category = doc.category,
                tags = doc.tags,
                chunkIndex = idx + 1,
                totalChunks = pieces.size,
                pageNumber = piece.pageNumber,
                startLine = piece.startLine,
                endLine = piece.endLine,
                text = piece.text
            )
        }
    }

    fun retrieve(
        query: String,
        documents: List<KnowledgeDocument>,
        topK: Int = 4,
        chunkSize: Int = 700,
        scopeDocId: String = ""
    ): List<RetrievedChunk> {
        val eligibleDocs = documents.filter { doc ->
            doc.activeInRag && (scopeDocId.isBlank() || doc.id == scopeDocId)
        }
        if (eligibleDocs.isEmpty()) return emptyList()

        val allChunks = eligibleDocs.flatMap { chunkDocument(it, chunkSize) }
        if (allChunks.isEmpty()) return emptyList()

        val queryTokens = tokenize(query)
        val queryStems = queryTokens.map { stemToken(it) }.distinct()
        val normalizedQuery = normalizeTurkish(query).trim()

        if (queryTokens.isEmpty()) {
            return allChunks.take(topK).map { chunk ->
                RetrievedChunk(chunk = chunk, rawScore = 1.0, scorePercent = 75, matchedTerms = emptyList())
            }
        }

        // Tokenize all chunks + compute document frequencies for BM25
        val chunkTokensList = allChunks.map { chunk ->
            val bodyTokens = tokenize(chunk.text)
            val titleTokens = tokenize(chunk.docTitle)
            val tagTokens = chunk.tags.flatMap { tokenize(it) }
            Triple(bodyTokens, titleTokens, tagTokens)
        }

        val totalDocs = allChunks.size.toDouble()
        val avgLen = chunkTokensList.map { it.first.size }.average().coerceAtLeast(1.0)

        val dfMap = mutableMapOf<String, Int>()
        for ((bodyTokens, titleTokens, tagTokens) in chunkTokensList) {
            val uniqueStems = (bodyTokens + titleTokens + tagTokens).map { stemToken(it) }.toSet()
            for (stem in uniqueStems) {
                dfMap[stem] = (dfMap[stem] ?: 0) + 1
            }
        }

        val k1 = 1.5
        val b = 0.75

        val scored = allChunks.mapIndexed { idx, chunk ->
            val (bodyTokens, titleTokens, tagTokens) = chunkTokensList[idx]
            val bodyStems = bodyTokens.map { stemToken(it) }
            val titleStems = titleTokens.map { stemToken(it) }.toSet()
            val tagStems = tagTokens.map { stemToken(it) }.toSet()

            val tfMap = mutableMapOf<String, Int>()
            for (s in bodyStems) {
                tfMap[s] = (tfMap[s] ?: 0) + 1
            }
            val docLen = bodyTokens.size.toDouble().coerceAtLeast(1.0)
            var score = 0.0
            val matched = mutableListOf<String>()

            for (qToken in queryTokens.distinct()) {
                val qStem = stemToken(qToken)
                val df = dfMap[qStem] ?: 0
                val idf = ln(((totalDocs - df + 0.5) / (df + 0.5)) + 1.0).coerceAtLeast(0.15)
                val tf = tfMap[qStem] ?: 0
                if (tf > 0) {
                    val numerator = tf * (k1 + 1.0)
                    val denominator = tf + k1 * (1.0 - b + b * (docLen / avgLen))
                    score += idf * (numerator / denominator)
                    matched.add(qToken)
                }
                // Exact token match bonus
                if (bodyTokens.contains(qToken)) {
                    score += 0.35 * idf
                }
                // Title & tag relevance boost
                if (titleStems.contains(qStem)) {
                    score += 1.2 * idf
                    if (!matched.contains(qToken)) matched.add(qToken)
                }
                if (tagStems.contains(qStem)) {
                    score += 0.9 * idf
                    if (!matched.contains(qToken)) matched.add(qToken)
                }
            }

            // Phrase / contiguous bigram match boost
            val normalizedBody = normalizeTurkish(chunk.text)
            if (normalizedQuery.length >= 6 && normalizedBody.contains(normalizedQuery)) {
                score += 4.0
            } else if (queryTokens.size >= 2) {
                for (i in 0 until queryTokens.size - 1) {
                    val bigram = "${queryTokens[i]} ${queryTokens[i + 1]}"
                    if (normalizedBody.contains(bigram)) {
                        score += 1.4
                    }
                }
            }

            // Coverage bonus (% of distinct query stems matched)
            val coverage = if (queryStems.isNotEmpty()) {
                matched.map { stemToken(it) }.distinct().size.toDouble() / queryStems.size.toDouble()
            } else 0.0
            score *= (1.0 + 0.45 * coverage)

            Triple(chunk, score, matched.distinct())
        }

        val ranked = scored
            .filter { it.second > 0.0 }
            .sortedByDescending { it.second }
            .take(topK)

        if (ranked.isEmpty()) {
            // If user asks a broad question ("özetle", "ne var", etc.), return lead chunks of active docs
            return allChunks
                .groupBy { it.docId }
                .values
                .map { it.first() }
                .take(topK)
                .map { chunk ->
                    RetrievedChunk(chunk = chunk, rawScore = 0.5, scorePercent = 45, matchedTerms = emptyList())
                }
        }

        val maxScore = ranked.first().second.coerceAtLeast(0.01)
        return ranked.map { (chunk, rawScore, matched) ->
            val coverageRatio = if (queryStems.isNotEmpty()) {
                matched.map { stemToken(it) }.distinct().size.toDouble() / queryStems.size.toDouble()
            } else 0.5
            val relative = rawScore / maxScore
            val percent = ((relative * 0.65 + coverageRatio * 0.35) * 98.0)
                .roundToInt()
                .coerceIn(24, 99)
            RetrievedChunk(
                chunk = chunk,
                rawScore = rawScore,
                scorePercent = percent,
                matchedTerms = matched
            )
        }
    }

    private fun normalizeTurkish(input: String): String {
        val lower = input.lowercase(TURKISH_LOCALE)
        return lower
            .replace('ç', 'c')
            .replace('ğ', 'g')
            .replace('ı', 'i')
            .replace('ö', 'o')
            .replace('ş', 's')
            .replace('ü', 'u')
            .replace('â', 'a')
            .replace('î', 'i')
            .replace('û', 'u')
    }

    private fun tokenize(text: String): List<String> {
        val folded = normalizeTurkish(text)
        return Regex("[a-z0-9]{2,}")
            .findAll(folded)
            .map { it.value }
            .filter { it !in STOP_WORDS && it.length >= 2 }
            .toList()
    }

    /**
     * Lightweight Turkish-friendly stemmer: trims common length tail to match agglutinative suffixes
     * (e.g. "ogrenmenin", "ogrenme", "ogrenmek" -> "ogren").
     */
    private fun stemToken(token: String): String =
        if (token.length >= 6) token.substring(0, 5) else token
}
