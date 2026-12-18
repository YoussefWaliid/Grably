package com.example.ui.viewmodel

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app: VeloApp = application as VeloApp
    val playerHolder = PlayerControllerHolder(application)

    val preferences: StateFlow<AppPreferences> = app.preferencesRepository.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppPreferences())

    val isEngineReady: StateFlow<Boolean> = app.isEngineReady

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
    private var startupUpdateChecked = false

    init {
        playerHolder.connect()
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
        _urlInput.value = ""
        _parseState.value = ParseUiState.Idle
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
        if (!FormatUtils.isNetworkConnected(app)) {
            _parseState.value = ParseUiState.Error(R.string.error_no_internet)
            return
        }

        _urlInput.value = validUrl
        _parseState.value = ParseUiState.Loading

        viewModelScope.launch {
            val ready = app.ensureEngineInitialized()
            if (!ready) {
                _parseState.value = ParseUiState.Error(R.string.error_engine_unavailable)
                return@launch
            }
            val result = app.mediaExtractor.fetchMediaInfo(validUrl)
            result.onSuccess { info ->
                _parseState.value = ParseUiState.Ready(info)
            }.onFailure {
                _parseState.value = ParseUiState.Error(R.string.error_extract_failed)
            }
        }
    }

    fun dismissFormatSheet() {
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
            app.downloadRepository.updateStatus(id, DownloadStatus.QUEUED.name, null)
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
        playerHolder.playItem(item)
        _showPlayerScreen.value = true
    }

    fun openPlayerScreen() {
        if (playbackState.value.currentItem != null) {
            _showPlayerScreen.value = true
        }
    }

    fun closePlayerScreen(stopAudio: Boolean = false) {
        _showPlayerScreen.value = false
        val isVideo = playbackState.value.currentItem?.kind == MediaKind.VIDEO
        if (stopAudio || isVideo) {
            if (stopAudio) {
                playerHolder.stopAndClear()
            } else if (playbackState.value.isPlaying) {
                // Keep background playback running for audio; pause video when minimized
                playerHolder.togglePlayPause()
            }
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

    // Auto-Updater actions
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
                    _updateState.value = UpdateState.Available(result.info)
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
            _updateState.value = UpdateState.Available(current.info)
        }
    }

    fun startUpdateDownload(info: UpdateInfo) {
        updateDownloadJob?.cancel()
        _updateState.value = UpdateState.Downloading(
            info = info,
            progressPercent = 0,
            downloadedBytes = 0L,
            totalBytes = info.apkSizeBytes
        )
        updateDownloadJob = viewModelScope.launch {
            val result = app.autoUpdater.downloadApk(info) { pct, done, total ->
                _updateState.value = UpdateState.Downloading(
                    info = info,
                    progressPercent = pct,
                    downloadedBytes = done,
                    totalBytes = total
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

    override fun onCleared() {
        playerHolder.release()
        super.onCleared()
    }
}
