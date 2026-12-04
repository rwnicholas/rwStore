package com.rwstore.app.data

import android.content.Context
import com.rwstore.app.data.model.InstalledRecord
import com.rwstore.app.data.model.StoreApp
import com.rwstore.app.data.model.StoreSettings
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Lightweight local persistence for user settings, cached GitHub APK catalog,
 * and repo-to-package installation records.
 */
class LocalStore(context: Context) {

    private val prefs = context.getSharedPreferences("rwstore_prefs", Context.MODE_PRIVATE)
    private val filesDir = context.filesDir
    private val catalogFile = File(filesDir, "catalog_cache.json")
    private val installedFile = File(filesDir, "installed_records.json")

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = false
    }

    fun loadSettings(): StoreSettings {
        return StoreSettings(
            githubUsername = prefs.getString(KEY_USERNAME, "").orEmpty(),
            githubToken = prefs.getString(KEY_TOKEN, "").orEmpty(),
            includePrereleases = prefs.getBoolean(KEY_INCLUDE_PRERELEASES, false),
            includeForks = prefs.getBoolean(KEY_INCLUDE_FORKS, false),
            lastRefreshEpochMs = prefs.getLong(KEY_LAST_REFRESH, 0L)
        )
    }

    fun saveSettings(settings: StoreSettings) {
        prefs.edit()
            .putString(KEY_USERNAME, settings.githubUsername.trim())
            .putString(KEY_TOKEN, settings.githubToken.trim())
            .putBoolean(KEY_INCLUDE_PRERELEASES, settings.includePrereleases)
            .putBoolean(KEY_INCLUDE_FORKS, settings.includeForks)
            .putLong(KEY_LAST_REFRESH, settings.lastRefreshEpochMs)
            .apply()
    }

    fun updateLastRefresh(epochMs: Long) {
        prefs.edit().putLong(KEY_LAST_REFRESH, epochMs).apply()
    }

    fun loadCachedApps(): List<StoreApp> {
        if (!catalogFile.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<List<StoreApp>>(catalogFile.readText())
        }.getOrDefault(emptyList())
    }

    fun saveCachedApps(apps: List<StoreApp>) {
        atomicWrite(catalogFile, json.encodeToString(apps))
    }

    fun loadInstalledRecords(): Map<String, InstalledRecord> {
        if (!installedFile.exists()) return emptyMap()
        return runCatching {
            val list = json.decodeFromString<List<InstalledRecord>>(installedFile.readText())
            list.associateBy { it.repoFullName }
        }.getOrDefault(emptyMap())
    }

    fun upsertInstalledRecord(record: InstalledRecord) {
        val current = loadInstalledRecords().toMutableMap()
        current[record.repoFullName] = record
        atomicWrite(installedFile, json.encodeToString(current.values.toList()))
    }

    fun removeInstalledRecordByPackage(packageName: String) {
        val current = loadInstalledRecords()
        val filtered = current.values.filterNot { it.packageName == packageName }
        if (filtered.size != current.size) {
            atomicWrite(installedFile, json.encodeToString(filtered))
        }
    }

    private fun atomicWrite(target: File, content: String) {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(content)
        if (!tmp.renameTo(target)) {
            target.writeText(content)
            tmp.delete()
        }
    }

    companion object {
        private const val KEY_USERNAME = "github_username"
        private const val KEY_TOKEN = "github_token"
        private const val KEY_INCLUDE_PRERELEASES = "include_prereleases"
        private const val KEY_INCLUDE_FORKS = "include_forks"
        private const val KEY_LAST_REFRESH = "last_refresh_epoch_ms"
    }
}
