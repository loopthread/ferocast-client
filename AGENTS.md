# Ferocast Client

Kotlin Multiplatform + Compose Multiplatform client for a Ferocast server, shipped as four apps: Android phone, Android TV, desktop JVM, and iOS. User docs live in `README.md`; CI is in `.github/workflows`.

## Build and test

Commands below use `.\gradlew.bat` (Windows); use `./gradlew` on macOS/Linux. JDK 21 is pinned in `gradle/gradle-daemon-jvm.properties` (auto-provisioned via foojay). Gradle 9.9.3, configuration cache on, `org.gradle.workers.max=1`.

- `.\gradlew.bat :shared:jvmTest` — the only automated test suite. Runs `commonTest` + `jvmTest`, including Compose UI tests. CI wraps it in `xvfb-run` on Linux.
- Single test: `.\gradlew.bat :shared:jvmTest --tests "io.github.loopthread.ferocastclient.util.UtilsTest"`.
- Android builds: `:androidApp:assembleDebug`, `:tvApp:assembleDebug` (install with the matching `installDebug`; `local.properties` must point at an SDK).
- Desktop run: `:desktopApp:run`. Installers: `:desktopApp:packageDeb`, `:packageMsi`, `:packageDmg`. Pass `-Pferocast.packagingJdkHome=...` to pin the JDK used by jlink/jpackage (needed for per-architecture macOS slices).
- iOS: open `iosApp/iosApp.xcodeproj` on macOS; its build phase runs `:shared:embedAndSignAppleFrameworkForXcode`. A shared `iosApp` scheme is checked in, so `xcodebuild -scheme iosApp` works. Targets are `iosArm64` and `iosSimulatorArm64` only (no Intel simulator). Set `TEAM_ID` in `iosApp/Configuration/Config.xcconfig` to sign.

No ktlint, detekt, or formatter is configured; follow Kotlin official style.

## Architecture

- `shared/src/commonMain` contains all Compose screens, viewmodels, navigation, API client, and updater. Platform modules are thin launchers.
- Each launcher creates `AppContainer(TokenStorage())` and calls `FerocastApp(container, PlatformUiConfig(...))`. Playback UI is injected through the `legacyContent` slot, which is how Media3 (Android/TV) and AVPlayer (iOS) stay platform-specific. Desktop leaves `supportsInAppPlayback = false`, so Player shows `UnmigratedScreen`.
- `AppContainer` is the service locator: Ktor `FerocastApi`, token/server-URL/session state, playback progress. Default server URL is `http://127.0.0.1:8090`; Android permits cleartext traffic for it.
- Platform capabilities use `expect`/`actual` in `shared/src/{androidMain,iosMain,jvmMain}` (storage, updater, `openUrl`, `PlatformBackHandler`, system bars, file picker). A new `expect` needs actuals for all three targets.
- `PlayerScreen.kt` is duplicated in `androidApp` and `tvApp` and has diverged: the TV version adds D-pad/focus handling and track selection. Update both deliberately.
- `AppDestination.Player` intentionally carries only `hash` + `fileIndex`, never a token-bearing stream URL; resolve `api.streamUrl(...)` at render time.

## Icons and store art

- The icon kit in `loopthread/ferocast` (`icons/`) is the source of truth; the launcher PNGs, TV banner, iOS icon and desktop icon here are rasterized from it. Regenerate rather than edit them, and keep new variants out of this repo.
- `icon-full.svg` is the full-bleed native master, `icon.svg` the rounded desktop icon, `banner.svg` the 16:9 TV banner.
- Android launchers are 48/72/96/144/192 px for mdpi through xxxhdpi. TV banners are mdpi 160 × 90, hdpi 240 × 135, xhdpi 320 × 180, xxhdpi 480 × 270 and xxxhdpi 640 × 360; `tvApp`'s manifest already points at `@mipmap/banner`.
- Render with `rsvg-convert -w <width> -h <height> icons/<file>.svg -o <target>`. iOS `app-icon-1024.png` comes from `icon-full.svg` at 1024 px; `desktopApp` ships `ferocast-icon.png` (512 px, `icon.svg`) plus the `.ico`/`.icns` derived from it.

