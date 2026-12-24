package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.ai.TranscriptionStage
import com.example.ai.getLocalAppCheckDebugToken
import com.example.data.model.CaptionLanguage
import com.example.ui.theme.CapActiveSegment
import com.example.ui.theme.CapBackground
import com.example.ui.theme.CapChip
import com.example.ui.theme.CapDanger
import com.example.ui.theme.CapDivider
import com.example.ui.theme.CapSelectionYellow
import com.example.ui.theme.CapSheet
import com.example.ui.theme.CapSuccess
import com.example.ui.theme.CapTextDisabled
import com.example.ui.theme.CapTextPrimary
import com.example.ui.theme.CapTextSecondary
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.viewmodel.TranscriptionUiState

@Composable
fun ProcessingScreen(
    state: TranscriptionUiState,
    onRetry: () -> Unit,
    onOpenSmartShare: () -> Unit = {},
    onEditManually: () -> Unit,
    onCancel: () -> Unit
) {
    BackHandler { onCancel() }

    val steps = buildList {
        add(TranscriptionStage.EXTRACTING_AUDIO to "Extract audio track")
        add(TranscriptionStage.TRANSCRIBING to "Transcribe with word timestamps")
        if (state.options.language == CaptionLanguage.HINGLISH) {
            add(TranscriptionStage.TRANSLITERATING to "Transliterate Hindi → Roman")
        }
        add(TranscriptionStage.SEGMENTING to "Balance caption segments")
        if (state.options.autoHighlight) {
            add(TranscriptionStage.HIGHLIGHTING to "Highlight key emphasis words")
        }
    }

    val currentOrdinal = steps.indexOfFirst { it.first == state.stage }.let {
        if (state.stage == TranscriptionStage.COMPLETED) steps.size else it
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CapBackground)
            .safeDrawingPadding()
    ) {
        IconButton(
            onClick = onCancel,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
        ) {
            Icon(Icons.Rounded.Close, contentDescription = "Cancel", tint = CapTextPrimary)
        }

        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            if (state.error != null) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(CapDanger.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Outlined.ErrorOutline,
                        contentDescription = null,
                        tint = CapDanger,
                        modifier = Modifier.size(34.dp)
                    )
                }
                Text(
                    text = "Transcription paused",
                    style = MaterialTheme.typography.titleLarge,
                    color = CapTextPrimary
                )
                Text(
                    text = state.error,
                    style = MaterialTheme.typography.bodyMedium,
                    color = CapTextSecondary,
                    textAlign = TextAlign.Center
                )
                val context = LocalContext.current
                val debugToken = remember(state.error) {
                    if (BuildConfig.DEBUG) getLocalAppCheckDebugToken(context) else null
                }
                if (debugToken != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(CapSheet)
                            .border(1.dp, CapDivider, RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "App Check Debug Token",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = CapSelectionYellow
                            )
                            Text(
                                text = debugToken,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                                color = CapTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("App Check Debug Token", debugToken))
                                Toast.makeText(context, "Debug token copied", Toast.LENGTH_SHORT).show()
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = "Copy debug token",
                                tint = CapSelectionYellow,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                Button(
                    onClick = onOpenSmartShare,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CapSelectionYellow,
                        contentColor = CapBackground
                    )
                ) {
                    Text("Use Gemini / ChatGPT / Claude (Free)", fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = onRetry,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CapTextPrimary,
                        contentColor = CapBackground
                    )
                ) {
                    Text("Retry", fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = onEditManually,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(50)
                ) {
                    Text("Edit offline manually", color = CapTextPrimary)
                }
            } else {
                CircularProgressIndicator(
                    modifier = Modifier.size(52.dp),
                    color = CapSelectionYellow,
                    trackColor = CapChip,
                    strokeWidth = 3.5.dp
                )

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = state.message.ifEmpty { "Processing video…" },
                        style = MaterialTheme.typography.titleMedium,
                        color = CapTextPrimary,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "${state.options.language.displayName} • ${state.projectTitle}",
                        style = MaterialTheme.typography.labelMedium,
                        color = CapTextSecondary
                    )
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = { state.progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(50)),
                        color = CapSelectionYellow,
                        trackColor = CapActiveSegment
                    )
                    Text(
                        text = "${(state.progress.coerceIn(0f, 1f) * 100).toInt()}%",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        color = CapTextSecondary
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(CapSheet)
                        .border(1.dp, CapDivider, RoundedCornerShape(16.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    steps.forEachIndexed { idx, (_, label) ->
                        val done = idx < currentOrdinal
                        val active = idx == currentOrdinal
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            when {
                                done -> Icon(
                                    Icons.Outlined.CheckCircle,
                                    contentDescription = null,
                                    tint = CapSuccess,
                                    modifier = Modifier.size(18.dp)
                                )
                                active -> Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .background(CapSelectionYellow)
                                )
                                else -> Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .border(1.5.dp, CapTextDisabled, CircleShape)
                                )
                            }
                            Text(
                                text = label,
                                fontSize = 13.sp,
                                color = when {
                                    done || active -> CapTextPrimary
                                    else -> CapTextDisabled
                                },
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                    }
                }
            }
        }
    }
}
