# PRD — Rust Media Player (working name: `mpvRx-rs`)

> **Document type:** Product Requirements Document
> **Version:** 1.1
> **Date:** 2026-12-24
> **Status:** Draft
> **Owner:** Independent personal project

---

## 1. Overview

### 1.1 Description
An Android video player built with a **Hybrid** architecture (Rust core + thin Kotlin/Compose UI), powered by **libmpv** as the playback engine, targeting daily use for watching movies and TV shows on a phone. The project is fully independent of the original `mpvRx`, but preserves the core user experience and advanced subtitle/playback features, while radically simplifying the UI and scope.

### 1.2 Goals
- A lightweight, fast, smaller-footprint video player than the original.
- Better performance (Rust core + libmpv).
- Simple daily-use experience: open → pick a folder → play.
- Preserve the advanced features the user actually needs (subtitles, Anime4K, torrent, yt-dlp, Secure Folder, AI).

### 1.3 Out of Scope
- Android TV / D-pad.
- Music library, separate audio player, audiobooks.
- Jellyfin / Navidrome / Subsonic.
- Google Cast SDK.
- Widgets / PiP.
- Syncplay.
- HDR (entirely).
- Ambient Mode (GLOW / FRAME_EXTEND).
- Video Compressor + 12 Video Filter Presets.
- Sleep Timer.
- Album View.
- Material 3 Expressive (replaced by a simplified UI).
- 25+ themes (replaced by two themes only).

---

## 2. Target User

- Single user: the developer themself (personal project).
- Daily use for watching TV shows and movies on a phone.
- Values performance, app size, and precise control over subtitles and playback.
- Not interested in cloud services or external device integration.

---

## 3. Functional Requirements

### 3.1 File Browser

| ID | Requirement | Priority |
|----|-------------|----------|
| FR-FB-01 | Browse local files via SAF and MediaStore | Must |
| FR-FB-02 | Tree View (file hierarchy) is the primary and only view | Must |
| FR-FB-03 | Folder Pinning | Must |
| FR-FB-04 | Folder Emblems | Should |
| FR-FB-05 | Single-Child Auto-Flatten | Should |
| FR-FB-06 | Auto-scroll to last played video | Must |
| FR-FB-07 | Recursive file/folder counts (count, duration, size) | Should |
| FR-FB-08 | Configurable "NEW" badges | Should |
| FR-FB-09 | Grid/List layout with per-orientation column settings | Must |
| FR-FB-10 | Network protocols: SMB, FTP, WebDAV | Must |
| FR-FB-11 | Network song/video covers (cover.jpg) | Should |
| FR-FB-12 | Back navigation: return to Home before exiting | Must |

> **Note:** Album View is permanently removed.

### 3.2 Player

| ID | Requirement | Priority |
|----|-------------|----------|
| FR-PL-01 | Video playback via libmpv (FFI from Rust) | Must |
| FR-PL-02 | Tap gestures: double-tap seek with configurable zones | Must |
| FR-PL-03 | Horizontal swipe to seek with live time overlay | Must |
| FR-PL-04 | Long-press dynamic speed (8 presets) | Must |
| FR-PL-05 | Subtitle drag gesture (move primary/secondary) | Must |
| FR-PL-06 | Subtitle zoom + dialogue seek | Must |
| FR-PL-07 | Pinch-to-Zoom with Pan (Fit / black-bar / fill) | Must |
| FR-PL-08 | Aspect Ratio: Fit Screen / Stretch / Crop | Must |
| FR-PL-09 | Ambient in Fit Screen (black-bar edge detection) | Should |
| FR-PL-10 | Volume boost via gesture > 100% | Must |
| FR-PL-11 | Swap volume/brightness sides | Should |
| FR-PL-12 | A-B Loop with visual markers | Must |
| FR-PL-13 | Frame Navigation (frame-by-frame) with frame number | Must |
| FR-PL-14 | Custom Skip Segments (IntroDB, TIDB, AniSkip, SkipDB) | Must |
| FR-PL-15 | Playback Statistics (page 7: time, network, battery, thermals, CPU, memory, cache) | Must |
| FR-PL-16 | Adaptive Background Playback (no PiP) | Should |
| FR-PL-17 | Background playback (audio continues) | Must |
| FR-PL-18 | Media Notification (system controls with artwork and chapter text) | Must |
| FR-PL-19 | Safe Area / Window Offset (notch avoidance) | Must |
| FR-PL-20 | Display Cutout Mode (full-bleed) | Should |
| FR-PL-21 | Remember brightness | Should |
| FR-PL-22 | Dynamic Refresh Rate (match display rate) | Should |
| FR-PL-23 | Screenshot Templates (source, position, timestamp) | Should |
| FR-PL-24 | Control lock (One-Tap Unlock + Double-Back Unlock) | Must |
| FR-PL-25 | Hide button backgrounds (transparent) | Should |
| FR-PL-26 | Centralized "More Sheet" | Must |
| FR-PL-27 | In-player settings (10+ options without leaving playback) | Must |

