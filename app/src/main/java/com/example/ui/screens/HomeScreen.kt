package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.VideoCall
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CaptionLanguage
import com.example.data.model.CaptionPacing
import com.example.data.model.Project
import com.example.data.model.TranscriptionOptions
import com.example.data.model.formatTimestampMmSs
import com.example.media.AudioExtractor
import com.example.ui.theme.CapActiveSegment
import com.example.ui.theme.CapBackground
import com.example.ui.theme.CapChip
import com.example.ui.theme.CapDanger
import com.example.ui.theme.CapDivider
import com.example.ui.theme.CapSelectionYellow
import com.example.ui.theme.CapSheet
import com.example.ui.theme.CapTextPrimary
import com.example.ui.theme.CapTextSecondary
import com.example.ui.theme.CapTextTimestamp
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.viewmodel.PendingImport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun HomeScreen(
    projects: List<Project>,
    pendingImport: PendingImport?,
    onImportVideo: () -> Unit,
    onRecordVideo: () -> Unit,
    onOpenProject: (Project) -> Unit,
    onDeleteProject: (Project) -> Unit,
    onUpdatePendingOptions: ((TranscriptionOptions) -> TranscriptionOptions) -> Unit,
    onStartAutoCaptions: () -> Unit,
    onSkipCaptions: () -> Unit,
    onDismissPendingImport: () -> Unit
) {
    var projectPendingDelete by remember { mutableStateOf<Project?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CapBackground)
            .safeDrawingPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .align(Alignment.TopCenter)
                .padding(horizontal = 20.dp)
        ) {
            Spacer(Modifier.height(14.dp))

            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .border(2.dp, CapTextPrimary, RoundedCornerShape(9.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Box(
                                Modifier
                                    .size(width = 16.dp, height = 3.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(CapTextPrimary)
                            )
                            Box(
                                Modifier
                                    .size(width = 16.dp, height = 3.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(CapSelectionYellow)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "CapEdit",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = CapTextPrimary
                        )
                        Text(
                            text = "Word-level caption studio",
                            style = MaterialTheme.typography.labelMedium,
                            color = CapTextTimestamp
                        )
                    }
                }
            }

            Spacer(Modifier.height(22.dp))

            // Import & Record actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = onImportVideo,
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .testTag("import_video_button"),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CapTextPrimary,
                        contentColor = CapBackground
                    )
                ) {
                    Icon(
                        imageVector = Icons.Outlined.VideoLibrary,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Import video", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                }

                OutlinedButton(
                    onClick = onRecordVideo,
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .testTag("record_video_button"),
                    shape = RoundedCornerShape(16.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, CapDivider)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.VideoCall,
                        contentDescription = null,
                        tint = CapTextPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Record", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = CapTextPrimary)
                }
            }

            Spacer(Modifier.height(26.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Projects",
                    style = MaterialTheme.typography.titleMedium,
                    color = CapTextPrimary
                )
                Text(
                    text = "${projects.size}",
                    style = MaterialTheme.typography.labelSmall,
                    color = CapTextTimestamp
                )
            }

            Spacer(Modifier.height(12.dp))

            if (projects.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(bottom = 32.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(CapSheet)
                        .border(1.dp, CapDivider, RoundedCornerShape(20.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(horizontal = 32.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(CapChip),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ClosedCaption,
                                contentDescription = null,
                                tint = CapSelectionYellow,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Text(
                            text = "No projects yet",
                            style = MaterialTheme.typography.titleMedium,
                            color = CapTextPrimary
                        )
                        Text(
                            text = "Import a vertical video or record a clip to generate word-level Hindi, Hinglish, or English captions.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = CapTextSecondary,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 152.dp),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(projects, key = { it.id }) { project ->
                        ProjectCard(
                            project = project,
                            onClick = { onOpenProject(project) },
                            onDelete = { projectPendingDelete = project }
                        )
                    }
                }
            }
        }
    }

    if (pendingImport != null) {
        LanguagePickerSheet(
            pendingImport = pendingImport,
            onUpdateOptions = onUpdatePendingOptions,
            onStartAutoCaptions = onStartAutoCaptions,
            onSkipCaptions = onSkipCaptions,
            onDismiss = onDismissPendingImport
        )
    }

    projectPendingDelete?.let { project ->
        AlertDialog(
            onDismissRequest = { projectPendingDelete = null },
            containerColor = CapSheet,
            title = { Text("Delete project?", color = CapTextPrimary) },
            text = {
                Text(
                    "\"${project.title}\" and its saved captions will be removed from this device.",
                    color = CapTextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteProject(project)
                    projectPendingDelete = null
                }) {
                    Text("Delete", color = CapDanger, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { projectPendingDelete = null }) {
                    Text("Cancel", color = CapTextSecondary)
                }
            }
        )
    }
}

@Composable
private fun ProjectCard(
    project: Project,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    var thumbnail by remember(project.videoPath) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(project.videoPath) {
        thumbnail = withContext(Dispatchers.IO) {
            AudioExtractor.loadThumbnail(project.videoPath, 300, 520)
        }
    }

    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(CapSheet)
            .border(1.dp, CapDivider, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("project_card_${project.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(9f / 14f)
                .background(CapBackground)
        ) {
            thumbnail?.let { bmp ->
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = project.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } ?: Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Outlined.ClosedCaption,
                    contentDescription = null,
                    tint = CapTextTimestamp,
                    modifier = Modifier.size(32.dp)
                )
            }

            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.72f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = formatTimestampMmSs(project.durationMs),
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 11.sp,
                    color = CapTextPrimary
                )
            }

            IconButton(
                onClick = onDelete,
                modifier = Modifier.align(Alignment.TopEnd)
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.62f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "Delete project",
                        tint = CapTextPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = project.title,
                style = MaterialTheme.typography.labelLarge,
                color = CapTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${project.language.displayName} • ${project.wordCount} words",
                style = MaterialTheme.typography.labelMedium,
                color = CapTextTimestamp,
                maxLines = 1
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LanguagePickerSheet(
    pendingImport: PendingImport,
    onUpdateOptions: ((TranscriptionOptions) -> TranscriptionOptions) -> Unit,
    onStartAutoCaptions: () -> Unit,
    onSkipCaptions: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val opts = pendingImport.options

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CapSheet,
        contentColor = CapTextPrimary,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = 12.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFF5A6170))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Auto captions", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "${pendingImport.metadata.title} • ${formatTimestampMmSs(pendingImport.metadata.durationMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = CapTextTimestamp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Cancel import")
                }
            }

            // Language selector
            Text("Language", style = MaterialTheme.typography.labelMedium, color = CapTextSecondary)
            CaptionLanguage.entries.forEach { lang ->
                val selected = opts.language == lang
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (selected) CapActiveSegment else CapChip)
                        .border(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) CapSelectionYellow else CapDivider,
                            shape = RoundedCornerShape(14.dp)
                        )
                        .clickable { onUpdateOptions { it.copy(language = lang) } }
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .testTag("language_option_${lang.name.lowercase()}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(lang.displayName, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = CapTextPrimary)
                        Text(lang.subtitle, fontSize = 12.sp, color = CapTextSecondary)
                    }
                    if (selected) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(CapSelectionYellow),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = CapBackground, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // Segment Pacing selector
            Text("Caption pacing", style = MaterialTheme.typography.labelMedium, color = CapTextSecondary)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CaptionPacing.entries.forEach { pacing ->
                    val selected = opts.pacing == pacing
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) CapTextPrimary else CapChip)
                            .clickable { onUpdateOptions { it.copy(pacing = pacing) } }
                            .padding(vertical = 10.dp, horizontal = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            pacing.displayName,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (selected) CapBackground else CapTextPrimary
                        )
                        Text(
                            "${pacing.minWords}-${pacing.maxWords}w",
                            fontSize = 10.sp,
                            color = if (selected) CapBackground.copy(alpha = 0.72f) else CapTextTimestamp
                        )
                    }
                }
            }

            // Auto-highlight key words toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(CapChip)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Auto-highlight key words",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = CapTextPrimary
                    )
                    Text(
                        "Emphasize hooks & emotional words in yellow",
                        fontSize = 11.sp,
                        color = CapTextSecondary
                    )
                }
                Switch(
                    checked = opts.autoHighlight,
                    onCheckedChange = { enabled -> onUpdateOptions { it.copy(autoHighlight = enabled) } },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = CapBackground,
                        checkedTrackColor = CapSelectionYellow
                    )
                )
            }

            // Optional vocabulary / context hint
            OutlinedTextField(
                value = opts.contextHint,
                onValueChange = { hint -> onUpdateOptions { it.copy(contextHint = hint) } },
                label = { Text("Optional context hint", fontSize = 12.sp) },
                placeholder = { Text("Song name, creator, brand terms…", color = CapTextTimestamp, fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = CapSelectionYellow,
                    unfocusedBorderColor = CapDivider,
                    focusedContainerColor = CapChip,
                    unfocusedContainerColor = CapChip,
                    focusedTextColor = CapTextPrimary,
                    unfocusedTextColor = CapTextPrimary
                ),
                shape = RoundedCornerShape(12.dp)
            )

            Button(
                onClick = onStartAutoCaptions,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("auto_captions_button"),
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CapTextPrimary,
                    contentColor = CapBackground
                )
            ) {
                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Generate auto captions", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            }

            TextButton(
                onClick = onSkipCaptions,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .testTag("skip_captions_button")
            ) {
                Text("Open editor without captions", color = CapTextSecondary, fontSize = 13.sp)
            }
        }
    }
}
