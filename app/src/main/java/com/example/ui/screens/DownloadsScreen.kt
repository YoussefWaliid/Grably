package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.DownloadEntity
import com.example.data.model.DownloadStatus
import com.example.data.model.DownloadsFilter
import com.example.data.model.MediaKind
import com.example.util.FormatUtils

@Composable
fun DownloadsScreen(
    downloads: List<DownloadEntity>,
    activeFilter: DownloadsFilter,
    onFilterChange: (DownloadsFilter) -> Unit,
    onPause: (Long) -> Unit,
    onResume: (Long) -> Unit,
    onCancel: (Long) -> Unit,
    onRetry: (Long) -> Unit,
    onPlay: (DownloadEntity) -> Unit,
    onShare: (DownloadEntity) -> Unit,
    onDelete: (DownloadEntity) -> Unit,
    onClearCompleted: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hasCompleted = downloads.any {
        it.downloadStatus == DownloadStatus.COMPLETED || it.downloadStatus == DownloadStatus.CANCELLED
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.fillMaxSize()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp)
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState())
            ) {
                MinimalPillFilter(
                    label = stringResource(R.string.filter_all),
                    selected = activeFilter == DownloadsFilter.ALL,
                    onClick = { onFilterChange(DownloadsFilter.ALL) },
                    tag = "downloads_filter_all"
                )
                MinimalPillFilter(
                    label = stringResource(R.string.filter_active),
                    selected = activeFilter == DownloadsFilter.ACTIVE,
                    onClick = { onFilterChange(DownloadsFilter.ACTIVE) },
                    tag = "downloads_filter_active"
                )
                MinimalPillFilter(
                    label = stringResource(R.string.filter_completed),
                    selected = activeFilter == DownloadsFilter.COMPLETED,
                    onClick = { onFilterChange(DownloadsFilter.COMPLETED) },
                    tag = "downloads_filter_completed"
                )
            }
            if (hasCompleted && activeFilter != DownloadsFilter.ACTIVE) {
                TextButton(
                    onClick = onClearCompleted,
                    modifier = Modifier.testTag("clear_completed_button")
                ) {
                    Text(
                        text = stringResource(R.string.action_clear_short),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        if (downloads.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DownloadDone,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = stringResource(R.string.downloads_empty_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.downloads_empty_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxSize()
            ) {
                items(downloads, key = { it.id }) { entity ->
                    DownloadItemCard(
                        entity = entity,
                        onPause = { onPause(entity.id) },
                        onResume = { onResume(entity.id) },
                        onCancel = { onCancel(entity.id) },
                        onRetry = { onRetry(entity.id) },
                        onPlay = { onPlay(entity) },
                        onShare = { onShare(entity) },
                        onDelete = { onDelete(entity) },
                        modifier = Modifier.widthIn(max = 680.dp)
                    )
                }
                item { Spacer(modifier = Modifier.height(18.dp)) }
            }
        }
    }
}

@Composable
internal fun MinimalPillFilter(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    tag: String
) {
    val bg by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onBackground
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        label = "filterPillBg"
    )
    val fg by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.background
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        label = "filterPillFg"
    )

    Surface(
        color = bg,
        shape = RoundedCornerShape(100.dp),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .height(40.dp)
            .clip(RoundedCornerShape(100.dp))
            .clickable(onClick = onClick)
            .testTag(tag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 18.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = fg,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun DownloadItemCard(
    entity: DownloadEntity,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onPlay: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val status = entity.downloadStatus
    val isActive = status == DownloadStatus.DOWNLOADING ||
        status == DownloadStatus.QUEUED ||
        status == DownloadStatus.PROCESSING

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(22.dp),
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize()
            .clickable(enabled = status == DownloadStatus.COMPLETED, onClick = onPlay)
            .testTag("download_card_${entity.id}")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(width = 92.dp, height = 60.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                ) {
                    if (!entity.thumbnailUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = entity.thumbnailUrl,
                            contentDescription = entity.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.matchParentSize()
                        )
                    } else {
                        Image(
                            painter = painterResource(
                                id = if (entity.mediaKind == MediaKind.AUDIO) {
                                    R.drawable.img_audio_cover_1797624717069
                                } else {
                                    R.drawable.img_home_backdrop_1797624705544
                                }
                            ),
                            contentDescription = entity.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.matchParentSize()
                        )
                    }
                    if (status == DownloadStatus.COMPLETED) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.56f))
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entity.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatusDotLabel(status = status)
                        Text(
                            text = entity.formatLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (isActive || status == DownloadStatus.PAUSED) {
                Spacer(modifier = Modifier.height(12.dp))
                val isIndeterminate = status == DownloadStatus.QUEUED ||
                    status == DownloadStatus.PROCESSING ||
                    (status == DownloadStatus.DOWNLOADING && entity.progressPercent <= 0)

                if (isIndeterminate) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        strokeCap = StrokeCap.Round
                    )
                } else {
                    LinearProgressIndicator(
                        progress = { (entity.progressPercent / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = if (status == DownloadStatus.PAUSED) {
                            MaterialTheme.colorScheme.tertiary
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        strokeCap = StrokeCap.Round
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val infoLine = when {
                        status == DownloadStatus.PROCESSING ->
                            entity.speedText.ifBlank { stringResource(R.string.status_converting) }
                        status == DownloadStatus.PAUSED -> stringResource(R.string.status_paused)
                        entity.speedText.isNotBlank() && entity.etaText.isNotBlank() ->
                            stringResource(R.string.downloads_speed_eta, entity.speedText, entity.etaText)
                        entity.speedText.isNotBlank() -> entity.speedText
                        status == DownloadStatus.QUEUED -> stringResource(R.string.status_queued)
                        else -> stringResource(R.string.status_downloading)
                    }
                    Text(
                        text = infoLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (!isIndeterminate) {
                        Text(
                            text = "${entity.progressPercent}%",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            if (status == DownloadStatus.FAILED) {
                Spacer(modifier = Modifier.height(10.dp))
                val code = entity.errorCode.orEmpty()
                val errText = when {
                    code == "error_no_internet" -> stringResource(R.string.error_no_internet)
                    code == "error_insufficient_storage" -> stringResource(R.string.error_insufficient_storage)
                    code == "error_engine_unavailable" -> stringResource(R.string.error_engine_unavailable)
                    code == "error_ffmpeg_unavailable" -> stringResource(R.string.error_ffmpeg_unavailable)
                    code == "error_http_forbidden" -> stringResource(R.string.error_http_forbidden)
                    code == "error_format_unavailable" -> stringResource(R.string.error_format_unavailable)
                    code == "error_network_timeout" -> stringResource(R.string.error_network_timeout)
                    code == "error_save_failed" -> stringResource(R.string.error_save_failed)
                    code == "error_bot_check" -> stringResource(R.string.error_bot_check)
                    code == "error_video_unavailable" -> stringResource(R.string.error_video_unavailable)
                    code == "error_age_restricted" -> stringResource(R.string.error_age_restricted)
                    code.startsWith("raw:") -> code.removePrefix("raw:").trim()
                    else -> stringResource(R.string.error_download_failed)
                }
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = errText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (status == DownloadStatus.COMPLETED) {
                    val folderText = if (entity.mediaKind == MediaKind.AUDIO) {
                        stringResource(R.string.downloads_saved_audio)
                    } else {
                        stringResource(R.string.downloads_saved_video)
                    }
                    val sizeText = if (entity.fileSizeBytes > 0L) {
                        " · ${FormatUtils.formatBytes(entity.fileSizeBytes)}"
                    } else {
                        ""
                    }
                    Text(
                        text = "$folderText$sizeText",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    when (status) {
                        DownloadStatus.COMPLETED -> {
                            SoftActionIcon(
                                icon = Icons.Rounded.PlayArrow,
                                description = stringResource(R.string.action_play),
                                tint = MaterialTheme.colorScheme.primary,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                onClick = onPlay,
                                tag = "download_play_${entity.id}"
                            )
                            SoftActionIcon(
                                icon = Icons.Rounded.Share,
                                description = stringResource(R.string.action_share),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                onClick = onShare,
                                tag = "download_share_${entity.id}"
                            )
                            SoftActionIcon(
                                icon = Icons.Rounded.DeleteOutline,
                                description = stringResource(R.string.action_remove),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                onClick = onDelete,
                                tag = "download_delete_${entity.id}"
                            )
                        }
                        DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> {
                            SoftActionIcon(
                                icon = Icons.Rounded.Pause,
                                description = stringResource(R.string.action_pause),
                                tint = MaterialTheme.colorScheme.onSurface,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                onClick = onPause,
                                tag = "download_pause_${entity.id}"
                            )
                            SoftActionIcon(
                                icon = Icons.Rounded.Close,
                                description = stringResource(R.string.action_cancel),
                                tint = MaterialTheme.colorScheme.error,
                                containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f),
                                onClick = onCancel,
                                tag = "download_cancel_${entity.id}"
                            )
                        }
                        DownloadStatus.PAUSED -> {
                            SoftActionIcon(
                                icon = Icons.Rounded.PlayArrow,
                                description = stringResource(R.string.action_resume),
                                tint = MaterialTheme.colorScheme.primary,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                onClick = onResume,
                                tag = "download_resume_${entity.id}"
                            )
                            SoftActionIcon(
                                icon = Icons.Rounded.Close,
                                description = stringResource(R.string.action_cancel),
                                tint = MaterialTheme.colorScheme.error,
                                containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f),
                                onClick = onCancel,
                                tag = "download_cancel_${entity.id}"
                            )
                        }
                        DownloadStatus.FAILED -> {
                            SoftActionIcon(
                                icon = Icons.Rounded.Refresh,
                                description = stringResource(R.string.action_retry),
                                tint = MaterialTheme.colorScheme.onPrimary,
                                containerColor = MaterialTheme.colorScheme.primary,
                                onClick = onRetry,
                                tag = "download_retry_${entity.id}"
                            )
                            SoftActionIcon(
                                icon = Icons.Rounded.DeleteOutline,
                                description = stringResource(R.string.action_remove),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                onClick = onDelete,
                                tag = "download_delete_${entity.id}"
                            )
                        }
                        DownloadStatus.CANCELLED -> {
                            SoftActionIcon(
                                icon = Icons.Rounded.DeleteOutline,
                                description = stringResource(R.string.action_remove),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                onClick = onDelete,
                                tag = "download_delete_${entity.id}"
                            )
                        }
                        DownloadStatus.PROCESSING -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun SoftActionIcon(
    icon: ImageVector,
    description: String,
    tint: Color,
    containerColor: Color,
    onClick: () -> Unit,
    tag: String
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.testTag(tag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(containerColor)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = description,
                tint = tint,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun StatusDotLabel(status: DownloadStatus) {
    val (labelRes, color) = when (status) {
        DownloadStatus.COMPLETED -> R.string.status_completed to MaterialTheme.colorScheme.secondary
        DownloadStatus.FAILED -> R.string.status_failed to MaterialTheme.colorScheme.error
        DownloadStatus.DOWNLOADING -> R.string.status_downloading to MaterialTheme.colorScheme.primary
        DownloadStatus.PROCESSING -> R.string.status_converting to MaterialTheme.colorScheme.primary
        DownloadStatus.PAUSED -> R.string.status_paused to MaterialTheme.colorScheme.tertiary
        DownloadStatus.CANCELLED -> R.string.status_cancelled to MaterialTheme.colorScheme.onSurfaceVariant
        DownloadStatus.QUEUED -> R.string.status_queued to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = color
        )
    }
}
