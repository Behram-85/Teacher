package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Style
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.StudyCard
import com.example.data.model.StudyDeck
import com.example.ui.DataUiState
import com.example.ui.TeacherViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudyScreen(
    viewModel: TeacherViewModel,
    modifier: Modifier = Modifier
) {
    val docsState by viewModel.documentsState.collectAsStateWithLifecycle()
    val decksState by viewModel.studyDecksState.collectAsStateWithLifecycle()
    val genState by viewModel.studyGenState.collectAsStateWithLifecycle()

    val activeDocs = remember(docsState) {
        ((docsState as? DataUiState.Success)?.data ?: emptyList()).filter { it.activeInRag }
    }
    val decks = (decksState as? DataUiState.Success)?.data ?: emptyList()

    var selectedScopeDocId by rememberSaveable { mutableStateOf("") }
    var activeDeckId by remember { mutableStateOf<String?>(null) }
    val activeDeck = remember(decks, activeDeckId) { decks.firstOrNull { it.id == activeDeckId } }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Text(
                    text = "Çalışma Stüdyosu",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Kişisel kaynaklarınızdan yapay zeka ile bilgi kartları ve çoktan seçmeli testler üretin.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(Modifier.height(14.dp))
                Text(
                    text = "Kaynak Seçimi",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = selectedScopeDocId.isBlank(),
                            onClick = { selectedScopeDocId = "" },
                            label = { Text("Tüm Kaynaklar (${activeDocs.size})") }
                        )
                    }
                    items(activeDocs, key = { it.id }) { doc ->
                        FilterChip(
                            selected = selectedScopeDocId == doc.id,
                            onClick = { selectedScopeDocId = doc.id },
                            label = {
                                Text(
                                    text = doc.title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { viewModel.generateStudySet(selectedScopeDocId, "flashcards") },
                        enabled = !genState.isGenerating,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).height(50.dp).testTag("generate_flashcards_button")
                    ) {
                        if (genState.isGenerating && genState.generatingType == "flashcards") {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Üretiliyor…")
                        } else {
                            Icon(Icons.Filled.Style, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Bilgi Kartları")
                        }
                    }

                    OutlinedButton(
                        onClick = { viewModel.generateStudySet(selectedScopeDocId, "quiz") },
                        enabled = !genState.isGenerating,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).height(50.dp).testTag("generate_quiz_button")
                    ) {
                        if (genState.isGenerating && genState.generatingType == "quiz") {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Üretiliyor…")
                        } else {
                            Icon(Icons.Filled.Quiz, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Hızlı Test (5 Soru)")
                        }
                    }
                }

                if (genState.errorMessage != null) {
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = genState.errorMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { viewModel.clearStudyError() },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "Kapat", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }

        if (decks.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(28.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.size(64.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.School,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = "Henüz Çalışma Setiniz Yok",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Yukarıdan kaynak seçip tek dokunuşla bilgi kartları veya 5 soruluk kavrama testi oluşturabilirsiniz.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize().testTag("study_decks_list")
            ) {
                items(decks, key = { it.id }) { deck ->
                    val parsed = remember(deck.cards) { deck.parsedCards() }
                    val total = parsed.size.coerceAtLeast(1)
                    val progress = deck.masteredCount.toFloat() / total.toFloat()

                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { activeDeckId = deck.id }
                            .testTag("study_deck_${deck.id}")
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    color = if (deck.deckType == "quiz") {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.primaryContainer
                                    },
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text(
                                        text = if (deck.deckType == "quiz") "TEST" else "KARTLAR",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (deck.deckType == "quiz") {
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        },
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = deck.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "Kaynak: ${deck.sourceDocTitle}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(onClick = { viewModel.deleteStudyDeck(deck.id) }) {
                                    Icon(
                                        imageVector = Icons.Filled.DeleteOutline,
                                        contentDescription = "Seti sil",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            LinearProgressIndicator(
                                progress = { progress.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(999.dp)),
                                color = MaterialTheme.colorScheme.tertiary
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "${deck.masteredCount}/$total tamamlandı • Açmak için dokunun",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    if (activeDeck != null) {
        ModalBottomSheet(
            onDismissRequest = { activeDeckId = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            if (activeDeck.deckType == "quiz") {
                QuizPlayerSheet(
                    deck = activeDeck,
                    onSaveProgress = { updated -> viewModel.updateDeckCards(activeDeck.id, updated) },
                    onClose = { activeDeckId = null }
                )
            } else {
                FlashcardPlayerSheet(
                    deck = activeDeck,
                    onSaveProgress = { updated -> viewModel.updateDeckCards(activeDeck.id, updated) },
                    onClose = { activeDeckId = null }
                )
            }
        }
    }
}

@Composable
private fun FlashcardPlayerSheet(
    deck: StudyDeck,
    onSaveProgress: (List<StudyCard>) -> Unit,
    onClose: () -> Unit
) {
    val cards = remember(deck.id, deck.cards) { deck.parsedCards() }
    var index by rememberSaveable(deck.id) { mutableIntStateOf(0) }
    var flipped by remember(deck.id, index) { mutableStateOf(false) }

    if (cards.isEmpty()) return
    val current = cards[index.coerceIn(0, cards.lastIndex)]

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(deck.title, style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "Kart ${index + 1} / ${cards.size}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.Close, contentDescription = "Kapat")
            }
        }
        Spacer(Modifier.height(14.dp))

        Card(
            colors = CardDefaults.cardColors(
                containerColor = if (flipped) {
                    MaterialTheme.colorScheme.tertiaryContainer
                } else {
                    MaterialTheme.colorScheme.primaryContainer
                }
            ),
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(250.dp)
                .clip(RoundedCornerShape(24.dp))
                .clickable { flipped = !flipped }
                .testTag("flashcard_flip_surface")
        ) {
            AnimatedContent(targetState = flipped, label = "flashcard_flip") { isBack ->
                Column(
                    modifier = Modifier.fillMaxSize().padding(22.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (isBack) "CEVAP" else "SORU (Çevirmek için dokunun)",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isBack) {
                            MaterialTheme.colorScheme.onTertiaryContainer
                        } else {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        }
                    )
                    Text(
                        text = if (isBack) current.answer else current.question,
                        style = if (isBack) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.headlineMedium,
                        color = if (isBack) {
                            MaterialTheme.colorScheme.onTertiaryContainer
                        } else {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        }
                    )
                    Text(
                        text = "Referans: ${current.sourceExcerpt}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isBack) {
                            MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.8f)
                        } else {
                            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { if (index > 0) index -= 1 },
                enabled = index > 0
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Önceki kart")
            }

            Button(
                onClick = {
                    val updated = cards.mapIndexed { idx, c ->
                        if (idx == index) c.copy(mastered = !c.mastered) else c
                    }
                    onSaveProgress(updated)
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (current.mastered) "Öğrenildi ✓" else "Öğrendim İşaretle")
            }

            IconButton(
                onClick = { if (index < cards.lastIndex) index += 1 },
                enabled = index < cards.lastIndex
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Sonraki kart")
            }
        }
    }
}

@Composable
private fun QuizPlayerSheet(
    deck: StudyDeck,
    onSaveProgress: (List<StudyCard>) -> Unit,
    onClose: () -> Unit
) {
    val cards = remember(deck.id, deck.cards) { deck.parsedCards() }
    var index by rememberSaveable(deck.id) { mutableIntStateOf(0) }
    var selectedOption by remember(deck.id, index) { mutableStateOf<Int?>(null) }

    if (cards.isEmpty()) return
    val current = cards[index.coerceIn(0, cards.lastIndex)]

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(deck.title, style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "Soru ${index + 1} / ${cards.size} • Doğru: ${deck.masteredCount}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.Close, contentDescription = "Kapat")
            }
        }
        Spacer(Modifier.height(14.dp))

        Text(
            text = current.question,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(14.dp))

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            current.options.forEachIndexed { optIdx, optionText ->
                val isSelected = selectedOption == optIdx
                val isCorrect = optIdx == current.correctIndex
                val containerColor = when {
                    selectedOption == null -> MaterialTheme.colorScheme.surfaceContainerLow
                    isCorrect -> MaterialTheme.colorScheme.tertiaryContainer
                    isSelected && !isCorrect -> MaterialTheme.colorScheme.errorContainer
                    else -> MaterialTheme.colorScheme.surfaceContainerLow
                }
                Surface(
                    color = containerColor,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(
                        1.dp,
                        if (selectedOption != null && isCorrect) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(enabled = selectedOption == null) {
                            selectedOption = optIdx
                            if (optIdx == current.correctIndex && !current.mastered) {
                                val updated = cards.mapIndexed { idx, c ->
                                    if (idx == index) c.copy(mastered = true) else c
                                }
                                onSaveProgress(updated)
                            }
                        }
                ) {
                    Text(
                        text = "${'A' + optIdx}) $optionText",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (isSelected || (selectedOption != null && isCorrect)) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        }

        if (selectedOption != null) {
            Spacer(Modifier.height(14.dp))
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "TEACHER Açıklaması",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(current.answer, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Referans: ${current.sourceExcerpt}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            OutlinedButton(
                onClick = { if (index > 0) index -= 1 },
                enabled = index > 0,
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Önceki")
            }
            Button(
                onClick = {
                    if (index < cards.lastIndex) index += 1 else onClose()
                },
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(if (index < cards.lastIndex) "Sonraki Soru" else "Testi Bitir")
            }
        }
    }
}
