# rwStore

A lightweight, native Android (Kotlin + Jetpack Compose + Material 3) personal APK store that automatically discovers any repository on your GitHub account that publishes `.apk` files in GitHub Releases, installs them with one tap, and proposes updates whenever a newer release is published.

## Features

- **Automatic GitHub APK Discovery**: Scans your GitHub repositories (public and, with a Personal Access Token, private) and lists every repository whose latest GitHub Release includes an `.apk` asset.
- **Smart Update Detection**: Tracks installed apps via Android's `PackageManager` and compares installed versions against the latest GitHub Release tag (SemVer + pre-release aware), surfacing available updates in a dedicated **Updates** tab with a badge count.
- **Multi-APK / ABI Selection**: Automatically picks the best `.apk` for your device's CPU architecture (`arm64-v8a`, `armeabi-v7a`, `x86_64`, `universal`) while letting you manually choose another APK asset from the app details sheet.
- **Private Repo Support**: Optional GitHub Personal Access Token (`repo` scope or fine-grained `Contents: Read`) unlocks private repositories, private APK downloads, and raises the API rate limit from 60 to 5,000 requests/hour.
- **Manual / On-Launch Refresh**: Checks GitHub when you open the app or pull to refresh — zero background polling or notification spam.
- **Self-Updating Ready**: Includes a GitHub Actions workflow (`.github/workflows/release.yml`) that builds and publishes `rwStore-vX.Y.Z.apk` to GitHub Releases whenever you push a `v*` tag.

## Building an APK

### Option 1: GitHub Actions (No local Android SDK required)
1. Push this repository to GitHub.
2. Either run the **Build & Release APK** workflow manually from the **Actions** tab (downloads an APK artifact) or push a tag:
   ```bash
   git tag v1.0.0
   git push origin v1.0.0
   ```
3. Download `rwStore-v1.0.0.apk` from the generated GitHub Release and install it on your Android device.

### Option 2: Android Studio / Local Gradle
1. Open the project in Android Studio (Ladybug or newer, JDK 17, Android SDK 35).
2. Run **Build → Build Bundle(s) / APK(s) → Build APK(s)** or execute `gradle assembleRelease`.

## Publishing Apps for rwStore

To configure any Android repository so `rwStore` can discover, version-check, and update it in-place, follow (or point your AI coding agent to) [PUBLISHING_GUIDE.md](PUBLISHING_GUIDE.md).

## Signing Release APKs (Optional)
By default, `app/build.gradle.kts` falls back to the debug signing config if no keystore environment variables are set. To sign release builds with your own keystore in CI or locally, set:
- `KEYSTORE_FILE`
- `KEYSTORE_PASSWORD`
- `KEY_ALIAS`
- `KEY_PASSWORD`
