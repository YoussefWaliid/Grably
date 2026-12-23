package com.example.ui.screens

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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.LibrarySortMode
import com.example.data.model.LocalMediaItem
import com.example.data.model.MediaKind
import com.example.ui.components.GlassCard
import com.example.ui.theme.BadgeAmber
import com.example.ui.theme.BadgeBlue
import com.example.ui.theme.BadgeGreen
import com.example.ui.theme.BadgePink
import com.example.ui.theme.BadgePurple
import com.example.ui.theme.LocalVeloAppearance
import com.example.util.FormatUtils

@Composable
fun LibraryScreen(
    items: List<LocalMediaItem>,
    query: String,
    kindFilter: MediaKind?,
    sortMode: LibrarySortMode,
    onQueryChange: (String) -> Unit,
    onKindFilterChange: (MediaKind?) -> Unit,
    onSortChange: (LibrarySortMode) -> Unit,
    onRefresh: () -> Unit,
    onPlay: (LocalMediaItem) -> Unit,
    onShare: (LocalMediaItem) -> Unit,
    onDelete: (LocalMediaItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val appearance = LocalVeloAppearance.current
    var pendingDelete by remember { mutableStateOf<LocalMediaItem?>(null) }
    var pendingBatchDelete by remember { mutableStateOf(false) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedUris by remember { mutableStateOf(setOf<String>()) }

    val activeSelectedItems = remember(items, selectedUris) {
        items.filter { it.contentUri in selectedUris }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.fillMaxSize()
    ) {
        // Bold "My Files" header + Sort & Batch Delete/Select icons
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp)
                .padding(start = 20.dp, end = 8.dp, top = 10.dp, bottom = 6.dp)
        ) {
            Text(
                text = if (selectionMode) {
                    stringResource(R.string.files_selected_count, activeSelectedItems.size)
                } else {
                    stringResource(R.string.files_title)
                },
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 32.sp
                ),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (selectionMode) {
                    IconButton(
                        onClick = {
                            selectionMode = false
                            selectedUris = emptySet()
                        },
                        modifier = Modifier.testTag("library_cancel_select_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.action_cancel),
                            tint = appearance.accent.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    IconButton(
                        onClick = { if (activeSelectedItems.isNotEmpty()) pendingBatchDelete = true },
                        enabled = activeSelectedItems.isNotEmpty(),
                        modifier = Modifier.testTag("library_batch_delete_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = stringResource(R.string.action_delete),
                            tint = if (activeSelectedItems.isNotEmpty()) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                            },
                            modifier = Modifier.size(22.dp)
                        )
                    }
                } else {
                    Box {
                        IconButton(
                            onClick = { sortMenuExpanded = true },
                            modifier = Modifier.testTag("library_sort_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Sort,
                                contentDescription = stringResource(R.string.library_sort_newest),
                                tint = appearance.accent.primary,
                                modifier = Modifier.size(23.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = sortMenuExpanded,
                            onDismissRequest = { sortMenuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.library_sort_newest)) },
                                onClick = {
                                    onSortChange(LibrarySortMode.NEWEST)
                                    sortMenuExpanded = false
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.library_sort_name)) },
                                onClick = {
                                    onSortChange(LibrarySortMode.NAME)
                                    sortMenuExpanded = false
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.library_sort_size)) },
                                onClick = {
                                    onSortChange(LibrarySortMode.SIZE)
                                    sortMenuExpanded = false
                                }
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            if (items.isNotEmpty()) {
                                selectionMode = true
                                selectedUris = emptySet()
                            }
                        },
                        enabled = items.isNotEmpty(),
                        modifier = Modifier.testTag("library_select_header_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = stringResource(R.string.files_tile_select),
                            tint = if (items.isNotEmpty()) {
                                appearance.accent.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                            },
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }

        // Quick-action glass tiles row matching reference screenshot
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 6.dp)
        ) {
            FilesQuickTile(
                icon = Icons.Rounded.VideoLibrary,
                iconTint = BadgePink,
                label = stringResource(R.string.files_tile_video),
                active = kindFilter == MediaKind.VIDEO,
                onClick = {
                    onKindFilterChange(if (kindFilter == MediaKind.VIDEO) null else MediaKind.VIDEO)
                },
                tag = "files_tile_video"
            )
            FilesQuickTile(
                icon = Icons.Rounded.GraphicEq,
                iconTint = BadgePurple,
                label = stringResource(R.string.files_tile_audio),
                active = kindFilter == MediaKind.AUDIO,
                onClick = {
                    onKindFilterChange(if (kindFilter == MediaKind.AUDIO) null else MediaKind.AUDIO)
                },
                tag = "files_tile_audio"
            )
            FilesQuickTile(
                icon = Icons.Rounded.Refresh,
                iconTint = BadgeBlue,
                label = stringResource(R.string.files_tile_refresh),
                active = false,
                onClick = onRefresh,
                tag = "library_refresh_button"
            )
            FilesQuickTile(
                icon = if (selectionMode) Icons.Rounded.CheckCircle else Icons.Rounded.Check,
                iconTint = BadgeGreen,
                label = stringResource(R.string.files_tile_select),
                active = selectionMode,
                onClick = {
                    selectionMode = !selectionMode
                    if (!selectionMode) selectedUris = emptySet()
                },
                tag = "files_tile_select"
            )
        }

        // Translucent Glass Search Pill
        GlassCard(
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp)
                .padding(horizontal = 18.dp, vertical = 8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 10.dp)
                ) {
                    if (query.isEmpty()) {
                        Text(
                            text = stringResource(R.string.files_search_hint),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        cursorBrush = SolidColor(appearance.accent.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("library_search_input")
                    )
                }
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.action_clear),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // Filter Pills
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 4.dp)
        ) {
            MinimalPillFilter(
                label = stringResource(R.string.filter_all),
                selected = kindFilter == null,
                onClick = { onKindFilterChange(null) },
                tag = "library_filter_all"
            )
            MinimalPillFilter(
                label = stringResource(R.string.filter_video),
                selected = kindFilter == MediaKind.VIDEO,
                onClick = { onKindFilterChange(MediaKind.VIDEO) },
                tag = "library_filter_video"
            )
            MinimalPillFilter(
                label = stringResource(R.string.filter_audio),
                selected = kindFilter == MediaKind.AUDIO,
                onClick = { onKindFilterChange(MediaKind.AUDIO) },
                tag = "library_filter_audio"
            )
        }

        if (items.isEmpty()) {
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
                            .clip(RoundedCornerShape(22.dp))
                            .background(appearance.glassSurfaceStrong),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (kindFilter == MediaKind.AUDIO) {
                                Icons.Rounded.GraphicEq
                            } else {
                                Icons.Rounded.VideoLibrary
                            },
                            contentDescription = null,
                            tint = appearance.accent.primary,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = stringResource(R.string.library_empty_title),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.library_empty_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxSize()
            ) {
                items(items, key = { it.contentUri }) { media ->
                    val isSelected = media.contentUri in selectedUris
                    LibraryItemCard(
                        item = media,
                        selectionMode = selectionMode,
                        selected = isSelected,
                        onClick = {
                            if (selectionMode) {
                                selectedUris = if (isSelected) {
                                    selectedUris - media.contentUri
                                } else {
                                    selectedUris + media.contentUri
                                }
                            } else {
                                onPlay(media)
                            }
                        },
                        onPlay = { onPlay(media) },
                        onShare = { onShare(media) },
                        onDeleteRequest = { pendingDelete = media },
                        modifier = Modifier.widthIn(max = 680.dp)
                    )
                }
                item { Spacer(modifier = Modifier.height(18.dp)) }
            }
        }
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text(stringResource(R.string.library_delete_confirm_title)) },
            text = { Text(stringResource(R.string.library_delete_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDelete(target)
                        pendingDelete = null
                    }
                ) {
                    Text(
                        text = stringResource(R.string.action_delete),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (pendingBatchDelete) {
        AlertDialog(
            onDismissRequest = { pendingBatchDelete = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text(stringResource(R.string.library_delete_confirm_title)) },
            text = { Text(stringResource(R.string.library_delete_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        activeSelectedItems.forEach(onDelete)
                        selectedUris = emptySet()
                        selectionMode = false
                        pendingBatchDelete = false
                    }
                ) {
                    Text(
                        text = stringResource(R.string.action_delete),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingBatchDelete = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun FilesQuickTile(
    icon: ImageVector,
    iconTint: Color,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    tag: String
) {
    val appearance = LocalVeloAppearance.current
    GlassCard(
        shape = RoundedCornerShape(20.dp),
        strong = active,
        onClick = onClick,
        modifier = Modifier
            .size(width = 86.dp, height = 78.dp)
            .testTag(tag)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxSize()
                .background(if (active) appearance.accent.primary.copy(alpha = 0.16f) else Color.Transparent)
                .padding(horizontal = 6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) appearance.accent.primary else iconTint,
                modifier = Modifier.size(25.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.5.sp
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun LibraryItemCard(
    item: LocalMediaItem,
    selectionMode: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onPlay: () -> Unit,
    onShare: () -> Unit,
    onDeleteRequest: () -> Unit,
    modifier: Modifier = Modifier
) {
    val appearance = LocalVeloAppearance.current
    var menuExpanded by remember { mutableStateOf(false) }

    GlassCard(
        shape = RoundedCornerShape(22.dp),
        strong = selected,
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .testTag("library_item_${item.id}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 12.dp, bottom = 12.dp)
        ) {
            if (selectionMode) {
                Checkbox(
                    checked = selected,
                    onCheckedChange = { onClick() },
                    colors = CheckboxDefaults.colors(
                        checkedColor = appearance.accent.primary,
                        checkmarkColor = appearance.accent.onPrimary
                    ),
                    modifier = Modifier.padding(end = 4.dp)
                )
            }

            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(appearance.glassSurfaceStrong)
            ) {
                if (!item.thumbnailUri.isNullOrBlank()) {
                    AsyncImage(
                        model = item.thumbnailUri,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize()
                    )
                } else {
                    Image(
                        painter = painterResource(
                            id = if (item.kind == MediaKind.AUDIO) {
                                R.drawable.img_audio_cover_1797624717069
                            } else {
                                R.drawable.img_home_backdrop_1797624705544
                            }
                        ),
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize()
                    )
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.56f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val isAudio = item.kind == MediaKind.AUDIO
                    Surface(
                        color = if (isAudio) BadgePurple else BadgeAmber,
                        shape = RoundedCornerShape(100.dp)
                    ) {
                        Text(
                            text = if (isAudio) "AUDIO" else "VIDEO",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp
                            ),
                            color = if (isAudio) Color.White else Color(0xFF1A1405),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                    val meta = buildString {
                        if (item.sizeBytes > 0L) append(FormatUtils.formatBytes(item.sizeBytes))
                        if (item.durationMs > 0L) {
                            if (isNotEmpty()) append(" · ")
                            append(FormatUtils.formatDurationMs(item.durationMs))
                        }
                    }
                    if (meta.isNotEmpty()) {
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }

            if (!selectionMode) {
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.testTag("library_menu_${item.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = stringResource(R.string.action_play),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_play)) },
                            leadingIcon = { Icon(Icons.Rounded.PlayArrow, null) },
                            onClick = {
                                menuExpanded = false
                                onPlay()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_share)) },
                            leadingIcon = { Icon(Icons.Rounded.Share, null) },
                            onClick = {
                                menuExpanded = false
                                onShare()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(R.string.action_delete),
                                    color = MaterialTheme.colorScheme.error
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onDeleteRequest()
                            }
                        )
                    }
                }
            }
        }
    }
}
