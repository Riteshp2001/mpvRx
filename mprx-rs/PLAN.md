# IMPLEMENTATION PLAN — `mpvRx-rs`

> **Document type:** Agent-executable implementation plan
> **Derived from:** `PRD.md` v1.1 (2026-12-24)
> **Status:** Ready to execute
> **Companion docs:** `PRD.md` (requirements, FR/NFR IDs) · `docs/decision-log.md` (created in P0-01)

---

## 1. Execution Rules (binding for the executing agent)

1. **Read first.** Before any task: `PRD.md` (what to build) and this plan (in what order, how to verify). FR-IDs in this plan resolve against `PRD.md §3`.
2. **One task at a time, in order.** Do not start a task whose *Depends* are incomplete. Within a phase, follow task order; a task with no explicit *Depends:* line depends on the previous task in the same phase. Sub-items marked *(should)* may be deferred to P6 if the phase gate is at risk — see rule 4.
3. **Task complete = verified + committed.** A task is only done when every bullet under its **Verify:** list passes and the work is committed.
4. **Must-gates.** Each phase gate (in §8) lists *Must* requirements and acceptance criteria. *Should* items are scheduled in the phase that fits them, but they never block a gate.
5. **Never build out-of-scope features.** Anything in `PRD.md §1.3` or `§3.12` (Removed Features) is forbidden. If a removed feature seems "needed" for a Must requirement, stop and record a decision-log entry instead of building it.
6. **Deviations go in the decision log.** Any choice not explicitly written in this plan (library version, API shape, file location, fallback) gets a line in `docs/decision-log.md`: `date | task-id | decision | reason`.
7. **Three-strike rule.** If a task's verification fails 3 consecutive times: stop, write a blocker entry in the decision log, and apply the fallback from §7 (Risk Rules). If no fallback is documented, pick the least-invasive workaround and log it.
8. **Commits.** One or more commits per task, format: `P1-02: player controls shell (safe area + autohide)`. Never commit with failing verification.
9. **Layer discipline (NFR-MAINT-03).** UI/logic split is strict:
   - **Kotlin/Compose** = rendering, gestures, system APIs (SAF, notifications, biometrics, thermal APIs).
   - **Rust core** = all domain logic: mpv control, subtitles, network, torrent, AI, crypto, state.
   - **Persistence lives in the Rust core only** (SQLite via `rusqlite`). No Room, no per-app DB in Kotlin.
10. **Privacy invariants (NFR-PRIV-01/02).** No analytics, no ad SDKs, no trackers. Outbound network calls only for: user-initiated yt-dlp, AI, subtitle search, TMDB, SMB/FTP/WebDAV, torrent. Nothing else.

---

## 2. Fixed Decisions (Open Questions resolved — do not relitigate)

These resolve `PRD.md §7` using the recommendations in `§11.1`. They are now fixed; only the user can change them.

| # | Question | Decision |
|---|----------|----------|
| OQ-1 | Scripting scope | **Remove entirely.** No Lua/JS runtime, no Sora editor, no `mpv.conf`/`input.conf` config editor. The only extensibility is custom buttons executing raw mpv text commands (FR-LT-04). |
| OQ-3 | Config editor | **Removed** (same rationale as OQ-1). |
| OQ-6 | Lua runtime | **Removed entirely**, including non-button purposes. |
| OQ-4 | Background playback | **Setting only** (in the More Sheet / in-player settings). Not a control button. |
| OQ-5 | Vertical flip | **Removed.** |
| OQ-2 | Button list | **14 entries** (FR-LT-02, per PRD §11.1): Play/Pause, Seek ±10, Prev/Next, Subtitles, Audio Track, Speed, Aspect Ratio, Zoom, A-B Loop, Frame Nav, Bookmarks, More Sheet, Lock, Orientation. Counted as the PRD counts: "Seek ±10" and "Prev/Next" each count as one entry (15 individual buttons when expanded). All are zone-assignable; Lock and Orientation are additionally pinned into their default zones by the landscape/portrait layouts. |
| OQ-7 | Light animations | Fade/slide **150–200 ms**, ease-in-out. No springs, no bounce. Instant if system animations are off. |
| OQ-8 | Experience level | Plan assumes intermediate Rust/Android. If agent capability is insufficient, use the documented fallbacks in §7. |

**Stack defaults (also fixed):**

| Topic | Default | Fallback |
|-------|---------|----------|
| Kotlin↔Rust bridge | **UniFFI** (auto-generated Kotlin bindings) from P0 | raw `jni` crate if UniFFI Kotlin generation fails on-device |
| State DB | **SQLite in Rust** (`rusqlite`, bundled SQLite) | `sqlx` if `rusqlite` NDK build fails |
| yt-dlp | **`youtubedl-android` embedded Python** invoked as subprocess from Rust | QuickJS/JNI bridge |
| GPU backend | **`gpu` (OpenGL)** default | `gpu-next` only if P3-05 battery test proves it better |
| Shader shipping | **Bundle Anime4K in `assets`**, copy to app-private dir on first launch | — |

---

