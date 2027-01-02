# Offline Compose audit

One command runs the static passes and (optionally) analyzes a Perfetto trace offline:

```powershell
.\scripts\audit-offline.ps1 -Online   # first run only: fetches any uncached dependencies
.\scripts\audit-offline.ps1           # fully offline reruns
```

Output: `app/build/audit/compose-audit.md` (+ `.json`). Exit code is non-zero only if a
Gradle step itself fails. Android Lint is configured `abortOnError = false`, so its job is
reporting, not gating.

| Pass | What it proves | Output |
|---|---|---|
| ktlint (`:app:ktlintCheck`, existing) | Formatting/style | Gradle log |
| Compose compiler reports (`-PcomposeReports`, opt-in; `-PmotionReports` accepted for the `perf/compose-motion` harness) | Compiler-confirmed stable/unstable, restartable, skippable | `app/build/compose-reports`, `app/build/compose-metrics` |
| Android Lint (`:app:lintStandardDebug`, incl. built-in Compose checks) | Lifecycle/resource/correctness plus Compose anti-patterns (modifier params, unstable params, reused modifiers) | `app/build/reports/lint-results-standardDebug.xml` |

Static results are candidates only. Which of them actually jank is decided by traces:

## Perfetto (offline analysis, optional device capture)

```powershell
.\scripts\audit-offline.ps1 -CaptureTrace -Device <serial> -TraceSeconds 30
.\scripts\audit-offline.ps1 -Trace .\app\build\audit\mpvRx.perfetto-trace
```

- Capture uses `scripts/perfetto/mpvrx.pbtxt`: app atrace (including the existing
  `mpvRx:*` slices from `PlaybackPerformanceTrace`), sched/power ftrace, FrameTimeline +
  SurfaceFlinger, process stats.
- Analysis needs `trace_processor_shell` once on `PATH` (or `-TraceProcessor <path>` /
  `TRACE_PROCESSOR_SHELL`). It is then fully offline.
- Queries: `scripts/perfetto/frame-timing.sql` (per-layer frame p50/p90/p95/p99, jank %,
  overrun; ported from `perf/compose-motion`) and `scripts/perfetto/mpvrx-slices.sql`
  (`mpvRx:*` counts/durations, longest main-thread slices).
- Verified on a Vivo/Android 17 device: both queries execute and app slices capture, but
  `actual_frame_timeline_slice` came back empty from the `android.frames`/
  `android.surfacefinger` sources there, so the per-layer query returns no rows on that
  device. Treat empty frame-timeline output as "source blocked", not "no jank"; use the
  slice queries (and Macrobenchmark on `perf/compose-motion`) instead.

## Macrobenchmark (perf/compose-motion)

The motion journeys live in the `motionbench` module on `perf/compose-motion`. From that
branch (or a worktree of it):

```powershell
$env:VIDEO_URI='content://...'; $env:AUDIO_URI='content://...'
$env:TRACK='...'; $env:SUBTITLE='...'; $env:SEEK_Y='0.87'
.\scripts\audit-offline.ps1 -Macrobench
```

On other branches the audit records this as not-present instead of failing. Macrobenchmark
JSON/traces land in `motionbench/build/outputs/`; feed the trace into the Perfetto step
above. Full device procedure: `docs/Motion.md` on `perf/compose-motion`.

Not included, deliberately: Detekt (ktlint already covers style; add only if a specific
complexity/architecture rule is wanted) and a separate Stability Analyzer plugin (the
compiler reports above are the same compiler verdicts; unstable-parameter samples are
extracted into the audit summary).
