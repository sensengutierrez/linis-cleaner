# Linis Cleaner

> **Original work of Bench ([@sensengutierrez](https://github.com/sensengutierrez)). Hindi ito kopya ng iba.**
> Linis Cleaner is an original Android app created and owned by Bench. It is not a copy, fork or clone of any other app.
> © 2026 Bench. All rights reserved. See [LICENSE](LICENSE).

A fast, friendly storage cleaner for Android (8.0+).

## Download
**[Download the latest APK](https://github.com/sensengutierrez/linis-cleaner/releases/latest/download/linis-cleaner.apk)** (Android 8.0+), or scan:

<img src="docs/download-qr.png" width="180" alt="QR code to download Linis">

After installing, Linis updates itself from this page.

## Features
- **Storage overview**: animated ring showing used and free space per category
- **Scan storage**: quick scan of internal storage with live progress
- **Junk files, in 4 separate groups**, each with its own Review and Clean:
  temp & log files, thumbnail cache, old APK installers, empty files & folders.
  Photos, videos and documents are never pre-selected.
- **Duplicate finder**: compares file contents (MD5), keeps the oldest copy unselected
- **Large files** (over 50 MB) and a per-category breakdown
- **Browse & organize**: file browser with folder sizes; move photos, videos and documents into any folder (or a new one)
- **Safe by design**: every delete and move asks for confirmation
- **Self-update** from GitHub Releases (see below)

## How updates work (OTA / in-app updater)
1. **GitHub Actions** (`.github/workflows/release.yml`) builds a signed APK on every push to `main`.
2. **GitHub Releases**: each build is published as `app-v<versionCode>` with the APK and its SHA-256 checksum.
3. **`Updater.kt`** (`android/app/src/main/kotlin/app/linis/cleaner/data/`) checks Releases for a higher
   versionCode than the installed one, downloads the APK (resuming if interrupted), verifies the checksum
   and package, then opens Android's installer.

Updates only install if they are signed with the **same key**, which lives in the repository secrets
`LINIS_KEYSTORE_B64`, `LINIS_KS_PASS` and `LINIS_KEY_ALIAS`. Keep a private backup of that keystore.
If it is lost, users must uninstall and reinstall the app.

## Building locally
Requires Ubuntu packages `aapt dalvik-exchange apksigner zipalign android-sdk-platform-23`, a JDK and Gradle 8.x:

```bash
./android/build.sh            # output: android/build/linis-cleaner.apk
```

---
Created by Bench, developed with AI assistance (Claude).
