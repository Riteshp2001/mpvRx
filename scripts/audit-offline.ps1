<#
.SYNOPSIS
  Complete offline Compose audit for mpvRx: ktlint + Compose compiler reports +
  Android Lint locally, Perfetto trace analysis offline,
  Macrobenchmark via the motionbench harness when it is present (perf/compose-motion).

.DESCRIPTION
  Static analysis finds potential problems; traces tell which ones actually cause lag.
  This script runs the static passes, parses their reports into one summary
  (build/audit/compose-audit.md/.json), and optionally captures/analyzes a Perfetto trace.

  First run needs network once for any uncached dependencies; add -Online for that run.
  Every later run is fully --offline.

.PARAMETER Variant
  Build variant to compile/lint. Default standardDebug.

.PARAMETER Online
  Allow Gradle to fetch dependencies (first run only).

.PARAMETER SkipKtlint
.PARAMETER SkipLint

.PARAMETER Trace
  Existing .perfetto-trace to analyze offline with trace_processor_shell.

.PARAMETER TraceProcessor
  Path to trace_processor_shell. Default: $env:TRACE_PROCESSOR_SHELL, else PATH lookup.

.PARAMETER CaptureTrace
  Capture a trace from a device using scripts/perfetto/mpvrx.pbtxt, then analyze it.

.PARAMETER TraceSeconds
  Capture duration for -CaptureTrace. Default 30.

.PARAMETER Device
  adb serial for -CaptureTrace / -Macrobench.

.PARAMETER Macrobench
  Run the motionbench Macrobenchmark suite. Requires the motionbench module
  (branch perf/compose-motion, -PmotionBench) and VIDEO_URI/AUDIO_URI/TRACK/
  SUBTITLE/SEEK_Y env vars for media scenarios. See docs/Motion.md on that branch.

.EXAMPLE
  .\scripts\audit-offline.ps1 -Online            # first run: fetch uncached dependencies
  .\scripts\audit-offline.ps1                    # offline reruns
  .\scripts\audit-offline.ps1 -Trace .\trace.perfetto-trace
  .\scripts\audit-offline.ps1 -CaptureTrace -Device <serial> -TraceSeconds 30
#>
[CmdletBinding()]
param(
  [string] $Variant = 'standardDebug',
  [switch] $Online,
  [switch] $SkipKtlint,
  [switch] $SkipLint,
  [string] $Trace,
  [string] $TraceProcessor = $env:TRACE_PROCESSOR_SHELL,
  [switch] $CaptureTrace,
  [int] $TraceSeconds = 30,
  [string] $Device,
  [switch] $Macrobench
)

$ErrorActionPreference = 'Continue'
$repo = Split-Path -Parent $PSScriptRoot
$gradlew = Join-Path $repo 'gradlew.bat'
$appBuild = Join-Path $repo 'app\build'
$outDir = Join-Path $appBuild 'audit'
New-Item -ItemType Directory -Force -Path $outDir | Out-Null

if (-not $env:ANDROID_HOME -and (Test-Path "$env:LOCALAPPDATA\Android\Sdk")) {
  $env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
}

$gradleBase = @('--console=plain')
if (-not $Online) { $gradleBase += '--offline' }

$results = [ordered]@{}
$notes = New-Object System.Collections.Generic.List[string]
$failed = $false

function Invoke-Gradle([string] $Label, [string[]] $TaskArgs) {
  Write-Host "`n== $Label ==" -ForegroundColor Cyan
  # Pipe through Write-Host so Gradle output does not pollute the boolean return
  # value (callers assign it: `$ok = Invoke-Gradle ...`).
  & $gradlew @gradleBase @TaskArgs | ForEach-Object { Write-Host "$_" }
  $ok = $LASTEXITCODE -eq 0
  $results[$Label] = if ($ok) { 'pass' } else { 'FAIL' }
  if (-not $ok) { $script:failed = $true }
  return $ok
}

function Variant-Task([string] $Prefix) {
  # standardDebug -> compileStandardDebugKotlin / lintStandardDebug
  $cap = $Variant.Substring(0, 1).ToUpper() + $Variant.Substring(1)
  return ":app:$Prefix$cap"
}

