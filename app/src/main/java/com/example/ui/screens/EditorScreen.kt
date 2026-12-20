package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.CallSplit
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Merge
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CaptionLanguage
import com.example.data.model.CaptionPacing
import com.example.data.model.CaptionPosition
import com.example.data.model.CustomFont
import com.example.data.model.CustomSwatch
import com.example.data.model.EditorMode
import com.example.data.model.ExportFormat
import com.example.data.model.Project
import com.example.data.model.Segment
import com.example.data.model.Style
import com.example.data.model.TranscriptionOptions
import com.example.data.model.Word
import com.example.data.model.formatTimestampDetailed
import com.example.data.model.formatTimestampMmSs
import com.example.data.model.parseHexColor
import com.example.media.ExportResult
import com.example.ui.components.CaptionOverlay
import com.example.ui.components.ColorPickerSheet
import com.example.ui.components.ColorTarget
import com.example.ui.components.ExportSheet
import com.example.ui.components.EyedropperOverlay
import com.example.ui.components.GlobalStyleSheet
import com.example.ui.components.HighlightStylePanel
import com.example.ui.components.VideoPlayerSurface
import com.example.ui.theme.CapActiveSegment
import com.example.ui.theme.CapBackground
import com.example.ui.theme.CapChip
import com.example.ui.theme.CapDanger
import com.example.ui.theme.CapDivider
import com.example.ui.theme.CapHandle
import com.example.ui.theme.CapPillActiveBg
import com.example.ui.theme.CapPillActiveText
import com.example.ui.theme.CapPillToggleBg
import com.example.ui.theme.CapSelectionYellow
import com.example.ui.theme.CapSheet
import com.example.ui.theme.CapTextDisabled
import com.example.ui.theme.CapTextPrimary
import com.example.ui.theme.CapTextSecondary
import com.example.ui.theme.CapTextTimestamp
import com.example.ui.theme.CapToolbarCircle
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.viewmodel.ExportUiState