## 3. Pinned Toolchain & Build Commands

### 3.1 Pinned stack (record exact resolved versions in the decision log during P0-01)

| Layer | Pin |
|-------|-----|
| Rust | stable (edition 2021), `cargo-ndk` |
| Android target | `aarch64-linux-android` (arm64-v8a primary; armeabi-v7a optional later) |
| Kotlin app | minSdk **29**, targetSdk **36**, AGP 8.x, Kotlin 2.x, Compose BOM, Java 17+ toolchain, applicationId `com.mprx.rs` |
| Rust crate | `mprx-core` (`cdylib` + `lib`), UniFFI (`uniffi` + `uniffi_bindgen` Kotlin), `mpv-client-cross`, `librqbit` (rqbit), `remotefs`, `reqwest` (+`rustls`), `serde`/`serde_json`, `rusqlite` (bundled), `aes-gcm`, `argon2`, `tracing` + Android log sink, `anyhow`/`thiserror` |
| libmpv | Built with **CMake + NDK** (statically linked into `mprx-core` or shipped as `libmpv.so` in jniLibs); `mpv-client-cross` configured with `MPV_CPLUGIN_DYNAMIC_SYM` |
| Lint | `cargo fmt --check`, `cargo clippy -D warnings`, `./gradlew :app:lint` |

### 3.2 Canonical commands (the agent must use these, not ad-hoc ones)

```bash
# Rust unit tests (host, no device needed)
cargo test -p mprx-core

# Rust hygiene
cargo fmt --all -- --check
cargo clippy -p mprx-core --all-targets -- -D warnings

# Cross-compile to device ABI (output: core/target/aarch64-linux-android/release/libmprx_core.so)
cargo ndk -t arm64-v8a -O build -p mprx-core

# Device log filter
adb logcat -s mprx_core mprx_ui
```

`scripts/dev.sh` (created in P0-05) wraps: cross-compile → copy `.so` into `app/src/main/jniLibs/arm64-v8a/` → `gradlew :app:assembleDebug` → `adb install` → launch. Use it for every device verification.

---

## 4. Repository Layout (created in P0-01)

```
mpvRx-rs/
├── PRD.md                  # copied in P0-01
├── PLAN.md                 # this file, copied in P0-01
├── docs/
│   └── decision-log.md     # created in P0-01
├── scripts/
│   └── dev.sh              # created in P0-05 (build→install→launch)
├── assets/
│   └── shaders/Anime4K/    # shader files copied in P3-01 (GLSL, .profile files)
├── core/                   # Rust crate: mprx-core (cdylib)
│   ├── Cargo.toml
│   └── src/
│       ├── lib.rs          # crate root, UniFFI UDL
│       ├── mprx.udl        # UniFFI interface
│       ├── mpv/            # P0-03: libmpv FFI wrapper, event loop, surface attach
│       ├── subtitles/      # P2: ASS parse/override, dual, offset, styling, search
│       ├── network/        # P4: remotefs SMB/FTP/WebDAV
│       ├── torrent/        # P4: librqbit manager, resume, file selection
│       ├── ytdlp/          # P4: youtubedl-android subprocess + quality args
│       ├── tmdb/           # P4: search, S/E browsing, enrichment
│       ├── ai/             # P5: providers, prompts, safe parsing, rename
│       ├── secure/         # P5: AES-GCM/Argon2 vault, move/restore
│       ├── thermal/        # P3: 10 s sampling, shader budget
│       ├── stats/          # P3: playback stats pages, skip providers in P5
│       ├── skip/           # P5: IntroDB/TIDB/AniSkip/SkipDB + custom segments
│       ├── a4k/            # P3: tier manager, guards
│       ├── state/          # P0/P1: SQLite schema, settings, positions, bookmarks
│       └── browser/        # P1: tree model, MediaStore/SAF, pins, counts
├── app/                    # Kotlin/Compose Android module
│   └── src/main/java/com/mprx/rs/
│       ├── MainActivity.kt
│       ├── ui/             # screens: home, files, playlists, downloads, settings
│       ├── ui/theme/       # P6: two themes + tokens
│       ├── player/         # PlayerScreen, surface, gestures, overlays, zones
│       ├── bridge/         # UniFFI generated bindings + thin wrappers (no logic!)
│       └── notify/         # P1-04: media notification
└── test-fixtures/          # dev-only: short sample videos, sample .m3u8, .torrent, .ass
```

---

## 5. Cross-Layer Contracts

Everything below is the **contract** the agent must keep stable; changes require a decision-log entry.

### 5.1 Rust public API (UniFFI objects, one per area)

