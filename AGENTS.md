# Ferocast Client

Kotlin Multiplatform + Compose Multiplatform client for a Ferocast server, shipped as four apps: Android phone, Android TV, desktop JVM, and iOS. User docs live in `README.md`; build, test, and release details for contributors live here.

## Workflow

- `main` is protected: work on a branch and land through a pull request; do not push to `main` directly.
- Use Conventional Commits for commits and PR titles (`fix: ...`, `docs: ...`). The required `pr-title` check enforces the PR title, and release-please parses commit types to compute the next version and changelog.
- Several workflows are reusable ones from `loopthread/workflows` (referenced at `@main`): PR title, the docs-only `code-changed` gate, release-please, and publishing. Fix shared-workflow failures over there; this repo only passes inputs.

## Build and test

Use `bash ./gradlew` on macOS/Linux and `.\gradlew.bat` on Windows. Prefer `bash`, not `./gradlew`: `gradlew` is committed without the executable bit, which is why CI and the Xcode build phase both run `bash ./gradlew`.

- JDK 21 is pinned in `gradle/gradle-daemon-jvm.properties` and auto-provisioned via foojay, but the wrapper still needs some Java on `JAVA_HOME`/PATH to bootstrap.
- Minimum versions: Android API 24 (`android-minSdk` in `gradle/libs.versions.toml`, feeding `shared`, phone, and TV) and iOS 18.2 (`IPHONEOS_DEPLOYMENT_TARGET` in `iosApp/iosApp.xcodeproj/project.pbxproj`, set in both configurations).
- `bash ./gradlew :shared:jvmTest` — the only automated test suite. It runs `commonTest` + `jvmTest`, including Compose UI tests. CI wraps it in `xvfb-run` on Linux.
- Single test: `bash ./gradlew :shared:jvmTest --tests "io.github.loopthread.ferocastclient.util.UtilsTest"` (quote the pattern so the shell does not expand it).
- Android builds: `:androidApp:assembleDebug`, `:tvApp:assembleDebug` (install with the matching `installDebug`). Android builds need an SDK configured (`sdk.dir` in `local.properties`, or `ANDROID_HOME`).
- Desktop run: `:desktopApp:run`. Installers: `:desktopApp:packageAppImage`, `:desktopApp:packageMsi`, `:desktopApp:packageDmg`. CI builds each installer on a native runner (Linux, Windows, `macos-15` arm64); locally, pass `-Pferocast.packagingJdkHome=...` to pin a same-architecture JDK for jlink/jpackage. The Linux AppImage and binary tarball are produced from the distributable by `scripts/package-linux.sh` (needs `appimagetool`).
- Desktop native playback libraries: `scripts/build-native-libmpv.sh` builds an LGPL libmpv + FFmpeg bundle into `_work/native/<platform>/` (needs a C toolchain; it provisions meson/ninja). Pass `-Pferocast.nativeLibmpvDir=_work/native/<platform>` to Gradle to stage it into `desktopApp` resources. Without it, desktop playback needs a system libmpv or `FEROCAST_MPV_LIBRARY`.
- iOS: open `iosApp/iosApp.xcodeproj` on macOS; its build phase runs `:shared:embedAndSignAppleFrameworkForXcode`. A shared `iosApp` scheme is checked in, so `xcodebuild -scheme iosApp` works. Targets are `iosArm64` and `iosSimulatorArm64` only (no Intel simulator). Set `TEAM_ID` in `iosApp/Configuration/Config.xcconfig` to sign.

No ktlint, detekt, or formatter is configured; follow Kotlin official style (`kotlin.code.style=official`).

## Architecture

- `shared/src/commonMain` holds the Compose screens, viewmodels, navigation, API client, and updater. The platform modules (`androidApp`, `tvApp`, `desktopApp`, `iosApp`) are thin launchers.
- Each launcher creates `AppContainer(TokenStorage())` and calls `FerocastApp(container, PlatformUiConfig(...))` (iOS keeps one lazy singleton container). Playback UI is injected through the `legacyContent` slot, which keeps Media3 (Android/TV), AVPlayer (iOS), and libmpv (desktop) platform-specific. `isTv = true` also forces Ferocast Dark in `FerocastApp`, whatever theme is stored.
- Desktop in-app playback lives in `desktopApp` (`ui/DesktopPlayerScreen.kt`, `player/LibMpv.kt`, `player/LibMpvPlayer.kt`, `player/NativeBundle.kt`). The player is a thin JNA binding to libmpv using the software render API (`rgb0` into a Compose `ImageBitmap`), with controls, keyboard shortcuts, fullscreen, Compose-rendered server subtitles, resume/progress sync, and torrent stats. libmpv must be an LGPL build (`-Dgpl=false` plus FFmpeg without `--enable-gpl`/`--enable-nonfree`) to keep the app MIT; `scripts/build-native-libmpv.sh` produces one. The native bundle ships as classpath resources (`native/<platform>/manifest.txt`), is extracted under `~/.ferocast/native/`, and its sibling libraries are preloaded before libmpv. `FEROCAST_MPV_LIBRARY` / system property `ferocast.mpv.library` overrides the bundle, then the system loader is tried. The software renderer is CPU-heavy; move to OpenGL rendering if needed.
- iOS hosting is split: the SwiftUI scene in `iosApp` only hosts `MainViewController()` from `shared/src/iosMain`, which provides the iOS back dispatcher and document-picker host via `CompositionLocalProvider` and installs the back gesture. Keep that wiring when touching the iOS root.
- `AppContainer` is the service locator: Ktor `FerocastApi`, token/server-URL/session state, playback progress. Default server URL is `http://127.0.0.1:8090`. Android permits cleartext traffic and iOS allows arbitrary loads, both for local/LAN servers.
- Platform capabilities use `expect`/`actual` in `shared/src/{androidMain,iosMain,jvmMain}` (storage, updater, `openUrl`, `PlatformBackHandler`, system bars, file picker). A new `expect` needs actuals for all three targets.
- Android actuals depend on `AppContextHolder.context`, which both `MainActivity`s set before `setContent`. Without it, Android storage silently no-ops and the updater reports version `0.0.0`; set it in any new Android entry point, preview, or test harness.
- `PlayerScreen.kt` is duplicated in `androidApp` and `tvApp` and has diverged: the TV version adds D-pad/focus handling and track selection (and is far larger). Update both deliberately.
- `AppDestination.Player` intentionally carries only `hash` + `fileIndex`, never a token-bearing stream URL; resolve `api.streamUrl(...)` at render time.

