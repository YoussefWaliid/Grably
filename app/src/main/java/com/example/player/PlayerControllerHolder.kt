package com.example.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.data.model.LocalMediaItem
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PlaybackUiState(
    val currentItem: LocalMediaItem? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val repeatOne: Boolean = false,
    val hasError: Boolean = false
)

class PlayerControllerHolder(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var tickerJob: Job? = null
    private var pendingPlayItem: LocalMediaItem? = null

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    val mediaController: MediaController?
        get() = controller

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying) startTicker() else stopTicker()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val buffering = playbackState == Player.STATE_BUFFERING
            val dur = controller?.duration?.takeIf { it > 0L } ?: _state.value.durationMs
            _state.update { it.copy(isBuffering = buffering, durationMs = dur) }
            if (playbackState == Player.STATE_ENDED) {
                _state.update { it.copy(isPlaying = false, positionMs = dur) }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            _state.update { it.copy(hasError = true, isPlaying = false, isBuffering = false) }
        }
    }

    fun connect() {
        if (controller != null || controllerFuture != null) return
        val sessionToken = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, sessionToken).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                runCatching {
                    val ctrl = future.get()
                    controller = ctrl
                    ctrl.addListener(listener)
                    pendingPlayItem?.let { item ->
                        pendingPlayItem = null
                        loadAndPlayInternal(ctrl, item)
                    }
                }
            },
            ContextCompat.getMainExecutor(context)
        )
    }

    fun playItem(item: LocalMediaItem) {
        _state.update {
            it.copy(
                currentItem = item,
                hasError = false,
                positionMs = 0L,
                durationMs = item.durationMs
            )
        }
        val ctrl = controller
        if (ctrl == null) {
            pendingPlayItem = item
            connect()
        } else {
            loadAndPlayInternal(ctrl, item)
        }
    }

    private fun loadAndPlayInternal(ctrl: MediaController, item: LocalMediaItem) {
        val metadata = MediaMetadata.Builder()
            .setTitle(item.title)
            .setArtist(item.relativeFolder)
            .setArtworkUri(item.thumbnailUri?.let { runCatching { Uri.parse(it) }.getOrNull() })
            .build()
        val mediaItem = MediaItem.Builder()
            .setUri(Uri.parse(item.contentUri))
            .setMediaId(item.contentUri)
            .setMimeType(item.mimeType)
            .setMediaMetadata(metadata)
            .build()
        ctrl.setMediaItem(mediaItem)
        ctrl.setPlaybackSpeed(_state.value.playbackSpeed)
        ctrl.repeatMode = if (_state.value.repeatOne) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        ctrl.prepare()
        ctrl.play()
        startTicker()
    }

    fun togglePlayPause() {
        val ctrl = controller ?: return
        if (ctrl.isPlaying) {
            ctrl.pause()
        } else {
            if (ctrl.playbackState == Player.STATE_ENDED) {
                ctrl.seekTo(0L)
            }
            ctrl.play()
        }
    }

    fun seekTo(positionMs: Long) {
        val ctrl = controller ?: return
        val clamped = positionMs.coerceAtLeast(0L)
        ctrl.seekTo(clamped)
        _state.update { it.copy(positionMs = clamped) }
    }

    fun seekBy(deltaMs: Long) {
        val ctrl = controller ?: return
        val maxDur = ctrl.duration.takeIf { it > 0L } ?: _state.value.durationMs
        val target = (ctrl.currentPosition + deltaMs).coerceIn(0L, maxOf(0L, maxDur))
        ctrl.seekTo(target)
        _state.update { it.copy(positionMs = target) }
    }

    fun cycleSpeed() {
        val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
        val current = _state.value.playbackSpeed
        val nextIdx = (speeds.indexOfFirst { it == current } + 1) % speeds.size
        val next = speeds[nextIdx]
        controller?.setPlaybackSpeed(next)
        _state.update { it.copy(playbackSpeed = next) }
    }

    fun toggleRepeatOne() {
        val next = !_state.value.repeatOne
        controller?.repeatMode = if (next) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        _state.update { it.copy(repeatOne = next) }
    }

    fun stopAndClear() {
        stopTicker()
        controller?.stop()
        controller?.clearMediaItems()
        _state.value = PlaybackUiState()
    }

    private fun startTicker() {
        if (tickerJob?.isActive == true) return
        tickerJob = scope.launch {
            while (true) {
                val ctrl = controller
                if (ctrl != null) {
                    val pos = ctrl.currentPosition.coerceAtLeast(0L)
                    val dur = ctrl.duration.takeIf { it > 0L } ?: _state.value.durationMs
                    _state.update { it.copy(positionMs = pos, durationMs = dur, isPlaying = ctrl.isPlaying) }
                }
                delay(400L)
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    fun release() {
        stopTicker()
        controller?.removeListener(listener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        controller = null
    }
}
