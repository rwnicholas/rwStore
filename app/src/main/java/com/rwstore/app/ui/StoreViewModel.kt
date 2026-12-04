package com.rwstore.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.rwstore.app.RwStoreApplication
import com.rwstore.app.data.model.AppInstallState
import com.rwstore.app.data.model.DownloadState
import com.rwstore.app.data.model.GitHubAsset
import com.rwstore.app.data.model.InstalledRecord
import com.rwstore.app.data.model.RateLimitInfo
import com.rwstore.app.data.model.StoreApp
import com.rwstore.app.data.model.StoreAppUiModel
import com.rwstore.app.data.model.StoreSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class StoreFilter {
    ALL,
    INSTALLED,
    NOT_INSTALLED
}

data class PendingInstall(
    val app: StoreApp,
    val asset: GitHubAsset
)

data class StoreUiState(
    val settings: StoreSettings = StoreSettings(),
    val apps: List<StoreAppUiModel> = emptyList(),
    val isRefreshing: Boolean = false,
    val searchQuery: String = "",
    val selectedFilter: StoreFilter = StoreFilter.ALL,
    val errorMessage: String? = null,
    val snackbarMessage: String? = null,
    val rateLimit: RateLimitInfo? = null,
    val scannedRepoCount: Int = 0,
    val cacheSizeBytes: Long = 0L,
    val showInstallPermissionDialog: Boolean = false,
    val selectedRepoFullName: String? = null
) {
    val updatesAvailable: List<StoreAppUiModel>
        get() = apps.filter { it.installState == AppInstallState.UPDATE_AVAILABLE }

    val filteredApps: List<StoreAppUiModel>
        get() = apps.filter { item ->
            val matchesFilter = when (selectedFilter) {
                StoreFilter.ALL -> true
                StoreFilter.INSTALLED -> item.installState != AppInstallState.NOT_INSTALLED
                StoreFilter.NOT_INSTALLED -> item.installState == AppInstallState.NOT_INSTALLED
            }
            val q = searchQuery.trim()
            val matchesQuery = q.isEmpty() ||
                item.app.name.contains(q, ignoreCase = true) ||
                item.app.description.contains(q, ignoreCase = true) ||
                item.app.repoFullName.contains(q, ignoreCase = true)
            matchesFilter && matchesQuery
        }

    val selectedApp: StoreAppUiModel?
        get() = selectedRepoFullName?.let { fullName ->
            apps.firstOrNull { it.app.repoFullName == fullName }
        }
}

class StoreViewModel(application: Application) : AndroidViewModel(application) {

    private val appInstance = application as RwStoreApplication
    private val localStore = appInstance.localStore
    private val apiClient = appInstance.apiClient
    private val packageTracker = appInstance.packageTracker
    private val apkDownloader = appInstance.apkDownloader
    private val apkInstaller = appInstance.apkInstaller

    private val _uiState = MutableStateFlow(StoreUiState())
    val uiState: StateFlow<StoreUiState> = _uiState.asStateFlow()

    private var rawApps: List<StoreApp> = emptyList()
    private val downloadStates = mutableMapOf<String, DownloadState>()
    private val activeDownloadJobs = mutableMapOf<String, Job>()
    private var pendingInstallAfterPermission: PendingInstall? = null

    init {
        val savedSettings = localStore.loadSettings()
        rawApps = localStore.loadCachedApps()
        _uiState.update {
            it.copy(
                settings = savedSettings,
                cacheSizeBytes = apkDownloader.getCacheSizeBytes()
            )
        }
        rebuildUiModels()

        // Check for updates automatically when opening the app if a username is configured
        if (savedSettings.githubUsername.isNotBlank()) {
            refreshCatalog()
        }
    }