> **Note:** Sleep Timer removed. PiP removed.

### 3.3 Player Controls Layout

| ID | Requirement | Priority |
|----|-------------|----------|
| FR-LT-01 | 4 configurable zones (TL, TR, BL, BR) + portrait bottom row | Must |
| FR-LT-02 | Redefined button list (12–15 buttons) after removing unsupported features | Must |
| FR-LT-03 | Completely different layouts for landscape/portrait | Must |
| FR-LT-04 | Custom user buttons (execute mpv text commands — no Lua/JS) | Should |
| FR-LT-05 | Hide Button Backgrounds | Should |

**Removed buttons:** Cast, Ambient (removed with Ambient Mode).  
**Proposed buttons (14):** Play/Pause, Seek ±10, Prev/Next, Subtitles, Audio Track, Speed, Aspect Ratio, Zoom, A-B Loop, Frame Nav, Bookmarks, More Sheet, Lock, Orientation.

### 3.4 Subtitles

| ID | Requirement | Priority |
|----|-------------|----------|
| FR-SB-01 | Primary + secondary subtitles with auto-offset to prevent overlap | Must |
| FR-SB-02 | ASS Override Modes (smart force/scale for secondary) | Must |
| FR-SB-03 | Comprehensive styling: font, size, bold, italic, border, shadow, colors, justification, scale by window | Must |
| FR-SB-04 | Online search: Wyzie, SubtitleHub (6 sources), Hybrid (merged) | Must |
| FR-SB-05 | TMDB integration (media search + season/episode browsing) | Must |
| FR-SB-06 | Subtitle Font Manager (folder, reload, clear cache, default font) | Must |
| FR-SB-07 | Speech-to-subtitle generation (cloud/offline Whisper, experimental) | Should |
| FR-SB-08 | Explicit subtitle off (no cycling through all tracks) | Must |
| FR-SB-09 | AI Subtitle Translation (custom prompt) | Must |
| FR-SB-10 | AI Subtitle Formatting (reformat) | Should |

### 3.5 Anime4K & Upscaling

| ID | Requirement | Priority |
|----|-------------|----------|
| FR-A4K-01 | 7 quality tiers: Off, A, B, C, A+, B+, C+ | Must |
| FR-A4K-02 | Clean switching between tiers | Must |
| FR-A4K-03 | Quality tiers in decoder settings (Fast/Balanced/High) | Must |
| FR-A4K-04 | 4K/8K safety guard (auto-disable on high-res content) | Must |
| FR-A4K-05 | Thermal-guarded selection (auto-downgrade before frame drops) | Must |
| FR-A4K-06 | Load shader files from mpv (no Rust rewrite) | Must |

> **Note:** Ambient shaders (GLOW/FRAME_EXTEND), GPU Deband, and custom shader chains are removed. Anime4K only remains.  
> **Technical constraint:** On Android 10+, sandboxing blocks access to shader files via absolute paths; they must be bundled in `assets` or the app's private folder. Recommended to use `opengl-pbo=yes` and `opengl-early-flush=no` before applying shaders.

