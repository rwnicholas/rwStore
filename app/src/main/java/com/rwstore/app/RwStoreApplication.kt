package com.rwstore.app

import android.app.Application
import com.rwstore.app.data.GitHubApiClient
import com.rwstore.app.data.LocalStore
import com.rwstore.app.installer.ApkDownloader
import com.rwstore.app.installer.ApkInstaller
import com.rwstore.app.installer.PackageTracker

class RwStoreApplication : Application() {

    lateinit var localStore: LocalStore
        private set
    lateinit var apiClient: GitHubApiClient
        private set
    lateinit var packageTracker: PackageTracker
        private set
    lateinit var apkDownloader: ApkDownloader
        private set
    lateinit var apkInstaller: ApkInstaller
        private set

    override fun onCreate() {
        super.onCreate()
        localStore = LocalStore(this)
        apiClient = GitHubApiClient()
        packageTracker = PackageTracker(this)
        apkDownloader = ApkDownloader(this)
        apkInstaller = ApkInstaller(this)
    }
}