    fun refreshCatalog() {
        val settings = _uiState.value.settings
        if (settings.githubUsername.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Set your GitHub username in Settings first.") }
            return
        }
        if (_uiState.value.isRefreshing) return

        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true, errorMessage = null) }
            try {
                val result = apiClient.fetchApkRepos(
                    username = settings.githubUsername,
                    token = settings.githubToken,
                    includePrereleases = settings.includePrereleases,
                    includeForks = settings.includeForks
                )
                rawApps = result.apps
                val now = System.currentTimeMillis()
                localStore.saveCachedApps(rawApps)
                localStore.updateLastRefresh(now)

                _uiState.update {
                    it.copy(
                        isRefreshing = false,
                        scannedRepoCount = result.scannedRepoCount,
                        rateLimit = result.rateLimit,
                        settings = it.settings.copy(lastRefreshEpochMs = now)
                    )
                }
                rebuildUiModels()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isRefreshing = false,
                        errorMessage = e.message ?: "Failed to fetch GitHub repositories.",
                        rateLimit = apiClient.lastRateLimit
                    )
                }
            }
        }
    }

    fun refreshInstalledState(removedPackageName: String? = null) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                if (removedPackageName != null) {
                    localStore.removeInstalledRecordByPackage(removedPackageName)
                }
            }
            // Clear any "Installing" badges once we return from the system installer
            val keysToReset = downloadStates.filterValues { it is DownloadState.Installing }.keys.toList()
            keysToReset.forEach { downloadStates.remove(it) }

            rebuildUiModels()
            _uiState.update { it.copy(cacheSizeBytes = apkDownloader.getCacheSizeBytes()) }

            // If user just granted "Install unknown apps", resume the pending install
            val pending = pendingInstallAfterPermission
            if (pending != null && apkInstaller.canRequestPackageInstalls()) {
                pendingInstallAfterPermission = null
                _uiState.update { it.copy(showInstallPermissionDialog = false) }
                downloadAndInstall(pending.app, pending.asset)
            }
        }
    }

    private fun rebuildUiModels() {
        viewModelScope.launch {
            val models = withContext(Dispatchers.IO) {
                val installedMap = packageTracker.getInstalledPackagesMap()
                val trackedMap = localStore.loadInstalledRecords()
                rawApps.map { storeApp ->
                    val record = trackedMap[storeApp.repoFullName]
                    val (installedInfo, state) = packageTracker.resolveInstallState(
                        storeApp = storeApp,
                        trackedRecord = record,
                        installedPackages = installedMap
                    )
                    StoreAppUiModel(
                        app = storeApp,
                        installedInfo = installedInfo,
                        trackedRecord = record,
                        installState = state,
                        downloadState = downloadStates[storeApp.repoFullName] ?: DownloadState.Idle
                    )
                }
            }
            _uiState.update { it.copy(apps = models) }
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun updateFilter(filter: StoreFilter) {
        _uiState.update { it.copy(selectedFilter = filter) }
    }

    fun openAppDetails(repoFullName: String) {
        _uiState.update { it.copy(selectedRepoFullName = repoFullName) }
    }

    fun closeAppDetails() {
        _uiState.update { it.copy(selectedRepoFullName = null) }
    }

    fun saveSettings(
        username: String,
        token: String,
        includePrereleases: Boolean,
        includeForks: Boolean
    ) {
        val current = _uiState.value.settings
        val updated = current.copy(
            githubUsername = username.trim(),
            githubToken = token.trim(),
            includePrereleases = includePrereleases,
            includeForks = includeForks
        )
        localStore.saveSettings(updated)
        _uiState.update {
            it.copy(
                settings = updated,
                snackbarMessage = "Settings saved"
            )
        }
        if (updated.githubUsername.isNotBlank()) {
            refreshCatalog()
        }
    }

    fun downloadAndInstall(app: StoreApp, asset: GitHubAsset = app.recommendedAsset) {
        if (!apkInstaller.canRequestPackageInstalls()) {
            pendingInstallAfterPermission = PendingInstall(app, asset)
            _uiState.update { it.copy(showInstallPermissionDialog = true) }
            return
        }

        val key = app.repoFullName
        activeDownloadJobs[key]?.cancel()

        val job = viewModelScope.launch {
            setDownloadState(key, DownloadState.Downloading(0L, asset.size))
            try {
                val apkFile = apkDownloader.downloadApk(
                    repoName = app.name,
                    tag = app.latestTag,
                    asset = asset,
                    token = _uiState.value.settings.githubToken
                ) { bytesRead, totalBytes ->
                    setDownloadState(key, DownloadState.Downloading(bytesRead, totalBytes))
                }

                setDownloadState(key, DownloadState.Installing)

                // Parse APK metadata so rwStore tracks the exact packageName and version
                val archiveInfo = withContext(Dispatchers.IO) {
                    packageTracker.parseApkArchive(apkFile)
                }
                if (archiveInfo != null) {
                    val record = InstalledRecord(
                        repoFullName = app.repoFullName,
                        packageName = archiveInfo.packageName,
                        installedTag = app.latestTag,
                        installedAssetId = asset.id,
                        installedVersionName = archiveInfo.versionName,
                        installedVersionCode = archiveInfo.versionCode,
                        installedAtEpochMs = System.currentTimeMillis()
                    )
                    withContext(Dispatchers.IO) {
                        localStore.upsertInstalledRecord(record)
                    }
                }

                _uiState.update { it.copy(cacheSizeBytes = apkDownloader.getCacheSizeBytes()) }
                apkInstaller.installApk(apkFile)
            } catch (e: CancellationException) {
                setDownloadState(key, DownloadState.Idle)
                throw e
            } catch (e: Exception) {
                val msg = e.message ?: "Download failed"
                setDownloadState(key, DownloadState.Error(msg))
                _uiState.update { it.copy(snackbarMessage = "Failed to download ${app.name}: $msg") }
            } finally {
                activeDownloadJobs.remove(key)
            }
        }
        activeDownloadJobs[key] = job
    }

    fun cancelDownload(repoFullName: String) {
        activeDownloadJobs.remove(repoFullName)?.cancel()
        setDownloadState(repoFullName, DownloadState.Idle)
    }

    private fun setDownloadState(repoFullName: String, state: DownloadState) {
        if (state is DownloadState.Idle) {
            downloadStates.remove(repoFullName)
        } else {
            downloadStates[repoFullName] = state
        }
        _uiState.update { current ->
            current.copy(
                apps = current.apps.map { item ->
                    if (item.app.repoFullName == repoFullName) {
                        item.copy(downloadState = state)
                    } else {
                        item
                    }
                }
            )
        }
    }

    fun openInstallPermissionSettings() {
        _uiState.update { it.copy(showInstallPermissionDialog = false) }
        apkInstaller.openUnknownAppSourcesSettings()
    }

    fun dismissInstallPermissionDialog() {
        pendingInstallAfterPermission = null
        _uiState.update { it.copy(showInstallPermissionDialog = false) }
    }

    fun launchApp(packageName: String) {
        val launched = packageTracker.launchApp(packageName)
        if (!launched) {
            _uiState.update { it.copy(snackbarMessage = "This app has no launcher activity.") }
        }
    }

    fun uninstallApp(packageName: String) {
        packageTracker.uninstallApp(packageName)
    }

    fun clearApkCache() {
        viewModelScope.launch {
            val freed = withContext(Dispatchers.IO) { apkDownloader.clearCache() }
            _uiState.update {
                it.copy(
                    cacheSizeBytes = 0L,
                    snackbarMessage = "Cleared ${FormatUtils.formatBytes(freed)} of cached APKs"
                )
            }
        }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }
}