### 3.6 Torrent & Unified Streaming

| ID | Requirement | Priority |
|----|-------------|----------|
| FR-TR-01 | Open magnet or `.torrent`, then play/download individual media files | Must |
| FR-TR-02 | Downloads run in background and appear on the Downloads screen | Must |
| FR-TR-03 | Saved to the `Torrents` subfolder of the configured download location | Must |
| FR-TR-04 | Instant streaming: magnet, `.torrent`, HLS, MP4, YouTube URLs | Must |
| FR-TR-05 | Cinematic discovery: Hero banner, Continue Watching, 2:3 cards | Should |
| FR-TR-06 | Automatic TMDB enrichment (posters, backdrops, synopsis, year, type) | Must |
| FR-TR-07 | Cinematic media details (bottom sheet with "Watch Now / Resume" and "Copy Magnet") | Must |
| FR-TR-08 | Intelligent episode parser (anime numbering, S01E02, 1x02, quality tags) | Must |
| FR-TR-09 | Episode search & sorting within multi-file torrents with watched marks | Must |
| FR-TR-10 | Unified media hub (save direct/YouTube/torrent links in one tap) | Must |
| FR-TR-11 | yt-dlp integration (YouTube, Twitch, Bilibili...) via Python bridge | Must |
| FR-TR-12 | yt-dlp quality controls (codec, resolution, FPS, container, audio bitrate) | Must |

> **Note:** Syncplay removed. Jellyfin/Navidrome removed.  
> **Technical note:** `rqbit` works on Android with minor caveats (DHT configuration). RAM storage can be used for streaming on storage-limited devices.  
> **yt-dlp:** Can run via embedded Python (e.g. `youtubedl-android`) or via JNI with QuickJS.

### 3.7 Secure Folder

| ID | Requirement | Priority |
|----|-------------|----------|
| FR-SF-01 | PIN-protected access with optional biometrics | Must |
| FR-SF-02 | Media move/restore | Must |
| FR-SF-03 | Hideable entry point | Must |

### 3.8 AI Integration

| ID | Requirement | Priority |
|----|-------------|----------|
| FR-AI-01 | Providers: OpenAI, Anthropic, Groq, OpenRouter, Together, OpenCode Zen | Must |
| FR-AI-02 | Provider-specific models and protocols | Must |
| FR-AI-03 | AI subtitle translation with custom prompt | Must |
| FR-AI-04 | AI subtitle formatting with custom prompt | Should |
| FR-AI-05 | Bulk video file renaming with custom prompt | Must |
| FR-AI-06 | Reasoning-safe parsing (strip blocks/code fences, accept structured responses) | Must |
| FR-AI-07 | Speech providers (cloud + experimental local Whisper) | Should |

### 3.9 Smart Orientation

| ID | Requirement | Priority |
|----|-------------|----------|
| FR-OR-01 | 8 orientation modes: Free, Video, Portrait, Reverse Portrait, Sensor Portrait, Landscape, Reverse Landscape, Sensor Landscape | Must |
| FR-OR-02 | Persistent per-video across sessions | Must |
| FR-OR-03 | Rotation button applies to all modes | Must |
| FR-OR-04 | Free keeps sensor rotation | Must |

### 3.10 Playlists & Media

| ID | Requirement | Priority |
|----|-------------|----------|
| FR-PLST-01 | Auto-discover M3U/M3U8 IPTV in internal storage/SD/granted folders | Must |
| FR-PLST-02 | Refresh changed sources without duplicates | Must |
| FR-PLST-03 | Playlist covers (first IPTV logo or cached thumbnail) | Should |
| FR-PLST-04 | Playback Bookmarks (chapters/marks, long-press to add, rename/delete) | Must |
| FR-PLST-05 | Media Info (collapsible sheet, half-height in portrait) | Must |

> **Note:** HLS segment manifests are not imported as channel lists. Removing a discovered playlist does not delete its source.

### 3.11 Settings & Appearance

