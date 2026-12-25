package com.example.ui.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.GeminiTranscriptionService
import com.example.ai.TranscriptionStage
import com.example.data.local.CapEditDatabase
import com.example.data.local.CapEditRepository
import com.example.data.model.CaptionAnimation
import com.example.data.model.CaptionKeyframe
import com.example.data.model.CaptionLanguage
import com.example.data.model.CaptionPacing
import com.example.data.model.CaptionPosition
import com.example.data.model.CustomFont
import com.example.data.model.CustomSwatch
import com.example.data.model.EasingCurve
import com.example.data.model.EditorMode
import com.example.data.model.EditorSnapshot
import com.example.data.model.ExportFormat
import com.example.data.model.HighlightPreset
import com.example.data.model.Project
import com.example.data.model.Segment
import com.example.data.model.Style
import com.example.data.model.TranscriptionOptions
import com.example.data.model.Word
import com.example.data.model.evaluateKeyframes
import com.example.data.model.mergeStyleIntoWord
import com.example.data.model.normalizeRotationDeg
import com.example.data.model.sanitizeSegmentTimings
import com.example.media.AssParser
import com.example.media.AudioChunk
import com.example.media.AudioExtractor
import com.example.media.CaptionExporter
import com.example.media.DemoVideoGenerator
import com.example.media.ExportForegroundService
import com.example.media.ExportResult
import com.example.media.ExternalAiApp
import com.example.media.FontManager
import com.example.media.SmartShareHelper
import com.example.media.SrtParser
import com.example.media.VideoMetadata
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

private const val TAG = "CapEditViewModel"
private const val MAX_UNDO_STEPS = 50

sealed interface AppScreen {
    data object Home : AppScreen
    data object Processing : AppScreen
    data object Editor : AppScreen
}

enum class ImportLaunchMode {
    AI_EDIT,
    MANUAL_EDIT
}

data class PendingImport(
    val metadata: VideoMetadata,
    val options: TranscriptionOptions = TranscriptionOptions()
)

data class TranscriptionUiState(
    val stage: TranscriptionStage = TranscriptionStage.IDLE,
    val message: String = "",
    val progress: Float = 0f,
    val error: String? = null,
    val projectTitle: String = "",
    val durationMs: Long = 0L,
    val options: TranscriptionOptions = TranscriptionOptions()
)

data class ExportUiState(
    val isExporting: Boolean = false,
    val format: ExportFormat = ExportFormat.BURNED_MP4,
    val progress: Float = 0f,
    val message: String = "",
    val result: ExportResult? = null,
    val error: String? = null
)

data class BackupUiState(
    val isWorking: Boolean = false,
    val lastExportedUri: Uri? = null,
    val statusMessage: String? = null,
    val isError: Boolean = false
)

data class SmartShareUiState(
    val isSheetVisible: Boolean = false,
    val isForPendingImport: Boolean = false,
    val isPreparingShare: Boolean = false,
    val shareStatusMessage: String? = null,
    val awaitingReturnFromShare: Boolean = false,
    val detectedClipboardSrt: String? = null,
    val detectedClipboardCueCount: Int = 0,
    val showClipboardAutoBanner: Boolean = false
)

data class DemoUiState(
    val isGenerating: Boolean = false,
    val progress: Float = 0f,
    val message: String = "",
    val error: String? = null
)

class CapEditViewModel(application: Application) : AndroidViewModel(application) {
    private val context = application.applicationContext
    private val dao = CapEditDatabase.getInstance(context).capEditDao()
    private val repository = CapEditRepository(context, dao)
    private val transcriptionService = GeminiTranscriptionService(context)

