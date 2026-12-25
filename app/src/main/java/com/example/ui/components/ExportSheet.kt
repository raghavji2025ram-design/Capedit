package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ExportFormat
import com.example.media.ExportResult
import com.example.ui.theme.CapActiveSegment
import com.example.ui.theme.CapBackground
import com.example.ui.theme.CapChip
import com.example.ui.theme.CapDanger
import com.example.ui.theme.CapDivider
import com.example.ui.theme.CapSelectionYellow
import com.example.ui.theme.CapSheet
import com.example.ui.theme.CapSuccess
import com.example.ui.theme.CapTextPrimary
import com.example.ui.theme.CapTextSecondary
import com.example.ui.viewmodel.ExportUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportSheet(
    exportState: ExportUiState,
    onStartExport: (ExportFormat) -> Unit,
    onCancelExport: () -> Unit,
    onShare: (ExportResult) -> Unit,
    onOpenExport: (ExportResult) -> Unit = {},
    onRetrySaveToGallery: (ExportResult) -> Unit = {},
    onExportAgain: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedFormat by remember { mutableStateOf(ExportFormat.BURNED_MP4) }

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
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Export captions", style = MaterialTheme.typography.titleMedium)
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close export")
                }
            }

            when {
                exportState.isExporting -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(CapChip)
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = exportState.message.ifEmpty { "Rendering video…" },
                            style = MaterialTheme.typography.bodyMedium,
                            color = CapTextPrimary
                        )
                        LinearProgressIndicator(
                            progress = { exportState.progress.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(50)),
                            color = CapSelectionYellow,
                            trackColor = CapActiveSegment
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${(exportState.progress * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = CapSelectionYellow
                            )
                            Text(
                                text = "Runs in background safely",
                                style = MaterialTheme.typography.labelSmall,
                                color = CapTextSecondary
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(50)
                    ) {
                        Text("Continue in background", color = CapTextPrimary)
                    }
                    OutlinedButton(
                        onClick = onCancelExport,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(50)
                    ) {
                        Text("Cancel export", color = CapDanger)
                    }
                }

                exportState.result != null -> {
                    val res = exportState.result
                    val savedOk = res.savedToGallery
                    val sizeLabel = if (res.fileSizeBytes > 0L) {
                        val mb = res.fileSizeBytes / (1024.0 * 1024.0)
                        if (mb >= 1.0) String.format(java.util.Locale.US, " • %.1f MB", mb)
                        else String.format(java.util.Locale.US, " • %d KB", (res.fileSizeBytes / 1024L).coerceAtLeast(1L))
                    } else ""
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (savedOk) CapChip else CapDanger.copy(alpha = 0.14f))
                            .border(
                                width = 1.dp,
                                color = if (savedOk) CapSuccess.copy(alpha = 0.45f) else CapDanger.copy(alpha = 0.6f),
                                shape = RoundedCornerShape(16.dp)
                            )
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = if (savedOk) Icons.Outlined.CheckCircle else Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = if (savedOk) CapSuccess else CapDanger,
                            modifier = Modifier.size(28.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = if (savedOk) "Export saved$sizeLabel" else "Not saved to Gallery",
                                fontWeight = FontWeight.SemiBold,
                                color = CapTextPrimary
                            )
                            Text(
                                text = res.galleryMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (savedOk) CapTextSecondary else CapDanger
                            )
                            if (!savedOk && !res.saveError.isNullOrBlank()) {
                                Text(
                                    text = res.saveError,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CapTextSecondary
                                )
                            }
                        }
                    }
                    if (!savedOk) {
                        Button(
                            onClick = { onRetrySaveToGallery(res) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("retry_save_gallery_button"),
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CapSelectionYellow,
                                contentColor = CapBackground
                            )
                        ) {
                            Icon(Icons.Outlined.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Retry Save to Gallery", fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Button(
                            onClick = { onOpenExport(res) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("open_export_gallery_button"),
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CapSelectionYellow,
                                contentColor = CapBackground
                            )
                        ) {
                            Icon(Icons.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (res.mimeType == "video/mp4") "Open in Gallery / Player" else "Open Exported File",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Button(
                        onClick = { onShare(res) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("share_export_button"),
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CapTextPrimary,
                            contentColor = CapBackground
                        )
                    ) {
                        Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Open Share Sheet", fontWeight = FontWeight.SemiBold)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onExportAgain,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("export_again_button"),
                            shape = RoundedCornerShape(50)
                        ) {
                            Text("Export again", color = CapSelectionYellow, fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            shape = RoundedCornerShape(50)
                        ) {
                            Text("Done", color = CapTextPrimary)
                        }
                    }
                }

                else -> {
                    if (exportState.error != null) {
                        Text(
                            text = exportState.error,
                            color = CapDanger,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(CapDanger.copy(alpha = 0.14f))
                                .padding(12.dp)
                        )
                    }

                    ExportFormat.entries.forEach { fmt ->
                        val active = selectedFormat == fmt
                        val icon = when (fmt) {
                            ExportFormat.BURNED_MP4 -> Icons.Outlined.Movie
                            ExportFormat.TRANSPARENT_PNG_ZIP -> Icons.Outlined.Layers
                            ExportFormat.SRT -> Icons.Outlined.Subtitles
                            ExportFormat.ASS -> Icons.Outlined.ClosedCaption
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (active) CapActiveSegment else CapChip)
                                .border(
                                    1.5.dp,
                                    if (active) CapSelectionYellow else CapDivider,
                                    RoundedCornerShape(14.dp)
                                )
                                .clickable { selectedFormat = fmt }
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(icon, contentDescription = null, tint = CapTextPrimary)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    fmt.label,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                    color = CapTextPrimary
                                )
                                Text(fmt.detail, fontSize = 12.sp, color = CapTextSecondary)
                            }
                            Text(
                                ".${fmt.extension.uppercase()}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (active) CapSelectionYellow else CapTextSecondary
                            )
                        }
                    }

                    Spacer(Modifier.height(2.dp))
                    Button(
                        onClick = { onStartExport(selectedFormat) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("start_export_button"),
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CapTextPrimary,
                            contentColor = CapBackground
                        )
                    ) {
                        Text("Export ${selectedFormat.extension.uppercase()}", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