| ID | Requirement | Priority |
|----|-------------|----------|
| FR-UI-01 | Two themes only: **Dark AMOLED** (pure black) + **Light** (as in original) | Must |
| FR-UI-02 | No Material 3 Expressive — simplified UI | Must |
| FR-UI-03 | Light animations (fade/slide 150–200ms) | Must |
| FR-UI-04 | In-player settings (10+ options) | Must |
| FR-UI-05 | Adaptive Toasts (message pills adapting to screen bounds) | Should |
| FR-UI-06 | Media Format Badges (vector badges below title: source, resolution, video/audio, bit depth, channels) | Should |
| FR-UI-07 | Responsive Sheets & Panels | Should |
| FR-UI-08 | Always Dark Mode (option to keep controls dark) | Should |
| FR-UI-09 | Themed Player Controls (match theme) | Should |

> **Note:** 25+ themes and Material You removed. HDR badge removed.

### 3.12 Explicitly Removed Features

| Feature | Reason |
|---------|--------|
| Jellyfin / Navidrome / Subsonic | Out of scope |
| Google Cast SDK | Out of scope |
| Widgets / PiP | Out of scope |
| Syncplay | Out of scope |
| Music library / audio player / audiobooks | Out of scope |
| HDR (5 modes + SDR-to-HDR + gamut mapping) | Out of scope |
| Ambient Mode (GLOW / FRAME_EXTEND) | Out of scope |
| Video Compressor + 12 Video Filter Presets | Out of scope |
| Sleep Timer | Out of scope |
| Album View | Out of scope |
| Scripting & Editor (Lua/JS) + Sora Code Editor | Out of scope (replaced by mpv text commands) |
| Material 3 Expressive | Replaced by simplified UI |
| 25+ Themes / Material You | Replaced by two themes |
| Android TV / D-pad | Phone only |

---

## 4. Non-Functional Requirements

### 4.1 Performance
- NFR-PERF-01: Cold start < 2 seconds on a mid-range device.
- NFR-PERF-02: Video open time < 1.5 seconds.
- NFR-PERF-03: Battery usage ≤ 200 mAh and ≤ 0.9W during normal video playback (without shaders).
- NFR-PERF-04: Touch response < 100ms.
- NFR-PERF-05: Background polling doubles interval when controls are hidden (50% fewer JNI wake-ups).
- NFR-PERF-06: Stats poll backoff from 1s to 2s when paused.
- NFR-PERF-07: Use `gpu` (OpenGL) as default; `gpu-next` optional when needed. Although some recommend `gpu-next` for battery savings, mpvRx's own docs advise `gpu` when `gpu-next`/Vulkan offers no visible benefit.

### 4.2 Size
- NFR-SIZE-01: APK slightly smaller than the original (after feature removal).
- NFR-SIZE-02: Target arm64-v8a as priority (optional armeabi-v7a support).

### 4.3 Security
- NFR-SEC-01: Secure Folder with strong encryption (AES-256 via Rust).
- NFR-SEC-02: No plaintext API keys (Keystore).
- NFR-SEC-03: Validate AI responses before applying.

### 4.4 Compatibility
- NFR-COMP-01: Android 10+ (API 29+) minimum.
- NFR-COMP-02: Android 16+ large screens: respect system aspect-ratio settings.
- NFR-COMP-03: libmpv unchanged (FFI) — no Rust alternative.
- NFR-COMP-04: yt-dlp requires embedded Python or a native bridge (QuickJS/JNI).

### 4.5 Reliability
- NFR-REL-01: No loss of playback position on sudden exit.
- NFR-REL-02: Torrent downloads resume after restart.
- NFR-REL-03: Graceful handling of network errors (SMB/FTP/WebDAV).

### 4.6 Maintainability
- NFR-MAINT-01: Rust core with unit tests (≥ 60% coverage of critical logic).
- NFR-MAINT-02: Documented, stable JNI interface (or UniFFI for auto-generated Kotlin bindings).
- NFR-MAINT-03: Clear separation: UI (Kotlin) / Core (Rust) / mpv (C).

### 4.7 Privacy
- NFR-PRIV-01: No ads, no trackers, no analytics.
- NFR-PRIV-02: No external connections except user-initiated (yt-dlp, AI, subtitles, TMDB).

