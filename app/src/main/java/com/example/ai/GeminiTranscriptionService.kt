package com.example.ai

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.example.data.model.CaptionLanguage
import com.example.data.model.Segment
import com.example.data.model.Word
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
import java.io.File
import java.util.UUID

private const val TAG = "GeminiTranscription"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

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
                        "text" to Schema.string(description = "Single spoken word"),
                        "startMs" to Schema.integer(description = "Word start time in milliseconds"),
                        "endMs" to Schema.integer(description = "Word end time in milliseconds")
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
                        "roman" to Schema.string(description = "Natural Hinglish romanization of the Hindi word")
                    )
                ),
                description = "1:1 Roman transliteration preserving every word index"
            )
        )
    )

    private fun wordModelConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = wordListSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun transliterationConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = transliterationSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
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

    suspend fun transcribeAudio(
        audioFile: File,
        mimeType: String,
        durationMs: Long,
        language: CaptionLanguage,
        onStageChanged: (TranscriptionStage, String) -> Unit
    ): List<Segment> {
        if (!isNetworkAvailable()) {
            throw IllegalStateException("No internet connection. Editing works offline, but transcription needs a connection.")
        }

        val audioBytes = audioFile.readBytes()
        if (audioBytes.size > 18 * 1024 * 1024) {
            throw IllegalStateException("Extracted audio exceeds 18MB limit. Trim the video under 3 minutes and retry.")
        }

        onStageChanged(
            TranscriptionStage.TRANSCRIBING,
            when (language) {
                CaptionLanguage.HINDI -> "Transcribing Hindi audio (Devanagari)…"
                CaptionLanguage.HINGLISH -> "Step 1/2: Transcribing Hindi audio…"
                CaptionLanguage.ENGLISH -> "Transcribing English audio…"
            }
        )

        val promptText = when (language) {
            CaptionLanguage.ENGLISH -> """
                Transcribe every spoken word in this audio accurately in English.
                Audio duration is approximately ${durationMs}ms.
                Return word-level timestamps (`startMs`, `endMs`) strictly ordered within 0..$durationMs.
                Include natural sentence punctuation (., ?, !) on sentence-ending words.
            """.trimIndent()

            CaptionLanguage.HINDI, CaptionLanguage.HINGLISH -> """
                Transcribe every spoken word in this Hindi audio accurately in Devanagari script.
                Audio duration is approximately ${durationMs}ms.
                Return word-level timestamps (`startMs`, `endMs`) strictly ordered within 0..$durationMs.
                Include natural punctuation (., ?, !, ।) on sentence-ending words.
                Do not translate to English and do not skip repeated lyrics or phrases.
            """.trimIndent()
        }

        val requestContent = content {
            inlineData(audioBytes, mimeType)
            text(promptText)
        }

        val rawJson = runWithFallback(primaryTranscriptModel, fallbackTranscriptModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(requestContent).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        if (rawJson.isBlank()) {
            throw IllegalStateException("Transcription returned an empty response.")
        }

        var words = parseWordsJson(rawJson, durationMs)
        if (words.isEmpty()) {
            throw IllegalStateException("No speech detected in the audio track.")
        }

        // Phase 1 requirement: For Hinglish, transcribe Hindi first, THEN transliterate to Roman
        // keeping exact word-level timestamps.
        if (language == CaptionLanguage.HINGLISH) {
            onStageChanged(
                TranscriptionStage.TRANSLITERATING,
                "Step 2/2: Transliterating Hindi to Roman Hinglish…"
            )
            words = transliterateWordsToHinglish(words)
        }

        onStageChanged(TranscriptionStage.SEGMENTING, "Organizing caption segments…")
        return buildSegments(words)
    }

    private suspend fun transliterateWordsToHinglish(hindiWords: List<Word>): List<Word> {
        val indexedList = hindiWords.mapIndexed { idx, w -> "$idx: ${w.text}" }.joinToString("\n")
        val prompt = """
            Transliterate each Hindi (Devanagari) word below into natural, conversational Roman Hindi (Hinglish) spelling.
            Examples: "ख़्वाब" -> "khwab", "देखा" -> "dekha", "प्यार" -> "pyaar", "हज़ार" -> "hazaar", "यह" -> "yeh", "में" -> "mein", "हैं" -> "hai", "हुए।" -> "hue."
            Preserve punctuation and exact 1:1 count and index. Do NOT translate meanings into English words.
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

        if (rawJson.isBlank()) {
            Log.w(TAG, "Transliteration returned empty JSON; keeping Devanagari words.")
            return hindiWords
        }

        val json = JSONObject(rawJson)
        val items = json.optJSONArray("items") ?: return hindiWords
        val map = mutableMapOf<Int, String>()
        for (i in 0 until items.length()) {
            val obj = items.optJSONObject(i) ?: continue
            val idx = obj.optInt("index", -1)
            val roman = obj.optString("roman", "").trim()
            if (idx in hindiWords.indices && roman.isNotEmpty()) {
                map[idx] = roman
            }
        }

        return hindiWords.mapIndexed { idx, word ->
            val transliterated = map[idx]?.replace("।", ".") ?: word.text
            word.copy(text = transliterated)
        }
    }

    private fun parseWordsJson(jsonString: String, durationMs: Long): List<Word> {
        val json = JSONObject(jsonString)
        val array = json.optJSONArray("words") ?: return emptyList()
        val parsed = mutableListOf<Word>()
        var lastEnd = 0L
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val text = obj.optString("text", "").trim()
            if (text.isEmpty()) continue
            var start = obj.optLong("startMs", lastEnd).coerceAtLeast(0L)
            var end = obj.optLong("endMs", start + 260L).coerceAtLeast(start + 80L)
            if (durationMs > 0L) {
                start = start.coerceAtMost(durationMs)
                end = end.coerceAtMost(durationMs).coerceAtLeast(start)
            }
            parsed.add(
                Word(
                    id = UUID.randomUUID().toString(),
                    text = text,
                    start = start,
                    end = end
                )
            )
            lastEnd = end
        }
        return parsed.sortedBy { it.start }
    }

    /**
     * Groups words into readable caption segments (~8-12 words), breaking naturally
     * at pauses (>450ms) and sentence-ending punctuation.
     */
    fun buildSegments(words: List<Word>): List<Segment> {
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
            val endsSentence = word.text.endsWith(".") ||
                word.text.endsWith("?") ||
                word.text.endsWith("!") ||
                word.text.endsWith("।")
            val pauseAfter = next != null && (next.start - word.end) >= 450L

            when {
                next == null -> flushBucket()
                bucket.size >= 12 -> flushBucket()
                bucket.size >= 6 && (endsSentence || pauseAfter) -> flushBucket()
                bucket.size >= 8 && endsSentence -> flushBucket()
                pauseAfter && bucket.size >= 4 -> flushBucket()
            }
        }
        flushBucket()
        return segments
    }
}