# --- 1. ktlint (existing) ---------------------------------------------------
if (-not $SkipKtlint) {
  $ktlintOk = Invoke-Gradle 'ktlint' @(':app:ktlintCheck')
  if (-not $ktlintOk) {
    # Reports contain ANSI colour codes; total violations across source sets.
    $ktlintDir = Join-Path $appBuild 'reports\ktlint'
    $violations = 0
    if (Test-Path $ktlintDir) {
      foreach ($r in Get-ChildItem $ktlintDir -Recurse -File -Filter '*.txt') {
        $raw = (Get-Content $r.FullName -Raw) -replace "\e\[[0-9;]*m", ''
        $violations += @($raw -split "`n" | Where-Object { $_ -match '\.kt:\d+:\d+:' }).Count
      }
    }
    $results['ktlint-detail'] = [ordered]@{ violations = $violations; report_dir = $ktlintDir }
    $notes.Add("ktlint: $violations violations (see $ktlintDir). Main-source violations are the ones that gate this audit; test-source violations are reported as-is.")
  }
} else { $results['ktlint'] = 'skipped' }

# --- 2. Compose compiler reports -------------------------------------------
Write-Host "`n== Compose compiler reports ($Variant) ==" -ForegroundColor Cyan
# --rerun-tasks: incremental compilation emits partial reports (only changed files),
# which would silently understate unstable/non-skippable counts.
$reportsOk = Invoke-Gradle 'compiler-reports' @("-PcomposeReports", "$(Variant-Task 'compile')Kotlin", '--rerun-tasks')
$reportDir = Join-Path $appBuild 'compose-reports'
$metricsDir = Join-Path $appBuild 'compose-metrics'
$reportStats = [ordered]@{}
if ($reportsOk -and (Test-Path $reportDir)) {
  foreach ($f in Get-ChildItem $reportDir -Recurse -File) {
    $text = Get-Content $f.FullName -Raw -ErrorAction SilentlyContinue
    if (-not $text) { continue }
    $entry = [ordered]@{
      unstable_lines     = ([regex]::Matches($text, '(?im)^[^\r\n]*\bunstable\b')).Count
      stable_lines       = ([regex]::Matches($text, '(?im)^[^\r\n]*\bstable\b(?!.*unstable)')).Count
      not_skippable      = ([regex]::Matches($text, '(?im)skippable:\s*false|non-skippable|not skippable')).Count
      not_restartable    = ([regex]::Matches($text, '(?im)restartable:\s*false|non-restartable|not restartable')).Count
    }
    if ($f.Name -like '*.csv') {
      # *-composables.csv: package,name,composable,skippable,restartable,... (0/1)
      $rows = @(Import-Csv $f.FullName | Where-Object { $_.composable -eq '1' })
      $entry['csv_total'] = $rows.Count
      $entry['csv_skippable'] = @($rows | Where-Object { $_.skippable -eq '1' }).Count
      $entry['csv_not_skippable'] = @($rows | Where-Object { $_.skippable -eq '0' -and $_.restartable -eq '1' }).Count
      $entry['csv_restartable'] = @($rows | Where-Object { $_.restartable -eq '1' }).Count
      $entry['csv_not_restartable'] = @($rows | Where-Object { $_.restartable -eq '0' }).Count
    }
    $reportStats[$f.Name] = $entry
  }
}
$results['compiler-reports-detail'] = $reportStats
$unstableSamples = @()
if (Test-Path $reportDir) {
  foreach ($f in Get-ChildItem $reportDir -Recurse -File -Filter '*class*') {
    Get-Content $f.FullName | Where-Object { $_ -match '\bunstable\b' } |
      Select-Object -First 15 | ForEach-Object { $unstableSamples += $_.Trim() }
  }
}

