package com.example

import android.Manifest
import android.app.PictureInPictureParams
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.MediaKind
import com.example.data.model.ParseUiState
import com.example.ui.components.MiniPlayerBar
import com.example.ui.components.UnknownSourcesDialog
import com.example.ui.components.UpdateAvailableSheet
import com.example.ui.screens.DownloadsScreen
import com.example.ui.screens.FormatSelectorSheet
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.PlayerScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.VeloTheme
import com.example.ui.viewmodel.MainViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private val isInPipMode = mutableStateOf(false)
    private val selectedTabState = mutableIntStateOf(TAB_HOME)

    private val unknownSourcesLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.onUnknownSourcesPermissionReturned()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            val prefs by viewModel.preferences.collectAsStateWithLifecycle()
            VeloTheme(
                themeMode = prefs.themeMode,
                dynamicColor = prefs.dynamicColor
            ) {
                VeloRoot(
                    viewModel = viewModel,
                    selectedTab = selectedTabState.intValue,
                    onSelectTab = { selectedTabState.intValue = it },
                    isInPipMode = isInPipMode.value,
                    canEnterPip = packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) &&
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O,
                    onEnterPip = { enterVideoPip() },
                    onOpenUnknownSourcesSettings = { openUnknownSourcesSettings() }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val playback = viewModel.playbackState.value
        val showPlayer = viewModel.showPlayerScreen.value
        if (showPlayer && playback.currentItem?.kind == MediaKind.VIDEO && playback.isPlaying) {
            enterVideoPip()
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipMode.value = isInPictureInPictureMode
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val tabExtra = intent.getIntExtra(EXTRA_OPEN_TAB, -1)
        if (tabExtra in TAB_HOME..TAB_LIBRARY) {
            selectedTabState.intValue = tabExtra
        }
        if (intent.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val shared = intent.getStringExtra(Intent.EXTRA_TEXT)
            if (!shared.isNullOrBlank()) {
                selectedTabState.intValue = TAB_HOME
                viewModel.handleIncomingShareText(shared)
            }
        }
    }

    private fun enterVideoPip() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        ) {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .build()
            runCatching { enterPictureInPictureMode(params) }
        }
    }

    private fun openUnknownSourcesSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:$packageName")
            )
            unknownSourcesLauncher.launch(settingsIntent)
        }
    }

    companion object {
        const val TAB_HOME = 0
        const val TAB_DOWNLOADS = 1
        const val TAB_LIBRARY = 2
        const val EXTRA_OPEN_TAB = "extra_open_tab"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VeloRoot(
    viewModel: MainViewModel,
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    isInPipMode: Boolean,
    canEnterPip: Boolean,
    onEnterPip: () -> Unit,
    onOpenUnknownSourcesSettings: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }

    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val urlInput by viewModel.urlInput.collectAsStateWithLifecycle()
    val clipboardUrl by viewModel.clipboardDetectedUrl.collectAsStateWithLifecycle()
    val parseState by viewModel.parseState.collectAsStateWithLifecycle()
    val allDownloads by viewModel.allDownloads.collectAsStateWithLifecycle()
    val filteredDownloads by viewModel.filteredDownloads.collectAsStateWithLifecycle()
    val downloadsFilter by viewModel.downloadsFilter.collectAsStateWithLifecycle()
    val activeCount by viewModel.activeDownloadsCount.collectAsStateWithLifecycle()
    val libraryItems by viewModel.libraryItems.collectAsStateWithLifecycle()
    val libraryQuery by viewModel.libraryQuery.collectAsStateWithLifecycle()
    val libraryKindFilter by viewModel.libraryKindFilter.collectAsStateWithLifecycle()
    val librarySortMode by viewModel.librarySortMode.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val showPlayerScreen by viewModel.showPlayerScreen.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val showUpdateSheet by viewModel.showUpdateSheet.collectAsStateWithLifecycle()
    val showUnknownSourcesDialog by viewModel.showUnknownSourcesDialog.collectAsStateWithLifecycle()
    val isEngineReady by viewModel.isEngineReady.collectAsStateWithLifecycle()
    val engineVersion by viewModel.engineVersion.collectAsStateWithLifecycle()
    val isUpdatingEngine by viewModel.isUpdatingEngine.collectAsStateWithLifecycle()

    var showSettings by remember { mutableStateOf(false) }

    val notificationPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { resId ->
            snackbarHostState.showSnackbar(context.getString(resId))
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val cm = context.getSystemService(ClipboardManager::class.java)
                val clipText = cm?.primaryClip?.takeIf { it.itemCount > 0 }
                    ?.getItemAt(0)
                    ?.coerceToText(context)
                    ?.toString()
                viewModel.onClipboardTextFound(clipText)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (showPlayerScreen && playbackState.currentItem != null) {
        PlayerScreen(
            state = playbackState,
            playerHolder = viewModel.playerHolder,
            isInPipMode = isInPipMode,
            canEnterPip = canEnterPip,
            onEnterPip = onEnterPip,
            onSwitchToBackgroundAudio = { viewModel.switchToBackgroundAudioMode() },
            onDismiss = { viewModel.closePlayerScreen(stopAudio = false) }
        )
        return
    }

    if (showSettings) {
        SettingsScreen(
            preferences = preferences,
            isEngineReady = isEngineReady,
            engineVersion = engineVersion,
            isUpdatingEngine = isUpdatingEngine,
            updateState = updateState,
            onBack = { showSettings = false },
            onThemeModeChange = viewModel::setThemeMode,
            onDynamicColorChange = viewModel::setDynamicColor,
            onDefaultKindChange = viewModel::setDefaultKind,
            onVideoQualityChange = viewModel::setPreferredVideoHeight,
            onAudioFormatChange = viewModel::setPreferredAudioFormat,
            onAudioBitrateChange = viewModel::setPreferredAudioBitrate,
            onWifiOnlyChange = viewModel::setWifiOnly,
            onClipboardDetectChange = viewModel::setClipboardAutoDetect,
            onAutoCheckUpdatesChange = viewModel::setAutoCheckUpdates,
            onCheckUpdatesClick = { viewModel.checkForUpdates(silent = false) },
            onUpdateEngineClick = { viewModel.updateEngineManually() }
        )
        if (showUpdateSheet) {
            UpdateAvailableSheet(
                state = updateState,
                onUpdateNow = viewModel::startUpdateDownload,
                onInstallReady = viewModel::attemptInstallPendingApk,
                onDismiss = viewModel::dismissUpdateSheet
            )
        }
        if (showUnknownSourcesDialog) {
            UnknownSourcesDialog(
                onOpenSettings = onOpenUnknownSourcesSettings,
                onDismiss = viewModel::dismissUnknownSourcesDialog
            )
        }
        return
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = when (selectedTab) {
                                    MainActivity.TAB_DOWNLOADS -> stringResource(R.string.downloads_title)
                                    MainActivity.TAB_LIBRARY -> stringResource(R.string.library_title)
                                    else -> stringResource(R.string.app_name)
                                },
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            if (selectedTab == MainActivity.TAB_HOME) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                            }
                        }
                    },
                    actions = {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = CircleShape,
                            modifier = Modifier.padding(end = 12.dp)
                        ) {
                            IconButton(
                                onClick = { showSettings = true },
                                modifier = Modifier.testTag("top_bar_settings_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = stringResource(R.string.nav_settings),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            },
            bottomBar = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background.copy(alpha = 0.92f))
                ) {
                    MiniPlayerBar(
                        state = playbackState,
                        onOpen = { viewModel.openPlayerScreen() },
                        onTogglePlay = { viewModel.playerHolder.togglePlayPause() },
                        onClose = { viewModel.playerHolder.stopAndClear() }
                    )
                    if (!useRail) {
                        VeloFloatingNavBar(
                            selectedTab = selectedTab,
                            activeCount = activeCount,
                            onSelectTab = onSelectTab
                        )
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    VeloNavigationRail(
                        selectedTab = selectedTab,
                        activeCount = activeCount,
                        onSelectTab = onSelectTab
                    )
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    AnimatedContent(
                        targetState = selectedTab,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "tabTransition"
                    ) { tab ->
                        when (tab) {
                            MainActivity.TAB_HOME -> HomeScreen(
                                urlInput = urlInput,
                                clipboardUrl = clipboardUrl,
                                parseState = parseState,
                                recentDownloads = allDownloads,
                                onUrlChange = viewModel::onUrlInputChange,
                                onClearUrl = viewModel::clearUrlInput,
                                onFetch = { viewModel.fetchMediaInfo() },
                                onAcceptClipboard = viewModel::acceptClipboardUrl,
                                onDismissClipboard = viewModel::dismissClipboardBanner,
                                onViewAllDownloads = { onSelectTab(MainActivity.TAB_DOWNLOADS) },
                                onOpenCompleted = viewModel::playCompletedDownload
                            )
                            MainActivity.TAB_DOWNLOADS -> DownloadsScreen(
                                downloads = filteredDownloads,
                                activeFilter = downloadsFilter,
                                onFilterChange = viewModel::setDownloadsFilter,
                                onPause = viewModel::pauseDownload,
                                onResume = viewModel::resumeDownload,
                                onCancel = viewModel::cancelDownload,
                                onRetry = viewModel::retryDownload,
                                onPlay = viewModel::playCompletedDownload,
                                onShare = { entity ->
                                    val uri = entity.savedUri ?: return@DownloadsScreen
                                    val mime = if (entity.mediaKind == MediaKind.AUDIO) "audio/*" else "video/*"
                                    runCatching {
                                        context.startActivity(
                                            Intent.createChooser(
                                                viewModel.createShareIntent(uri, mime),
                                                entity.title
                                            )
                                        )
                                    }
                                },
                                onDelete = { entity -> viewModel.deleteDownloadRecord(entity, deleteFile = false) },
                                onClearCompleted = viewModel::clearCompletedDownloads
                            )
                            else -> LibraryScreen(
                                items = libraryItems,
                                query = libraryQuery,
                                kindFilter = libraryKindFilter,
                                sortMode = librarySortMode,
                                onQueryChange = viewModel::setLibraryQuery,
                                onKindFilterChange = viewModel::setLibraryKindFilter,
                                onSortChange = viewModel::setLibrarySortMode,
                                onRefresh = viewModel::refreshLibrary,
                                onPlay = viewModel::playMediaItem,
                                onShare = { item ->
                                    runCatching {
                                        context.startActivity(
                                            Intent.createChooser(
                                                viewModel.createShareIntent(item.contentUri, item.mimeType),
                                                item.title
                                            )
                                        )
                                    }
                                },
                                onDelete = viewModel::deleteLibraryItem
                            )
                        }
                    }
                }
            }
        }
    }

    val readyState = parseState as? ParseUiState.Ready
    if (readyState != null) {
        FormatSelectorSheet(
            info = readyState.info,
            preferences = preferences,
            onStartDownload = { opt ->
                viewModel.startDownload(readyState.info, opt)
                onSelectTab(MainActivity.TAB_DOWNLOADS)
            },
            onDismiss = viewModel::dismissFormatSheet
        )
    }

    if (showUpdateSheet) {
        UpdateAvailableSheet(
            state = updateState,
            onUpdateNow = viewModel::startUpdateDownload,
            onInstallReady = viewModel::attemptInstallPendingApk,
            onDismiss = viewModel::dismissUpdateSheet
        )
    }

    if (showUnknownSourcesDialog) {
        UnknownSourcesDialog(
            onOpenSettings = onOpenUnknownSourcesSettings,
            onDismiss = viewModel::dismissUnknownSourcesDialog
        )
    }
}

