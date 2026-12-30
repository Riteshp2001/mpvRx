# RE-MPVRX: removal log

Every removal is a full deletion (code, resources, manifest entries, Gradle dependencies). Nothing is hidden behind flags.

## Phase 1 — identity (PR #1)
- `applicationId` → `app.gyrolet.mpvrx.re`; Play flavor → `com.gyrolet.mpvrx.re`.
- App name → `RE-MPVRX` (debug: `RE-MPVRX-Debug`).
- Default launcher icon → `ic_launcher_re` (indigo backdrop).
- In-app update check: `ENABLE_UPDATE_FEATURE=false` in all flavors (flag-off; code removal is still pending).

## Phase 2 — Level 1 (in progress)

### Done
| Item | What was removed |
|---|---|
| Google Cast | `ui/cast/` package (all 9 files), Cast player button and its layout migration, `CastPlaybackController` wiring in `PlayerActivity`, Cast/MediaRouter activities, `MediaTransferReceiver`, `OPTIONS_PROVIDER` meta-data, `play-services-cast-framework` dependency and version catalog entries, `cast_expanded_controls` menu, the Cast open-source credit, Cast icon, and Cast strings. |
| All languages except English | `values-ar`, `values-de`, `values-es`, `values-fr`, `values-hi`, `values-ja`, `values-pt-rBR`, `values-ru`, `values-uk`, `values-zh-rCN`. |
| In-app language picker | `AppLanguage` enum and its list item in Advanced settings, its search entries and anchors (indices of later Advanced items shifted by one), `pref_app_language_*` strings (except the restart button label, still used by settings import). |
| Statistics translation pipeline | `ui/player/StatisticsTranslations.kt`, `PlaybackSession.updateStatisticsLanguage`, its calls in `App` and `MPVView`, and `values/stats.xml`'s `stats_lua_labels` array with its 250 `stats_lua_*` label strings. The Lua overlay falls back to English when no labels are supplied (`labels[text] or text`). |

### Pending (Level 1)
- Anime4K (presets, tiers, 4K/8K guard, thermal throttling)
- Ambient Mode (GLOW, FRAME_EXTEND, shader cache)
- Video Compressor
- Sora Code Editor (keep Config Editor)
- Custom User Buttons (Lua/JS runtime, Lua modules)
- AI Integration (providers, subtitle translation, renaming)
- Speech-to-Subtitle (cloud and Whisper)
- Syncplay
- Audiobook Library
- Jellyfin client
- Navidrome / Subsonic client
- Themes beyond Default, Dynamic, AMOLED Pure Black, Catppuccin

### Known leftovers (to clean up with their owning feature)
- `assets/mpv/stats.lua` still observes `user-data/mpvrx/statistics-language`. It is inert without the property and will be removed with the statistics overlay refactor.
- `CHANGE_WIFI_MULTICAST_STATE` is kept because `LocalServerDiscovery` uses it.

## Settings migration
Android does not let one app read another app's private data, so settings cannot be copied directly from mpvRx. An export/import flow is planned as a separate change.

## Verification status
The sandbox has no JDK/Android SDK, and Gradle/Maven hosts are not reachable, so these changes have not been compiled locally. CI is the first build check. Static checks run locally: no dangling `R.string` references (except `android.R.string`), no unused imports in edited Kotlin files, and no remaining references to the removed classes.