private data class ActiveColorPickerState(
    val target: ColorTarget,
    val isGlobal: Boolean,
    val initialHex: String,
    val gradientStart: String?,
    val gradientEnd: String?,
    val gradientAngle: Float
)

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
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
    onSetMode: (EditorMode) -> Unit,
    onWordTapped: (Word) -> Unit,
    onToggleWordSelection: (Word) -> Unit,
    onSelectWordRange: (String, String) -> Unit,
    onClearSelection: () -> Unit,
    onUpdateWordText: (String, String) -> Unit,
    onUpdateWordDisplayOverride: (Set<String>, String?) -> Unit,
    onUpdateWordTiming: (String, Long, Long) -> Unit,
    onDeleteSelectedWords: () -> Unit,
    onSplitSegmentAtWord: (String) -> Unit,
    onMergeSegmentWithNext: (String) -> Unit,
    onAddManualWord: (String) -> Unit,
    onApplyStyleToSelected: ((Style) -> Style) -> Unit,
    onClearHighlightSelected: () -> Unit,
    onUpdateGlobalStyle: ((Style) -> Style) -> Unit,
    onSelectPositionPreset: (CaptionPosition) -> Unit,
    onBeginBoxDrag: () -> Unit,
    onUpdateBoxOffset: (Float, Float) -> Unit,
    onApplyAnimationAll: (com.example.data.model.CaptionAnimation, Long) -> Unit,
    onAutoHighlight: () -> Unit,
    onRebalanceSegments: () -> Unit,
    onReTranscribe: (TranscriptionOptions) -> Unit,
    onAddSwatch: (String) -> Unit,
    onDeleteSwatch: (String) -> Unit,
    onUploadFont: () -> Unit,
    onDeleteFont: (CustomFont) -> Unit,
    onPrepareEyedropper: () -> Unit,
    onClearEyedropper: () -> Unit,
    onStartExport: (ExportFormat) -> Unit,
    onCancelExport: () -> Unit,
    onResetExportState: () -> Unit,
    onShareExport: (ExportResult) -> Unit
) {
    var sheetWeight by remember { mutableFloatStateOf(0.50f) }
    var showGlobalStyleSheet by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var activeColorPicker by remember { mutableStateOf<ActiveColorPickerState?>(null) }
    var eyedropperCallback by remember { mutableStateOf<((Color) -> Unit)?>(null) }
    var editingWordDialog by remember { mutableStateOf<Word?>(null) }
    var timingWordDialog by remember { mutableStateOf<Word?>(null) }
    var addWordDialogVisible by remember { mutableStateOf(false) }
    var retranscribeDialogVisible by remember { mutableStateOf(false) }
    var rangeAnchorWordId by remember { mutableStateOf<String?>(null) }

    val selectedWords by remember(project.segments, selectedWordIds) {
        derivedStateOf {
            if (selectedWordIds.isEmpty()) emptyList()
            else project.segments.flatMap { it.words }.filter { it.id in selectedWordIds }
        }
    }

    val activeSegmentIndex by remember(project.segments, playbackMs) {
        derivedStateOf {
            project.segments.indexOfFirst { playbackMs in it.start..it.end }
        }
    }

    val listState = rememberLazyListState()

    // Smooth auto-scroll during playback when active segment changes
    LaunchedEffect(activeSegmentIndex, isPlaying) {
        if (isPlaying && activeSegmentIndex >= 0) {
            listState.animateScrollToItem(activeSegmentIndex)
        }
    }

    BackHandler {
        when {
            eyedropperFrame != null -> {
                eyedropperCallback = null
                onClearEyedropper()
            }
            activeColorPicker != null -> activeColorPicker = null
            showGlobalStyleSheet -> showGlobalStyleSheet = false
            showExportSheet && !exportState.isExporting -> {
                onResetExportState()
                showExportSheet = false
            }
            isFullscreen -> onExitFullscreen()
            selectedWordIds.isNotEmpty() -> onClearSelection()
            else -> onClose()
        }
    }

    // Eyedropper full-screen frame sampler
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
        // ---- TOP BAR: X (left), ✓ (right) matching Edits reference ----
        if (!isFullscreen) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("editor_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close editor",
                        tint = CapTextPrimary,
                        modifier = Modifier.size(28.dp)
                    )
                }

                IconButton(
                    onClick = { showExportSheet = true },
                    modifier = Modifier.testTag("editor_done_export_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Done and export",
                        tint = CapTextPrimary,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }

        // ---- MAIN STAGE: 9:16 Video Preview + Transport + Resizable Caption Sheet ----
        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val totalHeight = maxHeight
            val previewHeight = if (isFullscreen) totalHeight else totalHeight * (1f - sheetWeight)

            Column(modifier = Modifier.fillMaxSize()) {
                // Centered 9:16 preview
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (isFullscreen) totalHeight - 56.dp else (previewHeight - 52.dp).coerceAtLeast(140.dp))
                        .padding(vertical = if (isFullscreen) 4.dp else 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .aspectRatio(9f / 16f)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color.Black)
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
                            modifier = Modifier.fillMaxSize()
                        )
                        CaptionOverlay(
                            project = project,
                            playbackMs = playbackMs,
                            showBoundingBox = !isFullscreen,
                            selectedWordIds = selectedWordIds,
                            onDragStart = onBeginBoxDrag,
                            onDragOffset = onUpdateBoxOffset,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                // Transport Bar: Play/Pause (left), Fullscreen (center), Undo/Redo (right)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = onTogglePlayPause,
                        modifier = Modifier.testTag("play_pause_button")
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = CapTextPrimary,
                            modifier = Modifier.size(30.dp)
                        )
                    }

                    IconButton(
                        onClick = onToggleFullscreen,
                        modifier = Modifier.testTag("fullscreen_button")
                    ) {
                        Icon(
                            imageVector = if (isFullscreen) Icons.Rounded.CloseFullscreen else Icons.Rounded.OpenInFull,
                            contentDescription = if (isFullscreen) "Exit fullscreen" else "Fullscreen preview",
                            tint = CapTextPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onUndo,
                            enabled = canUndo,
                            modifier = Modifier.testTag("undo_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Undo,
                                contentDescription = "Undo",
                                tint = if (canUndo) CapTextPrimary else CapTextDisabled,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        IconButton(
                            onClick = onRedo,
                            enabled = canRedo,
                            modifier = Modifier.testTag("redo_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Redo,
                                contentDescription = "Redo",
                                tint = if (canRedo) CapTextPrimary else CapTextDisabled,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                }

                // ---- BOTTOM SHEET (Caption Chips OR Highlight Style Panel) ----
                if (!isFullscreen) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                            .background(CapSheet)
                    ) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            // Drag handle to resize preview vs sheet
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(26.dp)
                                    .pointerInput(totalHeight) {
                                        detectVerticalDragGestures { change, dragAmount ->
                                            change.consume()
                                            val delta = -dragAmount / totalHeight.toPx().coerceAtLeast(1f)
                                            sheetWeight = (sheetWeight + delta).coerceIn(0.28f, 0.68f)
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(width = 36.dp, height = 4.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(CapHandle)
                                )
                            }

                            // Edit mode compact contextual action bar when chips are selected
                            AnimatedVisibility(
                                visible = editorMode == EditorMode.EDIT && selectedWords.isNotEmpty(),
                                enter = fadeIn() + slideInVertically(),
                                exit = fadeOut() + slideOutVertically()
                            ) {
                                val firstWord = selectedWords.firstOrNull()
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 4.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(CapActiveSegment)
                                        .padding(horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceEvenly
                                ) {
                                    if (selectedWords.size == 1 && firstWord != null) {
                                        CompactBarAction(Icons.Outlined.Edit, "Edit") {
                                            editingWordDialog = firstWord
                                        }
                                        CompactBarAction(Icons.Outlined.Schedule, "Time") {
                                            timingWordDialog = firstWord
                                        }
                                        CompactBarAction(Icons.Outlined.CallSplit, "Split") {
                                            onSplitSegmentAtWord(firstWord.id)
                                        }
                                        CompactBarAction(Icons.Outlined.Merge, "Merge") {
                                            onMergeSegmentWithNext(firstWord.id)
                                        }
                                    } else {
                                        Text(
                                            "${selectedWords.size} selected",
                                            fontSize = 12.sp,
                                            color = CapTextPrimary,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.padding(horizontal = 8.dp)
                                        )
                                    }
                                    CompactBarAction(
                                        Icons.Outlined.DeleteOutline,
                                        "Delete",
                                        tint = CapDanger
                                    ) {
                                        rangeAnchorWordId = null
                                        onDeleteSelectedWords()
                                    }
                                    IconButton(onClick = {
                                        rangeAnchorWordId = null
                                        onClearSelection()
                                    }) {
                                        Icon(
                                            Icons.Rounded.Close,
                                            contentDescription = "Clear selection",
                                            tint = CapTextSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }

                            // 60fps Caption Segment Chip List
                            if (project.segments.isEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.padding(24.dp)
                                    ) {
                                        Text(
                                            "No captions yet",
                                            color = CapTextPrimary,
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                        Text(
                                            "Add a caption manually or run Auto Captions from the ••• menu.",
                                            color = CapTextSecondary,
                                            style = MaterialTheme.typography.bodyMedium,
                                            textAlign = TextAlign.Center
                                        )
                                        TextButton(onClick = { addWordDialogVisible = true }) {
                                            Icon(Icons.Outlined.Add, contentDescription = null)
                                            Spacer(Modifier.width(6.dp))
                                            Text("Add caption at ${formatTimestampMmSs(playbackMs)}")
                                        }
                                    }
                                }
                            } else {
                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .testTag("caption_segments_list"),
                                    contentPadding = PaddingValues(
                                        start = 10.dp,
                                        end = 10.dp,
                                        top = 4.dp,
                                        bottom = 24.dp
                                    ),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    itemsIndexed(
                                        items = project.segments,
                                        key = { _, seg -> seg.id }
                                    ) { index, segment ->
                                        val isActiveSeg = index == activeSegmentIndex
                                        SegmentChipRow(
                                            segment = segment,
                                            isActiveSegment = isActiveSeg,
                                            playbackMs = playbackMs,
                                            selectedWordIds = selectedWordIds,
                                            onWordClick = { word ->
                                                if (rangeAnchorWordId != null && editorMode == EditorMode.HIGHLIGHT) {
                                                    onSelectWordRange(rangeAnchorWordId!!, word.id)
                                                    rangeAnchorWordId = null
                                                } else {
                                                    onWordTapped(word)
                                                }
                                            },
                                            onWordLongClick = { word ->
                                                if (editorMode == EditorMode.HIGHLIGHT) {
                                                    if (rangeAnchorWordId == null) {
                                                        rangeAnchorWordId = word.id
                                                        onToggleWordSelection(word)
                                                    } else {
                                                        onSelectWordRange(rangeAnchorWordId!!, word.id)
                                                        rangeAnchorWordId = null
                                                    }
                                                } else {
                                                    onToggleWordSelection(word)
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        // Highlight Mode Slide-Up Panel (overlays bottom portion of chip list)
                        androidx.compose.animation.AnimatedVisibility(
                            visible = editorMode == EditorMode.HIGHLIGHT && selectedWords.isNotEmpty(),
                            enter = slideInVertically { it } + fadeIn(),
                            exit = slideOutVertically { it } + fadeOut(),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxHeight(0.86f)
                        ) {
                            HighlightStylePanel(
                                selectedWords = selectedWords,
                                globalStyle = project.globalStyle,
                                fonts = fonts,
                                onStyleChange = onApplyStyleToSelected,
                                onDisplayTextChange = { override ->
                                    onUpdateWordDisplayOverride(selectedWordIds, override)
                                },
                                onOpenColorPicker = { target, st ->
                                    val initialHex = when (target) {
                                        ColorTarget.TEXT -> st.gradientStart ?: st.textColor
                                        ColorTarget.OUTLINE -> st.outlineColor
                                        ColorTarget.BOX -> st.boxColor ?: "#CC000000"
                                    }
                                    activeColorPicker = ActiveColorPickerState(
                                        target = target,
                                        isGlobal = false,
                                        initialHex = initialHex,
                                        gradientStart = if (target == ColorTarget.TEXT) st.gradientStart else null,
                                        gradientEnd = if (target == ColorTarget.TEXT) st.gradientEnd else null,
                                        gradientAngle = st.gradientAngle
                                    )
                                },
                                onUploadFont = onUploadFont,
                                onDeleteFont = onDeleteFont,
                                onClearHighlight = onClearHighlightSelected,
                                onClose = onClearSelection
                            )
                        }
                    }
                }
            }
        }

        // ---- PINNED BOTTOM TOOLBAR (Exact Edits reference layout) ----
        if (!isFullscreen) {
            HorizontalDivider(color = CapDivider, thickness = 0.5.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
                    .background(CapBackground)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Left: Wand / Pen (Global Style)
                IconButton(
                    onClick = { showGlobalStyleSheet = true },
                    modifier = Modifier.testTag("global_style_button")
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(CapToolbarCircle),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AutoFixHigh,
                            contentDescription = "Global caption style",
                            tint = CapTextPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                // Center: White-pill toggle "Edit | Highlight"
                Row(
                    modifier = Modifier
                        .width(214.dp)
                        .height(46.dp)
                        .clip(RoundedCornerShape(50))
                        .background(CapPillToggleBg)
                        .padding(3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ModePillTab(
                        label = "Edit",
                        selected = editorMode == EditorMode.EDIT,
                        onClick = {
                            rangeAnchorWordId = null
                            onSetMode(EditorMode.EDIT)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("mode_edit_pill")
                    )
                    ModePillTab(
                        label = "Highlight",
                        selected = editorMode == EditorMode.HIGHLIGHT,
                        onClick = {
                            rangeAnchorWordId = null
                            onSetMode(EditorMode.HIGHLIGHT)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("mode_highlight_pill")
                    )
                }

                // Right: ••• menu
                Box {
                    IconButton(
                        onClick = { showOverflowMenu = true },
                        modifier = Modifier.testTag("editor_more_menu_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(CapToolbarCircle),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreHoriz,
                                contentDescription = "More options",
                                tint = CapTextPrimary,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = showOverflowMenu,
                        onDismissRequest = { showOverflowMenu = false },
                        containerColor = CapSheet
                    ) {
                        DropdownMenuItem(
                            text = { Text("Add caption here", color = CapTextPrimary) },
                            onClick = {
                                showOverflowMenu = false
                                addWordDialogVisible = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("AI auto-highlight", color = CapTextPrimary) },
                            onClick = {
                                showOverflowMenu = false
                                onAutoHighlight()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Re-balance & fix timing", color = CapTextPrimary) },
                            onClick = {
                                showOverflowMenu = false
                                onRebalanceSegments()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Re-transcribe audio", color = CapTextPrimary) },
                            onClick = {
                                showOverflowMenu = false
                                retranscribeDialogVisible = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Upload custom font", color = CapTextPrimary) },
                            onClick = {
                                showOverflowMenu = false
                                onUploadFont()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Export SRT / ASS / Video", color = CapTextPrimary) },
                            onClick = {
                                showOverflowMenu = false
                                showExportSheet = true
                            }
                        )
                    }
                }
            }
        }
    }

    // ---- MODALS & DIALOGS ----

    if (showGlobalStyleSheet) {
        GlobalStyleSheet(
            project = project,
            fonts = fonts,
            onUpdateGlobalStyle = onUpdateGlobalStyle,
            onSelectPositionPreset = onSelectPositionPreset,
            onApplyAnimationAll = onApplyAnimationAll,
            onOpenColorPicker = { target, st ->
                val initialHex = when (target) {
                    ColorTarget.TEXT -> st.gradientStart ?: st.textColor
                    ColorTarget.OUTLINE -> st.outlineColor
                    ColorTarget.BOX -> st.boxColor ?: "#CC000000"
                }
                activeColorPicker = ActiveColorPickerState(
                    target = target,
                    isGlobal = true,
                    initialHex = initialHex,
                    gradientStart = if (target == ColorTarget.TEXT) st.gradientStart else null,
                    gradientEnd = if (target == ColorTarget.TEXT) st.gradientEnd else null,
                    gradientAngle = st.gradientAngle
                )
            },
            onUploadFont = onUploadFont,
            onDeleteFont = onDeleteFont,
            onDismiss = { showGlobalStyleSheet = false }
        )
    }

    activeColorPicker?.let { cp ->
        ColorPickerSheet(
            title = when (cp.target) {
                ColorTarget.TEXT -> "Text color"
                ColorTarget.OUTLINE -> "Outline color"
                ColorTarget.BOX -> "Background box color"
            },
            initialHex = cp.initialHex,
            allowGradient = cp.target == ColorTarget.TEXT,
            initialGradientStart = cp.gradientStart,
            initialGradientEnd = cp.gradientEnd,
            initialGradientAngle = cp.gradientAngle,
            swatches = swatches,
            onAddSwatch = onAddSwatch,
            onDeleteSwatch = onDeleteSwatch,
            onPickEyedropper = { callback ->
                eyedropperCallback = callback
                onPrepareEyedropper()
            },
            onApplySolid = { hex ->
                val updater: (Style) -> Style = { st ->
                    when (cp.target) {
                        ColorTarget.TEXT -> st.copy(
                            textColor = hex,
                            gradientStart = null,
                            gradientEnd = null
                        )
                        ColorTarget.OUTLINE -> st.copy(outlineColor = hex)
                        ColorTarget.BOX -> st.copy(boxColor = hex)
                    }
                }
                if (cp.isGlobal) onUpdateGlobalStyle(updater) else onApplyStyleToSelected(updater)
            },
            onApplyGradient = { c1, c2, angle ->
                val updater: (Style) -> Style = { st ->
                    st.copy(
                        gradientStart = c1,
                        gradientEnd = c2,
                        gradientAngle = angle
                    )
                }
                if (cp.isGlobal) onUpdateGlobalStyle(updater) else onApplyStyleToSelected(updater)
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
            onDismiss = {
                onResetExportState()
                showExportSheet = false
            }
        )
    }

    editingWordDialog?.let { word ->
        var text by remember(word.id) { mutableStateOf(word.text) }
        AlertDialog(
            onDismissRequest = { editingWordDialog = null },
            containerColor = CapSheet,
            title = { Text("Edit word", color = CapTextPrimary) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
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
                        onUpdateWordText(word.id, text)
                        editingWordDialog = null
                    }
                ) {
                    Text(
                        "Save",
                        color = if (text.isNotBlank()) CapSelectionYellow else CapTextDisabled,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { editingWordDialog = null }) {
                    Text("Cancel", color = CapTextSecondary)
                }
            }
        )
    }

    timingWordDialog?.let { word ->
        var startMs by remember(word.id) { mutableFloatStateOf(word.start.toFloat()) }
        var endMs by remember(word.id) { mutableFloatStateOf(word.end.toFloat()) }
        val maxDur = project.durationMs.coerceAtLeast(1000L).toFloat()
        AlertDialog(
            onDismissRequest = { timingWordDialog = null },
            containerColor = CapSheet,
            title = { Text("Adjust timing: \"${word.visibleText}\"", color = CapTextPrimary, fontSize = 16.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Start: ${formatTimestampDetailed(startMs.toLong())}",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 12.sp,
                        color = CapTextSecondary
                    )
                    Slider(
                        value = startMs.coerceIn(0f, maxDur),
                        onValueChange = {
                            val clampedStart = it.coerceIn(0f, (maxDur - 100f).coerceAtLeast(0f))
                            startMs = clampedStart
                            if (endMs < startMs + 100f) endMs = (startMs + 100f).coerceAtMost(maxDur)
                        },
                        valueRange = 0f..maxDur,
                        colors = SliderDefaults.colors(thumbColor = CapTextPrimary, activeTrackColor = CapSelectionYellow)
                    )
                    Text(
                        "End: ${formatTimestampDetailed(endMs.toLong())}",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 12.sp,
                        color = CapTextSecondary
                    )
                    Slider(
                        value = endMs.coerceIn(0f, maxDur),
                        onValueChange = {
                            val clampedEnd = it.coerceIn(100f.coerceAtMost(maxDur), maxDur)
                            endMs = clampedEnd
                            if (startMs > endMs - 100f) startMs = (endMs - 100f).coerceAtLeast(0f)
                        },
                        valueRange = 0f..maxDur,
                        colors = SliderDefaults.colors(thumbColor = CapTextPrimary, activeTrackColor = CapSelectionYellow)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onUpdateWordTiming(word.id, startMs.toLong(), endMs.toLong())
                    timingWordDialog = null
                }) {
                    Text("Apply", color = CapSelectionYellow, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { timingWordDialog = null }) {
                    Text("Cancel", color = CapTextSecondary)
                }
            }
        )
    }

    if (addWordDialogVisible) {
        var newWordText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { addWordDialogVisible = false },
            containerColor = CapSheet,
            title = { Text("Add caption word", color = CapTextPrimary) },
            text = {
                OutlinedTextField(
                    value = newWordText,
                    onValueChange = { newWordText = it },
                    placeholder = { Text("Type word or phrase", color = CapTextSecondary) },
                    singleLine = true,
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
                    enabled = newWordText.isNotBlank(),
                    onClick = {
                        onAddManualWord(newWordText)
                        addWordDialogVisible = false
                    }
                ) {
                    Text(
                        "Add",
                        color = if (newWordText.isNotBlank()) CapSelectionYellow else CapTextDisabled,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { addWordDialogVisible = false }) {
                    Text("Cancel", color = CapTextSecondary)
                }
            }
        )
    }

    if (retranscribeDialogVisible) {
        var opts by remember(project.id) {
            mutableStateOf(TranscriptionOptions(language = project.language))
        }
        AlertDialog(
            onDismissRequest = { retranscribeDialogVisible = false },
            containerColor = CapSheet,
            title = { Text("Re-transcribe audio", color = CapTextPrimary) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Language", color = CapTextSecondary, fontSize = 12.sp)
                    CaptionLanguage.entries.forEach { lang ->
                        val selected = opts.language == lang
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) CapActiveSegment else CapChip)
                                .border(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) CapSelectionYellow else CapDivider,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable { opts = opts.copy(language = lang) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(lang.displayName, color = CapTextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                Text(lang.subtitle, color = CapTextSecondary, fontSize = 11.sp)
                            }
                            if (selected) {
                                Icon(
                                    Icons.Rounded.Check,
                                    contentDescription = "Selected",
                                    tint = CapSelectionYellow,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    Text("Caption pacing", color = CapTextSecondary, fontSize = 12.sp)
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
                                    .background(if (selected) CapTextPrimary else CapChip)
                                    .clickable { opts = opts.copy(pacing = pacing) }
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    pacing.displayName,
                                    fontSize = 11.sp,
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
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = CapBackground,
                                checkedTrackColor = CapSelectionYellow
                            )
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
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    retranscribeDialogVisible = false
                    onReTranscribe(opts)
                }) {
                    Text("Generate", color = CapSelectionYellow, fontWeight = FontWeight.SemiBold)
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

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun SegmentChipRow(
    segment: Segment,
    isActiveSegment: Boolean,
    playbackMs: Long,
    selectedWordIds: Set<String>,
    onWordClick: (Word) -> Unit,
    onWordLongClick: (Word) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (isActiveSegment) CapActiveSegment else Color.Transparent)
            .padding(
                horizontal = if (isActiveSegment) 8.dp else 4.dp,
                vertical = if (isActiveSegment) 10.dp else 4.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left monospace timestamp column (exact match to screenshot 00:18)
        Text(
            text = formatTimestampMmSs(segment.start),
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 11.sp,
            color = CapTextTimestamp,
            modifier = Modifier
                .width(46.dp)
                .padding(end = 6.dp),
            textAlign = TextAlign.End
        )

        // Wrapping pill-shaped word chips
        FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            segment.words.forEach { word ->
                val isPlayingWord = isActiveSegment && playbackMs in word.start..word.end
                val isSelected = word.id in selectedWordIds
                val hlStyle = word.style
                val hasHighlight = hlStyle != null || !word.displayText.isNullOrBlank()

                val borderColor = when {
                    isSelected -> CapSelectionYellow
                    isPlayingWord -> Color.White.copy(alpha = 0.85f)
                    hlStyle != null -> parseHexColor(hlStyle.gradientStart ?: hlStyle.textColor, CapSelectionYellow).copy(alpha = 0.7f)
                    else -> Color.Transparent
                }
                val chipBg = when {
                    isPlayingWord -> Color(0xFF434B5A)
                    else -> CapChip
                }

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(chipBg)
                        .border(
                            width = if (isSelected || isPlayingWord || hlStyle != null) 1.5.dp else 0.dp,
                            color = borderColor,
                            shape = RoundedCornerShape(50)
                        )
                        .combinedClickable(
                            onClick = { onWordClick(word) },
                            onLongClick = { onWordLongClick(word) }
                        )
                        .padding(horizontal = 13.dp, vertical = 9.dp)
                        .testTag("word_chip_${word.id}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (hasHighlight && hlStyle != null) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .then(
                                    if (hlStyle.hasGradient) {
                                        Modifier.background(
                                            Brush.linearGradient(
                                                listOf(
                                                    parseHexColor(hlStyle.gradientStart, Color.White),
                                                    parseHexColor(hlStyle.gradientEnd, CapSelectionYellow)
                                                )
                                            )
                                        )
                                    } else {
                                        Modifier.background(parseHexColor(hlStyle.textColor, CapSelectionYellow))
                                    }
                                )
                        )
                    }
                    Text(
                        text = word.visibleText,
                        fontSize = 15.sp,
                        fontWeight = if (isPlayingWord) FontWeight.SemiBold else FontWeight.Medium,
                        color = CapTextPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun ModePillTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(50))
            .background(if (selected) CapPillActiveBg else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) CapPillActiveText else CapTextSecondary
        )
    }
}

@Composable
private fun CompactBarAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color = CapTextPrimary,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .height(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(16.dp))
        Text(label, fontSize = 11.sp, color = tint, fontWeight = FontWeight.Medium)
    }
}
