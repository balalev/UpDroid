package com.balalev.updroid.ui

import android.content.pm.PackageInstaller
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.balalev.updroid.AppContainer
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
import com.balalev.updroid.installer.InstallEventBus
import com.balalev.updroid.installer.ShizukuStatus
import com.balalev.updroid.installer.SignatureMismatchException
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

class UpDroidViewModel(
    private val container: AppContainer
) : ViewModel() {

    val settings: StateFlow<UserSettings> = container.preferencesRepository.settingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = UserSettings()
        )

    private val _scanSnapshot = MutableStateFlow(ScanSnapshot(isScanning = true))
    val scanSnapshot: StateFlow<ScanSnapshot> = _scanSnapshot.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledApp>>(emptyList())
    val installedApps: StateFlow<List<InstalledApp>> = _installedApps.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _searchSources = MutableStateFlow(SourceId.entries.toSet())
    val searchSources: StateFlow<Set<SourceId>> = _searchSources.asStateFlow()

    private val _searchSnapshot = MutableStateFlow(SearchSnapshot())
    val searchSnapshot: StateFlow<SearchSnapshot> = _searchSnapshot.asStateFlow()

    private val _installStates = MutableStateFlow<Map<String, InstallTaskState>>(emptyMap())
    val installStates: StateFlow<Map<String, InstallTaskState>> = _installStates.asStateFlow()

    private val _shizukuStatus = MutableStateFlow(ShizukuStatus.NOT_INSTALLED)
    val shizukuStatus: StateFlow<ShizukuStatus> = _shizukuStatus.asStateFlow()

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    private var scanJob: Job? = null
    private var searchJob: Job? = null
    private val activeDownloads = mutableMapOf<String, Job>()

    init {
        observeInstallEvents()
        refreshShizukuStatus()
        refreshInstalledApps()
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
                        _scanSnapshot.update { snap ->
                            snap.copy(updates = snap.updates.filterNot { it.packageName == pkg })
                        }
                        refreshInstalledApps()
                        _events.tryEmit(UiEvent.ShowMessage("Sikeres telepítés: $pkg"))
                    }
                    PackageInstaller.STATUS_FAILURE_ABORTED -> {
                        updateInstallState(pkg, InstallTaskState.Idle)
                    }
                    else -> {
                        val msg = event.message ?: "Sikertelen telepítés (kód: ${event.status})"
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

    fun scanForUpdates(forceRefreshCache: Boolean = false) {
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            val currentSettings = container.preferencesRepository.settingsFlow.first()
            container.updateEngine.scanForUpdates(
                settings = currentSettings,
                forceRefreshCache = forceRefreshCache
            ).collect { snapshot ->
                _scanSnapshot.value = snapshot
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
        triggerSearch(debounced = false)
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
        startInstallFlow(
            packageName = update.packageName,
            downloadUrl = url,
            isSplitArchive = update.isSplitArchive
        )
    }

    fun downloadAndInstall(result: SearchResult) {
        val url = result.downloadUrl
        if (url.isNullOrBlank()) {
            result.externalPageUrl?.let { _events.tryEmit(UiEvent.OpenUrl(it)) }
            return
        }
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
            refreshShizukuStatus()
        }
    }

    fun updateAllAvailable() {
        val directUpdates = _scanSnapshot.value.updates.filter { !it.downloadUrl.isNullOrBlank() }
        if (directUpdates.isEmpty()) return
        val canUseShizuku = settings.value.useShizuku && container.apkInstaller.isShizukuReady()
        if (!canUseShizuku && !container.apkInstaller.canRequestPackageInstalls()) {
            _events.tryEmit(UiEvent.RequestInstallPermission)
            return
        }
        viewModelScope.launch {
            for (update in directUpdates) {
                val url = update.downloadUrl ?: continue
                runSingleInstall(update.packageName, url, update.isSplitArchive)
            }
        }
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
            val message = e.localizedMessage ?: "Download or install error"
            updateInstallState(packageName, InstallTaskState.Error(message))
            _events.tryEmit(UiEvent.ShowMessage(message))
        }
    }

    private fun updateInstallState(packageName: String, state: InstallTaskState) {
        _installStates.update { it + (packageName to state) }
    }

    // --- Settings & Management Actions ---

    fun setSourceEnabled(sourceId: SourceId, enabled: Boolean) {
        viewModelScope.launch {
            container.preferencesRepository.setSourceEnabled(sourceId, enabled)
        }
    }

    fun toggleIgnoreApp(packageName: String) {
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
            _events.tryEmit(UiEvent.ShowMessage("${update.appName} ${update.newVersionName} mellőzve"))
        }
    }

    fun clearIgnoredVersions() {
        viewModelScope.launch {
            container.preferencesRepository.clearIgnoredVersions()
            _events.tryEmit(UiEvent.ShowMessage("Mellőzött verziók törölve"))
        }
    }

    fun addTrackedRepo(packageName: String, sourceId: SourceId, repoPath: String) {
        val cleanPkg = packageName.trim()
        val cleanRepo = repoPath.trim()
            .removePrefix("https://github.com/")
            .removePrefix("https://gitlab.com/")
            .trim('/')
        if (cleanPkg.isBlank() || cleanRepo.isBlank()) return
        viewModelScope.launch {
            container.preferencesRepository.addTrackedRepo(
                TrackedRepo(packageName = cleanPkg, sourceId = sourceId, repoPath = cleanRepo)
            )
            _events.tryEmit(UiEvent.ShowMessage("Tároló hozzáadva: $cleanRepo"))
        }
    }

    fun removeTrackedRepo(repo: TrackedRepo) {
        viewModelScope.launch {
            container.preferencesRepository.removeTrackedRepo(repo)
        }
    }

    fun setGithubToken(token: String) {
        viewModelScope.launch {
            container.preferencesRepository.setGithubToken(token)
            _events.tryEmit(UiEvent.ShowMessage("GitHub token mentve"))
        }
    }

    fun setShowSystemApps(show: Boolean) {
        viewModelScope.launch {
            container.preferencesRepository.setShowSystemApps(show)
            refreshInstalledApps()
        }
    }

    fun setIncludePreReleases(include: Boolean) {
        viewModelScope.launch {
            container.preferencesRepository.setIncludePreReleases(include)
            scanForUpdates(forceRefreshCache = false)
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
            val wifiOnly = container.preferencesRepository.settingsFlow.first().wifiOnlyBackground
            container.workScheduler.schedule(interval, wifiOnly)
        }
    }

    fun setWifiOnlyBackground(wifiOnly: Boolean) {
        viewModelScope.launch {
            container.preferencesRepository.setWifiOnlyBackground(wifiOnly)
            val interval = container.preferencesRepository.settingsFlow.first().backgroundInterval
            container.workScheduler.schedule(interval, wifiOnly)
        }
    }

    fun clearAllCaches() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                container.updateEngine.clearAllCaches()
            }
            _events.tryEmit(UiEvent.ShowMessage("Cache cleared"))
        }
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
