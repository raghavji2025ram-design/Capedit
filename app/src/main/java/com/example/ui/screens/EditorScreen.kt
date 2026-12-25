package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.outlined.Animation
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CaptionAnimation
import com.example.data.model.CaptionAnimationDirection
import com.example.data.model.CaptionKeyframe
import com.example.data.model.CaptionLanguage
import com.example.data.model.CaptionPacing
import com.example.data.model.CaptionPosition
import com.example.data.model.CustomFont
import com.example.data.model.CustomSwatch
import com.example.data.model.EasingCurve
import com.example.data.model.EditorMode
import com.example.data.model.ExportFormat
import com.example.data.model.HighlightPreset
import com.example.data.model.Project
import com.example.data.model.Segment
import com.example.data.model.Style
import com.example.data.model.TranscriptionOptions
import com.example.data.model.Word
import com.example.data.model.collectUsedColors
import com.example.data.model.effectiveBoxOffsetX
import com.example.data.model.effectiveBoxOffsetY
import com.example.data.model.formatTimestampDetailed
import com.example.media.ExportResult
import com.example.ui.components.BackupRestoreDialog
import com.example.ui.components.CaptionOverlay
import com.example.ui.components.CaptionTimeline
import com.example.ui.components.ColorPickerSheet
import com.example.ui.components.ColorTarget
import com.example.ui.components.ExportSheet
import com.example.ui.components.EyedropperOverlay
import com.example.ui.components.StudioCaptionsTab
import com.example.ui.components.StudioHighlightTab
import com.example.ui.components.StudioMotionTab
import com.example.ui.components.StudioRotateTab
import com.example.ui.components.StudioStyleTab
import com.example.ui.components.StudioTab
import com.example.ui.components.VideoPlayerSurface
import com.example.ui.theme.CapAccentCyan
import com.example.ui.theme.CapActiveSegment
import com.example.ui.theme.CapBackground
import com.example.ui.theme.CapChip
import com.example.ui.theme.CapDivider
import com.example.ui.theme.CapSelectionYellow
import com.example.ui.theme.CapSheet
import com.example.ui.theme.CapTextDisabled
import com.example.ui.theme.CapTextPrimary
import com.example.ui.theme.CapTextSecondary
import com.example.ui.theme.CapTextTimestamp
import com.example.ui.viewmodel.BackupUiState
import com.example.ui.viewmodel.ExportUiState

private data class ActiveColorPickerState(
    val target: ColorTarget,
    val isGlow: Boolean = false,
    val isSelectedOnly: Boolean = false,
    val initialHex: String,
    val gradientStart: String?,
    val gradientEnd: String?,
    val gradientAngle: Float
)

