package com.example.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.UpdateInfo
import com.example.data.model.UpdateState
import com.example.util.FormatUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateAvailableSheet(
    state: UpdateState,
    onUpdateNow: (UpdateInfo) -> Unit,
    onInstallReady: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
                .animateContentSize()
        ) {
            when (state) {
                is UpdateState.Available -> UpdateContent(
                    info = state.info,
                    willUseDeltaPatch = state.willUseDeltaPatch,
                    isDownloading = false,
                    isApplyingPatch = false,
                    progressPercent = 0,
                    downloadedBytes = 0L,
                    totalBytes = if (state.willUseDeltaPatch) state.info.patchSizeBytes else state.info.apkSizeBytes,
                    isReady = false,
                    errorResId = null,
                    onUpdateNow = { onUpdateNow(state.info) },
                    onInstallReady = onInstallReady,
                    onDismiss = onDismiss
                )
                is UpdateState.Downloading -> UpdateContent(
                    info = state.info,
                    willUseDeltaPatch = state.isDeltaPatch,
                    isDownloading = true,
                    isApplyingPatch = state.isApplyingPatch,
                    progressPercent = state.progressPercent,
                    downloadedBytes = state.downloadedBytes,
                    totalBytes = state.totalBytes,
                    isReady = false,
                    errorResId = null,
                    onUpdateNow = {},
                    onInstallReady = {},
                    onDismiss = onDismiss
                )
                is UpdateState.ReadyToInstall -> UpdateContent(
                    info = state.info,
                    willUseDeltaPatch = false,
                    isDownloading = false,
                    isApplyingPatch = false,
                    progressPercent = 100,
                    downloadedBytes = state.info.apkSizeBytes,
                    totalBytes = state.info.apkSizeBytes,
                    isReady = true,
                    errorResId = null,
                    onUpdateNow = {},
                    onInstallReady = onInstallReady,
                    onDismiss = onDismiss
                )
                is UpdateState.Error -> {
                    if (state.info != null) {
                        UpdateContent(
                            info = state.info,
                            willUseDeltaPatch = false,
                            isDownloading = false,
                            isApplyingPatch = false,
                            progressPercent = 0,
                            downloadedBytes = 0L,
                            totalBytes = state.info.apkSizeBytes,
                            isReady = false,
                            errorResId = state.messageResId,
                            onUpdateNow = { onUpdateNow(state.info) },
                            onInstallReady = onInstallReady,
                            onDismiss = onDismiss
                        )
                    }
                }
                else -> Unit
            }
        }
    }
}

@Composable
private fun UpdateContent(
    info: UpdateInfo,
    willUseDeltaPatch: Boolean,
    isDownloading: Boolean,
    isApplyingPatch: Boolean,
    progressPercent: Int,
    downloadedBytes: Long,
    totalBytes: Long,
    isReady: Boolean,
    errorResId: Int?,
    onUpdateNow: () -> Unit,
    onInstallReady: () -> Unit,
    onDismiss: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isReady) Icons.Rounded.CheckCircle else Icons.Rounded.SystemUpdate,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(26.dp)
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column {
            Text(
                text = stringResource(R.string.update_available_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(3.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.update_available_version, info.versionName),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                val sizeLabel = if (willUseDeltaPatch && info.patchSizeBytes > 0L) {
                    stringResource(R.string.update_smart_badge, FormatUtils.formatBytes(info.patchSizeBytes))
                } else if (info.apkSizeBytes > 0L) {
                    stringResource(R.string.update_size, FormatUtils.formatBytes(info.apkSizeBytes))
                } else {
                    ""
                }
                if (sizeLabel.isNotBlank()) {
                    Text(
                        text = sizeLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (willUseDeltaPatch) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    Spacer(modifier = Modifier.height(20.dp))

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.update_whats_new),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = info.releaseNotes,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    if (errorResId != null) {
        Spacer(modifier = Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(errorResId),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
    }

    if (isDownloading) {
        Spacer(modifier = Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(if (isApplyingPatch) R.string.update_applying_patch else R.string.update_downloading),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (!isApplyingPatch) {
                Text(
                    text = "$progressPercent%",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        if (isApplyingPatch) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
            )
        } else {
            LinearProgressIndicator(
                progress = { progressPercent / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
            )
        }
        if (!isApplyingPatch && totalBytes > 0L) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "${FormatUtils.formatBytes(downloadedBytes)} / ${FormatUtils.formatBytes(totalBytes)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    Spacer(modifier = Modifier.height(22.dp))

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(
            onClick = onDismiss,
            modifier = Modifier
                .weight(1f)
                .height(50.dp)
                .testTag("update_later_button")
        ) {
            Text(stringResource(if (isDownloading) R.string.action_cancel else R.string.update_later))
        }
        Button(
            onClick = if (isReady) onInstallReady else onUpdateNow,
            enabled = !isDownloading,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .weight(1.4f)
                .height(50.dp)
                .testTag("update_now_button")
        ) {
            Text(
                text = when {
                    isApplyingPatch -> stringResource(R.string.update_applying_patch)
                    isDownloading -> stringResource(R.string.update_downloading)
                    isReady -> stringResource(R.string.update_launching_installer)
                    else -> stringResource(R.string.update_now)
                },
                maxLines = 1
            )
        }
    }
}

@Composable
fun UnknownSourcesDialog(
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.InstallMobile,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = stringResource(R.string.unknown_sources_title),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Text(
                text = stringResource(R.string.unknown_sources_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            Button(
                onClick = onOpenSettings,
                modifier = Modifier.testTag("unknown_sources_allow_button")
            ) {
                Text(stringResource(R.string.unknown_sources_allow))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("unknown_sources_dismiss_button")
            ) {
                Text(stringResource(R.string.update_later))
            }
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    )
}