---

## 5. Technical Architecture

### 5.1 Overall Pattern
**Hybrid:** Kotlin/Compose UI + Rust Core (cdylib) + libmpv (C). The design is based on mpvRx's actual architecture (Kotlin + Compose + PlaybackSession + Room + QuickJS), with critical layers replaced by a Rust core.

```
┌──────────────────────────────────────────────┐
│  Android App (Kotlin + Jetpack Compose)       │
│  ├─ UI Layer (2 themes: AMOLED Dark / Light)  │
│  ├─ Player Screen + Browser + Settings        │
│  ├─ Custom Layout Zones (4)                   │
│  ├─ SAF / MediaStore / Notifications          │
│  └─ JNI Bridge (or UniFFI)                    │
└──────────────────────────────────────────────┘
                    │ JNI / UniFFI
┌──────────────────────────────────────────────┐
│  Rust Core (libcore.so)                       │
│  ├─ mpv FFI (mpv-client-cross)                │
│  ├─ Subtitles Engine (ASS, dual, offset)      │
│  ├─ Network (remotefs: SMB/FTP/WebDAV)        │
│  ├─ Torrent (rqbit)                           │
│  ├─ yt-dlp bridge (Python/QuickJS subprocess) │
│  ├─ AI Providers (reqwest + serde)            │
│  ├─ Thermal Monitor + Adaptive Budget         │
│  ├─ Secure Folder (crypto + fs)               │
│  ├─ Playback Stats + Skip Providers           │
│  ├─ Anime4K manager (shader paths)            │
│  └─ Config/State persistence                  │
└──────────────────────────────────────────────┘
                    │ C ABI
┌──────────────────────────────────────────────┐
│  libmpv (C) — unchanged                       │
│  + Anime4K shader files (GLSL)                │
└──────────────────────────────────────────────┘
```

### 5.2 Main Components (with Proposed Rust Libraries)

| Component | Tech/Library | Responsibility |
|-----------|--------------|----------------|
| UI | Kotlin + Compose (simplified) | Screens, themes, light animations |
| JNI/FFI | `jni` crate or **UniFFI** | Safe, bounded calls (UniFFI auto-generates Kotlin bindings) |
| mpv FFI | **mpv-client-cross** (Android support via `MPV_CPLUGIN_DYNAMIC_SYM`) | Playback, properties, commands |
| Subtitles | Rust (ASS parsing) + mpv | dual, offset, override, styling |
| Network | **remotefs** (SMB/FTP/WebDAV) + `reqwest` | SMB/FTP/WebDAV, APIs |
| Torrent | **rqbit** (librqbit) | magnet/.torrent, streaming, download |
| yt-dlp | Python subprocess (youtubedl-android) or QuickJS/JNI | Link extraction, quality selection |
| AI | `reqwest` + `serde` | Providers, prompts, parsing |
| Thermal | Android API + Rust logic | 10s sampling, shader budget |
| Secure Folder | `aes-gcm` / `argon2` | Encryption, move, restore |
| State | `serde` + **Room** (or SQLite/RON via Rust) | Settings, positions, marks |
| Anime4K | shader files (assets) | Load paths into mpv |

### 5.3 Playback Flow

1. User selects a video from Tree View (Kotlin).
2. Kotlin passes URI/path to Rust via JNI/UniFFI.
3. Rust initializes mpv (`gpu` OpenGL, `profile=fast`).
4. Rust loads Anime4K if enabled (shader path from assets).
5. Rust opens subtitles (local/online) and applies styling.
6. mpv renders frames to `SurfaceView`/`TextureView` (Kotlin).
7. mpv events (time, pause, track) are forwarded to Kotlin for UI.
8. Thermal monitor adjusts shader budget every 10s.

### 5.4 Architectural Decisions (Short ADR)

