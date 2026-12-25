# WearTube Music

An independent music player for Wear OS, built from the WearTube project. It
runs directly on the watch and does not require a companion phone app.

Designed for round and square Wear OS displays, including Galaxy Watch devices.

## Features

- **YouTube Music catalogue** — searches songs through the YouTube Music
  WEB_REMIX client and uses the Music home surface.
- **Song search** — watch keyboard or voice input, Music search suggestions,
  and song-focused result parsing.
- **Music playback** — background audio through Media3, system media controls,
  watch-face media chip, audio-first playback, and a persistent mini player.
- **Local offline library** — import audio files from the watch into WearTube
  Music's private app storage and play them without an internet connection.
- **Personal library** — local watch-later list, listening history, playlists,
  and playback-position tracking where supported by the source.

### Offline mode limitations

Offline mode is for audio files that you own or are otherwise authorised to
store locally. Imported files are copied into the app's private storage.

YouTube Music Premium downloads are protected and remain inside the official
YouTube Music app. WearTube Music does not download, decrypt, rip, or bypass
those protected streams. To listen to a YouTube Music Premium download offline,
use the official YouTube Music app.

## Releases

WearTube Music APK builds are published on the repository's GitHub Releases
page. Version 0.2.0 is a Wear OS debug APK intended for direct testing; it is
not a Play Store production-signed package.

## Install on Wear OS

The APK can be installed over wireless debugging:

```bash
adb connect <watch-ip>:<port>
adb install WearTube-Music.apk
```

On the watch, enable **Settings → Developer options → Wireless debugging** and
use the IP address and port displayed there.

## Build

The repository includes a GitHub Actions workflow for building a debug APK.
Open the **Actions** tab, choose **Build WearTube Music APK**, and download the
`WearTube-Music-debug-apk` artifact after the workflow completes.

The project uses Android Gradle Plugin 9.3.1, Gradle 9.5.0, JDK 17, and Android
SDK Platform 37.1.

For a local build with Android SDK components installed:

```bash
gradle --no-daemon :app:assembleDebug
```

The APK is written to:

```
app/build/outputs/apk/debug/app-debug.apk
```

## Technical notes

The app uses the YouTube Music WEB_REMIX client for catalogue, search, browse,
suggestions, and Music next-page data. The media player uses Media3/ExoPlayer
and the existing stream resolver for online playback. YouTube Music's
unofficial internal endpoints can change without notice.

WearTube Music is an unofficial independent client. It is not affiliated with,
endorsed by, or supported by YouTube or Google.

## Credits and license

This repository is a fork of [channelramble/WearTube](https://github.com/channelramble/WearTube).
The existing Wear OS UI, playback service, and stream-handling foundation were
adapted for a music-focused experience.

MIT — see [LICENSE](LICENSE).
