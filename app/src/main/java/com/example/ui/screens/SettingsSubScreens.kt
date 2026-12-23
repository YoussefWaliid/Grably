package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowCircleDown
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.data.model.AppBackgroundMode
import com.example.data.model.AppPreferences
import com.example.data.model.UpdateState
import com.example.ui.components.GlassCard
import com.example.ui.components.VeloAppBadge
import com.example.ui.components.VeloColoredIconTile
import com.example.ui.theme.BadgeAmber
import com.example.ui.theme.BadgeBlue
import com.example.ui.theme.BadgeCyan
import com.example.ui.theme.BadgeGreen
import com.example.ui.theme.BadgeIndigo
import com.example.ui.theme.BadgePink
import com.example.ui.theme.BadgePurple
import com.example.ui.theme.LocalVeloAppearance
import com.example.ui.theme.VeloAccentPalettes

@Composable
internal fun SubScreenHeader(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 680.dp)
            .padding(start = 6.dp, end = 16.dp, top = 8.dp, bottom = 6.dp)
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.testTag("settings_sub_back")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.cd_back),
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(24.dp)
            )
        }
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall.copy(
                fontWeight = FontWeight.ExtraBold,
                fontSize = 24.sp
            ),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun SettingsDivider() {
    HorizontalDivider(
        thickness = 0.6.dp,
        color = LocalVeloAppearance.current.glassBorder.copy(alpha = 0.55f),
        modifier = Modifier.padding(start = 62.dp, end = 16.dp)
    )
}

@Composable
internal fun SettingsNavRow(
    icon: ImageVector,
    iconBg: Color,
    title: String,
    subtitle: String? = null,
    trailingText: String? = null,
    showChevron: Boolean = true,
    onClick: () -> Unit,
    tag: String = ""
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .let { if (tag.isNotEmpty()) it.testTag(tag) else it }
    ) {
        VeloColoredIconTile(icon = icon, backgroundColor = iconBg)
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (!trailingText.isNullOrBlank()) {
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = trailingText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
        if (showChevron) {
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
internal fun SettingsSwitchRow(
    icon: ImageVector,
    iconBg: Color,
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String = ""
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .let { if (tag.isNotEmpty()) it.testTag(tag) else it }
    ) {
        VeloColoredIconTile(icon = icon, backgroundColor = iconBg)
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = BadgeGreen,
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f),
                uncheckedBorderColor = Color.Transparent
            )
        )
    }
}

