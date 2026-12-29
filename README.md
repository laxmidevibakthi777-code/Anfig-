# Anime Legends — Sakura Sky Citadel

Android 3D anime fighting arena built with **Kotlin**, **Jetpack Compose**, **Google Filament 1.82.0**, **Firebase Auth / Firestore**, and an authoritative Node.js WebSocket multiplayer server (`server/`).

## Build an APK on GitHub Actions

This repository is pre-configured with `.github/workflows/build-apk.yml`.

1. Push this project to a GitHub repository.
2. Open the **Actions** tab on GitHub.
3. Wait for **Build Android APK** to finish (it runs automatically on pushes to `main`/`master` or `v*` tags, and can also be started manually via **Run workflow**).
4. Download the **`anime-legends-debug-apk`** artifact, unzip it, and install `app-debug.apk` on your Android phone.

### Optional: Build a Signed Release APK

To have GitHub Actions also produce a signed `app-release.apk`, add these repository secrets under **Settings → Secrets and variables → Actions**:

| Secret Name | Purpose |
| --- | --- |
| `RELEASE_KEYSTORE_BASE64` | Base64-encoded contents of your release `.jks` keystore (alias: `upload`) |
| `STORE_PASSWORD` | Keystore password |
| `KEY_PASSWORD` | Key password for the `upload` alias |
| `GOOGLE_SERVICES_JSON_BASE64` | *(Optional)* Base64-encoded `app/google-services.json` to enable Firebase & Google Sign-In in GitHub-built APKs |
| `MULTIPLAYER_WS_URL` | *(Optional)* Deployed multiplayer server WebSocket URL (e.g., `wss://your-server.example.com/ws`) |

When the three signing secrets are present, the workflow automatically uploads **`anime-legends-release-apk`** alongside the debug APK.

## Local Build

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

Requires JDK 21 and Android SDK Platform `android-37.0` with Build-Tools `37.0.0`.
