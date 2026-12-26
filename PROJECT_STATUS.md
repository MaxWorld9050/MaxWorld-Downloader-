# MAXWORLD DOWNLOADER — project status

Repository: https://github.com/MaxWorld9050/MaxWorld-Downloader-

## Included

- Kotlin Android application using Jetpack Compose.
- Dark MAXWORLD interface with Home, Browser, Downloads and Settings tabs.
- Android DownloadManager integration for direct HTTP/HTTPS links.
- Browser download handoff including page User-Agent and cookies when provided by WebView.
- Download listing, progress, open, share and delete actions.
- In-app playback screen for audio/video formats supported by Android's media player.
- In-app GitHub Releases updater, SHA-256 check when available, package-ID check and signing-certificate match.
- GitHub Actions workflow for debug artifacts and tagged signed releases.
- Windows PowerShell helper for creating the permanent signing key.

## Build validation

- GitHub Actions run #10 completed successfully on 2026-12-26.
- Android API 36 SDK setup and Gradle build passed.
- Debug APK artifact: `MaxWorldDownloader-debug-10` (about 18.5 MB).
- APK downloaded and ZIP contents checked after the successful workflow.
- APK SHA-256: `0827eb47d9c23fa550f680106bcde61979d0f2c0cacf75dee471abab7117ad1a`.
- The APK is a DEBUG build with application ID `com.maxworld.downloader.debug`; it is for testing only and is not the signed production package.
- The APK has not yet been installed and exercised on a physical Android device.

## Production Release prerequisites

The owner must add the four Android signing secrets listed in RELEASE_GUIDE.md before a tagged production Release can be signed. The same private keystore must be preserved for every future version so Android can install updates over the existing app.