```rust
// Core entry point (created in P0-02)
Core::init(ctx: CoreConfig, sink: &dyn EventSink) -> CoreHandle

trait EventSink {                       // implemented in Kotlin, registered once
    fn on_event(&self, ev: PlayerEvent);
}
enum PlayerEvent {
    Time(pos_ms: i64, duration_ms: i64),
    Ended, TrackChanged { video: i64, audio: i64, sub: i64 },
    SpeedChanged(f32),
    Error(PlayerError),
    DownloadProgress(DownloadProgress),  // P4
    Stats(StatsPage),                    // P3
}

// P0:  MpvPlayer — play(uri, opts), pause(), resume(), seek(ms), set_speed(f),
//      set_volume(f), set_property(key, json), set_shaders(vec), stop()
// P1:  Browser — tree(parent_uri) -> NodeTree, pin(folder, on), positions()
// P2:  Subtitles — search(q, source) -> List, apply_style(SubStyle), set_dual(uri),
//      set_offset(ms), font_manager(...)
// P3:  A4k — set_tier(Tier), auto_guard(bool), tier() -> Tier
// P3:  Stats — snapshot(page) -> StatsPage, poll_interval adaptive
// P4:  Torrent — open_magnet(url)/open_torrent(bytes), pick_files(hash, ids),
//      downloads() -> Vec, cancel(id)
// P4:  Ytdlp — extract(url, QualityReq) -> StreamOrFile   (subprocess, progress events)
// P5:  Ai — providers(configs), translate_subs(text, prompt) -> String,
//      reformat_subs(text, prompt) -> String, rename_plan(files, prompt) -> Vec
// P5:  Secure — unlock(pin)->Session, move_in(uris, session), restore(uris, session)
// P5:  Skip — set_source(Provider), custom_segments(vec), preview_window()
// P5:  Bookmarks — add(uri, time_ms, label), list(uri), remove(id)
// Shared: State — get/set typed settings, save_position(uri, ms), last_played(uri)
```

### 5.2 Event flow

`mpv observe-events` → Rust mpv event loop (dedicated thread) → internal channel → `EventSink` (Kotlin) → Compose state. Kotlin **never** polls mpv; it polls Rust only for stats with adaptive intervals (NFR-PERF-05/06: hidden controls ⇒ 2× interval; paused ⇒ backoff 1 s→2 s).

### 5.3 SQLite schema (created in P1-07, single file, Rust-owned)

```sql
settings(key TEXT PRIMARY KEY, value TEXT NOT NULL);
playback_positions(uri TEXT PRIMARY KEY, pos_ms INTEGER NOT NULL, duration_ms INTEGER, updated_at INTEGER NOT NULL);
bookmarks(id INTEGER PRIMARY KEY, uri TEXT NOT NULL, time_ms INTEGER NOT NULL, label TEXT, created_at INTEGER NOT NULL);
watched(uri TEXT PRIMARY KEY, marked_at INTEGER NOT NULL);
downloads(id INTEGER PRIMARY KEY, info_hash TEXT, name TEXT, path TEXT, status TEXT, progress REAL, bytes_total INTEGER, created_at INTEGER NOT NULL);
pinned_folders(uri TEXT PRIMARY KEY, label TEXT, sort INT);
custom_buttons(id INTEGER PRIMARY KEY, label TEXT, command TEXT, zone TEXT NOT NULL);
```

### 5.4 Baseline mpv config (applied on `MpvPlayer` creation, P0-03)

```
profile=fast
gpu (OpenGL; gpu-next stays an opt-in flag, P3-05)
opengl-pbo=yes
opengl-early-flush=no        # required before shaders (P3)
keep-open=no
term-osd-bar=no
```

Thermal/shader overrides are layered on top by `A4k` + `thermal` (P3).

---

## 6. Phases & Tasks

### P0 — Foundation (PRD M0, weeks 1–2)

**P0-01 — Repo scaffold.** Create layout from §4; `git init`; `.gitignore` (rust, android, ide); copy `PRD.md`/`PLAN.md`; create empty `docs/decision-log.md`; record resolved versions of every dependency in the decision log (§3.1, §1 rule 6). *Depends:* none.
**Verify:** `git log` shows initial commit; `cargo build` (host) and `./gradlew :app:assembleDebug` both succeed with a bare Compose app showing a "mprx-rs" splash text.

**P0-02 — UniFFI bridge (ping/pong).** `mprx-core` cdylib + `mprx.udl` + `Core::init` + `EventSink` skeleton (log-only). Kotlin loads the `.so` via `System.loadLibrary`, calls a `ping()` that returns `"pong:<version>"`, shows result on screen. Logcat sink for Rust `tracing`. *Depends:* P0-01.
**Verify:** device log shows `mprx_core: bridge ok`; Compose screen displays the ping response; `cargo test -p mprx-core` passes.

**P0-03 — libmpv playback.** Build libmpv (CMake+NDK) per §3.1; `mpv-client-cross` with `MPV_CPLUGIN_DYNAMIC_SYM`; `MpvPlayer::play` attaches an mpv `android-render-context`/surface from a `SurfaceTextureView` in Compose; baseline config §5.4. Play `test-fixtures/` sample video from a plain button. *Depends:* P0-02.
**Verify:** sample video plays on device from the fixture path; pause/resume/seek work via `MpvPlayer`; process survives app-kill (mpv thread is cleaned up).

**P0-04 — Event plumbing.** mpv event loop → `EventSink`; Kotlin event log screen showing live time updates + track changes (temp debug screen, removed in P1). *Depends:* P0-03.
**Verify:** time updates at ~1 Hz visible in log screen; stopping video stops the stream of events.

