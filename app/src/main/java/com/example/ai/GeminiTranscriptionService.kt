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
import com.google.firebase.FirebaseApp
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
private const val TRANSLIT_BATCH_SIZE = 60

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
    HIGHLIGHTING,
    SEGMENTING,
    COMPLETED,
    ERROR
}

class GeminiTranscriptionService(private val context: Context) {

    // Compact JSON keys (t=text, s=startMs, e=endMs) reduce output tokens by ~55%
    // so long clips never truncate on maxOutputTokens.
    private val wordListSchema = Schema.obj(
        properties = mapOf(
            "w" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "t" to Schema.string(description = "Single spoken word with natural punctuation"),
                        "s" to Schema.integer(description = "Start timestamp in ms relative to clip start"),
                        "e" to Schema.integer(description = "End timestamp in ms relative to clip start")
                    )
                ),
                description = "Ordered list of spoken words with millisecond timestamps"
            )
        )
    )

    private val transliterationSchema = Schema.obj(
        properties = mapOf(
            "i" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "k" to Schema.integer(description = "0-based word index"),
                        "r" to Schema.string(description = "Natural creator-style Hinglish romanization")
                    )
                ),
                description = "Exact 1:1 transliteration list preserving every index"
            )
        )
    )

    private val highlightSchema = Schema.obj(
        properties = mapOf(
            "picks" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "id" to Schema.string(description = "Exact word id from input"),
                        "color" to Schema.string(description = "Hex color (#FFF5D547, #FF34D399, #FF38BDF8, or #FFFF5A5F)")
                    )
                ),
                description = "Key emotional, hook, or emphasis words (around 10-18% of words)"
            )
        )
    )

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
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private val primaryTranscriptModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = wordModelConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackTranscriptModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = wordModelConfig(ThinkingLevel.MINIMAL)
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
            modelName = "gemini-4-hydrogen",
            generationConfig = highlightConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackHighlightModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = highlightConfig(ThinkingLevel.MINIMAL)
        )
    }

    private fun ensureFirebaseInitialized() {
        if (FirebaseApp.getApps(context).isEmpty()) {
            val initialized = FirebaseApp.initializeApp(context)
            if (initialized == null || FirebaseApp.getApps(context).isEmpty()) {
                throw IllegalStateException(
                    "Firebase config (app/google-services.json) is missing in this APK build. " +
                        "Please upload app/google-services.json to your GitHub repo and rebuild the APK."
                )
            }
        }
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
        onStageChanged: (TranscriptionStage, String, Float) -> Unit
    ): List<Segment> {
        if (!isNetworkAvailable()) {
            throw IllegalStateException("No internet connection. Editing works offline, but transcription needs a connection.")
        }
        ensureFirebaseInitialized()
        if (chunks.isEmpty()) {
            throw IllegalStateException("No audio clips were extracted for transcription.")
        }

        val language = options.language
        val allWords = mutableListOf<Word>()
        val totalChunks = chunks.size

        chunks.forEachIndexed { idx, chunk ->
            currentCoroutineContext().ensureActive()
            val audioBytes = chunk.file.readBytes()
            if (audioBytes.size > 18 * 1024 * 1024) {
                throw IllegalStateException("Audio chunk exceeds 18MB limit. Trim the video and retry.")
            }

            val baseProgress = 0.12f + (idx.toFloat() / totalChunks) * (if (language == CaptionLanguage.HINGLISH) 0.48f else 0.68f)
            val chunkLabel = if (totalChunks > 1) " (${idx + 1}/$totalChunks)" else ""
            onStageChanged(
                TranscriptionStage.TRANSCRIBING,
                when (language) {
                    CaptionLanguage.HINDI -> "Transcribing Hindi (Devanagari)$chunkLabel…"
                    CaptionLanguage.HINGLISH -> "Step 1/2: Transcribing Hindi audio$chunkLabel…"
                    CaptionLanguage.ENGLISH -> "Transcribing English audio$chunkLabel…"
                },
                baseProgress
            )

            val promptText = buildTranscriptionPrompt(language, chunk.durationMs, options.contextHint)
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
                allWords.addAll(parseWordsJson(rawJson, chunk.durationMs, chunk.offsetMs))
            }
        }

        var words = sanitizeTimestamps(allWords, totalDurationMs)
        if (words.isEmpty()) {
            throw IllegalStateException("No speech detected in the audio track.")
        }

        if (language == CaptionLanguage.HINGLISH) {
            words = transliterateInBatches(words, options.contextHint) { batchIdx, totalBatches ->
                val p = 0.60f + ((batchIdx + 1).toFloat() / totalBatches) * 0.24f
                val label = if (totalBatches > 1) " (${batchIdx + 1}/$totalBatches)" else ""
                onStageChanged(
                    TranscriptionStage.TRANSLITERATING,
                    "Step 2/2: Transliterating to Hinglish$label…",
                    p
                )
            }
        }

        onStageChanged(TranscriptionStage.SEGMENTING, "Balancing ${options.pacing.displayName.lowercase()} segments…", 0.88f)
        var segments = buildSegments(words, options.pacing)

        if (options.autoHighlight && segments.isNotEmpty()) {
            onStageChanged(TranscriptionStage.HIGHLIGHTING, "Highlighting key emphasis words…", 0.94f)
            segments = runCatching { applyAiEmphasisHighlights(segments, Style()) }
                .getOrElse { err ->
                    Log.w(TAG, "Auto-highlight skipped after error", err)
                    segments
                }
        }

        onStageChanged(TranscriptionStage.COMPLETED, "Ready!", 1f)
        return segments
    }

    private fun buildTranscriptionPrompt(
        language: CaptionLanguage,
        clipDurationMs: Long,
        contextHint: String
    ): String {
        val hintBlock = contextHint.trim().takeIf { it.isNotEmpty() }?.let {
            "\nContext / vocabulary hint (use exact spellings when heard): $it"
        }.orEmpty()

        return when (language) {
            CaptionLanguage.ENGLISH -> """
                Transcribe every spoken word in this audio accurately in English.
                Clip duration is ${clipDurationMs}ms.$hintBlock
                Output compact JSON with key "w" containing objects { "t": word, "s": startMs, "e": endMs }.
                Rules:
                - Timestamps s and e must be strictly ordered integers within 0..$clipDurationMs and match actual speech onset/offset closely.
                - Keep natural punctuation (., ?, !, ,) attached to words.
                - Do NOT merge multiple words into one entry. Do NOT skip repeated lyrics or emphasis words.
            """.trimIndent()

            CaptionLanguage.HINDI, CaptionLanguage.HINGLISH -> """
                Transcribe every spoken word in this audio accurately.
                This audio may be pure Hindi or natural Hindi-English code-mixing.
                Write Hindi words in Devanagari script and clearly spoken English words faithfully as spoken.
                Clip duration is ${clipDurationMs}ms.$hintBlock
                Output compact JSON with key "w" containing objects { "t": word, "s": startMs, "e": endMs }.
                Rules:
                - Timestamps s and e must be strictly ordered integers within 0..$clipDurationMs and match actual speech onset/offset closely.
                - Include natural sentence/clause punctuation (., ?, !, ।, ,) attached to the word.
                - Do NOT translate meanings into English. Do NOT skip repeated lyrics, hook lines, or phrases.
                - Every spoken word must be its own item in "w".
            """.trimIndent()
        }
    }

    private suspend fun transliterateInBatches(
        hindiWords: List<Word>,
        contextHint: String,
        onBatchProgress: (Int, Int) -> Unit
    ): List<Word> {
        val batches = hindiWords.chunked(TRANSLIT_BATCH_SIZE)
        val result = ArrayList<Word>(hindiWords.size)
        batches.forEachIndexed { batchIdx, batch ->
            currentCoroutineContext().ensureActive()
            onBatchProgress(batchIdx, batches.size)
            val converted = runCatching { transliterateBatch(batch, contextHint) }
                .getOrElse { err ->
                    Log.w(TAG, "Transliteration batch $batchIdx failed; keeping original text", err)
                    batch
                }
            result.addAll(converted)
        }
        return result
    }

    private suspend fun transliterateBatch(batch: List<Word>, contextHint: String): List<Word> {
        val hintBlock = contextHint.trim().takeIf { it.isNotEmpty() }?.let {
            "\nContext / proper noun hint: $it"
        }.orEmpty()
        val indexedList = batch.mapIndexed { idx, w -> "$idx: ${w.text}" }.joinToString("\n")
        val prompt = """
            Transliterate each word below into natural, conversational Roman Hindi (Hinglish) as used by top Indian creators on Instagram Reels/YouTube Shorts.$hintBlock
            Rules:
            - Output JSON {"i": [{"k": index, "r": romanWord}, ...]} matching EVERY index 0..${batch.lastIndex} exactly 1:1.
            - Natural spellings: "ख़्वाब"->"khwab", "देखा"->"dekha", "प्यार"->"pyaar", "हज़ार"->"hazaar", "यह"/"ये"->"yeh", "में"->"mein", "मैं"->"main", "है"->"hai", "हैं"->"hain", "नहीं"->"nahi", "हुए।"->"hue.", "तो"->"toh", "और"->"aur", "दिल"->"dil".
            - Keep English loanwords in clean standard English spelling (e.g. "वीडियो"->"video", "म्यूजिक"->"music", "लव"->"love").
            - Convert Hindi danda "।" to ".", preserve ?, !, , punctuation.
            - Do NOT translate Hindi words into English meanings.
            Input:
            $indexedList
        """.trimIndent()

        val rawJson = runWithFallback(primaryTranslitModel, fallbackTranslitModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        if (rawJson.isBlank()) return batch
        val json = JSONObject(rawJson)
        val items = json.optJSONArray("i") ?: return batch
        val map = mutableMapOf<Int, String>()
        for (i in 0 until items.length()) {
            val obj = items.optJSONObject(i) ?: continue
            val idx = obj.optInt("k", -1)
            val roman = obj.optString("r", "").trim()
            if (idx in batch.indices && roman.isNotEmpty()) {
                map[idx] = roman.replace("।", ".")
            }
        }
        return batch.mapIndexed { idx, w ->
            val updated = map[idx]
            if (!updated.isNullOrBlank()) w.copy(text = updated) else w
        }
    }

    suspend fun applyAiEmphasisHighlights(
        segments: List<Segment>,
        baseGlobalStyle: Style
    ): List<Segment> {
        if (!isNetworkAvailable()) {
            throw IllegalStateException("No internet connection for AI auto-highlighting.")
        }
        ensureFirebaseInitialized()
        val flatWords = segments.flatMap { it.words }
        if (flatWords.isEmpty()) return segments

        val sampleLines = flatWords.take(260).joinToString("\n") { "${it.id}|${it.visibleText}" }
        val prompt = """
            You are a short-form video editor choosing emphasis words for viral vertical captions (like Instagram Edits).
            From the word list (format: id|word), pick ONLY the strongest emotional, hook, action, or punchline words (roughly 12-18% of words).
            Do NOT pick filler words (the, is, a, hai, ke, se, ko, yeh, toh, mein, aur).
            Assign one high-contrast accent hex color per pick from:
            - #FFF5D547 (warm yellow — main hooks & power words)
            - #FF34D399 (mint green — positive/success/growth)
            - #FF38BDF8 (sky blue — clarity/info/numbers)
            - #FFFF5A5F (coral red — urgency/emotion/contrast)
            Input:
            $sampleLines
        """.trimIndent()

        val rawJson = runWithFallback(primaryHighlightModel, fallbackHighlightModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        if (rawJson.isBlank()) return segments
        val picks = JSONObject(rawJson).optJSONArray("picks") ?: return segments
        val highlightMap = mutableMapOf<String, String>()
        val allowedColors = setOf("#FFF5D547", "#FF34D399", "#FF38BDF8", "#FFFF5A5F")
        for (i in 0 until picks.length()) {
            val obj = picks.optJSONObject(i) ?: continue
            val id = obj.optString("id", "").trim()
            val color = obj.optString("color", "#FFF5D547").trim().uppercase()
            if (id.isNotEmpty()) {
                highlightMap[id] = if (color in allowedColors) color else "#FFF5D547"
            }
        }
        if (highlightMap.isEmpty()) return segments

        return segments.map { seg ->
            seg.copy(
                words = seg.words.map { w ->
                    val col = highlightMap[w.id]
                    if (col != null) {
                        w.copy(
                            style = baseGlobalStyle.copy(
                                size = (baseGlobalStyle.size * 1.18f).coerceAtMost(40f),
                                bold = true,
                                textColor = col,
                                glow = true,
                                animation = CaptionAnimation.POP_IN
                            )
                        )
                    } else w
                }
            )
        }
    }

    private fun parseWordsJson(
        jsonString: String,
        chunkDurationMs: Long,
        offsetMs: Long
    ): List<Word> {
        val json = JSONObject(jsonString)
        val array = json.optJSONArray("w") ?: json.optJSONArray("words") ?: return emptyList()
        val parsed = mutableListOf<Word>()
        var lastEnd = 0L
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val text = (if (obj.has("t")) obj.optString("t") else obj.optString("text")).trim()
            if (text.isEmpty()) continue
            var start = (if (obj.has("s")) obj.optLong("s", lastEnd) else obj.optLong("startMs", lastEnd))
                .coerceAtLeast(0L)
            var end = (if (obj.has("e")) obj.optLong("e", start + 240L) else obj.optLong("endMs", start + 240L))
                .coerceAtLeast(start + 70L)

            if (chunkDurationMs > 0L) {
                start = start.coerceAtMost(chunkDurationMs)
                end = end.coerceAtMost(chunkDurationMs).coerceAtLeast(start)
            }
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

    fun sanitizeTimestamps(rawWords: List<Word>, totalDurationMs: Long): List<Word> {
        if (rawWords.isEmpty()) return emptyList()
        val sorted = rawWords.sortedWith(compareBy<Word> { it.start }.thenBy { it.end })
        val out = ArrayList<Word>(sorted.size)
        val cap = if (totalDurationMs > 0L) totalDurationMs else Long.MAX_VALUE

        for (word in sorted) {
            val cleanText = word.text.trim()
            if (cleanText.isEmpty()) continue

            val prev = out.lastOrNull()
            if (prev != null &&
                prev.text.equals(cleanText, ignoreCase = true) &&
                (word.start - prev.start) in 0..180L
            ) {
                continue
            }

            var start = word.start.coerceIn(0L, cap)
            var end = word.end.coerceIn(start + 80L, cap.coerceAtLeast(start + 80L))

            if (prev != null && start < prev.end) {
                val midpoint = ((prev.start + prev.end + start) / 3L).coerceAtLeast(prev.start + 60L)
                if (prev.end - start <= 320L && midpoint > prev.start + 60L) {
                    out[out.lastIndex] = prev.copy(end = midpoint)
                    start = midpoint
                } else {
                    start = prev.end
                }
                end = end.coerceAtLeast(start + 80L).coerceAtMost(cap.coerceAtLeast(start + 80L))
            }

            out.add(word.copy(text = cleanText, start = start, end = end))
        }
        return out
    }

    fun buildSegments(
        words: List<Word>,
        pacing: CaptionPacing = CaptionPacing.BALANCED
    ): List<Segment> {
        if (words.isEmpty()) return emptyList()
        val maxChars = when (pacing) {
            CaptionPacing.PUNCHY -> 28
            CaptionPacing.BALANCED -> 42
            CaptionPacing.FULL -> 56
        }
        val segments = mutableListOf<Segment>()
        val bucket = mutableListOf<Word>()
        var charCount = 0

        fun flushBucket() {
            if (bucket.isEmpty()) return
            segments.add(
                Segment(
                    id = UUID.randomUUID().toString(),
                    start = bucket.first().start,
                    end = bucket.last().end.coerceAtLeast(bucket.first().start + 220L),
                    words = bucket.toList()
                )
            )
            bucket.clear()
            charCount = 0
        }

        words.forEachIndexed { idx, word ->
            val next = words.getOrNull(idx + 1)
            val projectedChars = charCount + word.visibleText.length + (if (bucket.isEmpty()) 0 else 1)

            if (bucket.size >= pacing.maxWords || (bucket.size >= pacing.minWords && projectedChars > maxChars + 6)) {
                flushBucket()
            }

            bucket.add(word)
            charCount += word.visibleText.length + (if (bucket.size == 1) 0 else 1)

            val endsSentence = word.text.endsWith(".") ||
                word.text.endsWith("?") ||
                word.text.endsWith("!") ||
                word.text.endsWith("।")
            val endsClause = word.text.endsWith(",") ||
                word.text.endsWith(";") ||
                word.text.endsWith(":") ||
                word.text.endsWith("—")
            val pauseAfter = next != null && (next.start - word.end) >= 380L
            val strongPause = next != null && (next.start - word.end) >= 650L

            when {
                next == null -> flushBucket()
                strongPause -> flushBucket()
                bucket.size >= pacing.maxWords -> flushBucket()
                endsSentence && bucket.size >= 2 -> flushBucket()
                endsClause && bucket.size >= pacing.minWords -> flushBucket()
                pauseAfter && bucket.size >= pacing.minWords -> flushBucket()
                charCount >= maxChars && bucket.size >= pacing.minWords -> flushBucket()
            }
        }
        flushBucket()
        return segments
    }
}
