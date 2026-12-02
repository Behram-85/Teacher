package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.auth.signOutUser
import com.example.data.model.TeachingMode
import com.example.ui.DataUiState
import com.example.ui.TeacherViewModel
import kotlin.math.roundToInt

@Composable
fun ProfileScreen(
    viewModel: TeacherViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val settingsState by viewModel.settingsState.collectAsStateWithLifecycle()
    val docsState by viewModel.documentsState.collectAsStateWithLifecycle()
    val retrievalResults by viewModel.retrievalTestResults.collectAsStateWithLifecycle()

    val settings = (settingsState as? DataUiState.Success)?.data
    val docs = (docsState as? DataUiState.Success)?.data ?: emptyList()

    var selectedMode by remember { mutableStateOf(TeachingMode.DETAILED) }
    var topKSlider by remember { mutableFloatStateOf(4f) }
    var chunkSize by remember { mutableIntStateOf(700) }
    var strictGrounding by remember { mutableStateOf(true) }
    var testQuery by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(settings) {
        if (settings != null) {
            selectedMode = settings.teachingModeEnum()
            topKSlider = settings.topKInt().toFloat()
            chunkSize = settings.chunkSizeInt()
            strictGrounding = settings.strictGrounding
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "RAG Motoru & Hesap",
            style = MaterialTheme.typography.headlineLarge,
            color = MaterialTheme.colorScheme.primary
        )

        // --- ACCOUNT CARD ---
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!viewModel.userPhotoUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = viewModel.userPhotoUrl,
                        contentDescription = "Profil fotoğrafı",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(54.dp).clip(CircleShape)
                    )
                } else {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = CircleShape,
                        modifier = Modifier.size(54.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Person,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = viewModel.userDisplayName.ifBlank { "TEACHER Kullanıcısı" },
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = viewModel.userEmail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = { signOutUser(credentialManager, scope) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("sign_out_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Logout,
                        contentDescription = "Çıkış yap",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Çıkış")
                }
            }
        }

        // --- RAG ENGINE PARAMETERS ---
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Tune,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "RAG Retrieval Ayarları",
                        style = MaterialTheme.typography.titleLarge
                    )
                }
                Spacer(Modifier.height(14.dp))

                // Strict grounding switch
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Sıkı Kaynak Modu", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Açıkken TEACHER yalnızca yüklediğiniz dokümanlara dayanır, kaynak dışı bilgi uydurmaz.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Switch(
                        checked = strictGrounding,
                        onCheckedChange = { strictGrounding = it },
                        modifier = Modifier.testTag("strict_grounding_switch")
                    )
                }

                Spacer(Modifier.height(16.dp))
                Text(
                    text = "Getirilen Referans Sayısı (Top-K): ${topKSlider.roundToInt()} parça",
                    style = MaterialTheme.typography.titleSmall
                )
                Slider(
                    value = topKSlider,
                    onValueChange = { topKSlider = it },
                    valueRange = 2f..8f,
                    steps = 5
                )

                Spacer(Modifier.height(10.dp))
                Text("Parça Boyutu (Chunk Size)", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(450 to "Küçük (450)", 700 to "Dengeli (700)", 1100 to "Geniş (1100)").forEach { (size, label) ->
                        FilterChip(
                            selected = chunkSize == size,
                            onClick = { chunkSize = size },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text("Varsayılan Öğretmen Modu", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TeachingMode.entries.take(2).forEach { mode ->
                        FilterChip(
                            selected = selectedMode == mode,
                            onClick = { selectedMode = mode },
                            label = { Text(mode.labelTr) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TeachingMode.entries.drop(2).forEach { mode ->
                        FilterChip(
                            selected = selectedMode == mode,
                            onClick = { selectedMode = mode },
                            label = { Text(mode.labelTr) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = {
                        viewModel.saveRagSettings(
                            teachingMode = selectedMode,
                            topK = topKSlider.roundToInt(),
                            chunkSize = chunkSize,
                            strictGrounding = strictGrounding
                        )
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("save_rag_settings_button")
                ) {
                    Text("RAG Ayarlarını Kaydet")
                }
            }
        }

        // --- LIVE RAG RETRIEVAL TESTER ---
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Canlı RAG Referans Testi",
                    style = MaterialTheme.typography.titleLarge
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${docs.count { it.activeInRag }} aktif doküman üzerinde hangi sayfa ve satırların eşleştiğini anlık test edin.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = testQuery,
                        onValueChange = { testQuery = it },
                        placeholder = { Text("Örn: vektör veritabanı, türev…") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).testTag("rag_tester_input")
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { viewModel.testRagRetrieval(testQuery) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.height(54.dp).testTag("rag_tester_run_button")
                    ) {
                        Icon(Icons.Filled.Search, contentDescription = "Test et")
                    }
                }

                if (retrievalResults.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        retrievalResults.forEachIndexed { idx, res ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Filled.Bookmark,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.tertiary,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = "Referans #${idx + 1} • ${res.chunk.docTitle}",
                                            style = MaterialTheme.typography.titleSmall,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = "%${res.scorePercent}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.tertiary,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Text(
                                        text = "Sayfa ${res.chunk.pageNumber} • Satır ${res.chunk.startLine}-${res.chunk.endLine} (Parça #${res.chunk.chunkIndex})",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = res.chunk.text.take(180),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}
