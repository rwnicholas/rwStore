package com.rwstore.app.data

import com.rwstore.app.data.model.GitHubRelease
import com.rwstore.app.data.model.GitHubRepo
import com.rwstore.app.data.model.GitHubUser
import com.rwstore.app.data.model.RateLimitInfo
import com.rwstore.app.data.model.StoreApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

class GitHubApiException(
    val statusCode: Int,
    override val message: String
) : IOException(message)

data class FetchAppsResult(
    val apps: List<StoreApp>,
    val scannedRepoCount: Int,
    val rateLimit: RateLimitInfo?
)

class GitHubApiClient(
    private val httpClient: OkHttpClient = defaultOkHttpClient()
) {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    @Volatile
    var lastRateLimit: RateLimitInfo? = null
        private set

    /**
     * Discovers all repositories for [username] that have a published GitHub Release
     * containing at least one `.apk` asset.
     */
    suspend fun fetchApkRepos(
        username: String,
        token: String,
        includePrereleases: Boolean,
        includeForks: Boolean
    ): FetchAppsResult = withContext(Dispatchers.IO) {
        val trimmedUser = username.trim()
        val trimmedToken = token.trim()
        require(trimmedUser.isNotEmpty()) { "GitHub username is required." }

        val repos = fetchUserRepos(trimmedUser, trimmedToken)
            .filter { repo -> !repo.archived && (includeForks || !repo.fork) }

        val semaphore = Semaphore(permits = 6)
        val apps = coroutineScope {
            repos.map { repo ->
                async {
                    semaphore.withPermit {
                        fetchLatestApkRelease(repo, trimmedToken, includePrereleases)
                    }
                }
            }.awaitAll().filterNotNull()
        }.sortedByDescending { it.publishedAt }

        FetchAppsResult(
            apps = apps,
            scannedRepoCount = repos.size,
            rateLimit = lastRateLimit
        )
    }

    private fun fetchUserRepos(username: String, token: String): List<GitHubRepo> {
        val useAuthenticatedEndpoint = if (token.isNotEmpty()) {
            val authUser = fetchAuthenticatedUser(token)
            authUser != null && authUser.login.equals(username, ignoreCase = true)
        } else {
            false
        }

        val allRepos = mutableListOf<GitHubRepo>()
        for (page in 1..3) {
            val url = if (useAuthenticatedEndpoint) {
                "https://api.github.com/user/repos?per_page=100&sort=updated&affiliation=owner&page=$page"
            } else {
                "https://api.github.com/users/$username/repos?per_page=100&sort=updated&type=owner&page=$page"
            }

            val body = executeGet(url, token)
            val pageRepos = json.decodeFromString<List<GitHubRepo>>(body)
            allRepos.addAll(pageRepos)
            if (pageRepos.size < 100) break
        }
        return allRepos
    }

    private fun fetchAuthenticatedUser(token: String): GitHubUser? {
        return try {
            val body = executeGet("https://api.github.com/user", token)
            json.decodeFromString<GitHubUser>(body)
        } catch (e: GitHubApiException) {
            if (e.statusCode == 401) throw e
            null
        }
    }

    private fun fetchLatestApkRelease(
        repo: GitHubRepo,
        token: String,
        includePrereleases: Boolean
    ): StoreApp? {
        val release: GitHubRelease = if (includePrereleases) {
            val url = "https://api.github.com/repos/${repo.fullName}/releases?per_page=5"
            val body = try {
                executeGet(url, token)
            } catch (e: GitHubApiException) {
                if (e.statusCode == 404) return null
                throw e
            }
            val releases = json.decodeFromString<List<GitHubRelease>>(body)
            releases.firstOrNull { !it.draft } ?: return null
        } else {
            val url = "https://api.github.com/repos/${repo.fullName}/releases/latest"
            val body = try {
                executeGet(url, token)
            } catch (e: GitHubApiException) {
                if (e.statusCode == 404) return null
                throw e
            }
            json.decodeFromString<GitHubRelease>(body)
        }

        val apkAssets = release.assets.filter { asset ->
            asset.name.endsWith(".apk", ignoreCase = true)
        }
        if (apkAssets.isEmpty()) return null

        val recommended = AbiSelector.selectBestApk(apkAssets)
        return StoreApp(
            repoFullName = repo.fullName,
            name = repo.name,
            description = repo.description?.trim().orEmpty(),
            htmlUrl = repo.htmlUrl,
            releaseUrl = release.htmlUrl,
            ownerAvatarUrl = repo.owner.avatarUrl,
            isPrivate = repo.isPrivate,
            stars = repo.stargazersCount,
            latestTag = release.tagName,
            releaseName = release.name?.takeIf { it.isNotBlank() } ?: release.tagName,
            releaseNotes = release.body?.trim().orEmpty(),
            publishedAt = release.publishedAt.orEmpty(),
            isPrerelease = release.prerelease,
            apkAssets = apkAssets,
            recommendedAssetId = recommended.id
        )
    }

    private fun executeGet(url: String, token: String): String {
        val reqBuilder = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "rwStore-Android")

        if (token.isNotEmpty()) {
            reqBuilder.header("Authorization", "Bearer $token")
        }

        httpClient.newCall(reqBuilder.build()).execute().use { response ->
            updateRateLimit(response)
            val bodyString = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw mapHttpError(response.code, response.message)
            }
            return bodyString
        }
    }

    private fun updateRateLimit(response: Response) {
        val limit = response.header("X-RateLimit-Limit")?.toIntOrNull()
        val remaining = response.header("X-RateLimit-Remaining")?.toIntOrNull()
        val reset = response.header("X-RateLimit-Reset")?.toLongOrNull()
        if (limit != null && remaining != null && reset != null) {
            lastRateLimit = RateLimitInfo(limit, remaining, reset)
        }
    }

    private fun mapHttpError(code: Int, message: String): GitHubApiException {
        val friendly = when (code) {
            401 -> "Invalid GitHub token (401 Unauthorized). Check your Personal Access Token in Settings."
            403, 429 -> "GitHub API rate limit exceeded ($code). Add a Personal Access Token in Settings for 5,000 requests/hour."
            404 -> "GitHub user or repository not found (404)."
            else -> "GitHub API error $code: $message"
        }
        return GitHubApiException(code, friendly)
    }

    companion object {
        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }
}