## Icons and store art

- The icon kit in `loopthread/ferocast` (`icons/`) is the source of truth; the launcher PNGs, TV banner, iOS icon, and desktop icons here are rasterized from it. Regenerate rather than edit them, and keep new variants out of this repo. The one exception is `icons/icon.svg` at this repo's root: a byte-for-byte mirror of the kit's `icon.svg` at the policy-required path for consumers that look there (the Loopthread website). When the kit's master changes, re-copy it rather than editing the mirror.
- `icon-full.svg` is the full-bleed native master, `icon.svg` the rounded desktop icon, `banner.svg` the 16:9 TV banner.
- Android launchers live at `mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher.png` (plus `ic_launcher_round.png`) in both `androidApp` and `tvApp`, 48 px (mdpi) up to 192 px (xxxhdpi). TV banners are `banner.png` in the same `tvApp` directories: mdpi 160 × 90, hdpi 240 × 135, xhdpi 320 × 180, xxhdpi 480 × 270, xxxhdpi 640 × 360; `tvApp`'s manifest points at `@mipmap/banner`.
- The adaptive icons are vectors, not rasters: `mipmap-anydpi-v26/ic_launcher{,_round}.xml` compose `drawable/ic_launcher_background.xml` + `drawable-v24/ic_launcher_foreground.xml`. Edit the XML for adaptive layers instead of regenerating PNGs.
- Render with `rsvg-convert -w <width> -h <height> icons/<file>.svg -o <target>`. iOS `iosApp/iosApp/Assets.xcassets/AppIcon.appiconset/app-icon-1024.png` comes from `icon-full.svg` at 1024 px. `desktopApp` ships `ferocast-icon.png` (512 px, from `icon.svg`) plus `ferocast-icon.ico` (rounded-corner frames) and `ferocast-icon.icns` (full-bleed frames) alongside it in `desktopApp/src/main/resources/`.

## Tests

- Viewmodel tests use Ktor `MockEngine` via `testContainer(...)` (`shared/src/jvmTest/.../TestAppContainer.kt`).
- Coroutine tests use `runMainTest` (`MainDispatcherRule.kt`) to install `Dispatchers.Main`.
- Put cross-platform tests in `commonTest`; put JVM/Compose-UI tests in `jvmTest`.
- `UiFlowScreenshotTest` drives the real app against a fixture server at desktop, phone, and TV sizes and writes PNGs to `shared/build/ui-screenshots` for visual review. It is excluded from `jvmTest` unless you opt in: run `bash ./gradlew :shared:jvmTest -Pferocast.uiScreenshots=true --tests '*UiFlowScreenshotTest*'` (or set `FEROCAST_UI_SCREENSHOTS=true`).

## API contract

- `contract/openapi.json` is a vendored copy of the server's OpenAPI document; `contract/SOURCE.md` records the pinned ref and API version. Update it with `bash scripts/update-contract.sh <tag-or-commit>` and review the JSON diff like any other API change.
- `ApiContract.SUPPORTED_MAJOR` (in `shared/src/commonMain/.../data/api/ApiContract.kt`) must match `info.version` in the pinned contract. `ApiContractTest` fails when they diverge.
- Login, signup, and session restore read `GET /health` and refuse a server whose `api_version` major differs. The result is cached per server URL for the process, so later sign-ins in the same process do not re-read `/health`. A missing `api_version` is treated as a legacy server and stays compatible.
- `ApiContractTest` (JVM) parses the pinned spec and fails when a client call has no matching `(method, path)` operation, when a public `FerocastApi` suspend method is not exercised, or when a hand-written DTO field is absent from the spec. Run it with `:shared:jvmTest --tests '*Contract*'`. When you add a `FerocastApi` method, also register it in `exerciseEveryNetworkMethod` + `exercisedMethodNames` (URL builders in `urlBuilderMethodNames`, DTOs in `contractModels()`) or the test fails by design.
- The root `client-api-contract.md` is the original handoff plan for this work and is already implemented; treat it as history, not instructions (its generated-client phase was never adopted).

