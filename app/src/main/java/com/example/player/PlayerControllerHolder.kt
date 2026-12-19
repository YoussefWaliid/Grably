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
import com.example.data.local.PreferencesRepository
import com.example.data.model.AspectRatioMode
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
    val aspectRatioMode: AspectRatioMode = AspectRatioMode.FIT,
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
    val resumedFromMs: Long = 0L,
    val hasError: Boolean = false
)

class PlayerControllerHolder(
    private val context: Context,
    private val preferencesRepository: PreferencesRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var tickerJob: Job? = null
    private var pendingStart: Pair<LocalMediaItem, List<LocalMediaItem>>? = null
    private var queueItems: List<LocalMediaItem> = emptyList()
    private var lastSavedTick = 0

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    val mediaController: MediaController?
        get() = controller

    init {
        scope.launch {
            val savedSpeed = preferencesRepository.getPlaybackSpeed()
            _state.update { it.copy(playbackSpeed = savedSpeed) }
            controller?.setPlaybackSpeed(savedSpeed)
        }
    }

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying) {
                startTicker()
            } else {
                persistCurrentPosition()
                stopTicker()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val buffering = playbackState == Player.STATE_BUFFERING
            val dur = controller?.duration?.takeIf { it > 0L } ?: _state.value.durationMs
            _state.update { it.copy(isBuffering = buffering, durationMs = dur) }
            if (playbackState == Player.STATE_ENDED) {
                _state.update { it.copy(isPlaying = false, positionMs = dur) }
                _state.value.currentItem?.let { item ->
                    scope.launch { preferencesRepository.clearResumePosition(item.contentUri) }
                }
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val idx = controller?.currentMediaItemIndex ?: return
            val matched = queueItems.getOrNull(idx) ?: return
            _state.update {
                it.copy(
                    currentItem = matched,
                    hasNext = controller?.hasNextMediaItem() == true,
                    hasPrevious = controller?.hasPreviousMediaItem() == true,
                    hasError = false
                )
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
                    ctrl.setPlaybackSpeed(_state.value.playbackSpeed)
                    pendingStart?.let { (item, queue) ->
                        pendingStart = null
                        scope.launch { loadAndPlayInternal(ctrl, item, queue) }
                    }
                }
            },
            ContextCompat.getMainExecutor(context)
        )
    }

    fun playItem(item: LocalMediaItem, queue: List<LocalMediaItem> = listOf(item)) {
        val effectiveQueue = if (queue.any { it.contentUri == item.contentUri }) queue else listOf(item)
        queueItems = effectiveQueue
        _state.update {
            it.copy(
                currentItem = item,
                hasError = false,
                positionMs = 0L,
                durationMs = item.durationMs,
                resumedFromMs = 0L
            )
        }
        val ctrl = controller
        if (ctrl == null) {
            pendingStart = item to effectiveQueue
            connect()
        } else {
            scope.launch { loadAndPlayInternal(ctrl, item, effectiveQueue) }
        }
    }

    private suspend fun loadAndPlayInternal(
        ctrl: MediaController,
        target: LocalMediaItem,
        queue: List<LocalMediaItem>
    ) {
        val startIndex = queue.indexOfFirst { it.contentUri == target.contentUri }.coerceAtLeast(0)
        val resumePos = preferencesRepository.getResumePosition(target.contentUri)
        val savedSpeed = preferencesRepository.getPlaybackSpeed()

        val mediaItems = queue.map { item ->
            val metadata = MediaMetadata.Builder()
                .setTitle(item.title)
                .setArtist(item.relativeFolder)
                .setArtworkUri(item.thumbnailUri?.let { runCatching { Uri.parse(it) }.getOrNull() })
                .build()
            MediaItem.Builder()
                .setUri(Uri.parse(item.contentUri))
                .setMediaId(item.contentUri)
                .setMimeType(item.mimeType)
                .setMediaMetadata(metadata)
                .build()
        }

        ctrl.setMediaItems(mediaItems, startIndex, resumePos)
        ctrl.setPlaybackSpeed(savedSpeed)
        ctrl.repeatMode = if (_state.value.repeatOne) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        ctrl.prepare()
        ctrl.play()

        _state.update {
            it.copy(
                playbackSpeed = savedSpeed,
                positionMs = resumePos,
                resumedFromMs = if (resumePos >= 3_000L) resumePos else 0L,
                hasNext = ctrl.hasNextMediaItem(),
                hasPrevious = ctrl.hasPreviousMediaItem()
            )
        }
        startTicker()
    }

    fun clearResumedNotice() {
        _state.update { it.copy(resumedFromMs = 0L) }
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

    fun skipNext() {
        persistCurrentPosition()
        val ctrl = controller ?: return
        if (ctrl.hasNextMediaItem()) {
            ctrl.seekToNextMediaItem()
            ctrl.play()
        }
    }

    fun skipPrevious() {
        persistCurrentPosition()
        val ctrl = controller ?: return
        if (ctrl.currentPosition > 4_000L) {
            ctrl.seekTo(0L)
        } else if (ctrl.hasPreviousMediaItem()) {
            ctrl.seekToPreviousMediaItem()
            ctrl.play()
        }
    }

    fun cycleSpeed() {
        val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
        val current = _state.value.playbackSpeed
        val nextIdx = (speeds.indexOfFirst { it == current } + 1) % speeds.size
        val next = speeds[nextIdx]
        controller?.setPlaybackSpeed(next)
        _state.update { it.copy(playbackSpeed = next) }
        scope.launch { preferencesRepository.setPlaybackSpeed(next) }
    }

    fun cycleAspectRatio() {
        val modes = AspectRatioMode.entries
        val next = modes[(modes.indexOf(_state.value.aspectRatioMode) + 1) % modes.size]
        _state.update { it.copy(aspectRatioMode = next) }
    }

    fun toggleRepeatOne() {
        val next = !_state.value.repeatOne
        controller?.repeatMode = if (next) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        _state.update { it.copy(repeatOne = next) }
    }

    fun persistCurrentPosition() {
        val item = _state.value.currentItem ?: return
        val ctrl = controller ?: return
        val pos = ctrl.currentPosition.coerceAtLeast(0L)
        val dur = ctrl.duration.takeIf { it > 0L } ?: _state.value.durationMs
        scope.launch {
            preferencesRepository.saveResumePosition(item.contentUri, pos, dur)
        }
    }

    fun stopAndClear() {
        persistCurrentPosition()
        stopTicker()
        controller?.stop()
        controller?.clearMediaItems()
        queueItems = emptyList()
        _state.value = PlaybackUiState(playbackSpeed = _state.value.playbackSpeed)
    }

    private fun startTicker() {
        if (tickerJob?.isActive == true) return
        tickerJob = scope.launch {
            while (true) {
                val ctrl = controller
                if (ctrl != null) {
                    val pos = ctrl.currentPosition.coerceAtLeast(0L)
                    val dur = ctrl.duration.takeIf { it > 0L } ?: _state.value.durationMs
                    _state.update {
                        it.copy(
                            positionMs = pos,
                            durationMs = dur,
                            isPlaying = ctrl.isPlaying,
                            hasNext = ctrl.hasNextMediaItem(),
                            hasPrevious = ctrl.hasPreviousMediaItem()
                        )
                    }
                    lastSavedTick++
                    if (lastSavedTick >= 8 && ctrl.isPlaying) {
                        lastSavedTick = 0
                        persistCurrentPosition()
                    }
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
        persistCurrentPosition()
        stopTicker()
        controller?.removeListener(listener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        controller = null
    }
}
