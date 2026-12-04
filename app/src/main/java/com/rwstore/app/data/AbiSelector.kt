package com.rwstore.app.data

import android.os.Build
import com.rwstore.app.data.model.GitHubAsset

/**
 * Selects the most appropriate APK asset for the current Android device ABI
 * when a GitHub Release publishes multiple APKs (e.g. arm64-v8a, armeabi-v7a, universal).
 */
object AbiSelector {

    private val knownAbis = listOf(
        "arm64-v8a" to listOf("arm64-v8a", "arm64_v8a", "arm64", "aarch64"),
        "armeabi-v7a" to listOf("armeabi-v7a", "armeabi_v7a", "armv7", "armeabi"),
        "x86_64" to listOf("x86_64", "x86-64", "amd64"),
        "x86" to listOf("x86", "i686")
    )

    fun selectBestApk(
        apkAssets: List<GitHubAsset>,
        supportedAbis: Array<String> = Build.SUPPORTED_ABIS
    ): GitHubAsset {
        if (apkAssets.size <= 1) return apkAssets.first()

        val scored = apkAssets.map { asset ->
            asset to scoreAsset(asset.name.lowercase(), supportedAbis)
        }
        return scored.maxByOrNull { it.second }?.first ?: apkAssets.first()
    }

    private fun scoreAsset(lowerName: String, supportedAbis: Array<String>): Int {
        var score = 0

        // Prefer release builds over debug builds
        if (lowerName.contains("release")) score += 20
        if (lowerName.contains("debug")) score -= 40

        // Check if asset explicitly targets a specific ABI
        val matchedAbi = knownAbis.firstOrNull { (_, aliases) ->
            aliases.any { alias -> lowerName.contains(alias) }
        }?.first

        if (matchedAbi != null) {
            val abiIndex = supportedAbis.indexOf(matchedAbi)
            score += if (abiIndex >= 0) {
                // Exact match on device's preferred ABI scores highest
                100 - (abiIndex * 15)
            } else {
                // Incompatible ABI
                -100
            }
        } else if (lowerName.contains("universal") || lowerName.contains("all")) {
            score += 60
        } else {
            // Generic single APK name (e.g. app-release.apk)
            score += 50
        }

        return score
    }
}
