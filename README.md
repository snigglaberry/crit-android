# Crit Launcher for Android

[Download the latest APK](https://github.com/snigglaberry/crit-android/releases/latest) · [Website](https://critlauncher.xyz) · [简体中文](README_ZH_CN.md) · [繁體中文](README_ZH_TW.md)

Crit Launcher runs Minecraft: Java Edition on Android. It’s an unofficial fork of [Zalith Launcher 2](https://github.com/ZalithLauncher/ZalithLauncher2/tree/845301186f4de4481417e070a187862f4ebcc598) by MovTery and contributors, with a launch engine based on [PojavLauncher](https://github.com/PojavLauncherTeam/PojavLauncher).

## Install and play

1. Download **`arm64-v8a`** for most modern Android phones and tablets, or **`x86_64`** for a compatible Intel/AMD device or emulator. Android 8.0 or later is required. Some native libraries may require Android’s compatibility mode on devices with 16 KB memory pages.
2. Open the APK, confirm installation and tap **Install** on first launch to extract the bundled Java runtimes.
3. Select an account beside the logo. Open **Instances → New instance** and choose **Standard** or **Crit Client**. Launch from the gallery or select an instance for **Play** on Home.

Use **Addon Manager** to install compatible mods, modpacks, resource packs and shaders from Modrinth or CurseForge. **Skins** supports PNG imports and the [Crit skin catalog](https://github.com/snigglaberry/critical-skin-api). [Crit Client](https://github.com/snigglaberry/crit-client/releases) has a separate release feed for Minecraft instances.

**Sign-in and services:** Crit is unofficial. Microsoft may display “Minecraft Launcher” because this build uses its public client ID. Only enter a device code you requested in Crit. Online play requires the appropriate Minecraft account and ownership. CurseForge metadata and file fingerprints go through `https://cf-api.skibidiscripts.workers.dev/v1`; the launcher sends no Microsoft credentials to this service.

## Checking for updates

Open **Settings → About → Check for Updates**. Read the release notes, select **View APKs → Download**, then open the downloaded APK to confirm installation in Android. The launcher selects the device’s architecture and falls back to a universal APK when available.

On normal startup the launcher checks in the background when at least one hour has passed since the last successful check. It skips initial setup and external imports. **Ignore** hides that build from startup prompts; manual checks still show it.

## Building from source

Use JDK 21, the included Gradle wrapper, Android SDK platforms 37.0 and 37.2, Build Tools 36.0.0 and NDK 25.2.9519653. Set `ANDROID_HOME` to the SDK directory or configure `sdk.dir` in `local.properties`. On Windows, use `gradlew.bat` in place of `./gradlew`.

```sh
git clone https://github.com/snigglaberry/crit-android.git
cd crit-android
./gradlew :ZalithLauncher:assembleDebug -Darch=arm64
```

Use `-Darch=x86_64` for the emulator or omit `-Darch` for a universal build. Gradle writes APKs under `ZalithLauncher/build/outputs/apk/`. The `ZalithLauncher` module and Java namespace keep the native interfaces compatible with upstream.

## Publishing a launcher update

**Release tag:** `v<launcher_version_name>+<launcher_version_code>`. The first public build is `v2.9.3-crit.2+200054`. For the next update:

1. Set both values in [ZalithLauncher/gradle.properties](ZalithLauncher/gradle.properties) **before** building:

   ```properties
   launcher_version_name=2.9.3-crit.3
   launcher_version_code=200055
   ```

   Use `major.minor.patch-crit.revision` or `major.minor.patch` with numeric components. Increase the Android version code for every update (1–2100000000, no leading zeros). All APKs in one release share the same version and code.
2. Run `./gradlew :ZalithLauncher:assembleRelease -Darch=arm64`, then repeat with `-Darch=x86_64`. Save each APK from `ZalithLauncher/build/outputs/apk/release/` and its `build/outputs/mapping/release/mapping.txt` before the next build.
3. The release builds are **unsigned**. Sign each with Android Build Tools `apksigner` and the same private key used for previous releases. Run `apksigner verify --print-certs <apk>` and check the certificate fingerprint. Keep signing keys and passwords outside the repository.
4. Push the corresponding source and tag the exact commit **`v2.9.3-crit.3+200055`**. Create a [GitHub release](https://github.com/snigglaberry/crit-android/releases/new) on that tag. Use the description for Markdown release notes, attach the signed APKs and publish a regular release. No separate update manifest or API key is required.

| Target | Release APK | Optional debug APK |
| --- | --- | --- |
| ARM64 | `CritLauncher-2.9.3-crit.3-arm64-v8a.apk` | `CritLauncher-Debug-2.9.3-crit.3-arm64-v8a.apk` |
| x86_64 | `CritLauncher-2.9.3-crit.3-x86_64.apk` | `CritLauncher-Debug-2.9.3-crit.3-x86_64.apk` |
| Universal | `CritLauncher-2.9.3-crit.3.apk` | `CritLauncher-Debug-2.9.3-crit.3.apk` |

Filenames are case-sensitive and omit `v` and the build number. The updater also recognizes `armeabi-v7a` and `x86` suffixes and the local debug names `CritLauncher-arm64-v8a-debug.apk` and `CritLauncher-x86_64-debug.apk`.

The updater checks the first 100 GitHub releases, skips drafts, pre-releases and malformed tags, and offers the highest compatible code above the installed code. Production (`xyz.critlauncher.android`) and debug (`xyz.critlauncher.android.debug`) are separate installs with independent updates.

**Production signing certificate SHA-256:** `DC:C1:FB:6B:AD:A4:57:BB:04:1C:83:1A:F9:37:0D:27:96:BE:36:31:8C:15:32:51:B1:52:24:A7:75:03:A0:9C`

## License and credits

Crit Launcher is maintained by [chez](https://github.com/snigglaberry). Copyright © 2025–2026 MovTery and contributors for the original Zalith Launcher 2 code. See the [GPL-3.0 license](LICENSE), [additional terms and third-party notices](README_EN_US.md#license). Distributions must preserve copyright notices and provide corresponding source. This fork excludes Zalith’s proprietary legal documents.