    val projects: StateFlow<List<Project>> = repository.projects
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val swatches: StateFlow<List<CustomSwatch>> = repository.swatches
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val fonts: StateFlow<List<CustomFont>> = repository.fonts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), FontManager.bundledFonts)

    val highlightPresets: StateFlow<List<HighlightPreset>> = repository.highlightPresets

    private val _backupState = MutableStateFlow(BackupUiState())
    val backupState: StateFlow<BackupUiState> = _backupState.asStateFlow()

    private val _smartShareState = MutableStateFlow(SmartShareUiState())
    val smartShareState: StateFlow<SmartShareUiState> = _smartShareState.asStateFlow()

    private val _demoState = MutableStateFlow(DemoUiState())
    val demoState: StateFlow<DemoUiState> = _demoState.asStateFlow()

    private var demoJob: Job? = null
    private var lastHandledClipboardHash: Int? = null
    private var lastCopiedPromptHash: Int? = null

    private val _screen = MutableStateFlow<AppScreen>(AppScreen.Home)
    val screen: StateFlow<AppScreen> = _screen.asStateFlow()

    private val _pendingImport = MutableStateFlow<PendingImport?>(null)
    val pendingImport: StateFlow<PendingImport?> = _pendingImport.asStateFlow()

    private val _currentProject = MutableStateFlow<Project?>(null)
    val currentProject: StateFlow<Project?> = _currentProject.asStateFlow()

    private val _editorMode = MutableStateFlow(EditorMode.EDIT)
    val editorMode: StateFlow<EditorMode> = _editorMode.asStateFlow()

    private val _selectedWordIds = MutableStateFlow<Set<String>>(emptySet())
    val selectedWordIds: StateFlow<Set<String>> = _selectedWordIds.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _playbackMs = MutableStateFlow(0L)
    val playbackMs: StateFlow<Long> = _playbackMs.asStateFlow()

    private val _seekRequestMs = MutableStateFlow<Long?>(null)
    val seekRequestMs: StateFlow<Long?> = _seekRequestMs.asStateFlow()

    private val _isFullscreen = MutableStateFlow(false)
    val isFullscreen: StateFlow<Boolean> = _isFullscreen.asStateFlow()

    private val _transcriptionState = MutableStateFlow(TranscriptionUiState())
    val transcriptionState: StateFlow<TranscriptionUiState> = _transcriptionState.asStateFlow()

    val exportState: StateFlow<ExportUiState> = ExportForegroundService.exportState

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val _eyedropperFrame = MutableStateFlow<Bitmap?>(null)
    val eyedropperFrame: StateFlow<Bitmap?> = _eyedropperFrame.asStateFlow()

    private val undoStack = ArrayDeque<EditorSnapshot>()
    private val redoStack = ArrayDeque<EditorSnapshot>()

    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()

    private val _canRedo = MutableStateFlow(false)
    val canRedo: StateFlow<Boolean> = _canRedo.asStateFlow()

    private val _previewStopAtMs = MutableStateFlow<Long?>(null)
    val previewStopAtMs: StateFlow<Long?> = _previewStopAtMs.asStateFlow()

    private var autosaveJob: Job? = null
    private var transcriptionJob: Job? = null
    private var activeVideoMetaForRetry: VideoMetadata? = null
    private var activeExistingProjectForRetranscribe: Project? = null
    private var pendingLaunchMode: ImportLaunchMode = ImportLaunchMode.AI_EDIT

    init {
        viewModelScope.launch {
            val currentSwatches = repository.swatches.first()
            repository.seedDefaultSwatchesIfEmpty(currentSwatches)
            val currentFonts = repository.fonts.first()
            FontManager.preloadCustomFonts(currentFonts)
            repository.loadHighlightPresets()
        }
    }

    fun consumeToast() {
        _toastMessage.value = null
    }

    fun showToast(message: String) {
        _toastMessage.value = message
    }

    // ---- Import & Project Management ----

    fun setImportLaunchMode(mode: ImportLaunchMode) {
        pendingLaunchMode = mode
    }

    fun onVideoSelected(uri: Uri) {
        val launchMode = pendingLaunchMode
        pendingLaunchMode = ImportLaunchMode.AI_EDIT
        viewModelScope.launch {
            _toastMessage.value = "Importing video…"
            val result = AudioExtractor.importVideoToAppStorage(context, uri)
            result.onSuccess { meta ->
                _toastMessage.value = null
                if (launchMode == ImportLaunchMode.MANUAL_EDIT) {
                    val starterProject = Project(
                        title = meta.title,
                        videoPath = meta.localFile.absolutePath,
                        durationMs = meta.durationMs,
                        language = CaptionLanguage.HINGLISH,
                        segments = emptyList()
                    )
                    repository.saveProject(starterProject)
                    openProject(starterProject)
                    _toastMessage.value = "Manual editor ready — tap Captions or import .SRT / .ASS"
                } else {
                    _pendingImport.value = PendingImport(metadata = meta)
                }
            }.onFailure { err ->
                _toastMessage.value = err.localizedMessage ?: "Failed to import video."
            }
        }
    }

    fun dismissPendingImport() {
        _pendingImport.value = null
        _smartShareState.update {
            it.copy(
                isForPendingImport = false,
                awaitingReturnFromShare = false,
                isPreparingShare = false
            )
        }
    }

    fun updatePendingOptions(transform: (TranscriptionOptions) -> TranscriptionOptions) {
        _pendingImport.update { current ->
            current?.copy(options = transform(current.options))
        }
    }

    fun startAutoCaptionsForPendingImport() {
        val pending = _pendingImport.value ?: return
        _pendingImport.value = null
        activeVideoMetaForRetry = pending.metadata
        activeExistingProjectForRetranscribe = null
        launchTranscription(pending.metadata, pending.options, existingProject = null)
    }

    fun createProjectWithoutCaptions() {
        val pending = _pendingImport.value ?: return
        _pendingImport.value = null
        val starterProject = Project(
            title = pending.metadata.title,
            videoPath = pending.metadata.localFile.absolutePath,
            durationMs = pending.metadata.durationMs,
            language = pending.options.language,
            segments = emptyList()
        )
        viewModelScope.launch {
            repository.saveProject(starterProject)
            openProject(starterProject)
        }
    }

    private fun readDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull()
    }

    private data class ParsedSubtitleBundle(
        val segments: List<Segment>,
        val repairedCount: Int,
        val isAss: Boolean,
        val stylesImported: Int = 0,
        val detectedGlobalStyle: Style? = null
    )

    private fun parseSubtitleContent(
        rawContent: String,
        fileName: String?,
        maxDurationMs: Long,
        baseStyle: Style,
        defaultAnimation: CaptionAnimation
    ): ParsedSubtitleBundle {
        val cleanedRaw = SmartShareHelper.extractSubtitleBlock(rawContent)
        return if (AssParser.isAssFormat(cleanedRaw, fileName)) {
            val ass = AssParser.parse(
                rawContent = cleanedRaw,
                maxDurationMs = maxDurationMs,
                baseStyle = baseStyle,
                defaultAnimation = defaultAnimation
            )
            ParsedSubtitleBundle(
                segments = ass.segments,
                repairedCount = ass.repairedCount,
                isAss = true,
                stylesImported = ass.stylesImported,
                detectedGlobalStyle = ass.detectedGlobalStyle
            )
        } else {
            val srt = SrtParser.parse(
                rawContent = cleanedRaw,
                maxDurationMs = maxDurationMs,
                baseStyle = baseStyle,
                defaultAnimation = defaultAnimation
            )
            ParsedSubtitleBundle(
                segments = srt.segments,
                repairedCount = srt.repairedCount,
                isAss = false
            )
        }
    }

    private fun parseSubtitleUri(
        uri: Uri,
        maxDurationMs: Long,
        baseStyle: Style,
        defaultAnimation: CaptionAnimation
    ): ParsedSubtitleBundle {
        val fileName = readDisplayName(uri)
        val raw = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
            it.readText()
        } ?: error("Could not read subtitle file.")

        return parseSubtitleContent(
            rawContent = raw,
            fileName = fileName,
            maxDurationMs = maxDurationMs,
            baseStyle = baseStyle,
            defaultAnimation = defaultAnimation
        )
    }

    fun openSmartShareForPendingImport() {
        if (_pendingImport.value == null) return
        _smartShareState.update {
            it.copy(
                isSheetVisible = true,
                isForPendingImport = true,
                shareStatusMessage = null
            )
        }
        refreshClipboardSubtitleOffer(showGlobalBanner = false)
    }

    fun openSmartShareForCurrentProject() {
        val hasTarget = _currentProject.value != null || activeVideoMetaForRetry != null
        if (!hasTarget) return
        _isPlaying.value = false
        _smartShareState.update {
            it.copy(
                isSheetVisible = true,
                isForPendingImport = _currentProject.value == null && activeVideoMetaForRetry != null,
                shareStatusMessage = null
            )
        }
        refreshClipboardSubtitleOffer(showGlobalBanner = false)
    }

    fun openSmartShareFromFailureScreen() {
        if (activeExistingProjectForRetranscribe != null || activeVideoMetaForRetry != null) {
            _smartShareState.update {
                it.copy(
                    isSheetVisible = true,
                    isForPendingImport = activeExistingProjectForRetranscribe == null,
                    shareStatusMessage = null
                )
            }
            refreshClipboardSubtitleOffer(showGlobalBanner = false)
        }
    }

    fun dismissSmartShareSheet() {
        _smartShareState.update {
            it.copy(
                isSheetVisible = false,
                isPreparingShare = false
            )
        }
    }

    fun dismissClipboardAutoBanner() {
        val currentHash = _smartShareState.value.detectedClipboardSrt?.hashCode()
        if (currentHash != null) {
            lastHandledClipboardHash = currentHash
        }
        _smartShareState.update {
            it.copy(showClipboardAutoBanner = false)
        }
    }

    fun copySmartSharePromptOnly(options: TranscriptionOptions) {
        val durationMs = activeSmartShareDurationMs()
        val prompt = SmartShareHelper.buildSrtPrompt(
            language = options.language,
            pacing = options.pacing,
            durationMs = durationMs,
            contextHint = options.contextHint
        )
        val ok = SmartShareHelper.copyTextToClipboard(context, "CapEdit SRT Prompt", prompt)
        if (ok) {
            lastCopiedPromptHash = prompt.hashCode()
            _smartShareState.update {
                it.copy(shareStatusMessage = "Prompt copied! Paste it into Gemini, ChatGPT or Claude.")
            }
            _toastMessage.value = "SRT prompt copied"
        } else {
            _toastMessage.value = "Could not access clipboard."
        }
    }

    fun shareClipToExternalAi(
        activityContext: android.content.Context,
        targetApp: ExternalAiApp?,
        sendVideoInstead: Boolean,
        options: TranscriptionOptions
    ) {
        val target = resolveSmartShareTarget() ?: run {
            _toastMessage.value = "No video selected to share."
            return
        }
        val (videoPath, durationMs, title) = target
        if (_smartShareState.value.isPreparingShare) return

        viewModelScope.launch {
            _smartShareState.update {
                it.copy(
                    isPreparingShare = true,
                    shareStatusMessage = if (sendVideoInstead) "Preparing video clip…" else "Extracting audio clip…"
                )
            }

            val prompt = SmartShareHelper.buildSrtPrompt(
                language = options.language,
                pacing = options.pacing,
                durationMs = durationMs,
                contextHint = options.contextHint
            )

            val mediaResult: Result<Pair<File, String>> = if (sendVideoInstead) {
                val videoFile = File(videoPath)
                if (videoFile.exists()) {
                    Result.success(videoFile to "video/mp4")
                } else {
                    Result.failure(IllegalStateException("Video file is missing from app storage."))
                }
            } else {
                AudioExtractor.extractSingleAudioFile(
                    context = context,
                    videoPath = videoPath,
                    totalDurationMs = durationMs,
                    baseName = title
                )
            }

            mediaResult.onSuccess { (file, mimeType) ->
                lastCopiedPromptHash = prompt.hashCode()
                val launched = SmartShareHelper.shareMediaWithPrompt(
                    context = activityContext,
                    file = file,
                    mimeType = mimeType,
                    prompt = prompt,
                    targetApp = targetApp
                )
                val appLabel = targetApp?.displayName ?: "your AI app"
                _smartShareState.update {
                    it.copy(
                        isPreparingShare = false,
                        awaitingReturnFromShare = launched,
                        shareStatusMessage = if (launched) {
                            "Prompt copied! Paste & send in $appLabel, copy the SRT reply, then return here."
                        } else {
                            "Could not open share sheet. Try copying the prompt manually."
                        }
                    )
                }
                if (launched) {
                    _toastMessage.value = "Prompt copied — paste & send in $appLabel"
                }
            }.onFailure { err ->
                _smartShareState.update {
                    it.copy(
                        isPreparingShare = false,
                        shareStatusMessage = err.localizedMessage ?: "Could not prepare clip. Try Video (.mp4) mode."
                    )
                }
            }
        }
    }

    fun onAppRegainedFocus() {
        val hasActiveContext = _pendingImport.value != null ||
            _currentProject.value != null ||
            _screen.value == AppScreen.Processing
        if (!hasActiveContext) return
        val shouldShowBanner = _smartShareState.value.awaitingReturnFromShare || _smartShareState.value.isSheetVisible
        refreshClipboardSubtitleOffer(showGlobalBanner = shouldShowBanner || hasActiveContext)
    }

    fun refreshClipboardSubtitleOffer(showGlobalBanner: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            val clipText = SmartShareHelper.readClipboardText(context) ?: return@launch
            val clipHash = clipText.hashCode()
            if (clipHash == lastCopiedPromptHash) return@launch
            if (!SmartShareHelper.looksLikeSubtitleText(clipText)) return@launch

            val cueCount = SmartShareHelper.countDetectedCues(clipText)
            if (cueCount <= 0) return@launch

            val isAlreadyDismissed = (clipHash == lastHandledClipboardHash)
            _smartShareState.update {
                it.copy(
                    detectedClipboardSrt = clipText,
                    detectedClipboardCueCount = cueCount,
                    showClipboardAutoBanner = showGlobalBanner && !isAlreadyDismissed && !it.isSheetVisible
                )
            }
        }
    }

    fun applySmartShareSubtitleText(rawText: String) {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) {
            _toastMessage.value = "Paste an SRT or ASS reply first."
            return
        }

        val currentProj = _currentProject.value
        val pending = _pendingImport.value
        val retryExisting = activeExistingProjectForRetranscribe
        val retryMeta = activeVideoMetaForRetry
        val isFromPendingOrFailure = (_smartShareState.value.isForPendingImport && (pending != null || _screen.value == AppScreen.Processing)) ||
            (currentProj == null && (pending != null || retryMeta != null))

        viewModelScope.launch {
            val durationMs = when {
                !isFromPendingOrFailure && currentProj != null -> currentProj.durationMs
                pending != null -> pending.metadata.durationMs
                retryExisting != null -> retryExisting.durationMs
                retryMeta != null -> retryMeta.durationMs
                else -> Long.MAX_VALUE
            }
            val baseStyle = if (!isFromPendingOrFailure && currentProj != null) {
                currentProj.globalStyle
            } else {
                retryExisting?.globalStyle ?: Style()
            }
            val defaultAnim = if (!isFromPendingOrFailure && currentProj != null) {
                currentProj.globalStyle.animation ?: CaptionAnimation.SMOOTH_RISE
            } else {
                CaptionAnimation.SMOOTH_RISE
            }

            val res = withContext(Dispatchers.IO) {
                runCatching {
                    parseSubtitleContent(
                        rawContent = trimmed,
                        fileName = null,
                        maxDurationMs = durationMs,
                        baseStyle = baseStyle,
                        defaultAnimation = defaultAnim
                    )
                }
            }

            res.onSuccess { parsed ->
                if (parsed.segments.isEmpty()) {
                    _toastMessage.value = "No valid SRT/ASS captions found. Copy the full code block from the AI reply."
                    return@onSuccess
                }

                lastHandledClipboardHash = trimmed.hashCode()
                _smartShareState.update {
                    it.copy(
                        isSheetVisible = false,
                        isPreparingShare = false,
                        awaitingReturnFromShare = false,
                        showClipboardAutoBanner = false,
                        detectedClipboardSrt = null,
                        detectedClipboardCueCount = 0,
                        shareStatusMessage = null
                    )
                }

                val label = if (parsed.isAss) "ASS" else "SRT"
                val fixNote = if (parsed.repairedCount > 0) " (${parsed.repairedCount} timecodes fixed)" else ""

                when {
                    pending != null && isFromPendingOrFailure -> {
                        _pendingImport.value = null
                        val globalStyle = parsed.detectedGlobalStyle
                            ?: Style(animation = CaptionAnimation.SMOOTH_RISE, animationDurationMs = 380L)
                        val newProject = Project(
                            title = pending.metadata.title,
                            videoPath = pending.metadata.localFile.absolutePath,
                            durationMs = pending.metadata.durationMs,
                            language = pending.options.language,
                            globalStyle = globalStyle,
                            segments = parsed.segments
                        )
                        repository.saveProject(newProject)
                        openProject(newProject)
                        seekTo(parsed.segments.first().start)
                        _toastMessage.value = "Applied ${parsed.segments.size} $label cues$fixNote"
                    }
                    retryMeta != null && _screen.value == AppScreen.Processing -> {
                        transcriptionJob?.cancel()
                        transcriptionJob = null
                        val base = retryExisting?.copy(
                            segments = parsed.segments,
                            updatedAt = System.currentTimeMillis()
                        ) ?: Project(
                            title = retryMeta.title,
                            videoPath = retryMeta.localFile.absolutePath,
                            durationMs = retryMeta.durationMs,
                            language = _transcriptionState.value.options.language,
                            globalStyle = parsed.detectedGlobalStyle
                                ?: Style(animation = CaptionAnimation.SMOOTH_RISE, animationDurationMs = 380L),
                            segments = parsed.segments
                        )
                        repository.saveProject(base)
                        _transcriptionState.value = TranscriptionUiState()
                        openProject(base)
                        seekTo(parsed.segments.first().start)
                        _toastMessage.value = "Applied ${parsed.segments.size} $label cues$fixNote"
                    }
                    currentProj != null -> {
                        pushSnapshotAndApply { proj ->
                            val updatedGlobal = if (parsed.isAss && parsed.detectedGlobalStyle != null) {
                                proj.globalStyle.copy(rotationDeg = parsed.detectedGlobalStyle.rotationDeg)
                            } else proj.globalStyle
                            proj.copy(
                                globalStyle = updatedGlobal,
                                segments = parsed.segments
                            )
                        }
                        _selectedWordIds.value = emptySet()
                        seekTo(parsed.segments.first().start)
                        _toastMessage.value = "Applied ${parsed.segments.size} $label cues$fixNote"
                    }
                }
            }.onFailure { err ->
                _toastMessage.value = err.localizedMessage ?: "Failed to parse subtitle text."
            }
        }
    }

    private fun resolveSmartShareTarget(): Triple<String, Long, String>? {
        val pending = _pendingImport.value
        val current = _currentProject.value
        val retryExisting = activeExistingProjectForRetranscribe
        val retryMeta = activeVideoMetaForRetry
        return when {
            _smartShareState.value.isForPendingImport && pending != null ->
                Triple(pending.metadata.localFile.absolutePath, pending.metadata.durationMs, pending.metadata.title)
            current != null ->
                Triple(current.videoPath, current.durationMs, current.title)
            pending != null ->
                Triple(pending.metadata.localFile.absolutePath, pending.metadata.durationMs, pending.metadata.title)
            retryExisting != null ->
                Triple(retryExisting.videoPath, retryExisting.durationMs, retryExisting.title)
            retryMeta != null ->
                Triple(retryMeta.localFile.absolutePath, retryMeta.durationMs, retryMeta.title)
            else -> null
        }
    }

    private fun activeSmartShareDurationMs(): Long {
        return resolveSmartShareTarget()?.second ?: 30_000L
    }

    fun importSrtForPendingImport(uri: Uri) {
        val pending = _pendingImport.value ?: return
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    parseSubtitleUri(
                        uri = uri,
                        maxDurationMs = pending.metadata.durationMs,
                        baseStyle = Style(),
                        defaultAnimation = CaptionAnimation.SMOOTH_RISE
                    )
                }
            }
            res.onSuccess { parsed ->
                if (parsed.segments.isEmpty()) {
                    val label = if (parsed.isAss) "ASS" else "SRT"
                    _toastMessage.value = "No valid caption cues found in this $label file."
                    return@onSuccess
                }
                _pendingImport.value = null
                val globalStyle = parsed.detectedGlobalStyle
                    ?: Style(animation = CaptionAnimation.SMOOTH_RISE, animationDurationMs = 380L)
                val newProject = Project(
                    title = pending.metadata.title,
                    videoPath = pending.metadata.localFile.absolutePath,
                    durationMs = pending.metadata.durationMs,
                    language = pending.options.language,
                    globalStyle = globalStyle,
                    segments = parsed.segments
                )
                repository.saveProject(newProject)
                openProject(newProject)
                val label = if (parsed.isAss) "ASS" else "SRT"
                val styleNote = if (parsed.isAss && parsed.stylesImported > 0) " • styles applied" else ""
                val fixNote = if (parsed.repairedCount > 0) " (${parsed.repairedCount} timecodes fixed)" else ""
                _toastMessage.value = "Imported ${parsed.segments.size} $label cues$styleNote$fixNote"
            }.onFailure { err ->
                _toastMessage.value = err.localizedMessage ?: "Failed to import subtitle file."
            }
        }
    }

    fun importSrtIntoCurrentProject(uri: Uri) {
        val current = _currentProject.value ?: return
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    parseSubtitleUri(
                        uri = uri,
                        maxDurationMs = current.durationMs,
                        baseStyle = current.globalStyle,
                        defaultAnimation = current.globalStyle.animation ?: CaptionAnimation.SMOOTH_RISE
                    )
                }
            }
            res.onSuccess { parsed ->
                if (parsed.segments.isEmpty()) {
                    val label = if (parsed.isAss) "ASS" else "SRT"
                    _toastMessage.value = "No valid caption cues found in this $label file."
                    return@onSuccess
                }
                pushSnapshotAndApply { proj ->
                    val updatedGlobal = if (parsed.isAss && parsed.detectedGlobalStyle != null) {
                        proj.globalStyle.copy(
                            rotationDeg = parsed.detectedGlobalStyle.rotationDeg
                        )
                    } else proj.globalStyle
                    proj.copy(
                        globalStyle = updatedGlobal,
                        segments = parsed.segments
                    )
                }
                _selectedWordIds.value = emptySet()
                seekTo(parsed.segments.first().start)
                val label = if (parsed.isAss) "ASS" else "SRT"
                val styleNote = if (parsed.isAss && parsed.stylesImported > 0) " • styles applied" else ""
                val fixNote = if (parsed.repairedCount > 0) " (${parsed.repairedCount} timecodes fixed)" else ""
                _toastMessage.value = "Imported ${parsed.segments.size} $label cues$styleNote$fixNote"
            }.onFailure { err ->
                _toastMessage.value = err.localizedMessage ?: "Failed to import subtitle file."
            }
        }
    }

    fun reTranscribeCurrentProject(options: TranscriptionOptions) {
        val project = _currentProject.value ?: return
        activeExistingProjectForRetranscribe = project
        val meta = VideoMetadata(
            localFile = File(project.videoPath),
            title = project.title,
            durationMs = project.durationMs,
            width = 1080,
            height = 1920
        )
        activeVideoMetaForRetry = meta
        launchTranscription(meta, options, existingProject = project)
    }

    private fun launchTranscription(
        metadata: VideoMetadata,
        options: TranscriptionOptions,
        existingProject: Project?
    ) {
        transcriptionJob?.cancel()
        _isPlaying.value = false
        _screen.value = AppScreen.Processing
        _transcriptionState.value = TranscriptionUiState(
            stage = TranscriptionStage.EXTRACTING_AUDIO,
            message = "Extracting & optimizing audio…",
            progress = 0.05f,
            error = null,
            projectTitle = metadata.title,
            durationMs = metadata.durationMs,
            options = options
        )

        transcriptionJob = viewModelScope.launch {
            var tempChunks: List<AudioChunk> = emptyList()
            try {
                val extractRes = AudioExtractor.extractAudioChunks(
                    context = context,
                    videoPath = metadata.localFile.absolutePath,
                    totalDurationMs = metadata.durationMs
                )
                tempChunks = extractRes.getOrThrow()

                val segments = transcriptionService.transcribeAudioChunks(
                    chunks = tempChunks,
                    totalDurationMs = metadata.durationMs,
                    options = options,
                    onStageChanged = { stage, msg, progress ->
                        _transcriptionState.update {
                            it.copy(stage = stage, message = msg, progress = progress, error = null)
                        }
                    }
                )

                val project = (existingProject?.copy(
                    language = options.language,
                    segments = segments,
                    updatedAt = System.currentTimeMillis()
                ) ?: Project(
                    title = metadata.title,
                    videoPath = metadata.localFile.absolutePath,
                    durationMs = metadata.durationMs,
                    language = options.language,
                    segments = segments
                ))

                repository.saveProject(project)
                _transcriptionState.update {
                    it.copy(stage = TranscriptionStage.COMPLETED, message = "Ready!", progress = 1f)
                }
                openProject(project)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Transcription failed", e)
                _transcriptionState.update {
                    it.copy(
                        stage = TranscriptionStage.ERROR,
                        error = e.localizedMessage ?: "Transcription failed. Check your connection and retry."
                    )
                }
            } finally {
                tempChunks.forEach { chunk -> runCatching { chunk.file.delete() } }
            }
        }
    }

    fun retryTranscription() {
        val meta = activeVideoMetaForRetry ?: return
        val opts = _transcriptionState.value.options
        launchTranscription(meta, opts, activeExistingProjectForRetranscribe)
    }

    fun cancelTranscription() {
        transcriptionJob?.cancel()
        transcriptionJob = null
        val existing = activeExistingProjectForRetranscribe
        if (existing != null) {
            openProject(existing)
        } else {
            _screen.value = AppScreen.Home
        }
        _transcriptionState.value = TranscriptionUiState()
    }

    fun openEditorManuallyAfterFailure() {
        val existing = activeExistingProjectForRetranscribe
        if (existing != null) {
            openProject(existing)
            return
        }
        val meta = activeVideoMetaForRetry ?: run {
            _screen.value = AppScreen.Home
            return
        }
        val project = Project(
            title = meta.title,
            videoPath = meta.localFile.absolutePath,
            durationMs = meta.durationMs,
            language = _transcriptionState.value.options.language,
            segments = emptyList()
        )
        viewModelScope.launch {
            repository.saveProject(project)
            openProject(project)
        }
    }

    fun openProject(project: Project) {
        undoStack.clear()
        redoStack.clear()
        updateUndoRedoFlags()
        _currentProject.value = project
        _selectedWordIds.value = emptySet()
        _editorMode.value = EditorMode.EDIT
        _playbackMs.value = 0L
        _isPlaying.value = false
        _isFullscreen.value = false
        _smartShareState.update {
            it.copy(
                isForPendingImport = false,
                awaitingReturnFromShare = false,
                showClipboardAutoBanner = false
            )
        }
        _screen.value = AppScreen.Editor
    }

    fun closeEditor() {
        flushAutosaveImmediately()
        _isPlaying.value = false
        _isFullscreen.value = false
        _selectedWordIds.value = emptySet()
        _screen.value = AppScreen.Home
    }

    fun deleteProject(project: Project) {
        viewModelScope.launch {
            if (_currentProject.value?.id == project.id) {
                _currentProject.value = null
            }
            repository.deleteProject(project)
            _toastMessage.value = "Project deleted"
        }
    }

    // ---- 60s 75MB Demo Studio Project ----

    fun openOrGenerateDemoProject() {
        if (_demoState.value.isGenerating) return
        demoJob?.cancel()
        demoJob = viewModelScope.launch {
            val existingFile = DemoVideoGenerator.resolveDemoFile(context)
            val existingProject = projects.value.firstOrNull {
                it.id == DemoVideoGenerator.DEMO_PROJECT_ID &&
                    it.videoPath.isNotBlank() &&
                    File(it.videoPath).exists() &&
                    File(it.videoPath).length() > 10_000L
            }
            if (existingProject != null && existingFile != null) {
                openProject(existingProject)
                _toastMessage.value = "Opened Demo project (01:00 • 75 MB)"
                return@launch
            }

            _demoState.value = DemoUiState(
                isGenerating = true,
                progress = 0.02f,
                message = "Preparing 60s HD demo video (75 MB)…",
                error = null
            )

            val result = DemoVideoGenerator.ensureDemoVideoFile(context) { prog, msg ->
                _demoState.update {
                    it.copy(isGenerating = true, progress = prog.coerceIn(0f, 1f), message = msg, error = null)
                }
            }

            result.onSuccess { file ->
                val demoProj = existingProject?.copy(videoPath = file.absolutePath, updatedAt = System.currentTimeMillis())
                    ?: DemoVideoGenerator.buildDemoProject(file)
                repository.saveProject(demoProj)
                _demoState.value = DemoUiState()
                openProject(demoProj)
                _toastMessage.value = "Demo ready (01:00 • 75 MB) — test all features!"
            }.onFailure { err ->
                if (err is CancellationException) {
                    _demoState.value = DemoUiState()
                    throw err
                }
                _demoState.value = DemoUiState(
                    isGenerating = false,
                    progress = 0f,
                    message = "",
                    error = err.localizedMessage ?: "Could not create demo video."
                )
            }
        }
    }

    fun cancelDemoGeneration() {
        demoJob?.cancel()
        demoJob = null
        _demoState.value = DemoUiState()
    }

    fun dismissDemoError() {
        _demoState.value = DemoUiState()
    }

    // ---- Playback & Mode Controls ----

    fun setEditorMode(mode: EditorMode) {
        _editorMode.value = mode
    }

    fun togglePlayPause() {
        _previewStopAtMs.value = null
        _isPlaying.update { !it }
    }

    fun setPlaying(playing: Boolean) {
        if (!playing) _previewStopAtMs.value = null
        _isPlaying.value = playing
    }

    /**
     * Auto-plays a specific caption segment from its exact start and stops cleanly at its end.
     */
    fun previewSegmentOnce(segment: Segment? = null) {
        val project = _currentProject.value ?: return
        val target = segment
            ?: project.segments.firstOrNull { seg -> seg.words.any { it.id in _selectedWordIds.value } }
            ?: project.segments.firstOrNull { _playbackMs.value in it.start..it.end }
            ?: project.segments.firstOrNull()
            ?: return
        val start = target.start.coerceAtLeast(0L)
        val end = target.end.coerceAtLeast(start + 150L)
        _previewStopAtMs.value = end
        _playbackMs.value = start
        _seekRequestMs.value = start
        _isPlaying.value = true
    }

    fun updatePlaybackPosition(ms: Long) {
        val maxDur = _currentProject.value?.durationMs?.takeIf { it > 0L } ?: Long.MAX_VALUE
        val clamped = ms.coerceIn(0L, maxDur)
        val stopAt = _previewStopAtMs.value
        if (stopAt != null && clamped >= stopAt) {
            _playbackMs.value = stopAt.coerceIn(0L, maxDur)
            _previewStopAtMs.value = null
            _isPlaying.value = false
            return
        }
        _playbackMs.value = clamped
    }

    fun syncProjectDurationIfNeeded(detectedMs: Long) {
        if (detectedMs <= 0L) return
        val current = _currentProject.value ?: return
        if (detectedMs > current.durationMs + 250L) {
            val updated = current.copy(durationMs = detectedMs, updatedAt = System.currentTimeMillis())
            _currentProject.value = updated
            scheduleAutosave(updated)
        }
    }

    fun seekTo(ms: Long) {
        _previewStopAtMs.value = null
        val clamped = ms.coerceIn(0L, _currentProject.value?.durationMs ?: Long.MAX_VALUE)
        _playbackMs.value = clamped
        _seekRequestMs.value = clamped
    }

    fun consumeSeekRequest() {
        _seekRequestMs.value = null
    }

    fun toggleFullscreen() {
        _isFullscreen.update { !it }
    }

    fun exitFullscreen() {
        _isFullscreen.value = false
    }

    // ---- Selection ----

    fun onWordTapped(word: Word) {
        seekTo(word.start)
        _selectedWordIds.value = setOf(word.id)
    }

    fun toggleWordSelection(word: Word) {
        _selectedWordIds.update { current ->
            if (word.id in current) current - word.id else current + word.id
        }
    }

    fun selectWordRange(startWordId: String, endWordId: String) {
        val project = _currentProject.value ?: return
        val flat = project.segments.flatMap { it.words }
        val i1 = flat.indexOfFirst { it.id == startWordId }
        val i2 = flat.indexOfFirst { it.id == endWordId }
        if (i1 == -1 || i2 == -1) return
        val range = if (i1 <= i2) i1..i2 else i2..i1
        _selectedWordIds.value = flat.slice(range).map { it.id }.toSet()
    }

    fun clearSelection() {
        _selectedWordIds.value = emptySet()
    }

    // ---- Undo / Redo & Autosave ----

    private fun pushSnapshotOnly() {
        val current = _currentProject.value ?: return
        undoStack.addLast(
            EditorSnapshot(
                segments = current.segments,
                globalStyle = current.globalStyle,
                boxOffsetX = current.boxOffsetX,
                boxOffsetY = current.boxOffsetY,
                positionPreset = current.positionPreset
            )
        )
        while (undoStack.size > MAX_UNDO_STEPS) undoStack.removeFirst()
        redoStack.clear()
        updateUndoRedoFlags()
    }

    private fun pushSnapshotAndApply(transform: (Project) -> Project) {
        val current = _currentProject.value ?: return
        pushSnapshotOnly()
        val updated = transform(current).copy(updatedAt = System.currentTimeMillis())
        _currentProject.value = updated
        scheduleAutosave(updated)
    }

    fun undo() {
        val current = _currentProject.value ?: return
        val prev = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(
            EditorSnapshot(
                segments = current.segments,
                globalStyle = current.globalStyle,
                boxOffsetX = current.boxOffsetX,
                boxOffsetY = current.boxOffsetY,
                positionPreset = current.positionPreset
            )
        )
        updateUndoRedoFlags()
        val restored = current.copy(
            segments = prev.segments,
            globalStyle = prev.globalStyle,
            boxOffsetX = prev.boxOffsetX,
            boxOffsetY = prev.boxOffsetY,
            positionPreset = prev.positionPreset,
            updatedAt = System.currentTimeMillis()
        )
        val restoredIds = restored.segments.flatMap { s -> s.words.map { it.id } }.toSet()
        _selectedWordIds.update { cur -> cur.intersect(restoredIds) }
        _currentProject.value = restored
        scheduleAutosave(restored)
    }

    fun redo() {
        val current = _currentProject.value ?: return
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(
            EditorSnapshot(
                segments = current.segments,
                globalStyle = current.globalStyle,
                boxOffsetX = current.boxOffsetX,
                boxOffsetY = current.boxOffsetY,
                positionPreset = current.positionPreset
            )
        )
        updateUndoRedoFlags()
        val restored = current.copy(
            segments = next.segments,
            globalStyle = next.globalStyle,
            boxOffsetX = next.boxOffsetX,
            boxOffsetY = next.boxOffsetY,
            positionPreset = next.positionPreset,
            updatedAt = System.currentTimeMillis()
        )
        val restoredIds = restored.segments.flatMap { s -> s.words.map { it.id } }.toSet()
        _selectedWordIds.update { cur -> cur.intersect(restoredIds) }
        _currentProject.value = restored
        scheduleAutosave(restored)
    }

    private fun updateUndoRedoFlags() {
        _canUndo.value = undoStack.isNotEmpty()
        _canRedo.value = redoStack.isNotEmpty()
    }

    private fun scheduleAutosave(project: Project) {
        autosaveJob?.cancel()
        autosaveJob = viewModelScope.launch {
            delay(300L)
            repository.saveProject(project)
        }
    }

    private fun flushAutosaveImmediately() {
        val project = _currentProject.value ?: return
        autosaveJob?.cancel()
        viewModelScope.launch {
            repository.saveProject(project)
        }
    }

    // ---- Edit Mode Mutations ----

    fun updateWordText(wordId: String, newText: String) {
        val trimmed = newText.trim()
        if (trimmed.isEmpty()) return
        pushSnapshotAndApply { project ->
            project.copy(
                segments = project.segments.map { seg ->
                    seg.copy(
                        words = seg.words.map { w ->
                            if (w.id == wordId) w.copy(text = trimmed) else w
                        }
                    )
                }
            )
        }
    }

    fun updateWordDisplayTextOverride(wordIds: Set<String>, override: String?) {
        val clean = override?.trim().takeIf { !it.isNullOrEmpty() }
        pushSnapshotAndApply { project ->
            project.copy(
                segments = project.segments.map { seg ->
                    seg.copy(
                        words = seg.words.map { w ->
                            if (w.id in wordIds) w.copy(displayText = clean) else w
                        }
                    )
                }
            )
        }
    }

    fun updateWordTiming(wordId: String, startMs: Long, endMs: Long) {
        val maxDur = _currentProject.value?.durationMs ?: Long.MAX_VALUE
        val safeStart = startMs.coerceIn(0L, maxDur)
        val safeEnd = endMs.coerceIn(safeStart + 80L, maxDur.coerceAtLeast(safeStart + 80L))
        pushSnapshotAndApply { project ->
            project.copy(
                segments = project.segments.map { seg ->
                    if (seg.words.none { it.id == wordId }) return@map seg
                    val words = seg.words.map { w ->
                        if (w.id == wordId) w.copy(start = safeStart, end = safeEnd) else w
                    }.sortedBy { it.start }
                    seg.copy(
                        start = words.first().start,
                        end = words.last().end,
                        words = words
                    )
                }.sortedBy { it.start }
            )
        }
    }

    fun deleteSelectedWords() {
        val ids = _selectedWordIds.value
        if (ids.isEmpty()) return
        pushSnapshotAndApply { project ->
            val updatedSegments = project.segments.mapNotNull { seg ->
                val remaining = seg.words.filterNot { it.id in ids }
                if (remaining.isEmpty()) null
                else seg.copy(
                    start = remaining.first().start,
                    end = remaining.last().end,
                    words = remaining
                )
            }
            project.copy(segments = updatedSegments)
        }
        _selectedWordIds.value = emptySet()
    }

    fun splitSegmentAtWord(wordId: String) {
        pushSnapshotAndApply { project ->
            val out = mutableListOf<Segment>()
            for (seg in project.segments) {
                val idx = seg.words.indexOfFirst { it.id == wordId }
                if (idx <= 0 || idx >= seg.words.size) {
                    out.add(seg)
                    continue
                }
                val first = seg.words.take(idx)
                val second = seg.words.drop(idx)
                out.add(seg.copy(start = first.first().start, end = first.last().end, words = first))
                out.add(
                    Segment(
                        id = UUID.randomUUID().toString(),
                        start = second.first().start,
                        end = second.last().end,
                        words = second,
                        animation = seg.animation,
                        animationDurationMs = seg.animationDurationMs,
                        animationDirection = seg.animationDirection,
                        animationSpeed = seg.animationSpeed,
                        easingCurve = seg.easingCurve,
                        boxOffsetX = seg.boxOffsetX,
                        boxOffsetY = seg.boxOffsetY,
                        boxWidthFraction = seg.boxWidthFraction,
                        boxHeightScale = seg.boxHeightScale,
                        animationCompleteFraction = seg.animationCompleteFraction
                    )
                )
            }
            project.copy(segments = out)
        }
    }

    fun mergeSegmentWithNext(wordId: String) {
        pushSnapshotAndApply { project ->
            val segs = project.segments.sortedBy { it.start }.toMutableList()
            val idx = segs.indexOfFirst { s -> s.words.any { it.id == wordId } }
            if (idx == -1 || idx >= segs.lastIndex) return@pushSnapshotAndApply project
            val a = segs[idx]
            val b = segs[idx + 1]
            val combined = (a.words + b.words).sortedBy { it.start }
            if (combined.isEmpty()) return@pushSnapshotAndApply project
            segs[idx] = a.copy(start = combined.first().start, end = combined.last().end, words = combined)
            segs.removeAt(idx + 1)
            project.copy(segments = segs.sortedBy { it.start })
        }
    }

    fun addManualWordAtCurrentTime(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val tokens = clean.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (tokens.isEmpty()) return
        val start = _playbackMs.value.coerceAtLeast(0L)
        val g = _currentProject.value?.globalStyle ?: Style()
        val maxDur = _currentProject.value?.durationMs?.takeIf { it > 0L } ?: (start + 2400L)
        val desiredDur = (tokens.size * 420L).coerceIn(1000L, 4000L)
        val end = (start + desiredDur).coerceAtMost(maxDur).coerceAtLeast(start + 300L)
        val step = ((end - start) / tokens.size).coerceAtLeast(80L)
        var cursor = start
        val words = tokens.mapIndexed { idx, token ->
            val ws = cursor
            val we = if (idx == tokens.lastIndex) end.coerceAtLeast(ws + 80L) else ws + step
            cursor = we
            Word(text = token, start = ws, end = we)
        }
        val anim = g.animation ?: CaptionAnimation.SMOOTH_RISE
        pushSnapshotAndApply { project ->
            val seg = Segment(
                start = words.first().start,
                end = words.last().end,
                words = words,
                animation = anim,
                animationDurationMs = g.animationDurationMs.coerceIn(1L, 10_000L),
                animationDirection = g.animationDirection,
                animationSpeed = g.animationSpeed.coerceIn(0.25f, 4.0f),
                easingCurve = g.easingCurve
            )
            project.copy(segments = sanitizeSegmentTimings(project.segments + seg, project.durationMs))
        }
    }

    fun selectSegment(segment: Segment) {
        _selectedWordIds.value = segment.words.map { it.id }.toSet()
    }

    fun beginSegmentTrim(segmentId: String) {
        pushSnapshotOnly()
    }

    fun updateSegmentTimingLive(segmentId: String, newStartMs: Long, newEndMs: Long) {
        val current = _currentProject.value ?: return
        val maxDur = current.durationMs.coerceAtLeast(250L)
        val safeStart = newStartMs.coerceIn(0L, (maxDur - 200L).coerceAtLeast(0L))
        val safeEnd = newEndMs.coerceIn(safeStart + 200L, maxDur.coerceAtLeast(safeStart + 200L))
        val updatedSegments = current.segments.map { seg ->
            if (seg.id != segmentId || seg.words.isEmpty()) return@map seg
            val count = seg.words.size
            val span = (safeEnd - safeStart).coerceAtLeast(count * 40L)
            val step = (span / count).coerceAtLeast(40L)
            var cursor = safeStart
            val words = seg.words.mapIndexed { idx, w ->
                val ws = cursor
                val we = if (idx == count - 1) safeEnd else (ws + step).coerceAtMost(safeEnd)
                cursor = we
                w.copy(start = ws, end = we.coerceAtLeast(ws + 40L))
            }
            seg.copy(start = safeStart, end = safeEnd, words = words)
        }.sortedBy { it.start }
        val updated = current.copy(segments = updatedSegments, updatedAt = System.currentTimeMillis())
        _currentProject.value = updated
        scheduleAutosave(updated)
    }

    fun moveSegmentTimingLive(segmentId: String, newStartMs: Long) {
        val current = _currentProject.value ?: return
        val maxDur = current.durationMs.coerceAtLeast(1000L)
        val updatedSegments = current.segments.map { seg ->
            if (seg.id != segmentId || seg.words.isEmpty()) return@map seg
            val duration = (seg.end - seg.start).coerceAtLeast(200L)
            val safeStart = newStartMs.coerceIn(0L, (maxDur - duration).coerceAtLeast(0L))
            val delta = safeStart - seg.start
            if (delta == 0L) return@map seg
            val shiftedWords = seg.words.map { w ->
                val ws = (w.start + delta).coerceIn(safeStart, (safeStart + duration).coerceAtLeast(safeStart))
                val we = (w.end + delta).coerceIn(ws + 40L, (safeStart + duration).coerceAtLeast(ws + 40L))
                w.copy(start = ws, end = we)
            }
            seg.copy(
                start = safeStart,
                end = (safeStart + duration).coerceAtLeast(safeStart + 200L),
                words = shiftedWords
            )
        }.sortedBy { it.start }
        val updated = current.copy(segments = updatedSegments, updatedAt = System.currentTimeMillis())
        _currentProject.value = updated
        scheduleAutosave(updated)
    }

    fun updateSegmentText(segmentId: String, newText: String) {
        val tokens = newText.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (tokens.isEmpty()) return
        pushSnapshotAndApply { project ->
            project.copy(
                segments = project.segments.map { seg ->
                    if (seg.id != segmentId) return@map seg
                    val span = (seg.end - seg.start).coerceAtLeast(tokens.size * 60L)
                    val step = (span / tokens.size).coerceAtLeast(60L)
                    val usedIndices = mutableSetOf<Int>()
                    var cursor = seg.start
                    val words = tokens.mapIndexed { idx, tok ->
                        // Prefer matching existing word by text so adding/removing a word never shifts highlights onto wrong words
                        val textMatchIdx = seg.words.indexOfFirst { w ->
                            seg.words.indexOf(w) !in usedIndices && w.text.equals(tok, ignoreCase = true)
                        }.takeIf { it >= 0 }
                            ?: seg.words.indices.firstOrNull { i ->
                                i !in usedIndices && seg.words[i].text.equals(tok, ignoreCase = true)
                            }
                        val fallbackIdx = if (textMatchIdx == null && idx in seg.words.indices && idx !in usedIndices) idx else null
                        val matchedIdx = textMatchIdx ?: fallbackIdx
                        val prev = matchedIdx?.let {
                            usedIndices.add(it)
                            seg.words[it]
                        }
                        val ws = cursor
                        val we = if (idx == tokens.lastIndex) seg.end.coerceAtLeast(ws + 60L) else ws + step
                        cursor = we
                        Word(
                            id = prev?.id ?: UUID.randomUUID().toString(),
                            text = tok,
                            start = ws,
                            end = we,
                            style = prev?.style
                        )
                    }
                    seg.copy(start = words.first().start, end = words.last().end, words = words)
                }
            )
        }
    }

    fun deleteSegment(segmentId: String) {
        pushSnapshotAndApply { project ->
            project.copy(segments = project.segments.filterNot { it.id == segmentId })
        }
        _selectedWordIds.value = emptySet()
    }

    fun cutSegmentAtTime(segmentId: String, cutMs: Long): String? {
        val current = _currentProject.value ?: return null
        val target = current.segments.firstOrNull { it.id == segmentId } ?: return null
        if (target.words.isEmpty()) return null

        val segSpan = target.end - target.start
        if (segSpan < 300L) {
            _toastMessage.value = "Caption is too short to cut"
            return null
        }

        val splitAt = if (cutMs in (target.start + 150L)..(target.end - 150L)) {
            cutMs
        } else {
            (target.start + target.end) / 2L
        }

        val firstWords: List<Word>
        val secondWords: List<Word>

        if (target.words.size == 1) {
            val w = target.words.first()
            firstWords = listOf(w.copy(id = UUID.randomUUID().toString(), start = target.start, end = splitAt))
            secondWords = listOf(w.copy(id = UUID.randomUUID().toString(), start = splitAt, end = target.end))
        } else {
            val byTime = target.words.indexOfFirst { it.start >= splitAt || (it.start + it.end) / 2L >= splitAt }
            val splitIndex = if (byTime in 1 until target.words.size) byTime else (target.words.size / 2).coerceAtLeast(1)
            val rawFirst = target.words.take(splitIndex)
            val rawSecond = target.words.drop(splitIndex)

            firstWords = rawFirst.mapIndexed { idx, w ->
                val ws = if (idx == 0) target.start else w.start.coerceIn(target.start, splitAt - 40L)
                val we = if (idx == rawFirst.lastIndex) splitAt else w.end.coerceIn(ws + 40L, splitAt)
                w.copy(start = ws, end = we.coerceAtLeast(ws + 40L))
            }
            secondWords = rawSecond.mapIndexed { idx, w ->
                val ws = if (idx == 0) splitAt else w.start.coerceIn(splitAt, target.end - 40L)
                val we = if (idx == rawSecond.lastIndex) target.end else w.end.coerceIn(ws + 40L, target.end)
                w.copy(start = ws, end = we.coerceAtLeast(ws + 40L))
            }
        }

        val splitFrac = ((splitAt - target.start).toFloat() / segSpan.coerceAtLeast(1L)).coerceIn(0.05f, 0.95f)
        val hasKeyframesBefore = target.keyframes.any { it.timeFraction < splitFrac - 0.001f }
        val hasKeyframesAfter = target.keyframes.any { it.timeFraction > splitFrac + 0.001f }
        val boundaryEval = if (target.keyframes.isNotEmpty() && hasKeyframesBefore && hasKeyframesAfter) {
            evaluateKeyframes(target, splitAt, target.easingCurve)
        } else null

        val firstKeyframes = target.keyframes
            .filter { it.timeFraction <= splitFrac }
            .map { it.copy(timeFraction = (it.timeFraction / splitFrac).coerceIn(0f, 1f)) }
            .let { list ->
                if (boundaryEval != null && list.none { it.timeFraction >= 0.99f }) {
                    list + CaptionKeyframe(
                        timeFraction = 1f,
                        offsetX = boundaryEval.offsetX,
                        offsetY = boundaryEval.offsetY,
                        scale = boundaryEval.scale,
                        rotationDeg = boundaryEval.rotationDeg,
                        alpha = boundaryEval.alpha,
                        easing = target.easingCurve
                    )
                } else list
            }
        val secondKeyframes = target.keyframes
            .filter { it.timeFraction >= splitFrac }
            .map { it.copy(timeFraction = ((it.timeFraction - splitFrac) / (1f - splitFrac)).coerceIn(0f, 1f)) }
            .let { list ->
                if (boundaryEval != null && list.none { it.timeFraction <= 0.01f }) {
                    listOf(
                        CaptionKeyframe(
                            timeFraction = 0f,
                            offsetX = boundaryEval.offsetX,
                            offsetY = boundaryEval.offsetY,
                            scale = boundaryEval.scale,
                            rotationDeg = boundaryEval.rotationDeg,
                            alpha = boundaryEval.alpha,
                            easing = target.easingCurve
                        )
                    ) + list
                } else list
            }

        // Remap animationCompleteFraction proportionally so neither cut half plays out of sync
        val origCompleteFrac = target.animationCompleteFraction
        val firstCompleteFrac: Float?
        val secondCompleteFrac: Float?
        when {
            origCompleteFrac == null -> {
                firstCompleteFrac = null
                secondCompleteFrac = null
            }
            origCompleteFrac <= splitFrac -> {
                firstCompleteFrac = (origCompleteFrac / splitFrac).coerceIn(0.05f, 1.0f)
                secondCompleteFrac = null
            }
            else -> {
                firstCompleteFrac = null
                secondCompleteFrac = ((origCompleteFrac - splitFrac) / (1f - splitFrac)).coerceIn(0.05f, 1.0f)
            }
        }

        val partA = target.copy(
            start = target.start,
            end = splitAt,
            words = firstWords,
            keyframes = firstKeyframes,
            animationCompleteFraction = firstCompleteFrac
        )
        val partB = Segment(
            id = UUID.randomUUID().toString(),
            start = splitAt,
            end = target.end,
            words = secondWords,
            animation = target.animation,
            animationDurationMs = target.animationDurationMs,
            animationDirection = target.animationDirection,
            animationSpeed = target.animationSpeed,
            easingCurve = target.easingCurve,
            keyframes = secondKeyframes,
            boxOffsetX = target.boxOffsetX,
            boxOffsetY = target.boxOffsetY,
            boxWidthFraction = target.boxWidthFraction,
            boxHeightScale = target.boxHeightScale,
            animationCompleteFraction = secondCompleteFrac
        )

        pushSnapshotAndApply { project ->
            val updated = project.segments.flatMap { seg ->
                if (seg.id == segmentId) listOf(partA, partB) else listOf(seg)
            }.sortedBy { it.start }
            project.copy(segments = updated)
        }
        _selectedWordIds.value = emptySet()
        seekTo(splitAt)
        _toastMessage.value = "Split into 2 clips — tap Edit or Timing"
        return partB.id
    }

    // ---- Highlight Mode & Global Style ----

    fun applyStyleToSelectedWords(transform: (Style) -> Style) {
        val ids = _selectedWordIds.value
        if (ids.isEmpty()) return
        pushSnapshotAndApply { project ->
            project.copy(
                segments = project.segments.map { seg ->
                    seg.copy(
                        words = seg.words.map { w ->
                            if (w.id in ids) mergeStyleIntoWord(w, project.globalStyle, transform) else w
                        }
                    )
                }
            )
        }
    }

    fun clearHighlightForSelectedWords() {
        val ids = _selectedWordIds.value
        if (ids.isEmpty()) return
        pushSnapshotAndApply { project ->
            project.copy(
                segments = project.segments.map { seg ->
                    seg.copy(
                        words = seg.words.map { w ->
                            if (w.id in ids) w.copy(style = null) else w
                        }
                    )
                }
            )
        }
    }

    fun updateGlobalStyle(transform: (Style) -> Style) {
        pushSnapshotAndApply { project ->
            project.copy(globalStyle = transform(project.globalStyle))
        }
    }

    fun updatePositionPreset(preset: CaptionPosition) {
        val current = _currentProject.value ?: return
        val activeSeg = findActiveSegmentForBox(current)
        pushSnapshotAndApply { project ->
            if (activeSeg != null) {
                project.copy(
                    segments = project.segments.map { seg ->
                        if (seg.id == activeSeg.id) {
                            seg.copy(boxOffsetX = 0f, boxOffsetY = preset.offsetY)
                        } else seg
                    }
                )
            } else {
                project.copy(
                    positionPreset = preset,
                    boxOffsetX = 0f,
                    boxOffsetY = preset.offsetY
                )
            }
        }
    }

    private fun findActiveSegmentForBox(project: Project): Segment? {
        val playMs = _playbackMs.value
        return project.segments.firstOrNull { playMs in it.start..it.end }
            ?: project.segments.firstOrNull { seg -> seg.words.any { it.id in _selectedWordIds.value } }
    }

    fun beginBoxDrag() {
        pushSnapshotOnly()
    }

    fun beginRotationDrag() {
        pushSnapshotOnly()
    }

    fun updateGlobalRotation(deg: Float) {
        val current = _currentProject.value ?: return
        if (current.globalStyle.rotationLocked) return
        val normalized = normalizeRotationDeg(deg)
        val updated = current.copy(
            globalStyle = current.globalStyle.copy(rotationDeg = normalized),
            updatedAt = System.currentTimeMillis()
        )
        _currentProject.value = updated
        scheduleAutosave(updated)
    }

    fun setGlobalRotationImmediate(deg: Float) {
        val current = _currentProject.value ?: return
        if (current.globalStyle.rotationLocked) return
        val normalized = normalizeRotationDeg(deg)
        pushSnapshotAndApply { it.copy(globalStyle = it.globalStyle.copy(rotationDeg = normalized)) }
    }

    fun toggleGlobalRotationLock() {
        pushSnapshotAndApply { project ->
            val nowLocked = !project.globalStyle.rotationLocked
            _toastMessage.value = if (nowLocked) {
                "Rotation locked at ${project.globalStyle.rotationDeg.toInt()}°"
            } else {
                "Rotation unlocked"
            }
            project.copy(globalStyle = project.globalStyle.copy(rotationLocked = nowLocked))
        }
    }

    fun resetGlobalRotation() {
        pushSnapshotAndApply { project ->
            project.copy(
                globalStyle = project.globalStyle.copy(rotationDeg = 0f, rotationLocked = false)
            )
        }
        _toastMessage.value = "Rotation reset to 0°"
    }

    fun updateBoxOffset(offsetX: Float, offsetY: Float) {
        val current = _currentProject.value ?: return
        val targetSeg = findActiveSegmentForBox(current)
        val cx = offsetX.coerceIn(-0.44f, 0.44f)
        val cy = offsetY.coerceIn(-0.46f, 0.46f)
        val updated = if (targetSeg != null) {
            current.copy(
                segments = current.segments.map { seg ->
                    if (seg.id == targetSeg.id) seg.copy(boxOffsetX = cx, boxOffsetY = cy) else seg
                },
                updatedAt = System.currentTimeMillis()
            )
        } else {
            current.copy(
                boxOffsetX = cx,
                boxOffsetY = cy,
                positionPreset = CaptionPosition.CUSTOM,
                updatedAt = System.currentTimeMillis()
            )
        }
        _currentProject.value = updated
        scheduleAutosave(updated)
    }

    fun updateSegmentBoxSize(segmentId: String, widthFraction: Float?, heightScale: Float?) {
        val current = _currentProject.value ?: return
        val clampedW = widthFraction?.coerceIn(0.28f, 1.0f)
        val clampedH = heightScale?.coerceIn(0.6f, 2.4f)
        val updated = current.copy(
            segments = current.segments.map { seg ->
                if (seg.id == segmentId) {
                    seg.copy(
                        boxWidthFraction = clampedW ?: seg.boxWidthFraction,
                        boxHeightScale = clampedH ?: seg.boxHeightScale
                    )
                } else seg
            },
            updatedAt = System.currentTimeMillis()
        )
        _currentProject.value = updated
        scheduleAutosave(updated)
    }

    fun resetSegmentBoxSize(segmentId: String) {
        pushSnapshotAndApply { project ->
            project.copy(
                segments = project.segments.map { seg ->
                    if (seg.id == segmentId) {
                        seg.copy(boxWidthFraction = null, boxHeightScale = null)
                    } else seg
                }
            )
        }
        _toastMessage.value = "Text box size reset"
    }

    fun applyBoxPositionToAll(segmentId: String) {
        val current = _currentProject.value ?: return
        val src = current.segments.firstOrNull { it.id == segmentId } ?: return
        val targetX = src.boxOffsetX ?: current.boxOffsetX
        val targetY = src.boxOffsetY ?: current.boxOffsetY
        val targetW = src.boxWidthFraction
        val targetH = src.boxHeightScale
        pushSnapshotAndApply { project ->
            project.copy(
                boxOffsetX = targetX,
                boxOffsetY = targetY,
                positionPreset = CaptionPosition.CUSTOM,
                segments = project.segments.map { seg ->
                    seg.copy(
                        boxOffsetX = targetX,
                        boxOffsetY = targetY,
                        boxWidthFraction = targetW,
                        boxHeightScale = targetH
                    )
                }
            )
        }
        _toastMessage.value = "Position & size applied to all lines"
    }

    fun resetBoxPosition() {
        val current = _currentProject.value ?: return
        val targetSeg = findActiveSegmentForBox(current)
        pushSnapshotAndApply { project ->
            if (targetSeg != null) {
                project.copy(
                    segments = project.segments.map { seg ->
                        if (seg.id == targetSeg.id) {
                            seg.copy(
                                boxOffsetX = 0f,
                                boxOffsetY = CaptionPosition.BOTTOM.offsetY
                            )
                        } else seg
                    }
                )
            } else {
                project.copy(
                    boxOffsetX = 0f,
                    boxOffsetY = CaptionPosition.BOTTOM.offsetY,
                    positionPreset = CaptionPosition.BOTTOM
                )
            }
        }
        _toastMessage.value = if (targetSeg != null) "This line centered" else "Caption centered"
    }

    fun autoHighlightCurrentProject() {
        val current = _currentProject.value ?: return
        if (current.segments.isEmpty()) {
            _toastMessage.value = "Add captions first before auto-highlighting."
            return
        }
        viewModelScope.launch {
            _toastMessage.value = "Picking key emphasis words…"
            try {
                val highlighted = transcriptionService.applyAiEmphasisHighlights(
                    segments = current.segments,
                    baseGlobalStyle = current.globalStyle
                )
                pushSnapshotAndApply { it.copy(segments = highlighted) }
                _toastMessage.value = "AI emphasis highlights applied"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _toastMessage.value = e.localizedMessage ?: "Auto-highlight failed."
            }
        }
    }

    fun rebalanceSegmentsAndFixTiming() {
        val current = _currentProject.value ?: return
        val flatWords = current.segments.flatMap { it.words }
        if (flatWords.isEmpty()) return
        val g = current.globalStyle
        val repaired = transcriptionService.sanitizeTimestamps(flatWords, current.durationMs)
        val resegmented = sanitizeSegmentTimings(
            transcriptionService.buildSegments(repaired).map { seg ->
                seg.copy(
                    animation = g.animation ?: seg.animation,
                    animationDurationMs = g.animationDurationMs.coerceIn(1L, 10_000L),
                    animationDirection = g.animationDirection,
                    animationSpeed = g.animationSpeed.coerceIn(0.25f, 4.0f),
                    easingCurve = g.easingCurve
                )
            },
            current.durationMs
        )
        pushSnapshotAndApply { it.copy(segments = resegmented) }
        _toastMessage.value = "Fixed timing across ${resegmented.size} segments"
    }

    fun applyAnimationToAllSegments(
        animation: CaptionAnimation,
        durationMs: Long,
        direction: com.example.data.model.CaptionAnimationDirection = com.example.data.model.CaptionAnimationDirection.DEFAULT,
        speed: Float = _currentProject.value?.globalStyle?.animationSpeed ?: 1f,
        autoPreview: Boolean = false
    ) {
        val clampedDur = durationMs.coerceIn(1L, 10_000L)
        val clampedSpeed = speed.coerceIn(0.25f, 4.0f)
        pushSnapshotAndApply { project ->
            project.copy(
                globalStyle = project.globalStyle.copy(
                    animation = animation,
                    animationDurationMs = clampedDur,
                    animationDirection = direction,
                    animationSpeed = clampedSpeed
                ),
                segments = project.segments.map { seg ->
                    seg.copy(
                        animation = animation,
                        animationDurationMs = clampedDur,
                        animationDirection = direction,
                        animationSpeed = clampedSpeed,
                        // Clear stale per-word animation copies so ALL words (normal & highlighted) stay in sync
                        words = seg.words.map { w ->
                            w.style?.let { st ->
                                w.copy(
                                    style = st.copy(
                                        animation = null,
                                        animationDurationMs = clampedDur,
                                        animationDirection = direction,
                                        animationSpeed = clampedSpeed
                                    )
                                )
                            } ?: w
                        }
                    )
                }
            )
        }
        if (autoPreview) {
            previewSegmentOnce()
        }
    }

    fun updateEasingCurve(curve: EasingCurve, autoPreview: Boolean = false) {
        pushSnapshotAndApply { project ->
            project.copy(
                globalStyle = project.globalStyle.copy(easingCurve = curve),
                segments = project.segments.map { seg ->
                    seg.copy(
                        easingCurve = curve,
                        words = seg.words.map { w ->
                            w.style?.let { st -> w.copy(style = st.copy(easingCurve = curve)) } ?: w
                        }
                    )
                }
            )
        }
        if (autoPreview) {
            previewSegmentOnce()
        }
    }

    fun addOrUpdateKeyframe(
        segmentId: String,
        timeFraction: Float,
        transform: (CaptionKeyframe) -> CaptionKeyframe = { it },
        autoPreview: Boolean = false
    ): String? {
        val frac = timeFraction.coerceIn(0f, 1f)
        var targetKfId: String? = null
        pushSnapshotAndApply { project ->
            project.copy(
                segments = project.segments.map { seg ->
                    if (seg.id != segmentId) return@map seg
                    val existing = seg.keyframes.firstOrNull { kotlin.math.abs(it.timeFraction - frac) <= 0.04f }
                    val updatedList = if (existing != null) {
                        val updated = transform(existing)
                        targetKfId = updated.id
                        seg.keyframes.map { if (it.id == existing.id) updated else it }
                    } else {
                        val eval = com.example.data.model.evaluateKeyframes(seg, seg.start + ((seg.end - seg.start) * frac).toLong(), seg.easingCurve)
                        val fresh = transform(
                            CaptionKeyframe(
                                timeFraction = frac,
                                offsetX = eval.offsetX,
                                offsetY = eval.offsetY,
                                scale = eval.scale,
                                rotationDeg = eval.rotationDeg,
                                alpha = eval.alpha,
                                easing = seg.easingCurve
                            )
                        )
                        targetKfId = fresh.id
                        (seg.keyframes + fresh).sortedBy { it.timeFraction }
                    }
                    seg.copy(keyframes = updatedList)
                }
            )
        }
        if (autoPreview) {
            val updatedSeg = _currentProject.value?.segments?.firstOrNull { it.id == segmentId }
            previewSegmentOnce(updatedSeg)
        }
        return targetKfId
    }

    fun updateKeyframeById(
        segmentId: String,
        keyframeId: String,
        transform: (CaptionKeyframe) -> CaptionKeyframe
    ) {
        val current = _currentProject.value ?: return
        val updated = current.copy(
            segments = current.segments.map { seg ->
                if (seg.id != segmentId) return@map seg
                seg.copy(
                    keyframes = seg.keyframes
                        .map { if (it.id == keyframeId) transform(it) else it }
                        .sortedBy { it.timeFraction }
                )
            },
            updatedAt = System.currentTimeMillis()
        )
        _currentProject.value = updated
        scheduleAutosave(updated)
    }

    fun deleteKeyframe(segmentId: String, keyframeId: String) {
        pushSnapshotAndApply { project ->
            project.copy(
                segments = project.segments.map { seg ->
                    if (seg.id != segmentId) return@map seg
                    seg.copy(keyframes = seg.keyframes.filterNot { it.id == keyframeId })
                }
            )
        }
    }

    fun clearKeyframes(segmentId: String) {
        pushSnapshotAndApply { project ->
            project.copy(
                segments = project.segments.map { seg ->
                    if (seg.id != segmentId) return@map seg
                    seg.copy(keyframes = emptyList())
                }
            )
        }
    }

    // ---- Custom Swatches & Fonts ----

    fun addCustomSwatch(colorHex: String) {
        viewModelScope.launch {
            repository.addSwatch(colorHex)
            _toastMessage.value = "Color swatch saved"
        }
    }

    fun deleteCustomSwatch(id: String) {
        viewModelScope.launch {
            repository.deleteSwatch(id)
        }
    }

    fun importCustomFont(uri: Uri, displayName: String) {
        viewModelScope.launch {
            val res = repository.importCustomFont(uri, displayName)
            res.onSuccess { font ->
                _toastMessage.value = "Installed font: ${font.familyName}"
            }.onFailure { err ->
                _toastMessage.value = err.localizedMessage ?: "Failed to import font."
            }
        }
    }

    fun deleteCustomFont(font: CustomFont) {
        viewModelScope.launch {
            repository.deleteCustomFont(font)
            _toastMessage.value = "Removed font: ${font.familyName}"
        }
    }

    // ---- Highlight Presets ----

    fun saveHighlightPreset(name: String, style: Style) {
        viewModelScope.launch {
            val saved = repository.saveHighlightPreset(name, style)
            _toastMessage.value = "Saved preset: ${saved.name}"
        }
    }

    fun deleteHighlightPreset(id: String) {
        viewModelScope.launch {
            repository.deleteHighlightPreset(id)
            _toastMessage.value = "Preset deleted"
        }
    }

    private fun applyPresetStyle(base: Style, presetStyle: Style): Style = presetStyle.copy(
        rotationDeg = 0f,
        rotationLocked = false,
        animation = presetStyle.animation ?: base.animation,
        animationDurationMs = if (presetStyle.animation != null) presetStyle.animationDurationMs else base.animationDurationMs,
        animationDirection = if (presetStyle.animation != null) presetStyle.animationDirection else base.animationDirection,
        animationSpeed = if (presetStyle.animation != null) presetStyle.animationSpeed else base.animationSpeed,
        easingCurve = if (presetStyle.animation != null) presetStyle.easingCurve else base.easingCurve
    )

    fun applyPresetToSelectedWords(preset: HighlightPreset) {
        val ids = _selectedWordIds.value
        if (ids.isEmpty()) {
            _toastMessage.value = "Select word(s) in Highlight tab first"
            return
        }
        pushSnapshotAndApply { project ->
            project.copy(
                segments = project.segments.map { seg ->
                    seg.copy(
                        words = seg.words.map { w ->
                            if (w.id in ids) mergeStyleIntoWord(w, project.globalStyle) { applyPresetStyle(it, preset.style) } else w
                        }
                    )
                }
            )
        }
        _toastMessage.value = "Applied \"${preset.name}\" to selected highlight(s)"
    }

    fun applyPresetToSegment(segmentId: String, preset: HighlightPreset) {
        pushSnapshotAndApply { project ->
            project.copy(
                segments = project.segments.map { seg ->
                    if (seg.id != segmentId) return@map seg
                    val hasAnyHighlight = seg.words.any { it.style != null }
                    seg.copy(
                        words = seg.words.map { w ->
                            // If this line already has highlights, update ONLY highlighted words so normal text stays untouched
                            if (hasAnyHighlight && w.style == null) w
                            else mergeStyleIntoWord(w, project.globalStyle) { applyPresetStyle(it, preset.style) }
                        }
                    )
                }
            )
        }
        _toastMessage.value = "Applied \"${preset.name}\" to highlighted words"
    }

    fun applyPresetToAllSegments(preset: HighlightPreset) {
        val current = _currentProject.value ?: return
        val totalHighlighted = current.segments.sumOf { s -> s.words.count { it.style != null } }
        if (totalHighlighted == 0) {
            _toastMessage.value = "No highlighted words yet — select words in Highlight tab first"
            return
        }
        pushSnapshotAndApply { project ->
            project.copy(
                segments = project.segments.map { seg ->
                    seg.copy(
                        words = seg.words.map { w ->
                            // Strictly update ONLY highlighted words so normal line text stays 100% untouched
                            if (w.style != null) {
                                mergeStyleIntoWord(w, project.globalStyle) { applyPresetStyle(it, preset.style) }
                            } else w
                        }
                    )
                }
            )
        }
        _toastMessage.value = "Applied \"${preset.name}\" to $totalHighlighted highlight(s) — normal text untouched"
    }

    // ---- Backup & Restore (Colors, Fonts, Presets) ----

    fun exportBackup() {
        viewModelScope.launch {
            _backupState.value = BackupUiState(isWorking = true, statusMessage = "Creating backup…")
            val allProjects = repository.projects.first()
            val allSwatches = repository.swatches.first()
            val allFonts = repository.fonts.first()
            val allPresets = repository.highlightPresets.value
            val result = repository.exportBackup(allProjects, allSwatches, allFonts, allPresets)
            result.onSuccess { info ->
                val msg = "Saved ${info.colorCount} colors, ${info.customFontEmbeddedCount} custom fonts & ${info.presetCount} presets to ${info.savedLocation}"
                _backupState.value = BackupUiState(
                    isWorking = false,
                    lastExportedUri = info.uri,
                    statusMessage = msg,
                    isError = false
                )
                _toastMessage.value = "Backup saved!"
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "Backup failed."
                _backupState.value = BackupUiState(
                    isWorking = false,
                    statusMessage = msg,
                    isError = true
                )
                _toastMessage.value = msg
            }
        }
    }

    fun importBackup(uri: Uri) {
        viewModelScope.launch {
            _backupState.value = BackupUiState(isWorking = true, statusMessage = "Restoring backup…")
            val result = repository.importBackup(uri)
            result.onSuccess { summary ->
                val msg = "Restored +${summary.colorsAdded} colors, +${summary.fontsAdded} fonts, +${summary.presetsAdded} presets"
                _backupState.value = BackupUiState(
                    isWorking = false,
                    statusMessage = msg,
                    isError = false
                )
                _toastMessage.value = msg
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "Restore failed."
                _backupState.value = BackupUiState(
                    isWorking = false,
                    statusMessage = msg,
                    isError = true
                )
                _toastMessage.value = msg
            }
        }
    }

    fun shareLastBackup() {
        val uri = _backupState.value.lastExportedUri ?: return
        runCatching { repository.openBackupShareSheet(uri) }
            .onFailure { _toastMessage.value = "Could not open share sheet." }
    }

    fun clearBackupStatus() {
        _backupState.update { it.copy(statusMessage = null, isError = false) }
    }

    // ---- Eyedropper ----

    fun prepareEyedropperFrame() {
        val project = _currentProject.value ?: return
        val pos = _playbackMs.value
        viewModelScope.launch {
            val frame = withContext(Dispatchers.IO) {
                AudioExtractor.loadVideoFrame(project.videoPath, pos)
            }
            if (frame == null) {
                _toastMessage.value = "Could not capture video frame at this position."
            } else {
                _eyedropperFrame.value = frame
            }
        }
    }

    fun clearEyedropperFrame() {
        _eyedropperFrame.value = null
    }

    // ---- Animation Completion Slider ----

    fun beginAnimCompleteEdit() {
        pushSnapshotOnly()
    }

    fun updateSegmentAnimCompleteFraction(segmentId: String, fraction: Float?) {
        val current = _currentProject.value ?: return
        val clamped = fraction?.coerceIn(0.05f, 1.0f)
        val updated = current.copy(
            segments = current.segments.map { seg ->
                if (seg.id == segmentId) seg.copy(animationCompleteFraction = clamped) else seg
            },
            updatedAt = System.currentTimeMillis()
        )
        _currentProject.value = updated
        scheduleAutosave(updated)
    }

    // ---- Export (Background Foreground Service) ----

    fun startExport(format: ExportFormat) {
        val project = _currentProject.value ?: return
        flushAutosaveImmediately()
        _isPlaying.value = false
        ExportForegroundService.startExport(context, project, format)
    }

    fun cancelExport() {
        ExportForegroundService.cancelExport(context)
    }

    fun resetExportState() {
        ExportForegroundService.resetExportState()
    }

    fun shareExportResult(result: ExportResult) {
        runCatching { CaptionExporter.openShareSheet(context, result) }
            .onFailure { _toastMessage.value = "Could not open share sheet." }
    }

    fun openExportResult(result: ExportResult) {
        runCatching { CaptionExporter.openInGallery(context, result) }
            .onFailure { _toastMessage.value = "No app found to open this file." }
    }

    fun retrySaveExportToGallery(result: ExportResult) {
        viewModelScope.launch {
            val updated = CaptionExporter.retrySaveToGallery(context, result)
            ExportForegroundService.updateExportResult(updated)
            _toastMessage.value = if (updated.savedToGallery) {
                updated.galleryMessage
            } else {
                updated.saveError ?: "Could not save to Gallery."
            }
        }
    }
}
