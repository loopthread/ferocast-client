# Ferocast Client

Cross-platform clients for a Ferocast media server. Browse your library, search TMDB, link and manage torrents, and stream video from Android, Android TV, desktop, or iOS.

The apps share one Kotlin Multiplatform + Compose Multiplatform codebase; only playback and platform integration are native.

## Apps

| App | Platform | Playback |
| --- | --- | --- |
| Ferocast Client | Android phone/tablet | In-app, Media3/ExoPlayer |
| Ferocast TV | Android TV | In-app, Media3, remote-friendly |
| Ferocast Client | Windows, macOS, Linux | Hands off to your external player/browser |
| Ferocast Client | iOS | In-app, AVPlayer |

Download installers and the iOS IPA from the [releases page](https://github.com/loopthread/ferocast-client/releases). The IPA is unsigned; use a sideloading tool such as Sideloadly or AltStore to re-sign it with your Apple ID.

## Features

- Sign in to your server, or create an account when the server allows sign-up.
- Dashboard, media library, and TMDB search.
- Torrent list with transfer stats; detail view with files, metadata editing, and deletion.
- Link torrents from a media title, search configured Torznab indexers, and unlink or remove titles.
- In-app playback with subtitles on Android, Android TV, and iOS; TV adds D-pad controls and audio/subtitle track selection.
- Resume playback from your last saved position; progress is synced back to the server.
- Theme selection on phone, desktop, and iOS. TV always uses Ferocast Dark.
- Admin settings for sign-ups, proxy, HTTPS, TMDB, Torznab indexers, and users.
- Built-in update checks: Android/TV download and install the APK, desktop downloads the installer, iOS opens the releases page.

## Getting started

1. Start your Ferocast server and note its address.
2. Launch the client. On the sign-in screen, enter the full server URL, including the scheme, for example `http://192.168.1.20:8090` or `https://media.example.com`. The default is `http://127.0.0.1:8090`.
3. Sign in, or use **Sign up** if the server permits registrations.
4. To point at another server later, open **Settings → Change server**. Changing servers signs you out first.

## Platform notes

- **Android TV:** navigate with the D-pad. Text fields enter edit mode when you press the center button. The theme is fixed to Ferocast Dark.
- **Desktop:** in-app playback is not available. Use **Open externally** to hand a stream to your default browser or media player.
- **iOS:** formats AVPlayer cannot handle show **Open externally** instead of in-app play. In-app updates are not available; the update card opens the releases page.
- **Updates:** the client checks the public GitHub Releases for `loopthread/ferocast-client`. Use the card in **Settings**, or wait for the launch check.

## Build from source

Requirements:

- JDK 21 (the Gradle daemon JVM is pinned and can be provisioned automatically).
- Android SDK for the Android and TV apps (set `sdk.dir` in `local.properties` or `ANDROID_HOME`).
- macOS with Xcode for the iOS app (deployment target 18.2).
- WiX Toolset for Windows MSI packaging, and `fakeroot` for Linux DEB packaging.

Commands use `.\gradlew.bat` on Windows and `./gradlew` on macOS/Linux.

```bash
# Shared JVM test suite (common + JVM tests, including Compose UI tests)
./gradlew :shared:jvmTest

# Android
./gradlew :androidApp:assembleDebug
./gradlew :tvApp:assembleDebug

# Desktop
./gradlew :desktopApp:run
./gradlew :desktopApp:packageDeb   # Linux
./gradlew :desktopApp:packageMsi   # Windows
./gradlew :desktopApp:packageDmg   # macOS
```

For iOS, open `iosApp/iosApp.xcodeproj` in Xcode and run the `iosApp` scheme. The Xcode build phase invokes `:shared:embedAndSignAppleFrameworkForXcode` automatically; set `TEAM_ID` in `iosApp/Configuration/Config.xcconfig` to sign on a device.

Android release signing reads `FEROCAST_KEYSTORE_PATH`, `FEROCAST_KEYSTORE_PASSWORD`, `FEROCAST_KEY_ALIAS`, and `FEROCAST_KEY_PASSWORD` from the environment.

## Releasing

CI runs the shared test suite on pushes to `main` and pull requests. Releases are managed by `release-please`: merging its release PR only bumps versions. Publishing requires pushing the `vX.Y.Z` tag manually; the tag builds and publishes a GitHub Release through the shared `loopthread/workflows` workflow with:

- `ferocast-client-<version>-android.apk`
- `ferocast-tv-<version>-android.apk`
- `ferocast-client-<version>-windows-x64.msi`
- `ferocast-client-<version>-linux-x64.deb`
- `ferocast-client-<version>-macos-arm64.dmg`
- `ferocast-client-<version>-macos-x64.dmg`
- `ferocast-client-<version>-ios.ipa`

Every push to `main` that changes code also publishes a single moving `unstable` prerelease with the same artifacts, stamped `v<base>-unstable.<YYYYMMDD>.<short-sha>`.

Desktop packaging is host-OS specific, so the release workflow uses one runner per OS and two macOS runners for arm64 and x64.

Do not edit version files by hand: release-please updates `version.txt`, `ferocast.version` in `gradle.properties`, and `MARKETING_VERSION` in `iosApp/Configuration/Config.xcconfig`. `ferocast.versionCode` and `CURRENT_PROJECT_VERSION` are still bumped manually and must match each other.

Android releases require these repository secrets: `ANDROID_KEYSTORE_BASE64` (base64 of the `.jks`; `base64 -w 0 release.jks` on Linux, `base64 -i release.jks` on macOS), `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, and `ANDROID_KEY_PASSWORD`.

## Project layout

```text
.github/      CI and release workflows
androidApp/   Android phone app and Media3 player
tvApp/        Android TV app and D-pad Media3 player
desktopApp/   Desktop launcher and packaging
iosApp/       Xcode host for the shared Compose UI
shared/       Shared UI, viewmodels, API client, storage, updater
```

Contributor and agent guidance lives in [AGENTS.md](AGENTS.md).
