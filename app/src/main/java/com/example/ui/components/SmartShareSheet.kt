package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.outlined.Audiotrack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CaptionLanguage
import com.example.data.model.CaptionPacing
import com.example.data.model.TranscriptionOptions
import com.example.data.model.formatTimestampMmSs
import com.example.media.ExternalAiApp
import com.example.media.SmartShareHelper
import com.example.ui.theme.CapAccentCyan
import com.example.ui.theme.CapActiveSegment
import com.example.ui.theme.CapBackground
import com.example.ui.theme.CapChip
import com.example.ui.theme.CapDivider
import com.example.ui.theme.CapHandle
import com.example.ui.theme.CapSelectionYellow
import com.example.ui.theme.CapSheet
import com.example.ui.theme.CapSuccess
import com.example.ui.theme.CapTextPrimary
import com.example.ui.theme.CapTextSecondary
import com.example.ui.theme.CapTextTimestamp
import com.example.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmartShareSheet(
    clipTitle: String,
    durationMs: Long,
    initialOptions: TranscriptionOptions,
    isPreparingShare: Boolean,
    shareStatusMessage: String?,
    detectedClipboardSrt: String?,
    detectedClipboardCueCount: Int,
    onShareToAi: (app: ExternalAiApp?, sendVideo: Boolean, options: TranscriptionOptions) -> Unit,
    onCopyPromptOnly: (options: TranscriptionOptions) -> Unit,
    onApplySubtitleText: (String) -> Unit,
    onPickSubtitleFile: () -> Unit,
    onRefreshClipboard: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var options by remember { mutableStateOf(initialOptions) }
    var sendVideoInstead by remember { mutableStateOf(false) }
    var pastedText by remember { mutableStateOf("") }

    val installedMap = remember {
        ExternalAiApp.entries.associateWith { SmartShareHelper.isAppInstalled(context, it.packageName) }
    }

    LaunchedEffect(Unit) {
        onRefreshClipboard()
    }

    val pastedCueCount = remember(pastedText) {
        if (pastedText.length >= 12) SmartShareHelper.countDetectedCues(pastedText) else 0
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CapSheet,
        contentColor = CapTextPrimary,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = 10.dp)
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
                .padding(horizontal = 18.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = CapSelectionYellow,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            "Smart Share AI",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = CapTextPrimary
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(CapSelectionYellow.copy(alpha = 0.16f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                "FREE",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = CapSelectionYellow
                            )
                        }
                    }
                    Text(
                        "$clipTitle • ${formatTimestampMmSs(durationMs)} • Your own Gemini, ChatGPT or Claude",
                        fontSize = 11.sp,
                        color = CapTextTimestamp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close Smart Share")
                }
            }

            // 3-step guide pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(CapChip)
                    .border(1.dp, CapDivider, RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StepBadge("1", "Share clip", CapSelectionYellow)
                Text("→", color = CapTextTimestamp, fontSize = 12.sp)
                StepBadge("2", "Copy SRT", CapAccentCyan)
                Text("→", color = CapTextTimestamp, fontSize = 12.sp)
                StepBadge("3", "Auto apply", CapSuccess)
            }

            // Live Clipboard Auto-Detect Banner
            if (!detectedClipboardSrt.isNullOrBlank() && detectedClipboardCueCount > 0) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(CapSuccess.copy(alpha = 0.14f))
                        .border(1.5.dp, CapSuccess.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("smart_share_clipboard_banner"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = CapSuccess,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "SRT ready in clipboard!",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = CapTextPrimary
                        )
                        Text(
                            "$detectedClipboardCueCount caption lines detected",
                            fontSize = 11.sp,
                            color = CapTextSecondary
                        )
                    }
                    Button(
                        onClick = { onApplySubtitleText(detectedClipboardSrt) },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CapSuccess,
                            contentColor = CapBackground
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("smart_share_apply_clipboard_button")
                    ) {
                        Text("Apply", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }

            // Step 1: Prompt & Settings
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(CapActiveSegment.copy(alpha = 0.65f))
                    .border(1.dp, CapDivider, RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Step 1 • Share audio + auto-copied prompt",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = CapSelectionYellow
                )

                // Language chips
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CaptionLanguage.entries.forEach { lang ->
                        val sel = options.language == lang
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (sel) CapSelectionYellow else CapChip)
                                .border(1.dp, if (sel) CapSelectionYellow else CapDivider, RoundedCornerShape(10.dp))
                                .clickable { options = options.copy(language = lang) }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                lang.displayName,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (sel) CapBackground else CapTextPrimary,
                                maxLines = 1
                            )
                        }
                    }
                }

                // Pacing chips
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CaptionPacing.entries.forEach { pacing ->
                        val sel = options.pacing == pacing
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (sel) CapAccentCyan else CapChip)
                                .border(1.dp, if (sel) CapAccentCyan else CapDivider, RoundedCornerShape(10.dp))
                                .clickable { options = options.copy(pacing = pacing) }
                                .padding(vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                pacing.displayName,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (sel) CapBackground else CapTextPrimary
                            )
                            Text(
                                "${pacing.minWords}-${pacing.maxWords}w",
                                fontSize = 9.sp,
                                color = if (sel) CapBackground.copy(alpha = 0.78f) else CapTextTimestamp
                            )
                        }
                    }
                }

                // Context hint
                OutlinedTextField(
                    value = options.contextHint,
                    onValueChange = { options = options.copy(contextHint = it) },
                    placeholder = { Text("Song name or tricky words (optional)", color = CapTextTimestamp, fontSize = 11.sp) },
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
                    shape = RoundedCornerShape(10.dp)
                )

                // Audio vs Video toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (!sendVideoInstead) CapActiveSegment else CapChip)
                            .border(
                                1.2.dp,
                                if (!sendVideoInstead) CapSelectionYellow else CapDivider,
                                RoundedCornerShape(10.dp)
                            )
                            .clickable { sendVideoInstead = false }
                            .padding(horizontal = 8.dp, vertical = 8.dp)
                            .testTag("smart_share_audio_toggle"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            Icons.Outlined.Audiotrack,
                            contentDescription = null,
                            tint = if (!sendVideoInstead) CapSelectionYellow else CapTextSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            "Audio (Fast)",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (!sendVideoInstead) CapTextPrimary else CapTextSecondary
                        )
                    }
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (sendVideoInstead) CapActiveSegment else CapChip)
                            .border(
                                1.2.dp,
                                if (sendVideoInstead) CapAccentCyan else CapDivider,
                                RoundedCornerShape(10.dp)
                            )
                            .clickable { sendVideoInstead = true }
                            .padding(horizontal = 8.dp, vertical = 8.dp)
                            .testTag("smart_share_video_toggle"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            Icons.Outlined.Videocam,
                            contentDescription = null,
                            tint = if (sendVideoInstead) CapAccentCyan else CapTextSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            "Video (.mp4)",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (sendVideoInstead) CapTextPrimary else CapTextSecondary
                        )
                    }
                }

                // Target AI app quick-share cards
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ExternalAiApp.entries.forEach { app ->
                        val installed = installedMap[app] == true
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(CapChip)
                                .border(
                                    1.2.dp,
                                    if (installed) CapSelectionYellow.copy(alpha = 0.7f) else CapDivider,
                                    RoundedCornerShape(12.dp)
                                )
                                .clickable(enabled = !isPreparingShare) {
                                    onShareToAi(app, sendVideoInstead, options)
                                }
                                .padding(horizontal = 6.dp, vertical = 10.dp)
                                .testTag("smart_share_app_${app.name.lowercase()}"),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                app.displayName,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = CapTextPrimary
                            )
                            Text(
                                if (installed) "Installed" else "Share sheet",
                                fontSize = 9.sp,
                                color = if (installed) CapSelectionYellow else CapTextTimestamp,
                                maxLines = 1
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onShareToAi(null, sendVideoInstead, options) },
                        enabled = !isPreparingShare,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("smart_share_chooser_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CapSelectionYellow,
                            contentColor = CapBackground
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp)
                    ) {
                        if (isPreparingShare) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = CapBackground
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Preparing…", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        } else {
                            Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Share & Copy Prompt", fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
                        }
                    }

                    OutlinedButton(
                        onClick = { onCopyPromptOnly(options) },
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("smart_share_copy_prompt_button"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, CapDivider),
                        contentPadding = PaddingValues(horizontal = 12.dp)
                    ) {
                        Icon(
                            Icons.Outlined.ContentCopy,
                            contentDescription = "Copy prompt only",
                            tint = CapTextPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                if (!shareStatusMessage.isNullOrBlank()) {
                    Text(
                        shareStatusMessage,
                        fontSize = 11.sp,
                        color = CapAccentCyan,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Step 2: Paste or Import SRT / ASS
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(CapActiveSegment.copy(alpha = 0.65f))
                    .border(1.dp, CapDivider, RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Step 2 • Paste AI reply (.SRT / .ASS)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = CapAccentCyan
                    )
                    if (pastedCueCount > 0) {
                        Text(
                            "$pastedCueCount cues ready",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = CapSuccess
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val clip = SmartShareHelper.readClipboardText(context)
                            if (!clip.isNullOrBlank()) {
                                pastedText = clip
                            } else {
                                android.widget.Toast.makeText(
                                    context,
                                    "Clipboard is empty — copy the SRT reply first",
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            }
                            onRefreshClipboard()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("smart_share_paste_button"),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, CapAccentCyan.copy(alpha = 0.6f))
                    ) {
                        Icon(
                            Icons.Outlined.ContentPaste,
                            contentDescription = null,
                            tint = CapAccentCyan,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text("Paste Clipboard", fontSize = 12.sp, color = CapTextPrimary)
                    }

                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onPickSubtitleFile()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("smart_share_import_file_button"),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, CapDivider)
                    ) {
                        Icon(
                            Icons.Outlined.Subtitles,
                            contentDescription = null,
                            tint = CapSelectionYellow,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text("Import File", fontSize = 12.sp, color = CapTextPrimary)
                    }
                }

                OutlinedTextField(
                    value = pastedText,
                    onValueChange = { pastedText = it },
                    placeholder = {
                        Text(
                            "Paste full Gemini / ChatGPT / Claude reply here — markdown fences & extra chat text are stripped automatically.",
                            color = CapTextTimestamp,
                            fontSize = 11.sp
                        )
                    },
                    minLines = 3,
                    maxLines = 6,
                    textStyle = androidx.compose.ui.text.TextStyle(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        color = CapTextPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("smart_share_srt_input"),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CapAccentCyan,
                        unfocusedBorderColor = CapDivider,
                        focusedContainerColor = CapChip,
                        unfocusedContainerColor = CapChip,
                        focusedTextColor = CapTextPrimary,
                        unfocusedTextColor = CapTextPrimary
                    ),
                    shape = RoundedCornerShape(10.dp)
                )

                Button(
                    onClick = { onApplySubtitleText(pastedText) },
                    enabled = pastedText.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("smart_share_apply_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CapAccentCyan,
                        contentColor = CapBackground
                    )
                ) {
                    Icon(Icons.Outlined.Subtitles, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (pastedCueCount > 0) "Apply $pastedCueCount Captions to Timeline" else "Apply Captions to Timeline",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun StepBadge(number: String, label: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .background(color),
            contentAlignment = Alignment.Center
        ) {
            Text(number, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = CapBackground)
        }
        Text(label, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = CapTextPrimary)
    }
}
