package com.example.ui.viewmodel

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.R
import com.example.VeloApp
import com.example.data.local.DownloadEntity
import com.example.data.model.AppPreferences
import com.example.data.model.AppThemeMode
import com.example.data.model.DownloadStatus
import com.example.data.model.DownloadsFilter
import com.example.data.model.LibrarySortMode
import com.example.data.model.LocalMediaItem
import com.example.data.model.MediaFormatOption
import com.example.data.model.MediaInfo
import com.example.data.model.MediaKind
import com.example.data.model.ParseUiState
import com.example.data.model.UpdateInfo
import com.example.data.model.UpdateState
import com.example.player.PlaybackUiState
import com.example.player.PlayerControllerHolder
import com.example.service.DownloadService
import com.example.updater.CheckResult
import com.example.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app: VeloApp = application as VeloApp
    val playerHolder = PlayerControllerHolder(application, app.preferencesRepository)

    val preferences: StateFlow<AppPreferences> = app.preferencesRepository.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppPreferences())

    private val _tempCacheBytes = MutableStateFlow(0L)
    val tempCacheBytes: StateFlow<Long> = _tempCacheBytes.asStateFlow()

    val isEngineReady: StateFlow<Boolean> = app.isEngineReady
    val engineVersion: StateFlow<String?> = app.engineVersion
    val isUpdatingEngine: StateFlow<Boolean> = app.isUpdatingEngine

    val allDownloads: StateFlow<List<DownloadEntity>> = app.downloadRepository.allDownloads
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val playbackState: StateFlow<PlaybackUiState> = playerHolder.state

    private val _urlInput = MutableStateFlow("")
    val urlInput: StateFlow<String> = _urlInput.asStateFlow()

    private val _clipboardDetectedUrl = MutableStateFlow<String?>(null)
    val clipboardDetectedUrl: StateFlow<String?> = _clipboardDetectedUrl.asStateFlow()
    private var dismissedClipboardUrl: String? = null

    private val _parseState = MutableStateFlow<ParseUiState>(ParseUiState.Idle)
    val parseState: StateFlow<ParseUiState> = _parseState.asStateFlow()

    private val _downloadsFilter = MutableStateFlow(DownloadsFilter.ALL)
    val downloadsFilter: StateFlow<DownloadsFilter> = _downloadsFilter.asStateFlow()

    private val _libraryRawItems = MutableStateFlow<List<LocalMediaItem>>(emptyList())
    private val _libraryQuery = MutableStateFlow("")
    val libraryQuery: StateFlow<String> = _libraryQuery.asStateFlow()

    private val _libraryKindFilter = MutableStateFlow<MediaKind?>(null)
    val libraryKindFilter: StateFlow<MediaKind?> = _libraryKindFilter.asStateFlow()

    private val _librarySortMode = MutableStateFlow(LibrarySortMode.NEWEST)
    val librarySortMode: StateFlow<LibrarySortMode> = _librarySortMode.asStateFlow()

    val libraryItems: StateFlow<List<LocalMediaItem>> = combine(
        _libraryRawItems,
        _libraryQuery,
        _libraryKindFilter,
        _librarySortMode
    ) { items, query, kindFilter, sortMode ->
        val filtered = items.filter { item ->
            val matchesKind = kindFilter == null || item.kind == kindFilter
            val matchesQuery = query.isBlank() ||
                item.title.contains(query, ignoreCase = true) ||
                item.displayName.contains(query, ignoreCase = true)
            matchesKind && matchesQuery
        }
        when (sortMode) {
            LibrarySortMode.NEWEST -> filtered.sortedByDescending { it.dateAddedSec }
            LibrarySortMode.NAME -> filtered.sortedBy { it.title.lowercase() }
            LibrarySortMode.SIZE -> filtered.sortedByDescending { it.sizeBytes }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredDownloads: StateFlow<List<DownloadEntity>> = combine(
        allDownloads,
        _downloadsFilter
    ) { list, filter ->
        when (filter) {
            DownloadsFilter.ALL -> list
            DownloadsFilter.ACTIVE -> list.filter {
                it.downloadStatus in setOf(
                    DownloadStatus.QUEUED,
                    DownloadStatus.DOWNLOADING,
                    DownloadStatus.PROCESSING,
                    DownloadStatus.PAUSED,
                    DownloadStatus.FAILED
                )
            }
            DownloadsFilter.COMPLETED -> list.filter {
                it.downloadStatus == DownloadStatus.COMPLETED
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeDownloadsCount: StateFlow<Int> = combine(allDownloads, _downloadsFilter) { list, _ ->
        list.count {
            it.downloadStatus in setOf(
                DownloadStatus.QUEUED,
                DownloadStatus.DOWNLOADING,
                DownloadStatus.PROCESSING
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    private val _updateState = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val updateState: StateFlow<UpdateState> = _updateState.asStateFlow()

    private val _showUpdateSheet = MutableStateFlow(false)
    val showUpdateSheet: StateFlow<Boolean> = _showUpdateSheet.asStateFlow()

    private val _showUnknownSourcesDialog = MutableStateFlow(false)
    val showUnknownSourcesDialog: StateFlow<Boolean> = _showUnknownSourcesDialog.asStateFlow()

    private val _showPlayerScreen = MutableStateFlow(false)
    val showPlayerScreen: StateFlow<Boolean> = _showPlayerScreen.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    val snackbarEvents: SharedFlow<Int> = _snackbarEvents.asSharedFlow()

    private var pendingInstallApk: File? = null
    private var updateDownloadJob: Job? = null
    private var extractJob: Job? = null
    private var previewJob: Job? = null
    private var startupUpdateChecked = false

    init {
        viewModelScope.launch {
            app.downloadRepository.recoverStaleDownloads()
            if (app.downloadRepository.countPending() > 0) {
                DownloadService.startQueue(app)
            }
        }
        viewModelScope.launch {
            allDownloads.collect { list ->
                val completed = list.filter { it.downloadStatus == DownloadStatus.COMPLETED }
                _libraryRawItems.value = app.mediaStoreRepository.loadLibraryItems(completed)
            }
        }
        viewModelScope.launch {
            val prefs = app.preferencesRepository.preferencesFlow.first()
            if (prefs.autoCheckUpdates && !startupUpdateChecked) {
                startupUpdateChecked = true
                checkForUpdates(silent = true)
            }
        }
    }

    fun onUrlInputChange(value: String) {
        _urlInput.value = value
        if (_parseState.value is ParseUiState.Error) {
            _parseState.value = ParseUiState.Idle
        }
    }

    fun clearUrlInput() {
        cancelInFlightExtraction()
        _urlInput.value = ""
        _parseState.value = ParseUiState.Idle
    }

    private fun cancelInFlightExtraction() {
        extractJob?.cancel()
        extractJob = null
        previewJob?.cancel()
        previewJob = null
        app.mediaExtractor.cancelCurrent()
    }

    fun onClipboardTextFound(rawText: String?) {
        if (!preferences.value.clipboardAutoDetect) return
        val extracted = FormatUtils.extractValidUrl(rawText) ?: return
        if (extracted == dismissedClipboardUrl || extracted == _urlInput.value.trim()) return
        _clipboardDetectedUrl.value = extracted
    }

    fun dismissClipboardBanner() {
        dismissedClipboardUrl = _clipboardDetectedUrl.value
        _clipboardDetectedUrl.value = null
    }

    fun acceptClipboardUrl() {
        val url = _clipboardDetectedUrl.value ?: return
        dismissedClipboardUrl = url
        _clipboardDetectedUrl.value = null
        _urlInput.value = url
        fetchMediaInfo(url)
    }

    fun handleIncomingShareText(sharedText: String?) {
        val url = FormatUtils.extractValidUrl(sharedText) ?: return
        _urlInput.value = url
        fetchMediaInfo(url)
    }

    fun fetchMediaInfo(overrideUrl: String? = null) {
        val raw = overrideUrl ?: _urlInput.value
        val validUrl = FormatUtils.extractValidUrl(raw)
        if (validUrl == null) {
            _parseState.value = ParseUiState.Error(R.string.error_invalid_link)
            return
        }

        // Cancel any stale extraction job immediately before starting the new link
        cancelInFlightExtraction()
        _urlInput.value = validUrl

        // Instant hit from LRU memory cache — 0ms!
        app.mediaExtractor.getCachedInfo(validUrl)?.let { cached ->
            _parseState.value = ParseUiState.Ready(cached)
            return
        }

        if (!FormatUtils.isNetworkConnected(app)) {
            _parseState.value = ParseUiState.Error(R.string.error_no_internet)
            return
        }

        _parseState.value = ParseUiState.Loading(url = validUrl)

        // Fire fast lightweight oEmbed preview concurrently so the Format Selector opens in ~250ms.
        // Never allow an oEmbed failure to cancel or block yt-dlp extraction.
        previewJob = viewModelScope.launch {
            val preview = runCatching {
                app.mediaExtractor.fetchQuickPreview(validUrl)
            }.getOrNull() ?: return@launch
            val curr = _parseState.value
            if (curr is ParseUiState.Loading && curr.url == validUrl) {
                _parseState.value = ParseUiState.Ready(
                    app.mediaExtractor.buildInstantMediaInfo(validUrl, preview)
                )
            }
        }

        extractJob = viewModelScope.launch {
            // Fast path (<1-2s, ZERO Python startup): call YouTube Innertube directly first
            if (FormatUtils.isYouTubeUrl(validUrl)) {
                val innertube = app.mediaExtractor.fetchYouTubeInnertube(validUrl)
                if (innertube is com.example.data.engine.InnertubeResult.Success) {
                    previewJob?.cancel()
                    val info = app.mediaExtractor.cacheAndBuildFromInnertube(validUrl, innertube.payload)
                    val curr = _parseState.value
                    val sameUrl = (curr is ParseUiState.Loading && curr.url == validUrl) ||
                        (curr is ParseUiState.Ready && curr.info.url == validUrl)
                    if (sameUrl) {
                        _parseState.value = ParseUiState.Ready(info)
                    }
                    return@launch
                } else if (innertube is com.example.data.engine.InnertubeResult.PermanentError) {
                    previewJob?.cancel()
                    val curr = _parseState.value
                    if (curr is ParseUiState.Loading && curr.url == validUrl) {
                        val cleaned = FormatUtils.cleanErrorMessage(innertube.reason)
                            .takeIf { it.length >= 4 && !it.contains("github", ignoreCase = true) }
                        _parseState.value = ParseUiState.Error(R.string.error_video_unavailable, cleaned)
                    }
                    return@launch
                }
            }

            // Fallback path: non-YouTube URL or Innertube returned ciphered/unplayable streams
            val ready = app.ensureYtDlpReady()
            if (!ready) {
                val curr = _parseState.value
                if (curr is ParseUiState.Loading && curr.url == validUrl) {
                    _parseState.value = ParseUiState.Error(R.string.error_engine_unavailable)
                }
                return@launch
            }
            val result = app.mediaExtractor.fetchMediaInfo(validUrl)
            val finalResult = if (result.isFailure && FormatUtils.isYouTubeUrl(validUrl) &&
                !result.exceptionOrNull()?.message.orEmpty().contains("cancelled", ignoreCase = true) &&
                !result.exceptionOrNull()?.message.orEmpty().contains("private video", ignoreCase = true) &&
                !result.exceptionOrNull()?.message.orEmpty().contains("unavailable", ignoreCase = true)
            ) {
                val updated = app.updateYtDlpEngine(force = true, preferNightly = true)
                if (updated == com.example.EngineUpdateResult.UPDATED) {
                    app.mediaExtractor.fetchMediaInfo(validUrl)
                } else {
                    result
                }
            } else {
                result
            }
            previewJob?.cancel()
            finalResult.onSuccess { info ->
                val curr = _parseState.value
                val sameUrl = (curr is ParseUiState.Loading && curr.url == validUrl) ||
                    (curr is ParseUiState.Ready && curr.info.url == validUrl)
                if (sameUrl) {
                    _parseState.value = ParseUiState.Ready(info)
                }
            }.onFailure { throwable ->
                val curr = _parseState.value
                if (curr is ParseUiState.Loading && curr.url == validUrl) {
                    val rawMsg = throwable.message.orEmpty()
                    val lower = rawMsg.lowercase()
                    val errorRes = when {
                        lower.contains("timed out") || lower.contains("timeout") ||
                            lower.contains("connection reset") || lower.contains("unable to resolve host") ->
                            R.string.error_network_timeout
                        lower.contains("sign in to confirm") || lower.contains("not a bot") ->
                            R.string.error_bot_check
                        lower.contains("private video") || lower.contains("unavailable") ||
                            lower.contains("has been removed") || lower.contains("members-only") ->
                            R.string.error_video_unavailable
                        lower.contains("age-restricted") || lower.contains("confirm your age") ->
                            R.string.error_age_restricted
                        lower.contains("unsupported url") || lower.contains("not a valid url") ->
                            R.string.error_invalid_link
                        else -> R.string.error_extract_retry
                    }
                    val sanitizedRaw = rawMsg
                        .removePrefix("extract_empty:")
                        .removePrefix("extract_empty")
                        .trim()
                    val cleaned = FormatUtils.cleanErrorMessage(sanitizedRaw)
                        .takeIf { it.length >= 4 && !it.contains("github", ignoreCase = true) }
                    _parseState.value = ParseUiState.Error(errorRes, cleaned)
                } else if (curr is ParseUiState.Ready && curr.info.url == validUrl && curr.info.isLoadingDetails) {
                    _parseState.value = ParseUiState.Ready(curr.info.copy(isLoadingDetails = false))
                }
            }
        }
    }

    fun dismissFormatSheet() {
        cancelInFlightExtraction()
        _parseState.value = ParseUiState.Idle
    }

    fun startDownload(info: MediaInfo, option: MediaFormatOption) {
        if (preferences.value.wifiOnly && !FormatUtils.isWifiConnected(app)) {
            _snackbarEvents.tryEmit(R.string.error_wifi_only)
            return
        }
        if (!FormatUtils.hasSufficientStorage(app)) {
            _snackbarEvents.tryEmit(R.string.error_insufficient_storage)
            return
        }

        // Stop any background metadata yt-dlp process immediately so DownloadService gets 100% CPU/network
        cancelInFlightExtraction()
        _parseState.value = ParseUiState.Idle
        viewModelScope.launch {
            val entity = DownloadEntity(
                url = info.url,
                title = info.title,
                channel = info.channel,
                thumbnailUrl = info.thumbnailUrl,
                durationSeconds = info.durationSeconds,
                kind = option.kind.name,
                formatLabel = if (option.kind == MediaKind.AUDIO) {
                    "${option.container.uppercase()} · ${option.label}"
                } else {
                    "${option.label} · ${option.container.uppercase()}"
                },
                formatSelector = option.formatSelector,
                container = option.container,
                audioBitrateKbps = option.audioBitrateKbps,
                status = DownloadStatus.QUEUED.name
            )
            app.downloadRepository.enqueue(entity)
            DownloadService.startQueue(app)
            _snackbarEvents.tryEmit(R.string.sheet_download_started)
        }
    }

    fun setDownloadsFilter(filter: DownloadsFilter) {
        _downloadsFilter.value = filter
    }

    fun pauseDownload(id: Long) {
        DownloadService.pause(app, id)
    }

    fun resumeDownload(id: Long) {
        if (!FormatUtils.isNetworkConnected(app)) {
            _snackbarEvents.tryEmit(R.string.error_no_internet)
            return
        }
        DownloadService.resume(app, id)
    }

    fun cancelDownload(id: Long) {
        DownloadService.cancel(app, id)
    }

    fun retryDownload(id: Long) {
        if (!FormatUtils.isNetworkConnected(app)) {
            _snackbarEvents.tryEmit(R.string.error_no_internet)
            return
        }
        viewModelScope.launch {
            app.downloadRepository.resetForRetry(id)
            DownloadService.startQueue(app)
        }
    }

    fun deleteDownloadRecord(entity: DownloadEntity, deleteFile: Boolean = false) {
        viewModelScope.launch {
            if (deleteFile && !entity.savedUri.isNullOrBlank()) {
                app.mediaStoreRepository.deleteMediaUri(entity.savedUri)
            }
            app.downloadRepository.deleteById(entity.id)
        }
    }

    fun clearCompletedDownloads() {
        viewModelScope.launch {
            app.downloadRepository.clearCompleted()
        }
    }

    // Library actions
    fun setLibraryQuery(query: String) {
        _libraryQuery.value = query
    }

    fun setLibraryKindFilter(kind: MediaKind?) {
        _libraryKindFilter.value = kind
    }

    fun setLibrarySortMode(mode: LibrarySortMode) {
        _librarySortMode.value = mode
    }

    fun refreshLibrary() {
        viewModelScope.launch {
            val completed = allDownloads.value.filter { it.downloadStatus == DownloadStatus.COMPLETED }
            _libraryRawItems.value = app.mediaStoreRepository.loadLibraryItems(completed)
        }
    }

    fun deleteLibraryItem(item: LocalMediaItem) {
        viewModelScope.launch {
            app.mediaStoreRepository.deleteMediaUri(item.contentUri)
            if (item.id > 0L) {
                app.downloadRepository.deleteById(item.id)
            }
            app.preferencesRepository.clearResumePosition(item.contentUri)
            if (playbackState.value.currentItem?.contentUri == item.contentUri) {
                playerHolder.stopAndClear()
                _showPlayerScreen.value = false
            }
            refreshLibrary()
        }
    }

    fun playCompletedDownload(entity: DownloadEntity) {
        val uri = entity.savedUri ?: return
        val item = LocalMediaItem(
            id = entity.id,
            contentUri = uri,
            title = entity.title,
            displayName = "${entity.title}.${entity.container.lowercase()}",
            kind = entity.mediaKind,
            mimeType = app.mediaStoreRepository.resolveMimeType(entity.container, entity.mediaKind),
            sizeBytes = entity.fileSizeBytes,
            durationMs = entity.durationSeconds * 1000L,
            dateAddedSec = entity.updatedAt / 1000L,
            relativeFolder = entity.savedFolder
                ?: if (entity.mediaKind == MediaKind.AUDIO) "Music/Velo" else "Downloads/Velo",
            thumbnailUri = entity.thumbnailUrl
        )
        playMediaItem(item)
    }

    fun playMediaItem(item: LocalMediaItem) {
        val queue = libraryItems.value.ifEmpty { listOf(item) }
        playerHolder.playItem(item, queue)
        _showPlayerScreen.value = true
    }

    fun openPlayerScreen() {
        if (playbackState.value.currentItem != null) {
            _showPlayerScreen.value = true
        }
    }

    fun switchToBackgroundAudioMode() {
        _showPlayerScreen.value = false
    }

    fun closePlayerScreen(stopAudio: Boolean = false) {
        _showPlayerScreen.value = false
        playerHolder.persistCurrentPosition()
        val isVideo = playbackState.value.currentItem?.kind == MediaKind.VIDEO
        if (stopAudio) {
            playerHolder.stopAndClear()
        } else if (isVideo && playbackState.value.isPlaying) {
            playerHolder.togglePlayPause()
        }
    }

    fun createShareIntent(uriString: String, mimeType: String): Intent {
        return Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, android.net.Uri.parse(uriString))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    // Preferences actions
    fun setThemeMode(mode: AppThemeMode) = viewModelScope.launch {
        app.preferencesRepository.setThemeMode(mode)
    }

    fun setBackgroundMode(mode: com.example.data.model.AppBackgroundMode) = viewModelScope.launch {
        app.preferencesRepository.setBackgroundMode(mode)
    }

    fun setAccentColorId(id: Int) = viewModelScope.launch {
        app.preferencesRepository.setAccentColorId(id)
    }

    fun setParallelConnections(count: Int) = viewModelScope.launch {
        app.preferencesRepository.setParallelConnections(count)
    }

    fun setPlaybackSpeed(speed: Float) = viewModelScope.launch {
        app.preferencesRepository.setPlaybackSpeed(speed)
    }

    fun refreshTempCacheSize() = viewModelScope.launch(Dispatchers.IO) {
        val dir = java.io.File(app.cacheDir, "downloads")
        val size = if (dir.exists()) {
            dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        } else 0L
        _tempCacheBytes.value = size
    }

    fun clearTempFiles() = viewModelScope.launch(Dispatchers.IO) {
        runCatching {
            java.io.File(app.cacheDir, "downloads").deleteRecursively()
        }
        _tempCacheBytes.value = 0L
        _snackbarEvents.tryEmit(R.string.settings_temp_cleared)
    }

    fun clearAllDownloadHistory() = viewModelScope.launch(Dispatchers.IO) {
        allDownloads.value
            .filter {
                it.downloadStatus != DownloadStatus.DOWNLOADING &&
                    it.downloadStatus != DownloadStatus.QUEUED &&
                    it.downloadStatus != DownloadStatus.PROCESSING
            }
            .forEach { app.downloadRepository.deleteById(it.id) }
        _snackbarEvents.tryEmit(R.string.settings_history_cleared)
    }

    fun setDynamicColor(enabled: Boolean) = viewModelScope.launch {
        app.preferencesRepository.setDynamicColor(enabled)
    }

    fun setDefaultKind(kind: MediaKind) = viewModelScope.launch {
        app.preferencesRepository.setDefaultKind(kind)
    }

    fun setPreferredVideoHeight(height: Int) = viewModelScope.launch {
        app.preferencesRepository.setPreferredVideoHeight(height)
    }

    fun setPreferredAudioFormat(format: String) = viewModelScope.launch {
        app.preferencesRepository.setPreferredAudioFormat(format)
    }

    fun setPreferredAudioBitrate(bitrate: Int) = viewModelScope.launch {
        app.preferencesRepository.setPreferredAudioBitrate(bitrate)
    }

    fun setWifiOnly(enabled: Boolean) = viewModelScope.launch {
        app.preferencesRepository.setWifiOnly(enabled)
    }

    fun setClipboardAutoDetect(enabled: Boolean) = viewModelScope.launch {
        app.preferencesRepository.setClipboardAutoDetect(enabled)
        if (!enabled) _clipboardDetectedUrl.value = null
    }

    fun setAutoCheckUpdates(enabled: Boolean) = viewModelScope.launch {
        app.preferencesRepository.setAutoCheckUpdates(enabled)
    }

    // Auto-Updater actions (delta patch preferred with seamless full-APK fallback)
    fun checkForUpdates(silent: Boolean) {
        if (!silent) {
            _updateState.value = UpdateState.Checking
        }
        viewModelScope.launch {
            if (silent && !FormatUtils.isNetworkConnected(app)) {
                return@launch
            }
            when (val result = app.autoUpdater.checkForUpdate()) {
                is CheckResult.UpdateAvailable -> {
                    val useDelta = !result.info.patchDownloadUrl.isNullOrBlank() &&
                        result.info.patchFromVersionCode == BuildConfig.VERSION_CODE &&
                        result.info.patchSizeBytes > 0L
                    _updateState.value = UpdateState.Available(result.info, willUseDeltaPatch = useDelta)
                    _showUpdateSheet.value = true
                }
                CheckResult.UpToDate -> {
                    if (!silent) {
                        _updateState.value = UpdateState.UpToDate
                    }
                }
                CheckResult.Unavailable -> {
                    if (!silent) {
                        _updateState.value = UpdateState.Unavailable
                    }
                }
                CheckResult.Failed -> {
                    if (!silent) {
                        _updateState.value = UpdateState.Error(R.string.update_failed)
                    }
                }
            }
        }
    }

    fun dismissUpdateSheet() {
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        _showUpdateSheet.value = false
        val current = _updateState.value
        if (current is UpdateState.Downloading) {
            _updateState.value = UpdateState.Available(current.info, willUseDeltaPatch = current.isDeltaPatch)
        }
    }

    fun startUpdateDownload(info: UpdateInfo) {
        updateDownloadJob?.cancel()
        val useDelta = !info.patchDownloadUrl.isNullOrBlank() &&
            info.patchFromVersionCode == BuildConfig.VERSION_CODE &&
            info.patchSizeBytes > 0L

        _updateState.value = UpdateState.Downloading(
            info = info,
            progressPercent = 0,
            downloadedBytes = 0L,
            totalBytes = if (useDelta) info.patchSizeBytes else info.apkSizeBytes,
            isDeltaPatch = useDelta,
            isApplyingPatch = false
        )
        updateDownloadJob = viewModelScope.launch {
            val result = app.autoUpdater.downloadAndPrepareApk(info) { pct, done, total, isDelta, isApplying ->
                _updateState.value = UpdateState.Downloading(
                    info = info,
                    progressPercent = pct,
                    downloadedBytes = done,
                    totalBytes = total,
                    isDeltaPatch = isDelta,
                    isApplyingPatch = isApplying
                )
            }
            result.onSuccess { apkFile ->
                pendingInstallApk = apkFile
                _updateState.value = UpdateState.ReadyToInstall(info, apkFile.absolutePath)
                attemptInstallPendingApk()
            }.onFailure {
                _updateState.value = UpdateState.Error(
                    messageResId = R.string.update_download_failed,
                    isDownloadError = true,
                    info = info
                )
            }
        }
    }

    fun attemptInstallPendingApk() {
        val apk = pendingInstallApk ?: return
        if (!apk.exists()) return

        if (app.autoUpdater.canRequestPackageInstalls()) {
            _showUnknownSourcesDialog.value = false
            val launched = app.autoUpdater.triggerInstaller(apk)
            if (!launched) {
                _snackbarEvents.tryEmit(R.string.update_download_failed)
            }
        } else {
            _showUnknownSourcesDialog.value = true
        }
    }

    fun dismissUnknownSourcesDialog() {
        _showUnknownSourcesDialog.value = false
    }

    fun onUnknownSourcesPermissionReturned() {
        _showUnknownSourcesDialog.value = false
        if (app.autoUpdater.canRequestPackageInstalls()) {
            attemptInstallPendingApk()
        }
    }

    fun updateEngineManually() {
        viewModelScope.launch {
            val result = app.updateYtDlpEngine(force = true, preferNightly = true)
            val msg = when (result) {
                com.example.EngineUpdateResult.UPDATED -> R.string.engine_updated
                com.example.EngineUpdateResult.UP_TO_DATE -> R.string.engine_up_to_date
                com.example.EngineUpdateResult.FAILED -> R.string.engine_update_failed
            }
            _snackbarEvents.tryEmit(msg)
        }
    }

    override fun onCleared() {
        cancelInFlightExtraction()
        playerHolder.release()
        super.onCleared()
    }
}
