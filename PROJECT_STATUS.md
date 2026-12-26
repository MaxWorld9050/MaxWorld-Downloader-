# MAXWORLD DOWNLOADER — project status

Repository: https://github.com/MaxWorld9050/MaxWorld-Downloader-

## Included

- Kotlin Android application using Jetpack Compose and the dark MAXWORLD interface.
- Home, built-in browser, Downloads and Settings screens.
- Embedded yt-dlp Android engine for extracting media from supported website pages.
- Browser page-extraction action; carries WebView User-Agent and cookies when available.
- Foreground video download service with progress notifications and a persistent download history.
- Video-file validation before saving, so HTML/PHP responses are rejected instead of being listed as successful videos.
- Saves completed videos to Movies/MAXWORLD DOWNLOADER on Android 10+.
- Playback, share and delete actions for extracted videos.
- Existing Android DownloadManager history support.
- In-app GitHub Releases updater, SHA-256 check when available, package-ID check and signing-certificate match.
- GitHub Actions workflow for debug artifacts and tagged signed releases.
- Windows PowerShell helper for creating the permanent signing key.

## Video engine notes

- The app now uses yt-dlp-android 2.0.2 (Python 3.13 embedded through Chaquopy).
- It requests the best single-file audio/video format. Separate adaptive audio/video tracks are not merged because this build does not bundle FFmpeg.
- Website support depends on the upstream site's extractor and current access controls. DRM, paywalls, login requirements, anti-bot/TLS checks and unsupported sites can still fail.
- The previous direct-link-only build could save a page response (including PHP/HTML) as if it were a download. The Home and browser video flows now use extraction and verify the resulting media file.

## Build validation

- Previous direct-link-only build run #10 passed on 2026-12-26; it is not the video-engine build and should not be distributed as the current downloader.
- Video-engine integration commits are on main; the new GitHub Actions build is running.
- A new APK must not be presented as ready until the video-engine build succeeds and the artifact is checked.
- The new build has not yet been tested on a physical Android device.

## Production release prerequisites

The owner must add the four Android signing secrets listed in RELEASE_GUIDE.md before a tagged production Release can be signed. The same private keystore must be preserved for every future app version so Android can install updates over the existing app.
