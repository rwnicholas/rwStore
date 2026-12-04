package com.rwstore.app.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class GitHubUser(
    val login: String,
    @SerialName("avatar_url") val avatarUrl: String = ""
)

@Serializable
data class GitHubOwner(
    val login: String,
    @SerialName("avatar_url") val avatarUrl: String = ""
)

@Serializable
data class GitHubRepo(
    val id: Long,
    val name: String,
    @SerialName("full_name") val fullName: String,
    val description: String? = null,
    @SerialName("html_url") val htmlUrl: String = "",
    val owner: GitHubOwner,
    @SerialName("private") val isPrivate: Boolean = false,
    val archived: Boolean = false,
    val fork: Boolean = false,
    @SerialName("stargazers_count") val stargazersCount: Int = 0,
    @SerialName("updated_at") val updatedAt: String = ""
)

@Serializable
data class GitHubRelease(
    val id: Long,
    @SerialName("tag_name") val tagName: String,
    val name: String? = null,
    val body: String? = null,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    @SerialName("published_at") val publishedAt: String? = null,
    @SerialName("html_url") val htmlUrl: String = "",
    val assets: List<GitHubAsset> = emptyList()
)

@Serializable
data class GitHubAsset(
    val id: Long,
    val name: String,
    val size: Long = 0L,
    val url: String = "",
    @SerialName("browser_download_url") val browserDownloadUrl: String = "",
    @SerialName("content_type") val contentType: String = "",
    @SerialName("updated_at") val updatedAt: String = ""
)

@Serializable
data class StoreApp(
    val repoFullName: String,
    val name: String,
    val description: String,
    val htmlUrl: String,
    val releaseUrl: String,
    val ownerAvatarUrl: String,
    val isPrivate: Boolean,
    val stars: Int,
    val latestTag: String,
    val releaseName: String,
    val releaseNotes: String,
    val publishedAt: String,
    val isPrerelease: Boolean,
    val apkAssets: List<GitHubAsset>,
    val recommendedAssetId: Long
) {
    val recommendedAsset: GitHubAsset
        get() = apkAssets.firstOrNull { it.id == recommendedAssetId } ?: apkAssets.first()
}

@Serializable
data class InstalledRecord(
    val repoFullName: String,
    val packageName: String,
    val installedTag: String,
    val installedAssetId: Long,
    val installedVersionName: String,
    val installedVersionCode: Long,
    val installedAtEpochMs: Long
)

data class InstalledAppInfo(
    val packageName: String,
    val appName: String,
    val versionName: String,
    val versionCode: Long
)

enum class AppInstallState {
    NOT_INSTALLED,
    INSTALLED,
    UPDATE_AVAILABLE
}

sealed class DownloadState {
    data object Idle : DownloadState()
    data class Downloading(val bytesRead: Long, val totalBytes: Long) : DownloadState() {
        val progress: Float
            get() = if (totalBytes > 0L) (bytesRead.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
    }
    data object Installing : DownloadState()
    data class Error(val message: String) : DownloadState()
}

data class StoreAppUiModel(
    val app: StoreApp,
    val installedInfo: InstalledAppInfo?,
    val trackedRecord: InstalledRecord?,
    val installState: AppInstallState,
    val downloadState: DownloadState = DownloadState.Idle
) {
    val installedVersionDisplay: String?
        get() = trackedRecord?.installedTag?.takeIf { it.isNotBlank() }
            ?: installedInfo?.versionName?.takeIf { it.isNotBlank() }
}

data class RateLimitInfo(
    val limit: Int,
    val remaining: Int,
    val resetEpochSec: Long
)

data class StoreSettings(
    val githubUsername: String = "",
    val githubToken: String = "",
    val includePrereleases: Boolean = false,
    val includeForks: Boolean = false,
    val lastRefreshEpochMs: Long = 0L
)
