package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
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
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Schedule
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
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
import java.util.Locale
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
    onCutSegment: (segmentId: String, cutMs: Long) -> String? = { _, _ -> null },
    onDeleteSegment: (segmentId: String) -> Unit = {},
    onEditSegment: (Segment) -> Unit = {},
    onAdjustSegmentTiming: (Segment) -> Unit = {},
    onBeginAnimCompleteEdit: () -> Unit = {},
    onUpdateSegmentAnimComplete: (segmentId: String, fraction: Float?) -> Unit = { _, _ -> },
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

    // Inline word-animation completion slider (opened by double-tapping a caption bar)
    var animSliderSegmentId by remember { mutableStateOf<String?>(null) }

    // Contextual action bar appears ONLY after user explicitly taps a caption block
    var activeActionSegmentId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(segments) {
        if (activeActionSegmentId != null && segments.none { it.id == activeActionSegmentId }) {
            activeActionSegmentId = null
        }
        if (animSliderSegmentId != null && segments.none { it.id == animSliderSegmentId }) {
            animSliderSegmentId = null
        }
    }
    val activeActionSegment = segments.firstOrNull { it.id == activeActionSegmentId }
    val showContextualActions = activeActionSegment != null

    // Extract video filmstrip frames asynchronously once per video/duration
    var filmstripFrames by remember(videoPath) { mutableStateOf<List<Bitmap>>(emptyList()) }
    LaunchedEffect(videoPath, safeDurationMs) {
        if (videoPath.isNotBlank()) {
            val targetCount = (safeDurationMs / 1500L).toInt().coerceIn(8, 24)
            filmstripFrames = AudioExtractor.loadVideoFilmstrip(
                videoPath = videoPath,
                durationMs = safeDurationMs,
                frameCount = targetCount,
                thumbWidth = 84,
                thumbHeight = 120
            )
        }
    }
    val filmstripBitmaps = remember(filmstripFrames) {
        filmstripFrames.map { it.asImageBitmap() }
    }

    val haptics = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val flingAnim = remember { Animatable(0f) }
    val decaySpec = remember { exponentialDecay<Float>(frictionMultiplier = 0.42f, absVelocityThreshold = 4f) }
    val latestPlaybackMs by rememberUpdatedState(playbackMs)
    val latestDurationMs by rememberUpdatedState(safeDurationMs)
    val latestOnSeek by rememberUpdatedState(onSeekTo)
    val latestOnSelect by rememberUpdatedState(onSelectSegment)
    val latestOnTrimStart by rememberUpdatedState(onTrimSegmentStart)
    val latestOnUpdateTiming by rememberUpdatedState(onUpdateSegmentTiming)
    val latestOnMoveStart by rememberUpdatedState(onMoveSegmentStart)
    val latestOnMove by rememberUpdatedState(onMoveSegment)
    val latestOnBeginAnimEdit by rememberUpdatedState(onBeginAnimCompleteEdit)
    val latestOnUpdateAnimComplete by rememberUpdatedState(onUpdateSegmentAnimComplete)
    val latestOnClearSelection by rememberUpdatedState(onClearSelection)

    LaunchedEffect(isPlaying) {
        if (isPlaying) {
            flingAnim.stop()
        }
    }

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
                        coroutineScope.launch { flingAnim.stop() }
                        val currentCue = segments.firstOrNull { playbackMs in (it.start + 350L)..it.end }
                        if (currentCue != null) {
                            onClearSelection()
                            onSeekTo(currentCue.start)
                        } else {
                            val prev = segments.lastOrNull { it.start < playbackMs - 300L }
                            if (prev != null) {
                                onClearSelection()
                                onSeekTo(prev.start)
                            } else {
                                onClearSelection()
                                onSeekTo(0L)
                            }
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
                        .clickable {
                            coroutineScope.launch { flingAnim.stop() }
                            onTogglePlayPause()
                        }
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
                        coroutineScope.launch { flingAnim.stop() }
                        val next = segments.firstOrNull { it.start > playbackMs + 150L }
                        if (next != null) {
                            onClearSelection()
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
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(CapChip)
                                .border(1.dp, CapAccentCyan.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                                .clickable { onEditSegment(cue) }
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                                .testTag("timeline_edit_button"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = "Edit caption text",
                                tint = CapAccentCyan,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "Edit",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = CapAccentCyan
                            )
                        }

                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(CapChip)
                                .border(1.dp, CapDivider, RoundedCornerShape(8.dp))
                                .clickable { onAdjustSegmentTiming(cue) }
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                                .testTag("timeline_timing_button"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Schedule,
                                contentDescription = "Adjust clip timing",
                                tint = CapTextPrimary,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "Time",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = CapTextPrimary
                            )
                        }

                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (canCut) CapSelectionYellow else CapChip)
                                .clickable(enabled = canCut) {
                                    val newId = onCutSegment(cue.id, playbackMs)
                                    activeActionSegmentId = newId ?: cue.id
                                }
                                .padding(horizontal = 9.dp, vertical = 5.dp)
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
                                .padding(horizontal = 7.dp, vertical = 5.dp)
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
                        }

                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(CapChip)
                                .clickable {
                                    activeActionSegmentId = null
                                    animSliderSegmentId = null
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
                    // Stop any active momentum glide immediately on finger touch
                    while (true) {
                        awaitPointerEventScope {
                            awaitFirstDown(requireUnconsumed = false)
                            if (flingAnim.isRunning) {
                                coroutineScope.launch { flingAnim.stop() }
                            }
                        }
                    }
                }
                .pointerInput(pxPerSecDp) {
                    val pxPerMs = with(density) { pxPerSecDp.dp.toPx() } / 1000f
                    detectTapGestures { offset ->
                        coroutineScope.launch { flingAnim.stop() }
                        if (animSliderSegmentId != null || activeActionSegmentId != null) {
                            animSliderSegmentId = null
                            activeActionSegmentId = null
                            latestOnClearSelection()
                        } else {
                            val center = size.width / 2f
                            val deltaMs = ((offset.x - center) / pxPerMs.coerceAtLeast(0.001f)).toLong()
                            val target = (latestPlaybackMs + deltaMs).coerceIn(0L, latestDurationMs)
                            latestOnSeek(target)
                        }
                    }
                }
                .pointerInput(pxPerSecDp) {
                    val pxPerMs = with(density) { pxPerSecDp.dp.toPx() } / 1000f
                    var scrubBaseMs = 0f
                    var velocityTracker = VelocityTracker()
                    detectHorizontalDragGestures(
                        onDragStart = {
                            coroutineScope.launch { flingAnim.stop() }
                            scrubBaseMs = latestPlaybackMs.toFloat()
                            velocityTracker = VelocityTracker()
                        },
                        onDragEnd = {
                            if (draggingSegmentId == null) {
                                val velPxPerSec = velocityTracker.calculateVelocity().x
                                val velMsPerSec = (-velPxPerSec / pxPerMs.coerceAtLeast(0.001f))
                                if (kotlin.math.abs(velMsPerSec) > 120f) {
                                    val maxMs = latestDurationMs.toFloat()
                                    val startVal = scrubBaseMs.coerceIn(0f, maxMs)
                                    coroutineScope.launch {
                                        flingAnim.snapTo(startVal)
                                        flingAnim.updateBounds(lowerBound = 0f, upperBound = maxMs)
                                        flingAnim.animateDecay(
                                            initialVelocity = velMsPerSec * 1.15f,
                                            animationSpec = decaySpec
                                        ) {
                                            latestOnSeek(value.toLong().coerceIn(0L, latestDurationMs))
                                        }
                                    }
                                }
                            }
                        },
                        onDragCancel = {
                            coroutineScope.launch { flingAnim.stop() }
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            if (draggingSegmentId == null) {
                                change.consume()
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                scrubBaseMs = (scrubBaseMs - dragAmount / pxPerMs.coerceAtLeast(0.001f))
                                    .coerceIn(0f, latestDurationMs.toFloat())
                                latestOnSeek(scrubBaseMs.toLong())
                            }
                        }
                    )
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

            // ---- Video Filmstrip Track (Viewport-clipped Canvas — never cuts off mid-timeline!) ----
            val filmTopPx = with(density) { 24.dp.toPx() }
            val filmHeightPx = with(density) { 38.dp.toPx() }
            val cornerPx = with(density) { 6.dp.toPx() }
            val thumbSlotWidthPx = with(density) { 32.dp.toPx() }.coerceAtLeast(1f)
            val filmStartPx = centerPx + (0L - playbackMs) * pxPerMs
            val filmTotalWidthPx = (safeDurationMs * pxPerMs).coerceAtLeast(with(density) { 40.dp.toPx() })
            val filmEndPx = filmStartPx + filmTotalWidthPx

            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("timeline_video_filmstrip")
            ) {
                val drawLeft = filmStartPx.coerceAtLeast(0f)
                val drawRight = filmEndPx.coerceAtMost(size.width)
                if (drawRight > drawLeft) {
                    val clipLeft = filmStartPx.coerceAtLeast(-cornerPx * 2f)
                    val clipRight = filmEndPx.coerceAtMost(size.width + cornerPx * 2f)
                    val trackPath = Path().apply {
                        addRoundRect(
                            RoundRect(
                                left = clipLeft,
                                top = filmTopPx,
                                right = clipRight,
                                bottom = filmTopPx + filmHeightPx,
                                cornerRadius = CornerRadius(cornerPx, cornerPx)
                            )
                        )
                    }
                    clipPath(trackPath) {
                        drawRect(
                            color = Color(0xFF13261E),
                            topLeft = Offset(drawLeft, filmTopPx),
                            size = Size(drawRight - drawLeft, filmHeightPx)
                        )
                        if (filmstripBitmaps.isNotEmpty()) {
                            val totalSlots = ceil(filmTotalWidthPx / thumbSlotWidthPx).toInt().coerceAtLeast(1)
                            val firstSlot = floor(((drawLeft - filmStartPx) / thumbSlotWidthPx).toDouble()).toInt().coerceIn(0, totalSlots - 1)
                            val lastSlot = ceil(((drawRight - filmStartPx) / thumbSlotWidthPx).toDouble()).toInt().coerceIn(firstSlot, totalSlots - 1)
                            val dstH = ceil(filmHeightPx.toDouble()).toInt().coerceAtLeast(1)
                            val dstW = ceil((thumbSlotWidthPx + 1f).toDouble()).toInt().coerceAtLeast(1)
                            val dstY = filmTopPx.roundToInt()

                            for (slotIdx in firstSlot..lastSlot) {
                                val slotX = filmStartPx + slotIdx * thumbSlotWidthPx
                                val frac = (slotIdx.toFloat() / totalSlots.coerceAtLeast(1)).coerceIn(0f, 0.999f)
                                val frameIdx = (frac * filmstripBitmaps.size).toInt().coerceIn(0, filmstripBitmaps.lastIndex)
                                drawImage(
                                    image = filmstripBitmaps[frameIdx],
                                    dstOffset = IntOffset(slotX.roundToInt(), dstY),
                                    dstSize = IntSize(dstW, dstH)
                                )
                            }
                        }
                    }
                    drawPath(
                        path = trackPath,
                        color = CapDivider.copy(alpha = 0.85f),
                        style = Stroke(width = 1.dp.toPx())
                    )
                }
            }
            if (filmstripBitmaps.isEmpty() && filmEndPx > 0f && filmStartPx < viewWidthPx) {
                Text(
                    text = "VIDEO",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = CapTextTimestamp,
                    modifier = Modifier.offset {
                        IntOffset(
                            (filmStartPx.coerceAtLeast(0f) + with(density) { 8.dp.toPx() }).roundToInt(),
                            with(density) { 36.dp.roundToPx() }
                        )
                    }
                )
            }

            // ---- Caption Segment Blocks Layer ----
            val trackTopPx = with(density) { 68.dp.roundToPx() }
            val trackHeightDp = 42.dp

            segments.forEach { seg ->
                if (seg.end < visibleStartMs - 1000L || seg.start > visibleEndMs + 1000L) return@forEach

                val rawStartPx = centerPx + (seg.start - playbackMs) * pxPerMs
                val rawWidthPx = ((seg.end - seg.start).coerceAtLeast(150L) * pxPerMs).coerceAtLeast(with(density) { 42.dp.toPx() })
                val rawEndPx = rawStartPx + rawWidthPx
                if (rawEndPx < -24f || rawStartPx > viewWidthPx + 24f) return@forEach

                // Clamp drawn width to viewport so zoomed-in caption blocks are never truncated by Compose maxWidth
                val padPx = with(density) { 24.dp.toPx() }
                val clampedLeftPx = rawStartPx.coerceAtLeast(-padPx)
                val clampedRightPx = rawEndPx.coerceAtMost(viewWidthPx + padPx)
                val drawnWidthPx = (clampedRightPx - clampedLeftPx).coerceAtLeast(with(density) { 42.dp.toPx() })
                val showLeftEdgeHandle = rawStartPx >= -padPx
                val showRightEdgeHandle = rawEndPx <= viewWidthPx + padPx

                val isCurrent = playbackMs in seg.start..seg.end
                val isActionSelected = seg.id == activeActionSegmentId
                val isSelected = isActionSelected || (activeActionSegmentId == null && seg.id == selectedSegmentId)
                val isMoving = seg.id == draggingSegmentId
                val isAnimSliderOpen = seg.id == animSliderSegmentId
                val currentAnimFrac = (seg.animationCompleteFraction ?: 1.0f).coerceIn(0.05f, 1.0f)
                val segDurSec = ((seg.end - seg.start).coerceAtLeast(1L) * currentAnimFrac) / 1000f
                val widthDp = with(density) { drawnWidthPx.toDp() }
                val blockText = seg.words.joinToString(" ") { it.visibleText }

                var dragStartBase by remember(seg.id) { mutableLongStateOf(seg.start) }
                var dragEndBase by remember(seg.id) { mutableLongStateOf(seg.end) }
                var dragAccumF by remember(seg.id) { mutableFloatStateOf(0f) }
                val latestSeg by rememberUpdatedState(seg)
                val latestRawStartPx by rememberUpdatedState(rawStartPx)
                val latestRawWidthPx by rememberUpdatedState(rawWidthPx)
                val latestClampedLeftPx by rememberUpdatedState(clampedLeftPx)

                Box(
                    modifier = Modifier
                        .zIndex(if (isAnimSliderOpen) 12f else if (isMoving) 10f else if (isActionSelected) 5f else if (isSelected) 3f else 1f)
                        .offset {
                            IntOffset(
                                clampedLeftPx.roundToInt(),
                                trackTopPx + if (isMoving) with(density) { (-4).dp.roundToPx() } else 0
                            )
                        }
                        .width(widthDp)
                        .height(trackHeightDp)
                        .then(
                            if (isMoving || isAnimSliderOpen) Modifier.shadow(8.dp, RoundedCornerShape(9.dp))
                            else Modifier
                        )
                        .clip(RoundedCornerShape(9.dp))
                        .background(
                            when {
                                isAnimSliderOpen -> Color(0xFF0A1D14)
                                isMoving -> Color(0xFF163D2B)
                                isActionSelected -> CapActiveSegment
                                isCurrent -> Color(0xFF18382B)
                                else -> CapChip
                            }
                        )
                        .border(
                            width = if (isAnimSliderOpen || isMoving || isActionSelected) 2.dp else if (isSelected) 1.5.dp else 1.dp,
                            color = when {
                                isAnimSliderOpen -> CapAccentCyan
                                isMoving || isActionSelected -> CapSelectionYellow
                                isCurrent -> CapAccentCyan
                                else -> CapDivider
                            },
                            shape = RoundedCornerShape(9.dp)
                        )
                        .pointerInput(seg.id, pxPerMs, isAnimSliderOpen) {
                            if (!isAnimSliderOpen) {
                                detectTapGestures(
                                    onTap = {
                                        coroutineScope.launch { flingAnim.stop() }
                                        activeActionSegmentId = latestSeg.id
                                        animSliderSegmentId = null
                                        latestOnClearSelection()
                                        if (latestPlaybackMs !in latestSeg.start..latestSeg.end) {
                                            latestOnSeek(latestSeg.start)
                                        }
                                    },
                                    onDoubleTap = {
                                        coroutineScope.launch { flingAnim.stop() }
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        animSliderSegmentId = latestSeg.id
                                        activeActionSegmentId = latestSeg.id
                                        latestOnSelect(latestSeg)
                                        if (latestPlaybackMs !in latestSeg.start..latestSeg.end) {
                                            latestOnSeek(latestSeg.start)
                                        }
                                    }
                                )
                            }
                        }
                        .pointerInput(seg.id, pxPerMs, isAnimSliderOpen) {
                            if (!isAnimSliderOpen) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        dragStartBase = latestSeg.start
                                        dragEndBase = latestSeg.end
                                        dragAccumF = latestSeg.start.toFloat()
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
                                        dragAccumF = (dragAccumF + dragAmount.x / pxPerMs.coerceAtLeast(0.001f))
                                            .coerceIn(0f, (latestDurationMs - duration).coerceAtLeast(0L).toFloat())
                                        val nextStart = dragAccumF.toLong()
                                        dragStartBase = nextStart
                                        dragEndBase = nextStart + duration
                                        draggingRangeLabel = "${formatTimestampDetailed(dragStartBase)} → ${formatTimestampDetailed(dragEndBase)}"
                                        latestOnMove(latestSeg.id, nextStart)
                                    }
                                )
                            }
                        }
                ) {
                    if (isAnimSliderOpen) {
                        // Double-tap inline Animation Completion Slider: words hidden, drag to set exact anim end
                        val markerAbsPx = rawStartPx + rawWidthPx * currentAnimFrac
                        val localFillFrac = ((markerAbsPx - clampedLeftPx) / drawnWidthPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("anim_completion_slider_overlay")
                                .pointerInput(seg.id, pxPerMs) {
                                    detectTapGestures(
                                        onTap = { offset ->
                                            val absX = latestClampedLeftPx + offset.x
                                            val f = ((absX - latestRawStartPx) / latestRawWidthPx.coerceAtLeast(1f)).coerceIn(0.05f, 1.0f)
                                            latestOnBeginAnimEdit()
                                            latestOnUpdateAnimComplete(latestSeg.id, f)
                                        },
                                        onDoubleTap = {
                                            animSliderSegmentId = null
                                        }
                                    )
                                }
                                .pointerInput(seg.id, pxPerMs) {
                                    detectHorizontalDragGestures(
                                        onDragStart = { startOffset ->
                                            latestOnBeginAnimEdit()
                                            val absX = latestClampedLeftPx + startOffset.x
                                            val f = ((absX - latestRawStartPx) / latestRawWidthPx.coerceAtLeast(1f)).coerceIn(0.05f, 1.0f)
                                            latestOnUpdateAnimComplete(latestSeg.id, f)
                                        },
                                        onHorizontalDrag = { change, _ ->
                                            change.consume()
                                            val absX = latestClampedLeftPx + change.position.x
                                            val f = ((absX - latestRawStartPx) / latestRawWidthPx.coerceAtLeast(1f)).coerceIn(0.05f, 1.0f)
                                            latestOnUpdateAnimComplete(latestSeg.id, f)
                                        }
                                    )
                                }
                        ) {
                            // Filled emerald progress track showing the active animation span
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(localFillFrac)
                                    .background(CapSelectionYellow.copy(alpha = 0.36f))
                            )
                            // Center subtle guide line
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .fillMaxWidth()
                                    .height(3.dp)
                                    .padding(horizontal = 8.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(CapDivider.copy(alpha = 0.65f))
                            )
                            // Thumb handle bar right at the chosen animation completion point
                            val thumbOffsetPx = (drawnWidthPx * localFillFrac - with(density) { 5.dp.toPx() })
                                .coerceIn(0f, (drawnWidthPx - with(density) { 10.dp.toPx() }).coerceAtLeast(0f))
                            Box(
                                modifier = Modifier
                                    .offset { IntOffset(thumbOffsetPx.roundToInt(), 0) }
                                    .width(10.dp)
                                    .fillMaxHeight()
                                    .padding(vertical = 3.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(CapAccentCyan)
                                    .border(1.5.dp, CapBackground, RoundedCornerShape(5.dp))
                            )
                            // Compact readable readout badge (shows duration, % & static hint)
                            Text(
                                text = "Anim ${String.format(Locale.US, "%.1f", segDurSec)}s (${(currentAnimFrac * 100f).roundToInt()}%) • then static",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = CapTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .padding(start = 10.dp, end = 34.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(CapBackground.copy(alpha = 0.78f))
                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                            )
                            // Done/close button to restore words view
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .padding(end = 5.dp)
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(CapSelectionYellow)
                                    .clickable { animSliderSegmentId = null }
                                    .testTag("anim_completion_slider_done"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Close animation slider",
                                    tint = CapBackground,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                    } else {
                        // Normal word text view
                        if (seg.animationCompleteFraction != null) {
                            val markerAbsPx = rawStartPx + rawWidthPx * currentAnimFrac
                            val localX = markerAbsPx - clampedLeftPx
                            if (localX in 2f..(drawnWidthPx - 2f)) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    drawLine(
                                        color = CapAccentCyan,
                                        start = Offset(localX, 0f),
                                        end = Offset(localX, size.height),
                                        strokeWidth = 2.dp.toPx()
                                    )
                                    drawCircle(
                                        color = CapAccentCyan,
                                        radius = 3.dp.toPx(),
                                        center = Offset(localX, 4.dp.toPx())
                                    )
                                }
                            }
                        }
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
                    }

                    // Left & Right Trim Handles (only shown when user tapped this caption block, slider closed & edge visible)
                    if (isActionSelected && !isMoving && !isAnimSliderOpen && showLeftEdgeHandle) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .width(22.dp)
                                .fillMaxHeight()
                                .pointerInput(seg.id, pxPerMs) {
                                    detectDragGestures(
                                        onDragStart = {
                                            dragStartBase = latestSeg.start
                                            dragEndBase = latestSeg.end
                                            dragAccumF = latestSeg.start.toFloat()
                                            latestOnTrimStart(latestSeg.id)
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            dragAccumF = (dragAccumF + dragAmount.x / pxPerMs.coerceAtLeast(0.001f))
                                                .coerceIn(0f, (dragEndBase - 200L).coerceAtLeast(0L).toFloat())
                                            dragStartBase = dragAccumF.toLong()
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
                    }

                    if (isActionSelected && !isMoving && !isAnimSliderOpen && showRightEdgeHandle) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .width(22.dp)
                                .fillMaxHeight()
                                .pointerInput(seg.id, pxPerMs) {
                                    detectDragGestures(
                                        onDragStart = {
                                            dragStartBase = latestSeg.start
                                            dragEndBase = latestSeg.end
                                            dragAccumF = latestSeg.end.toFloat()
                                            latestOnTrimStart(latestSeg.id)
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            dragAccumF = (dragAccumF + dragAmount.x / pxPerMs.coerceAtLeast(0.001f))
                                                .coerceIn((dragStartBase + 200L).toFloat(), latestDurationMs.toFloat())
                                            dragEndBase = dragAccumF.toLong()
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
