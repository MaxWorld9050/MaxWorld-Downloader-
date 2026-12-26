# Release and in-app update guide

The app checks the latest public GitHub Release from this repository. When a higher version exists, it downloads the matching APK into private app storage, validates the SHA-256 digest when GitHub supplies one, checks the package ID and compares the APK signing certificate to the installed app, then opens Android's installer.

Android still displays its normal installation confirmation. A normal third-party app cannot silently install an APK.

## One-time release signing setup

An Android APK must keep the same signing identity for every in-place update. Do not regenerate or rotate the key after the first public release.

On Windows, install a JDK 17+ and run in PowerShell from the repository root:

```powershell
Set-ExecutionPolicy -Scope Process Bypass
.\tools\prepare-signing.ps1
```

The script generates `maxworld-release.jks` and `ANDROID_KEYSTORE_BASE64.txt`. Keep the keystore and passwords in a secure backup. Never commit either file.

In GitHub, open **Settings → Secrets and variables → Actions → New repository secret** and add:

| Secret name | Value |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | Entire contents of `ANDROID_KEYSTORE_BASE64.txt` |
| `ANDROID_KEYSTORE_PASSWORD` | Password entered when generating the keystore |
| `ANDROID_KEY_ALIAS` | `maxworld` |
| `ANDROID_KEY_PASSWORD` | Key password entered when generating the keystore |

These one-time secret settings are required before the first signed Release. The connected GitHub integration used by this workspace can write repository files but cannot set Actions secrets.

## Build and publish

- Pushes to `main` build a debug APK and store it as a 14-day Actions artifact.
- Push a version tag to build and publish a signed APK:

```bash
git tag v1.0.0
git push origin v1.0.0
```

Use a higher version for each subsequent release, for example `v1.0.1`, `v1.1.0`.

## Important

- Keep the same keystore for the lifetime of this app ID.
- Do not install a debug APK over the production app. Debug builds use a separate application ID.
- The app downloads direct, publicly accessible release assets; it does not bypass DRM, paywalls, login protections or platform restrictions.
- If the signing key is lost, Android cannot install future APKs as an in-place update over the old signed app.