**P0-05 — Dev workflow.** `scripts/dev.sh` (§3.2); host-test harness (pure-logic modules testable without a device: parsers, config, state). *Depends:* P0-04.
**Verify:** `./scripts/dev.sh` goes from clean source to installed app on a connected device in one command.

> **P0 gate (§8 G0):** fixture video plays on device through the Rust core; event stream observed; `dev.sh` works.

---

### P1 — Core Player (PRD M1, weeks 3–6)

**P1-01 — Tree View browser (FR-FB).** Must: FR-FB-01/02/03/06/09/12 (SAF + MediaStore, tree-only view, pinning, grid/list with per-orientation columns, back-nav to Home). Should sub-items: FR-FB-04/05/07/08 (emblems, auto-flatten, recursive counts, NEW badges). Rust `Browser` builds the tree model; Kotlin renders it. *Depends:* P0 gate.
**Verify:** open any folder → navigate hierarchy; pinned folders appear at top; grid/list persists per orientation; "files" screen never offers non-tree views.

**P1-02 — Player screen shell.** Full-screen Compose player over any screen; video surface; control auto-show/auto-hide (3 s idle); safe-area/notch handling (FR-PL-19); display cutout full-bleed (FR-PL-20, should). *Depends:* P1-01.
**Verify:** video never covered by status bar/notch in any orientation; controls auto-hide; player opens over Home/Files/Downloads and returns to it on close.

**P1-03 — Gestures (FR-PL).** Double-tap zones seek (configurable zone widths + seek step, FR-PL-02); horizontal swipe seek with live time overlay (FR-PL-03); long-press dynamic speed, 8 presets (FR-PL-04); pinch-zoom + pan with Fit/black-bar/fill modes (FR-PL-07); aspect ratio Fit/Stretch/Crop (FR-PL-08); volume-bump gesture above 100 % (FR-PL-10). Should sub-items: FR-PL-11 (swapped volume/brightness sides), FR-PL-21 (remember brightness). *Depends:* P1-02.
**Verify:** each gesture individually verified on device; seek overlay shows target time before commit; speed presets 0.25–4.0 restore on release; zoom persists per video.

**P1-04 — Notification + background (FR-PL-16/17/18).** `MediaSession`-style notification with artwork + chapter text; audio continues in background (audio focus); adaptive background polling (NFR-PERF-05). *Depends:* P1-02.
**Verify:** background the app ⇒ audio continues, notification controls work (play/pause/seek); home button ⇒ controls hidden ⇒ logcat shows polling interval doubled.

**P1-05 — Smart orientation (FR-OR-01..04).** 8 modes; rotation button works in every mode; per-video orientation persists across sessions (state DB). *Depends:* P1-02.
**Verify:** all 8 modes rotate correctly; kill app, reopen same video ⇒ same orientation choice applied.

**P1-06 — Control layout baseline (FR-LT-01/02/03, FR-PL-26/27).** The 14-entry button set per §2-OQ-2 (15 individual buttons); 4 zones (TL/TR/BL/BR) + portrait bottom row; separate landscape/portrait layouts; centralized More Sheet; in-player settings (10+ options, no leaving playback). *Depends:* P1-03.
**Verify:** each zone reassignable via in-player settings; portrait and landscape show different layouts; More Sheet exposes all buttons + settings.

**P1-07 — Position persistence (NFR-REL-01).** Save on pause/stop/background + every 5 s while playing (throttled); auto-resume; "Continue Watching" home data. Creates §5.3 schema. *Depends:* P1-01.
**Verify:** play to 1:23, force-kill, reopen ⇒ resume at ~1:23 (±5 s).

**P1-08 — Home screen (PRD §6.1).** Continue Watching + quick access (pinned folders, recent, downloads shortcut). Auto-scroll browser to last-played (FR-FB-06). *Depends:* P1-07.
**Verify:** Home shows continue cards with progress; tapping opens player at correct position; Files tab scrolls to the last-played video on open.

> **P1 gate (§8 G1) + AC-01.**

---

### P2 — Subtitles (PRD M2, weeks 7–10)

**P2-01 — Local tracks (FR-SB-08).** List built-in + sidecar tracks; explicit OFF state (cycle must be able to land on off, not just skip it); track switching. *Depends:* P1 gate.
**Verify:** video with 2 internal sub tracks + a sidecar `.ass` ⇒ all selectable, OFF reachable in one cycle step.

**P2-02 — Styling + font manager (FR-SB-03/06).** Full style surface (font, size, bold, italic, border, shadow, colors, justification, scale-by-window) exposed in in-player settings + Settings; font manager: add folder, reload, clear cache, default font. *Depends:* P2-01.
**Verify:** style changes apply live without restart; a font installed via manager is selectable and persists; cache clear removes rendered glyphs (verify re-render).