## CI and releases

- `ci.yml` runs `:shared:jvmTest` on pushes to `main` and on pull requests, plus a dedicated `contract` job (`--tests '*Contract*'`) and a `native` job that builds the Linux LGPL libmpv bundle. All are gated by the shared `code-changed` action, so docs-only changes skip them — a skipped check is not a pass. The aggregate `ci` job (needs all three, `if: always()`, fails only on failure/cancelled) is a required branch-protection check alongside `pr-title`, so docs-only skips still report a passing `ci`.
- `release.yml` also runs on pushes to `main` (code changes only, for the `unstable` build) as well as on `v*` tags. It refuses to build a tagged release unless the tag matches `ferocast.version` plus `MARKETING_VERSION`, the tag is SemVer, and `ferocast.versionCode` matches `CURRENT_PROJECT_VERSION` in `iosApp/Configuration/Config.xcconfig`.
- The desktop release jobs build the native libmpv bundle on each runner (apt packages on Linux, Homebrew on macOS, MSYS2 on Windows) and pass `-Pferocast.nativeLibmpvDir` to Gradle, so shipped desktop installers include in-app playback.
- Tag builds produce: phone APK, TV APK, Windows MSI, Linux AppImage + binary tarball (x86_64), macOS arm64 DMG, and an unsigned device IPA. Exception to release-contract §8: the Linux arm64 AppImage and tarball are omitted (both together) because no arm64 Linux packaging runner/JDK slice is available. The `publish` job delegates to the shared `publish` workflow (`loopthread/workflows`) with `app: ferocast-client`, the channel, the version, and `artifact-pattern: "release-*"`. On `main`, the same assets are stamped `<base>-unstable.<YYYYMMDD>.<short-sha>` (passed to Gradle as `-Pferocast.version` overrides, not committed) and published to the moving `unstable` prerelease.
- The IPA is unsigned so Sideloadly/AltStore can re-sign it; it is not directly installable as-is.
- Release asset names are load-bearing and exact (release-contract §3/§8): the in-app updaters read `manifest.json` and select by exact name — `ferocast-client-<v>-android.apk` vs `ferocast-tv-<v>-android.apk`, `ferocast-client-<v>-windows-amd64.msi`, `-macos-arm64.dmg`, `-linux-x86_64.AppImage` — verifying the manifest sha256 and size before installing. Renaming assets silently breaks in-app updates.

## Versioning

- Versions are managed by release-please, not by hand: merging its release PR bumps `ferocast.version` and `MARKETING_VERSION` (between the `x-release-please` markers), plus `version.txt`, `.release-please-manifest.json`, and `CHANGELOG.md`. It does not publish anything — push the plain `vX.Y.Z` tag manually (`include-component-in-tag: false`) to trigger the release build.
- Bump the build numbers yourself, together, before tagging: `ferocast.versionCode` in `gradle.properties` and `CURRENT_PROJECT_VERSION` in `iosApp/Configuration/Config.xcconfig` must stay equal (release-please does not touch either), and the tag build fails if they diverge.
- `ferocast.version`/`ferocast.versionCode` feed every app and desktop package. Installer metadata keeps only the numeric core (`MAJOR.MINOR.PATCH`) for MSI/DMG/AppImage.
- `JvmBuildConfig.kt` is generated from `shared/src/jvmMain/templates/JvmBuildConfig.kt.template`; edit the template, not generated files.
- Android release signing activates only when all four `FEROCAST_KEYSTORE_PATH`, `FEROCAST_KEYSTORE_PASSWORD`, `FEROCAST_KEY_ALIAS`, `FEROCAST_KEY_PASSWORD` env vars are set; otherwise local release builds are unsigned. In CI, `release.yml` validates the `ANDROID_KEYSTORE_BASE64`/`ANDROID_KEYSTORE_PASSWORD`/`ANDROID_KEY_ALIAS`/`ANDROID_KEY_PASSWORD` secrets, decodes the keystore, and exports the `FEROCAST_*` vars — a missing secret fails the Android job before the build.
- The macOS bundle version is intentionally pinned to `1.0.0` in `desktopApp/build.gradle.kts` because jpackage rejects 0.x versions; `packageBuildVersion` carries `ferocast.versionCode` so upgrades still work. Do not "fix" it to the real version.
- The updater reads the GitHub Releases API for `loopthread/ferocast-client` (unauthenticated, subject to GitHub rate limits — 403/429 surface as a temporary failure) and selects the highest stable SemVer tag, ignoring drafts, prereleases, and prerelease versions. Android/TV download the matched APK, verify size and any SHA-256 digest, and install via `FileProvider`; desktop downloads the installer selected by extension + architecture, verifies it the same way, and launches it. iOS cannot self-update: its `installUpdate` is a no-op and the update UI opens the releases page instead.
