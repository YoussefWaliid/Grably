package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.AspectRatioMode
import com.example.data.model.MediaKind
import com.example.player.PlaybackUiState
import com.example.player.PlayerControllerHolder
import com.example.util.FormatUtils
import kotlinx.coroutines.delay
import kotlin.math.abs

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    state: PlaybackUiState,
    playerHolder: PlayerControllerHolder,
    isInPipMode: Boolean,
    canEnterPip: Boolean,
    onEnterPip: () -> Unit,
    onSwitchToBackgroundAudio: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val item = state.currentItem ?: return
    val context = LocalContext.current
    val activity = context as? Activity

    // Always restore orientation and system brightness when leaving the player
    DisposableEffect(Unit) {
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            activity?.window?.attributes = activity?.window?.attributes?.apply {
                screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            }
            playerHolder.persistCurrentPosition()
        }
    }

    LaunchedEffect(state.resumedFromMs) {
        if (state.resumedFromMs > 0L) {
            delay(3000L)
            playerHolder.clearResumedNotice()
        }
    }

    BackHandler {
        onDismiss()
    }

    if (item.kind == MediaKind.VIDEO) {
        VideoPlayerView(
            state = state,
            playerHolder = playerHolder,
            isInPipMode = isInPipMode,
            canEnterPip = canEnterPip,
            onEnterPip = onEnterPip,
            onSwitchToBackgroundAudio = onSwitchToBackgroundAudio,
            onDismiss = onDismiss,
            modifier = modifier
        )
    } else {
        AudioPlayerView(
            state = state,
            playerHolder = playerHolder,
            onDismiss = onDismiss,
            modifier = modifier
        )
    }
}

private enum class GestureType { NONE, BRIGHTNESS, VOLUME, SEEK }

