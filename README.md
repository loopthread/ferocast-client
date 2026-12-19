# Ferocast Client

[![Loopthread activity](https://loopthread.dev/api/badge.svg)](https://loopthread.dev/)

Cross-platform clients for a Ferocast media server. Browse your library, search TMDB, link and manage torrents, and stream video from Android, Android TV, desktop, or iOS.

## Apps

| App | Platform | Playback |
| --- | --- | --- |
| Ferocast Client | Android phone/tablet | In-app, Media3/ExoPlayer |
| Ferocast TV | Android TV | In-app, Media3, remote-friendly |
| Ferocast Client | Windows, macOS, Linux | In-app, libmpv |
| Ferocast Client | iOS | In-app, AVPlayer (supported formats) |

Android and Android TV require Android 7.0 (API 24) or later. iOS requires iOS 18.2 or later.

## Install

Download from the [releases page](https://github.com/loopthread/ferocast-client/releases) — choose the file for your platform:

- Android: `ferocast-client-<version>-android.apk`
- Android TV: `ferocast-tv-<version>-android.apk`
- Windows: `ferocast-client-<version>-windows-amd64.msi`
- Linux: `ferocast-client-<version>-linux-x86_64.AppImage` or `ferocast-client-<version>-linux-x86_64.tar.gz`
- macOS: `ferocast-client-<version>-macos-arm64.dmg`
- iOS: `ferocast-client-<version>-ios.ipa`

The IPA is unsigned; use a sideloading tool such as Sideloadly or AltStore to re-sign it with your Apple ID.

The releases page also carries a moving `unstable` prerelease built from `main`, with the same files named for its stamped version.

## Features

- Sign in to your server, or create an account when the server allows sign-up.
- Dashboard, media library, and TMDB search.
- Torrent list with transfer stats; detail view with files, metadata editing, and deletion.
- Link torrents from a media title, search configured Torznab indexers, and unlink or remove titles.
- In-app playback with subtitles on Android, Android TV, iOS, and desktop; TV adds D-pad controls and audio/subtitle track selection.
- Resume playback from your last saved position; progress is synced back to the server.
- Theme selection on phone, desktop, and iOS. TV always uses Ferocast Dark.
- Admin settings for sign-ups, proxy, HTTPS, cache, TMDB, Torznab indexers, and users.
- Built-in update checks: Android/TV download and install the APK, desktop downloads the installer, iOS opens the releases page.

## Getting started

1. Start your Ferocast server and note its address.
2. Launch the client. On the sign-in screen, enter the full server URL, including the scheme, for example `http://192.168.1.20:8090` or `https://media.example.com`. The default is `http://127.0.0.1:8090`.
3. Sign in, or use **Sign up** if the server permits registrations.
4. To point at another server later, open **Settings → Change server**. Changing servers signs you out first.

## Platform notes

- **Android TV:** navigate with the D-pad. Text fields enter edit mode when you press the center button. The theme is fixed to Ferocast Dark.
- **Desktop:** in-app playback uses libmpv, with keyboard shortcuts (Space to play/pause, arrow keys to seek and change volume, M to mute) and fullscreen. **Open externally** remains available and creates a short-lived stream link; open it or copy it into an external player. On Linux, playback also needs `libass` and `libplacebo` installed by the distribution.
- **iOS:** in-app playback covers MP4/M4V/MOV files, HLS playlists (`.m3u8`/`.m3u`), and TS/M2TS files; other files show **Open externally** instead of in-app play. In-app updates are not available; the update card opens the releases page.
- **Updates:** the client checks the public GitHub Releases for `loopthread/ferocast-client`. Use the card in **Settings**, or wait for the launch check.

## Building from source

Build, test, release, and project-layout details for contributors are in [AGENTS.md](AGENTS.md).

## License

MIT — see [LICENSE](LICENSE).
