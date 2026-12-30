# Anime Legends — Unity 6 Client (`unity-game/`)

This directory holds the native **Unity 6 LTS (`6000.0.31f1`)** Android client for **Anime Legends**.
The existing Kotlin/Filament app (`app/`) and authoritative Node.js multiplayer backend (`server/`) are preserved untouched.

## Current Status
- **Phase 0 (Audit):** Complete. Existing Kotlin app, Gradle setup, assets (~12.6 MB `.glb`), workflows, and server (`5/5` tests passing) inspected.
- **Phase 1 (Foundation & CI APK):** Project skeleton, locked packages, headless Android build script, landscape bootstrap scene controller, and `.github/workflows/unity-android.yml` created.
- **Phase 2 & 3 (Real 3D World, Fighters, Camera & Touch Controls):** Copied `ancient_sky_temple.glb`, `kairo`/`ryujin`/`soren` 23-bone rigged `.glb` fighters, VFX props, and `game_logo.jpg` into `Assets/StreamingAssets/`. Added `StreamingAssetLoader`, `ArenaCollisionWorld`, `ArenaLoader`, `FighterCatalog`, `GltfAnimationPlayer`, `ThirdPersonCameraRig`, `LocalFighterController`, `MobileTouchInput`, and `ArenaSceneBootstrap`.
- **Phase 4 (Main Menu, 3D Showcase, Lobby, Profile & Settings):** Added `PlayerSessionState`, `UiFactory`, `HeroShowcaseRig` (`studio_pedestal.glb` + rotatable fighter GLB), `MenuSubPanels`, and `MainMenuController`. Scenes wired: `00_Bootstrap` → `01_MainMenu` → `02_Arena`.
- **Phase 5 (Playable Combat, AI, 3D VFX & Results):** Added `CombatVfxPool` (`vfx_slash`/`ring`/`shield`/`aura.glb`), state-based `FighterAiInput`, `CombatMatchManager` (3-2-1 countdown, 99s timer, hit/block/dodge detection, combos, KO/TIME UP), and Results/Rematch overlay in `MobileTouchInput`.
- **Phase 6 (WebSocket Client, Live Online 1v1/2v2 Sync & Backend 2v2):** Added `ProtocolModels`, `MultiplayerWebSocketClient` (Android IL2CPP `ClientWebSocket` with `SemaphoreSlim` serialized sends), `MultiplayerManager` (persistent `ServerUrlOverride` + disconnect + slot/team tracking), `RemoteFighterAvatar` (interpolated 3D GLB + server `animState` mapping), `OnlineArenaController` (20 Hz camera-relative input streaming, live 2v2 team HP strip, hit/KO VFX & callouts, rematch), live `MainMenuController`/`MenuSubPanels` room roster, in-app **Server & Sign-In** modal, `match_started` transition, `MobileTouchInput.BindOnline`, and `StreamingAssets/config.json`. Added backward-compatible `2V2` support (`server/src/teamArenaSim.js` + `gameServer.js`, 6/6 tests passing).
- **Phase 7 (Audio, Polish, Modularity & Tests):** Added zero-asset procedural PCM audio (`CombatSfxPlayer.cs`), modularized `CombatHudWidgets.cs` (all 27 C# files under 500 lines), added Android hardware Back navigation, added Unity EditMode unit tests (`ArenaCollisionWorldTests.cs`), and updated `.github/workflows/unity-android.yml`.
- **Phase 8 (Awaiting External Execution):** Sync `unity-game/` and `.github/workflows/unity-android.yml` to GitHub, configure a valid Unity license (`UNITY_LICENSE`, serial secrets, or Unity Build Automation), build & install `AnimeLegends-Unity.apk`, deploy `server/` to a `wss://` host, and test live 1v1/2v2 matches on two real Android phones.

## Locked Packages (`Packages/manifest.json`)
- `com.unity.render-pipelines.universal` `17.0.3`
- `com.unity.inputsystem` `1.11.2`
- `com.unity.cinemachine` `3.1.2`
- `com.unity.cloud.gltfast` `6.0.1`
- `com.unity.nuget.newtonsoft-json` `3.2.1`
- `com.unity.ugui` `2.0.0`

## Required GitHub Secrets (Before Running Unity Build)
Open **GitHub → Repository Settings → Secrets and variables → Actions** and configure **one** of these Unity license options:

- **Option A — Unity Personal / Existing `.ulf` file:**
  - `UNITY_LICENSE` — full text contents of your `Unity_v6000.x.ulf` file.
- **Option B — Unity Pro / Plus serial:**
  - `UNITY_SERIAL`
  - `UNITY_EMAIL`
  - `UNITY_PASSWORD`

Optional Android release signing secrets (if omitted, Unity signs with its debug keystore so you can still install the APK):
- `RELEASE_KEYSTORE_BASE64`
- `STORE_PASSWORD`
- `KEY_PASSWORD`
- `KEY_ALIAS` (defaults to `upload`)

> **Important Note on Unity Personal Licenses:** Unity has deprecated manual browser `.alf → .ulf` activation for Personal licenses. Obtaining a `.ulf` file for `UNITY_LICENSE` requires activating once in Unity Hub (e.g., via a brief cloud desktop session or a friend's PC), or using Unity Pro/Education serial activation, or using Unity Build Automation.

## GitHub Actions YAML Workflows (`.github/workflows/`)
- **`unity-android.yml`** — Builds the **Unity 6 Android APK** (`AnimeLegends-Unity.apk`), validates all C# scripts, GLB assets, and app icons (`Assets/_Game/Icons/app_icon.png`, `app_icon_round.png`, `splash_logo.png`), computes SHA-256, and uploads both a direct unzipped APK download and a zipped artifact bundle.
- **`build-apk.yml`** — Builds & tests the existing **Kotlin Android APK** (`anime-legends-debug-apk`, plus optional signed release APK).
- **`release-apk.yml`** — Publishes built Kotlin & Unity APKs + `SHA256SUMS.txt` straight to **GitHub Releases** for one-tap APK download on your Android phone.
- **`server-ci.yml`** — Runs the Node.js 1v1 & 2v2 multiplayer backend test suite and checks `server/Dockerfile`.

## App Icon & Logo Assets
- Unity launcher icon: `unity-game/Assets/_Game/Icons/app_icon.png` (512×512 PNG)
- Unity round launcher icon: `unity-game/Assets/_Game/Icons/app_icon_round.png` (512×512 PNG)
- Unity splash screen logo: `unity-game/Assets/_Game/Icons/splash_logo.png` (512×512 PNG)
- In-game menu/loading logo: `unity-game/Assets/StreamingAssets/ui/game_logo.jpg`

## How to Build & Download the APK on Your Android Phone
1. Push/sync this repository to `https://github.com/laxmidevibakthi777-code/Anfig-` (`main` or `unity-migration` branch).
2. Add your Unity license secret above (required for `unity-android.yml`).
3. Open **GitHub → Actions → Build Unity 6 Android APK → Run workflow**.
4. Wait for the build to complete (cold first build downloads the Unity 6 Android image and compiles IL2CPP ARM64).
5. Open the completed run → **Artifacts** → tap **`AnimeLegends-Unity.apk`** (unzipped direct download!) or **`anime-legends-unity-apk`** (zip + SHA-256).
6. Optional: Run **Actions → Upload & Publish APK Release** to attach the APK(s) to **GitHub Releases** for one-tap downloads.
   - Package ID is `com.aistudio.animelegends.unity`, so it installs safely alongside the Kotlin APK.

## Startup Crash Diagnostics & Android Compatibility Settings
- **Crash-Safe Graphics & Entry Point (`BuildSetup.cs`):** Uses classic `AndroidApplicationEntry.Activity` (instead of Unity 6's `GameActivity` default), `OpenGLES3` (avoids Vulkan driver `SIGSEGV` crashes on Mali/MediaTek/older Adreno GPUs), `optimizedFramePacing = false`, and URP `msaaSampleCount = 1`.
- **Stripping Protection (`Assets/link.xml`):** Sets `stripEngineCode = false`, `ManagedStrippingLevel.Minimal`, and preserves `Assembly-CSharp`, `glTFast`, `Newtonsoft.Json`, `Unity.InputSystem`, UI, Audio, Animation, WebRequest, and URP runtime assemblies.
- **Android Asset Loading Safety:** Calls `glTFast.LoadGltfBinary(bytes)` without passing `jar:file://` split-APK URIs, and staggers startup GLB loading in `MainMenuController` after two frames.
- **On-Device Error Screen & Log (`CrashDiagnostics.cs`):** Writes `[AL_DIAG]` device/GPU/OS info, startup milestones, and uncaught exceptions to `Android/data/com.aistudio.animelegends.unity/files/startup_crash_log.txt` and displays a **STARTUP ERROR REPORT** overlay with a **RETRY STARTUP** button.
- **CI Diagnostics (`unity-android.yml`):** Supports an optional **`development_build`** toggle on manual runs, verifies APK entries/ABIs/assets into `apk-inspection.txt`, records resolved Unity settings in `build-config-report.txt`, and uploads **`unity-build-logs`** on every run.
