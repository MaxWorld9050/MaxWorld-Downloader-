# MAXWORLD DOWNLOADER

A modern Android download manager by MAXWORLD.

## Features
- Direct HTTP/HTTPS downloads through Android DownloadManager.
- Built-in WebView browser with download-link handoff.
- Download history with progress, open, share and delete actions.
- In-app update checker using this repository's GitHub Releases.
- APK integrity checking and installed-certificate matching before installation.

## Build
GitHub Actions builds a debug APK on pushes to main. Tag a release as `v1.0.0` to build and publish a signed APK.

## Release signing
Create a persistent signing key and configure these repository Actions secrets:
- `ANDROID_KEYSTORE_BASE64`
- `ANDROID_KEYSTORE_PASSWORD`
- `ANDROID_KEY_ALIAS`
- `ANDROID_KEY_PASSWORD`

Never commit the keystore or passwords. Keep the same keystore for every release; Android updates require the same signing identity.

See [RELEASE_GUIDE.md](RELEASE_GUIDE.md) for setup instructions.

## Important
The app downloads direct, accessible URLs. It does not bypass DRM, paywalls, login protections, or platform restrictions. Android requires the user to confirm installation of downloaded updates; ordinary apps cannot silently install APKs.