# --- 3. Android Lint ----------------------------------------------------------
$lintOk = $true
if (-not $SkipLint) {
  $lintOk = Invoke-Gradle 'android-lint' @((Variant-Task 'lint'))
} else { $results['android-lint'] = 'skipped' }
# Parse whatever XML is on disk (current run, or a previous one when -SkipLint).
$lintXml = Join-Path $appBuild "reports\lint-results-$Variant.xml"
$lintSummary = [ordered]@{}
if (Test-Path $lintXml) {
  [xml] $lint = Get-Content $lintXml
  $issues = @($lint.issues.issue)
  $lintSummary['total'] = $issues.Count
  $lintSummary['by_severity'] = @($issues | Group-Object severity | ForEach-Object { @{ $_.Name = $_.Count } })
  $lintSummary['top_ids'] = @($issues | Group-Object id | Sort-Object Count -Descending |
    Select-Object -First 25 | ForEach-Object { [ordered]@{ id = $_.Name; count = $_.Count } })
  # Compose-specific ids (subset pattern; full list in the XML report).
  $composePattern = 'Modifier|CoroutineLaunch|Unstable|RememberInComposition|MultipleHoldingLambdas|UnnecessaryLambda'
  $lintSummary['compose_rules'] = @($issues | Where-Object { $_.id -match $composePattern } |
    Group-Object id | Sort-Object Count -Descending |
    ForEach-Object { [ordered]@{ id = $_.Name; count = $_.Count } })
} else {
  $notes.Add("Lint XML not found at $lintXml (lint exit ok=$lintOk).")
}
$results['android-lint-detail'] = $lintSummary

# --- 4. Perfetto: capture (optional) + offline analysis ---------------------
$traceToAnalyze = $Trace
if ($CaptureTrace) {
  $adbPrefix = @()
  if ($Device) { $adbPrefix = @('-s', $Device) }
  $cfg = Get-Content (Join-Path $PSScriptRoot 'perfetto\mpvrx.pbtxt') -Raw
  $cfg = $cfg -replace 'duration_ms:\s*\d+', "duration_ms: $($TraceSeconds * 1000)"
  $localCfg = Join-Path $outDir 'mpvrx.pbtxt'
  # Perfetto's proto parser rejects a UTF-8 BOM, which PS 5.1 Set-Content -Encoding utf8 emits.
  [System.IO.File]::WriteAllText($localCfg, $cfg, (New-Object System.Text.UTF8Encoding $false))
  Write-Host "`n== Perfetto capture (${TraceSeconds}s) ==" -ForegroundColor Cyan
  # Some devices deny perfetto reading /data/local/tmp configs; /data/misc/perfetto-configs is the sanctioned dir.
  & adb @adbPrefix push $localCfg /data/misc/perfetto-configs/mpvRx.pbtxt
  & adb @adbPrefix shell perfetto --txt -c /data/misc/perfetto-configs/mpvRx.pbtxt -o /data/misc/perfetto-traces/mpvRx.perfetto-trace
  $traceToAnalyze = Join-Path $outDir 'mpvRx.perfetto-trace'
  & adb @adbPrefix pull /data/misc/perfetto-traces/mpvRx.perfetto-trace $traceToAnalyze
  $results['perfetto-capture'] = if (Test-Path $traceToAnalyze) { 'pass' } else { 'FAIL' }
}

