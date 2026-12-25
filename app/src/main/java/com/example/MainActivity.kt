package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ai.configureAppCheck
import com.example.data.model.ExportFormat
import com.example.data.model.TranscriptionOptions
import com.example.ui.components.SmartShareSheet
import com.example.ui.screens.EditorScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ProcessingScreen
import com.example.ui.theme.CapBackground
import com.example.ui.theme.CapEditTheme
import com.example.ui.theme.CapSheet
import com.example.ui.theme.CapSuccess
import com.example.ui.theme.CapTextPrimary
import com.example.ui.theme.CapTextSecondary
import com.example.ui.viewmodel.AppScreen
import com.example.ui.viewmodel.CapEditViewModel
import com.example.ui.viewmodel.ImportLaunchMode
import java.io.File

class MainActivity : ComponentActivity() {
    private val viewModel: CapEditViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before any UI or Firebase ops
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        setContent {
            CapEditTheme {
                val screen by viewModel.screen.collectAsStateWithLifecycle()
                val projects by viewModel.projects.collectAsStateWithLifecycle()
                val pendingImport by viewModel.pendingImport.collectAsStateWithLifecycle()
                val currentProject by viewModel.currentProject.collectAsStateWithLifecycle()
                val editorMode by viewModel.editorMode.collectAsStateWithLifecycle()
                val selectedWordIds by viewModel.selectedWordIds.collectAsStateWithLifecycle()
                val isPlaying by viewModel.isPlaying.collectAsStateWithLifecycle()
                val playbackMs by viewModel.playbackMs.collectAsStateWithLifecycle()
                val seekRequestMs by viewModel.seekRequestMs.collectAsStateWithLifecycle()
                val isFullscreen by viewModel.isFullscreen.collectAsStateWithLifecycle()
                val canUndo by viewModel.canUndo.collectAsStateWithLifecycle()
                val canRedo by viewModel.canRedo.collectAsStateWithLifecycle()
                val fonts by viewModel.fonts.collectAsStateWithLifecycle()
                val swatches by viewModel.swatches.collectAsStateWithLifecycle()
                val highlightPresets by viewModel.highlightPresets.collectAsStateWithLifecycle()
                val backupState by viewModel.backupState.collectAsStateWithLifecycle()
                val smartShareState by viewModel.smartShareState.collectAsStateWithLifecycle()
                val demoState by viewModel.demoState.collectAsStateWithLifecycle()
                val transcriptionState by viewModel.transcriptionState.collectAsStateWithLifecycle()
                val exportState by viewModel.exportState.collectAsStateWithLifecycle()
                val eyedropperFrame by viewModel.eyedropperFrame.collectAsStateWithLifecycle()
                val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()

                LaunchedEffect(toastMessage) {
                    toastMessage?.let { msg ->
                        Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
                        viewModel.consumeToast()
                    }
                }

                // Zero-permission Photo Picker for importing video
                val videoPickerLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.PickVisualMedia()
                ) { uri ->
                    if (uri != null) {
                        viewModel.onVideoSelected(uri)
                    }
                }

                // Camera recording via FileProvider
                var pendingCaptureUri by remember { mutableStateOf<Uri?>(null) }
                val captureVideoLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.CaptureVideo()
                ) { success ->
                    val uri = pendingCaptureUri
                    pendingCaptureUri = null
                    if (success && uri != null) {
                        viewModel.onVideoSelected(uri)
                    }
                }

                fun launchCameraCapture() {
                    runCatching {
                        val captureDir = File(cacheDir, "captured").apply { mkdirs() }
                        val outFile = File(captureDir, "rec_${System.currentTimeMillis()}.mp4")
                        val uri = FileProvider.getUriForFile(
                            this@MainActivity,
                            "${packageName}.fileprovider",
                            outFile
                        )
                        pendingCaptureUri = uri
                        captureVideoLauncher.launch(uri)
                    }.onFailure {
                        viewModel.showToast("Camera capture is unavailable on this device.")
                    }
                }

                val cameraPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { granted ->
                    if (granted) launchCameraCapture()
                    else viewModel.showToast("Camera permission is needed to record a video.")
                }

