# Schnecke Music

A standalone music player for Wear OS, built from the WearTube project. It
runs directly on the watch and does not require a companion phone app.

Designed for round and square Wear OS displays, including Galaxy Watch devices.

## Features

- **YouTube Music catalogue** — searches songs through the YouTube Music
  WEB_REMIX client and uses the Music home surface.
- **Song search and playback** — watch keyboard or voice input, Music search
  suggestions, audio-first playback, background audio through Media3, system
  media controls, and a persistent mini player. Stream resolution uses the
  original WearTube Android/iOS player-client order.
- **Google account sign-in** — link a YouTube account using WearTube's original
  TV device-code flow. The watch displays a short code; approve it in a browser
  without entering a password on the watch.
- **Account library** — view the linked account's subscription feed, subscribed
  channels, recommendations, and playlists through the original TVHTML5
  InnerTube account endpoints.
- **Offline MP3 library** — import an audio file stored on the watch or
  available through the Android file picker. Non-MP3 audio is decoded and
  converted locally to MP3 at 192 kbit/s, then copied to private app storage.
  Existing MP3 files are copied without re-encoding to avoid quality loss.
- **Personal library** — local watch-later list, listening history, and saved
  playlists.

### Google TV-code sign-in setup

The sign-in implementation follows the original WearTube TV device-code
protocol and uses a client ID and client secret supplied at build time. Do not
commit OAuth client secrets into source files.

For a local Gradle build, add these entries to your user-level
~/.gradle/gradle.properties:

~~~properties
ytOAuthClientId=YOUR_GOOGLE_OAUTH_CLIENT_ID
ytOAuthClientSecret=YOUR_GOOGLE_OAUTH_CLIENT_SECRET
~~~

For GitHub Actions builds, add repository Actions secrets named
YT_OAUTH_CLIENT_ID and YT_OAUTH_CLIENT_SECRET under
**Settings → Secrets and variables → Actions**. The build workflows read
those secrets automatically. Without these values, the app still builds, but
the account screen explains that OAuth setup is required and cannot issue a
working code.

### Offline MP3 conversion

Offline conversion processes audio files selected by the user from local
storage or a document provider. The converted MP3 is stored inside the app's
private storage and plays without a network connection.

To keep conversion suitable for a Wear OS watch, the current importer limits
source files to 64 MB and decoded PCM to 96 MB. Multichannel audio is downmixed
to stereo; unsupported sample rates are resampled to 44.1 kHz. MP3 encoding
uses 192 kbit/s.

YouTube Music Premium downloads are protected and remain inside the official
YouTube Music app. Schnecke Music does not download, decrypt, rip, or bypass
those protected streams, and does not convert YouTube Music catalogue streams
to MP3. Only audio files the user is authorised to store locally can be
imported.

## Releases

Schnecke Music APK builds are published on this repository's GitHub Releases
page. Check the release notes for the current version and build type; debug
APKs are intended for direct testing and are not Play Store production-signed
packages.

## Install on Wear OS

The APK can be installed over wireless debugging:

~~~sh
adb connect <watch-ip>:<port>
adb install Schnecke-Music.apk
~~~

On the watch, enable **Settings → Developer options → Wireless debugging** and
use the IP address and port displayed there.

## Build

The repository includes GitHub Actions workflows for building a debug APK
and publishing a pre-release. Open the **Actions** tab, choose
**Build Schnecke Music APK**, and download the artifact after the workflow
completes.

The project uses Android Gradle Plugin 9.3.1, Kotlin Compose plugin 2.5.0,
Gradle 9.5.0, JDK 17, and Android SDK Platform 37.1.

For a local build with Android SDK components installed:

~~~sh
gradle --no-daemon :app:assembleDebug
~~~

The APK is written to:

~~~text
app/build/outputs/apk/debug/app-debug.apk
~~~

## Technical notes

The app uses the YouTube Music WEB_REMIX client for catalogue, search, browse,
suggestions, and Music next-page data. The media player uses Media3/ExoPlayer
and the original WearTube ranged-stream resolver with its upstream Android/iOS
player clients. TV account tokens are used only for TVHTML5 account feeds and
are not attached to anonymous player or media-stream requests. YouTube Music's
unofficial internal endpoints can change without notice.

Schnecke Music is an unofficial independent client. It is not affiliated with,
endorsed by, or supported by YouTube or Google.

## Credits and license

This repository is a fork of [channelramble/WearTube](https://github.com/channelramble/WearTube).
The existing Wear OS UI, playback service, and stream-handling foundation were
adapted for a music-focused experience.

MP3 conversion uses [KiteAudio / AudioKodec](https://github.com/yuroyami/KiteAudio),
licensed under Apache 2.0 with BSD 3-Clause licensed components as noted by
its project. The app project itself is MIT — see LICENSE.
