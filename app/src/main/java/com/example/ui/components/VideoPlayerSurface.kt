package com.example.ui.components

import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.os.Build
import android.view.Surface
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import java.io.File

@Composable
fun VideoPlayerSurface(
    videoPath: String,
    isPlaying: Boolean,
    seekRequestMs: Long?,
    onSeekConsumed: () -> Unit,
    onPositionUpdate: (Long) -> Unit,
    onPlaybackCompleted: () -> Unit,
    onDurationDetected: (Long) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val currentOnPos by rememberUpdatedState(onPositionUpdate)
    val currentOnComplete by rememberUpdatedState(onPlaybackCompleted)
    val currentOnDuration by rememberUpdatedState(onDurationDetected)
    val currentOnSeekConsumed by rememberUpdatedState(onSeekConsumed)
    val currentIsPlaying by rememberUpdatedState(isPlaying)
    val currentSeekRequestMs by rememberUpdatedState(seekRequestMs)

    var mediaPlayer by remember(videoPath) { mutableStateOf<MediaPlayer?>(null) }
    var activeSurface by remember(videoPath) { mutableStateOf<Surface?>(null) }
    var isPrepared by remember(videoPath) { mutableStateOf(false) }
    var isReleased by remember(videoPath) { mutableStateOf(false) }
    var preparedVideoW by remember(videoPath) { mutableStateOf(0) }
    var preparedVideoH by remember(videoPath) { mutableStateOf(0) }

    fun releasePlayerSafely() {
        if (isReleased) return
        isReleased = true
        isPrepared = false
        val mp = mediaPlayer
        mediaPlayer = null
        runCatching {
            mp?.setOnPreparedListener(null)
            mp?.setOnCompletionListener(null)
            mp?.setOnErrorListener(null)
            mp?.stop()
        }
        runCatching { mp?.release() }
        val sf = activeSurface
        activeSurface = null
        runCatching { sf?.release() }
    }

    LaunchedEffect(isPlaying, isPrepared) {
        val player = mediaPlayer ?: return@LaunchedEffect
        if (!isPrepared || isReleased) return@LaunchedEffect
        runCatching {
            if (isPlaying && !player.isPlaying) {
                player.start()
            } else if (!isPlaying && player.isPlaying) {
                player.pause()
            }
        }
    }

    LaunchedEffect(seekRequestMs, isPrepared) {
        val target = (seekRequestMs ?: return@LaunchedEffect).coerceAtLeast(0L)
        val player = mediaPlayer ?: return@LaunchedEffect
        if (!isPrepared || isReleased) return@LaunchedEffect
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                player.seekTo(target, MediaPlayer.SEEK_CLOSEST)
            } else {
                player.seekTo(target.toInt())
            }
            currentOnPos(target)
        }
        currentOnSeekConsumed()
    }

    LaunchedEffect(isPlaying, isPrepared) {
        while (isPlaying && isPrepared && !isReleased) {
            val player = mediaPlayer ?: break
            runCatching {
                if (player.isPlaying) {
                    val pos = player.currentPosition.toLong().coerceAtLeast(0L)
                    currentOnPos(pos)
                }
            }
            delay(33L)
        }
    }

    DisposableEffect(videoPath) {
        isReleased = false
        onDispose {
            releasePlayerSafely()
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            TextureView(ctx).apply {
                val tv = this
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(
                        surfaceTexture: SurfaceTexture,
                        width: Int,
                        height: Int
                    ) {
                        val file = File(videoPath)
                        if (!file.exists()) return
                        releasePlayerSafely()
                        isReleased = false
                        val surface = Surface(surfaceTexture)
                        activeSurface = surface
                        runCatching {
                            val mp = MediaPlayer().apply {
                                setSurface(surface)
                                setDataSource(videoPath)
                                isLooping = false
                                setOnPreparedListener { prepared ->
                                    if (isReleased) return@setOnPreparedListener
                                    isPrepared = true
                                    preparedVideoW = prepared.videoWidth
                                    preparedVideoH = prepared.videoHeight
                                    updateTextureScale(tv, preparedVideoW, preparedVideoH)
                                    val dur = runCatching { prepared.duration.toLong() }.getOrDefault(0L)
                                    if (dur > 0L) currentOnDuration(dur)
                                    val pendingSeek = currentSeekRequestMs
                                    if (pendingSeek != null) {
                                        val safeSeek = pendingSeek.coerceIn(0L, if (dur > 0L) dur else Long.MAX_VALUE)
                                        runCatching {
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                                prepared.seekTo(safeSeek, MediaPlayer.SEEK_CLOSEST)
                                            } else {
                                                prepared.seekTo(safeSeek.toInt())
                                            }
                                            currentOnPos(safeSeek)
                                        }
                                        currentOnSeekConsumed()
                                    } else {
                                        runCatching { prepared.seekTo(1) }
                                    }
                                    if (currentIsPlaying) {
                                        runCatching { prepared.start() }
                                    }
                                }
                                setOnCompletionListener {
                                    if (!isReleased) currentOnComplete()
                                }
                                setOnErrorListener { _, _, _ ->
                                    isPrepared = false
                                    true
                                }
                                prepareAsync()
                            }
                            mediaPlayer = mp
                        }
                    }

                    override fun onSurfaceTextureSizeChanged(
                        surface: SurfaceTexture,
                        width: Int,
                        height: Int
                    ) {
                        if (isPrepared && !isReleased && preparedVideoW > 0 && preparedVideoH > 0) {
                            updateTextureScale(tv, preparedVideoW, preparedVideoH)
                        }
                    }

                    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                        releasePlayerSafely()
                        return true
                    }

                    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
                }
            }
        }
    )
}

private fun updateTextureScale(textureView: TextureView, videoWidth: Int, videoHeight: Int) {
    if (videoWidth <= 0 || videoHeight <= 0) return
    val viewWidth = textureView.width.toFloat()
    val viewHeight = textureView.height.toFloat()
    if (viewWidth <= 0f || viewHeight <= 0f) return

    val videoAspect = videoWidth.toFloat() / videoHeight.toFloat()
    val viewAspect = viewWidth / viewHeight

    val scaleX: Float
    val scaleY: Float
    if (videoAspect > viewAspect) {
        scaleX = 1f
        scaleY = (viewAspect / videoAspect)
    } else {
        scaleX = (videoAspect / viewAspect)
        scaleY = 1f
    }

    val matrix = Matrix()
    matrix.setScale(scaleX, scaleY, viewWidth / 2f, viewHeight / 2f)
    textureView.setTransform(matrix)
}
