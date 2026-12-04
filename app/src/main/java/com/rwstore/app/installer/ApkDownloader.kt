package com.rwstore.app.installer

import android.content.Context
import com.rwstore.app.data.model.GitHubAsset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/**
 * Streams APK assets from GitHub Releases into cacheDir/apks/ with progress reporting.
 * Handles both public release downloads and private repository assets via the GitHub API
 * without leaking the Authorization header across redirects.
 */
class ApkDownloader(private val context: Context) {

    // Client with followRedirects=false for the first authenticated hop so we never leak Authorization to S3/Azure
    private val noRedirectClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    // Client with followRedirects=true for downloading the final unauthenticated/signed blob URL
    private val downloadClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val apkDir: File
        get() = File(context.cacheDir, "apks").apply { mkdirs() }

    suspend fun downloadApk(
        repoName: String,
        tag: String,
        asset: GitHubAsset,
        token: String,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val safeRepo = repoName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val safeTag = tag.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val safeAsset = asset.name.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val targetFile = File(apkDir, "${safeRepo}_${safeTag}_${safeAsset}")
        val tempFile = File(apkDir, "${targetFile.name}.part")

        val trimmedToken = token.trim()
        val initialUrl = if (trimmedToken.isNotEmpty() && asset.url.isNotBlank()) {
            asset.url
        } else {
            asset.browserDownloadUrl
        }

        val initialReqBuilder = Request.Builder()
            .url(initialUrl)
            .header("User-Agent", "rwStore-Android")

        if (trimmedToken.isNotEmpty() && asset.url.isNotBlank()) {
            initialReqBuilder
                .header("Accept", "application/octet-stream")
                .header("Authorization", "Bearer $trimmedToken")
        }

        val downloadUrl = resolveRedirectUrl(initialReqBuilder.build())
        val finalRequest = if (downloadUrl != null) {
            // Redirected to signed blob URL (no Authorization header!)
            Request.Builder()
                .url(downloadUrl)
                .header("User-Agent", "rwStore-Android")
                .build()
        } else {
            initialReqBuilder.build()
        }

        downloadClient.newCall(finalRequest).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Failed to download APK (HTTP ${response.code}).")
            }
            val body = response.body ?: throw IOException("Empty APK response body.")
            val totalBytes = body.contentLength().takeIf { it > 0L } ?: asset.size

            body.byteStream().use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var bytesReadTotal = 0L
                    var read: Int
                    var lastEmitMs = 0L

                    while (input.read(buffer).also { read = it } != -1) {
                        coroutineContext.ensureActive()
                        output.write(buffer, 0, read)
                        bytesReadTotal += read

                        val now = System.currentTimeMillis()
                        if (now - lastEmitMs >= 100L || bytesReadTotal == totalBytes) {
                            lastEmitMs = now
                            onProgress(bytesReadTotal, totalBytes)
                        }
                    }
                    output.flush()
                    onProgress(bytesReadTotal, totalBytes)
                }
            }
        }

        if (targetFile.exists()) targetFile.delete()
        if (!tempFile.renameTo(targetFile)) {
            tempFile.copyTo(targetFile, overwrite = true)
            tempFile.delete()
        }
        targetFile
    }

    private fun resolveRedirectUrl(request: Request): String? {
        var currentReq = request
        repeat(5) {
            noRedirectClient.newCall(currentReq).execute().use { response ->
                if (response.isRedirect) {
                    val location = response.header("Location")
                        ?: throw IOException("Redirect without Location header.")
                    val resolved = currentReq.url.resolve(location)?.toString()
                        ?: throw IOException("Invalid redirect URL: $location")
                    // Next hop goes without Authorization header
                    currentReq = Request.Builder()
                        .url(resolved)
                        .header("User-Agent", "rwStore-Android")
                        .build()
                    return resolved
                } else {
                    return null
                }
            }
        }
        return currentReq.url.toString()
    }

    fun getCacheSizeBytes(): Long {
        val dir = File(context.cacheDir, "apks")
        if (!dir.exists()) return 0L
        return dir.listFiles()?.sumOf { it.length() } ?: 0L
    }

    fun clearCache(): Long {
        val dir = File(context.cacheDir, "apks")
        val freed = getCacheSizeBytes()
        dir.listFiles()?.forEach { it.delete() }
        return freed
    }
}