**P2-03 — Dual subtitles (FR-SB-01/02, FR-PL-05/06).** Primary + secondary with auto-offset; ASS override modes (smart force/scale) for secondary; subtitle drag gesture; subtitle zoom + dialogue-seek. *Depends:* P2-02.
**Verify:** two `.ass` files play simultaneously without overlap; dragging moves the chosen track only; zoom + tap-on-line seeks to that dialogue.
**Verify: AC-02.**

**P2-04 — Online search + TMDB (FR-SB-04/05).** Search via Wyzie, SubtitleHub (6 sources), and merged Hybrid mode; TMDB media search + season/episode browsing driving subtitle queries; results downloadable to sidecar folder. *Depends:* P2-01.
**Verify:** search a known show ⇒ results list; pick S01E02 via TMDB browse ⇒ episode subtitles offered; download persists next to the video.

**P2-05 — S2T hook (FR-SB-07, experimental).** Offline/Cloud Whisper integration is completed in P5-08; here only: UI entry point + Rust trait `SpeechToText` stub so P5 plugs in cleanly. *Depends:* P2-04.
**Verify:** entry point exists, disabled state shows "experimental — available in P5".

> **P2 gate (§8 G2) + AC-02.**

---

### P3 — Anime4K + Performance (PRD M3, weeks 11–13)

**P3-01 — Ship shaders (FR-A4K-06 + §9 risk-1).** Copy Anime4K GLSL + profile files into `assets/`, install to app-private dir on first launch (sandbox-safe, PRD §3.5 constraint), register with mpv with `opengl-pbo=yes`, `opengl-early-flush=no`. *Depends:* P2 gate.
**Verify:** on a clean install, shaders load with no absolute-path errors; `mpv` logs show shader list; app works on API 29–36.

**P3-02 — Tier manager (FR-A4K-01/02/03).** 7 tiers (Off, A, B, C, A+, B+, C+) with clean switching (no freeze/flash); decoder quality tiers Fast/Balanced/High applied per tier. *Depends:* P3-01.
**Verify:** tier switch < 1 s with no dropped frame spike; A+ on 1080p content holds ≥ 30 fps on a mid-range device.

**P3-03 — Guards (FR-A4K-04/05).** 4K/8K auto-disable; thermal monitor: 10 s sampling (Android thermal APIs; on API < 34 degrade to mpv frame-drop stats as proxy — log this in decision log), auto-downgrade tier before frame drops. *Depends:* P3-02.
**Verify:** open 4K video with tier A ⇒ auto-disabled with toast; heat the device (stress test) ⇒ tier steps down automatically before sustained frame-drops.

**P3-04 — Playback statistics (FR-PL-15, NFR-PERF-06).** Stats page 7: time/network/battery/thermals/CPU/memory/cache; polling backoff when paused. *Depends:* P3-03.
**Verify:** stats page live-updates during playback; pause ⇒ poll interval widens to 2 s (logcat).

**P3-05 — Performance validation (NFR-PERF-01..04, AC-09).** Test matrix: `gpu` vs `gpu-next`, with/without shaders; measure cold start, open time, battery (NFR-PERF-03), touch latency. Write results to `docs/perf-report.md`; default backend decision recorded (expect `gpu`). *Depends:* P3-03.
**Verify:** report exists with measured numbers; `gpu` baseline meets NFR-PERF-01/02/03/04 on the test device or deviations are logged with rationale.

> **P3 gate (§8 G3) + AC-03, AC-09.**

---

### P4 — Network & Torrent (PRD M4, weeks 14–18)

**P4-01 — Network protocols (FR-FB-10/11, NFR-REL-03).** SMB/FTP/WebDAV via `remotefs` integrated into the browser as root entries with credential storage; cover.jpg display (should); graceful error states (never crash on network fail). *Depends:* P3 gate.
**Verify:** mount an SMB share ⇒ tree browses; kill network mid-browse ⇒ error banner + retry, no crash.

**P4-02 — Torrent engine (FR-TR-01..03, NFR-REL-02, AC-04).** `librqbit`: open magnet/`.torrent` → pick individual media files → stream from partial + download in background; saved to `Torrents/` under configured download dir; Downloads screen; resume after restart (persist `librqbit` state; DHT path per §9 risk-3). *Depends:* P3 gate (torrent is independent of SMB; runs in phase order after P4-01).
**Verify:** magnet ⇒ streaming starts from partial data; kill app mid-download ⇒ after restart download resumes at last byte-count.
**Verify: AC-04.**

**P4-03 — Unified streaming (FR-TR-04).** One play() path for magnet, `.torrent`, HLS, MP4, YouTube URLs (dispatches to `Torrent`/`Ytdlp`/direct). RAM-storage mode for storage-limited devices. *Depends:* P4-02.
**Verify:** each URL type opens in the player from the unified hub.

**P4-04 — TMDB enrichment + cinematic UI (FR-TR-05/06/07/08/09/10).** Auto-enrich saved media (poster/backdrop/synopsis/year/type); detail bottom sheet (Watch Now / Resume / Copy Magnet); hero banner + Continue Watching + 2:3 cards (should); episode parser (anime numbering, S01E02, 1x02, quality tags); episode search/sort within multi-file torrents + watched marks. *Depends:* P4-02.
**Verify:** save a multi-episode magnet ⇒ episodes parsed, sortable, watched marks persist; detail sheet shows TMDB data with working "Resume".