@Composable
private fun VeloFloatingNavBar(
    selectedTab: Int,
    activeCount: Int,
    onSelectTab: (Int) -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 10.dp)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(28.dp),
            shadowElevation = 10.dp,
            tonalElevation = 4.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(6.dp)
            ) {
                FloatingNavItem(
                    label = stringResource(R.string.nav_home),
                    selected = selectedTab == MainActivity.TAB_HOME,
                    selectedIcon = Icons.Rounded.Home,
                    unselectedIcon = Icons.Outlined.Home,
                    badgeCount = 0,
                    onClick = { onSelectTab(MainActivity.TAB_HOME) },
                    tag = "nav_home",
                    modifier = Modifier.weight(1f)
                )
                FloatingNavItem(
                    label = stringResource(R.string.nav_downloads),
                    selected = selectedTab == MainActivity.TAB_DOWNLOADS,
                    selectedIcon = Icons.Rounded.ArrowDownward,
                    unselectedIcon = Icons.Outlined.ArrowDownward,
                    badgeCount = activeCount,
                    onClick = { onSelectTab(MainActivity.TAB_DOWNLOADS) },
                    tag = "nav_downloads",
                    modifier = Modifier.weight(1f)
                )
                FloatingNavItem(
                    label = stringResource(R.string.nav_library),
                    selected = selectedTab == MainActivity.TAB_LIBRARY,
                    selectedIcon = Icons.Rounded.PlayCircle,
                    unselectedIcon = Icons.Outlined.PlayCircle,
                    badgeCount = 0,
                    onClick = { onSelectTab(MainActivity.TAB_LIBRARY) },
                    tag = "nav_library",
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun FloatingNavItem(
    label: String,
    selected: Boolean,
    selectedIcon: ImageVector,
    unselectedIcon: ImageVector,
    badgeCount: Int,
    onClick: () -> Unit,
    tag: String,
    modifier: Modifier = Modifier
) {
    val bg by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        label = "navPillBg"
    )
    val contentTint by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        label = "navPillFg"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(58.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .testTag(tag)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 6.dp)
        ) {
            if (badgeCount > 0 && !selected) {
                BadgedBox(
                    badge = {
                        Badge(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ) { Text(badgeCount.toString()) }
                    }
                ) {
                    Icon(
                        imageVector = unselectedIcon,
                        contentDescription = label,
                        tint = contentTint,
                        modifier = Modifier.size(21.dp)
                    )
                }
            } else {
                Icon(
                    imageVector = if (selected) selectedIcon else unselectedIcon,
                    contentDescription = label,
                    tint = contentTint,
                    modifier = Modifier.size(21.dp)
                )
            }
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = contentTint,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun VeloNavigationRail(
    selectedTab: Int,
    activeCount: Int,
    onSelectTab: (Int) -> Unit
) {
    NavigationRail(
        containerColor = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxHeight()
    ) {
        Spacer(modifier = Modifier.width(8.dp))
        NavigationRailItem(
            selected = selectedTab == MainActivity.TAB_HOME,
            onClick = { onSelectTab(MainActivity.TAB_HOME) },
            icon = {
                Icon(
                    imageVector = if (selectedTab == MainActivity.TAB_HOME) Icons.Rounded.Home else Icons.Outlined.Home,
                    contentDescription = stringResource(R.string.nav_home)
                )
            },
            label = { Text(stringResource(R.string.nav_home)) }
        )
        NavigationRailItem(
            selected = selectedTab == MainActivity.TAB_DOWNLOADS,
            onClick = { onSelectTab(MainActivity.TAB_DOWNLOADS) },
            icon = {
                BadgedBox(
                    badge = {
                        if (activeCount > 0) {
                            Badge { Text(activeCount.toString()) }
                        }
                    }
                ) {
                    Icon(
                        imageVector = if (selectedTab == MainActivity.TAB_DOWNLOADS) Icons.Rounded.ArrowDownward else Icons.Outlined.ArrowDownward,
                        contentDescription = stringResource(R.string.nav_downloads)
                    )
                }
            },
            label = { Text(stringResource(R.string.nav_downloads)) }
        )
        NavigationRailItem(
            selected = selectedTab == MainActivity.TAB_LIBRARY,
            onClick = { onSelectTab(MainActivity.TAB_LIBRARY) },
            icon = {
                Icon(
                    imageVector = if (selectedTab == MainActivity.TAB_LIBRARY) Icons.Rounded.PlayCircle else Icons.Outlined.PlayCircle,
                    contentDescription = stringResource(R.string.nav_library)
                )
            },
            label = { Text(stringResource(R.string.nav_library)) }
        )
    }
}
