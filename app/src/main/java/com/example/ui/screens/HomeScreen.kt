package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.VideoCall
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.graphics.Brush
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
import com.example.ui.theme.CapAccentCyan
import com.example.ui.theme.CapActiveSegment
import com.example.ui.theme.CapBackground
import com.example.ui.theme.CapChip
import com.example.ui.theme.CapDanger
import com.example.ui.theme.CapDivider
import com.example.ui.theme.CapHandle
import com.example.ui.theme.CapSelectionYellow
import com.example.ui.theme.CapSheet
import com.example.ui.theme.CapSurfaceElevated
import com.example.ui.theme.CapTextPrimary
import com.example.ui.theme.CapTextSecondary
import com.example.ui.theme.CapTextTimestamp
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.components.BackupRestoreDialog
import com.example.ui.viewmodel.BackupUiState
import com.example.ui.viewmodel.DemoUiState
import com.example.ui.viewmodel.PendingImport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun HomeScreen(
    projects: List<Project>,
    pendingImport: PendingImport?,
    colorCount: Int = 0,
    customFontCount: Int = 0,
    presetCount: Int = 0,
    backupState: BackupUiState = BackupUiState(),
    demoState: DemoUiState = DemoUiState(),
    onOpenDemo: () -> Unit = {},
    onCancelDemo: () -> Unit = {},
    onDismissDemoError: () -> Unit = {},
    onExportBackup: () -> Unit = {},
    onImportBackup: () -> Unit = {},
    onShareBackup: () -> Unit = {},
    onClearBackupStatus: () -> Unit = {},
    onImportAiEdit: () -> Unit,
    onImportManualEdit: () -> Unit,
    onRecordVideo: () -> Unit,
    onOpenProject: (Project) -> Unit,
    onDeleteProject: (Project) -> Unit,
    onUpdatePendingOptions: ((TranscriptionOptions) -> TranscriptionOptions) -> Unit,
    onPickSrtForPending: () -> Unit,
    onOpenSmartShareForPending: () -> Unit = {},
    onStartAutoCaptions: () -> Unit,
    onSkipCaptions: () -> Unit,
    onDismissPendingImport: () -> Unit
) {
    var projectPendingDelete by remember { mutableStateOf<Project?>(null) }
    var showBackupDialog by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF0D2018), CapBackground, CapBackground)
                )
            )
            .safeDrawingPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
                .align(Alignment.TopCenter)
                .padding(horizontal = 18.dp)
        ) {
            Spacer(Modifier.height(14.dp))

            // ---- Studio Brand Header ----
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(CapSelectionYellow, Color(0xFF10B981))
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MovieCreation,
                            contentDescription = null,
                            tint = CapBackground,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "CapEdit",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = CapTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Mobile Caption Studio",
                            fontSize = 11.sp,
                            color = CapAccentCyan,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .background(CapActiveSegment)
                            .border(1.dp, CapAccentCyan.copy(alpha = 0.65f), RoundedCornerShape(50))
                            .clickable { showBackupDialog = true }
                            .padding(horizontal = 9.dp, vertical = 6.dp)
                            .testTag("home_backup_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Backup,
                            contentDescription = "Backup colors, fonts & presets",
                            tint = CapAccentCyan,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Backup",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = CapAccentCyan,
                            maxLines = 1
                        )
                    }
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .background(CapSelectionYellow.copy(alpha = 0.16f))
                            .border(1.2.dp, CapSelectionYellow.copy(alpha = 0.9f), RoundedCornerShape(50))
                            .clickable(onClick = onOpenDemo)
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .testTag("home_demo_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayCircle,
                            contentDescription = "Open 60-second 75 MB Demo video",
                            tint = CapSelectionYellow,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Demo",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = CapSelectionYellow,
                            maxLines = 1
                        )
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            // ---- Hero New Project Studio Card ----
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Color(0xFF152C22), Color(0xFF0E1B15))
                        )
                    )
                    .border(1.dp, CapDivider, RoundedCornerShape(22.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Create captioned video",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = CapTextPrimary
                    )
                    Text(
                        text = "Import any video, add an .srt file offline or auto-caption, then style with custom fonts, glow, motion & rotation on the timeline.",
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = CapTextSecondary
                    )
                }

                // Feature quick-chips
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StudioCapabilityChip(Icons.Outlined.Subtitles, "SRT & ASS", CapAccentCyan)
                    StudioCapabilityChip(Icons.Outlined.AutoAwesome, "Glow & Motion", CapSelectionYellow)
                    StudioCapabilityChip(Icons.Rounded.RotateRight, "Rotate + Lock", CapTextSecondary)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onImportAiEdit,
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp)
                            .testTag("ai_edit_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CapSelectionYellow,
                            contentColor = CapBackground
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(19.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Column(horizontalAlignment = Alignment.Start) {
                            Text("AI Edit", fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
                            Text("Auto captions", fontSize = 9.sp, color = CapBackground.copy(alpha = 0.78f), maxLines = 1)
                        }
                    }

                    Button(
                        onClick = onImportManualEdit,
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp)
                            .testTag("manual_edit_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CapActiveSegment,
                            contentColor = CapTextPrimary
                        ),
                        border = BorderStroke(1.2.dp, CapAccentCyan.copy(alpha = 0.75f)),
                        contentPadding = PaddingValues(horizontal = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.VideoLibrary,
                            contentDescription = null,
                            tint = CapAccentCyan,
                            modifier = Modifier.size(19.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Column(horizontalAlignment = Alignment.Start) {
                            Text("Manual Edit", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = CapTextPrimary, maxLines = 1)
                            Text("Blank / .SRT / .ASS", fontSize = 9.sp, color = CapAccentCyan, maxLines = 1)
                        }
                    }
                }

                OutlinedButton(
                    onClick = onRecordVideo,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .testTag("record_video_button"),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, CapHandle)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.VideoCall,
                        contentDescription = null,
                        tint = CapTextPrimary,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Record new video", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = CapTextPrimary)
                }
            }

            Spacer(Modifier.height(22.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Recent projects",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = CapTextPrimary
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(CapSurfaceElevated)
                            .border(1.dp, CapDivider, RoundedCornerShape(50))
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "${projects.size}",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            color = CapTextSecondary
                        )
                    }
                }
                if (projects.isNotEmpty()) {
                    Text(
                        text = "Tap to open timeline",
                        fontSize = 11.sp,
                        color = CapTextTimestamp
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            if (projects.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(bottom = 24.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(CapSheet)
                        .border(1.dp, CapDivider, RoundedCornerShape(20.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(horizontal = 28.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(60.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(CapSurfaceElevated),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ClosedCaption,
                                contentDescription = null,
                                tint = CapAccentCyan,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                        Text(
                            text = "Your studio is ready",
                            style = MaterialTheme.typography.titleMedium,
                            color = CapTextPrimary
                        )
                        Text(
                            text = "Tap Import video to start with an .srt subtitle file or create captions directly on the timeline.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = CapTextSecondary,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 158.dp),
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
        ProjectImportSheet(
            pendingImport = pendingImport,
            onUpdateOptions = onUpdatePendingOptions,
            onPickSrt = onPickSrtForPending,
            onOpenSmartShare = onOpenSmartShareForPending,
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

    if (showBackupDialog) {
        BackupRestoreDialog(
            colorCount = colorCount,
            customFontCount = customFontCount,
            presetCount = presetCount,
            backupState = backupState,
            onExportBackup = onExportBackup,
            onImportBackup = onImportBackup,
            onShareBackup = onShareBackup,
            onDismiss = {
                onClearBackupStatus()
                showBackupDialog = false
            }
        )
    }

    if (demoState.isGenerating || demoState.error != null) {
        AlertDialog(
            onDismissRequest = {
                if (demoState.error != null) onDismissDemoError()
            },
            containerColor = CapSheet,
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayCircle,
                        contentDescription = null,
                        tint = CapSelectionYellow,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = if (demoState.error != null) "Demo setup failed" else "Creating 60s Demo Video",
                        color = CapTextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (demoState.error != null) {
                        Text(
                            text = demoState.error,
                            color = CapDanger,
                            fontSize = 13.sp
                        )
                    } else {
                        Text(
                            text = demoState.message.ifBlank { "Generating 1080×1920 • 30fps • 75 MB demo…" },
                            color = CapTextSecondary,
                            fontSize = 13.sp
                        )
                        LinearProgressIndicator(
                            progress = { demoState.progress.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(50)),
                            color = CapSelectionYellow,
                            trackColor = CapSurfaceElevated
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "01:00 • 1080×1920 • 75 MB",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                                color = CapTextTimestamp
                            )
                            Text(
                                text = "${(demoState.progress * 100f).toInt().coerceIn(0, 100)}%",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = CapSelectionYellow
                            )
                        }
                    }
                }
            },
            confirmButton = {
                if (demoState.error != null) {
                    TextButton(onClick = {
                        onDismissDemoError()
                        onOpenDemo()
                    }) {
                        Text("Retry", color = CapSelectionYellow, fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        if (demoState.error != null) onDismissDemoError() else onCancelDemo()
                    }
                ) {
                    Text(
                        text = if (demoState.error != null) "Close" else "Cancel",
                        color = CapTextSecondary
                    )
                }
            }
        )
    }
}

@Composable
private fun StudioCapabilityChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(CapBackground.copy(alpha = 0.65f))
            .border(1.dp, CapDivider, RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(12.dp))
        Text(label, fontSize = 10.sp, color = CapTextSecondary, fontWeight = FontWeight.Medium)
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
            AudioExtractor.loadThumbnail(project.videoPath, 320, 480)
        }
    }

    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(CapSheet)
            .border(1.dp, CapDivider, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("project_card_${project.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(9f / 12.5f)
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

            // Duration pill
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.78f))
                    .padding(horizontal = 7.dp, vertical = 3.dp)
            ) {
                Text(
                    text = formatTimestampMmSs(project.durationMs),
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    color = CapSelectionYellow
                )
            }

            // Segments badge
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.78f))
                    .padding(horizontal = 6.dp, vertical = 3.dp)
            ) {
                Text(
                    text = "${project.segments.size} cues",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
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
                        .background(Color.Black.copy(alpha = 0.65f)),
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
            modifier = Modifier.padding(11.dp),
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
fun ProjectImportSheet(
    pendingImport: PendingImport,
    onUpdateOptions: ((TranscriptionOptions) -> TranscriptionOptions) -> Unit,
    onPickSrt: () -> Unit,
    onOpenSmartShare: () -> Unit = {},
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
                    .background(CapHandle)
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
                    Text("Set up captions", style = MaterialTheme.typography.titleLarge)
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

            // ---- OPTION 1: Smart Share AI (Gemini / ChatGPT / Claude — Free) ----
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(CapSelectionYellow.copy(alpha = 0.16f))
                    .border(1.5.dp, CapSelectionYellow.copy(alpha = 0.85f), RoundedCornerShape(16.dp))
                    .clickable(onClick = onOpenSmartShare)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .testTag("smart_share_pending_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(CapSelectionYellow),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        tint = CapBackground,
                        modifier = Modifier.size(21.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Smart Share AI (Free)",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = CapTextPrimary
                    )
                    Text(
                        "Send to your Gemini, ChatGPT or Claude • Auto SRT",
                        fontSize = 11.sp,
                        color = CapTextSecondary
                    )
                }
                Icon(Icons.Rounded.Add, contentDescription = null, tint = CapSelectionYellow)
            }

            // ---- OPTION 2: Offline .SRT / .ASS Subtitle Import ----
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(CapAccentCyan.copy(alpha = 0.14f))
                        .border(1.5.dp, CapAccentCyan.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
                        .clickable(onClick = onPickSrt)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .testTag("import_srt_pending_button"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(CapAccentCyan),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Outlined.Subtitles,
                            contentDescription = null,
                            tint = CapBackground,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Import .SRT subtitle file",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = CapTextPrimary
                        )
                        Text(
                            "Offline • Auto-fixes overlapping timecodes",
                            fontSize = 11.sp,
                            color = CapTextSecondary
                        )
                    }
                    Icon(Icons.Rounded.Add, contentDescription = null, tint = CapAccentCyan)
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(CapSelectionYellow.copy(alpha = 0.14f))
                        .border(1.5.dp, CapSelectionYellow.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
                        .clickable(onClick = onPickSrt)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .testTag("import_ass_pending_button"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(CapSelectionYellow),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Outlined.Subtitles,
                            contentDescription = null,
                            tint = CapBackground,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Import .ASS styled subtitles",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = CapTextPrimary
                        )
                        Text(
                            "Keeps fonts, colors, position, glow & karaoke timing",
                            fontSize = 11.sp,
                            color = CapTextSecondary
                        )
                    }
                    Icon(Icons.Rounded.Add, contentDescription = null, tint = CapSelectionYellow)
                }
            }

            // ---- OPTION 2: AI Auto-Caption ----
            Text(
                "Or generate automatically",
                style = MaterialTheme.typography.labelMedium,
                color = CapTextTimestamp,
                modifier = Modifier.padding(top = 4.dp)
            )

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
                        .padding(horizontal = 14.dp, vertical = 11.dp)
                        .testTag("language_option_${lang.name.lowercase()}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(lang.displayName, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = CapTextPrimary)
                        Text(lang.subtitle, fontSize = 11.sp, color = CapTextSecondary)
                    }
                    if (selected) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(CapSelectionYellow),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = CapBackground, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }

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
                            .background(if (selected) CapSelectionYellow else CapChip)
                            .clickable { onUpdateOptions { it.copy(pacing = pacing) } }
                            .padding(vertical = 9.dp, horizontal = 6.dp),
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

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(CapChip)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Auto-highlight key words", fontSize = 13.sp, color = CapTextPrimary)
                Switch(
                    checked = opts.autoHighlight,
                    onCheckedChange = { enabled -> onUpdateOptions { it.copy(autoHighlight = enabled) } },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = CapBackground,
                        checkedTrackColor = CapSelectionYellow
                    )
                )
            }

            OutlinedTextField(
                value = opts.contextHint,
                onValueChange = { hint -> onUpdateOptions { it.copy(contextHint = hint) } },
                label = { Text("Context hint (optional)", fontSize = 12.sp) },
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
                    .height(50.dp)
                    .testTag("auto_captions_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CapSelectionYellow,
                    contentColor = CapBackground
                )
            ) {
                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Generate auto captions", fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }

            TextButton(
                onClick = onSkipCaptions,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .testTag("skip_captions_button")
            ) {
                Text("Open blank timeline editor", color = CapTextSecondary, fontSize = 13.sp)
            }
        }
    }
}