| Decision | Alternative | Rationale |
|----------|-------------|-----------|
| Hybrid (Kotlin + Rust) | Full Rust (egui/slint) | Faster development, stable Android APIs, Material-free UI easily |
| libmpv unchanged | Rust alternative | No mature alternative; `mpv-client-cross` provides ready Android bindings |
| `gpu` (OpenGL) | `gpu-next` (Vulkan) | Lower/more stable battery usage per mpvRx docs |
| `profile=fast` | Default | Better performance/battery |
| Anime4K as shader files | Rust rewrite | Impractical; mpv manages shaders, must bundle in assets due to sandboxing |
| Two themes only | 25+ | Simplification; AMOLED + Light suffice |
| Tree View only | Album + Tree | Simplification |
| UniFFI (optional) | Manual JNI | Type-safe Kotlin bindings, less boilerplate |

---

## 6. UI/UX

### 6.1 Main Screens
1. **Home** — Continue Watching + quick access.
2. **Files** — Tree View (pinned folders, network, storage).
3. **Playlists** — discovered M3U/M3U8.
4. **Downloads** — torrent downloads.
5. **Settings** — all settings.
6. **Player** — playback screen (opens over any screen).

> **No Music tab.** Tabs: Home / Files / Playlists / Downloads / Settings.

### 6.2 Themes

| Element | AMOLED Dark | Light |
|---------|-------------|-------|
| Background | `#000000` | As in original |
| Surface | `#0A0A0A` / `#121212` | As in original |
| Text | White/gray | Black/gray |
| Buttons | Transparent/dark | As in original |
| Controls | Always dark (optional) | Adaptive |

### 6.3 Animations
- Simple Fade/Slide (150–200ms).
- No Spring/Bounce/Cinematic.
- Instant transitions when system animations are disabled.

### 6.4 Controls Layout
- 4 zones: TL, TR, BL, BR + portrait bottom row.
- Available buttons (14): Play/Pause, Seek -10/+10, Prev/Next, Subtitles, Audio, Speed, Aspect, Zoom, A-B Loop, Frame Nav, Bookmarks, More Sheet, Lock, Orientation.
- Custom buttons: execute mpv text commands (no Lua/JS).

---

## 7. Open Questions

| # | Question | Impact | Status |
|---|----------|--------|--------|
| OQ-1 | Scripting: full removal or keep mpv.conf/input.conf editor? | Config Editor presence | Open |
| OQ-2 | Final button count (12–15) and exact list | Player layout | Open |
| OQ-3 | Config Editor (mpv.conf/input.conf): keep or remove? | Settings | Open |
| OQ-4 | Background Playback: setting only or also a button? | Button list | Open |
| OQ-5 | Vertical Flip: keep or remove? | Button list | Open |
| OQ-6 | Remove Lua runtime entirely or keep for non-button purposes? | Scripting scope | Open |
| OQ-7 | "Light animations": fade/slide 150–200ms sufficient? | UX | Open |
| OQ-8 | Rust/NDK experience level (for estimation only) | Timeline | Open |

---

## 8. Milestones

### M0 — Foundation (Weeks 1–2)
- Set up Android + Rust project (cargo-ndk).
- Simple JNI/UniFFI bridge (ping/pong).
- Wire libmpv via `mpv-client-cross`, call `mpv_create` + play a test video.

### M1 — Core Player (Weeks 3–6)
- Tree View + SAF.
- Video playback, basic controls, gestures.
- Media Notification, Background Playback.
- Orientation modes.

### M2 — Subtitles (Weeks 7–10)
- Local subtitle + styling.
- Dual subtitle + ASS override.
- Online search (Wyzie/SubtitleHub/Hybrid) + TMDB.
- Font manager.

### M3 — Anime4K + Performance (Weeks 11–13)
- Anime4K presets + 4K/8K guard (with shaders bundled in assets).
- Thermal monitor + adaptive budget.
- Playback statistics.
- Battery optimization (test `gpu` vs `gpu-next`).

### M4 — Network & Torrent (Weeks 14–18)
- SMB/FTP/WebDAV via `remotefs`.
- `rqbit` + streaming + Downloads.
- yt-dlp bridge (Python/QuickJS).
- TMDB enrichment.

