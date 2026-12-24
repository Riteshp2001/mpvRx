# Third-party notices — mpvRx-rs

This subproject bundles or links the following third-party components.

## libmpv + FFmpeg (from the official mpv-android build)

- Source: https://github.com/mpv-android/mpv-android — release `2026-09-17`
  (`app-default-arm64-v8a-release.apk`, sha256
  `0b0e0a534dd6b8d2b117f06952e0600064ad97702e48bff02543e3e32107803d`),
  fetched by `mprx-rs/scripts/fetch_mpv_libs.sh`.
- mpv is licensed under the GNU Lesser General Public License v2.1+
  (libmpv interface). FFmpeg components are licensed under LGPL-2.1+ as
  built by mpv-android. See https://github.com/mpv-player/mpv/blob/master/Copyright
  and https://ffmpeg.org/legal.html.
- Included native libraries: `libmpv.so`, `libavcodec.so`, `libavdevice.so`,
  `libavfilter.so`, `libavformat.so`, `libavutil.so`, `libc++_shared.so`
  (Apache-2.0 with LLVM exceptions), `libswresample.so`, `libswscale.so`.
- Also reused from that APK: `assets/cacert.pem` (Mozilla CA bundle,
  MPL-2.0).

## Other components (planned / already referenced by the plan)

- rqbit (Apache-2.0) — torrent engine, phase P4.
- Anime4K shaders (MIT) — phase P3.
- AndroidX / Jetpack Compose (Apache-2.0).

## This subproject's Rust core

`mprx-rs/core` is licensed LGPL-2.1-or-later to stay compatible with linked
libmpv.
