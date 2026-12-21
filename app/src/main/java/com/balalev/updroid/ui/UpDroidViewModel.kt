package com.balalev.updroid.ui

import android.content.pm.PackageInstaller
import android.net.Uri
import android.provider.OpenableColumns
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.balalev.updroid.AppContainer
import com.balalev.updroid.R
import com.balalev.updroid.data.prefs.UserSettings
import com.balalev.updroid.domain.ScanSnapshot
import com.balalev.updroid.domain.SearchSnapshot
import com.balalev.updroid.domain.model.AppUpdate
import com.balalev.updroid.domain.model.BackgroundInterval
import com.balalev.updroid.domain.model.InstalledApp
import com.balalev.updroid.domain.model.InstallTaskState
import com.balalev.updroid.domain.model.SearchResult
import com.balalev.updroid.domain.model.SourceId
import com.balalev.updroid.domain.model.ThemeMode
import com.balalev.updroid.domain.model.TrackedRepo
import com.balalev.updroid.domain.model.UpdateHistoryEntry
import com.balalev.updroid.installer.ApkExporter
import com.balalev.updroid.installer.InstallEventBus
import com.balalev.updroid.installer.ShizukuStatus
import com.balalev.updroid.installer.SignatureMismatchException
import com.balalev.updroid.widget.UpDroidWidgetUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class UpDroidViewModel(
    private val container: AppContainer
) : ViewModel() {

    val settings: StateFlow<UserSettings> = container.preferencesRepository.settingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = UserSettings()
        )

    val updateHistory: StateFlow<List<UpdateHistoryEntry>> = container.preferencesRepository.updateHistoryFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    private val _scanSnapshot = MutableStateFlow(ScanSnapshot(isScanning = true))
    val scanSnapshot: StateFlow<ScanSnapshot> = _scanSnapshot.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledApp>>(emptyList())
    val installedApps: StateFlow<List<InstalledApp>> = _installedApps.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _searchSources = MutableStateFlow(SourceId.DEFAULT_ENABLED)
    val searchSources: StateFlow<Set<SourceId>> = _searchSources.asStateFlow()

    private val _searchSnapshot = MutableStateFlow(SearchSnapshot())
    val searchSnapshot: StateFlow<SearchSnapshot> = _searchSnapshot.asStateFlow()

    private val _installStates = MutableStateFlow<Map<String, InstallTaskState>>(emptyMap())
    val installStates: StateFlow<Map<String, InstallTaskState>> = _installStates.asStateFlow()

    private val _shizukuStatus = MutableStateFlow(ShizukuStatus.NOT_INSTALLED)
    val shizukuStatus: StateFlow<ShizukuStatus> = _shizukuStatus.asStateFlow()

    private val _cacheSizeBytes = MutableStateFlow(0L)
    val cacheSizeBytes: StateFlow<Long> = _cacheSizeBytes.asStateFlow()

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    private val _isUpdatingAll = MutableStateFlow(false)
    val isUpdatingAll: StateFlow<Boolean> = _isUpdatingAll.asStateFlow()

    private var updateAllJob: Job? = null
    private var scanSettingsChanged = false
    private var scanJob: Job? = null
    private var searchJob: Job? = null
    private val activeDownloads = mutableMapOf<String, Job>()
    private val pendingHistoryMeta = mutableMapOf<String, UpdateHistoryEntry>()

    init {
        viewModelScope.launch {
            _searchSources.value = container.preferencesRepository.settingsFlow.first().enabledSources
                .ifEmpty { SourceId.DEFAULT_ENABLED }
        }
        observeInstallEvents()
        refreshShizukuStatus()
        refreshInstalledApps()
        refreshCacheSize()
        scanForUpdates(forceRefreshCache = false)
    }

    private fun observeInstallEvents() {
        viewModelScope.launch {
            InstallEventBus.events.collect { event ->
                val pkg = event.packageName
                when (event.status) {
                    PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                        updateInstallState(pkg, InstallTaskState.PendingUserAction)
                    }
                    PackageInstaller.STATUS_SUCCESS -> {
                        updateInstallState(pkg, InstallTaskState.Success)
                        val historyEntry = pendingHistoryMeta.remove(pkg)
                        historyEntry?.let { entry ->
                            container.preferencesRepository.addHistoryEntry(
                                entry.copy(timestampMillis = System.currentTimeMillis())
                            )
                        }
                        _scanSnapshot.update { snap ->
                            snap.copy(updates = snap.updates.filterNot { it.packageName == pkg })
                        }
                        refreshInstalledApps()
                        runCatching {
                            UpDroidWidgetUpdater.pushUpdates(container.appContext, _scanSnapshot.value.updates)
                        }
                        _events.tryEmit(UiEvent.ShowMessage(text(R.string.msg_installed, historyEntry?.appName ?: pkg)))
                    }
                    PackageInstaller.STATUS_FAILURE_ABORTED -> {
                        updateInstallState(pkg, InstallTaskState.Idle)
                    }
                    else -> {
                        val msg = event.message ?: text(R.string.msg_install_failed, event.status)
                        updateInstallState(pkg, InstallTaskState.Error(msg))
                        _events.tryEmit(UiEvent.ShowMessage(msg))
                    }
                }
            }
        }
    }

    fun refreshInstalledApps() {
        viewModelScope.launch {
            val currentSettings = container.preferencesRepository.settingsFlow.first()
            val apps = container.installedAppsRepository.getInstalledApps(
                includeSystemApps = currentSettings.showSystemApps
            )
            _installedApps.value = apps
        }
    }

    private fun text(@StringRes res: Int, vararg args: Any): String = container.appContext.getString(res, *args)

    private fun showError(error: Throwable) {
        _events.tryEmit(UiEvent.ShowMessage(error.userMessage(container.appContext)))
    }

    /** Scans again if a setting that affects the result changed since the last scan. */
    fun rescanIfSettingsChanged() {
        if (scanSettingsChanged) scanForUpdates(forceRefreshCache = false)
    }

    fun scanForUpdates(forceRefreshCache: Boolean = false) {
        scanSettingsChanged = false
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            val currentSettings = container.preferencesRepository.settingsFlow.first()
            container.updateEngine.scanForUpdates(
                settings = currentSettings,
                forceRefreshCache = forceRefreshCache
            ).collect { snapshot ->
                _scanSnapshot.value = snapshot
                if (!snapshot.isScanning) {
                    refreshCacheSize()
                    if (snapshot.updates.isNotEmpty() || !snapshot.isInconclusive) {
                        runCatching {
                            UpDroidWidgetUpdater.pushUpdates(container.appContext, snapshot.updates)
                        }
                    }
                }
            }
        }
    }

    fun onSearchQueryChange(newQuery: String) {
        _searchQuery.value = newQuery
        triggerSearch(debounced = true)
    }

    fun toggleSearchSource(sourceId: SourceId) {
        _searchSources.update { current ->
            if (sourceId in current && current.size > 1) {
                current - sourceId
            } else {
                current + sourceId
            }
        }
        if (_searchQuery.value.trim().length >= 2) {
            triggerSearch(debounced = false)
        }
    }

    fun executeSearchNow() {
        val q = _searchQuery.value.trim()
        if (q.length >= 2) {
            viewModelScope.launch {
                container.preferencesRepository.addRecentSearch(q)
            }
        }
        triggerSearch(debounced = false)
    }

    fun selectRecentSearch(query: String) {
        _searchQuery.value = query
        executeSearchNow()
    }

    fun clearRecentSearches() {
        viewModelScope.launch {
            container.preferencesRepository.clearRecentSearches()
        }
    }

    fun setPinnedAppSource(packageName: String, sourceId: SourceId?) {
        viewModelScope.launch {
            container.preferencesRepository.setPinnedAppSource(packageName, sourceId)
            scanForUpdates(forceRefreshCache = false)
        }
    }

    fun refreshCacheSize() {
        viewModelScope.launch {
            _cacheSizeBytes.value = withContext(Dispatchers.IO) {
                container.updateEngine.calculateCacheSizeBytes()
            }
        }
    }

    fun installLocalApkUri(uri: Uri) {
        val canUseShizuku = settings.value.useShizuku && container.apkInstaller.isShizukuReady()
        if (!canUseShizuku && !container.apkInstaller.canRequestPackageInstalls()) {
            _events.tryEmit(UiEvent.RequestInstallPermission)
            return
        }
        viewModelScope.launch {
            runCatching {
                val copiedFile = withContext(Dispatchers.IO) {
                    val resolver = container.appContext.contentResolver
                    var displayName = "local_package.apk"
                    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            cursor.getString(0)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                        }
                    }
                    val ext = when {
                        displayName.endsWith(".apks", true) -> "apks"
                        displayName.endsWith(".xapk", true) -> "xapk"
                        else -> "apk"
                    }
                    val dir = java.io.File(container.appContext.cacheDir, "apks").apply { mkdirs() }
                    val target = java.io.File(dir, "local_${System.currentTimeMillis()}.$ext")
                    resolver.openInputStream(uri)?.use { input ->
                        target.outputStream().use { out -> input.copyTo(out) }
                    } ?: throw LocalizedException(R.string.error_unreadable_apk)
                    target
                }
                val pkgName = withContext(Dispatchers.IO) {
                    container.signatureVerifier.getArchivePackageName(copiedFile)
                }
                if (pkgName == null) {
                    copiedFile.delete()
                    throw LocalizedException(R.string.error_unreadable_apk)
                }
                val useShizuku = container.preferencesRepository.settingsFlow.first().useShizuku
                container.apkInstaller.installApkFile(copiedFile, pkgName, useShizuku = useShizuku)
                refreshCacheSize()
            }.onFailure { err ->
                if (err is SignatureMismatchException) {
                    _events.tryEmit(UiEvent.ShowMessage(text(R.string.error_signature_mismatch)))
                } else {
                    showError(err)
                }
            }
        }
    }

    private fun triggerSearch(debounced: Boolean) {
        searchJob?.cancel()
        val query = _searchQuery.value.trim()
        if (query.length < 2) {
            _searchSnapshot.value = SearchSnapshot()
            return
        }
        _searchSnapshot.update { it.copy(isSearching = true) }
        searchJob = viewModelScope.launch {
            if (debounced) delay(400L)
            val currentSettings = container.preferencesRepository.settingsFlow.first()
            container.updateEngine.searchApps(
                query = query,
                selectedSources = _searchSources.value,
                settings = currentSettings
            ).collect { snapshot ->
                _searchSnapshot.value = snapshot
            }
        }
    }

    fun downloadAndInstall(update: AppUpdate) {
        val url = update.downloadUrl
        if (url.isNullOrBlank()) {
            update.externalPageUrl?.let { _events.tryEmit(UiEvent.OpenUrl(it)) }
            return
        }
        rememberForHistory(update)
        startInstallFlow(
            packageName = update.packageName,
            downloadUrl = url,
            isSplitArchive = update.isSplitArchive
        )
    }

    private fun rememberForHistory(update: AppUpdate) {
        pendingHistoryMeta[update.packageName] = UpdateHistoryEntry(
            packageName = update.packageName,
            appName = update.appName,
            fromVersion = update.currentVersionName,
            toVersion = update.newVersionName,
            sourceId = update.sourceId,
            timestampMillis = System.currentTimeMillis()
        )
    }

    fun downloadAndInstall(result: SearchResult) {
        val url = result.downloadUrl
        if (url.isNullOrBlank()) {
            result.externalPageUrl?.let { _events.tryEmit(UiEvent.OpenUrl(it)) }
            return
        }
        pendingHistoryMeta[result.packageName] = UpdateHistoryEntry(
            packageName = result.packageName,
            appName = result.name,
            fromVersion = "",
            toVersion = result.versionName,
            sourceId = result.sourceId,
            timestampMillis = System.currentTimeMillis()
        )
        startInstallFlow(
            packageName = result.packageName,
            downloadUrl = url,
            isSplitArchive = result.isSplitArchive
        )
    }

    fun refreshShizukuStatus() {
        viewModelScope.launch {
            _shizukuStatus.value = withContext(Dispatchers.IO) {
                container.shizukuInstaller.getStatus()
            }
        }
    }

    fun requestShizukuPermission() {
        container.shizukuInstaller.requestPermission()
    }

    fun setUseShizuku(enabled: Boolean) {
        viewModelScope.launch {
            container.preferencesRepository.setUseShizuku(enabled)
            if (!enabled) {
                container.preferencesRepository.setAutoUpdateWithShizuku(false)
            }
            val current = container.preferencesRepository.settingsFlow.first()
            container.workScheduler.schedule(
                interval = current.backgroundInterval,
                wifiOnly = current.wifiOnlyBackground,
                requireCharging = current.useShizuku && current.autoUpdateWithShizuku
            )
            refreshShizukuStatus()
        }
    }

    fun setAutoUpdateWithShizuku(enabled: Boolean) {
        viewModelScope.launch {
            container.preferencesRepository.setAutoUpdateWithShizuku(enabled)
            val current = container.preferencesRepository.settingsFlow.first()
            container.workScheduler.schedule(
                interval = current.backgroundInterval,
                wifiOnly = current.wifiOnlyBackground,
                requireCharging = current.useShizuku && enabled
            )
        }
    }

    fun setSourcePriority(order: List<SourceId>) {
        scanSettingsChanged = true
        viewModelScope.launch {
            container.preferencesRepository.setSourcePriority(order)
        }
    }

    fun addCustomFDroidRepo(name: String, url: String) {
        val cleanUrl = url.trim()
        if (!cleanUrl.startsWith("https://")) return
        viewModelScope.launch {
            scanSettingsChanged = true
            container.preferencesRepository.addCustomFDroidRepo(name, cleanUrl)
        }
    }

    fun toggleCustomFDroidRepo(url: String, enabled: Boolean) {
        scanSettingsChanged = true
        viewModelScope.launch {
            container.preferencesRepository.toggleCustomFDroidRepo(url, enabled)
        }
    }

    fun removeCustomFDroidRepo(url: String) {
        scanSettingsChanged = true
        viewModelScope.launch {
            container.preferencesRepository.removeCustomFDroidRepo(url)
        }
    }

    fun clearUpdateHistory() {
        viewModelScope.launch {
            container.preferencesRepository.clearHistory()
        }
    }

    fun updateAllAvailable() {
        if (updateAllJob?.isActive == true) return
        // Updating UpDroid itself kills the process, so it has to be the last one.
        val directUpdates = _scanSnapshot.value.updates
            .filter { !it.downloadUrl.isNullOrBlank() }
            .sortedBy { it.packageName == container.appContext.packageName }
        if (directUpdates.isEmpty()) return
        val canUseShizuku = settings.value.useShizuku && container.apkInstaller.isShizukuReady()
        if (!canUseShizuku && !container.apkInstaller.canRequestPackageInstalls()) {
            _events.tryEmit(UiEvent.RequestInstallPermission)
            return
        }
        updateAllJob = viewModelScope.launch {
            _isUpdatingAll.value = true
            try {
                for (update in directUpdates) {
                    val url = update.downloadUrl ?: continue
                    val pkg = update.packageName
                    if (activeDownloads[pkg]?.isActive == true) continue
                    rememberForHistory(update)
                    // A child job, so that a single app can be cancelled without stopping the rest.
                    val job = launch { runSingleInstall(pkg, url, update.isSplitArchive) }
                    activeDownloads[pkg] = job
                    job.join()
                    // Show the system's confirmation dialogs one after another, not on top of each other.
                    withTimeoutOrNull(CONFIRMATION_TIMEOUT_MS) {
                        installStates.first {
                            it[pkg] != InstallTaskState.Installing && it[pkg] != InstallTaskState.PendingUserAction
                        }
                    }
                }
            } finally {
                _isUpdatingAll.value = false
            }
        }
    }

    fun cancelUpdateAll() {
        updateAllJob?.cancel()
    }

    private fun startInstallFlow(
        packageName: String,
        downloadUrl: String,
        isSplitArchive: Boolean
    ) {
        val canUseShizuku = settings.value.useShizuku && container.apkInstaller.isShizukuReady()
        if (!canUseShizuku && !container.apkInstaller.canRequestPackageInstalls()) {
            _events.tryEmit(UiEvent.RequestInstallPermission)
            return
        }
        activeDownloads[packageName]?.cancel()
        activeDownloads[packageName] = viewModelScope.launch {
            runSingleInstall(packageName, downloadUrl, isSplitArchive)
        }
    }

    fun cancelDownload(packageName: String) {
        activeDownloads.remove(packageName)?.cancel()
        updateInstallState(packageName, InstallTaskState.Idle)
    }

    fun saveUpdateApkToDownloads(update: AppUpdate) {
        val url = update.downloadUrl ?: return
        activeDownloads[update.packageName]?.cancel()
        activeDownloads[update.packageName] = viewModelScope.launch {
            updateInstallState(update.packageName, InstallTaskState.Downloading(0f, 0L, -1L))
            try {
                val file = container.apkDownloader.download(
                    url = url,
                    packageName = update.packageName,
                    isSplitArchive = update.isSplitArchive
                ) { progress, read, total ->
                    updateInstallState(
                        update.packageName,
                        InstallTaskState.Downloading(progress, read, total)
                    )
                }
                val fileName = ApkExporter.buildSafeFileName(
                    appName = update.appName,
                    versionName = update.newVersionName,
                    isSplitArchive = update.isSplitArchive
                )
                val savedPath = try {
                    ApkExporter.saveFileToDownloads(container.appContext, file, fileName)
                } finally {
                    file.delete()
                }
                updateInstallState(update.packageName, InstallTaskState.Idle)
                _events.tryEmit(UiEvent.ShowMessage(text(R.string.msg_apk_saved, savedPath)))
            } catch (e: CancellationException) {
                updateInstallState(update.packageName, InstallTaskState.Idle)
                throw e
            } catch (e: Exception) {
                val msg = e.userMessage(container.appContext)
                updateInstallState(update.packageName, InstallTaskState.Error(msg))
                _events.tryEmit(UiEvent.ShowMessage(msg))
            }
        }
    }

    fun exportInstalledApk(app: InstalledApp) {
        viewModelScope.launch {
            runCatching {
                ApkExporter.exportInstalledAppApk(
                    context = container.appContext,
                    packageName = app.packageName,
                    appName = app.name,
                    versionName = app.versionName
                )
            }.onSuccess { savedPath ->
                _events.tryEmit(UiEvent.ShowMessage(text(R.string.msg_apk_saved, savedPath)))
            }.onFailure { err ->
                showError(err)
            }
        }
    }

    suspend fun getAppSha256Signature(packageName: String): String? = withContext(Dispatchers.IO) {
        container.signatureVerifier.getInstalledSha256(packageName).firstOrNull()
    }

    suspend fun exportBackupJson(): String = container.preferencesRepository.exportBackupJson()

    fun importBackupJson(rawJson: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = container.preferencesRepository.importBackupJson(rawJson)
            if (ok) {
                refreshInstalledApps()
                scanForUpdates(forceRefreshCache = false)
            }
            onResult(ok)
        }
    }

    private suspend fun runSingleInstall(
        packageName: String,
        downloadUrl: String,
        isSplitArchive: Boolean
    ) {
        updateInstallState(packageName, InstallTaskState.Downloading(0f, 0L, -1L))
        try {
            val file = container.apkDownloader.download(
                url = downloadUrl,
                packageName = packageName,
                isSplitArchive = isSplitArchive
            ) { progress, read, total ->
                updateInstallState(
                    packageName,
                    InstallTaskState.Downloading(progress, read, total)
                )
            }
            updateInstallState(packageName, InstallTaskState.Installing)
            val useShizuku = container.preferencesRepository.settingsFlow.first().useShizuku
            container.apkInstaller.installApkFile(file, packageName, useShizuku = useShizuku)
        } catch (e: CancellationException) {
            updateInstallState(packageName, InstallTaskState.Idle)
            throw e
        } catch (_: SignatureMismatchException) {
            val msg = "SIGNATURE_MISMATCH"
            updateInstallState(packageName, InstallTaskState.Error(msg))
            _events.tryEmit(UiEvent.SignatureMismatch(packageName))
        } catch (e: Exception) {
            val message = e.userMessage(container.appContext)
            updateInstallState(packageName, InstallTaskState.Error(message))
            _events.tryEmit(UiEvent.ShowMessage(message))
        }
    }

    private fun updateInstallState(packageName: String, state: InstallTaskState) {
        _installStates.update { it + (packageName to state) }
    }

    // --- Settings & Management Actions ---

    fun setSourceEnabled(sourceId: SourceId, enabled: Boolean) {
        scanSettingsChanged = true
        _searchSources.update { current ->
            if (enabled) current + sourceId else (current - sourceId).ifEmpty { current }
        }
        viewModelScope.launch {
            container.preferencesRepository.setSourceEnabled(sourceId, enabled)
        }
    }

    fun toggleIgnoreApp(packageName: String) {
        if (packageName in settings.value.ignoredPackages) scanSettingsChanged = true
        viewModelScope.launch {
            container.preferencesRepository.toggleIgnoredPackage(packageName)
            _scanSnapshot.update { snap ->
                snap.copy(updates = snap.updates.filterNot { it.packageName == packageName })
            }
        }
    }

    fun ignoreUpdateVersion(update: AppUpdate) {
        viewModelScope.launch {
            container.preferencesRepository.ignoreVersion(update.ignoreVersionKey)
            _scanSnapshot.update { snap ->
                snap.copy(updates = snap.updates.filterNot { it.packageName == update.packageName })
            }
            _events.tryEmit(UiEvent.ShowMessage(text(R.string.msg_version_ignored, update.appName, update.newVersionName)))
        }
    }

    fun clearIgnoredVersions() {
        scanSettingsChanged = true
        viewModelScope.launch {
            container.preferencesRepository.clearIgnoredVersions()
            _events.tryEmit(UiEvent.ShowMessage(text(R.string.msg_ignored_cleared)))
        }
    }

    fun addTrackedRepo(packageName: String, sourceId: SourceId, repoPath: String) {
        val cleanPkg = packageName.trim()
        val cleanRepo = repoPath.trim()
            .removePrefix("https://github.com/")
            .removePrefix("https://gitlab.com/")
            .trim('/')
        if (cleanPkg.isBlank() || cleanRepo.isBlank()) return
        scanSettingsChanged = true
        viewModelScope.launch {
            container.preferencesRepository.addTrackedRepo(
                TrackedRepo(packageName = cleanPkg, sourceId = sourceId, repoPath = cleanRepo)
            )
            _events.tryEmit(UiEvent.ShowMessage(text(R.string.msg_repo_added, cleanRepo)))
        }
    }

    fun removeTrackedRepo(repo: TrackedRepo) {
        scanSettingsChanged = true
        viewModelScope.launch {
            container.preferencesRepository.removeTrackedRepo(repo)
        }
    }

    fun setGithubToken(token: String) {
        scanSettingsChanged = true
        viewModelScope.launch {
            container.preferencesRepository.setGithubToken(token)
            _events.tryEmit(UiEvent.ShowMessage(text(R.string.msg_token_saved)))
        }
    }

    fun setShowSystemApps(show: Boolean) {
        scanSettingsChanged = true
        viewModelScope.launch {
            container.preferencesRepository.setShowSystemApps(show)
            refreshInstalledApps()
        }
    }

    fun setIncludePreReleases(include: Boolean) {
        viewModelScope.launch {
            scanSettingsChanged = true
            container.preferencesRepository.setIncludePreReleases(include)
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            container.preferencesRepository.setThemeMode(mode)
        }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch {
            container.preferencesRepository.setDynamicColor(enabled)
        }
    }

    fun setBackgroundInterval(interval: BackgroundInterval) {
        viewModelScope.launch {
            container.preferencesRepository.setBackgroundInterval(interval)
            val current = container.preferencesRepository.settingsFlow.first()
            container.workScheduler.schedule(
                interval = interval,
                wifiOnly = current.wifiOnlyBackground,
                requireCharging = current.useShizuku && current.autoUpdateWithShizuku
            )
        }
    }

    fun setWifiOnlyBackground(wifiOnly: Boolean) {
        viewModelScope.launch {
            container.preferencesRepository.setWifiOnlyBackground(wifiOnly)
            val current = container.preferencesRepository.settingsFlow.first()
            container.workScheduler.schedule(
                interval = current.backgroundInterval,
                wifiOnly = wifiOnly,
                requireCharging = current.useShizuku && current.autoUpdateWithShizuku
            )
        }
    }

    fun clearAllCaches() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                container.clearAllCaches()
            }
            refreshCacheSize()
            _events.tryEmit(UiEvent.ShowMessage(text(R.string.msg_cache_cleared)))
        }
    }

    private companion object {
        const val CONFIRMATION_TIMEOUT_MS = 5L * 60L * 1000L
    }

    sealed interface UiEvent {
        data class ShowMessage(val message: String) : UiEvent
        data class OpenUrl(val url: String) : UiEvent
        data class SignatureMismatch(val packageName: String) : UiEvent
        data object RequestInstallPermission : UiEvent
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return UpDroidViewModel(container) as T
        }
    }
}