                // Custom .ttf / .otf font uploader (zero-permission SAF picker)
                val fontPickerLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) {
                        val name = contentResolver.query(
                            uri,
                            arrayOf(OpenableColumns.DISPLAY_NAME),
                            null,
                            null,
                            null
                        )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                            ?: "CustomFont.ttf"
                        viewModel.importCustomFont(uri, name)
                    }
                }

                // Offline .srt file picker for pending video import
                val srtPendingPickerLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) {
                        viewModel.importSrtForPendingImport(uri)
                    }
                }

                // Offline .srt file picker for open editor project
                val srtEditorPickerLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) {
                        viewModel.importSrtIntoCurrentProject(uri)
                    }
                }

                // Backup .json restore picker (colors, fonts & presets)
                val backupImportLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) {
                        viewModel.importBackup(uri)
                    }
                }

                // Android 13+ notification permission for live background export progress (never blocks export)
                var pendingExportFormat by remember { mutableStateOf<ExportFormat?>(null) }
                val notificationPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) {
                    val fmt = pendingExportFormat
                    pendingExportFormat = null
                    if (fmt != null) {
                        viewModel.startExport(fmt)
                    }
                }

                fun launchExportWithNotificationPrompt(format: ExportFormat) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(
                            this@MainActivity,
                            Manifest.permission.POST_NOTIFICATIONS
                        ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        pendingExportFormat = format
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        viewModel.startExport(format)
                    }
                }

                Box(modifier = Modifier.fillMaxSize()) {
                when (screen) {
                    AppScreen.Home -> {
                        val homeColorCount = remember(projects, swatches, highlightPresets) {
                            com.example.data.model.collectUsedColors(projects, swatches, highlightPresets).size
                        }
                        val homeCustomFontCount = remember(fonts) { fonts.count { !it.isBundled } }
                        HomeScreen(
                            projects = projects,
                            pendingImport = pendingImport,
                            colorCount = homeColorCount,
                            customFontCount = homeCustomFontCount,
                            presetCount = highlightPresets.size,
                            backupState = backupState,
                            demoState = demoState,
                            onOpenDemo = viewModel::openOrGenerateDemoProject,
                            onCancelDemo = viewModel::cancelDemoGeneration,
                            onDismissDemoError = viewModel::dismissDemoError,
                            onExportBackup = viewModel::exportBackup,
                            onImportBackup = {
                                backupImportLauncher.launch(arrayOf("application/json", "*/*"))
                            },
                            onShareBackup = viewModel::shareLastBackup,
                            onClearBackupStatus = viewModel::clearBackupStatus,
                            onImportAiEdit = {
                                viewModel.setImportLaunchMode(ImportLaunchMode.AI_EDIT)
                                videoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                )
                            },
                            onImportManualEdit = {
                                viewModel.setImportLaunchMode(ImportLaunchMode.MANUAL_EDIT)
                                videoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                )
                            },
                            onRecordVideo = {
                                val hasCam = ContextCompat.checkSelfPermission(
                                    this@MainActivity,
                                    Manifest.permission.CAMERA
                                ) == PackageManager.PERMISSION_GRANTED
                                if (hasCam) launchCameraCapture()
                                else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            },
                            onOpenProject = viewModel::openProject,
                            onDeleteProject = viewModel::deleteProject,
                            onUpdatePendingOptions = viewModel::updatePendingOptions,
                            onPickSrtForPending = {
                                srtPendingPickerLauncher.launch(arrayOf("*/*"))
                            },
                            onOpenSmartShareForPending = viewModel::openSmartShareForPendingImport,
                            onStartAutoCaptions = viewModel::startAutoCaptionsForPendingImport,
                            onSkipCaptions = viewModel::createProjectWithoutCaptions,
                            onDismissPendingImport = viewModel::dismissPendingImport
                        )
                    }

                    AppScreen.Processing -> {
                        ProcessingScreen(
                            state = transcriptionState,
                            onRetry = viewModel::retryTranscription,
                            onOpenSmartShare = viewModel::openSmartShareFromFailureScreen,
                            onEditManually = viewModel::openEditorManuallyAfterFailure,
                            onCancel = viewModel::cancelTranscription
                        )
                    }

                    AppScreen.Editor -> {
                        val proj = currentProject
                        if (proj != null) {
                            EditorScreen(
                                project = proj,
                                editorMode = editorMode,
                                selectedWordIds = selectedWordIds,
                                isPlaying = isPlaying,
                                playbackMs = playbackMs,
                                seekRequestMs = seekRequestMs,
                                isFullscreen = isFullscreen,
                                canUndo = canUndo,
                                canRedo = canRedo,
                                fonts = fonts,
                                swatches = swatches,
                                highlightPresets = highlightPresets,
                                backupState = backupState,
                                exportState = exportState,
                                eyedropperFrame = eyedropperFrame,
                                onClose = viewModel::closeEditor,
                                onTogglePlayPause = viewModel::togglePlayPause,
                                onSetPlaying = viewModel::setPlaying,
                                onUpdatePlaybackMs = viewModel::updatePlaybackPosition,
                                onSeekConsumed = viewModel::consumeSeekRequest,
                                onSeekTo = viewModel::seekTo,
                                onToggleFullscreen = viewModel::toggleFullscreen,
                                onExitFullscreen = viewModel::exitFullscreen,
                                onUndo = viewModel::undo,
                                onRedo = viewModel::redo,
                                onWordTapped = viewModel::onWordTapped,
                                onToggleWordSelection = viewModel::toggleWordSelection,
                                onClearSelection = viewModel::clearSelection,
                                onUpdateDisplayTextOverride = { text ->
                                    viewModel.updateWordDisplayTextOverride(selectedWordIds, text)
                                },
                                onClearHighlightForSelected = viewModel::clearHighlightForSelectedWords,
                                onSaveHighlightPreset = viewModel::saveHighlightPreset,
                                onDeleteHighlightPreset = viewModel::deleteHighlightPreset,
                                onApplyPresetToSelected = viewModel::applyPresetToSelectedWords,
                                onApplyPresetToAllLines = viewModel::applyPresetToAllSegments,
                                onSelectSegment = viewModel::selectSegment,
                                onTrimSegmentStart = viewModel::beginSegmentTrim,
                                onUpdateSegmentTiming = viewModel::updateSegmentTimingLive,
                                onMoveSegment = viewModel::moveSegmentTimingLive,
                                onUpdateSegmentText = viewModel::updateSegmentText,
                                onCutSegment = viewModel::cutSegmentAtTime,
                                onDeleteSegment = viewModel::deleteSegment,
                                onAddManualWord = viewModel::addManualWordAtCurrentTime,
                                onApplyStyleToSelected = viewModel::applyStyleToSelectedWords,
                                onUpdateGlobalStyle = viewModel::updateGlobalStyle,
                                onSelectPositionPreset = viewModel::updatePositionPreset,
                                onBeginBoxDrag = viewModel::beginBoxDrag,
                                onUpdateBoxOffset = viewModel::updateBoxOffset,
                                onUpdateSegmentBoxSize = viewModel::updateSegmentBoxSize,
                                onResetSegmentBoxSize = viewModel::resetSegmentBoxSize,
                                onApplyBoxPositionToAll = viewModel::applyBoxPositionToAll,
                                onResetBoxPosition = viewModel::resetBoxPosition,
                                onBeginRotationDrag = viewModel::beginRotationDrag,
                                onUpdateGlobalRotation = viewModel::updateGlobalRotation,
                                onSetGlobalRotationImmediate = viewModel::setGlobalRotationImmediate,
                                onToggleRotationLock = viewModel::toggleGlobalRotationLock,
                                onResetRotation = viewModel::resetGlobalRotation,
                                onApplyAnimationAll = { anim, dur, dir, spd ->
                                    viewModel.applyAnimationToAllSegments(
                                        animation = anim,
                                        durationMs = dur,
                                        direction = dir,
                                        speed = spd,
                                        autoPreview = true
                                    )
                                },
                                onUpdateEasingCurve = { curve ->
                                    viewModel.updateEasingCurve(curve, autoPreview = false)
                                },
                                onAddOrUpdateKeyframe = { segId, frac ->
                                    viewModel.addOrUpdateKeyframe(segId, frac, autoPreview = false)
                                },
                                onUpdateKeyframe = { segId, kfId, transform ->
                                    viewModel.updateKeyframeById(segId, kfId, transform)
                                },
                                onDeleteKeyframe = viewModel::deleteKeyframe,
                                onClearKeyframes = viewModel::clearKeyframes,
                                onPreviewSegment = viewModel::previewSegmentOnce,
                                onImportSrt = {
                                    srtEditorPickerLauncher.launch(arrayOf("*/*"))
                                },
                                onOpenSmartShare = viewModel::openSmartShareForCurrentProject,
                                onAutoHighlight = viewModel::autoHighlightCurrentProject,
                                onRebalanceSegments = viewModel::rebalanceSegmentsAndFixTiming,
                                onReTranscribe = viewModel::reTranscribeCurrentProject,
                                onAddSwatch = viewModel::addCustomSwatch,
                                onDeleteSwatch = viewModel::deleteCustomSwatch,
                                onUploadFont = {
                                    fontPickerLauncher.launch(arrayOf("*/*"))
                                },
                                onDeleteFont = viewModel::deleteCustomFont,
                                onExportBackup = viewModel::exportBackup,
                                onImportBackup = {
                                    backupImportLauncher.launch(arrayOf("application/json", "*/*"))
                                },
                                onShareBackup = viewModel::shareLastBackup,
                                onClearBackupStatus = viewModel::clearBackupStatus,
                                onPrepareEyedropper = viewModel::prepareEyedropperFrame,
                                onClearEyedropper = viewModel::clearEyedropperFrame,
                                onBeginAnimCompleteEdit = viewModel::beginAnimCompleteEdit,
                                onUpdateSegmentAnimComplete = viewModel::updateSegmentAnimCompleteFraction,
                                onStartExport = ::launchExportWithNotificationPrompt,
                                onCancelExport = viewModel::cancelExport,
                                onResetExportState = viewModel::resetExportState,
                                onShareExport = viewModel::shareExportResult,
                                onOpenExport = viewModel::openExportResult,
                                onRetrySaveToGallery = viewModel::retrySaveExportToGallery,
                                onDurationDetected = viewModel::syncProjectDurationIfNeeded
                            )
                        }
                    }
                }

                // Floating 1-tap Clipboard Auto-Detect Banner when returning from Gemini/ChatGPT/Claude
                AnimatedVisibility(
                    visible = smartShareState.showClipboardAutoBanner &&
                        !smartShareState.detectedClipboardSrt.isNullOrBlank() &&
                        smartShareState.detectedClipboardCueCount > 0,
                    enter = slideInVertically { -it } + fadeIn(),
                    exit = slideOutVertically { -it } + fadeOut(),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    val clipText = smartShareState.detectedClipboardSrt.orEmpty()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(CapSheet)
                            .border(1.5.dp, CapSuccess.copy(alpha = 0.8f), RoundedCornerShape(16.dp))
                            .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = CapSuccess,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "SRT detected in clipboard!",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = CapTextPrimary
                            )
                            Text(
                                "${smartShareState.detectedClipboardCueCount} lines ready to apply",
                                fontSize = 11.sp,
                                color = CapTextSecondary
                            )
                        }
                        Button(
                            onClick = { viewModel.applySmartShareSubtitleText(clipText) },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CapSuccess,
                                contentColor = CapBackground
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("Apply", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                        IconButton(onClick = viewModel::dismissClipboardAutoBanner) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Dismiss detected SRT",
                                tint = CapTextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                if (smartShareState.isSheetVisible) {
                    val sheetTitle = when {
                        smartShareState.isForPendingImport && pendingImport != null -> pendingImport!!.metadata.title
                        currentProject != null -> currentProject!!.title
                        pendingImport != null -> pendingImport!!.metadata.title
                        else -> transcriptionState.projectTitle.ifBlank { "Clip" }
                    }
                    val sheetDuration = when {
                        smartShareState.isForPendingImport && pendingImport != null -> pendingImport!!.metadata.durationMs
                        currentProject != null -> currentProject!!.durationMs
                        pendingImport != null -> pendingImport!!.metadata.durationMs
                        else -> transcriptionState.durationMs.takeIf { it > 0L } ?: 30_000L
                    }
                    val sheetOptions = when {
                        smartShareState.isForPendingImport && pendingImport != null -> pendingImport!!.options
                        currentProject != null -> TranscriptionOptions(language = currentProject!!.language)
                        else -> transcriptionState.options
                    }
                    SmartShareSheet(
                        clipTitle = sheetTitle,
                        durationMs = sheetDuration,
                        initialOptions = sheetOptions,
                        isPreparingShare = smartShareState.isPreparingShare,
                        shareStatusMessage = smartShareState.shareStatusMessage,
                        detectedClipboardSrt = smartShareState.detectedClipboardSrt,
                        detectedClipboardCueCount = smartShareState.detectedClipboardCueCount,
                        onShareToAi = { app, sendVideo, opts ->
                            viewModel.shareClipToExternalAi(this@MainActivity, app, sendVideo, opts)
                        },
                        onCopyPromptOnly = viewModel::copySmartSharePromptOnly,
                        onApplySubtitleText = viewModel::applySmartShareSubtitleText,
                        onPickSubtitleFile = {
                            if (smartShareState.isForPendingImport && pendingImport != null) {
                                srtPendingPickerLauncher.launch(arrayOf("*/*"))
                            } else {
                                srtEditorPickerLauncher.launch(arrayOf("*/*"))
                            }
                        },
                        onRefreshClipboard = {
                            viewModel.refreshClipboardSubtitleOffer(showGlobalBanner = false)
                        },
                        onDismiss = viewModel::dismissSmartShareSheet
                    )
                }
                }
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            viewModel.onAppRegainedFocus()
        }
    }
}