$perfettoOut = @()
if ($traceToAnalyze -and (Test-Path $traceToAnalyze)) {
  if (-not $TraceProcessor) {
    $cmd = Get-Command trace_processor_shell -ErrorAction SilentlyContinue
    if ($cmd) { $TraceProcessor = $cmd.Source }
  }
  if ($TraceProcessor -and (Test-Path $TraceProcessor)) {
    Write-Host "`n== Perfetto analysis (offline) ==" -ForegroundColor Cyan
    foreach ($sql in @('frame-timing.sql', 'mpvrx-slices.sql')) {
      $perfettoOut += "### $sql"
      # trace_processor_shell prints results and diagnostics to stderr; unwrap the
      # PowerShell ErrorRecords to their plain messages so the summary stays readable.
      $rawLines = & $TraceProcessor -q (Join-Path $PSScriptRoot "perfetto\$sql") $traceToAnalyze 2>&1 |
        ForEach-Object {
          if ($_ -is [System.Management.Automation.ErrorRecord]) { $_.Exception.Message } else { "$_" }
        }
      $perfettoOut += ($rawLines | Out-String)
    }
    $results['perfetto-analysis'] = 'pass'
  } else {
    $results['perfetto-analysis'] = 'trace_processor_shell not found'
    $notes.Add("Trace kept at $traceToAnalyze. Install trace_processor_shell once, then run: trace_processor_shell -q scripts\perfetto\frame-timing.sql `"`" and mpvrx-slices.sql.")
  }
} elseif ($CaptureTrace) {
  $results['perfetto-analysis'] = 'FAIL (no trace pulled)'
  $failed = $true
} else {
  $results['perfetto-analysis'] = 'skipped (pass -Trace <file> or -CaptureTrace)'
}

# --- 5. Macrobenchmark (motionbench harness, perf/compose-motion) -----------
if ($Macrobench) {
  if (Test-Path (Join-Path $repo 'motionbench')) {
    $mbArgs = @('-PmotionBench', '-PtargetAbi=arm64-v8a', ':motionbench:connectedReleaseAndroidTest',
      '-Pandroid.testInstrumentationRunnerArguments.class=app.gyrolet.motionbench.MotionBench')
    foreach ($pair in @(@('VIDEO_URI', 'video'), @('AUDIO_URI', 'audio'), @('TRACK', 'trackTitle'),
        @('SUBTITLE', 'subtitleTitle'), @('SEEK_Y', 'seekY'))) {
      if ((Get-Item "env:$($pair[0])" -ErrorAction SilentlyContinue).Value) {
        $mbArgs += "-Pandroid.testInstrumentationRunnerArguments.$($pair[1])=$((Get-Item "env:$($pair[0])").Value)"
      }
    }
    Invoke-Gradle 'macrobenchmark' $mbArgs | Out-Null
  } else {
    $results['macrobenchmark'] = 'not on this branch (use perf/compose-motion)'
    $notes.Add('motionbench module not present here; check out perf/compose-motion to run Macrobenchmark journeys. Its JSON/traces also feed the Perfetto step above.')
  }
} else { $results['macrobenchmark'] = 'skipped' }

# --- Summary ------------------------------------------------------------------
$md = New-Object System.Collections.Generic.List[string]
$md.Add("# mpvRx offline Compose audit")
$md.Add('')
$md.Add("Variant: ``$Variant`` | Offline: ``$(-not $Online)`` | $(Get-Date -Format 'yyyy-MM-dd HH:mm')")
$md.Add('')
$md.Add('Static passes find candidates; Perfetto/Macrobenchmark traces confirm which candidates actually jank. Cross-check unstable/non-skippable findings below against `mpvRx:*` slices and per-layer frame timing.')
$md.Add('')
$md.Add('## Step results')
foreach ($k in $results.Keys) { if ($k -notlike '*-detail') { $md.Add("- $k : $($results[$k])") } }
$md.Add('')
$md.Add('## Compiler reports (app/build/compose-reports, app/build/compose-metrics)')
foreach ($k in $reportStats.Keys) {
  $s = $reportStats[$k]
  $line = "- ``$k`` : unstable=$($s.unstable_lines) stable=$($s.stable_lines) not_skippable=$($s.not_skippable) not_restartable=$($s.not_restartable)"
  if ($s.Contains('csv_total')) {
    $line += " | csv: total=$($s.csv_total) skippable=$($s.csv_skippable) restartable_not_skippable=$($s.csv_not_skippable) not_restartable=$($s.csv_not_restartable)"
  }
  $md.Add($line)
}
if ($unstableSamples.Count -gt 0) {
  $md.Add('')
  $md.Add('Sample unstable declarations:')
  $md.Add('```')
  $unstableSamples | ForEach-Object { $md.Add($_) }
  $md.Add('```')
}
$md.Add('')
$md.Add('## Android Lint')
if ($lintSummary) {
  $md.Add("- total issues: $($lintSummary['total'])")
  $md.Add('- top ids:')
  foreach ($t in $lintSummary['top_ids']) { $md.Add("  - $($t.id) : $($t.count)") }
  $md.Add('- Compose-specific ids seen:')
  foreach ($t in $lintSummary['compose_rules']) { $md.Add("  - $($t.id) : $($t.count)") }
}
$md.Add('')
$md.Add('## Perfetto (offline)')
if ($perfettoOut.Count -gt 0) { $perfettoOut | ForEach-Object { $md.Add($_) } }
else { $md.Add('(no trace analyzed; pass -Trace <file> or -CaptureTrace)') }
if ($notes.Count -gt 0) {
  $md.Add('')
  $md.Add('## Notes')
  $notes | ForEach-Object { $md.Add("- $_") }
}
$mdPath = Join-Path $outDir 'compose-audit.md'
$md | Set-Content -Path $mdPath -Encoding utf8
$results | ConvertTo-Json -Depth 6 | Set-Content -Path (Join-Path $outDir 'compose-audit.json') -Encoding utf8

Write-Host "`nAudit summary: $mdPath"
exit ([int] $failed)
