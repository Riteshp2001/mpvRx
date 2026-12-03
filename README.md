# KodiRx

KodiRx is the Kodi playback branch of [mpvRx](https://github.com/Riteshp2001/mpvRx). It retains
the app's media browser, server integrations, and player layout and uses
[KodiLibAndroid 1.0.0](https://github.com/Riteshp2001/kodilibandroid/releases/tag/v1.0.0) for playback.
It is not affiliated with or endorsed by the XBMC Foundation.

## Build

Use the Android SDK and NDK requested by Gradle, with JDK 17 or newer. From the `kodi`
branch on Windows:

```powershell
.\gradlew.bat :app:assembleStandardDebug
```

For an unsigned release build, use `:app:assembleStandardRelease`. Gradle downloads the patched
Kodi AAR from the pinned release and checks its SHA-256 digest. The APK contains Kodi for
`arm64-v8a`, `armeabi-v7a`, and `x86`; there is no `x86_64` Kodi binary.

For an installable release, use the **KodiRx-release-signed** artifact from a successful KodiRx
APK build on `kodi` in GitHub Actions. It contains `KodiRx-release.apk` and its SHA-256 checksum.
The workflow uses the repository's existing release key on trusted branch builds and verifies the
signature and package ID before uploading. Pull request APKs are unsigned.

The release application ID is `com.gyrolet.kodirx`; the debug build adds `.debug`. KodiRx installs
alongside mpvRx and has separate settings, databases, and file grants. It does not use the mpvRx
updater or publish to the mpvRx release feed.

The default launcher and splash use Kodi's familiar sky blue (`#17B2E7`) on the app's own
play mark, rather than copying the official Kodi icon.

## Playback differences

Kodi runs headless in the app's `:kodi` process and renders into the existing player layout.
Use local media or direct stream links. Sites that need yt-dlp extraction should be downloaded
first; Kodi does not use mpv's playback hook. mpv configuration files, Lua commands, and custom
mpv shader packs are not supported. Kodi can render through OpenGL ES or directly through
MediaCodec; it does not offer a Vulkan renderer.

On a physical device, check a local file, an Android document-picker URI, and a direct stream.
Verify that seeking, resume, embedded audio and subtitle selection, and rotation keep working.
The first open can take longer while Kodi extracts its assets.

## Licenses

The app remains under [AGPL-3.0-or-later](LICENSE). The KodiLibAndroid wrapper is MIT-licensed;
the AAR includes Kodi (GPL-2.0-or-later) and third-party components under their own licenses.
The shipped `assets/kodi/LICENSE.md` and `assets/kodi/SOURCES.txt` identify those components and
the corresponding Kodi sources and patches. Retain those notices when redistributing the APK.