**P4-05 — yt-dlp bridge (FR-TR-11/12, AC-05).** `youtubedl-android` embedded Python; `Ytdlp::extract` with quality controls (codec, resolution, FPS, container, audio bitrate) surfaced in settings; progress events; streaming or file output. *Depends:* P4-03.
**Verify:** YouTube URL ⇒ extraction succeeds and plays; quality selection respected (verify stream parameters in logs).
**Verify: AC-05.**

> **P4 gate (§8 G4) + AC-04, AC-05.**

---

### P5 — Advanced Features (PRD M5, weeks 19–24)

**P5-01 — AI providers (FR-AI-01/02/06).** OpenAI, Anthropic, Groq, OpenRouter, Together, OpenCode Zen; provider-specific models/protocols; keys in **Keystore** (NFR-SEC-02 — never plaintext); reasoning-safe parsing (strip reasoning blocks/code fences, validate structured responses before applying — NFR-SEC-03). *Depends:* P4 gate.
**Verify:** each provider reachable via a canned prompt from Settings → AI test; a malformed model response is rejected with a clear error, not applied.

**P5-02 — AI subtitle tools (FR-SB-09/10, FR-AI-03/04).** Translate subtitle text with custom prompt (applies to current subtitle stream or downloaded file); reformat subtitles with custom prompt (should). *Depends:* P5-01.
**Verify: AC-07** — translate an English subtitle to another language with a custom prompt; output replaces the track preview and can be saved.

**P5-03 — AI bulk rename (FR-AI-05).** Folder of files + prompt ⇒ rename plan (dry-run preview, then apply). *Depends:* P5-01.
**Verify:** 10 mixed-named files ⇒ sensible S/E naming; preview shows exact target names before apply; cancel leaves files untouched.

**P5-04 — Secure Folder (FR-SF-01..03, NFR-SEC-01, AC-06).** AES-256-GCM + Argon2 (PIN-derived); PIN with optional biometric; move/restore media; hideable entry point (e.g., long-press app title). *Depends:* P5-01 (for key-handling patterns).
**Verify: AC-06** — move a video in ⇒ gone from original location, visible only after PIN/biometric; restore round-trips without data loss; entry point can be hidden.

**P5-05 — Skip segments (FR-PL-14).** IntroDB / TIDB / AniSkip / SkipDB providers + user custom segments; toggle per provider; skip on hit with toast + "undo". *Depends:* P1 gate (player + in-player settings exist); scheduled in P5 per PRD M5.
**Verify:** with an IntroDB-matched episode ⇒ intro skipped on start; custom segment [00:00–00:45] skips.

**P5-06 — A-B loop / frame nav / bookmarks (FR-PL-12/13, FR-PLST-04).** A-B loop with on-screen markers; frame-by-frame + frame number display; bookmarks: long-press to add, list, rename, delete, resume. *Depends:* P4 gate (phase order).
**Verify:** loop A→B repeats visually; frame step shows frame number; bookmark survives app kill and is renameable.

**P5-07 — Custom zones & buttons (FR-LT-04, FR-UI-07).** Zone reassignment already in P1-06; here: user-defined buttons executing mpv text commands (no Lua/JS — OQ fixed); responsive sheets/panels finishing. *Depends:* P5-06.
**Verify:** add button "speed 1.5" with command `set speed 1.5` ⇒ appears in chosen zone and works; command errors surface as toast, never crash.

**P5-08 — Speech-to-subtitle (FR-SB-07, FR-AI-07).** Cloud + experimental local Whisper; complete the P2-05 stub: generate subtitles from audio track. *Depends:* P5-01.
**Verify:** generate subs for a 30 s clip via cloud provider; local mode runs on-device (quality/experimental badge shown).

**P5-09 — Playlists & media info (FR-PLST-01..05).** Auto-discover M3U/M3U8 (internal/SD/granted folders); refresh without duplicates; playlist covers (should); collapsible media info sheet (half-height in portrait). Note from PRD: removing a discovered playlist never deletes its source file; HLS manifests are not channel lists. *Depends:* P4-04.
**Verify:** add an `.m3u8` in a granted folder ⇒ appears in Playlists tab; re-scan produces no duplicates; Media Info sheet shows codec/size/paths.

**P5-10 — Screenshot templates (FR-PL-23).** Source/position/timestamp overlay options. *Depends:* P3 gate.
**Verify:** template "timestamp+source" produces a PNG with both overlays; file lands in configured dir.

> **P5 gate (§8 G5) + AC-06, AC-07.**

---

### P6 — Polish & Release (PRD M6, weeks 25–28)

**P6-01 — Themes (FR-UI-01/02/08/09).** Exactly two themes: **Dark AMOLED** (pure `#000000` bg, `#0A0A0A/#121212` surfaces) and **Light** (mpvRx original); theme tokens per PRD §6.2; "always dark controls" option; no Material 3 Expressive, no Material You. *Depends:* P5 gate.
**Verify: AC-08 (themes half).** Toggle themes; AMOLED shows true black; controls can stay dark in Light theme.