@Composable
internal fun <T> SettingsSegmentedBlock(
    icon: ImageVector,
    iconBg: Color,
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit
) {
    val appearance = LocalVeloAppearance.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            VeloColoredIconTile(icon = icon, backgroundColor = iconBg)
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Surface(
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (appearance.isDark) 0.08f else 0.06f),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp)
            ) {
                options.forEach { (value, label) ->
                    val isSelected = value == selected
                    val bg by animateColorAsState(
                        targetValue = if (isSelected) appearance.accent.primary else Color.Transparent,
                        label = "segBg"
                    )
                    val fg by animateColorAsState(
                        targetValue = if (isSelected) appearance.accent.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        label = "segFg"
                    )
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(bg)
                            .clickable { onSelect(value) }
                            .padding(horizontal = 4.dp)
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = fg,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun AppearanceSettingsScreen(
    preferences: AppPreferences,
    onBackgroundModeChange: (AppBackgroundMode) -> Unit,
    onAccentColorChange: (Int) -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }
    val appearance = LocalVeloAppearance.current

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxSize()
    ) {
        SubScreenHeader(title = stringResource(R.string.settings_appearance_title), onBack = onBack)
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                Column(modifier = Modifier.fillMaxWidth().widthIn(max = 680.dp)) {
                    SectionLabel(stringResource(R.string.settings_background_label))
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(8.dp)
                        ) {
                            listOf(
                                AppBackgroundMode.AURORA to R.string.settings_bg_aurora,
                                AppBackgroundMode.LIGHT to R.string.settings_bg_light,
                                AppBackgroundMode.PURE_BLACK to R.string.settings_bg_pure_black
                            ).forEach { (mode, labelRes) ->
                                val selected = preferences.backgroundMode == mode
                                val bg by animateColorAsState(
                                    targetValue = if (selected) appearance.accent.primary else Color.Transparent,
                                    label = "bgModePill"
                                )
                                val fg by animateColorAsState(
                                    targetValue = if (selected) appearance.accent.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    label = "bgModeFg"
                                )
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(bg)
                                        .clickable { onBackgroundModeChange(mode) }
                                        .testTag("bg_mode_${mode.name.lowercase()}")
                                ) {
                                    Text(
                                        text = stringResource(labelRes),
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = fg,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                Column(modifier = Modifier.fillMaxWidth().widthIn(max = 680.dp)) {
                    SectionLabel(stringResource(R.string.settings_color_theme_label))
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                            modifier = Modifier.padding(20.dp)
                        ) {
                            VeloAccentPalettes.chunked(3).forEach { rowPalettes ->
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    rowPalettes.forEach { palette ->
                                        val selected = preferences.accentColorId == palette.id
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .weight(1f)
                                                .aspectRatio(1f)
                                                .clip(RoundedCornerShape(22.dp))
                                                .clickable { onAccentColorChange(palette.id) }
                                                .testTag("accent_swatch_${palette.id}")
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .size(72.dp)
                                                    .clip(CircleShape)
                                                    .background(
                                                        Brush.linearGradient(
                                                            listOf(palette.primary, palette.gradientEnd)
                                                        )
                                                    )
                                                    .then(
                                                        if (selected) {
                                                            Modifier.border(
                                                                width = 3.dp,
                                                                color = Color.White,
                                                                shape = CircleShape
                                                            )
                                                        } else {
                                                            Modifier
                                                        }
                                                    )
                                            ) {
                                                if (selected) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Check,
                                                        contentDescription = null,
                                                        tint = palette.onPrimary,
                                                        modifier = Modifier.size(30.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun DownloadsSettingsScreen(
    preferences: AppPreferences,
    isEngineReady: Boolean,
    engineVersion: String?,
    isUpdatingEngine: Boolean,
    onVideoQualityChange: (Int) -> Unit,
    onAudioFormatChange: (String) -> Unit,
    onAudioBitrateChange: (Int) -> Unit,
    onParallelConnectionsChange: (Int) -> Unit,
    onWifiOnlyChange: (Boolean) -> Unit,
    onClipboardDetectChange: (Boolean) -> Unit,
    onUpdateEngineClick: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxSize()
    ) {
        SubScreenHeader(title = stringResource(R.string.settings_downloads_title), onBack = onBack)
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth().widthIn(max = 680.dp)) {
                    Column {
                        SettingsNavRow(
                            icon = Icons.Rounded.Folder,
                            iconBg = BadgeBlue,
                            title = stringResource(R.string.settings_download_folder),
                            trailingText = stringResource(R.string.settings_download_folder_value),
                            showChevron = false,
                            onClick = {}
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            icon = Icons.Rounded.Wifi,
                            iconBg = BadgeGreen,
                            title = stringResource(R.string.settings_wifi_only),
                            subtitle = stringResource(R.string.settings_wifi_only_desc),
                            checked = preferences.wifiOnly,
                            onCheckedChange = onWifiOnlyChange,
                            tag = "settings_wifi_only_switch"
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            icon = Icons.Rounded.ContentPaste,
                            iconBg = BadgeAmber,
                            title = stringResource(R.string.settings_clipboard_detect),
                            subtitle = stringResource(R.string.settings_clipboard_detect_desc),
                            checked = preferences.clipboardAutoDetect,
                            onCheckedChange = onClipboardDetectChange,
                            tag = "settings_clipboard_switch"
                        )
                    }
                }
            }

            item {
                GlassCard(modifier = Modifier.fillMaxWidth().widthIn(max = 680.dp)) {
                    Column {
                        SettingsSegmentedBlock(
                            icon = Icons.Rounded.Bolt,
                            iconBg = BadgePink,
                            title = stringResource(R.string.settings_parallel_connections),
                            options = listOf(2, 4, 6, 8).map { it to "$it" },
                            selected = preferences.parallelConnections.coerceIn(2, 8),
                            onSelect = onParallelConnectionsChange
                        )
                        SettingsDivider()
                        SettingsSegmentedBlock(
                            icon = Icons.Rounded.HighQuality,
                            iconBg = BadgeIndigo,
                            title = stringResource(R.string.settings_video_quality),
                            options = listOf(1080, 720, 480, 360).map { it to "${it}p" },
                            selected = preferences.preferredVideoHeight,
                            onSelect = onVideoQualityChange
                        )
                        SettingsDivider()
                        SettingsSegmentedBlock(
                            icon = Icons.Rounded.AudioFile,
                            iconBg = BadgePurple,
                            title = stringResource(R.string.settings_audio_format),
                            options = listOf("mp3" to "MP3", "m4a" to "M4A"),
                            selected = preferences.preferredAudioFormat.lowercase(),
                            onSelect = onAudioFormatChange
                        )
                        SettingsDivider()
                        SettingsSegmentedBlock(
                            icon = Icons.Rounded.GraphicEq,
                            iconBg = BadgeCyan,
                            title = stringResource(R.string.settings_audio_bitrate),
                            options = listOf(320, 256, 192, 128).map { it to "$it" },
                            selected = preferences.preferredAudioBitrate,
                            onSelect = onAudioBitrateChange
                        )
                    }
                }
            }

            item {
                Column(modifier = Modifier.fillMaxWidth().widthIn(max = 680.dp)) {
                    SectionLabel(stringResource(R.string.settings_extractors_header))
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Column {
                            val statusText = when {
                                isUpdatingEngine -> stringResource(R.string.status_updating_engine)
                                !isEngineReady -> stringResource(R.string.settings_about_engine_loading)
                                !engineVersion.isNullOrBlank() -> engineVersion
                                else -> stringResource(R.string.settings_about_engine_ready)
                            }
                            SettingsNavRow(
                                icon = Icons.Rounded.Build,
                                iconBg = BadgeGreen,
                                title = stringResource(R.string.settings_extractors_label),
                                trailingText = statusText,
                                showChevron = false,
                                onClick = {}
                            )
                            SettingsDivider()
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !isUpdatingEngine, onClick = onUpdateEngineClick)
                                    .padding(horizontal = 16.dp, vertical = 14.dp)
                                    .testTag("settings_update_engine_button")
                            ) {
                                VeloColoredIconTile(
                                    icon = Icons.Rounded.Sync,
                                    backgroundColor = BadgeBlue
                                )
                                Spacer(modifier = Modifier.width(14.dp))
                                Text(
                                    text = stringResource(R.string.settings_update_now),
                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = LocalVeloAppearance.current.accent.primary,
                                    modifier = Modifier.weight(1f)
                                )
                                if (isUpdatingEngine) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.2.dp,
                                        color = LocalVeloAppearance.current.accent.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.settings_extractors_footer),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(14.dp)) }
        }
    }
}

@Composable
internal fun AboutSettingsScreen(
    preferences: AppPreferences,
    isEngineReady: Boolean,
    engineVersion: String?,
    updateState: UpdateState,
    onAutoCheckUpdatesChange: (Boolean) -> Unit,
    onCheckUpdatesClick: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }
    val appearance = LocalVeloAppearance.current

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxSize()
    ) {
        SubScreenHeader(title = stringResource(R.string.settings_about_title), onBack = onBack)
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize()
        ) {
            // Identity header matching About screenshot
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 680.dp)
                        .padding(horizontal = 4.dp, vertical = 6.dp)
                ) {
                    VeloAppBadge(size = 64.dp)
                    Spacer(modifier = Modifier.width(16.dp))
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontWeight = FontWeight.ExtraBold
                                ),
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Surface(
                                color = BadgeAmber,
                                shape = RoundedCornerShape(100.dp)
                            ) {
                                Text(
                                    text = "v${BuildConfig.VERSION_NAME}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = Color(0xFF1A1405),
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.settings_app_tagline),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item {
                GlassCard(modifier = Modifier.fillMaxWidth().widthIn(max = 680.dp)) {
                    Column {
                        SettingsNavRow(
                            icon = Icons.Rounded.Info,
                            iconBg = BadgeBlue,
                            title = stringResource(R.string.about_version_label),
                            trailingText = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                            showChevron = false,
                            onClick = {}
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            icon = Icons.Rounded.ArrowCircleDown,
                            iconBg = BadgeGreen,
                            title = stringResource(R.string.settings_update_auto),
                            checked = preferences.autoCheckUpdates,
                            onCheckedChange = onAutoCheckUpdatesChange,
                            tag = "about_auto_update_switch"
                        )
                        SettingsDivider()
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(
                                    enabled = updateState !is UpdateState.Checking,
                                    onClick = onCheckUpdatesClick
                                )
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                                .testTag("about_check_update_row")
                        ) {
                            VeloColoredIconTile(
                                icon = if (updateState is UpdateState.UpToDate) {
                                    Icons.Rounded.CheckCircle
                                } else {
                                    Icons.Rounded.ArrowCircleDown
                                },
                                backgroundColor = BadgeBlue
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.about_check_update),
                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                val sub = when (updateState) {
                                    UpdateState.Checking -> stringResource(R.string.update_checking)
                                    UpdateState.UpToDate -> stringResource(R.string.update_up_to_date)
                                    UpdateState.Unavailable -> stringResource(R.string.update_unavailable)
                                    is UpdateState.Error -> stringResource(updateState.messageResId)
                                    is UpdateState.Available -> stringResource(
                                        R.string.update_available_version,
                                        updateState.info.versionName
                                    )
                                    else -> null
                                }
                                if (sub != null) {
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (updateState is UpdateState.Checking) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.2.dp,
                                    color = appearance.accent.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        SettingsDivider()
                        SettingsNavRow(
                            icon = Icons.Rounded.Build,
                            iconBg = BadgeGreen,
                            title = stringResource(R.string.about_extractor_engine),
                            trailingText = when {
                                !isEngineReady -> stringResource(R.string.settings_about_engine_loading)
                                !engineVersion.isNullOrBlank() -> engineVersion
                                else -> stringResource(R.string.settings_about_engine_ready)
                            },
                            showChevron = false,
                            onClick = {}
                        )
                    }
                }
            }

            item {
                GlassCard(modifier = Modifier.fillMaxWidth().widthIn(max = 680.dp)) {
                    Text(
                        text = stringResource(R.string.about_description),
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
internal fun FaqSettingsScreen(onBack: () -> Unit) {
    BackHandler { onBack() }
    val faqs = listOf(
        R.string.faq_q1 to R.string.faq_a1,
        R.string.faq_q2 to R.string.faq_a2,
        R.string.faq_q3 to R.string.faq_a3,
        R.string.faq_q4 to R.string.faq_a4,
        R.string.faq_q5 to R.string.faq_a5,
        R.string.faq_q6 to R.string.faq_a6
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxSize()
    ) {
        SubScreenHeader(title = stringResource(R.string.settings_faq_title), onBack = onBack)
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize()
        ) {
            items(faqs.size) { index ->
                val (qRes, aRes) = faqs[index]
                GlassCard(modifier = Modifier.fillMaxWidth().widthIn(max = 680.dp)) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = stringResource(qRes),
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = stringResource(aRes),
                            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            item { Spacer(modifier = Modifier.height(14.dp)) }
        }
    }
}

@Composable
internal fun PlayerSettingsScreen(
    preferences: AppPreferences,
    onPlaybackSpeedChange: (Float) -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxSize()
    ) {
        SubScreenHeader(title = stringResource(R.string.settings_player_title), onBack = onBack)
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth().widthIn(max = 680.dp)) {
                    SettingsSegmentedBlock(
                        icon = Icons.Rounded.Speed,
                        iconBg = BadgePurple,
                        title = stringResource(R.string.settings_player_speed),
                        options = listOf(0.75f to "0.75x", 1.0f to "1x", 1.25f to "1.25x", 1.5f to "1.5x", 2.0f to "2x"),
                        selected = preferences.playbackSpeed,
                        onSelect = onPlaybackSpeedChange
                    )
                }
            }

            item {
                GlassCard(modifier = Modifier.fillMaxWidth().widthIn(max = 680.dp)) {
                    Column {
                        SettingsNavRow(
                            icon = Icons.Rounded.Headphones,
                            iconBg = BadgeIndigo,
                            title = stringResource(R.string.settings_player_bg_audio),
                            subtitle = stringResource(R.string.settings_player_bg_audio_desc),
                            showChevron = false,
                            onClick = {}
                        )
                        SettingsDivider()
                        SettingsNavRow(
                            icon = Icons.Rounded.PictureInPictureAlt,
                            iconBg = BadgeBlue,
                            title = stringResource(R.string.player_pip),
                            subtitle = stringResource(R.string.settings_player_pip_desc),
                            showChevron = false,
                            onClick = {}
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.6.sp
        ),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 10.dp, bottom = 8.dp)
    )
}
