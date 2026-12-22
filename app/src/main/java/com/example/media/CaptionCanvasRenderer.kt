package com.example.media

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import com.example.data.model.CaptionAnimation
import com.example.data.model.Project
import com.example.data.model.Style
import com.example.data.model.Word
import com.example.data.model.cubicBezierEase
import com.example.data.model.effectiveAnimCompleteMs
import com.example.data.model.effectiveBoxHeightScale
import com.example.data.model.effectiveBoxOffsetX
import com.example.data.model.effectiveBoxOffsetY
import com.example.data.model.effectiveBoxWidthFraction
import com.example.data.model.effectiveStyleFor
import com.example.data.model.evaluateKeyframes
import com.example.data.model.isSegmentAnimSettled
import com.example.data.model.parseHexColorInt
import com.example.data.model.resolveWordAnimTiming
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

object CaptionCanvasRenderer {

    private data class MeasuredWord(
        val word: Word,
        val style: Style,
        val text: String,
        val width: Float,
        val textSizePx: Float,
        val ascent: Float,
        val descent: Float,
        val isActive: Boolean
    )

    fun drawCaptionOverlay(
        context: Context,
        canvas: Canvas,
        canvasWidth: Int,
        canvasHeight: Int,
        project: Project,
        timeMs: Long
    ) {
        val segment = project.segments.firstOrNull { timeMs in it.start..it.end } ?: return
        if (segment.words.isEmpty()) return

        val scaleFactor = canvasWidth / 360f
        val segOffsetX = effectiveBoxOffsetX(segment, project)
        val segOffsetY = effectiveBoxOffsetY(segment, project)
        val segWidthFrac = effectiveBoxWidthFraction(segment)
        val segHeightScale = effectiveBoxHeightScale(segment)
        val segCurve = segment.easingCurve
        val kf = evaluateKeyframes(segment, timeMs, segCurve)
        val combinedRotDeg = project.globalStyle.rotationDeg + kf.rotationDeg
        val rotRad = Math.toRadians(combinedRotDeg.toDouble())
        val maxLineWidth = (canvasWidth * segWidthFrac) * kotlin.math.abs(cos(rotRad)).toFloat() +
            (canvasHeight * segWidthFrac.coerceAtLeast(0.32f)) * kotlin.math.abs(sin(rotRad)).toFloat()
        val spaceBase = ((6f + project.globalStyle.wordSpacing) * scaleFactor)
            .coerceIn(-16f * scaleFactor, 48f * scaleFactor)

        val segElapsed = (timeMs - segment.start).coerceAtLeast(0L)
        val segAnim = if (segment.animation != CaptionAnimation.NONE) {
            segment.animation
        } else {
            project.globalStyle.animation ?: CaptionAnimation.NONE
        }
        val segDir = if (segment.animation != CaptionAnimation.NONE) {
            segment.animationDirection
        } else {
            project.globalStyle.animationDirection
        }
        val hasCustomAnimEnd = segment.animationCompleteFraction != null
        val customCompleteAtMs = if (hasCustomAnimEnd) effectiveAnimCompleteMs(segment) else segment.end
        val isSegmentSettled = isSegmentAnimSettled(segment, timeMs)
        val segSpeed = segment.animationSpeed.coerceIn(0.25f, 4.0f)
        val segDur = (segment.animationDurationMs.coerceIn(1L, 10_000L) / segSpeed).coerceAtLeast(1f)
        val wavePhase = if (isSegmentSettled) 0f else (segElapsed / 260f) * segSpeed

        val hasDistinctWordTimes = segment.words.size <= 1 ||
            (segment.words.last().start - segment.words.first().start) >= 80L
        val autoStaggerMs = ((segment.end - segment.start) /
            segment.words.size.coerceAtLeast(1)).coerceIn(40L, 420L)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val measuredWords = segment.words.mapIndexed { idx, w ->
            val st = effectiveStyleFor(w, project.globalStyle)
            val textSizePx = st.size * scaleFactor * 0.92f
            paint.typeface = FontManager.getAndroidTypeface(context, st.fontFamily, st.bold, st.italic)
            paint.textSize = textSizePx

            var display = w.visibleText
            if (segAnim == CaptionAnimation.TYPEWRITER && !isSegmentSettled) {
                val totalChars = segment.words.sumOf { it.visibleText.length }.coerceAtLeast(1)
                val twSpan = if (hasCustomAnimEnd) {
                    (customCompleteAtMs - segment.start).coerceAtLeast(1L).toFloat()
                } else {
                    minOf(segDur, (segment.end - segment.start).coerceAtLeast(100L).toFloat()).coerceAtLeast(1f)
                }
                val twProg = (segElapsed / twSpan).coerceIn(0f, 1f)
                val visibleChars = (twProg * totalChars).toInt()
                val charsBefore = segment.words.take(idx).sumOf { it.visibleText.length }
                val allowed = (visibleChars - charsBefore).coerceIn(0, display.length)
                display = display.substring(0, allowed)
            }

            val isCursive = st.italic || st.fontFamily.contains("Script", true) ||
                st.fontFamily.contains("Cursive", true) || st.fontFamily.contains("Dancing", true) ||
                st.fontFamily.contains("Pacifico", true) || st.fontFamily.contains("Caveat", true) ||
                st.fontFamily.contains("Great", true) || st.fontFamily.contains("Alex", true) ||
                st.fontFamily.contains("Satisfy", true) || st.fontFamily.contains("Lobster", true)
            val fm = paint.fontMetrics
            val safeAscent = if (isCursive) minOf(fm.ascent, fm.top) else minOf(fm.ascent, fm.top * 0.90f)
            val safeDescent = if (isCursive) maxOf(fm.descent, fm.bottom) else maxOf(fm.descent, fm.bottom * 0.90f)

            val isActive = timeMs in w.start..w.end
            MeasuredWord(
                word = w,
                style = st,
                text = display,
                width = if (display.isEmpty()) 0f else paint.measureText(display),
                textSizePx = textSizePx,
                ascent = safeAscent,
                descent = safeDescent,
                isActive = isActive
            )
        }.filter { it.text.isNotEmpty() }

        if (measuredWords.isEmpty()) return

        val lines = mutableListOf<List<MeasuredWord>>()
        var currentLine = mutableListOf<MeasuredWord>()
        var currentWidth = 0f

        for (mw in measuredWords) {
            val extraSpace = if (currentLine.isEmpty()) 0f else spaceBase
            if (currentLine.isNotEmpty() && currentWidth + extraSpace + mw.width > maxLineWidth) {
                lines.add(currentLine)
                currentLine = mutableListOf(mw)
                currentWidth = mw.width
            } else {
                currentLine.add(mw)
                currentWidth += extraSpace + mw.width
            }
        }
        if (currentLine.isNotEmpty()) lines.add(currentLine)

        val extraLineGap = ((2f + project.globalStyle.lineSpacing) * scaleFactor * segHeightScale.coerceAtLeast(0.72f))
        val lineHeights = lines.map { line ->
            val maxHeight = line.maxOf { it.descent - it.ascent }
            (maxHeight + extraLineGap).coerceAtLeast(8f * scaleFactor)
        }
        val totalHeight = lineHeights.sum()

        val centerX = canvasWidth * (0.5f + segOffsetX + kf.offsetX)
        val centerY = canvasHeight * (0.5f + segOffsetY + kf.offsetY)

        // Safe top/bottom padding so animated lines, strokes, glow halos & cursive ascenders never clip off the frame
        val maxStrokePad = measuredWords.maxOf { it.style.outlineWidth } * scaleFactor * 1.6f
        val maxGlowPad = measuredWords.maxOf { mw ->
            if (mw.style.glow) 10f * mw.style.glowIntensity.coerceIn(0.05f, 2.5f) * scaleFactor else 0f
        }
        val safeEdgePadY = (18f * scaleFactor + maxStrokePad + maxGlowPad * 0.5f).coerceAtMost(canvasHeight * 0.16f)
        val rawTopY = centerY - totalHeight / 2f
        val clampedTopY = rawTopY.coerceIn(
            safeEdgePadY,
            (canvasHeight - totalHeight - safeEdgePadY).coerceAtLeast(safeEdgePadY)
        )
        val pivotY = clampedTopY + totalHeight / 2f

        // Reusable objects hoisted outside word loop to minimize GC pressure during video export
        val boxPaint = paint
        val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
        val rect = RectF()
        val maskColors = intArrayOf(Color.WHITE, Color.TRANSPARENT)

        canvas.save()
        // Apply global + keyframe transform around caption box center; each word animates smoothly individually
        canvas.translate(centerX, pivotY)
        canvas.rotate(combinedRotDeg)
        canvas.scale(kf.scale, kf.scale)
        canvas.translate(-centerX, -pivotY)

        var baselineCursorY = clampedTopY
        var globalWordIdx = 0

        lines.forEachIndexed { lineIdx, line ->
            val lineHeight = lineHeights[lineIdx]
            val lineWidth = line.sumOf { it.width.toDouble() }.toFloat() +
                spaceBase * max(0, line.size - 1)
            var cursorX = centerX - lineWidth / 2f
            val maxAscent = line.minOf { it.ascent }
            val baselineY = baselineCursorY - maxAscent + 4f * scaleFactor

            for (mw in line) {
                val st = mw.style
                val wordAnim = st.animation ?: segAnim
                val wordDir = if (st.animation != null && st.animation != CaptionAnimation.NONE) {
                    st.animationDirection
                } else {
                    segDir
                }
                val isRightDir = wordDir == com.example.data.model.CaptionAnimationDirection.RIGHT
                val hasCustomWordAnim = st.animation != null && st.animation != CaptionAnimation.NONE
                val wSpeed = (if (hasCustomWordAnim) st.animationSpeed else segment.animationSpeed)
                    .coerceIn(0.25f, 4.0f)
                val wordDurRaw = (if (hasCustomWordAnim) st.animationDurationMs else segment.animationDurationMs)
                    .coerceIn(1L, 10_000L).toFloat()
                val defaultWDur = (wordDurRaw / wSpeed).coerceAtLeast(1f)
                val timing = resolveWordAnimTiming(
                    segment = segment,
                    wordIndex = globalWordIdx,
                    word = mw.word,
                    defaultWordDurationMs = defaultWDur,
                    hasDistinctWordTimes = hasDistinctWordTimes,
                    autoStaggerMs = autoStaggerMs,
                    playbackMs = timeMs
                )
                val wordSettled = timing.isSettled
                val wordElapsed = timeMs - timing.wordStartMs
                val wordDur = timing.wordDurationMs
                val wordVisible = wordSettled || wordAnim == CaptionAnimation.NONE || wordElapsed >= 0L
                val wordProgress = if (wordSettled || wordAnim == CaptionAnimation.NONE) 1f else if (!wordVisible) 0f else {
                    (wordElapsed.toFloat() / wordDur).let { if (it.isNaN()) 1f else it.coerceIn(0f, 1f) }
                }
                val wordTimeSec = if (wordSettled) 0f else (wordElapsed.coerceAtLeast(0L) / 1000f) * wSpeed

                if (!wordVisible) {
                    globalWordIdx++
                    cursorX += mw.width + spaceBase
                    continue
                }

                val wordCurve = if (hasCustomWordAnim) st.easingCurve else segCurve
                val easedP = if (wordSettled) 1f else cubicBezierEase(wordProgress, wordCurve)
                val clampedEasedAlpha = easedP.coerceIn(0f, 1f)

                val rightGlideX = if (!wordSettled && isRightDir && wordAnim != CaptionAnimation.NONE) {
                    val dist = when (wordAnim) {
                        CaptionAnimation.SLIDE_LEFT -> 74f
                        CaptionAnimation.SMOOTH_RISE, CaptionAnimation.SLIDE_UP -> 50f
                        CaptionAnimation.FLOAT_DRIFT -> 46f
                        else -> 44f
                    }
                    -(1f - easedP) * dist * scaleFactor
                } else 0f

                val wScale = if (wordSettled) 1f else when (wordAnim) {
                    CaptionAnimation.POP_IN -> 0.55f + 0.45f * easedP
                    CaptionAnimation.WORD_BOUNCE -> 1f + 0.16f * sin(wordProgress * PI.toFloat()).coerceAtLeast(0f)
                    CaptionAnimation.SOFT_ZOOM -> 0.82f + 0.18f * easedP
                    CaptionAnimation.CINEMATIC_ZOOM -> 0.88f + 0.20f * easedP
                    CaptionAnimation.BLUR_REVEAL -> 1.10f - 0.10f * easedP
                    CaptionAnimation.HEARTBEAT -> {
                        val beat = ((wordTimeSec * 1.7f) % 1f)
                        val t1 = if (beat < 0.16f) sin((beat / 0.16f) * PI.toFloat()) else 0f
                        val t2 = if (beat in 0.22f..0.38f) sin(((beat - 0.22f) / 0.16f) * PI.toFloat()) * 0.65f else 0f
                        1f + 0.12f * (t1 + t2)
                    }
                    CaptionAnimation.GLITCH_SNAP ->
                        if (wordProgress < 0.45f) 1f + sin(wordProgress * 42f) * 0.08f * (1f - wordProgress / 0.45f) else 1f
                    else -> 1f
                }

                val wOffsetX = if (wordSettled) 0f else (when (wordAnim) {
                    CaptionAnimation.SLIDE_LEFT -> if (isRightDir) 0f else (1f - easedP) * 66f * scaleFactor
                    CaptionAnimation.FLOAT_DRIFT -> {
                        val drift = sin(wordTimeSec * 1.4f - globalWordIdx * 0.45f) * 7f * scaleFactor
                        if (isRightDir) drift + 4f * scaleFactor * easedP else drift
                    }
                    CaptionAnimation.GLITCH_SNAP ->
                        if (wordProgress < 0.48f) sin(wordProgress * 74f) * 12f * scaleFactor * (1f - wordProgress / 0.48f) else 0f
                    else -> 0f
                }) + rightGlideX

                val wOffsetY = if (wordSettled) 0f else when (wordAnim) {
                    CaptionAnimation.WORD_BOUNCE -> -8f * scaleFactor * sin(wordProgress * PI.toFloat()).coerceAtLeast(0f)
                    CaptionAnimation.SLIDE_UP -> (1f - easedP) * 28f * scaleFactor
                    CaptionAnimation.SMOOTH_RISE -> (1f - easedP) * 32f * scaleFactor
                    CaptionAnimation.FLOAT_DRIFT -> cos(wordTimeSec * 1.85f - globalWordIdx * 0.45f) * 8f * scaleFactor
                    CaptionAnimation.SPARKLE_FADE -> (1f - easedP) * 16f * scaleFactor
                    CaptionAnimation.WAVE -> sin((wavePhase - globalWordIdx * 0.55f).toDouble()).toFloat() * 5.8f * scaleFactor
                    else -> 0f
                }

                val rawWordAlpha = if (wordSettled) 1f else when (wordAnim) {
                    CaptionAnimation.NONE, CaptionAnimation.CURSIVE_WRITE -> 1f
                    CaptionAnimation.POP_IN -> (wordProgress * 3.0f).coerceIn(0f, 1f)
                    CaptionAnimation.FADE, CaptionAnimation.SLIDE_UP, CaptionAnimation.SLIDE_LEFT,
                    CaptionAnimation.SMOOTH_RISE, CaptionAnimation.SOFT_ZOOM, CaptionAnimation.CINEMATIC_ZOOM ->
                        clampedEasedAlpha
                    CaptionAnimation.BLUR_REVEAL -> clampedEasedAlpha.coerceIn(0.15f, 1f)
                    CaptionAnimation.FLOAT_DRIFT -> (wordProgress * 2.5f).coerceIn(0f, 1f)
                    CaptionAnimation.SPARKLE_FADE ->
                        (clampedEasedAlpha * (0.90f + 0.10f * sin(wordTimeSec * 5.2f))).coerceIn(0f, 1f)
                    CaptionAnimation.GLITCH_SNAP ->
                        if (wordProgress < 0.35f && sin(wordProgress * 65f) > 0.55f) 0.52f else (wordProgress * 3.5f).coerceIn(0f, 1f)
                    else -> easeOutCubic((wordProgress * 2.2f).coerceIn(0f, 1f))
                }
                val wordAlpha = (rawWordAlpha * kf.alpha).coerceIn(0f, 1f)

                val wBlur = if (wordSettled) 0f else when (wordAnim) {
                    CaptionAnimation.BLUR_REVEAL -> (1f - clampedEasedAlpha).coerceIn(0f, 1f)
                    CaptionAnimation.SPARKLE_FADE -> ((1f - clampedEasedAlpha) * 0.45f).coerceIn(0f, 1f)
                    else -> 0f
                }

                val wGlowBoost = if (wordSettled) 0f else when (wordAnim) {
                    CaptionAnimation.GLOW_PULSE -> 0.65f + 0.55f * (0.5f + 0.5f * sin(wordTimeSec * 4.2f - globalWordIdx * 0.4f))
                    CaptionAnimation.SPARKLE_FADE -> 0.35f + 0.25f * (0.5f + 0.5f * sin(wordTimeSec * 5.8f - globalWordIdx * 0.4f))
                    else -> 0f
                }

                globalWordIdx++

                val isCursiveWrite = wordAnim == CaptionAnimation.CURSIVE_WRITE && !wordSettled
                val cursiveReveal = if (isCursiveWrite) clampedEasedAlpha else 1f
                if (isCursiveWrite && cursiveReveal <= 0.001f) {
                    cursorX += mw.width + spaceBase
                    continue
                }

                val wordCenterX = cursorX + wOffsetX + mw.width / 2f
                val wordCenterY = baselineY + (mw.ascent + mw.descent) / 2f + wOffsetY

                canvas.save()
                canvas.translate(wordCenterX, wordCenterY)
                canvas.scale(wScale, wScale)
                canvas.translate(-wordCenterX, -wordCenterY)

                val drawX = cursorX + wOffsetX
                val drawY = baselineY + wOffsetY
                val padX = 5f * scaleFactor
                val padY = 3.5f * scaleFactor * segHeightScale.coerceIn(0.82f, 1.8f)

                rect.set(
                    drawX - padX,
                    drawY + mw.ascent - padY,
                    drawX + mw.width + padX,
                    drawY + mw.descent + padY
                )
                val radius = 7f * scaleFactor

                // For active CURSIVE_WRITE reveal, isolate inside a generously padded saveLayer so tall
                // cursive ascenders, descenders, outlines & glows are NEVER clipped top/bottom
                val usePenMask = isCursiveWrite && cursiveReveal < 0.999f
                val maskGlowPad = if (st.glow) 24f * st.glowIntensity.coerceIn(0.05f, 2.5f) * scaleFactor else 0f
                val maskPadX = max(16f * scaleFactor, mw.textSizePx * 0.48f) + maskGlowPad
                val maskPadY = max(24f * scaleFactor, mw.textSizePx * 0.85f) + maskGlowPad
                val layerLeft = rect.left - maskPadX
                val layerTop = rect.top - maskPadY
                val layerRight = rect.right + maskPadX
                val layerBottom = rect.bottom + maskPadY
                val layerSaveCount = if (usePenMask) {
                    canvas.saveLayer(layerLeft, layerTop, layerRight, layerBottom, null)
                } else -1

                boxPaint.reset()
                boxPaint.isAntiAlias = true

                // Background box fill
                if (!st.boxColor.isNullOrBlank()) {
                    boxPaint.style = Paint.Style.FILL
                    boxPaint.color = applyAlpha(parseHexColorInt(st.boxColor, Color.BLACK), wordAlpha)
                    canvas.drawRoundRect(rect, radius, radius, boxPaint)
                }

                // Independent box border stroke
                if (st.boxBorderWidth > 0.1f) {
                    boxPaint.style = Paint.Style.STROKE
                    boxPaint.strokeWidth = st.boxBorderWidth * scaleFactor * 0.9f
                    boxPaint.color = applyAlpha(
                        parseHexColorInt(st.boxBorderColor ?: st.outlineColor, Color.WHITE),
                        wordAlpha
                    )
                    canvas.drawRoundRect(rect, radius, radius, boxPaint)
                }

                val tf = FontManager.getAndroidTypeface(context, st.fontFamily, st.bold, st.italic)

                // Multi-layer glow pass matching Compose preview (supports up to 250% intensity + GLOW_PULSE boost)
                if (st.glow || wGlowBoost > 0.05f) {
                    val strength = (if (st.glow) st.glowIntensity else 0.45f).coerceIn(0.05f, 2.5f) + wGlowBoost * 0.65f
                    val glowRgb = parseHexColorInt(
                        st.glowColor ?: st.gradientStart ?: st.textColor,
                        Color.WHITE
                    )
                    boxPaint.reset()
                    boxPaint.isAntiAlias = true
                    boxPaint.typeface = tf
                    boxPaint.textSize = mw.textSizePx
                    boxPaint.style = Paint.Style.FILL
                    boxPaint.color = applyAlpha(glowRgb, wordAlpha * (0.72f * strength).coerceAtMost(0.95f))
                    boxPaint.setShadowLayer(22f * strength.coerceAtMost(2.5f) * scaleFactor, 0f, 0f, boxPaint.color)
                    canvas.drawText(mw.text, drawX, drawY, boxPaint)

                    boxPaint.color = applyAlpha(glowRgb, wordAlpha * (0.55f * strength).coerceAtMost(0.85f))
                    boxPaint.setShadowLayer(10f * strength.coerceAtMost(2.5f) * scaleFactor, 0f, 0f, boxPaint.color)
                    canvas.drawText(mw.text, drawX, drawY, boxPaint)
                }

                // Soft Blur focus pass matching Compose preview
                if (wBlur > 0.04f) {
                    val blurRgb = parseHexColorInt(st.textColor, Color.WHITE)
                    boxPaint.reset()
                    boxPaint.isAntiAlias = true
                    boxPaint.typeface = tf
                    boxPaint.textSize = mw.textSizePx
                    boxPaint.style = Paint.Style.FILL
                    boxPaint.color = applyAlpha(blurRgb, wordAlpha * (wBlur * 0.45f).coerceAtMost(0.45f))
                    boxPaint.setShadowLayer(wBlur * 22f * scaleFactor, 0f, 0f, boxPaint.color)
                    canvas.drawText(mw.text, drawX, drawY, boxPaint)
                }

                // Outline stroke pass
                if (st.outlineWidth > 0.1f) {
                    boxPaint.reset()
                    boxPaint.isAntiAlias = true
                    boxPaint.typeface = tf
                    boxPaint.textSize = mw.textSizePx
                    boxPaint.style = Paint.Style.STROKE
                    boxPaint.strokeJoin = Paint.Join.ROUND
                    boxPaint.strokeCap = Paint.Cap.ROUND
                    boxPaint.strokeWidth = st.outlineWidth * scaleFactor * 1.4f
                    boxPaint.color = applyAlpha(parseHexColorInt(st.outlineColor, Color.BLACK), wordAlpha)
                    if (st.shadow) {
                        boxPaint.setShadowLayer(
                            4f * scaleFactor,
                            0f,
                            2f * scaleFactor,
                            applyAlpha(Color.BLACK, wordAlpha * 0.75f)
                        )
                    }
                    canvas.drawText(mw.text, drawX, drawY, boxPaint)
                }

                // Fill pass (Solid or Gradient)
                boxPaint.reset()
                boxPaint.isAntiAlias = true
                boxPaint.typeface = tf
                boxPaint.textSize = mw.textSizePx
                boxPaint.style = Paint.Style.FILL
                boxPaint.isUnderlineText = st.underline
                if (st.hasGradient) {
                    val rad = Math.toRadians(st.gradientAngle.toDouble())
                    val halfDiag = hypot(mw.width * 0.5, (mw.descent - mw.ascent) * 0.5).toFloat()
                        .coerceAtLeast(1f)
                    val dx = cos(rad).toFloat() * halfDiag
                    val dy = sin(rad).toFloat() * halfDiag
                    val c1 = applyAlpha(parseHexColorInt(st.gradientStart, Color.WHITE), wordAlpha)
                    val c2 = applyAlpha(parseHexColorInt(st.gradientEnd, Color.YELLOW), wordAlpha)
                    boxPaint.shader = LinearGradient(
                        wordCenterX - dx,
                        wordCenterY - dy,
                        wordCenterX + dx,
                        wordCenterY + dy,
                        c1,
                        c2,
                        Shader.TileMode.CLAMP
                    )
                } else {
                    boxPaint.color = applyAlpha(parseHexColorInt(st.textColor, Color.WHITE), wordAlpha)
                }
                if (st.shadow && st.outlineWidth <= 0.1f) {
                    boxPaint.setShadowLayer(
                        5f * scaleFactor,
                        0f,
                        2f * scaleFactor,
                        applyAlpha(Color.BLACK, wordAlpha * 0.75f)
                    )
                }
                canvas.drawText(mw.text, drawX, drawY, boxPaint)

                // Apply slanted feathered DST_IN ink mask for smooth cursive pen write-on reveal
                if (usePenMask && layerSaveCount >= 0) {
                    val wordH = (rect.bottom - rect.top).coerceAtLeast(1f)
                    val feather = (wordH * 0.30f).coerceIn(12f * scaleFactor, 52f * scaleFactor)
                    val edgeX = (drawX - 8f * scaleFactor - feather) +
                        (mw.width + 16f * scaleFactor + feather * 2f) * cursiveReveal
                    maskPaint.shader = LinearGradient(
                        edgeX - feather * 0.55f,
                        rect.top,
                        edgeX + feather * 0.55f,
                        rect.top + wordH * 0.24f,
                        maskColors,
                        null,
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawRect(layerLeft, layerTop, layerRight, layerBottom, maskPaint)
                    maskPaint.shader = null
                    canvas.restoreToCount(layerSaveCount)
                }

                canvas.restore()
                cursorX += mw.width + spaceBase
            }

            baselineCursorY += lineHeight
        }

        canvas.restore()
    }

    private fun popScale(p: Float): Float = when {
        p < 0.58f -> 0.58f + (p / 0.58f) * 0.50f
        p < 1f -> 1.08f - ((p - 0.58f) / 0.42f) * 0.08f
        else -> 1f
    }

    private fun easeOutCubic(p: Float): Float {
        val inv = 1f - p.coerceIn(0f, 1f)
        return 1f - inv * inv * inv
    }

    private fun easeOutQuint(p: Float): Float {
        val inv = 1f - p.coerceIn(0f, 1f)
        return 1f - inv * inv * inv * inv * inv
    }

    private fun applyAlpha(color: Int, factor: Float): Int {
        val baseAlpha = Color.alpha(color)
        val outAlpha = (baseAlpha * factor.coerceIn(0f, 1f)).toInt().coerceIn(0, 255)
        return Color.argb(outAlpha, Color.red(color), Color.green(color), Color.blue(color))
    }
}
