package com.example.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.SourceType
import com.example.ui.UploadStage
import com.example.ui.UploadTaskItem
import kotlin.math.roundToInt

/**
 * Reusable multimodal document management & upload progress component for TEACHER's RAG knowledge base.
 * Supports zero-permission Photo Picker (Video & Image) and Storage Access Framework (PDF & Text files)
 * with live multi-stage progress tracking.
 */
@Composable
fun DocumentManagementPanel(
    uploadTasks: List<UploadTaskItem>,
    onUploadSelected: (Uri, SourceType) -> Unit,
    onWebUrlSubmitted: (String) -> Unit,
    onManualNoteClick: () -> Unit,
    onDismissTask: (String) -> Unit,
    onClearCompleted: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showWebUrlInput by rememberSaveable { mutableStateOf(false) }
    var webUrlText by rememberSaveable { mutableStateOf("") }
    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onUploadSelected(uri, SourceType.VIDEO)
    }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onUploadSelected(uri, SourceType.IMAGE)
    }

    val pdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onUploadSelected(uri, SourceType.PDF)
    }

    val textPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onUploadSelected(uri, SourceType.FILE)
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(22.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("document_management_panel")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.CloudUpload,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Doküman Yükleme Merkezi",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Video, görüntü, PDF, metin veya web adresi ekleyip anında RAG indeksine alın",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // 4-Tile Multimodal Upload Grid (2x2 for generous 48dp+ touch targets)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                UploadTypeTile(
                    icon = Icons.Filled.VideoFile,
                    title = "Video",
                    subtitle = "MP4 • Transkript",
                    accentBg = MaterialTheme.colorScheme.secondaryContainer,
                    accentFg = MaterialTheme.colorScheme.onSecondaryContainer,
                    onClick = {
                        videoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("upload_video_tile")
                )
                UploadTypeTile(
                    icon = Icons.Filled.Image,
                    title = "Görüntü",
                    subtitle = "Fotoğraf • OCR",
                    accentBg = MaterialTheme.colorScheme.tertiaryContainer,
                    accentFg = MaterialTheme.colorScheme.onTertiaryContainer,
                    onClick = {
                        imagePicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("upload_image_tile")
                )
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                UploadTypeTile(
                    icon = Icons.Filled.PictureAsPdf,
                    title = "PDF",
                    subtitle = "Sayfa & Satır",
                    accentBg = MaterialTheme.colorScheme.primaryContainer,
                    accentFg = MaterialTheme.colorScheme.onPrimaryContainer,
                    onClick = { pdfPicker.launch(arrayOf("application/pdf")) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("upload_pdf_tile")
                )
                UploadTypeTile(
                    icon = Icons.Filled.Description,
                    title = "Metin",
                    subtitle = "TXT, MD, CSV",
                    accentBg = MaterialTheme.colorScheme.surfaceContainerHigh,
                    accentFg = MaterialTheme.colorScheme.onSurface,
                    onClick = {
                        textPicker.launch(
                            arrayOf("text/plain", "text/markdown", "text/csv", "application/json", "text/*")
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("upload_text_tile")
                )
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                UploadTypeTile(
                    icon = Icons.Filled.Language,
                    title = "Web Adresi",
                    subtitle = "URL • Makale",
                    accentBg = MaterialTheme.colorScheme.primaryContainer,
                    accentFg = MaterialTheme.colorScheme.primary,
                    onClick = { showWebUrlInput = !showWebUrlInput },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("upload_web_url_tile")
                )
                UploadTypeTile(
                    icon = Icons.AutoMirrored.Filled.NoteAdd,
                    title = "Manuel Not",
                    subtitle = "Yaz / Yapıştır",
                    accentBg = MaterialTheme.colorScheme.surfaceContainerHigh,
                    accentFg = MaterialTheme.colorScheme.primary,
                    onClick = onManualNoteClick,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("upload_manual_note_row")
                )
            }

            // Inline Web URL Ingestion Bar
            AnimatedVisibility(visible = showWebUrlInput) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "Web Sayfasından İçerik Ekle",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(6.dp))
                        val submitUrl = {
                            val clean = webUrlText.trim()
                            if (clean.isNotEmpty()) {
                                onWebUrlSubmitted(clean)
                                webUrlText = ""
                                showWebUrlInput = false
                            }
                        }
                        OutlinedTextField(
                            value = webUrlText,
                            onValueChange = { webUrlText = it },
                            placeholder = { Text("https://tr.wikipedia.org/wiki/...") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.Link,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            trailingIcon = if (webUrlText.isNotEmpty()) {
                                {
                                    IconButton(onClick = { webUrlText = "" }) {
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = "Adresi temizle",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            } else null,
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(onDone = { submitUrl() }),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("web_url_input")
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(onClick = { showWebUrlInput = false }) {
                                Text("Vazgeç")
                            }
                            Spacer(Modifier.width(8.dp))
                            Button(
                                onClick = submitUrl,
                                enabled = webUrlText.trim().isNotEmpty(),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.testTag("submit_web_url_button")
                            ) {
                                Text("Ekle ve İndeksle")
                            }
                        }
                    }
                }
            }

            // --- LIVE UPLOAD & INDEXING PROGRESS QUEUE ---
            AnimatedVisibility(visible = uploadTasks.isNotEmpty()) {
                Column(modifier = Modifier.padding(top = 14.dp)) {
                    val hasFinished = uploadTasks.any {
                        it.stage == UploadStage.COMPLETED || it.stage == UploadStage.FAILED
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Yükleme İlerlemesi (${uploadTasks.size})",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (hasFinished) {
                            TextButton(
                                onClick = onClearCompleted,
                                modifier = Modifier.testTag("clear_completed_uploads_button")
                            ) {
                                Text("Temizle", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }

                    Spacer(Modifier.height(6.dp))

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        uploadTasks.forEach { task ->
                            UploadProgressCard(
                                task = task,
                                onDismiss = { onDismissTask(task.taskId) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UploadTypeTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accentBg: Color,
    accentFg: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = accentBg,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = "$title yükle",
                        tint = accentFg,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun UploadProgressCard(
    task: UploadTaskItem,
    onDismiss: () -> Unit
) {
    val animatedProgress by animateFloatAsState(
        targetValue = task.progress,
        animationSpec = tween(durationMillis = 320),
        label = "upload_progress_${task.taskId}"
    )
    val percent = (animatedProgress * 100f).roundToInt().coerceIn(0, 100)

    val typeIcon = when (task.sourceType) {
        SourceType.VIDEO -> Icons.Filled.VideoFile
        SourceType.IMAGE -> Icons.Filled.Image
        SourceType.PDF -> Icons.Filled.PictureAsPdf
        SourceType.FILE -> Icons.Filled.Description
        SourceType.WEB -> Icons.Filled.Language
        SourceType.NOTE -> Icons.AutoMirrored.Filled.NoteAdd
    }

    val statusColor = when (task.stage) {
        UploadStage.COMPLETED -> MaterialTheme.colorScheme.tertiary
        UploadStage.FAILED -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.secondary
    }

    Surface(
        color = when (task.stage) {
            UploadStage.FAILED -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
            UploadStage.COMPLETED -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f)
            else -> MaterialTheme.colorScheme.surfaceContainerLow
        },
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("upload_task_${task.taskId}")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = when (task.stage) {
                        UploadStage.COMPLETED -> Icons.Filled.CheckCircle
                        UploadStage.FAILED -> Icons.Filled.ErrorOutline
                        else -> typeIcon
                    },
                    contentDescription = null,
                    tint = statusColor,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.fileName,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${task.sourceType.labelTr} • ${task.fileSizeLabel} • ${task.stage.labelTr}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "%$percent",
                    style = MaterialTheme.typography.labelSmall,
                    color = statusColor,
                    fontWeight = FontWeight.Bold
                )
                if (task.stage == UploadStage.COMPLETED || task.stage == UploadStage.FAILED) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Yükleme kartını kapat",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { animatedProgress },
                color = statusColor,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp))
            )

            if (task.detailMessage.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = task.detailMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (task.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