## Tests

- Viewmodel tests use Ktor `MockEngine` via `testContainer(...)` (`shared/src/jvmTest/.../TestAppContainer.kt`).
- Coroutine tests use `runMainTest` (`MainDispatcherRule.kt`) to install `Dispatchers.Main`.
- Put cross-platform tests in `commonTest`; put JVM/Compose-UI tests in `jvmTest`.
- `UiFlowScreenshotTest` drives the real app against a fixture server at desktop, phone, and TV sizes and writes PNGs to `shared/build/ui-screenshots` for visual review. It is excluded from `jvmTest` unless you opt in: run `.\gradlew.bat :shared:jvmTest -Pferocast.uiScreenshots=true --tests '*UiFlowScreenshotTest*'`.

## API contract

- `contract/openapi.json` is a vendored copy of the server's OpenAPI document; `contract/SOURCE.md` records the pinned ref and API version. Update it with `bash scripts/update-contract.sh <tag-or-commit>` and review the JSON diff like any other API change.
- `ApiContract.SUPPORTED_MAJOR` (in `shared/src/commonMain/.../data/api/ApiContract.kt`) must match `info.version` in the pinned contract. `ApiContractTest` fails when they diverge.
- Login, signup, and session restore read `GET /health` and refuse a server whose `api_version` major differs. A missing `api_version` is treated as a legacy server and stays compatible.
- `ApiContractTest` (JVM) parses the pinned spec and fails when a client call has no matching `(method, path)` operation, when a public `FerocastApi` suspend method is not exercised, or when a hand-written DTO field is absent from the spec. Run it with `:shared:jvmTest --tests '*Contract*'`.
- `.github/workflows/ci.yml` has a dedicated `contract` job for those checks. Make it a required status check once stable.

## CI and releases

- `ci.yml` runs `:shared:jvmTest` on pushes to `main` and on pull requests.
- `release.yml` runs on `v*` tags and refuses to build unless the tag matches `ferocast.version` plus `MARKETING_VERSION`, and `ferocast.versionCode` matches `CURRENT_PROJECT_VERSION` in `iosApp/Configuration/Config.xcconfig`.
- Tag builds produce: phone APK, TV APK, Windows MSI, Linux DEB, macOS DMG for arm64 and x64, and an unsigned device IPA. A final job creates the GitHub Release and uploads all assets.
- Android signing secrets: `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`. The build fails if any is missing.
- The IPA is unsigned so Sideloadly/AltStore can re-sign it; it is not directly installable as-is.
- Release asset names are load-bearing: the phone matcher takes APKs without "tv", the TV matcher requires "tv", and desktop installers use `.msi`/`.dmg`/`.deb` with an architecture suffix.

## Versioning

- `ferocast.version` and `ferocast.versionCode` in `gradle.properties` feed every app and desktop package. Bump both together, and keep `MARKETING_VERSION` (plus `CURRENT_PROJECT_VERSION`) in `iosApp/Configuration/Config.xcconfig` in sync.
- `JvmBuildConfig.kt` is generated from `shared/src/jvmMain/templates/JvmBuildConfig.kt.template`; edit the template, not generated files.
- Android release signing activates only when all four `FEROCAST_KEYSTORE_PATH`, `FEROCAST_KEYSTORE_PASSWORD`, `FEROCAST_KEY_ALIAS`, `FEROCAST_KEY_PASSWORD` env vars are set; otherwise local release builds are unsigned.
- The macOS bundle version is intentionally pinned to `1.0.0` in `desktopApp/build.gradle.kts` because jpackage rejects 0.x versions.
- The updater reads the GitHub Releases API for `loopthread/ferocast-client` (unauthenticated, subject to GitHub rate limits) and selects the highest stable SemVer tag.
