package com.example.media

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.model.ExportFormat
import com.example.data.model.Project
import com.example.ui.viewmodel.ExportUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

/**
 * Foreground service that runs video/caption exports reliably in the background
 * with a live progress notification, cancel action, and completion/error status.
 *
 * Uses monotonic job IDs and startId-scoped stopSelf(startId) so repeated/back-to-back
 * exports never cancel or overwrite each other during teardown. Includes an in-process
 * fallback coroutine if Android 12+ blocks foreground service launch.
 */
class ExportForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var exportJob: Job? = null
    private var lastNotifyTimeMs: Long = 0L
    private var lastNotifyPct: Int = -1

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        latestStartId = startId
        when (intent?.action) {
            ACTION_CANCEL_EXPORT -> {
                cancelActiveExport(startId)
                return START_NOT_STICKY
            }
            ACTION_START_EXPORT -> {
                val formatName = intent.getStringExtra(EXTRA_FORMAT)
                val format = runCatching {
                    if (formatName != null) ExportFormat.valueOf(formatName) else ExportFormat.BURNED_MP4
                }.getOrDefault(ExportFormat.BURNED_MP4)
                val requestId = intent.getLongExtra(EXTRA_JOB_ID, -1L)
                val project = pendingProject
                pendingProject = null

                val initialTitle = project?.title ?: "CapEdit"
                promoteToForeground(
                    buildProgressNotification(
                        title = "Exporting $initialTitle",
                        text = "Preparing export…",
                        progressPct = 2,
                        indeterminate = true
                    )
                )

                // If another export superseded this request before onStartCommand arrived, do not overwrite it
                if (requestId > 0L && requestId != activeJobId.get()) {
                    if (startId == latestStartId) stopForegroundAndSelf(startId)
                    return START_NOT_STICKY
                }

                if (project == null) {
                    _exportState.value = ExportUiState(
                        isExporting = false,
                        format = format,
                        error = "No active project found for export."
                    )
                    stopForegroundAndSelf(startId)
                    return START_NOT_STICKY
                }

                val jobId = if (requestId > 0L) requestId else activeJobId.incrementAndGet()
                startExportJob(project, format, jobId, startId)
                return START_NOT_STICKY
            }
            else -> {
                stopForegroundAndSelf(startId)
                return START_NOT_STICKY
            }
        }
    }

    override fun onDestroy() {
        exportJob?.cancel()
        exportJob = null
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startExportJob(project: Project, format: ExportFormat, jobId: Long, myStartId: Int) {
        exportJob?.cancel()
        fallbackJob?.cancel()
        fallbackJob = null
        lastNotifyTimeMs = 0L
        lastNotifyPct = -1

        _exportState.value = ExportUiState(
            isExporting = true,
            format = format,
            progress = 0.02f,
            message = "Preparing export…"
        )

        exportJob = serviceScope.launch {
            try {
                val res = CaptionExporter.exportProject(
                    context = applicationContext,
                    project = project,
                    format = format,
                    onProgress = { progress, message ->
                        if (activeJobId.get() != jobId) return@exportProject
                        val safeProgress = progress.coerceIn(0f, 1f)
                        _exportState.update {
                            it.copy(
                                isExporting = true,
                                format = format,
                                progress = safeProgress,
                                message = message
                            )
                        }
                        maybePostProgressNotification(
                            title = "Exporting ${project.title}",
                            message = message,
                            progressPct = (safeProgress * 100f).toInt().coerceIn(0, 100)
                        )
                    }
                )

                if (activeJobId.get() != jobId) return@launch

                res.onSuccess { exportResult ->
                    _exportState.value = ExportUiState(
                        isExporting = false,
                        format = format,
                        progress = 1f,
                        message = exportResult.galleryMessage,
                        result = exportResult
                    )
                    postFinishedNotification(
                        title = if (exportResult.savedToGallery) "Export complete" else "Gallery save failed",
                        text = if (exportResult.savedToGallery) {
                            exportResult.galleryMessage
                        } else {
                            exportResult.saveError ?: exportResult.galleryMessage
                        },
                        isError = !exportResult.savedToGallery
                    )
                }.onFailure { err ->
                    val errMsg = err.localizedMessage ?: "Export failed."
                    _exportState.value = ExportUiState(
                        isExporting = false,
                        format = format,
                        error = errMsg
                    )
                    postFinishedNotification(
                        title = "Export failed",
                        text = errMsg,
                        isError = true
                    )
                }
            } catch (e: CancellationException) {
                if (activeJobId.get() == jobId) {
                    _exportState.value = ExportUiState()
                }
                throw e
            } catch (t: Throwable) {
                if (activeJobId.get() == jobId) {
                    val errMsg = t.localizedMessage ?: "Export failed."
                    _exportState.value = ExportUiState(
                        isExporting = false,
                        format = format,
                        error = errMsg
                    )
                    postFinishedNotification(
                        title = "Export failed",
                        text = errMsg,
                        isError = true
                    )
                }
            } finally {
                if (activeJobId.get() == jobId && myStartId == latestStartId) {
                    stopForegroundAndSelf(myStartId)
                }
            }
        }
    }

    private fun cancelActiveExport(myStartId: Int) {
        activeJobId.incrementAndGet()
        exportJob?.cancel()
        exportJob = null
        fallbackJob?.cancel()
        fallbackJob = null
        _exportState.value = ExportUiState()
        stopForegroundAndSelf(myStartId)
    }

    private fun promoteToForeground(notification: Notification) {
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        runCatching {
            ServiceCompat.startForeground(this, NOTIF_ID_PROGRESS, notification, fgsType)
        }.onFailure {
            runCatching { startForeground(NOTIF_ID_PROGRESS, notification) }
        }
    }

    private fun stopForegroundAndSelf(startId: Int) {
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        stopSelf(startId)
    }

    private fun maybePostProgressNotification(title: String, message: String, progressPct: Int) {
        val now = System.currentTimeMillis()
        if (now - lastNotifyTimeMs < 300L && kotlin.math.abs(progressPct - lastNotifyPct) < 2) {
            return
        }
        lastNotifyTimeMs = now
        lastNotifyPct = progressPct
        val notification = buildProgressNotification(
            title = title,
            text = "$progressPct% • $message",
            progressPct = progressPct,
            indeterminate = progressPct <= 1
        )
        runCatching { notificationManager().notify(NOTIF_ID_PROGRESS, notification) }
    }

    private fun postFinishedNotification(title: String, text: String, isError: Boolean) {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPending = PendingIntent.getActivity(
            this,
            REQ_OPEN_APP,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_DONE_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(contentPending)
            .setAutoCancel(true)
            .setPriority(if (isError) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .build()
        runCatching { notificationManager().notify(NOTIF_ID_DONE, notification) }
    }

    private fun buildProgressNotification(
        title: String,
        text: String,
        progressPct: Int,
        indeterminate: Boolean
    ): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPending = PendingIntent.getActivity(
            this,
            REQ_OPEN_APP,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val cancelIntent = Intent(this, ExportForegroundService::class.java).apply {
            action = ACTION_CANCEL_EXPORT
        }
        val cancelPending = PendingIntent.getService(
            this,
            REQ_CANCEL,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_PROGRESS_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setProgress(100, progressPct.coerceIn(0, 100), indeterminate)
            .setContentIntent(contentPending)
            .addAction(0, "Cancel", cancelPending)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun ensureNotificationChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = notificationManager()
        val progressChannel = NotificationChannel(
            CHANNEL_PROGRESS_ID,
            "Background Export Progress",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Shows live progress while CapEdit exports videos in the background."
            setShowBadge(false)
        }
        val doneChannel = NotificationChannel(
            CHANNEL_DONE_ID,
            "Export Finished Alerts",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Notifies when a background export completes or fails."
        }
        nm.createNotificationChannel(progressChannel)
        nm.createNotificationChannel(doneChannel)
    }

    private fun notificationManager(): NotificationManager =
        getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    companion object {
        private const val ACTION_START_EXPORT = "com.example.action.START_EXPORT"
        private const val ACTION_CANCEL_EXPORT = "com.example.action.CANCEL_EXPORT"
        private const val EXTRA_FORMAT = "extra_export_format"
        private const val EXTRA_JOB_ID = "extra_export_job_id"

        private const val CHANNEL_PROGRESS_ID = "capedit_export_progress"
        private const val CHANNEL_DONE_ID = "capedit_export_done"
        private const val NOTIF_ID_PROGRESS = 4101
        private const val NOTIF_ID_DONE = 4102
        private const val REQ_OPEN_APP = 5101
        private const val REQ_CANCEL = 5102

        private val activeJobId = AtomicLong(0L)
        private val fallbackScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        @Volatile
        private var fallbackJob: Job? = null

        @Volatile
        private var latestStartId: Int = 0

        @Volatile
        private var pendingProject: Project? = null

        private val _exportState = MutableStateFlow(ExportUiState())
        val exportState: StateFlow<ExportUiState> = _exportState.asStateFlow()

        fun startExport(context: Context, project: Project, format: ExportFormat) {
            val appCtx = context.applicationContext
            val jobId = activeJobId.incrementAndGet()
            fallbackJob?.cancel()
            fallbackJob = null
            pendingProject = project
            _exportState.value = ExportUiState(
                isExporting = true,
                format = format,
                progress = 0.02f,
                message = "Starting background export…"
            )
            val intent = Intent(appCtx, ExportForegroundService::class.java).apply {
                action = ACTION_START_EXPORT
                putExtra(EXTRA_FORMAT, format.name)
                putExtra(EXTRA_JOB_ID, jobId)
            }
            try {
                ContextCompat.startForegroundService(appCtx, intent)
            } catch (_: Throwable) {
                // Fallback if Android 12+ blocks foreground service launch (e.g. immediately after returning from Gallery/Share)
                pendingProject = null
                runInProcessFallback(appCtx, project, format, jobId)
            }
        }

        private fun runInProcessFallback(
            appContext: Context,
            project: Project,
            format: ExportFormat,
            jobId: Long
        ) {
            fallbackJob = fallbackScope.launch {
                try {
                    val res = CaptionExporter.exportProject(
                        context = appContext,
                        project = project,
                        format = format,
                        onProgress = { progress, message ->
                            if (activeJobId.get() != jobId) return@exportProject
                            _exportState.update {
                                it.copy(
                                    isExporting = true,
                                    format = format,
                                    progress = progress.coerceIn(0f, 1f),
                                    message = message
                                )
                            }
                        }
                    )
                    if (activeJobId.get() != jobId) return@launch
                    res.onSuccess { exportResult ->
                        _exportState.value = ExportUiState(
                            isExporting = false,
                            format = format,
                            progress = 1f,
                            message = exportResult.galleryMessage,
                            result = exportResult
                        )
                    }.onFailure { err ->
                        _exportState.value = ExportUiState(
                            isExporting = false,
                            format = format,
                            error = err.localizedMessage ?: "Export failed."
                        )
                    }
                } catch (e: CancellationException) {
                    if (activeJobId.get() == jobId) {
                        _exportState.value = ExportUiState()
                    }
                    throw e
                } catch (t: Throwable) {
                    if (activeJobId.get() == jobId) {
                        _exportState.value = ExportUiState(
                            isExporting = false,
                            format = format,
                            error = t.localizedMessage ?: "Export failed."
                        )
                    }
                }
            }
        }

        fun cancelExport(context: Context) {
            activeJobId.incrementAndGet()
            fallbackJob?.cancel()
            fallbackJob = null
            pendingProject = null
            val intent = Intent(context.applicationContext, ExportForegroundService::class.java).apply {
                action = ACTION_CANCEL_EXPORT
            }
            runCatching { context.applicationContext.startService(intent) }
                .onFailure { _exportState.value = ExportUiState() }
            _exportState.value = ExportUiState()
        }

        fun resetExportState() {
            if (!_exportState.value.isExporting) {
                _exportState.value = ExportUiState()
            }
        }

        fun updateExportResult(updated: ExportResult) {
            _exportState.update {
                it.copy(
                    isExporting = false,
                    progress = 1f,
                    message = updated.galleryMessage,
                    result = updated,
                    error = null
                )
            }
        }
    }
}
