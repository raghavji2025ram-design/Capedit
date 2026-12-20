package com.example.ai

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.example.data.model.CaptionAnimation
import com.example.data.model.CaptionLanguage
import com.example.data.model.CaptionPacing
import com.example.data.model.Segment
import com.example.data.model.Style
import com.example.data.model.TranscriptionOptions
import com.example.data.model.Word
import com.example.media.AudioChunk
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.UUID

private const val TAG = "GeminiTranscription"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val TRANSLIT_BATCH_SIZE = 75

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

enum class TranscriptionStage {
    IDLE,
    EXTRACTING_AUDIO,
    TRANSCRIBING,
    TRANSLITERATING,
    ENHANCING,
    SEGMENTING,
    COMPLETED,
    ERROR
}

class GeminiTranscriptionService(private val context: Context) {

    private val wordListSchema = Schema.obj(
        properties = mapOf(
            "words" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "text" to Schema.string(description = "Single spoken word with natural trailing punctuation if phrase ends"),
                        "startMs" to Schema.integer(description = "Word start time in milliseconds relative to this audio clip"),
                        "endMs" to Schema.integer(description = "Word end time in milliseconds relative to this audio clip")
                    )
                ),
                description = "Ordered list of spoken words with millisecond-level timestamps"
            )
        )
    )

    private val transliterationSchema = Schema.obj(
        properties = mapOf(
            "items" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "index" to Schema.integer(description = "0-based index matching input word"),
                        "roman" to Schema.string(description = "Natural Hinglish romanization (keep English words as English)")
                    )
                ),
                description = "1:1 Roman transliteration preserving every word index"
            )
        )
    )

    private val highlightSchema = Schema.obj(
        properties = mapOf(
            "indices" to Schema.array(
                items = Schema.integer(description = "0-based index of an impactful power word to visually highlight"),
                description = "Sparse list of key emotional, numeric, hook, or emphasis word indices (roughly 12-18% of words)"
            )
        )
    )

    private val transcriptionSystemInstruction = content {
        text(
            """
            You are a precision subtitle aligner for short-form vertical videos (Instagram Reels / YouTube Shorts).
            Rules:
            - Output ONLY actually spoken or sung words. Never invent words during instrumental breaks or silence.
            - Keep exact word boundaries and accurate millisecond timing within the given audio duration.
            - Preserve repeated lyrics, choruses, and filler emphasis words when actually audible.
            - Add clean sentence punctuation (., ?, !, ।) on phrase endings.
            - Do not merge multiple words into one entry; emit one word per object.
            """.trimIndent()
        )
    }

    private fun wordModelConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = wordListSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private fun transliterationConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = transliterationSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private fun highlightConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = highlightSchema
        maxOutputTokens = 2048
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private val primaryTranscriptModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = wordModelConfig(ThinkingLevel.LOW),
            systemInstruction = transcriptionSystemInstruction
        )
    }

    private val fallbackTranscriptModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = wordModelConfig(ThinkingLevel.MINIMAL),
            systemInstruction = transcriptionSystemInstruction
        )
    }

    private val primaryTranslitModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = transliterationConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackTranslitModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = transliterationConfig(ThinkingLevel.MINIMAL)
        )
    }

    private val primaryHighlightModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = highlightConfig(ThinkingLevel.MINIMAL)
        )
    }

    fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; falling back to flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back to flash-lite", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun transcribeAudioChunks(
        chunks: List<AudioChunk>,
        totalDurationMs: Long,
        options: TranscriptionOptions,
        onStageChanged: (TranscriptionStage, String) -> Unit
    ): List<Segment> {
        if (!isNetworkAvailable()) {
            throw IllegalStateException("No internet connection. Editing works offline, but transcription needs a connection.")
        }

        val allWords = mutableListOf<Word>()
        val hintSection = options.contextHint.trim().takeIf { it.isNotEmpty() }?.let {
            "\nContext / vocabulary hint (names, lyrics, slang): $it"
        }.orEmpty()

        chunks.forEachIndexed { idx, chunk ->
            currentCoroutineContext().ensureActive()
            val partSuffix = if (chunks.size > 1) " (${idx + 1}/${chunks.size})" else ""
            onStageChanged(
                TranscriptionStage.TRANSCRIBING,
                when (options.language) {
                    CaptionLanguage.HINDI -> "Transcribing Hindi audio$partSuffix…"
                    CaptionLanguage.HINGLISH -> "Step 1/2: Transcribing Hindi audio$partSuffix…"
                    CaptionLanguage.ENGLISH -> "Transcribing English audio$partSuffix…"
                }
            )

            val audioBytes = chunk.file.readBytes()
            if (audioBytes.size > 18 * 1024 * 1024) {
                throw IllegalStateException("Audio segment exceeds 18MB limit. Trim the video under 3 minutes.")
            }

            val promptText = when (options.language) {
                CaptionLanguage.ENGLISH -> """
                    Transcribe every spoken word in this audio clip accurately in English.
                    Clip duration is ${chunk.durationMs}ms. Emit word timestamps strictly within 0..${chunk.durationMs}.$hintSection
                """.trimIndent()

                CaptionLanguage.HINDI, CaptionLanguage.HINGLISH -> """
                    Transcribe every spoken word in this Hindi audio clip accurately in Devanagari script.
                    If any word is clearly spoken in English (code-switched Hinglish), write it accurately too.
                    Clip duration is ${chunk.durationMs}ms. Emit word timestamps strictly within 0..${chunk.durationMs}.
                    Do not translate Hindi into English.$hintSection
                """.trimIndent()
            }

            val requestContent = content {
                inlineData(audioBytes, chunk.mimeType)
                text(promptText)
            }

            val rawJson = runWithFallback(primaryTranscriptModel, fallbackTranscriptModel) { model ->
                val buffer = StringBuilder()
                model.generateContentStream(requestContent).collect { chunkResp ->
                    buffer.append(chunkResp.text.orEmpty())
                }
                buffer.toString()
            }

            if (rawJson.isNotBlank()) {
                val parsed = parseWordsJson(rawJson, chunk.durationMs, chunk.startOffsetMs)
                allWords.addAll(parsed)
            }
        }

        if (allWords.isEmpty()) {
            throw IllegalStateException("No speech detected in the audio track.")
        }

        // Smooth & repair timestamps (remove negative/overlapping artifacts, cap durations)
        var words = normalizeWordTimestamps(allWords, totalDurationMs)

        // Two-stage Hinglish: accurate Hindi Devanagari first, then batched 1:1 Roman transliteration
        if (options.language == CaptionLanguage.HINGLISH) {
            words = transliterateWordsBatched(words) { batchIdx, totalBatches ->
                val suffix = if (totalBatches > 1) " ($batchIdx/$totalBatches)" else ""
                onStageChanged(
                    TranscriptionStage.TRANSLITERATING,
                    "Step 2/2: Transliterating Hindi → Hinglish$suffix…"
                )
            }
        }

        // Optional AI Auto-Highlight for impactful power words
        if (options.autoHighlight && words.size >= 4) {
            onStageChanged(TranscriptionStage.ENHANCING, "Highlighting key emphasis words…")
            words = runCatching { applySmartAutoHighlights(words) }
                .onFailure { Log.w(TAG, "Auto-highlight skipped", it) }
                .getOrDefault(words)
        }

        onStageChanged(TranscriptionStage.SEGMENTING, "Building ${options.pacing.displayName.lowercase()} caption segments…")
        return buildSegments(words, options.pacing)
    }

    private suspend fun transliterateWordsBatched(
        hindiWords: List<Word>,
        onProgress: (Int, Int) -> Unit
    ): List<Word> {
        val batches = hindiWords.chunked(TRANSLIT_BATCH_SIZE)
        val result = mutableListOf<Word>()

        batches.forEachIndexed { bIdx, batch ->
            currentCoroutineContext().ensureActive()
            onProgress(bIdx + 1, batches.size)
            val indexedList = batch.mapIndexed { idx, w -> "$idx: ${w.text}" }.joinToString("\n")
            val prompt = """
                Transliterate each Hindi (Devanagari) word below into natural, creator-friendly Roman Hindi (Hinglish).
                Consistency rules:
                - "ख़्वाब" -> "khwab", "देखा" -> "dekha", "प्यार" -> "pyaar", "हज़ार" -> "hazaar"
                - "यह" -> "yeh", "वह" -> "woh", "में" -> "mein", "मैं" -> "main", "हूँ" -> "hoon", "है" -> "hai", "हैं" -> "hain"
                - "क्यों" -> "kyun", "नहीं" -> "nahin", "और" -> "aur", "हुए।" -> "hue."
                - Keep any already-English words unchanged in clean English spelling.
                - Preserve punctuation and EXACT 1:1 count and index. Do NOT translate meanings.
                Input:
                $indexedList
            """.trimIndent()

            val transliteratedBatch = runCatching {
                val rawJson = runWithFallback(primaryTranslitModel, fallbackTranslitModel) { model ->
                    val buffer = StringBuilder()
                    model.generateContentStream(prompt).collect { chunk ->
                        buffer.append(chunk.text.orEmpty())
                    }
                    buffer.toString()
                }
                if (rawJson.isBlank()) batch else {
                    val json = JSONObject(rawJson)
                    val items = json.optJSONArray("items")
                    if (items == null) batch else {
                        val map = mutableMapOf<Int, String>()
                        for (i in 0 until items.length()) {
                            val obj = items.optJSONObject(i) ?: continue
                            val idx = obj.optInt("index", -1)
                            val roman = obj.optString("roman", "").trim()
                            if (idx in batch.indices && roman.isNotEmpty()) {
                                map[idx] = roman.replace("।", ".")
                            }
                        }
                        batch.mapIndexed { idx, w ->
                            w.copy(text = map[idx] ?: w.text.replace("।", "."))
                        }
                    }
                }
            }.getOrDefault(batch)

            result.addAll(transliteratedBatch)
        }
        return result
    }

    private suspend fun applySmartAutoHighlights(words: List<Word>): List<Word> {
        val sample = words.take(200)
        val indexed = sample.mapIndexed { idx, w -> "$idx:${w.text}" }.joinToString(" ")
        val prompt = """
            Select the most visually impactful emphasis words (hooks, emotional words, numbers, punchlines)
            from this short-form video caption so creators can highlight them in yellow.
            Choose roughly 12-18% of words (never highlight stop words like the, is, ke, se, hai, mein, yeh, a, to).
            Words:
            $indexed
        """.trimIndent()

        val rawJson = withTimeout(15_000L) {
            val buffer = StringBuilder()
            primaryHighlightModel.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }
        if (rawJson.isBlank()) return words

        val arr = JSONObject(rawJson).optJSONArray("indices") ?: return words
        val highlightIndices = mutableSetOf<Int>()
        for (i in 0 until arr.length()) {
            val idx = arr.optInt(i, -1)
            if (idx in sample.indices) highlightIndices.add(idx)
        }

        val emphasisStyle = Style(
            fontFamily = "Poppins",
            size = 22f,
            bold = true,
            textColor = "#FFF5D547",
            outlineColor = "#FF000000",
            outlineWidth = 2.8f,
            shadow = true,
            animation = CaptionAnimation.POP_IN,
            animationDurationMs = 240L
        )

        return words.mapIndexed { idx, w ->
            if (idx in highlightIndices) w.copy(style = emphasisStyle) else w
        }
    }

    private fun parseWordsJson(jsonString: String, chunkDurationMs: Long, offsetMs: Long): List<Word> {
        val json = JSONObject(jsonString)
        val array = json.optJSONArray("words") ?: return emptyList()
        val parsed = mutableListOf<Word>()
        var lastEnd = 0L
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val text = obj.optString("text", "").trim()
            if (text.isEmpty()) continue
            var start = obj.optLong("startMs", lastEnd).coerceIn(0L, chunkDurationMs)
            var end = obj.optLong("endMs", start + 260L).coerceIn(start + 90L, chunkDurationMs.coerceAtLeast(start + 90L))
            parsed.add(
                Word(
                    id = UUID.randomUUID().toString(),
                    text = text,
                    start = offsetMs + start,
                    end = offsetMs + end
                )
            )
            lastEnd = end
        }
        return parsed
    }

    /**
     * Repairs monotonic timing, removes zero-gap duplicate hallucinations, and keeps
     * word durations visually crisp within the video length.
     */
    fun normalizeWordTimestamps(rawWords: List<Word>, totalDurationMs: Long): List<Word> {
        if (rawWords.isEmpty()) return emptyList()
        val sorted = rawWords.sortedBy { it.start }
        val maxDur = totalDurationMs.coerceAtLeast(1000L)
        val cleaned = mutableListOf<Word>()

        for (w in sorted) {
            val prev = cleaned.lastOrNull()
            // Drop immediate exact duplicate artifact overlapping < 60ms
            if (prev != null && prev.text.equals(w.text, ignoreCase = true) && w.start - prev.start < 60L) {
                continue
            }
            var start = w.start.coerceIn(0L, maxDur)
            if (prev != null && start < prev.start + 40L) {
                start = (prev.start + 40L).coerceAtMost(maxDur)
            }
            var end = w.end.coerceAtLeast(start + 90L)
            if (end - start > 2600L) {
                end = start + 1400L
            }
            end = end.coerceAtMost(maxDur).coerceAtLeast(start)
            // Trim tiny overlap with previous word cleanly
            if (prev != null && prev.end > start && start > prev.start + 90L) {
                cleaned[cleaned.lastIndex] = prev.copy(end = start)
            }
            cleaned.add(w.copy(start = start, end = end))
        }
        return cleaned
    }

    /**
     * Groups words into rhythm-aware caption segments using user-selected pacing,
     * breaking at natural pauses (>=400ms) and punctuation without leaving awkward orphans.
     */
    fun buildSegments(
        words: List<Word>,
        pacing: CaptionPacing = CaptionPacing.BALANCED
    ): List<Segment> {
        if (words.isEmpty()) return emptyList()
        val segments = mutableListOf<Segment>()
        val bucket = mutableListOf<Word>()

        fun flushBucket() {
            if (bucket.isEmpty()) return
            segments.add(
                Segment(
                    id = UUID.randomUUID().toString(),
                    start = bucket.first().start,
                    end = bucket.last().end.coerceAtLeast(bucket.first().start + 250L),
                    words = bucket.toList()
                )
            )
            bucket.clear()
        }

        words.forEachIndexed { idx, word ->
            bucket.add(word)
            val next = words.getOrNull(idx + 1)
            val remainingCount = words.size - idx - 1
            val endsSentence = word.text.endsWith(".") ||
                word.text.endsWith("?") ||
                word.text.endsWith("!") ||
                word.text.endsWith("।")
            val endsClause = word.text.endsWith(",") ||
                word.text.endsWith(";") ||
                word.text.endsWith("—")
            val pauseAfter = next != null && (next.start - word.end) >= 400L

            when {
                next == null -> flushBucket()
                bucket.size >= pacing.maxWords -> {
                    // Avoid leaving a single orphan word unless there is a long pause
                    if (remainingCount == 1 && !pauseAfter && !endsSentence) {
                        // Keep going so final word attaches nicely
                    } else {
                        flushBucket()
                    }
                }
                bucket.size >= pacing.minWords && (endsSentence || pauseAfter) -> flushBucket()
                bucket.size >= pacing.minWords && endsClause && remainingCount >= 2 -> flushBucket()
                pauseAfter && bucket.size >= 2 -> flushBucket()
            }
        }
        flushBucket()
        return segments
    }
}
