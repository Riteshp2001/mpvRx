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
`arm64-v8a`, `armeabi-v7a`, and `x86`; there is no `x86_64` Kodi binary. The pinned Kodi
and C++ runtime libraries have 4 KB ELF segment alignment, so this build does not provide
native 16 KB page-size support.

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

Playback speed is adjustable from 0.76x to 2x, with or without pitch correction. KodiRx supports
one active subtitle track, including subtitles added from the document picker. The subtitle
settings panel maps to Kodi's subtitle style: font (fonts added to the app are installed for Kodi),
size and scale, bold and italic, text, border, shadow and background colours, outline, shadow,
box styles, position and overriding ASS styles. Kodi has no horizontal subtitle justification,
box corner radius, subtitle speed or second subtitle track.

Embedded audio selection, audio delay and volume above 100 % (Kodi's volume amplification) are
available. Adding a separate audio file and mpv audio effects are not. Picture settings are
limited to brightness and contrast, which Kodi applies with OpenGL video output. Crop, aspect
ratio, zoom and vertical shift work; Kodi cannot pan the picture horizontally.

Seeking is frame accurate. Kodi closes its player at the end of a file, so KodiRx keeps the file
current and reopens it when you seek back, replay it or repeat it, with the tracks, delays, speed
and added subtitles it had.

### Device smoke test

1. Open a local video from the browser and from the Android document picker. Check both picture
   and sound, then stop and immediately reopen it to check that sound still plays.
2. Try a [direct MP4](https://download.samplelib.com/mp4/sample-5s.mp4), an
   [HLS stream](https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8), and an
   [MP3](https://interactive-examples.mdn.mozilla.net/media/cc0-audio/t-rex-roar.mp3).
3. Use a longer video with multiple tracks to check seeking (taps, a fast seekbar drag, seeking
   back after the end and repeat-one), resume, track selection, adding an SRT from the document
   picker, every subtitle settings control, rotation, and picture-in-picture. Check the audio,
   subtitle, and speed sheets in both orientations. The first open can take longer while Kodi
   extracts its assets.
4. Play music from the library, then pause and play it from the player, the mini player, the
   notification and a headset button, with the screen on and off. Sound should stop and start
   within about half a second.

## Licenses

The app remains under [AGPL-3.0-or-later](LICENSE). The KodiLibAndroid wrapper is MIT-licensed;
the AAR includes Kodi (GPL-2.0-or-later) and third-party components under their own licenses.
The shipped `assets/kodi/LICENSE.md` and `assets/kodi/SOURCES.txt` identify those components and
the corresponding Kodi sources and patches. Retain those notices when redistributing the APK.
