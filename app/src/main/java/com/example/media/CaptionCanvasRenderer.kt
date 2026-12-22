package com.example.media

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import com.example.data.model.CaptionAnimation
import com.example.data.model.Project
import com.example.data.model.Style
import com.example.data.model.Word
import com.example.data.model.cubicBezierEase
import com.example.data.model.effectiveBoxHeightScale
import com.example.data.model.effectiveBoxOffsetX
import com.example.data.model.effectiveBoxOffsetY
import com.example.data.model.effectiveBoxWidthFraction
import com.example.data.model.effectiveStyleFor
import com.example.data.model.evaluateKeyframes
import com.example.data.model.parseHexColorInt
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
        val spaceBase = 10f * scaleFactor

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
        val segSpeed = segment.animationSpeed.coerceIn(0.25f, 4.0f)
        val segDur = (segment.animationDurationMs.coerceIn(1L, 10_000L) / segSpeed).coerceAtLeast(1f)
        val wavePhase = (segElapsed / 260f) * segSpeed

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
            if (segAnim == CaptionAnimation.TYPEWRITER) {
                val totalChars = segment.words.sumOf { it.visibleText.length }.coerceAtLeast(1)
                val twSpan = (segment.end - segment.start).coerceAtLeast(100L).toFloat()
                val twProg = (segElapsed / minOf(segDur, twSpan).coerceAtLeast(1f)).coerceIn(0f, 1f)
                val visibleChars = (twProg * totalChars).toInt()
                val charsBefore = segment.words.take(idx).sumOf { it.visibleText.length }
                val allowed = (visibleChars - charsBefore).coerceIn(0, display.length)
                display = display.substring(0, allowed)
            }

            val isActive = timeMs in w.start..w.end
            MeasuredWord(
                word = w,
                style = st,
                text = display,
                width = if (display.isEmpty()) 0f else paint.measureText(display),
                textSizePx = textSizePx,
                ascent = paint.fontMetrics.ascent,
                descent = paint.fontMetrics.descent,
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

        val extraLineGap = 10f * scaleFactor * segHeightScale
        val lineHeights = lines.map { line ->
            val maxHeight = line.maxOf { it.descent - it.ascent }
            maxHeight + extraLineGap
        }
        val totalHeight = lineHeights.sum()

        val centerX = canvasWidth * (0.5f + segOffsetX + kf.offsetX)
        val centerY = canvasHeight * (0.5f + segOffsetY + kf.offsetY)

        canvas.save()
        // Apply global + keyframe transform around caption box center; each word animates smoothly individually
        canvas.translate(centerX, centerY)
        canvas.rotate(combinedRotDeg)
        canvas.scale(kf.scale, kf.scale)
        canvas.translate(-centerX, -centerY)

        var baselineCursorY = centerY - totalHeight / 2f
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
                val rawWordStart = if (hasDistinctWordTimes) {
                    mw.word.start.coerceIn(segment.start, segment.end)
                } else {
                    segment.start + globalWordIdx * autoStaggerMs
                }
                val wordElapsed = timeMs - rawWordStart
                val hasCustomWordAnim = st.animation != null && st.animation != CaptionAnimation.NONE
                val wSpeed = (if (hasCustomWordAnim) st.animationSpeed else segment.animationSpeed)
                    .coerceIn(0.25f, 4.0f)
                val wordDurRaw = (if (hasCustomWordAnim) st.animationDurationMs else segment.animationDurationMs)
                    .coerceIn(1L, 10_000L).toFloat()
                val wordDur = (wordDurRaw / wSpeed).coerceAtLeast(1f)
                val wordVisible = wordAnim == CaptionAnimation.NONE || wordElapsed >= 0L
                val wordProgress = if (wordAnim == CaptionAnimation.NONE) 1f else if (!wordVisible) 0f else {
                    (wordElapsed.toFloat() / wordDur).let { if (it.isNaN()) 1f else it.coerceIn(0f, 1f) }
                }
                val wordTimeSec = (wordElapsed.coerceAtLeast(0L) / 1000f) * wSpeed

                if (!wordVisible) {
                    globalWordIdx++
                    cursorX += mw.width + spaceBase
                    continue
                }

                val wordCurve = if (hasCustomWordAnim) st.easingCurve else segCurve
                val easedP = cubicBezierEase(wordProgress, wordCurve)
                val clampedEasedAlpha = easedP.coerceIn(0f, 1f)

                val rightGlideX = if (isRightDir && wordAnim != CaptionAnimation.NONE) {
                    val dist = when (wordAnim) {
                        CaptionAnimation.SLIDE_LEFT -> 74f
                        CaptionAnimation.SMOOTH_RISE, CaptionAnimation.SLIDE_UP -> 50f
                        CaptionAnimation.FLOAT_DRIFT -> 46f
                        else -> 44f
                    }
                    -(1f - easedP) * dist * scaleFactor
                } else 0f

                val wScale = when (wordAnim) {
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

                val wOffsetX = (when (wordAnim) {
                    CaptionAnimation.SLIDE_LEFT -> if (isRightDir) 0f else (1f - easedP) * 66f * scaleFactor
                    CaptionAnimation.FLOAT_DRIFT -> {
                        val drift = sin(wordTimeSec * 1.4f - globalWordIdx * 0.45f) * 7f * scaleFactor
                        if (isRightDir) drift + 4f * scaleFactor * easedP else drift
                    }
                    CaptionAnimation.GLITCH_SNAP ->
                        if (wordProgress < 0.48f) sin(wordProgress * 74f) * 12f * scaleFactor * (1f - wordProgress / 0.48f) else 0f
                    else -> 0f
                }) + rightGlideX

                val wOffsetY = when (wordAnim) {
                    CaptionAnimation.WORD_BOUNCE -> -8f * scaleFactor * sin(wordProgress * PI.toFloat()).coerceAtLeast(0f)
                    CaptionAnimation.SLIDE_UP -> (1f - easedP) * 28f * scaleFactor
                    CaptionAnimation.SMOOTH_RISE -> (1f - easedP) * 32f * scaleFactor
                    CaptionAnimation.FLOAT_DRIFT -> cos(wordTimeSec * 1.85f - globalWordIdx * 0.45f) * 8f * scaleFactor
                    CaptionAnimation.SPARKLE_FADE -> (1f - easedP) * 16f * scaleFactor
                    CaptionAnimation.WAVE -> sin((wavePhase - globalWordIdx * 0.55f).toDouble()).toFloat() * 5.8f * scaleFactor
                    else -> 0f
                }

                val rawWordAlpha = when (wordAnim) {
                    CaptionAnimation.NONE -> 1f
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

                val wBlur = when (wordAnim) {
                    CaptionAnimation.BLUR_REVEAL -> (1f - clampedEasedAlpha).coerceIn(0f, 1f)
                    CaptionAnimation.SPARKLE_FADE -> ((1f - clampedEasedAlpha) * 0.45f).coerceIn(0f, 1f)
                    else -> 0f
                }

                val wGlowBoost = when (wordAnim) {
                    CaptionAnimation.GLOW_PULSE -> 0.65f + 0.55f * (0.5f + 0.5f * sin(wordTimeSec * 4.2f - globalWordIdx * 0.4f))
                    CaptionAnimation.SPARKLE_FADE -> 0.35f + 0.25f * (0.5f + 0.5f * sin(wordTimeSec * 5.8f - globalWordIdx * 0.4f))
                    else -> 0f
                }

                globalWordIdx++

                val wordCenterX = cursorX + wOffsetX + mw.width / 2f
                val wordCenterY = baselineY + (mw.ascent + mw.descent) / 2f + wOffsetY

                canvas.save()
                canvas.translate(wordCenterX, wordCenterY)
                canvas.scale(wScale, wScale)
                canvas.translate(-wordCenterX, -wordCenterY)

                val boxPaint = paint.apply {
                    reset()
                    isAntiAlias = true
                }
                val drawX = cursorX + wOffsetX
                val drawY = baselineY + wOffsetY
                val padX = 5f * scaleFactor
                val padY = 3f * scaleFactor * segHeightScale.coerceIn(0.8f, 1.8f)

                val rect = RectF(
                    drawX - padX,
                    drawY + mw.ascent - padY,
                    drawX + mw.width + padX,
                    drawY + mw.descent + padY
                )
                val radius = 7f * scaleFactor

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
