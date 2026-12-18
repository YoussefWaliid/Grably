package com.example.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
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
        // Filter row + Clear completed action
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
                DownloadsFilterChip(
                    label = stringResource(R.string.filter_all),
                    selected = activeFilter == DownloadsFilter.ALL,
                    onClick = { onFilterChange(DownloadsFilter.ALL) },
                    tag = "downloads_filter_all"
                )
                DownloadsFilterChip(
                    label = stringResource(R.string.filter_active),
                    selected = activeFilter == DownloadsFilter.ACTIVE,
                    onClick = { onFilterChange(DownloadsFilter.ACTIVE) },
                    tag = "downloads_filter_active"
                )
                DownloadsFilterChip(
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
                        text = stringResource(R.string.action_clear_history),
                        style = MaterialTheme.typography.labelMedium,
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
                            imageVector = Icons.Rounded.Downloading,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
                            modifier = Modifier.size(34.dp)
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
                item { Spacer(modifier = Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
private fun DownloadsFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    tag: String
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.primary
        ),
        modifier = Modifier.testTag(tag)
    )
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
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (status == DownloadStatus.DOWNLOADING) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        ),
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
                        .size(width = 82.dp, height = 54.dp)
                        .clip(RoundedCornerShape(12.dp))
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
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entity.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusBadge(status = status)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = entity.formatLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }

            if (isActive || status == DownloadStatus.PAUSED) {
                Spacer(modifier = Modifier.height(12.dp))
                LinearProgressIndicator(
                    progress = { (entity.progressPercent / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = if (status == DownloadStatus.PAUSED) {
                        MaterialTheme.colorScheme.secondary
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val infoLine = when {
                        status == DownloadStatus.PROCESSING -> stringResource(R.string.status_processing)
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
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${entity.progressPercent}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            if (status == DownloadStatus.FAILED) {
                Spacer(modifier = Modifier.height(8.dp))
                val errText = when (entity.errorCode) {
                    "error_no_internet" -> stringResource(R.string.error_no_internet)
                    "error_insufficient_storage" -> stringResource(R.string.error_insufficient_storage)
                    "error_engine_unavailable" -> stringResource(R.string.error_engine_unavailable)
                    else -> stringResource(R.string.error_download_failed)
                }
                Text(
                    text = errText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            if (status == DownloadStatus.COMPLETED) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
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
                    Row {
                        IconButton(
                            onClick = onPlay,
                            modifier = Modifier.testTag("download_play_${entity.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = stringResource(R.string.action_play),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(
                            onClick = onShare,
                            modifier = Modifier.testTag("download_share_${entity.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = stringResource(R.string.action_share),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier.testTag("download_delete_${entity.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.action_remove),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    when (status) {
                        DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> {
                            IconButton(
                                onClick = onPause,
                                modifier = Modifier.testTag("download_pause_${entity.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Pause,
                                    contentDescription = stringResource(R.string.action_pause),
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            IconButton(
                                onClick = onCancel,
                                modifier = Modifier.testTag("download_cancel_${entity.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Cancel,
                                    contentDescription = stringResource(R.string.action_cancel),
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                        DownloadStatus.PAUSED -> {
                            IconButton(
                                onClick = onResume,
                                modifier = Modifier.testTag("download_resume_${entity.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = stringResource(R.string.action_resume),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(
                                onClick = onCancel,
                                modifier = Modifier.testTag("download_cancel_${entity.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Cancel,
                                    contentDescription = stringResource(R.string.action_cancel),
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                        DownloadStatus.FAILED -> {
                            IconButton(
                                onClick = onRetry,
                                modifier = Modifier.testTag("download_retry_${entity.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = stringResource(R.string.action_retry),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(
                                onClick = onDelete,
                                modifier = Modifier.testTag("download_delete_${entity.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = stringResource(R.string.action_remove),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        DownloadStatus.CANCELLED -> {
                            IconButton(
                                onClick = onDelete,
                                modifier = Modifier.testTag("download_delete_${entity.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = stringResource(R.string.action_remove),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        else -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusBadge(status: DownloadStatus) {
    val (labelRes, color, icon) = when (status) {
        DownloadStatus.COMPLETED -> Triple(
            R.string.status_completed,
            MaterialTheme.colorScheme.primary,
            Icons.Rounded.CheckCircle
        )
        DownloadStatus.FAILED -> Triple(
            R.string.status_failed,
            MaterialTheme.colorScheme.error,
            Icons.Rounded.ErrorOutline
        )
        DownloadStatus.DOWNLOADING -> Triple(
            R.string.status_downloading,
            MaterialTheme.colorScheme.primary,
            Icons.Rounded.Downloading
        )
        DownloadStatus.PROCESSING -> Triple(
            R.string.status_processing,
            MaterialTheme.colorScheme.secondary,
            Icons.Rounded.DownloadDone
        )
        DownloadStatus.PAUSED -> Triple(
            R.string.status_paused,
            MaterialTheme.colorScheme.secondary,
            Icons.Rounded.Pause
        )
        DownloadStatus.CANCELLED -> Triple(
            R.string.status_cancelled,
            MaterialTheme.colorScheme.onSurfaceVariant,
            Icons.Rounded.Cancel
        )
        DownloadStatus.QUEUED -> Triple(
            R.string.status_queued,
            MaterialTheme.colorScheme.onSurfaceVariant,
            Icons.Rounded.Downloading
        )
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(13.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.labelSmall,
            color = color
        )
    }
}
