package com.rwstore.app.installer

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.rwstore.app.data.VersionComparator
import com.rwstore.app.data.model.AppInstallState
import com.rwstore.app.data.model.InstalledAppInfo
import com.rwstore.app.data.model.InstalledRecord
import com.rwstore.app.data.model.StoreApp
import java.io.File

/**
 * Queries Android's PackageManager to inspect installed packages, parse downloaded APK metadata,
 * match GitHub repositories to installed apps, and determine whether an update is available.
 */
class PackageTracker(private val context: Context) {

    private val pm: PackageManager = context.packageManager

    fun getInstalledPackagesMap(): Map<String, InstalledAppInfo> {
        val packages = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledPackages(0)
        }
        return packages.associate { info ->
            info.packageName to info.toInstalledAppInfo()
        }
    }

    fun getInstalledAppInfo(packageName: String): InstalledAppInfo? {
        return try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
            info.toInstalledAppInfo()
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
    }

    fun parseApkArchive(apkFile: File): InstalledAppInfo? {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.PackageInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(apkFile.absolutePath, 0)
        } ?: return null

        val appLabel = info.applicationInfo?.let { appInfo ->
            appInfo.sourceDir = apkFile.absolutePath
            appInfo.publicSourceDir = apkFile.absolutePath
            pm.getApplicationLabel(appInfo).toString()
        } ?: info.packageName

        return InstalledAppInfo(
            packageName = info.packageName,
            appName = appLabel,
            versionName = info.versionName.orEmpty(),
            versionCode = info.longVersionCodeCompat()
        )
    }

    /**
     * Resolves whether [storeApp] is installed on this device and whether an update is available.
     */
    fun resolveInstallState(
        storeApp: StoreApp,
        trackedRecord: InstalledRecord?,
        installedPackages: Map<String, InstalledAppInfo>
    ): Pair<InstalledAppInfo?, AppInstallState> {
        // 1. Exact match from previous install via rwStore
        val trackedInstalled = trackedRecord?.let { installedPackages[it.packageName] }

        // 2. Fallback heuristic for apps installed before rwStore tracked them
        val matchedInstalled = trackedInstalled ?: findHeuristicMatch(storeApp, installedPackages)

        if (matchedInstalled == null) {
            return null to AppInstallState.NOT_INSTALLED
        }

        val isUpdateAvailable = when {
            trackedRecord != null && trackedInstalled != null -> {
                val installedMatchesTrackedApk =
                    matchedInstalled.versionCode == trackedRecord.installedVersionCode &&
                        matchedInstalled.versionName == trackedRecord.installedVersionName

                val tagIsNewer = VersionComparator.isNewer(storeApp.latestTag, trackedRecord.installedTag)
                val sameTagReuploaded = storeApp.latestTag == trackedRecord.installedTag &&
                    storeApp.apkAssets.none { it.id == trackedRecord.installedAssetId }

                val externallyUpToDate = matchedInstalled.versionName.isNotBlank() &&
                    !VersionComparator.isNewer(storeApp.latestTag, matchedInstalled.versionName)

                when {
                    externallyUpToDate -> false
                    installedMatchesTrackedApk -> tagIsNewer || sameTagReuploaded
                    else -> {
                        val versionIsNewer = matchedInstalled.versionName.isNotBlank() &&
                            VersionComparator.isNewer(storeApp.latestTag, matchedInstalled.versionName)
                        val codeBehindTracked = matchedInstalled.versionCode < trackedRecord.installedVersionCode
                        tagIsNewer || versionIsNewer || codeBehindTracked
                    }
                }
            }
            else -> {
                matchedInstalled.versionName.isNotBlank() &&
                    VersionComparator.isNewer(storeApp.latestTag, matchedInstalled.versionName)
            }
        }

        val state = if (isUpdateAvailable) {
            AppInstallState.UPDATE_AVAILABLE
        } else {
            AppInstallState.INSTALLED
        }
        return matchedInstalled to state
    }

    private fun findHeuristicMatch(
        storeApp: StoreApp,
        installedPackages: Map<String, InstalledAppInfo>
    ): InstalledAppInfo? {
        val repoSlug = normalizeToken(storeApp.name)
        if (repoSlug.length < 3) return null

        // Special-case rwStore self-matching
        if (repoSlug == "rwstore") {
            installedPackages[context.packageName]?.let { return it }
        }

        // Match by exact normalized app label or package name segment
        return installedPackages.values.firstOrNull { pkg ->
            val normLabel = normalizeToken(pkg.appName)
            if (normLabel == repoSlug) return@firstOrNull true

            val segments = pkg.packageName.split('.').map { normalizeToken(it) }
            segments.any { it == repoSlug }
        }
    }

    fun launchApp(packageName: String): Boolean {
        val intent = pm.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return true
    }

    fun uninstallApp(packageName: String) {
        val intent = Intent(Intent.ACTION_DELETE).apply {
            data = Uri.parse("package:$packageName")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    private fun normalizeToken(raw: String): String {
        return raw.lowercase().replace(Regex("[^a-z0-9]"), "")
    }

    private fun PackageInfo.toInstalledAppInfo(): InstalledAppInfo {
        val label = applicationInfo?.let { pm.getApplicationLabel(it).toString() } ?: packageName
        return InstalledAppInfo(
            packageName = packageName,
            appName = label,
            versionName = versionName.orEmpty(),
            versionCode = longVersionCodeCompat()
        )
    }

    private fun PackageInfo.longVersionCodeCompat(): Long {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            longVersionCode
        } else {
            @Suppress("DEPRECATION")
            versionCode.toLong()
        }
    }
}