**P6-02 — Animations (FR-UI-03).** Fade/slide 150–200 ms everywhere; instant when system animations disabled. *Depends:* P6-01.
**Verify:** no spring/bounce anywhere; with system "animations off", transitions are instant.

**P6-03 — Micro-interactions (FR-UI-05/06 + deferred *should* items).** Adaptive toasts; media format badges under titles (source, resolution, video/audio, bit depth, channels); any deferred *should* items from earlier phases (FR-FB-04/05/07/08, FR-PL-09/20/25/23, FR-SB-10, FR-TR-05, FR-PLST-03, FR-UI-07). *Depends:* P6-02.
**Verify:** each deferred item individually verified; none block this task.

**P6-04 — In-player settings polish (FR-UI-04).** All 10+ in-player options audited against the 14-button list; More Sheet consolidation. *Depends:* P6-03.

**P6-05 — Test & coverage (NFR-MAINT-01/02).** Rust unit tests ≥ 60 % coverage on critical logic (parsers, state, a4k manager, ytdlp args, skip providers, secure crypto round-trip); UniFFI interface documented (NFR-MAINT-02); instrumentation smoke tests: browser open→play, subtitle dual, position resume. *Depends:* P6-04.
**Verify:** `cargo test` green with coverage report ≥ 60 % on `core/` critical modules (attach report to commit message or decision log).

**P6-06 — Perf & size audit (NFR-PERF-01/02, NFR-SIZE-01/02, AC-09).** Final cold-start / open-time / battery measurements; APK size vs original mpvRx; arm64-v8a as the default/priority ABI; strip debug symbols in release; unused features absent. *Depends:* P6-04.
**Verify:** measured numbers in `docs/perf-report.md` meet NFR-PERF-01/02/03; release APK ≤ original mpvRx size.

**P6-07 — Release.** Signed release build (APK + AAB); changelog; final pass of §10 acceptance criteria; verify §3.12 removed-feature audit (AC-10) — grep the codebase for removed-feature strings (HDR, cast, pip, syncplay, sleep timer, album view, jellyfin, navidrome, widget, Lua/Sora) ⇒ zero hits. *Depends:* P6-06.
**Verify: all of §10.**

> **P6 gate (§8 G6): project done.**

---

## 7. Risk Rules (from PRD §9 — agent behavior on known failure modes)

| # | Trigger | Agent action |
|---|---------|--------------|
| R1 | Shader load fails on device (absolute path blocked) | P3-01 already prevents this (assets→private dir). If it still fails: check `noexec` mount flags; fallback = ship shader list compiled into the crate, write to private dir at runtime. Log it. |
| R2 | `youtubedl-android` Python won't start | Fallback per §2: QuickJS/JNI bridge. Keep the `Ytdlp` trait stable so the fallback is a one-module swap. |
| R3 | `librqbit` DHT stalls on Android | Configure DHT file path under app-private storage; if still stalling, disable tracker persistence and force `dht-listen` off; verify against §8 G4 with a LAN tracker test instead. |
| R4 | Battery exceeds NFR-PERF-03 | Order of levers: (a) confirm `profile=fast` + `gpu`, (b) verify shaders off during measurement, (c) enable NFR-PERF-05 polling halving, (d) reconsider `gpu-next` with P3-05 data. Each lever logged. |
| R5 | Sustained frame-drops under Anime4K | Thermal guard (P3-03) should catch it; if it doesn't: lower the auto-downgrade trigger threshold (log the new threshold). |
| R6 | UniFFI Kotlin generation breaks | Fallback per §2: raw `jni` crate. Keep the UDL as the single source of truth for the API shape either way. |
| R7 | APK size over target | ABI split (arm64-only release), remove debug symbols, move yt-dlp Python assets to an optional download on first use, re-measure. |
| R8 | License issues | libmpv GPL/LGPL ⇒ link dynamically (shared `libmpv.so`); keep rqbit (Apache-2.0) and Anime4K (MIT) as-is; include `LICENSES/` notice file in the app. |

---

## 8. Phase Gates (agent must tick every box, then record results in the decision log)

Gates list the *Must* requirements that must be green. *Should* items may trail into P6-03 without failing a gate.

- **G0:** P0-01..05 verified; `dev.sh` one-command install works; fixture video plays; event stream observed.
- **G1:** FR-FB-01/02/03/06/09/12 · FR-PL-01–04, 07–10, 17–19, 24, 26 · FR-LT-01/02/03 · FR-OR-01–04 · FR-PLST-05 · **AC-01**.
- **G2:** FR-SB-01/02/03/04/05/06/08 (09 lands in G5) · FR-PL-05/06 · **AC-02**.
- **G3:** FR-A4K-01–06 · FR-PL-15 · NFR-PERF-01–06 · **AC-03, AC-09** (measured).
- **G4:** FR-TR-01–04, 06/07/08/09/10/11/12 · NFR-REL-02/03 · **AC-04, AC-05**.
- **G5:** FR-AI-01–06 · FR-AI-07/FR-SB-07 (experimental) · FR-SF-01–03 · FR-PL-12/13/14, 23 · FR-LT-04 · FR-PLST-01/02/04 · FR-SB-09 · **AC-06, AC-07**.
- **G6:** FR-UI all · deferred *should* items (P6-03) · NFR-MAINT-01/02 · release artifacts · **AC-01–AC-10**.