### M5 — Advanced Features (Weeks 19–24)
- AI providers + translation/renaming.
- Secure Folder.
- Custom skip segments.
- A-B Loop, Frame Nav, Bookmarks.
- Custom layout zones + custom buttons.

### M6 — Polish (Weeks 25–28)
- Themes (AMOLED/Light), light animations.
- Adaptive Toasts, Format Badges, Sheets.
- Tests, size optimization, release.

> **Note:** Timeline is an estimate for one part-time developer with intermediate/advanced experience. It may double without prior experience.

---

## 9. Risks & Constraints

| Risk | Impact | Mitigation |
|------|--------|------------|
| **Android 10+ sandboxing** blocks absolute-path shader access | Anime4K disabled | Bundle shaders in `assets`, copy to app folder |
| **yt-dlp** depends on Python | Packaging/size complexity | Use `youtubedl-android` or QuickJS/JNI bridge |
| **rqbit** may hit DHT issues on Android | Torrent fails to start | Correct DHT file path config or disable persistence |
| **libmpv** heavy on battery | High drain | `gpu` + `profile=fast` + no shaders |
| **Anime4K** uses GPU | Battery/heat | 4K/8K guard + thermal auto-downgrade |
| **UniFFI/JNI** learning curve | Development delay | Start with simple JNI, upgrade to UniFFI later |
| **APK size** due to Python/libmpv | Larger size | ABI splits, remove deleted features |
| **AGPL/GPL** | Legal obligations | Independent project; comply with libmpv (GPL/LGPL), rqbit (Apache-2.0), Anime4K (MIT) |

---

## 10. Acceptance Criteria

- AC-01: Open a folder via Tree View and play a video successfully.
- AC-02: Dual subtitles work with auto-offset.
- AC-03: Anime4K toggles smoothly and auto-disables on 4K/8K.
- AC-04: Torrent magnet starts streaming/downloading and resumes after restart.
- AC-05: yt-dlp extracts and plays YouTube links.
- AC-06: Secure Folder hides/restores files with PIN.
- AC-07: AI translates a subtitle with a custom prompt.
- AC-08: Themes (AMOLED/Light) work, animations are light.
- AC-09: Battery usage within limit (NFR-PERF-03).
- AC-10: No removed features (§3.12) present in the app.

---

## 11. Appendices

### 11.1 Notes on Decisions
- **OQ-1/OQ-3/OQ-6**: Recommend removing Scripting & Editor entirely (Lua/JS + Sora + Config Editor) to simplify the core, keeping only "custom buttons" as mpv text commands. Needs user confirmation.
- **OQ-4**: Recommend making Background Playback a setting only (no button) to reduce button count.
- **OQ-5**: Recommend removing Vertical Flip (rarely used).
- **OQ-2**: Proposed buttons: Play/Pause, Seek -10/+10, Prev/Next, Subtitles, Audio, Speed, Aspect, Zoom, A-B Loop, Frame, Bookmarks, More, Lock, Orientation (14 buttons).

### 11.2 References
- Original `mpvRx`: https://github.com/Riteshp2001/mpvRx
- mpvRx architecture (GitDiagram): https://gitdiagram.com/riteshp2001/mpvrx
- mpvRx architecture analysis (Kotlin/libmpv/Room/QuickJS): https://blog.gitcode.com/8aa61edd0cff5628d9109432b01515a3.html
- `mpv-client-cross` (Rust libmpv bindings with Android support): https://github.com/BatogiX/mpv-client-cross
- `rqbit` (Rust torrent library): https://github.com/ikatson/rqbit
- `remotefs` (SMB/FTP/WebDAV for Rust): https://github.com/veeso/remotefs-rs
- `yt-dlp` on Android (Lumtub PR): https://github.com/0x696c757a696f/lumtub/pull/69
- mpvRx performance & battery docs: `website/content/docs/reference/performance-and-battery.mdx`
- Anime4K: https://github.com/bloc97/Anime4K
- UniFFI (Kotlin bindings generation): https://mozilla.github.io/uniffi-rs/