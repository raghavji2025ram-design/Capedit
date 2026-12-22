package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.CapAccentCyan
import com.example.ui.theme.CapActiveSegment
import com.example.ui.theme.CapBackground
import com.example.ui.theme.CapDanger
import com.example.ui.theme.CapDivider
import com.example.ui.theme.CapSelectionYellow
import com.example.ui.theme.CapSheet
import com.example.ui.theme.CapSurfaceElevated
import com.example.ui.theme.CapTextPrimary
import com.example.ui.theme.CapTextSecondary
import com.example.ui.theme.CapTextTimestamp
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.viewmodel.BackupUiState

@Composable
fun BackupRestoreDialog(
    colorCount: Int,
    customFontCount: Int,
    presetCount: Int,
    backupState: BackupUiState,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onShareBackup: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CapSheet,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Backup,
                contentDescription = null,
                tint = CapSelectionYellow,
                modifier = Modifier.size(28.dp)
            )
        },
        title = {
            Text(
                text = "Backup & Restore",
                color = CapTextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Save or restore all used colors, custom .TTF/.OTF fonts, and highlight presets in one portable .json file.",
                    color = CapTextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BackupStatPill("Colors", "$colorCount", Modifier.weight(1f))
                    BackupStatPill("Fonts", "$customFontCount", Modifier.weight(1f))
                    BackupStatPill("Presets", "$presetCount", Modifier.weight(1f))
                }

                if (backupState.isWorking) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(CapSurfaceElevated)
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = CapSelectionYellow
                        )
                        Text(
                            text = backupState.statusMessage ?: "Working…",
                            color = CapTextPrimary,
                            fontSize = 12.sp
                        )
                    }
                } else if (!backupState.statusMessage.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (backupState.isError) CapDanger.copy(alpha = 0.14f) else CapActiveSegment)
                            .border(
                                1.dp,
                                if (backupState.isError) CapDanger.copy(alpha = 0.6f) else CapAccentCyan.copy(alpha = 0.6f),
                                RoundedCornerShape(12.dp)
                            )
                            .padding(10.dp)
                    ) {
                        Text(
                            text = backupState.statusMessage,
                            color = if (backupState.isError) CapDanger else CapTextPrimary,
                            fontSize = 11.sp,
                            lineHeight = 16.sp
                        )
                    }
                }

                Button(
                    onClick = onExportBackup,
                    enabled = !backupState.isWorking,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("export_backup_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CapSelectionYellow,
                        contentColor = CapBackground
                    )
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save Backup (.json)", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }

                OutlinedButton(
                    onClick = onImportBackup,
                    enabled = !backupState.isWorking,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("import_backup_button"),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, CapAccentCyan)
                ) {
                    Icon(Icons.Rounded.Restore, contentDescription = null, tint = CapAccentCyan, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Restore from Backup", color = CapAccentCyan, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                }

                if (backupState.lastExportedUri != null) {
                    OutlinedButton(
                        onClick = onShareBackup,
                        enabled = !backupState.isWorking,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .testTag("share_backup_button"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, CapDivider)
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, tint = CapTextPrimary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Share Backup File", color = CapTextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = CapTextSecondary, fontWeight = FontWeight.SemiBold)
            }
        }
    )
}

@Composable
private fun BackupStatPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(CapSurfaceElevated)
            .border(1.dp, CapDivider, RoundedCornerShape(12.dp))
            .padding(vertical = 8.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = CapAccentCyan
        )
        Text(
            text = label,
            fontSize = 10.sp,
            color = CapTextTimestamp
        )
    }
}