@OptIn(UnstableApi::class)
@Composable
private fun VideoPlayerView(
    state: PlaybackUiState,
    playerHolder: PlayerControllerHolder,
    isInPipMode: Boolean,
    canEnterPip: Boolean,
    onEnterPip: () -> Unit,
    onSwitchToBackgroundAudio: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val item = state.currentItem ?: return
    val context = LocalContext.current
    val activity = context as? Activity
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }
    val maxVolume = remember(audioManager) {
        audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    }

    var showControls by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var showAspectBadge by remember { mutableStateOf(false) }
    var isLandscape by remember { mutableStateOf(false) }

    // Gesture overlay states
    var activeGesture by remember { mutableStateOf(GestureType.NONE) }
    var brightnessLevel by remember { mutableFloatStateOf(0.5f) }
    var volumeLevel by remember { mutableFloatStateOf(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume) }
    var seekPreviewMs by remember { mutableLongStateOf(0L) }
    var seekDeltaMs by remember { mutableLongStateOf(0L) }
    var doubleTapFeedback by remember { mutableStateOf<Int?>(null) } // -10 or +10

    // Auto-hide controls after 3.5s while playing
    LaunchedEffect(showControls, state.isPlaying, isLocked, activeGesture) {
        if (showControls && state.isPlaying && !isLocked && activeGesture == GestureType.NONE) {
            delay(3500L)
            showControls = false
        }
    }

    LaunchedEffect(doubleTapFeedback) {
        if (doubleTapFeedback != null) {
            delay(650L)
            doubleTapFeedback = null
        }
    }

    LaunchedEffect(showAspectBadge) {
        if (showAspectBadge) {
            delay(1100L)
            showAspectBadge = false
        }
    }

    val resizeMode = when (state.aspectRatioMode) {
        AspectRatioMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        AspectRatioMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
        AspectRatioMode.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
    }

    val aspectLabel = when (state.aspectRatioMode) {
        AspectRatioMode.FIT -> stringResource(R.string.player_aspect_fit)
        AspectRatioMode.FILL -> stringResource(R.string.player_aspect_fill)
        AspectRatioMode.ZOOM -> stringResource(R.string.player_aspect_zoom)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(isLocked) {
                detectTapGestures(
                    onTap = { showControls = !showControls },
                    onDoubleTap = { offset ->
                        if (isLocked) return@detectTapGestures
                        if (offset.x < size.width / 2f) {
                            playerHolder.seekBy(-10_000L)
                            doubleTapFeedback = -10
                        } else {
                            playerHolder.seekBy(10_000L)
                            doubleTapFeedback = 10
                        }
                    }
                )
            }
            .pointerInput(isLocked, state.durationMs) {
                if (isLocked) return@pointerInput
                var totalDragX = 0f
                var totalDragY = 0f
                var startSeekPos = 0L
                var startBrightness = 0.5f
                var startVolume = 0.5f

                detectDragGestures(
                    onDragStart = { startOffset ->
                        totalDragX = 0f
                        totalDragY = 0f
                        activeGesture = GestureType.NONE
                        startSeekPos = state.positionMs
                        val winBright = activity?.window?.attributes?.screenBrightness ?: -1f
                        startBrightness = if (winBright in 0f..1f) winBright else 0.5f
                        startVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume
                        // Pre-decide side for vertical gestures
                        brightnessLevel = startBrightness
                        volumeLevel = startVolume
                        seekPreviewMs = startSeekPos
                        seekDeltaMs = 0L
                        // Store side implicitly via startOffset.x
                        if (startOffset.x < 0f) return@detectDragGestures
                    },
                    onDragEnd = {
                        if (activeGesture == GestureType.SEEK && state.durationMs > 0L) {
                            playerHolder.seekTo(seekPreviewMs)
                        }
                        activeGesture = GestureType.NONE
                    },
                    onDragCancel = {
                        activeGesture = GestureType.NONE
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        totalDragX += dragAmount.x
                        totalDragY += dragAmount.y

                        if (activeGesture == GestureType.NONE) {
                            if (abs(totalDragX) > 22f && abs(totalDragX) > abs(totalDragY)) {
                                activeGesture = GestureType.SEEK
                            } else if (abs(totalDragY) > 22f && abs(totalDragY) > abs(totalDragX)) {
                                activeGesture = if (change.position.x < size.width / 2f) {
                                    GestureType.BRIGHTNESS
                                } else {
                                    GestureType.VOLUME
                                }
                            }
                        }

                        when (activeGesture) {
                            GestureType.BRIGHTNESS -> {
                                val delta = -totalDragY / (size.height * 0.7f)
                                val next = (startBrightness + delta).coerceIn(0.05f, 1f)
                                brightnessLevel = next
                                activity?.window?.attributes = activity?.window?.attributes?.apply {
                                    screenBrightness = next
                                }
                            }
                            GestureType.VOLUME -> {
                                val delta = -totalDragY / (size.height * 0.7f)
                                val nextFrac = (startVolume + delta).coerceIn(0f, 1f)
                                volumeLevel = nextFrac
                                val targetVol = (nextFrac * maxVolume).toInt().coerceIn(0, maxVolume)
                                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
                            }
                            GestureType.SEEK -> {
                                if (state.durationMs > 0L) {
                                    val deltaSec = (totalDragX / size.width.coerceAtLeast(1)) * 90f
                                    val deltaMs = (deltaSec * 1000f).toLong()
                                    val target = (startSeekPos + deltaMs).coerceIn(0L, state.durationMs)
                                    seekDeltaMs = target - startSeekPos
                                    seekPreviewMs = target
                                }
                            }
                            GestureType.NONE -> Unit
                        }
                    }
                )
            }
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    this.resizeMode = resizeMode
                    player = playerHolder.mediaController
                }
            },
            update = { view ->
                view.player = playerHolder.mediaController
                view.resizeMode = resizeMode
            },
            modifier = Modifier.fillMaxSize()
        )

        if (state.isBuffering && activeGesture == GestureType.NONE) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        // Brightness / Volume / Seek live HUD pill
        AnimatedVisibility(
            visible = activeGesture != GestureType.NONE && !isInPipMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Surface(
                color = Color.Black.copy(alpha = 0.78f),
                shape = RoundedCornerShape(20.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp)
                ) {
                    when (activeGesture) {
                        GestureType.BRIGHTNESS -> {
                            Icon(
                                imageVector = Icons.Rounded.BrightnessMedium,
                                contentDescription = stringResource(R.string.player_brightness),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { brightnessLevel },
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = Color.White.copy(alpha = 0.25f),
                                modifier = Modifier
                                    .width(120.dp)
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(3.dp))
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "${(brightnessLevel * 100).toInt()}%",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White
                            )
                        }
                        GestureType.VOLUME -> {
                            Icon(
                                imageVector = Icons.Rounded.VolumeUp,
                                contentDescription = stringResource(R.string.player_volume),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { volumeLevel },
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = Color.White.copy(alpha = 0.25f),
                                modifier = Modifier
                                    .width(120.dp)
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(3.dp))
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "${(volumeLevel * 100).toInt()}%",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White
                            )
                        }
                        GestureType.SEEK -> {
                            val sign = if (seekDeltaMs >= 0L) "+" else "-"
                            Text(
                                text = "$sign${FormatUtils.formatDurationMs(abs(seekDeltaMs))}",
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "${FormatUtils.formatDurationMs(seekPreviewMs)} / ${FormatUtils.formatDurationMs(state.durationMs)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White
                            )
                        }
                        GestureType.NONE -> Unit
                    }
                }
            }
        }

        // Double-tap seek feedback badge
        AnimatedVisibility(
            visible = doubleTapFeedback != null && !isInPipMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(
                    if ((doubleTapFeedback ?: 0) < 0) Alignment.CenterStart else Alignment.CenterEnd
                )
                .padding(horizontal = 36.dp)
        ) {
            Surface(
                color = Color.Black.copy(alpha = 0.65f),
                shape = CircleShape
            ) {
                Text(
                    text = if ((doubleTapFeedback ?: 0) < 0) "-10s" else "+10s",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)
                )
            }
        }

        // Resumed from last position pill
        AnimatedVisibility(
            visible = state.resumedFromMs > 0L && !isInPipMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 110.dp)
        ) {
            Surface(
                color = Color.Black.copy(alpha = 0.72f),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(
                    text = stringResource(R.string.player_resumed_notice, FormatUtils.formatDurationMs(state.resumedFromMs)),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }
        }

        // Aspect ratio badge feedback
        AnimatedVisibility(
            visible = showAspectBadge && !isInPipMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 64.dp)
        ) {
            Surface(
                color = Color.Black.copy(alpha = 0.72f),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = aspectLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }
        }

        // Locked state minimal unlock button
        AnimatedVisibility(
            visible = showControls && isLocked && !isInPipMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .windowInsetsPadding(WindowInsets.displayCutout)
                .padding(start = 18.dp)
        ) {
            Surface(
                color = Color.Black.copy(alpha = 0.75f),
                shape = CircleShape,
                onClick = { isLocked = false }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = stringResource(R.string.player_unlock),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.player_unlock),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White
                    )
                }
            }
        }

        // Full unlocked controls overlay
        AnimatedVisibility(
            visible = showControls && !isLocked && !isInPipMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.72f),
                                Color.Black.copy(alpha = 0.14f),
                                Color.Black.copy(alpha = 0.82f)
                            )
                        )
                    )
            ) {
                // Top bar
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .windowInsetsPadding(WindowInsets.displayCutout)
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("player_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = Color.White,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onSwitchToBackgroundAudio,
                        modifier = Modifier.testTag("player_bg_audio_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Headphones,
                            contentDescription = stringResource(R.string.player_background_audio),
                            tint = Color.White
                        )
                    }
                    IconButton(
                        onClick = { isLocked = true },
                        modifier = Modifier.testTag("player_lock_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LockOpen,
                            contentDescription = stringResource(R.string.player_lock),
                            tint = Color.White
                        )
                    }
                    if (canEnterPip) {
                        IconButton(
                            onClick = onEnterPip,
                            modifier = Modifier.testTag("player_pip_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PictureInPictureAlt,
                                contentDescription = stringResource(R.string.player_pip),
                                tint = Color.White
                            )
                        }
                    }
                }

                // Center playback controls
                Row(
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    if (state.hasPrevious) {
                        IconButton(onClick = { playerHolder.skipPrevious() }) {
                            Icon(
                                imageVector = Icons.Rounded.SkipPrevious,
                                contentDescription = stringResource(R.string.player_previous),
                                tint = Color.White,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = { playerHolder.seekBy(-10_000L) },
                        modifier = Modifier.size(52.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Replay10,
                            contentDescription = stringResource(R.string.player_seek_back),
                            tint = Color.White,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(70.dp)
                    ) {
                        IconButton(
                            onClick = { playerHolder.togglePlayPause() },
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("player_play_pause")
                        ) {
                            Icon(
                                imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = stringResource(R.string.player_play_pause),
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(38.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = { playerHolder.seekBy(10_000L) },
                        modifier = Modifier.size(52.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Forward10,
                            contentDescription = stringResource(R.string.player_seek_forward),
                            tint = Color.White,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                    if (state.hasNext) {
                        IconButton(onClick = { playerHolder.skipNext() }) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = stringResource(R.string.player_next),
                                tint = Color.White,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                }

                // Bottom scrub & smart controls bar
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .windowInsetsPadding(WindowInsets.displayCutout)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    if (state.hasError) {
                        Text(
                            text = stringResource(R.string.player_error),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                    }
                    val maxDur = state.durationMs.coerceAtLeast(1L)
                    Slider(
                        value = (state.positionMs.toFloat() / maxDur.toFloat()).coerceIn(0f, 1f),
                        onValueChange = { frac ->
                            playerHolder.seekTo((frac * maxDur).toLong())
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary,
                            inactiveTrackColor = Color.White.copy(alpha = 0.3f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${FormatUtils.formatDurationMs(state.positionMs)} / ${FormatUtils.formatDurationMs(state.durationMs)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.9f)
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    playerHolder.cycleAspectRatio()
                                    showAspectBadge = true
                                },
                                modifier = Modifier.testTag("player_aspect_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AspectRatio,
                                    contentDescription = stringResource(R.string.player_fullscreen),
                                    tint = Color.White
                                )
                            }
                            IconButton(
                                onClick = {
                                    isLandscape = !isLandscape
                                    activity?.requestedOrientation = if (isLandscape) {
                                        ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                    } else {
                                        ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                                    }
                                },
                                modifier = Modifier.testTag("player_rotate_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ScreenRotation,
                                    contentDescription = stringResource(R.string.player_rotate),
                                    tint = Color.White
                                )
                            }
                            IconButton(onClick = { playerHolder.toggleRepeatOne() }) {
                                Icon(
                                    imageVector = if (state.repeatOne) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                                    contentDescription = stringResource(
                                        if (state.repeatOne) R.string.player_repeat_one else R.string.player_repeat_off
                                    ),
                                    tint = if (state.repeatOne) MaterialTheme.colorScheme.primary else Color.White
                                )
                            }
                            TextButton(
                                onClick = { playerHolder.cycleSpeed() },
                                modifier = Modifier.testTag("player_speed_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Speed,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "${state.playbackSpeed}x",
                                    color = Color.White,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioPlayerView(
    state: PlaybackUiState,
    playerHolder: PlayerControllerHolder,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val item = state.currentItem ?: return
    val maxDur = state.durationMs.coerceAtLeast(1L)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.background
                    )
                )
            )
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("audio_player_minimize")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.cd_back),
                        modifier = Modifier.size(30.dp)
                    )
                }
                Text(
                    text = stringResource(R.string.player_now_playing),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.size(48.dp))
            }

            Spacer(modifier = Modifier.weight(1f))

            Surface(
                shape = RoundedCornerShape(32.dp),
                shadowElevation = 24.dp,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .fillMaxWidth(0.84f)
                    .aspectRatio(1f)
            ) {
                if (!item.thumbnailUri.isNullOrBlank()) {
                    AsyncImage(
                        model = item.thumbnailUri,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Image(
                        painter = painterResource(id = R.drawable.img_audio_cover_1797624717069),
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Spacer(modifier = Modifier.height(34.dp))

            Text(
                text = item.title,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.player_audio_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (state.resumedFromMs > 0L) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.player_resumed_notice, FormatUtils.formatDurationMs(state.resumedFromMs)),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (state.hasError) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.player_error),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Spacer(modifier = Modifier.height(28.dp))

            Slider(
                value = (state.positionMs.toFloat() / maxDur.toFloat()).coerceIn(0f, 1f),
                onValueChange = { frac ->
                    playerHolder.seekTo((frac * maxDur).toLong())
                },
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = FormatUtils.formatDurationMs(state.positionMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = FormatUtils.formatDurationMs(state.durationMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            Row(
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                IconButton(onClick = { playerHolder.toggleRepeatOne() }) {
                    Icon(
                        imageVector = if (state.repeatOne) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                        contentDescription = stringResource(
                            if (state.repeatOne) R.string.player_repeat_one else R.string.player_repeat_off
                        ),
                        tint = if (state.repeatOne) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = { if (state.hasPrevious) playerHolder.skipPrevious() else playerHolder.seekBy(-10_000L) },
                    modifier = Modifier.size(52.dp)
                ) {
                    Icon(
                        imageVector = if (state.hasPrevious) Icons.Rounded.SkipPrevious else Icons.Rounded.Replay10,
                        contentDescription = stringResource(if (state.hasPrevious) R.string.player_previous else R.string.player_seek_back),
                        modifier = Modifier.size(32.dp)
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    shadowElevation = 8.dp,
                    modifier = Modifier.size(76.dp)
                ) {
                    IconButton(
                        onClick = { playerHolder.togglePlayPause() },
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("audio_player_play_pause")
                    ) {
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = stringResource(R.string.player_play_pause),
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(40.dp)
                        )
                    }
                }
                IconButton(
                    onClick = { if (state.hasNext) playerHolder.skipNext() else playerHolder.seekBy(10_000L) },
                    modifier = Modifier.size(52.dp)
                ) {
                    Icon(
                        imageVector = if (state.hasNext) Icons.Rounded.SkipNext else Icons.Rounded.Forward10,
                        contentDescription = stringResource(if (state.hasNext) R.string.player_next else R.string.player_seek_forward),
                        modifier = Modifier.size(32.dp)
                    )
                }
                TextButton(
                    onClick = { playerHolder.cycleSpeed() },
                    modifier = Modifier.testTag("audio_player_speed_button")
                ) {
                    Text(
                        text = "${state.playbackSpeed}x",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Spacer(modifier = Modifier.weight(0.8f))
        }
    }
}
