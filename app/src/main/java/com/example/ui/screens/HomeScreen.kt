package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.DownloadEntity
import com.example.data.model.DownloadStatus
import com.example.data.model.MediaKind
import com.example.data.model.ParseUiState
import com.example.ui.components.GlassCard
import com.example.ui.components.VeloColoredIconTile
import com.example.ui.theme.BadgeBlue
import com.example.ui.theme.BadgePurple
import com.example.ui.theme.LocalVeloAppearance
import com.example.util.FormatUtils

@Composable
fun HomeScreen(
    urlInput: String,
    clipboardUrl: String?,
    parseState: ParseUiState,
    recentDownloads: List<DownloadEntity>,
    onUrlChange: (String) -> Unit,
    onClearUrl: () -> Unit,
    onFetch: () -> Unit,
    onAcceptClipboard: () -> Unit,
    onDismissClipboard: () -> Unit,
    onViewAllDownloads: () -> Unit,
    onOpenCompleted: (DownloadEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboardManager = LocalClipboardManager.current
    val appearance = LocalVeloAppearance.current
    val loadingState = parseState as? ParseUiState.Loading
    val isLoading = loadingState != null
    val errorState = parseState as? ParseUiState.Error
    val errorResId = errorState?.messageResId
    val errorDetail = errorState?.detail

    LazyColumn(
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.fillMaxSize()
    ) {
        // Bold App Header
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 620.dp)
                    .padding(horizontal = 2.dp, vertical = 4.dp)
            ) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineLarge.copy(
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 32.sp
                    ),
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
        }

        // Top translucent pill link composer with right-side gradient download button
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 620.dp)
            ) {
                GlassCard(
                    shape = RoundedCornerShape(30.dp),
                    strong = true,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.CenterStart,
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 10.dp)
                        ) {
                            if (urlInput.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.home_link_placeholder),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = urlInput,
                                onValueChange = onUrlChange,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(appearance.accent.primary),
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Go
                                ),
                                keyboardActions = KeyboardActions(onGo = { onFetch() }),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("url_input_field")
                            )
                        }

                        if (urlInput.isNotEmpty()) {
                            IconButton(
                                onClick = onClearUrl,
                                modifier = Modifier.testTag("url_clear_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.action_clear),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        } else {
                            IconButton(
                                onClick = {
                                    val clip = clipboardManager.getText()?.text
                                    if (!clip.isNullOrBlank()) {
                                        onUrlChange(clip.trim())
                                    }
                                },
                                modifier = Modifier.testTag("url_paste_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentPaste,
                                    contentDescription = stringResource(R.string.action_paste),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(2.dp))

                        val canSubmit = !isLoading && urlInput.isNotBlank()
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(
                                    brush = if (canSubmit || isLoading) {
                                        appearance.accentGradient
                                    } else {
                                        Brush.linearGradient(
                                            listOf(
                                                appearance.accent.primary.copy(alpha = 0.72f),
                                                appearance.accent.gradientEnd.copy(alpha = 0.72f)
                                            )
                                        )
                                    }
                                )
                                .clickable(enabled = !isLoading) {
                                    if (urlInput.isNotBlank()) {
                                        onFetch()
                                    } else {
                                        val clip = clipboardManager.getText()?.text
                                        if (!clip.isNullOrBlank()) {
                                            onUrlChange(clip.trim())
                                        }
                                    }
                                }
                                .testTag("fetch_formats_button")
                        ) {
                            if (isLoading) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.4.dp,
                                    color = appearance.accent.onPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowDownward,
                                    contentDescription = stringResource(R.string.action_fetch),
                                    tint = appearance.accent.onPrimary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }

                // Inline error + expandable clean details
                if (errorResId != null) {
                    var showErrorDetails by remember(errorDetail) { mutableStateOf(false) }
                    Spacer(modifier = Modifier.height(8.dp))
                    Column(modifier = Modifier.padding(horizontal = 12.dp)) {
                        Text(
                            text = stringResource(errorResId),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        if (!errorDetail.isNullOrBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { showErrorDetails = !showErrorDetails }
                                    .padding(end = 6.dp)
                                    .testTag("error_details_toggle")
                            ) {
                                Text(
                                    text = stringResource(
                                        if (showErrorDetails) R.string.error_details_hide else R.string.error_details_show
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Icon(
                                    imageVector = if (showErrorDetails) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            AnimatedVisibility(visible = showErrorDetails) {
                                GlassCard(
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = errorDetail,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Clipboard detected banner
        if (clipboardUrl != null) {
            item {
                AnimatedVisibility(
                    visible = true,
                    enter = slideInVertically { -it / 2 } + fadeIn(),
                    exit = slideOutVertically { -it / 2 } + fadeOut()
                ) {
                    GlassCard(
                        shape = RoundedCornerShape(22.dp),
                        strong = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 620.dp)
                            .testTag("clipboard_banner")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(appearance.accent.primary.copy(alpha = 0.2f))
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Link,
                                    contentDescription = null,
                                    tint = appearance.accent.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.clipboard_detected_title),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = clipboardUrl,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            TextButton(
                                onClick = onAcceptClipboard,
                                modifier = Modifier.testTag("clipboard_download_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.clipboard_detected_action),
                                    fontWeight = FontWeight.Bold,
                                    color = appearance.accent.primary
                                )
                            }
                            IconButton(
                                onClick = onDismissClipboard,
                                modifier = Modifier.testTag("clipboard_dismiss_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.clipboard_dismiss),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Loading shimmer card
        if (loadingState != null) {
            item {
                InstantPreviewShimmerCard(
                    loading = loadingState,
                    modifier = Modifier.widthIn(max = 620.dp)
                )
            }
        }

        // Centered Hero Orb + Tagline
        item {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 620.dp)
                    .padding(top = 18.dp, bottom = 8.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(144.dp)
                ) {
                    // Ambient outer glow ring
                    Box(
                        modifier = Modifier
                            .size(144.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        appearance.accent.primary.copy(alpha = 0.28f),
                                        appearance.accent.gradientEnd.copy(alpha = 0.08f),
                                        Color.Transparent
                                    )
                                )
                            )
                    )
                    // Main gradient orb
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(106.dp)
                            .clip(CircleShape)
                            .background(appearance.accentGradient)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(92.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color.White.copy(alpha = 0.16f),
                                            Color.Transparent
                                        )
                                    )
                                )
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ArrowDownward,
                                contentDescription = null,
                                tint = appearance.accent.onPrimary,
                                modifier = Modifier.size(46.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = stringResource(R.string.home_hero_tagline),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 18.sp
                    ),
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center
                )
            }
        }

        // 3-Column Glass Highlight Strip: Fast | Organized | Free
        item {
            GlassCard(
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 620.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 15.dp)
                ) {
                    StripFeatureLabel(
                        text = stringResource(R.string.home_pill_fast),
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .width(0.8.dp)
                            .height(20.dp)
                            .background(appearance.glassBorder)
                    )
                    StripFeatureLabel(
                        text = stringResource(R.string.home_pill_organized),
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .width(0.8.dp)
                            .height(20.dp)
                            .background(appearance.glassBorder)
                    )
                    StripFeatureLabel(
                        text = stringResource(R.string.home_pill_free),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Two sleek glass info cards: Direct links & Supported sites
        item {
            HomeInfoGlassCard(
                icon = Icons.Rounded.Bolt,
                iconBg = BadgeBlue,
                title = stringResource(R.string.home_direct_links_title),
                description = stringResource(R.string.home_direct_links_desc),
                modifier = Modifier.widthIn(max = 620.dp)
            )
        }

        item {
            HomeInfoGlassCard(
                icon = Icons.Rounded.Language,
                iconBg = BadgePurple,
                title = stringResource(R.string.home_supported_sites_title),
                description = stringResource(R.string.home_supported_sites_desc),
                modifier = Modifier.widthIn(max = 620.dp)
            )
        }

        // Optional compact recent downloads section when history exists
        if (recentDownloads.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 620.dp)
                        .padding(top = 6.dp, start = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.home_recent_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    TextButton(
                        onClick = onViewAllDownloads,
                        modifier = Modifier.testTag("home_view_all_downloads")
                    ) {
                        Text(
                            text = stringResource(R.string.home_view_all),
                            color = appearance.accent.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            items(recentDownloads.take(3), key = { it.id }) { item ->
                RecentDownloadGlassCard(
                    entity = item,
                    onClick = {
                        if (item.downloadStatus == DownloadStatus.COMPLETED) {
                            onOpenCompleted(item)
                        } else {
                            onViewAllDownloads()
                        }
                    },
                    modifier = Modifier.widthIn(max = 620.dp)
                )
            }
        }

        item { Spacer(modifier = Modifier.height(10.dp)) }
    }
}

@Composable
private fun StripFeatureLabel(
    text: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge.copy(
            fontWeight = FontWeight.SemiBold
        ),
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
        maxLines = 1,
        modifier = modifier
    )
}

@Composable
private fun HomeInfoGlassCard(
    icon: ImageVector,
    iconBg: Color,
    title: String,
    description: String,
    modifier: Modifier = Modifier
) {
    GlassCard(
        shape = RoundedCornerShape(22.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                VeloColoredIconTile(
                    icon = icon,
                    backgroundColor = iconBg,
                    size = 32.dp,
                    iconSize = 18.dp
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun InstantPreviewShimmerCard(
    loading: ParseUiState.Loading,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val alpha by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.6f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 750),
            repeatMode = RepeatMode.Reverse
        ),
        label = "shimmerAlpha"
    )
    val shimmerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha * 0.24f)

    GlassCard(
        shape = RoundedCornerShape(22.dp),
        strong = true,
        modifier = modifier
            .fillMaxWidth()
            .testTag("loading_preview_card")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .width(104.dp)
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(shimmerColor)
                ) {
                    if (!loading.previewThumbnail.isNullOrBlank()) {
                        AsyncImage(
                            model = loading.previewThumbnail,
                            contentDescription = loading.previewTitle,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    if (!loading.previewTitle.isNullOrBlank()) {
                        Text(
                            text = loading.previewTitle,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.9f)
                                .height(14.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(shimmerColor)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.55f)
                                .height(14.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(shimmerColor)
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    if (!loading.previewChannel.isNullOrBlank()) {
                        Text(
                            text = loading.previewChannel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.4f)
                                .height(11.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(shimmerColor)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.loading_formats_hint),
                style = MaterialTheme.typography.bodySmall,
                color = LocalVeloAppearance.current.accent.primary
            )
        }
    }
}

@Composable
private fun RecentDownloadGlassCard(
    entity: DownloadEntity,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val appearance = LocalVeloAppearance.current
    GlassCard(
        shape = RoundedCornerShape(20.dp),
        onClick = onClick,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(width = 72.dp, height = 50.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(appearance.glassSurfaceStrong)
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
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                val meta = if (entity.downloadStatus == DownloadStatus.COMPLETED && entity.fileSizeBytes > 0L) {
                    "${entity.formatLabel} · ${FormatUtils.formatBytes(entity.fileSizeBytes)}"
                } else {
                    entity.formatLabel
                }
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(appearance.glassSurfaceStrong)
            ) {
                Icon(
                    imageVector = if (entity.downloadStatus == DownloadStatus.COMPLETED) {
                        Icons.Rounded.PlayArrow
                    } else {
                        Icons.Rounded.ArrowDownward
                    },
                    contentDescription = null,
                    tint = if (entity.downloadStatus == DownloadStatus.COMPLETED) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        appearance.accent.primary
                    },
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
