# Security audit remediation (branch `security-audit`)

Source audited: `9d23f446e742ae3cec0bba830d1e4d93b41a92b6`. Fixes below are source-level
remediations for the candidates raised by the full Cloudflare `security-audit` workflow.
Findings that required device/runtime observation were kept as `needs_validation` in the
audit artifacts; the fixes enforce the missing invariant in code.

## Patched findings

| Finding | Fix |
|---|---|
| Exported `PlayerActivity` + `local_media_path` could read app-private Secure Folder media | Added process-local origin proof (`ui/player/PlaybackIntentAuth.kt`); all four internal launch sites tag their intents, and `parsePathFromIntent` rejects `filesDir`/`cacheDir` paths unless the intent carries the proof. |
| Settings backup exported/imported Secure Folder PIN hashes, AI/Seerr API keys and gate flags | `SettingsManager` now treats `secure_folder_*`, `seerr_api_key` and `ai_*api_key` keys as non-transferable in both export and import. |
| Script curl bridge logged full request JSON (headers/body) into in-app logs and crash reports | `ScriptCurlBridge.handleRequest` logs only a size hint; parse errors no longer echo input. |
| Script curl bridge had no destination restriction and no request-body cap | Rejects loopback/link-local/any-local destinations; request body bounded to the existing 8 MiB cap. |
| Jellyfin `api_key` forwarded to a server-supplied absolute `DeliveryUrl` | `JellyfinClient.getSubtitleTracks` now requires same scheme/host/port before attaching the token; failure logs strip `api_key`/`token`/`access_token` values. |
| Navidrome/Audiobookshelf accepted absolute URLs from responses and sent tokens to them | `ServerUrlUtils.isSameOrigin` gates absolute cover art and track URLs; cross-origin values fall back to configured-server endpoints. |
| Subtitle provider download and ZIP extraction retained unbounded decompressed entries | Wyzie download streams with a 64 MiB ceiling; `SubtitleArchiveExtractor` caps candidate count (32) and aggregate retained bytes (96 MiB). |
| Audiobook cover URL accepted arbitrary provider hosts and buffered the body before the size check | `AudiobookCoverFetcher` allows only the known Apple/iTunes and OpenLibrary image hosts over HTTPS and bounds the read to 16 MiB before decoding. |
| Spotify token WebView bridge callable from any loaded origin | Navigation restricted to Spotify HTTPS hosts; hook injected only on allowed origins; bridge checks the current URL at call time; file/content access disabled. |
| Sideload `text/plain` SEND routed arbitrary URLs to yt-dlp | `SharedUrlExtractor.isAllowedExtractorUrl` applies the extractor-site host allow-list to shared text in yt-dlp builds. |
| yt-dlp runtime installed from a mutable URL with only a `--version` check | `setup.py` now fetches release metadata and verifies the downloaded executable against the published SHA-256 before promotion. |

## Notes

- No target code was executed during the audit or remediation: this host has no OS-enforced
  sandbox, Android SDK, emulator or build cache. Compile/device verification is required.
- Defense-in-depth items that are not boundary violations (e.g. broad FileProvider
  `root-path`, global cleartext/user-CA trust, single-iteration PIN hashing, missing PIN
  lockout) are documented in the audit artifacts and not changed here.
