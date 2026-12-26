# MAXWORLD DOWNLOADER — project status

Repository: https://github.com/MaxWorld9050/MaxWorld-Downloader-

## Included

- Kotlin Android application using Jetpack Compose.
- Dark MAXWORLD interface with Home, Browser, Downloads and Settings tabs.
- Android DownloadManager integration for direct HTTP/HTTPS links.
- Download listing, progress, open, share and delete actions.
- In-app GitHub Releases updater, SHA-256 check when available, package-ID check and signing-certificate match.
- GitHub Actions workflow for debug artifacts and tagged signed releases.
- Windows PowerShell helper for creating the permanent signing key.

## Release prerequisites

The owner must add the four Android signing secrets listed in RELEASE_GUIDE.md before a tagged production Release can be signed.

## Validation status

Source files and CI workflow are committed. A first GitHub Actions build is needed to validate compilation against the hosted Android SDK. No APK is considered verified until that workflow succeeds.
