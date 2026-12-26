# MAXWORLD DOWNLOADER

A video-first Android downloader by MAXWORLD.

## Video downloader

- Uses an on-device yt-dlp engine to extract actual media from supported video pages instead of saving the HTML/PHP page URL.
- Supports a broad range of site families (the upstream extractor advertises 1000+ supported sites).
- Accepts a video page URL on the Home screen or extracts from the current page in the built-in browser.
- Carries the browser User-Agent and page cookies into the extraction request when available.
- Downloads the best single-file audio+video format exposed by the site; the engine does not merge separate video/audio streams with FFmpeg in this build.
- Shows download progress, status and errors; completed videos are saved to Movies/MAXWORLD DOWNLOADER.
- Play, share and remove downloaded videos from the Downloads tab.
- Existing Android DownloadManager entries remain visible in the history.
- In-app update checker using this repository's GitHub Releases, with APK integrity and signing-certificate checks.

## Supported devices and limitations

- The embedded engine requires Android ARM64 (arm64-v8a) or x86_64.
- No downloader can guarantee every website. DRM-protected streams, paywalls, sites requiring unsupported authentication, changing extractors, or anti-bot/TLS fingerprint checks may block extraction.
- This build uses the free engine (no browser TLS-fingerprint impersonation); passing cookies can help on sites that require login, but does not bypass DRM or every anti-bot system.
- Separate adaptive audio/video streams that require FFmpeg merging are not combined by this build; the downloader requests the best single-file format instead.
- Only use the downloader for content you are authorized to save.

## Build

GitHub Actions builds a debug APK on pushes to main. Tag a release as v1.0.0 to build and publish a signed APK.

## Release signing

Create a persistent signing key and configure these repository Actions secrets:
- ANDROID_KEYSTORE_BASE64
- ANDROID_KEYSTORE_PASSWORD
- ANDROID_KEY_ALIAS
- ANDROID_KEY_PASSWORD

Never commit the keystore or passwords. Keep the same keystore for every release; Android updates require the same signing identity.

See RELEASE_GUIDE.md for setup instructions.

Android requires the user to confirm installation of downloaded updates; ordinary apps cannot silently install APKs.
