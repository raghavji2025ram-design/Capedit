package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.data.model.Segment
import com.example.data.model.formatTimestampDetailed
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
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Interactive center-playhead multi-track caption timeline:
 * - Real video frame filmstrip rendered inside the timeline video track
 * - Clean timeline by default; tapping a caption block reveals Cut / Delete / Close controls
 * - Tapping empty timeline space or Close hides controls back to the clean timeline
 * - Press & hold any caption block, then drag left/right to move it smoothly
 * - Drag left/right yellow edges on the selected cue to trim timing precisely
 */
@Composable
fun CaptionTimeline(
    videoPath: String,
    segments: List<Segment>,
    durationMs: Long,
    playbackMs: Long,
    isPlaying: Boolean,
    selectedSegmentId: String?,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSelectSegment: (Segment) -> Unit,
    onTrimSegmentStart: (segmentId: String) -> Unit,
    onUpdateSegmentTiming: (segmentId: String, newStartMs: Long, newEndMs: Long) -> Unit,
    onMoveSegmentStart: (segmentId: String) -> Unit = onTrimSegmentStart,
    onMoveSegment: (segmentId: String, newStartMs: Long) -> Unit = { _, _ -> },
    onCutSegment: (segmentId: String, cutMs: Long) -> Unit = { _, _ -> },
    onDeleteSegment: (segmentId: String) -> Unit = {},
    onClearSelection: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val safeDurationMs = durationMs.coerceAtLeast(
        segments.maxOfOrNull { it.end } ?: 10_000L
    ).coerceAtLeast(1000L)

    var zoomMultiplier by remember { mutableFloatStateOf(1.25f) } // 0.65f..4.0f
    val pxPerSecDp = 64f * zoomMultiplier

    var draggingSegmentId by remember { mutableStateOf<String?>(null) }
    var draggingRangeLabel by remember { mutableStateOf("") }

    // Contextual action bar appears ONLY after user explicitly taps a caption block
    var activeActionSegmentId by remember { mutableStateOf<String?>(null) }
    val activeActionSegment = segments.firstOrNull { it.id == activeActionSegmentId }
    val showContextualActions = activeActionSegment != null

    // Extract video filmstrip frames asynchronously once per video/duration
    var filmstripFrames by remember(videoPath) { mutableStateOf<List<Bitmap>>(emptyList()) }
    LaunchedEffect(videoPath, safeDurationMs) {
        if (videoPath.isNotBlank()) {
            val targetCount = (safeDurationMs / 1500L).toInt().coerceIn(8, 18)
            filmstripFrames = AudioExtractor.loadVideoFilmstrip(
                videoPath = videoPath,
                durationMs = safeDurationMs,
                frameCount = targetCount,
                thumbWidth = 84,
                thumbHeight = 120
            )
        }
    }

    val haptics = LocalHapticFeedback.current
    val latestPlaybackMs by rememberUpdatedState(playbackMs)
    val latestDurationMs by rememberUpdatedState(safeDurationMs)
    val latestOnSeek by rememberUpdatedState(onSeekTo)
    val latestOnSelect by rememberUpdatedState(onSelectSegment)
    val latestOnTrimStart by rememberUpdatedState(onTrimSegmentStart)
    val latestOnUpdateTiming by rememberUpdatedState(onUpdateSegmentTiming)
    val latestOnMoveStart by rememberUpdatedState(onMoveSegmentStart)
    val latestOnMove by rememberUpdatedState(onMoveSegment)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(CapSheet)
    ) {
        // ---- Transport & Timecode Bar ----
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Left: Skip Prev / Play / Skip Next
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        val prev = segments.lastOrNull { it.start < playbackMs - 300L }
                        if (prev != null) {
                            onSelectSegment(prev)
                            onSeekTo(prev.start)
                        } else {
                            onSeekTo(0L)
                        }
                    }
                ) {
                    Icon(
                        Icons.Rounded.SkipPrevious,
                        contentDescription = "Previous caption",
                        tint = CapTextSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(CapSelectionYellow)
                        .clickable(onClick = onTogglePlayPause)
                        .testTag("play_pause_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = CapBackground,
                        modifier = Modifier.size(22.dp)
                    )
                }

                IconButton(
                    onClick = {
                        val next = segments.firstOrNull { it.start > playbackMs + 150L }
                        if (next != null) {
                            onSelectSegment(next)
                            onSeekTo(next.start)
                        }
                    }
                ) {
                    Icon(
                        Icons.Rounded.SkipNext,
                        contentDescription = "Next caption",
                        tint = CapTextSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            // Center: Crisp monospace live timecode or moving cue range badge
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (draggingSegmentId != null) CapSelectionYellow.copy(alpha = 0.16f) else CapBackground)
                    .border(
                        1.dp,
                        if (draggingSegmentId != null) CapSelectionYellow else CapDivider,
                        RoundedCornerShape(8.dp)
                    )
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                if (draggingSegmentId != null && draggingRangeLabel.isNotEmpty()) {
                    Text(
                        text = draggingRangeLabel,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = CapSelectionYellow
                    )
                } else {
                    Text(
                        text = formatTimestampDetailed(playbackMs),
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = CapSelectionYellow
                    )
                    Text(
                        text = " / ${formatTimestampMmSs(safeDurationMs)}",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        color = CapTextTimestamp
                    )
                }
            }

            // Right: Timeline Zoom Controls
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { zoomMultiplier = (zoomMultiplier - 0.35f).coerceAtLeast(0.65f) }
                ) {
                    Icon(
                        Icons.Rounded.Remove,
                        contentDescription = "Zoom out timeline",
                        tint = CapTextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = { zoomMultiplier = (zoomMultiplier + 0.35f).coerceAtMost(4.0f) }
                ) {
                    Icon(
                        Icons.Rounded.Add,
                        contentDescription = "Zoom in timeline",
                        tint = CapTextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // ---- Contextual Action Bar (Hidden by default; shown ONLY when a cue block is clicked) ----
        AnimatedVisibility(
            visible = showContextualActions,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            activeActionSegment?.let { cue ->
                val canCut = (cue.end - cue.start) >= 300L
                val isPlayheadInside = playbackMs in (cue.start + 150L)..(cue.end - 150L)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .background(Color(0xFF0E1D17))
                        .border(0.5.dp, CapDivider)
                        .padding(horizontal = 10.dp)
                        .testTag("timeline_cue_action_bar"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = cue.words.joinToString(" ") { it.visibleText },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = CapTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (canCut) CapSelectionYellow else CapChip)
                                .clickable(enabled = canCut) {
                                    onCutSegment(cue.id, playbackMs)
                                    activeActionSegmentId = null
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                                .testTag("timeline_cut_button"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCut,
                                contentDescription = "Cut caption at playhead",
                                tint = if (canCut) CapBackground else CapTextTimestamp,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (isPlayheadInside) "Cut" else "Split",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (canCut) CapBackground else CapTextTimestamp
                            )
                        }

                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(CapDanger.copy(alpha = 0.16f))
                                .border(1.dp, CapDanger.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                                .clickable {
                                    onDeleteSegment(cue.id)
                                    activeActionSegmentId = null
                                }
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                                .testTag("timeline_delete_button"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete caption",
                                tint = CapDanger,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Delete",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = CapDanger
                            )
                        }

                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(CapChip)
                                .clickable {
                                    activeActionSegmentId = null
                                    onClearSelection()
                                }
                                .testTag("timeline_close_actions_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Hide caption actions",
                                tint = CapTextSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }

        // ---- Interactive Scrubbable Time Ruler, Video Filmstrip & Caption Track ----
        val density = LocalDensity.current
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(126.dp)
                .background(CapBackground)
                .border(0.5.dp, CapDivider)
                .pointerInput(Unit) {
                    detectTapGestures {
                        if (activeActionSegmentId != null) {
                            activeActionSegmentId = null
                            onClearSelection()
                        }
                    }
                }
                .pointerInput(pxPerSecDp) {
                    val pxPerMs = with(density) { pxPerSecDp.dp.toPx() } / 1000f
                    detectHorizontalDragGestures { change, dragAmount ->
                        if (draggingSegmentId == null) {
                            change.consume()
                            val deltaMs = (-dragAmount / pxPerMs.coerceAtLeast(0.001f)).toLong()
                            val target = (latestPlaybackMs + deltaMs).coerceIn(0L, latestDurationMs)
                            latestOnSeek(target)
                        }
                    }
                }
                .testTag("caption_timeline_track")
        ) {
            val viewWidthPx = with(density) { maxWidth.toPx() }
            val centerPx = viewWidthPx / 2f
            val pxPerMs = with(density) { pxPerSecDp.dp.toPx() } / 1000f

            val visibleStartMs = (playbackMs - (centerPx / pxPerMs)).toLong()
            val visibleEndMs = (playbackMs + (centerPx / pxPerMs)).toLong()

            // Background ruler ticks
            Canvas(modifier = Modifier.fillMaxSize()) {
                val rulerHeight = 20.dp.toPx()
                drawRect(
                    color = CapSurfaceElevated,
                    topLeft = Offset.Zero,
                    size = androidx.compose.ui.geometry.Size(size.width, rulerHeight)
                )

                val tickStepMs = when {
                    zoomMultiplier >= 2.2f -> 500L
                    zoomMultiplier >= 1.1f -> 1000L
                    else -> 2000L
                }
                val startTickSec = floor(visibleStartMs.coerceAtLeast(0L) / tickStepMs.toDouble()).toLong() * tickStepMs
                val endTickSec = ceil(visibleEndMs.coerceAtMost(safeDurationMs) / tickStepMs.toDouble()).toLong() * tickStepMs

                var t = startTickSec
                while (t <= endTickSec) {
                    val x = centerPx + (t - playbackMs) * pxPerMs
                    if (x in -2f..(size.width + 2f)) {
                        drawLine(
                            color = CapHandle,
                            start = Offset(x, rulerHeight - 8.dp.toPx()),
                            end = Offset(x, rulerHeight),
                            strokeWidth = 1.5f
                        )
                        drawLine(
                            color = CapDivider.copy(alpha = 0.45f),
                            start = Offset(x, rulerHeight),
                            end = Offset(x, size.height),
                            strokeWidth = 1f
                        )
                    }
                    val midT = t + tickStepMs / 2
                    if (midT <= safeDurationMs) {
                        val mx = centerPx + (midT - playbackMs) * pxPerMs
                        if (mx in -2f..(size.width + 2f)) {
                            drawLine(
                                color = CapDivider,
                                start = Offset(mx, rulerHeight - 4.dp.toPx()),
                                end = Offset(mx, rulerHeight),
                                strokeWidth = 1f
                            )
                        }
                    }
                    t += tickStepMs
                }
            }

            // Ruler timecode labels
            val labelStepMs = when {
                zoomMultiplier >= 2.2f -> 1000L
                zoomMultiplier >= 1.0f -> 2000L
                else -> 4000L
            }
            val firstLabel = (visibleStartMs.coerceAtLeast(0L) / labelStepMs) * labelStepMs
            var lt = firstLabel
            while (lt <= visibleEndMs.coerceAtMost(safeDurationMs)) {
                val xPx = centerPx + (lt - playbackMs) * pxPerMs
                if (xPx in -24f..(viewWidthPx + 24f)) {
                    Text(
                        text = formatTimestampMmSs(lt),
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 9.sp,
                        color = CapTextTimestamp,
                        modifier = Modifier.offset {
                            IntOffset((xPx - 16f).roundToInt(), with(density) { 2.dp.roundToPx() })
                        }
                    )
                }
                lt += labelStepMs
            }

            // ---- Video Filmstrip Track (real extracted video thumbnails across 0..durationMs) ----
            val filmTopDp = 24.dp
            val filmHeightDp = 38.dp
            val filmStartPx = centerPx + (0L - playbackMs) * pxPerMs
            val filmWidthPx = (safeDurationMs * pxPerMs).coerceAtLeast(with(density) { 40.dp.toPx() })
            val filmWidthDp = with(density) { filmWidthPx.toDp() }
            val thumbSlotWidthDp = 32.dp
            val thumbSlotWidthPx = with(density) { thumbSlotWidthDp.toPx() }.coerceAtLeast(1f)
            val totalSlots = ceil(filmWidthPx / thumbSlotWidthPx).toInt().coerceAtLeast(1)

            Box(
                modifier = Modifier
                    .offset { IntOffset(filmStartPx.roundToInt(), with(density) { filmTopDp.roundToPx() }) }
                    .width(filmWidthDp)
                    .height(filmHeightDp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF13261E))
                    .border(1.dp, CapDivider.copy(alpha = 0.85f), RoundedCornerShape(6.dp))
                    .testTag("timeline_video_filmstrip")
            ) {
                if (filmstripFrames.isNotEmpty()) {
                    for (slotIdx in 0 until totalSlots) {
                        val slotX = slotIdx * thumbSlotWidthPx
                        if (filmStartPx + slotX + thumbSlotWidthPx < -16f || filmStartPx + slotX > viewWidthPx + 16f) continue
                        val frac = (slotIdx.toFloat() / totalSlots.coerceAtLeast(1)).coerceIn(0f, 0.999f)
                        val frameIdx = (frac * filmstripFrames.size).toInt().coerceIn(0, filmstripFrames.lastIndex)
                        Image(
                            bitmap = filmstripFrames[frameIdx].asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .offset { IntOffset(slotX.roundToInt(), 0) }
                                .width(thumbSlotWidthDp + 0.5.dp)
                                .fillMaxHeight()
                        )
                    }
                } else {
                    Text(
                        text = "VIDEO",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = CapTextTimestamp,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 8.dp)
                    )
                }
            }

            // ---- Caption Segment Blocks Layer ----
            val trackTopPx = with(density) { 68.dp.roundToPx() }
            val trackHeightDp = 42.dp

            segments.forEach { seg ->
                if (seg.end < visibleStartMs - 1000L || seg.start > visibleEndMs + 1000L) return@forEach

                val xStartPx = centerPx + (seg.start - playbackMs) * pxPerMs
                val widthPx = ((seg.end - seg.start).coerceAtLeast(150L) * pxPerMs).coerceAtLeast(with(density) { 42.dp.toPx() })
                val isCurrent = playbackMs in seg.start..seg.end
                val isActionSelected = seg.id == activeActionSegmentId
                val isSelected = isActionSelected || (activeActionSegmentId == null && seg.id == selectedSegmentId)
                val isMoving = seg.id == draggingSegmentId
                val widthDp = with(density) { widthPx.toDp() }
                val blockText = seg.words.joinToString(" ") { it.visibleText }

                var dragStartBase by remember(seg.id) { mutableLongStateOf(seg.start) }
                var dragEndBase by remember(seg.id) { mutableLongStateOf(seg.end) }
                val latestSeg by rememberUpdatedState(seg)

                Box(
                    modifier = Modifier
                        .zIndex(if (isMoving) 10f else if (isActionSelected) 5f else if (isSelected) 3f else 1f)
                        .offset {
                            IntOffset(
                                xStartPx.roundToInt(),
                                trackTopPx + if (isMoving) with(density) { (-4).dp.roundToPx() } else 0
                            )
                        }
                        .width(widthDp)
                        .height(trackHeightDp)
                        .then(
                            if (isMoving) Modifier.shadow(8.dp, RoundedCornerShape(9.dp))
                            else Modifier
                        )
                        .clip(RoundedCornerShape(9.dp))
                        .background(
                            when {
                                isMoving -> Color(0xFF163D2B)
                                isActionSelected -> CapActiveSegment
                                isCurrent -> Color(0xFF18382B)
                                else -> CapChip
                            }
                        )
                        .border(
                            width = if (isMoving || isActionSelected) 2.dp else if (isSelected) 1.5.dp else 1.dp,
                            color = when {
                                isMoving || isActionSelected -> CapSelectionYellow
                                isCurrent -> CapAccentCyan
                                else -> CapDivider
                            },
                            shape = RoundedCornerShape(9.dp)
                        )
                        .clickable {
                            activeActionSegmentId = seg.id
                            onSelectSegment(seg)
                            if (playbackMs !in seg.start..seg.end) {
                                onSeekTo(seg.start)
                            }
                        }
                        .pointerInput(seg.id, pxPerMs) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    dragStartBase = latestSeg.start
                                    dragEndBase = latestSeg.end
                                    draggingSegmentId = latestSeg.id
                                    activeActionSegmentId = latestSeg.id
                                    draggingRangeLabel = "${formatTimestampDetailed(dragStartBase)} → ${formatTimestampDetailed(dragEndBase)}"
                                    latestOnSelect(latestSeg)
                                    latestOnMoveStart(latestSeg.id)
                                },
                                onDragEnd = {
                                    draggingSegmentId = null
                                    draggingRangeLabel = ""
                                },
                                onDragCancel = {
                                    draggingSegmentId = null
                                    draggingRangeLabel = ""
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val duration = (dragEndBase - dragStartBase).coerceAtLeast(200L)
                                    val deltaMs = (dragAmount.x / pxPerMs.coerceAtLeast(0.001f)).toLong()
                                    val nextStart = (dragStartBase + deltaMs)
                                        .coerceIn(0L, (latestDurationMs - duration).coerceAtLeast(0L))
                                    dragStartBase = nextStart
                                    dragEndBase = nextStart + duration
                                    draggingRangeLabel = "${formatTimestampDetailed(dragStartBase)} → ${formatTimestampDetailed(dragEndBase)}"
                                    latestOnMove(latestSeg.id, nextStart)
                                }
                            )
                        }
                ) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(horizontal = if (isActionSelected) 12.dp else 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (isActionSelected || isMoving) {
                            Icon(
                                imageVector = Icons.Rounded.DragIndicator,
                                contentDescription = "Hold and drag to move",
                                tint = CapSelectionYellow.copy(alpha = 0.85f),
                                modifier = Modifier.size(13.dp)
                            )
                        }
                        Text(
                            text = blockText,
                            fontSize = 11.sp,
                            fontWeight = if (isActionSelected || isCurrent || isMoving) FontWeight.SemiBold else FontWeight.Normal,
                            color = CapTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Left & Right Trim Handles (only shown when user tapped this caption block)
                    if (isActionSelected && !isMoving) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .width(20.dp)
                                .fillMaxHeight()
                                .pointerInput(seg.id, pxPerMs) {
                                    detectDragGestures(
                                        onDragStart = {
                                            dragStartBase = latestSeg.start
                                            dragEndBase = latestSeg.end
                                            latestOnTrimStart(latestSeg.id)
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            val deltaMs = (dragAmount.x / pxPerMs.coerceAtLeast(0.001f)).toLong()
                                            dragStartBase = (dragStartBase + deltaMs)
                                                .coerceIn(0L, (dragEndBase - 200L).coerceAtLeast(0L))
                                            latestOnUpdateTiming(latestSeg.id, dragStartBase, dragEndBase)
                                        }
                                    )
                                }
                        ) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .width(9.dp)
                                    .fillMaxHeight()
                                    .background(CapSelectionYellow)
                            )
                        }

                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .width(20.dp)
                                .fillMaxHeight()
                                .pointerInput(seg.id, pxPerMs) {
                                    detectDragGestures(
                                        onDragStart = {
                                            dragStartBase = latestSeg.start
                                            dragEndBase = latestSeg.end
                                            latestOnTrimStart(latestSeg.id)
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            val deltaMs = (dragAmount.x / pxPerMs.coerceAtLeast(0.001f)).toLong()
                                            dragEndBase = (dragEndBase + deltaMs)
                                                .coerceIn(dragStartBase + 200L, latestDurationMs)
                                            latestOnUpdateTiming(latestSeg.id, dragStartBase, dragEndBase)
                                        }
                                    )
                                }
                        ) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .width(9.dp)
                                    .fillMaxHeight()
                                    .background(CapSelectionYellow)
                            )
                        }
                    }
                }
            }

            // Center Fixed Playhead Needle (Amber)
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val headPath = Path().apply {
                    moveTo(cx - 6.dp.toPx(), 0f)
                    lineTo(cx + 6.dp.toPx(), 0f)
                    lineTo(cx, 8.dp.toPx())
                    close()
                }
                drawPath(headPath, color = CapSelectionYellow)
                drawLine(
                    color = CapSelectionYellow,
                    start = Offset(cx, 6.dp.toPx()),
                    end = Offset(cx, size.height),
                    strokeWidth = 2.dp.toPx()
                )
            }
        }
    }
}