@Composable
fun EditorScreen(
    project: Project,
    editorMode: EditorMode,
    selectedWordIds: Set<String>,
    isPlaying: Boolean,
    playbackMs: Long,
    seekRequestMs: Long?,
    isFullscreen: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    fonts: List<CustomFont>,
    swatches: List<CustomSwatch>,
    highlightPresets: List<HighlightPreset> = emptyList(),
    backupState: BackupUiState = BackupUiState(),
    exportState: ExportUiState,
    eyedropperFrame: android.graphics.Bitmap?,
    onClose: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSetPlaying: (Boolean) -> Unit,
    onUpdatePlaybackMs: (Long) -> Unit,
    onSeekConsumed: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleFullscreen: () -> Unit,
    onExitFullscreen: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onWordTapped: (Word) -> Unit,
    onToggleWordSelection: (Word) -> Unit = onWordTapped,
    onClearSelection: () -> Unit = {},
    onUpdateDisplayTextOverride: (String?) -> Unit = {},
    onClearHighlightForSelected: () -> Unit = {},
    onSaveHighlightPreset: (String, Style) -> Unit = { _, _ -> },
    onDeleteHighlightPreset: (String) -> Unit = {},
    onApplyPresetToSelected: (HighlightPreset) -> Unit = {},
    onApplyPresetToAllLines: (HighlightPreset) -> Unit = {},
    onSelectSegment: (Segment) -> Unit,
    onTrimSegmentStart: (String) -> Unit,
    onUpdateSegmentTiming: (String, Long, Long) -> Unit,
    onMoveSegment: (String, Long) -> Unit,
    onUpdateSegmentText: (String, String) -> Unit,
    onCutSegment: (String, Long) -> String? = { _, _ -> null },
    onDeleteSegment: (String) -> Unit,
    onAddManualWord: (String) -> Unit,
    onApplyStyleToSelected: ((Style) -> Style) -> Unit,
    onUpdateGlobalStyle: ((Style) -> Style) -> Unit,
    onSelectPositionPreset: (CaptionPosition) -> Unit,
    onBeginBoxDrag: () -> Unit,
    onUpdateBoxOffset: (Float, Float) -> Unit,
    onUpdateSegmentBoxSize: (String, Float?, Float?) -> Unit = { _, _, _ -> },
    onResetSegmentBoxSize: (String) -> Unit = {},
    onApplyBoxPositionToAll: (String) -> Unit = {},
    onResetBoxPosition: () -> Unit,
    onBeginRotationDrag: () -> Unit,
    onUpdateGlobalRotation: (Float) -> Unit,
    onSetGlobalRotationImmediate: (Float) -> Unit,
    onToggleRotationLock: () -> Unit,
    onResetRotation: () -> Unit,
    onApplyAnimationAll: (CaptionAnimation, Long, CaptionAnimationDirection, Float) -> Unit,
    onUpdateEasingCurve: (EasingCurve) -> Unit = {},
    onAddOrUpdateKeyframe: (segmentId: String, timeFraction: Float) -> String? = { _, _ -> null },
    onUpdateKeyframe: (segmentId: String, keyframeId: String, (CaptionKeyframe) -> CaptionKeyframe) -> Unit = { _, _, _ -> },
    onDeleteKeyframe: (segmentId: String, keyframeId: String) -> Unit = { _, _ -> },
    onClearKeyframes: (segmentId: String) -> Unit = {},
    onPreviewSegment: (Segment?) -> Unit = {},
    onImportSrt: () -> Unit,
    onOpenSmartShare: () -> Unit = {},
    onAutoHighlight: () -> Unit,
    onRebalanceSegments: () -> Unit,
    onReTranscribe: (TranscriptionOptions) -> Unit,
    onAddSwatch: (String) -> Unit,
    onDeleteSwatch: (String) -> Unit,
    onUploadFont: () -> Unit,
    onDeleteFont: (CustomFont) -> Unit,
    onExportBackup: () -> Unit = {},
    onImportBackup: () -> Unit = {},
    onShareBackup: () -> Unit = {},
    onClearBackupStatus: () -> Unit = {},
    onPrepareEyedropper: () -> Unit,
    onClearEyedropper: () -> Unit,
    onBeginAnimCompleteEdit: () -> Unit = {},
    onUpdateSegmentAnimComplete: (String, Float?) -> Unit = { _, _ -> },
    onStartExport: (ExportFormat) -> Unit,
    onCancelExport: () -> Unit,
    onResetExportState: () -> Unit,
    onShareExport: (ExportResult) -> Unit,
    onOpenExport: (ExportResult) -> Unit = {},
    onRetrySaveToGallery: (ExportResult) -> Unit = {},
    onDurationDetected: (Long) -> Unit = {}
) {
    var activeTab by remember { mutableStateOf<StudioTab?>(null) }
    var previewWeight by remember { mutableFloatStateOf(0.46f) } // draggable split 0.34f..0.76f
    var previewRotationDeg by remember { mutableFloatStateOf(0f) } // Preview-ONLY rotation (never changes export!)
    val animatedPreviewRot by animateFloatAsState(
        targetValue = previewRotationDeg,
        animationSpec = tween(durationMillis = 220),
        label = "previewWindowRotation"
    )
    var isTimelineCollapsed by remember { mutableStateOf(false) }
    var applyStyleToSelectedOnly by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }
    var showBackupDialog by remember { mutableStateOf(false) }
    var activeColorPicker by remember { mutableStateOf<ActiveColorPickerState?>(null) }
    var eyedropperCallback by remember { mutableStateOf<((Color) -> Unit)?>(null) }
    var editingSegmentDialog by remember { mutableStateOf<Segment?>(null) }
    var timingSegmentDialog by remember { mutableStateOf<Segment?>(null) }
    var addCueDialogVisible by remember { mutableStateOf(false) }
    var retranscribeDialogVisible by remember { mutableStateOf(false) }

    val selectedSegment by remember(project.segments, selectedWordIds, playbackMs) {
        derivedStateOf {
            project.segments.firstOrNull { seg -> seg.words.any { it.id in selectedWordIds } }
                ?: project.segments.firstOrNull { playbackMs in it.start..it.end }
        }
    }

    val protectedHighlightCount by remember(project.segments) {
        derivedStateOf {
            project.segments.sumOf { seg -> seg.words.count { it.style != null } }
        }
    }

    val effectiveEditStyle by remember(project.globalStyle) {
        derivedStateOf { project.globalStyle }
    }

    BackHandler {
        when {
            eyedropperFrame != null -> {
                eyedropperCallback = null
                onClearEyedropper()
            }
            activeColorPicker != null -> activeColorPicker = null
            showExportSheet && !exportState.isExporting -> {
                onResetExportState()
                showExportSheet = false
            }
            isFullscreen -> onExitFullscreen()
            activeTab != null -> activeTab = null
            else -> onClose()
        }
    }

    if (eyedropperFrame != null && eyedropperCallback != null) {
        EyedropperOverlay(
            frameBitmap = eyedropperFrame,
            onColorPicked = { sampled ->
                eyedropperCallback?.invoke(sampled)
                eyedropperCallback = null
                onClearEyedropper()
            },
            onDismiss = {
                eyedropperCallback = null
                onClearEyedropper()
            }
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CapBackground)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        // ---- TOP STUDIO BAR ----
        if (!isFullscreen) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("editor_close_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back to projects",
                        tint = CapTextPrimary
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = project.title,
                        color = CapTextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${project.segments.size} cues • ${project.globalStyle.fontFamily}",
                        color = CapTextTimestamp,
                        fontSize = 11.sp,
                        maxLines = 1
                    )
                }

                IconButton(
                    onClick = onUndo,
                    enabled = canUndo,
                    modifier = Modifier.testTag("undo_button")
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.Undo,
                        contentDescription = "Undo",
                        tint = if (canUndo) CapTextPrimary else CapTextDisabled,
                        modifier = Modifier.size(21.dp)
                    )
                }
                IconButton(
                    onClick = { showBackupDialog = true },
                    modifier = Modifier.testTag("editor_backup_button")
                ) {
                    Icon(
                        Icons.Rounded.Backup,
                        contentDescription = "Backup colors, fonts & presets",
                        tint = CapAccentCyan,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = onRedo,
                    enabled = canRedo,
                    modifier = Modifier.testTag("redo_button")
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.Redo,
                        contentDescription = "Redo",
                        tint = if (canRedo) CapTextPrimary else CapTextDisabled,
                        modifier = Modifier.size(21.dp)
                    )
                }

                Row(
                    modifier = Modifier
                        .padding(end = 6.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(CapSelectionYellow)
                        .clickable { showExportSheet = true }
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                        .testTag("editor_done_export_button"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = "Export", tint = CapBackground, modifier = Modifier.size(16.dp))
                    Text("Export", color = CapBackground, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // ---- CENTERED VIDEO PREVIEW STAGE ----
        val effectivePreviewWeight = when {
            isFullscreen -> 1f
            activeTab == null -> 1f
            isTimelineCollapsed -> (previewWeight + 0.14f).coerceIn(0.62f, 0.78f)
            else -> previewWeight.coerceIn(0.34f, 0.72f)
        }
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(effectivePreviewWeight)
                .background(Color(0xFF040A07))
                .padding(vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            val stageW = maxWidth
            val stageH = maxHeight
            val isSideways = (previewRotationDeg.toInt() % 180) != 0
            val density = LocalDensity.current
            val baseH = stageH.coerceAtLeast(1.dp)
            val baseW = (baseH * (9f / 16f)).coerceAtMost(stageW)
            val fitScale = if (isSideways) {
                val bwPx = with(density) { baseW.toPx() }.coerceAtLeast(1f)
                val bhPx = with(density) { baseH.toPx() }.coerceAtLeast(1f)
                val swPx = with(density) { (stageW - 16.dp).toPx() }.coerceAtLeast(1f)
                val shPx = with(density) { (stageH - 16.dp).toPx() }.coerceAtLeast(1f)
                minOf(swPx / bhPx, shPx / bwPx).coerceIn(0.4f, 1.3f)
            } else 1f

            Box(
                modifier = Modifier
                    .size(width = baseW, height = baseH)
                    .graphicsLayer {
                        rotationZ = animatedPreviewRot
                        scaleX = fitScale
                        scaleY = fitScale
                        clip = false
                    }
                    .background(Color.Black, RoundedCornerShape(8.dp))
                    .border(1.dp, if (isSideways) CapAccentCyan.copy(alpha = 0.7f) else CapDivider, RoundedCornerShape(8.dp))
            ) {
                VideoPlayerSurface(
                    videoPath = project.videoPath,
                    isPlaying = isPlaying,
                    seekRequestMs = seekRequestMs,
                    onSeekConsumed = onSeekConsumed,
                    onPositionUpdate = onUpdatePlaybackMs,
                    onPlaybackCompleted = {
                        onSetPlaying(false)
                        onSeekTo(0L)
                    },
                    onDurationDetected = onDurationDetected,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(8.dp))
                )
                val showEditorGuides = !isFullscreen && activeTab != null
                CaptionOverlay(
                    project = project,
                    playbackMs = playbackMs,
                    showBoundingBox = showEditorGuides,
                    selectedWordIds = selectedWordIds,
                    onDragStart = onBeginBoxDrag,
                    onDragOffset = onUpdateBoxOffset,
                    onResizeStart = onBeginBoxDrag,
                    onResizeBox = onUpdateSegmentBoxSize,
                    onRotateStart = onBeginRotationDrag,
                    onRotateChange = onUpdateGlobalRotation,
                    onToggleRotationLock = onToggleRotationLock,
                    previewRotationDeg = previewRotationDeg,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { clip = false }
                )
            }

            // Preview-only Rotate View button (top-right) — export ALWAYS preserves original video orientation!
            if (!isFullscreen) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (previewRotationDeg != 0f) CapActiveSegment else Color.Black.copy(alpha = 0.65f))
                        .border(
                            1.dp,
                            if (previewRotationDeg != 0f) CapAccentCyan else CapDivider,
                            RoundedCornerShape(50)
                        )
                        .clickable {
                            previewRotationDeg = (previewRotationDeg + 90f) % 360f
                        }
                        .padding(horizontal = 9.dp, vertical = 5.dp)
                        .testTag("rotate_preview_window_button"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ScreenRotation,
                        contentDescription = "Rotate preview window only",
                        tint = if (previewRotationDeg != 0f) CapAccentCyan else CapTextPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (previewRotationDeg != 0f) "View ${previewRotationDeg.toInt()}°" else "Rotate View",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (previewRotationDeg != 0f) CapAccentCyan else CapTextPrimary
                    )
                }

                if (previewRotationDeg != 0f) {
                    Text(
                        text = "Preview only • Export stays original",
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Medium,
                        color = CapAccentCyan,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.Black.copy(alpha = 0.72f))
                            .border(0.5.dp, CapAccentCyan.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 7.dp, vertical = 4.dp)
                    )
                }
            }

            // Quick Center-Text badge only when studio options are open AND a caption is under the playhead
            val activeCue = project.segments.firstOrNull { playbackMs in it.start..it.end }
            if (!isFullscreen && activeTab != null && activeCue != null) {
                val segOffX = effectiveBoxOffsetX(activeCue, project)
                val segOffY = effectiveBoxOffsetY(activeCue, project)
                val isDefaultPos = kotlin.math.abs(segOffX) < 0.01f &&
                    kotlin.math.abs(segOffY - CaptionPosition.BOTTOM.offsetY) < 0.01f
                Text(
                    text = if (isDefaultPos) {
                        "Drag this line to move"
                    } else {
                        "Center this line"
                    },
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    color = CapTextPrimary,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.Black.copy(alpha = 0.65f))
                        .border(0.5.dp, CapDivider, RoundedCornerShape(8.dp))
                        .clickable { onResetBoxPosition() }
                        .padding(horizontal = 8.dp, vertical = 5.dp)
                )
            }

            // Fullscreen button overlay (bottom-right of preview stage)
            IconButton(
                onClick = onToggleFullscreen,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .testTag("fullscreen_button")
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.65f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isFullscreen) Icons.Rounded.CloseFullscreen else Icons.Rounded.OpenInFull,
                        contentDescription = if (isFullscreen) "Exit fullscreen" else "Fullscreen preview",
                        tint = CapTextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // ---- DRAGGABLE RESIZE SLIDER HANDLE (Slide down to enlarge video & hide timeline) ----
        if (!isFullscreen) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp)
                    .background(CapSheet)
                    .pointerInput(isTimelineCollapsed) {
                        detectVerticalDragGestures { change, dragAmount ->
                            change.consume()
                            val delta = dragAmount / 650f
                            val next = (previewWeight + delta).coerceIn(0.34f, 0.74f)
                            previewWeight = next
                            if (dragAmount > 14f && next >= 0.64f) {
                                isTimelineCollapsed = true
                            } else if (dragAmount < -14f && isTimelineCollapsed) {
                                isTimelineCollapsed = false
                            }
                        }
                    }
                    .padding(horizontal = 12.dp)
                    .testTag("preview_resize_handle"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Quick compact Play/Pause when timeline is hidden
                if (isTimelineCollapsed) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.clickable { onTogglePlayPause() }
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = CapSelectionYellow,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = formatTimestampDetailed(playbackMs),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = CapSelectionYellow
                        )
                    }
                } else {
                    Spacer(Modifier.width(56.dp))
                }

                // Center pill grab bar
                Box(
                    modifier = Modifier
                        .width(44.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (isTimelineCollapsed) CapSelectionYellow else CapDivider)
                )

                // Quick one-tap collapse / expand timeline button
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(CapBackground)
                        .border(0.5.dp, CapDivider, RoundedCornerShape(50))
                        .clickable {
                            isTimelineCollapsed = !isTimelineCollapsed
                            if (!isTimelineCollapsed && previewWeight > 0.54f) {
                                previewWeight = 0.46f
                            }
                        }
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                        .testTag("toggle_timeline_button"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = if (isTimelineCollapsed) "Timeline" else "Hide",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isTimelineCollapsed) CapSelectionYellow else CapTextSecondary
                    )
                    Icon(
                        imageVector = if (isTimelineCollapsed) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                        contentDescription = if (isTimelineCollapsed) "Show timeline" else "Hide timeline",
                        tint = if (isTimelineCollapsed) CapSelectionYellow else CapTextSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }

        // ---- INTERACTIVE MULTI-TRACK TIMELINE (Hidden when collapsed or dragged down) ----
        if (!isTimelineCollapsed || isFullscreen) {
            CaptionTimeline(
                videoPath = project.videoPath,
                segments = project.segments,
                durationMs = project.durationMs,
                playbackMs = playbackMs,
                isPlaying = isPlaying,
                selectedSegmentId = selectedSegment?.id,
                onTogglePlayPause = onTogglePlayPause,
                onSeekTo = onSeekTo,
                onSelectSegment = onSelectSegment,
                onTrimSegmentStart = onTrimSegmentStart,
                onUpdateSegmentTiming = onUpdateSegmentTiming,
                onMoveSegmentStart = onTrimSegmentStart,
                onMoveSegment = onMoveSegment,
                onCutSegment = onCutSegment,
                onDeleteSegment = onDeleteSegment,
                onEditSegment = { editingSegmentDialog = it },
                onAdjustSegmentTiming = { timingSegmentDialog = it },
                onBeginAnimCompleteEdit = onBeginAnimCompleteEdit,
                onUpdateSegmentAnimComplete = onUpdateSegmentAnimComplete,
                onClearSelection = onClearSelection
            )
        }

        // ---- TABBED STUDIO CONTROL DECK (Hidden by default; shown ONLY when a tab is clicked) ----
        val currentOpenTab = activeTab
        if (!isFullscreen && currentOpenTab != null) {
            val deckWeight = if (isTimelineCollapsed) {
                (1f - effectivePreviewWeight).coerceIn(0.24f, 0.38f)
            } else {
                (1f - effectivePreviewWeight).coerceIn(0.28f, 0.66f)
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(deckWeight)
                    .background(CapSheet)
                    .testTag("studio_control_deck")
            ) {
                // Compact Drawer Header with one-tap Close back to clean timeline
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .background(CapBackground.copy(alpha = 0.6f))
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = when (currentOpenTab) {
                            StudioTab.CAPTIONS -> "Captions"
                            StudioTab.HIGHLIGHT -> "Highlight"
                            StudioTab.STYLE -> "Style"
                            StudioTab.MOTION -> "Motion"
                            StudioTab.ROTATE -> "Rotate"
                        },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = CapSelectionYellow
                    )
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(CapChip)
                            .clickable { activeTab = null }
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                            .testTag("close_studio_panel_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Hide panel",
                            tint = CapTextSecondary,
                            modifier = Modifier.size(13.dp)
                        )
                        Text("Hide", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = CapTextSecondary)
                    }
                }
                Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                when (currentOpenTab) {
                    StudioTab.CAPTIONS -> StudioCaptionsTab(
                        project = project,
                        playbackMs = playbackMs,
                        isPlaying = isPlaying,
                        selectedSegmentId = selectedSegment?.id,
                        selectedWordIds = selectedWordIds,
                        onAddSegment = { addCueDialogVisible = true },
                        onImportSrt = onImportSrt,
                        onOpenSmartShare = onOpenSmartShare,
                        onFixTimecodes = onRebalanceSegments,
                        onOpenRetranscribe = { retranscribeDialogVisible = true },
                        onAutoHighlight = onAutoHighlight,
                        onSelectSegment = { seg ->
                            onClearSelection()
                            onSeekTo(seg.start)
                        },
                        onEditSegment = { editingSegmentDialog = it },
                        onAdjustSegmentTiming = { timingSegmentDialog = it },
                        onDeleteSegment = { onDeleteSegment(it.id) },
                        onWordClick = onWordTapped,
                        onToggleWordSelection = onToggleWordSelection,
                        onOpenHighlightTab = {
                            onClearSelection()
                            activeTab = StudioTab.HIGHLIGHT
                        }
                    )

                    StudioTab.HIGHLIGHT -> StudioHighlightTab(
                        project = project,
                        playbackMs = playbackMs,
                        selectedWordIds = selectedWordIds,
                        fonts = fonts,
                        highlightPresetsList = highlightPresets,
                        onSavePreset = onSaveHighlightPreset,
                        onDeletePreset = onDeleteHighlightPreset,
                        onApplyPresetToSelected = onApplyPresetToSelected,
                        onApplyPresetToAllLines = onApplyPresetToAllLines,
                        onSelectSegment = onSelectSegment,
                        onSeekTo = onSeekTo,
                        onToggleWord = onToggleWordSelection,
                        onSelectAllInSegment = onSelectSegment,
                        onClearSelection = onClearSelection,
                        onApplyStyleToSelected = onApplyStyleToSelected,
                        onUpdateDisplayTextOverride = onUpdateDisplayTextOverride,
                        onClearHighlightForSelected = onClearHighlightForSelected,
                        onImportFont = onUploadFont,
                        onOpenColorPicker = { target, st ->
                            activeColorPicker = ActiveColorPickerState(
                                target = target,
                                isGlow = false,
                                isSelectedOnly = true,
                                initialHex = when (target) {
                                    ColorTarget.TEXT -> st.gradientStart ?: st.textColor
                                    ColorTarget.OUTLINE -> st.outlineColor
                                    ColorTarget.BOX -> st.boxColor ?: "#B8000000"
                                    ColorTarget.BOX_BORDER -> st.boxBorderColor ?: "#FFFFC233"
                                },
                                gradientStart = if (target == ColorTarget.TEXT) st.gradientStart else null,
                                gradientEnd = if (target == ColorTarget.TEXT) st.gradientEnd else null,
                                gradientAngle = st.gradientAngle
                            )
                        },
                        onOpenGlowColorPicker = {
                            val st = project.segments.flatMap { it.words }
                                .firstOrNull { it.id in selectedWordIds }?.style ?: project.globalStyle
                            activeColorPicker = ActiveColorPickerState(
                                target = ColorTarget.TEXT,
                                isGlow = true,
                                isSelectedOnly = true,
                                initialHex = st.glowColor ?: st.gradientStart ?: st.textColor,
                                gradientStart = null,
                                gradientEnd = null,
                                gradientAngle = 0f
                            )
                        },
                        onPreviewSelectedWord = { word ->
                            onSeekTo(word.start)
                            onSetPlaying(true)
                        }
                    )

                    StudioTab.STYLE -> StudioStyleTab(
                        style = project.globalStyle,
                        fonts = fonts,
                        applyToSelectedOnly = false,
                        selectedWordCount = 0,
                        protectedHighlightCount = protectedHighlightCount,
                        activeSegment = selectedSegment,
                        onToggleScope = { },
                        onUpdateStyle = { transform -> onUpdateGlobalStyle(transform) },
                        onImportFont = onUploadFont,
                        onDeleteFont = onDeleteFont,
                        onBeginBoxResize = onBeginBoxDrag,
                        onUpdateBoxSize = onUpdateSegmentBoxSize,
                        onResetBoxSize = onResetSegmentBoxSize,
                        onApplyBoxToAll = onApplyBoxPositionToAll,
                        wordSpacing = project.globalStyle.wordSpacing,
                        lineSpacing = project.globalStyle.lineSpacing,
                        onUpdateSpacing = { ws, ls ->
                            onUpdateGlobalStyle { s ->
                                s.copy(
                                    wordSpacing = ws ?: s.wordSpacing,
                                    lineSpacing = ls ?: s.lineSpacing
                                )
                            }
                        },
                        onOpenColorPicker = { target, st ->
                            activeColorPicker = ActiveColorPickerState(
                                target = target,
                                isGlow = false,
                                isSelectedOnly = false,
                                initialHex = when (target) {
                                    ColorTarget.TEXT -> st.gradientStart ?: st.textColor
                                    ColorTarget.OUTLINE -> st.outlineColor
                                    ColorTarget.BOX -> st.boxColor ?: "#B8000000"
                                    ColorTarget.BOX_BORDER -> st.boxBorderColor ?: "#FFFFFFFF"
                                },
                                gradientStart = if (target == ColorTarget.TEXT) st.gradientStart else null,
                                gradientEnd = if (target == ColorTarget.TEXT) st.gradientEnd else null,
                                gradientAngle = st.gradientAngle
                            )
                        },
                        onOpenGlowColorPicker = {
                            val st = project.globalStyle
                            activeColorPicker = ActiveColorPickerState(
                                target = ColorTarget.TEXT,
                                isGlow = true,
                                isSelectedOnly = false,
                                initialHex = st.glowColor ?: st.gradientStart ?: st.textColor,
                                gradientStart = null,
                                gradientEnd = null,
                                gradientAngle = 0f
                            )
                        }
                    )

                    StudioTab.MOTION -> StudioMotionTab(
                        currentAnimation = project.globalStyle.animation ?: CaptionAnimation.NONE,
                        currentDirection = project.globalStyle.animationDirection,
                        durationMs = project.globalStyle.animationDurationMs,
                        speedMultiplier = project.globalStyle.animationSpeed,
                        currentEasingCurve = project.globalStyle.easingCurve,
                        activeSegment = selectedSegment,
                        playbackMs = playbackMs,
                        onSelectAnimation = { anim, dur, dir, spd ->
                            onApplyAnimationAll(anim, dur, dir, spd)
                        },
                        onUpdateEasingCurve = onUpdateEasingCurve,
                        onSeekTo = onSeekTo,
                        onAddOrUpdateKeyframe = onAddOrUpdateKeyframe,
                        onUpdateKeyframe = onUpdateKeyframe,
                        onDeleteKeyframe = onDeleteKeyframe,
                        onClearKeyframes = onClearKeyframes,
                        onPreviewAnimation = {
                            onPreviewSegment(selectedSegment)
                        }
                    )

                    StudioTab.ROTATE -> StudioRotateTab(
                        rotationDeg = project.globalStyle.rotationDeg,
                        rotationLocked = project.globalStyle.rotationLocked,
                        positionPreset = project.positionPreset,
                        onBeginRotate = onBeginRotationDrag,
                        onChangeRotation = onUpdateGlobalRotation,
                        onSnapRotation = onSetGlobalRotationImmediate,
                        onToggleLock = onToggleRotationLock,
                        onResetRotation = onResetRotation,
                        onSelectPosition = onSelectPositionPreset
                    )
                }
                }
            }
        }

        // ---- BOTTOM STUDIO NAVIGATION TABS (Tap to open, tap again to hide) ----
        if (!isFullscreen) {
            HorizontalDivider(color = CapDivider, thickness = 1.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(60.dp)
                    .background(CapBackground)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BottomStudioNavItem(Icons.Outlined.Subtitles, "Captions", activeTab == StudioTab.CAPTIONS, Modifier.weight(1f).testTag("tab_captions")) {
                    activeTab = if (activeTab == StudioTab.CAPTIONS) null else StudioTab.CAPTIONS
                }
                BottomStudioNavItem(Icons.Rounded.AutoFixHigh, "Highlight", activeTab == StudioTab.HIGHLIGHT, Modifier.weight(1f).testTag("tab_highlight")) {
                    if (activeTab == StudioTab.HIGHLIGHT) {
                        activeTab = null
                    } else {
                        onClearSelection()
                        activeTab = StudioTab.HIGHLIGHT
                    }
                }
                BottomStudioNavItem(Icons.Outlined.Palette, "Style", activeTab == StudioTab.STYLE, Modifier.weight(1f).testTag("tab_style")) {
                    activeTab = if (activeTab == StudioTab.STYLE) null else StudioTab.STYLE
                }
                BottomStudioNavItem(Icons.Outlined.Animation, "Motion", activeTab == StudioTab.MOTION, Modifier.weight(1f).testTag("tab_motion")) {
                    activeTab = if (activeTab == StudioTab.MOTION) null else StudioTab.MOTION
                }
                BottomStudioNavItem(Icons.Rounded.RotateRight, "Rotate", activeTab == StudioTab.ROTATE, Modifier.weight(1f).testTag("tab_rotate")) {
                    activeTab = if (activeTab == StudioTab.ROTATE) null else StudioTab.ROTATE
                }
            }
        }
    }

    // ---- MODALS & DIALOGS ----

    activeColorPicker?.let { cp ->
        ColorPickerSheet(
            title = when {
                cp.isGlow -> "Glow color"
                cp.target == ColorTarget.TEXT -> "Text color"
                cp.target == ColorTarget.OUTLINE -> "Outline color"
                cp.target == ColorTarget.BOX_BORDER -> "Box border color"
                else -> "Background box color"
            },
            initialHex = cp.initialHex,
            allowGradient = !cp.isGlow && cp.target == ColorTarget.TEXT,
            initialGradientStart = cp.gradientStart,
            initialGradientEnd = cp.gradientEnd,
            initialGradientAngle = cp.gradientAngle,
            swatches = swatches,
            onAddSwatch = onAddSwatch,
            onDeleteSwatch = onDeleteSwatch,
            onPickEyedropper = { cb ->
                eyedropperCallback = cb
                onPrepareEyedropper()
            },
            onApplySolid = { hex ->
                val updater: (Style) -> Style = { st ->
                    if (cp.isGlow) {
                        st.copy(glow = true, glowColor = hex)
                    } else {
                        when (cp.target) {
                            ColorTarget.TEXT -> st.copy(textColor = hex, gradientStart = null, gradientEnd = null)
                            ColorTarget.OUTLINE -> st.copy(outlineColor = hex)
                            ColorTarget.BOX -> st.copy(boxColor = hex)
                            ColorTarget.BOX_BORDER -> st.copy(
                                boxBorderColor = hex,
                                boxBorderWidth = if (st.boxBorderWidth <= 0.1f) 2.2f else st.boxBorderWidth
                            )
                        }
                    }
                }
                if (cp.isSelectedOnly) onApplyStyleToSelected(updater) else onUpdateGlobalStyle(updater)
            },
            onApplyGradient = { c1, c2, angle ->
                val updater: (Style) -> Style = { st ->
                    st.copy(gradientStart = c1, gradientEnd = c2, gradientAngle = angle)
                }
                if (cp.isSelectedOnly) onApplyStyleToSelected(updater) else onUpdateGlobalStyle(updater)
            },
            onDismiss = { activeColorPicker = null }
        )
    }

    if (showExportSheet) {
        ExportSheet(
            exportState = exportState,
            onStartExport = onStartExport,
            onCancelExport = onCancelExport,
            onShare = onShareExport,
            onOpenExport = onOpenExport,
            onRetrySaveToGallery = onRetrySaveToGallery,
            onExportAgain = onResetExportState,
            onDismiss = {
                onResetExportState()
                showExportSheet = false
            }
        )
    }

    if (showBackupDialog) {
        val usedColorsCount = remember(project, swatches, highlightPresets) {
            collectUsedColors(listOf(project), swatches, highlightPresets).size
        }
        val customFontsCount = remember(fonts) { fonts.count { !it.isBundled } }
        BackupRestoreDialog(
            colorCount = usedColorsCount,
            customFontCount = customFontsCount,
            presetCount = highlightPresets.size,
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

    editingSegmentDialog?.let { seg ->
        var text by remember(seg.id) { mutableStateOf(seg.words.joinToString(" ") { it.text }) }
        AlertDialog(
            onDismissRequest = { editingSegmentDialog = null },
            containerColor = CapSheet,
            title = { Text("Edit caption line", color = CapTextPrimary) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CapSelectionYellow,
                        unfocusedBorderColor = CapDivider,
                        focusedTextColor = CapTextPrimary,
                        unfocusedTextColor = CapTextPrimary
                    )
                )
            },
            confirmButton = {
                TextButton(
                    enabled = text.isNotBlank(),
                    onClick = {
                        onUpdateSegmentText(seg.id, text)
                        editingSegmentDialog = null
                    }
                ) {
                    Text("Save", color = if (text.isNotBlank()) CapSelectionYellow else CapTextDisabled, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { editingSegmentDialog = null }) {
                    Text("Cancel", color = CapTextSecondary)
                }
            }
        )
    }

    timingSegmentDialog?.let { seg ->
        var startMs by remember(seg.id) { mutableFloatStateOf(seg.start.toFloat()) }
        var endMs by remember(seg.id) { mutableFloatStateOf(seg.end.toFloat()) }
        val maxDur = project.durationMs.coerceAtLeast(1000L).toFloat()
        AlertDialog(
            onDismissRequest = { timingSegmentDialog = null },
            containerColor = CapSheet,
            title = { Text("Adjust cue timing", color = CapTextPrimary, fontSize = 16.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Start: ${formatTimestampDetailed(startMs.toLong())}", color = CapSelectionYellow, fontSize = 12.sp)
                    Slider(
                        value = startMs.coerceIn(0f, maxDur),
                        onValueChange = {
                            val cs = it.coerceIn(0f, (maxDur - 200f).coerceAtLeast(0f))
                            startMs = cs
                            if (endMs < startMs + 200f) endMs = (startMs + 200f).coerceAtMost(maxDur)
                        },
                        valueRange = 0f..maxDur,
                        colors = SliderDefaults.colors(thumbColor = CapSelectionYellow, activeTrackColor = CapSelectionYellow)
                    )
                    Text("End: ${formatTimestampDetailed(endMs.toLong())}", color = CapAccentCyan, fontSize = 12.sp)
                    Slider(
                        value = endMs.coerceIn(0f, maxDur),
                        onValueChange = {
                            val ce = it.coerceIn(200f.coerceAtMost(maxDur), maxDur)
                            endMs = ce
                            if (startMs > endMs - 200f) startMs = (endMs - 200f).coerceAtLeast(0f)
                        },
                        valueRange = 0f..maxDur,
                        colors = SliderDefaults.colors(thumbColor = CapAccentCyan, activeTrackColor = CapAccentCyan)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onTrimSegmentStart(seg.id)
                    onUpdateSegmentTiming(seg.id, startMs.toLong(), endMs.toLong())
                    timingSegmentDialog = null
                }) {
                    Text("Apply", color = CapSelectionYellow, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { timingSegmentDialog = null }) {
                    Text("Cancel", color = CapTextSecondary)
                }
            }
        )
    }

    if (addCueDialogVisible) {
        var newText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { addCueDialogVisible = false },
            containerColor = CapSheet,
            title = { Text("Add caption at ${formatTimestampDetailed(playbackMs)}", color = CapTextPrimary, fontSize = 16.sp) },
            text = {
                OutlinedTextField(
                    value = newText,
                    onValueChange = { newText = it },
                    placeholder = { Text("Type caption line…", color = CapTextTimestamp) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CapSelectionYellow,
                        unfocusedBorderColor = CapDivider,
                        focusedTextColor = CapTextPrimary,
                        unfocusedTextColor = CapTextPrimary
                    )
                )
            },
            confirmButton = {
                TextButton(
                    enabled = newText.isNotBlank(),
                    onClick = {
                        onAddManualWord(newText)
                        addCueDialogVisible = false
                    }
                ) {
                    Text("Add", color = if (newText.isNotBlank()) CapSelectionYellow else CapTextDisabled, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { addCueDialogVisible = false }) {
                    Text("Cancel", color = CapTextSecondary)
                }
            }
        )
    }

    if (retranscribeDialogVisible) {
        var opts by remember(project.id) { mutableStateOf(TranscriptionOptions(language = project.language)) }
        AlertDialog(
            onDismissRequest = { retranscribeDialogVisible = false },
            containerColor = CapSheet,
            title = { Text("Auto-caption audio", color = CapTextPrimary) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CaptionLanguage.entries.forEach { lang ->
                        val selected = opts.language == lang
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) CapActiveSegment else CapChip)
                                .border(1.dp, if (selected) CapSelectionYellow else CapDivider, RoundedCornerShape(12.dp))
                                .clickable { opts = opts.copy(language = lang) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(lang.displayName, color = CapTextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                Text(lang.subtitle, color = CapTextSecondary, fontSize = 11.sp)
                            }
                            if (selected) Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = CapSelectionYellow, modifier = Modifier.size(18.dp))
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CaptionPacing.entries.forEach { pacing ->
                            val selected = opts.pacing == pacing
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) CapSelectionYellow else CapChip)
                                    .clickable { opts = opts.copy(pacing = pacing) }
                                    .padding(vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(pacing.displayName, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = if (selected) CapBackground else CapTextPrimary)
                                Text("${pacing.minWords}-${pacing.maxWords}w", fontSize = 10.sp, color = if (selected) CapBackground.copy(alpha = 0.7f) else CapTextTimestamp)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(CapChip)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Auto-highlight key words", color = CapTextPrimary, fontSize = 13.sp)
                        Switch(
                            checked = opts.autoHighlight,
                            onCheckedChange = { opts = opts.copy(autoHighlight = it) },
                            colors = SwitchDefaults.colors(checkedThumbColor = CapBackground, checkedTrackColor = CapSelectionYellow)
                        )
                    }

                    OutlinedTextField(
                        value = opts.contextHint,
                        onValueChange = { opts = opts.copy(contextHint = it) },
                        placeholder = { Text("Context hint (optional)", color = CapTextTimestamp, fontSize = 12.sp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CapSelectionYellow,
                            unfocusedBorderColor = CapDivider,
                            focusedTextColor = CapTextPrimary,
                            unfocusedTextColor = CapTextPrimary
                        )
                    )
                    OutlinedButton(
                        onClick = {
                            retranscribeDialogVisible = false
                            onOpenSmartShare()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        border = BorderStroke(1.dp, CapAccentCyan.copy(alpha = 0.7f)),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(
                            Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = CapAccentCyan,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "Or use Smart Share AI (Free)",
                            color = CapAccentCyan,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    retranscribeDialogVisible = false
                    onReTranscribe(opts)
                }) {
                    Text("Generate", color = CapSelectionYellow, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { retranscribeDialogVisible = false }) {
                    Text("Cancel", color = CapTextSecondary)
                }
            }
        )
    }
}

@Composable
private fun BottomStudioNavItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .padding(horizontal = 4.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) CapActiveSegment else Color.Transparent)
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) CapSelectionYellow else CapTextSecondary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) CapSelectionYellow else CapTextSecondary
        )
    }
}
