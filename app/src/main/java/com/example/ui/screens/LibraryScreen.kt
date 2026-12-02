package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.DocumentCategory
import com.example.data.model.KnowledgeDocument
import com.example.data.model.SourceType
import com.example.rag.RagEngine
import com.example.ui.DataUiState
import com.example.ui.IngestionState
import com.example.ui.TeacherViewModel
import com.example.ui.components.DocumentManagementPanel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    viewModel: TeacherViewModel,
    onAskAboutDocument: (KnowledgeDocument) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val docsState by viewModel.documentsState.collectAsStateWithLifecycle()
    val ingestionState by viewModel.ingestionState.collectAsStateWithLifecycle()
    val uploadTasks by viewModel.uploadTasks.collectAsStateWithLifecycle()
    val settingsState by viewModel.settingsState.collectAsStateWithLifecycle()

    val docs = (docsState as? DataUiState.Success)?.data ?: emptyList()
    val chunkSize = (settingsState as? DataUiState.Success)?.data?.chunkSizeInt() ?: 700

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedSourceType by rememberSaveable { mutableStateOf<String?>(null) }
    var showAddEditSheet by remember { mutableStateOf(false) }
    var editingDoc by remember { mutableStateOf<KnowledgeDocument?>(null) }
    var inspectedDoc by remember { mutableStateOf<KnowledgeDocument?>(null) }

    val filteredDocs = remember(docs, searchQuery, selectedSourceType) {
        docs.filter { doc ->
            val matchesSource = selectedSourceType == null || doc.sourceType == selectedSourceType
            val q = searchQuery.trim()
            val matchesQuery = q.isEmpty() ||
                doc.title.contains(q, ignoreCase = true) ||
                doc.content.contains(q, ignoreCase = true) ||
                doc.tags.any { it.contains(q, ignoreCase = true) }
            matchesSource && matchesQuery
        }
    }

    val totalChunks = remember(docs) { docs.sumOf { it.chunkCount } }
    val activeCount = remember(docs) { docs.count { it.activeInRag } }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 14.dp,
                bottom = 96.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize().testTag("library_doc_list")
        ) {
            // Header & Stats
            item(key = "library_header") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Kişisel Bilgi Tabanı",
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Video, görüntü, PDF, metin ve web adreslerini ekleyin; canlı ilerlemeyi izleyip anında sorgulayın.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        LibraryStatCard("Doküman", "${docs.size}", Modifier.weight(1f))
                        LibraryStatCard("Aktif RAG", "$activeCount", Modifier.weight(1f))
                        LibraryStatCard("İndeks Parçası", "$totalChunks", Modifier.weight(1f))
                    }
                }
            }

            // Dedicated Multimodal Document Management & Live Upload Progress Component
            item(key = "doc_management_panel") {
                DocumentManagementPanel(
                    uploadTasks = uploadTasks,
                    onUploadSelected = { uri, type ->
                        viewModel.enqueueDocumentUpload(context, uri, type)
                    },
                    onWebUrlSubmitted = { url ->
                        viewModel.enqueueWebUrlUpload(url)
                    },
                    onManualNoteClick = {
                        editingDoc = null
                        viewModel.resetIngestionState()
                        showAddEditSheet = true
                    },
                    onDismissTask = { viewModel.dismissUploadTask(it) },
                    onClearCompleted = { viewModel.clearCompletedUploads() }
                )
            }

            // Search & Media Format Filter Ribbon
            item(key = "search_and_filters") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Başlık, etiket veya içerikte ara…") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        trailingIcon = if (searchQuery.isNotEmpty()) {
                            {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Aramayı temizle")
                                }
                            }
                        } else null,
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().testTag("library_search_input")
                    )

                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = selectedSourceType == null,
                                onClick = { selectedSourceType = null },
                                label = { Text("Tümü (${docs.size})") }
                            )
                        }
                        items(SourceType.entries) { src ->
                            FilterChip(
                                selected = selectedSourceType == src.wireValue,
                                onClick = {
                                    selectedSourceType = if (selectedSourceType == src.wireValue) null else src.wireValue
                                },
                                label = { Text(src.labelTr) }
                            )
                        }
                    }
                }
            }

            when (docsState) {
                is DataUiState.Loading -> {
                    item(key = "docs_loading") {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                }
                is DataUiState.Error -> {
                    item(key = "docs_error") {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = (docsState as DataUiState.Error).message,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
                is DataUiState.Success -> {
                    if (filteredDocs.isEmpty()) {
                        item(key = "docs_empty") {
                            EmptyLibraryState(
                                hasAnyDocs = docs.isNotEmpty(),
                                onAddClick = {
                                    editingDoc = null
                                    viewModel.resetIngestionState()
                                    showAddEditSheet = true
                                }
                            )
                        }
                    } else {
                        items(filteredDocs, key = { it.id }) { doc ->
                            KnowledgeDocCard(
                                doc = doc,
                                onClick = { inspectedDoc = doc },
                                onToggleActive = { viewModel.toggleDocumentActive(doc) },
                                onAskClick = { onAskAboutDocument(doc) }
                            )
                        }
                    }
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = {
                editingDoc = null
                viewModel.resetIngestionState()
                showAddEditSheet = true
            },
            icon = { Icon(Icons.Filled.Add, contentDescription = null) },
            text = { Text("Kaynak Ekle") },
            containerColor = MaterialTheme.colorScheme.secondary,
            contentColor = MaterialTheme.colorScheme.onSecondary,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("add_source_fab")
        )
    }

    if (showAddEditSheet) {
        ModalBottomSheet(
            onDismissRequest = {
                showAddEditSheet = false
                viewModel.resetIngestionState()
            },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            AddEditSourceSheet(
                editingDoc = editingDoc,
                ingestionState = ingestionState,
                chunkSize = chunkSize,
                onPickFile = { uri -> viewModel.importFileFromUri(context, uri) },
                onPickImage = { uri -> viewModel.importNoteFromImageUri(context, uri) },
                onImportWebUrl = { url -> viewModel.importFromWebUrl(url) },
                onSave = { title, content, category, sourceType, tagsRaw ->
                    viewModel.saveDocument(
                        editingDocId = editingDoc?.id,
                        title = title,
                        content = content,
                        category = category,
                        sourceType = sourceType,
                        tagsRaw = tagsRaw,
                        onComplete = { showAddEditSheet = false }
                    )
                },
                onClose = {
                    showAddEditSheet = false
                    viewModel.resetIngestionState()
                }
            )
        }
    }

    val currentInspect = inspectedDoc
    if (currentInspect != null) {
        ModalBottomSheet(
            onDismissRequest = { inspectedDoc = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            DocumentDetailSheet(
                doc = currentInspect,
                chunkSize = chunkSize,
                onAsk = {
                    inspectedDoc = null
                    onAskAboutDocument(currentInspect)
                },
                onEdit = {
                    inspectedDoc = null
                    editingDoc = currentInspect
                    viewModel.resetIngestionState()
                    showAddEditSheet = true
                },
                onDelete = {
                    inspectedDoc = null
                    viewModel.deleteDocument(currentInspect)
                }
            )
        }
    }
}

@Composable
private fun LibraryStatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KnowledgeDocCard(
    doc: KnowledgeDocument,
    onClick: () -> Unit,
    onToggleActive: () -> Unit,
    onAskClick: () -> Unit
) {
    val sourceIcon = when (doc.sourceTypeEnum()) {
        SourceType.VIDEO -> Icons.Filled.VideoFile
        SourceType.PDF -> Icons.Filled.PictureAsPdf
        SourceType.IMAGE -> Icons.Filled.Image
        SourceType.FILE -> Icons.Filled.Description
        SourceType.WEB -> Icons.Filled.Language
        SourceType.NOTE -> Icons.AutoMirrored.Filled.NoteAdd
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = 1.dp,
            color = if (doc.activeInRag) MaterialTheme.colorScheme.outlineVariant else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
        ),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("doc_card_${doc.id}")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = sourceIcon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = doc.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${doc.categoryEnum().labelTr} • ${doc.sourceTypeEnum().labelTr} • ${doc.chunkCount} parça",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = doc.activeInRag,
                    onCheckedChange = { onToggleActive() },
                    modifier = Modifier.testTag("doc_rag_switch_${doc.id}")
                )
            }

            if (doc.summary.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = doc.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    doc.tags.take(3).forEach { tag ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "#$tag",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
                OutlinedButton(
                    onClick = onAskClick,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Chat,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Soru Sor", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun EmptyLibraryState(
    hasAnyDocs: Boolean,
    onAddClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_empty_library_1796216074850),
            contentDescription = "Boş kütüphane illüstrasyonu",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxWidth(0.75f)
                .height(176.dp)
                .clip(RoundedCornerShape(20.dp))
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = if (hasAnyDocs) "Aramanızla Eşleşen Belge Yok" else "Bilgi Tabanınız Henüz Boş",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = if (hasAnyDocs) {
                "Farklı bir anahtar kelime veya kaynak türü seçerek tekrar deneyin."
            } else {
                "Yukarıdaki doküman yönetim panelinden video, görüntü, PDF veya metin ekleyin. TEACHER hepsini sayfa ve satır numaralarıyla indekslesin."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (!hasAnyDocs) {
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = onAddClick,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.testTag("empty_library_add_button")
            ) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("İlk Kaynağı Ekle")
            }
        }
    }
}

@Composable
private fun AddEditSourceSheet(
    editingDoc: KnowledgeDocument?,
    ingestionState: IngestionState,
    chunkSize: Int,
    onPickFile: (android.net.Uri) -> Unit,
    onPickImage: (android.net.Uri) -> Unit,
    onImportWebUrl: (String) -> Unit,
    onSave: (String, String, DocumentCategory, SourceType, String) -> Unit,
    onClose: () -> Unit
) {
    var title by rememberSaveable(editingDoc?.id) { mutableStateOf(editingDoc?.title.orEmpty()) }
    var content by rememberSaveable(editingDoc?.id) { mutableStateOf(editingDoc?.content.orEmpty()) }
    var webUrlInput by rememberSaveable(editingDoc?.id) { mutableStateOf("") }
    var showSheetWebInput by rememberSaveable(editingDoc?.id) { mutableStateOf(false) }
    var tagsRaw by rememberSaveable(editingDoc?.id) {
        mutableStateOf(editingDoc?.tags?.joinToString(", ").orEmpty())
    }
    var category by remember(editingDoc?.id) {
        mutableStateOf(editingDoc?.categoryEnum() ?: DocumentCategory.LECTURE)
    }
    var sourceType by remember(editingDoc?.id) {
        mutableStateOf(editingDoc?.sourceTypeEnum() ?: SourceType.NOTE)
    }

    LaunchedEffect(ingestionState.extractedTitle, ingestionState.extractedContent) {
        if (ingestionState.extractedContent.isNotBlank()) {
            if (title.isBlank() || editingDoc == null) {
                title = ingestionState.extractedTitle
            }
            content = ingestionState.extractedContent
            sourceType = ingestionState.extractedSourceType
        }
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onPickFile(uri)
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onPickImage(uri)
    }

    val previewLineCount = remember(content) {
        if (content.isBlank()) 0 else content.replace("\r\n", "\n").split("\n").size
    }
    val previewChunkCount = remember(content, chunkSize) {
        if (content.isBlank()) 0 else RagEngine.chunkText(content, chunkSize).size
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (editingDoc == null) "Bilgi Tabanına Kaynak Ekle" else "Belgeyi Düzenle",
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.Close, contentDescription = "Kapat")
            }
        }

        if (editingDoc == null) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        filePicker.launch(
                            arrayOf("application/pdf", "text/plain", "text/markdown", "text/csv", "application/json")
                        )
                    },
                    enabled = !ingestionState.isProcessing,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).testTag("import_file_button")
                ) {
                    Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("PDF / Dosya", style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = {
                        photoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    enabled = !ingestionState.isProcessing,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).testTag("scan_image_button")
                ) {
                    Icon(Icons.Filled.DocumentScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Fotoğraf OCR", style = MaterialTheme.typography.labelMedium)
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { showSheetWebInput = !showSheetWebInput },
                enabled = !ingestionState.isProcessing,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("sheet_web_url_toggle")
            ) {
                Icon(Icons.Filled.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Web Adresinden (URL) Çek", style = MaterialTheme.typography.labelMedium)
            }
            if (showSheetWebInput) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = webUrlInput,
                        onValueChange = { webUrlInput = it },
                        placeholder = { Text("https://ornek.com/makale") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).testTag("sheet_web_url_input")
                    )
                    Button(
                        onClick = {
                            if (webUrlInput.isNotBlank()) {
                                onImportWebUrl(webUrlInput)
                            }
                        },
                        enabled = !ingestionState.isProcessing && webUrlInput.isNotBlank(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("sheet_web_url_fetch_button")
                    ) {
                        Text("Getir")
                    }
                }
            }
        }

        if (ingestionState.isProcessing || ingestionState.statusMessage != null) {
            Spacer(Modifier.height(10.dp))
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (ingestionState.isProcessing) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                    }
                    Text(
                        text = ingestionState.statusMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }

        if (ingestionState.errorMessage != null) {
            Spacer(Modifier.height(10.dp))
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = ingestionState.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text("Belge Başlığı") },
            placeholder = { Text("Örn: Makine Öğrenmesi Hafta 3 Notları") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().testTag("source_title_input")
        )

        Spacer(Modifier.height(10.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(DocumentCategory.entries) { cat ->
                FilterChip(
                    selected = category == cat,
                    onClick = { category = cat },
                    label = { Text(cat.labelTr) }
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = tagsRaw,
            onValueChange = { tagsRaw = it },
            label = { Text("Etiketler (virgülle ayırın)") },
            placeholder = { Text("rag, yapay zeka, sınav") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().testTag("source_tags_input")
        )

        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = content,
            onValueChange = { content = it },
            label = { Text("Belge İçeriği") },
            placeholder = { Text("Ders notlarınızı, makale metnini veya alıntıları buraya yazın ya da yapıştırın…") },
            minLines = 6,
            maxLines = 12,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().testTag("source_content_input")
        )

        Spacer(Modifier.height(8.dp))
        Text(
            text = "Önizleme: $previewLineCount satır • $previewChunkCount RAG indeksi parçası oluşacak",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.tertiary
        )

        Spacer(Modifier.height(16.dp))
        Button(
            onClick = { onSave(title, content, category, sourceType, tagsRaw) },
            enabled = !ingestionState.isProcessing && title.isNotBlank() && content.isNotBlank(),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().height(52.dp).testTag("save_source_button")
        ) {
            Text(
                text = if (editingDoc == null) "Kaydet ve RAG İndeksine Ekle" else "Değişiklikleri Kaydet",
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}

@Composable
private fun DocumentDetailSheet(
    doc: KnowledgeDocument,
    chunkSize: Int,
    onAsk: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val chunks = remember(doc.id, doc.content, chunkSize) {
        RagEngine.chunkDocument(doc, chunkSize)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp)
    ) {
        Text(
            text = doc.title,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "${doc.categoryEnum().labelTr} • ${doc.wordCount} kelime • ${chunks.size} RAG parçası",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = onAsk,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Bu Belgeden Sor")
            }
            OutlinedButton(onClick = onEdit, shape = RoundedCornerShape(12.dp)) {
                Icon(Icons.Filled.Edit, contentDescription = "Düzenle", modifier = Modifier.size(18.dp))
            }
            OutlinedButton(onClick = onDelete, shape = RoundedCornerShape(12.dp)) {
                Icon(
                    Icons.Filled.DeleteOutline,
                    contentDescription = "Sil",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(Modifier.height(10.dp))
        Text(
            text = "İndekslenmiş RAG Parçaları & Satır Konumları",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth().height(340.dp)
        ) {
            items(chunks, key = { it.chunkIndex }) { chunk ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Parça #${chunk.chunkIndex}/${chunk.totalChunks}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Sayfa ${chunk.pageNumber} • Satır ${chunk.startLine}-${chunk.endLine}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = chunk.text,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}
