package com.example.media

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.FileProvider
import com.example.data.model.CaptionLanguage
import com.example.data.model.CaptionPacing
import com.example.data.model.formatTimestampMmSs
import java.io.File

enum class ExternalAiApp(
    val displayName: String,
    val packageName: String,
    val shortHint: String
) {
    GEMINI(
        displayName = "Gemini",
        packageName = "com.google.android.apps.bard",
        shortHint = "Best for audio"
    ),
    CHATGPT(
        displayName = "ChatGPT",
        packageName = "com.openai.chatgpt",
        shortHint = "Audio / video"
    ),
    CLAUDE(
        displayName = "Claude",
        packageName = "com.anthropic.claude",
        shortHint = "Great SRT"
    )
}

/**
 * Pure Kotlin + Android helpers for Smart Share AI:
 * - Builds clean SRT-generation prompts tailored to language, pacing, duration & hints
 * - Detects & extracts clean SRT/VTT/ASS blocks from messy AI replies (markdown fences, chatter, arrows)
 * - Copies prompt to clipboard and launches Gemini / ChatGPT / Claude / Android Share Sheet
 */
object SmartShareHelper {

    private val CODE_FENCE_REGEX = Regex(
        pattern = """```(?:srt|vtt|ass|ssa|subtitles|text|plaintext)?\s*\n([\s\S]*?)```""",
        option = RegexOption.IGNORE_CASE
    )
    private val TIMECODE_LINE_REGEX = Regex(
        pattern = """^\s*\d{1,2}:\d{2}(?::\d{2})?(?:[,.]\d{1,3})?\s*(?:-->|–>|—>|->)\s*\d{1,2}:\d{2}(?::\d{2})?(?:[,.]\d{1,3})?""",
        option = RegexOption.MULTILINE
    )
    private val ARROW_NORMALIZE_REGEX = Regex("""\s*(?:-->|–>|—>|->)\s*""")
    private val CUE_INDEX_BEFORE_TIME_REGEX = Regex("""^\s*\*{0,2}\d{1,5}\*{0,2}\s*$""")

    fun formatSrtTimestamp(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val hours = safe / 3_600_000L
        val minutes = (safe % 3_600_000L) / 60_000L
        val seconds = (safe % 60_000L) / 1_000L
        val millis = safe % 1_000L
        return String.format(java.util.Locale.US, "%02d:%02d:%02d,%03d", hours, minutes, seconds, millis)
    }

    fun buildSrtPrompt(
        language: CaptionLanguage,
        pacing: CaptionPacing,
        durationMs: Long,
        contextHint: String = ""
    ): String {
        val safeDuration = durationMs.coerceAtLeast(1000L)
        val durationLabel = formatTimestampMmSs(safeDuration)
        val srtEndLabel = formatSrtTimestamp(safeDuration)
        val langRule = when (language) {
            CaptionLanguage.HINGLISH ->
                "Transcribe Hindi speech in natural Roman Hindi (Hinglish, e.g. 'Dekha ek khwaab toh yeh silsile hue') and keep English words in normal English spelling. Do NOT use Devanagari script and do NOT translate meanings."
            CaptionLanguage.HINDI ->
                "Transcribe Hindi speech accurately in Devanagari script. Keep clearly spoken English words naturally as spoken. Do NOT translate meanings."
            CaptionLanguage.ENGLISH ->
                "Transcribe every spoken word accurately in clean English with natural punctuation."
        }
        val hintLine = contextHint.trim().takeIf { it.isNotEmpty() }?.let {
            "\nContext / exact spelling hint: $it"
        }.orEmpty()

        return buildString {
            appendLine("Please transcribe the attached clip (duration: $durationLabel) into accurate SRT subtitles.")
            appendLine()
            appendLine("Rules:")
            appendLine("- $langRule")
            appendLine("- Target ${pacing.minWords} to ${pacing.maxWords} words per subtitle cue (${pacing.displayName.lowercase()} pacing).")
            appendLine("- Match timestamps tightly to actual speech/lyrics from 00:00:00,000 up to $srtEndLabel with zero overlap.")
            appendLine("- Include every spoken word and repeated lyric line.")
            append("- Output ONLY valid .srt format inside a single code block (no extra explanation).")
            if (hintLine.isNotEmpty()) {
                append(hintLine)
            }
        }.trim()
    }