---

## 9. Requirement Coverage Map (audit aid — every FR/NFR lands in a task)

| Area | Tasks |
|------|-------|
| FR-FB-01,02,03,06,09,12 (Must) | P1-01 |
| FR-FB-04,05,07,08 (Should) | P1-01 sub-items → P6-03 if deferred |
| FR-FB-10,11 | P4-01 |
| FR-PL-02..04,07,08,10 | P1-03 |
| FR-PL-01 | P0-03 |
| FR-PL-05,06 | P2-03 |
| FR-PL-09 | P6-03 |
| FR-PL-11,21 | P1-03 sub-items |
| FR-PL-16,17,18 | P1-04 |
| FR-PL-19,20 | P1-02 |
| FR-PL-22 | P3-05 |
| FR-PL-23 | P5-10 |
| FR-PL-24 | P1-03 |
| FR-PL-25 | P6-03 |
| FR-PL-26,27 | P1-06, P6-04 |
| FR-PL-12,13 | P5-06 |
| FR-PL-14 | P5-05 |
| FR-PL-15 | P3-04 |
| FR-LT-01,02,03,05 | P1-06 |
| FR-LT-04 | P5-07 |
| FR-SB-01,02,05,08 | P2-03/P2-04 |
| FR-SB-03,06 | P2-02 |
| FR-SB-04 | P2-04 |
| FR-SB-07 | P2-05 (stub) + P5-08 |
| FR-SB-09,10 | P5-02 |
| FR-A4K-01..06 | P3-01..03 |
| FR-TR-01..03 | P4-02 |
| FR-TR-04 | P4-03 |
| FR-TR-05 | P4-04 (should) |
| FR-TR-06,07 | P4-04 |
| FR-TR-08,09 | P4-04 |
| FR-TR-10 | P4-04 |
| FR-TR-11,12 | P4-05 |
| FR-SF-01..03 | P5-04 |
| FR-AI-01,02,06 | P5-01 |
| FR-AI-03 | P5-02 |
| FR-AI-04 | P5-02 |
| FR-AI-05 | P5-03 |
| FR-AI-07 | P5-08 |
| FR-OR-01..04 | P1-05 |
| FR-PLST-01,02,04,05 | P5-09 |
| FR-PLST-03 | P5-09 (should) |
| FR-UI-01,02 | P6-01 |
| FR-UI-03 | P6-02 |
| FR-UI-04 | P6-04 |
| FR-UI-05,06 | P6-03 |
| FR-UI-07 | P5-07 |
| FR-UI-08,09 | P6-01 |
| NFR-PERF-01..04 | P3-05, P6-06 |
| NFR-PERF-05 | P1-04 |
| NFR-PERF-06 | P3-04 |
| NFR-SIZE-01,02 | P6-06 |
| NFR-SEC-01 | P5-04 |
| NFR-SEC-02,03 | P5-01 |
| NFR-COMP-01 | P0-01 (minSdk 29) |
| NFR-COMP-02 | P6-06 |
| NFR-COMP-03 | P0-03 |
| NFR-COMP-04 | P4-05 |
| NFR-REL-01 | P1-07 |
| NFR-REL-02 | P4-02 |
| NFR-REL-03 | P4-01 |
| NFR-MAINT-01,02 | P6-05 |
| NFR-MAINT-03 | global (rule 9) |
| NFR-PRIV-01,02 | global (rule 10) + P6-07 audit |

---

## 10. Acceptance Criteria (PRD §10) — final audit

| AC | Verified at |
|----|-------------|
| AC-01 open folder → play | G1 |
| AC-02 dual subs + auto-offset | G2 |
| AC-03 A4K smooth toggle + 4K/8K guard | G3 |
| AC-04 torrent magnet stream/download + resume | G4 |
| AC-05 yt-dlp YouTube extract+play | G4 |
| AC-06 Secure Folder PIN round-trip | G5 |
| AC-07 AI subtitle translation w/ custom prompt | G5 |
| AC-08 two themes + light animations | G6 |
| AC-09 battery within NFR-PERF-03 | G3 (measured), G6 (confirmed) |
| AC-10 no removed features present | G6 (grep audit, P6-07) |

---

## 11. Definition of Done (project level)

1. All gates G0–G6 ticked, recorded in `docs/decision-log.md`.
2. `cargo fmt/clippy/test` green; ≥ 60 % coverage on core critical modules.
3. Release APK + AAB, arm64-v8a, signed; size ≤ original mpvRx.
4. `docs/perf-report.md` with all NFR-PERF numbers measured, not estimated.
5. AC-01..AC-10 all pass on the user's device.
6. Zero code path referencing a removed feature (AC-10 grep clean).
