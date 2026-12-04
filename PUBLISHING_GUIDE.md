# rwStore — Agent Guide for Publishing Compatible Android APKs

> **For AI Agents:** Follow this guide when configuring any Android repository (Native Kotlin/Java, Flutter, React Native, or Capacitor) so that **rwStore** can automatically discover it, install it, detect new versions accurately, and perform in-place updates without signature errors.

---

## 1. What rwStore Expects

1. **GitHub Releases (not just Actions Artifacts)**
   - `rwStore` scans `/repos/{owner}/{repo}/releases/latest` (or `/releases` when pre-releases are enabled).
   - The repository must publish a **non-draft GitHub Release** with at least one `.apk` file attached as a release asset.
2. **SemVer Release Tags**
   - Tag releases with SemVer prefixed with `v` (e.g., `v1.0.0`, `v1.0.1`, `v1.2.0-beta.1`).
3. **APK Internal Version Must Match the Release Tag**
   - The APK's `AndroidManifest` `versionName` should match the tag (without leading `v`, e.g., `1.0.1`), and `versionCode` must strictly increase on every release.
   - Recommended formula: `versionCode = major * 10_000 + minor * 100 + patch` (e.g., `1.0.2` → `10002`, `1.2.3` → `10203`).
4. **Clean APK Asset Naming**
   - Avoid `debug` in the published asset filename (rwStore deprioritizes filenames containing `debug`).
   - Example single APK: `AppName-v1.0.0.apk`.
   - If publishing multiple ABI-split APKs, include standard ABI identifiers (`arm64-v8a`, `armeabi-v7a`, `x86_64`, `universal`) in the filenames so rwStore automatically selects the best match for the user's device.
5. **Persistent Release Signing Key (Required for In-Place Updates)**
   - Android rejects in-place updates ("App not installed") if the new APK is signed with a different certificate than the installed APK.
   - Because GitHub Actions generates a new random debug keystore on every runner, CI release builds **must** support signing with a persistent keystore provided via GitHub Secrets:
     - `KEYSTORE_BASE64` — base64-encoded `.jks` / `.keystore` file
     - `KEYSTORE_PASSWORD`
     - `KEY_ALIAS`
     - `KEY_PASSWORD`
   - Fall back to `signingConfigs.getByName("debug")` only when `KEYSTORE_FILE` is not set so initial/test builds remain installable.

---

## 2. Android Gradle Setup (`app/build.gradle.kts`)

Update `defaultConfig` and `buildTypes.release` to read `VERSION_NAME` / `VERSION_CODE` and optional keystore signing from environment variables:

```kotlin
android {
    defaultConfig {
        // ... applicationId, minSdk, targetSdk ...

        val resolvedVersionName = (System.getenv("VERSION_NAME")
            ?: project.findProperty("versionName")?.toString())
            ?.removePrefix("v")
            ?.takeIf { it.isNotBlank() }
            ?: "1.0.0"

        val resolvedVersionCode = (System.getenv("VERSION_CODE")
            ?: project.findProperty("versionCode")?.toString())
            ?.toIntOrNull()
            ?: run {
                val parts = resolvedVersionName
                    .substringBefore('-')
                    .split('.')
                    .mapNotNull { it.toIntOrNull() }
                val major = parts.getOrElse(0) { 1 }
                val minor = parts.getOrElse(1) { 0 }
                val patch = parts.getOrElse(2) { 0 }
                (major * 10_000) + (minor * 100) + patch
            }

        versionCode = resolvedVersionCode
        versionName = resolvedVersionName
    }

    buildTypes {
        release {
            // ... isMinifyEnabled / proguardFiles ...
            val keystoreFile = System.getenv("KEYSTORE_FILE")
            if (keystoreFile != null && file(keystoreFile).exists()) {
                signingConfig = signingConfigs.create("release") {
                    storeFile = file(keystoreFile)
                    storePassword = System.getenv("KEYSTORE_PASSWORD")
                    keyAlias = System.getenv("KEY_ALIAS")
                    keyPassword = System.getenv("KEY_PASSWORD")
                }
            } else {
                signingConfig = signingConfigs.getByName("debug")
            }
        }
    }
}
```