    /**
     * Checks whether raw clipboard or pasted text looks like SRT, VTT, or ASS subtitles,
     * even when wrapped inside a markdown code fence or surrounded by AI chat text.
     */
    fun looksLikeSubtitleText(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.length < 12) return false
        val extracted = extractSubtitleBlock(trimmed)
        if (AssParser.isAssFormat(extracted, null)) return true
        return TIMECODE_LINE_REGEX.containsMatchIn(extracted)
    }

    /**
     * Extracts clean subtitle text from messy Gemini/ChatGPT/Claude responses:
     * - Unwraps ```srt ... ``` code fences
     * - Strips leading/trailing chat explanations
     * - Normalizes weird arrows (->, –>, —>) to -->
     * - Strips WEBVTT header and bold markdown markers around indices/timecodes
     */
    fun extractSubtitleBlock(raw: String): String {
        val normalized = raw
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .trim()
        if (normalized.isEmpty()) return ""

        // If ASS content is present anywhere, keep from [Script Info] or [Events]
        val assHeaderIdx = normalized.indexOf("[Script Info]", ignoreCase = true)
            .takeIf { it >= 0 }
            ?: normalized.indexOf("[Events]", ignoreCase = true)

        // Prefer fenced code block if it contains subtitle arrows or ASS markers
        val fenceCandidates = CODE_FENCE_REGEX.findAll(normalized)
            .map { it.groupValues[1].trim() }
            .toList()
        val matchingFence = fenceCandidates.firstOrNull { block ->
            AssParser.isAssFormat(block, null) || TIMECODE_LINE_REGEX.containsMatchIn(block)
        }
        val candidate = when {
            matchingFence != null -> matchingFence
            assHeaderIdx >= 0 -> normalized.substring(assHeaderIdx).trim()
            else -> normalized
        }

        if (AssParser.isAssFormat(candidate, null)) {
            return candidate
        }

        val lines = candidate
            .replace(Regex("""^WEBVTT[^\n]*\n?""", RegexOption.IGNORE_CASE), "")
            .lines()

        // Find the first cue timecode line and include its numeric index line right above if present
        val firstTimeIdx = lines.indexOfFirst { line ->
            val cleaned = line.replace("**", "").trim()
            TIMECODE_LINE_REGEX.containsMatchIn(cleaned)
        }
        if (firstTimeIdx == -1) {
            return candidate
        }
        val startIdx = if (
            firstTimeIdx > 0 &&
            CUE_INDEX_BEFORE_TIME_REGEX.matches(lines[firstTimeIdx - 1])
        ) {
            firstTimeIdx - 1
        } else {
            firstTimeIdx
        }

        val sliced = lines.subList(startIdx, lines.size).toMutableList()

        // Drop trailing chat chatter after the last blank line if it contains no timecode arrows
        while (sliced.isNotEmpty()) {
            val lastBlank = sliced.indexOfLast { it.isBlank() }
            if (lastBlank == -1) break
            val tail = sliced.subList(lastBlank + 1, sliced.size)
            val tailHasTime = tail.any { TIMECODE_LINE_REGEX.containsMatchIn(it.replace("**", "")) }
            val tailLooksLikeOutro = !tailHasTime && tail.any { line ->
                val l = line.trim().lowercase()
                l.startsWith("hope this") ||
                    l.startsWith("let me know") ||
                    l.startsWith("note:") ||
                    l.startsWith("would you like") ||
                    l.startsWith("if you want") ||
                    l.startsWith("feel free") ||
                    l.startsWith("i hope") ||
                    l.startsWith("please note") ||
                    l.startsWith("done!")
            }
            if (tailLooksLikeOutro) {
                sliced.subList(lastBlank, sliced.size).clear()
            } else {
                break
            }
        }

        // Normalize arrow variants and bold markers on index / timecode lines
        val cleanedLines = sliced.map { line ->
            val noStars = line.replace("**", "")
            when {
                TIMECODE_LINE_REGEX.containsMatchIn(noStars) -> {
                    ARROW_NORMALIZE_REGEX.replace(noStars.trim(), " --> ")
                }
                CUE_INDEX_BEFORE_TIME_REGEX.matches(line) -> noStars.trim()
                else -> line
            }
        }

        // Ensure a blank line exists before a cue index/timecode line when AI omitted blank separators
        val spaced = mutableListOf<String>()
        for (i in cleanedLines.indices) {
            val cur = cleanedLines[i]
            val next = cleanedLines.getOrNull(i + 1)
            val isCueHeader = (CUE_INDEX_BEFORE_TIME_REGEX.matches(cur) && next != null && TIMECODE_LINE_REGEX.containsMatchIn(next)) ||
                (TIMECODE_LINE_REGEX.containsMatchIn(cur) && (i == 0 || !CUE_INDEX_BEFORE_TIME_REGEX.matches(cleanedLines[i - 1])))
            if (isCueHeader && spaced.isNotEmpty() && spaced.last().isNotBlank()) {
                spaced.add("")
            }
            spaced.add(cur)
        }

        return spaced.joinToString("\n").trim()
    }

    fun isAppInstalled(context: Context, packageName: String): Boolean {
        return runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(packageName, PackageManager.GET_ACTIVITIES)
            true
        }.getOrDefault(false)
    }

    fun copyTextToClipboard(context: Context, label: String, text: String): Boolean {
        return runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return false
            cm.setPrimaryClip(ClipData.newPlainText(label, text))
            true
        }.getOrDefault(false)
    }

    fun readClipboardText(context: Context): String? {
        return runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return null
            if (!cm.hasPrimaryClip()) return null
            val item = cm.primaryClip?.getItemAt(0) ?: return null
            item.coerceToText(context)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    /**
     * Copies the SRT prompt to clipboard FIRST (so it works even if the target AI app
     * ignores EXTRA_TEXT alongside EXTRA_STREAM), then shares the audio/video file via FileProvider.
     * Falls back gracefully to the system chooser if the targeted AI app isn't installed or rejects the intent.
     */
    fun shareMediaWithPrompt(
        context: Context,
        file: File,
        mimeType: String,
        prompt: String,
        targetApp: ExternalAiApp? = null
    ): Boolean {
        copyTextToClipboard(context, "CapEdit SRT Prompt", prompt)
        val uri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrNull() ?: return false

        fun buildIntent(pkg: String?): Intent {
            return Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, prompt)
                putExtra(Intent.EXTRA_SUBJECT, "Transcribe to SRT subtitles")
                clipData = ClipData.newUri(context.contentResolver, file.name, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (context !is android.app.Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (pkg != null) {
                    setPackage(pkg)
                }
            }
        }

        if (targetApp != null && isAppInstalled(context, targetApp.packageName)) {
            val direct = buildIntent(targetApp.packageName)
            val launched = runCatching {
                context.startActivity(direct)
                true
            }.getOrDefault(false)
            if (launched) return true
        }

        val chooser = Intent.createChooser(buildIntent(null), "Share to Gemini, ChatGPT or Claude").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is android.app.Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        return runCatching {
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    /**
     * Quick-check badge helper: returns the count of detected cues in raw subtitle text.
     */
    fun countDetectedCues(raw: String): Int {
        val extracted = extractSubtitleBlock(raw)
        if (extracted.isBlank()) return 0
        return if (AssParser.isAssFormat(extracted, null)) {
            AssParser.parse(extracted).segments.size
        } else {
            SrtParser.parse(extracted).segments.size
        }
    }
}
