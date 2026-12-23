package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowCircleDown
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Help
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.data.model.AppBackgroundMode
import com.example.data.model.AppPreferences
import com.example.data.model.MediaKind
import com.example.data.model.UpdateState
import com.example.ui.components.GlassCard
import com.example.ui.components.VeloAppBadge
import com.example.ui.theme.BadgeAmber
import com.example.ui.theme.BadgeBlue
import com.example.ui.theme.BadgeBrown
import com.example.ui.theme.BadgeCyan
import com.example.ui.theme.BadgeGreen
import com.example.ui.theme.BadgeIndigo
import com.example.ui.theme.BadgePink
import com.example.ui.theme.BadgePurple
import com.example.ui.theme.BadgeRed
import com.example.util.FormatUtils

private enum class SettingsDestination {
    HUB,
    APPEARANCE,
    DOWNLOADS,
    PLAYER,
    ABOUT,
    FAQ
}

@Composable
fun SettingsScreen(
    preferences: AppPreferences,
    tempCacheBytes: Long,
    isEngineReady: Boolean,
    engineVersion: String?,
    isUpdatingEngine: Boolean,
    updateState: UpdateState,
    onBackgroundModeChange: (AppBackgroundMode) -> Unit,
    onAccentColorChange: (Int) -> Unit,
    onDefaultKindChange: (MediaKind) -> Unit,
    onVideoQualityChange: (Int) -> Unit,
    onAudioFormatChange: (String) -> Unit,
    onAudioBitrateChange: (Int) -> Unit,
    onParallelConnectionsChange: (Int) -> Unit,
    onPlaybackSpeedChange: (Float) -> Unit,
    onWifiOnlyChange: (Boolean) -> Unit,
    onClipboardDetectChange: (Boolean) -> Unit,
    onAutoCheckUpdatesChange: (Boolean) -> Unit,
    onCheckUpdatesClick: () -> Unit,
    onUpdateEngineClick: () -> Unit,
    onClearTempFiles: () -> Unit,
    onClearHistory: () -> Unit,
    onRefreshTempSize: () -> Unit,
    modifier: Modifier = Modifier
) {
    var destination by remember { mutableStateOf(SettingsDestination.HUB) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }

    LaunchedEffect(destination) {
        if (destination == SettingsDestination.HUB) {
            onRefreshTempSize()
        }
    }

    AnimatedContent(
        targetState = destination,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "settingsNav",
        modifier = modifier.fillMaxSize()
    ) { screen ->
        when (screen) {
            SettingsDestination.APPEARANCE -> AppearanceSettingsScreen(
                preferences = preferences,
                onBackgroundModeChange = onBackgroundModeChange,
                onAccentColorChange = onAccentColorChange,
                onBack = { destination = SettingsDestination.HUB }
            )
            SettingsDestination.DOWNLOADS -> DownloadsSettingsScreen(
                preferences = preferences,
                isEngineReady = isEngineReady,
                engineVersion = engineVersion,
                isUpdatingEngine = isUpdatingEngine,
                onVideoQualityChange = onVideoQualityChange,
                onAudioFormatChange = onAudioFormatChange,
                onAudioBitrateChange = onAudioBitrateChange,
                onParallelConnectionsChange = onParallelConnectionsChange,
                onWifiOnlyChange = onWifiOnlyChange,
                onClipboardDetectChange = onClipboardDetectChange,
                onUpdateEngineClick = onUpdateEngineClick,
                onBack = { destination = SettingsDestination.HUB }
            )
            SettingsDestination.PLAYER -> PlayerSettingsScreen(
                preferences = preferences,
                onPlaybackSpeedChange = onPlaybackSpeedChange,
                onBack = { destination = SettingsDestination.HUB }
            )
            SettingsDestination.ABOUT -> AboutSettingsScreen(
                preferences = preferences,
                isEngineReady = isEngineReady,
                engineVersion = engineVersion,
                updateState = updateState,
                onAutoCheckUpdatesChange = onAutoCheckUpdatesChange,
                onCheckUpdatesClick = onCheckUpdatesClick,
                onBack = { destination = SettingsDestination.HUB }
            )
            SettingsDestination.FAQ -> FaqSettingsScreen(
                onBack = { destination = SettingsDestination.HUB }
            )
            SettingsDestination.HUB -> SettingsHubContent(
                preferences = preferences,
                tempCacheBytes = tempCacheBytes,
                onOpenAbout = { destination = SettingsDestination.ABOUT },
                onOpenFaq = { destination = SettingsDestination.FAQ },
                onOpenAppearance = { destination = SettingsDestination.APPEARANCE },
                onOpenDownloads = { destination = SettingsDestination.DOWNLOADS },
                onOpenPlayer = { destination = SettingsDestination.PLAYER },
                onDefaultKindChange = onDefaultKindChange,
                onAutoCheckUpdatesChange = onAutoCheckUpdatesChange,
                onClearTempFiles = onClearTempFiles,
                onRequestClearHistory = { showClearHistoryDialog = true }
            )
        }
    }

    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearHistoryDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text(stringResource(R.string.settings_clear_history_confirm)) },
            text = { Text(stringResource(R.string.settings_clear_history_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearHistoryDialog = false
                        onClearHistory()
                    }
                ) {
                    Text(
                        text = stringResource(R.string.action_clear_short),
                        color = BadgeRed,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun SettingsHubContent(
    preferences: AppPreferences,
    tempCacheBytes: Long,
    onOpenAbout: () -> Unit,
    onOpenFaq: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenPlayer: () -> Unit,
    onDefaultKindChange: (MediaKind) -> Unit,
    onAutoCheckUpdatesChange: (Boolean) -> Unit,
    onClearTempFiles: () -> Unit,
    onRequestClearHistory: () -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxSize()
    ) {
        // Bold Settings Header
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
                    .padding(horizontal = 2.dp, vertical = 2.dp)
            ) {
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.headlineLarge.copy(
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 32.sp
                    ),
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
        }

        // Identity Card
        item {
            GlassCard(
                onClick = onOpenAbout,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
                    .testTag("settings_identity_card")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(16.dp)
                ) {
                    VeloAppBadge(size = 54.dp)
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontWeight = FontWeight.ExtraBold
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                color = BadgeAmber,
                                shape = RoundedCornerShape(100.dp)
                            ) {
                                Text(
                                    text = "v${BuildConfig.VERSION_NAME}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = Color(0xFF1A1405),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = stringResource(R.string.settings_app_tagline),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Group 1: About & FAQ
        item {
            GlassCard(modifier = Modifier.fillMaxWidth().widthIn(max = 680.dp)) {
                Column {
                    SettingsNavRow(
                        icon = Icons.Rounded.Info,
                        iconBg = BadgeBlue,
                        title = stringResource(R.string.settings_about_title),
                        onClick = onOpenAbout,
                        tag = "settings_about_row"
                    )
                    SettingsDivider()
                    SettingsNavRow(
                        icon = Icons.Rounded.Help,
                        iconBg = BadgeAmber,
                        title = stringResource(R.string.settings_faq_title),
                        onClick = onOpenFaq,
                        tag = "settings_faq_row"
                    )
                }
            }
        }

        // Group 2: Appearance & Default Mode
        item {
            GlassCard(modifier = Modifier.fillMaxWidth().widthIn(max = 680.dp)) {
                Column {
                    val bgModeLabel = when (preferences.backgroundMode) {
                        AppBackgroundMode.AURORA -> stringResource(R.string.settings_bg_aurora)
                        AppBackgroundMode.LIGHT -> stringResource(R.string.settings_bg_light)
                        AppBackgroundMode.PURE_BLACK -> stringResource(R.string.settings_bg_pure_black)
                    }
                    SettingsNavRow(
                        icon = Icons.Rounded.Palette,
                        iconBg = BadgePink,
                        title = stringResource(R.string.settings_appearance_title),
                        trailingText = bgModeLabel,
                        onClick = onOpenAppearance,
                        tag = "settings_appearance_row"
                    )
                    SettingsDivider()
                    val defaultModeLabel = if (preferences.defaultKind == MediaKind.AUDIO) {
                        stringResource(R.string.filter_audio)
                    } else {
                        stringResource(R.string.filter_video)
                    }
                    SettingsNavRow(
                        icon = Icons.Rounded.VideoLibrary,
                        iconBg = BadgeIndigo,
                        title = stringResource(R.string.settings_default_type),
                        trailingText = defaultModeLabel,
                        showChevron = false,
                        onClick = {
                            onDefaultKindChange(
                                if (preferences.defaultKind == MediaKind.VIDEO) MediaKind.AUDIO else MediaKind.VIDEO
                            )
                        },
                        tag = "settings_default_mode_row"
                    )
                }
            }
        }

        // Group 3: Downloads, Player Settings, Auto-check updates
        item {
            GlassCard(modifier = Modifier.fillMaxWidth().widthIn(max = 680.dp)) {
                Column {
                    SettingsNavRow(
                        icon = Icons.Rounded.ArrowCircleDown,
                        iconBg = BadgeGreen,
                        title = stringResource(R.string.settings_downloads_title),
                        trailingText = "${preferences.parallelConnections}x",
                        onClick = onOpenDownloads,
                        tag = "settings_downloads_row"
                    )
                    SettingsDivider()
                    SettingsNavRow(
                        icon = Icons.Rounded.PlayCircle,
                        iconBg = BadgePurple,
                        title = stringResource(R.string.settings_player_title),
                        onClick = onOpenPlayer,
                        tag = "settings_player_row"
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        icon = Icons.Rounded.Sync,
                        iconBg = BadgeCyan,
                        title = stringResource(R.string.settings_auto_check),
                        checked = preferences.autoCheckUpdates,
                        onCheckedChange = onAutoCheckUpdatesChange,
                        tag = "settings_auto_check_switch"
                    )
                }
            }
        }

        // Group 4: Storage
        item {
            GlassCard(modifier = Modifier.fillMaxWidth().widthIn(max = 680.dp)) {
                SettingsNavRow(
                    icon = Icons.Rounded.Storage,
                    iconBg = BadgeBrown,
                    title = stringResource(R.string.settings_storage_title),
                    subtitle = stringResource(R.string.settings_about_storage_desc),
                    showChevron = false,
                    onClick = {}
                )
            }
        }

        // Group 5: Danger Zone Actions
        item {
            val formattedTemp = if (tempCacheBytes > 0L) FormatUtils.formatBytes(tempCacheBytes) else "0 B"
            GlassCard(modifier = Modifier.fillMaxWidth().widthIn(max = 680.dp)) {
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onClearTempFiles)
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                            .testTag("settings_clear_temp_row")
                    ) {
                        com.example.ui.components.VeloColoredIconTile(
                            icon = Icons.Rounded.CleaningServices,
                            backgroundColor = BadgeRed.copy(alpha = 0.2f),
                            iconTint = BadgeRed
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Text(
                            text = stringResource(R.string.settings_clear_temp, formattedTemp),
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = BadgeRed
                        )
                    }
                    SettingsDivider()
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onRequestClearHistory)
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                            .testTag("settings_clear_history_row")
                    ) {
                        com.example.ui.components.VeloColoredIconTile(
                            icon = Icons.Rounded.DeleteOutline,
                            backgroundColor = BadgeRed.copy(alpha = 0.2f),
                            iconTint = BadgeRed
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Text(
                            text = stringResource(R.string.settings_clear_history),
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = BadgeRed
                        )
                    }
                }
            }
        }
    }
}