### Flutter Projects
If the repository is a Flutter app, pass `--build-name="$VERSION_NAME"` and `--build-number="$VERSION_CODE"` to `flutter build apk --release`, and configure `android/app/build.gradle(.kts)` with the same `KEYSTORE_FILE` signing block above.

---

## 3. GitHub Actions Release Workflow (`.github/workflows/release.yml`)

Create `.github/workflows/release.yml` (keep any existing PR/main CI workflow intact):

```yaml
name: Build & Release APK

on:
  push:
    tags:
      - "v*"
  workflow_dispatch:

permissions:
  contents: write

jobs:
  build:
    runs-on: ubuntu-latest

    steps:
      - name: Checkout repository
        uses: actions/checkout@v4

      - name: Set up JDK 17
        uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: "17"

      - name: Set up Gradle
        uses: gradle/actions/setup-gradle@v4
        # Optional: pin gradle-version if gradle-wrapper.jar is not committed

      - name: Derive version from git tag
        run: |
          if [[ "${GITHUB_REF}" == refs/tags/v* ]]; then
            VER="${GITHUB_REF_NAME#v}"
          else
            VER="1.0.0-dev.${GITHUB_RUN_NUMBER}"
          fi
          echo "VERSION_NAME=${VER}" >> "$GITHUB_ENV"

      - name: Decode release keystore (optional)
        env:
          KEYSTORE_BASE64: ${{ secrets.KEYSTORE_BASE64 }}
        run: |
          if [ -n "$KEYSTORE_BASE64" ]; then
            echo "$KEYSTORE_BASE64" | base64 --decode > "$RUNNER_TEMP/release.keystore"
            echo "KEYSTORE_FILE=$RUNNER_TEMP/release.keystore" >> "$GITHUB_ENV"
          fi

      - name: Run unit tests
        run: gradle testDebugUnitTest

      - name: Build release APK
        env:
          KEYSTORE_PASSWORD: ${{ secrets.KEYSTORE_PASSWORD }}
          KEY_ALIAS: ${{ secrets.KEY_ALIAS }}
          KEY_PASSWORD: ${{ secrets.KEY_PASSWORD }}
        run: gradle assembleRelease

      - name: Rename APK with version
        run: |
          TAG="${GITHUB_REF_NAME:-dev}"
          cp app/build/outputs/apk/release/app-release.apk "<AppName>-${TAG}.apk"

      - name: Upload APK artifact
        uses: actions/upload-artifact@v4
        with:
          name: app-release-apk
          path: <AppName>-*.apk

      - name: Publish GitHub Release
        if: startsWith(github.ref, 'refs/tags/v')
        uses: softprops/action-gh-release@v2
        with:
          files: <AppName>-*.apk
          generate_release_notes: true
```

> **Note:** Replace `<AppName>` with the repository/app name, and use `./gradlew` instead of `gradle` if the Gradle wrapper (`gradlew` + `gradle-wrapper.jar`) is committed to the repo. Note also that `secrets` must be passed via `env:` (not directly in a step-level `if:` condition).

---

## 4. Generating & Adding Keystore Secrets (One-Time User Setup)

Remind the user to add the 4 secrets in **GitHub → Repo Settings → Secrets and variables → Actions** if they want seamless in-place updates:

1. Generate a keystore once:
   ```bash
   keytool -genkeypair -v -keystore release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias release
   ```
2. Base64-encode `release.jks` and save it as `KEYSTORE_BASE64`, along with `KEYSTORE_PASSWORD`, `KEY_ALIAS` (`release`), and `KEY_PASSWORD`.
3. Tag and push a release:
   ```bash
   git tag v1.0.0
   git push origin v1.0.0
   ```
