#!/usr/bin/env bash
# SPDX-License-Identifier: AGPL-3.0-or-later
# Run only on a test phone with both debug APKs installed and no active playback.
# Usage: bash scripts/benchmark-blood-device.sh OUT COMPOSE_X COMPOSE_Y BLOOD_X BLOOD_Y
set -euo pipefail
out="${1:?output directory}"
cx="${2:?Compose button x}" cy="${3:?Compose button y}"
bx="${4:?Blood button x}" by="${5:?Blood button y}"
for coord in "$cx" "$cy" "$bx" "$by"; do
  [[ "$coord" =~ ^[0-9]+$ ]] || { echo "Coordinates must be nonnegative integers" >&2; exit 2; }
done
adb_bin="${ADB:-adb}"
compose="${MPVRX_DEBUG_PACKAGE:-app.gyrolet.mpvrx}"
blood=app.gyrolet.mpvrx.bloodlab
"$adb_bin" get-state >/dev/null
sdk=$("$adb_bin" shell getprop ro.build.version.sdk | tr -d '\r')
(( sdk >= 31 )) || { echo "Android 12+ is required for FrameTimeline" >&2; exit 2; }
"$adb_bin" shell pm path "$compose" | grep -q '^package:'
"$adb_bin" shell pm path "$blood" | grep -q '^package:'
mkdir -p "$out"
session="mpvrx_blood_bench_$(date +%s)_$$"
remote="/data/local/tmp/$session"
"$adb_bin" shell mkdir -p "$remote"
cleanup() { "$adb_bin" shell rm -r "$remote" >/dev/null 2>&1 || true; }
trap cleanup EXIT
cat > "$out/trace-config.pbtxt" <<'PB'
buffers { size_kb: 32768 fill_policy: RING_BUFFER }
data_sources {
  config { name: "android.surfaceflinger.frametimeline" }
}
data_sources {
  config {
    name: "linux.ftrace"
    ftrace_config {
      ftrace_events: "sched/sched_switch"
      ftrace_events: "sched/sched_wakeup"
      ftrace_events: "power/cpu_frequency"
      atrace_categories: "gfx"
      atrace_categories: "view"
      atrace_categories: "input"
    }
  }
}
data_sources {
  config {
    name: "linux.process_stats"
    process_stats_config { proc_stats_poll_ms: 1000 }
  }
}
duration_ms: 35000
PB
"$adb_bin" push "$out/trace-config.pbtxt" "$remote/config.pbtxt" >/dev/null
"$adb_bin" shell getprop ro.product.model > "$out/model.txt"
"$adb_bin" shell getprop ro.build.version.release > "$out/android.txt"
"$adb_bin" shell wm size > "$out/display-size.txt"
"$adb_bin" shell dumpsys display > "$out/display.txt"
"$adb_bin" shell dumpsys battery > "$out/battery-before.txt"
for setting in window_animation_scale transition_animation_scale animator_duration_scale; do
  printf '%s=' "$setting" >> "$out/animation-scales.txt"
  "$adb_bin" shell settings get global "$setting" >> "$out/animation-scales.txt"
done
capture() {
  local label="$1" package="$2" component="$3" x="$4" y="$5"
  echo "Capturing $label; keep the device unlocked and avoid touching it."
  "$adb_bin" shell am start -W -n "$component" > "$out/$label-launch.txt"
  sleep 3
  "$adb_bin" shell perfetto --txt -c "$remote/config.pbtxt" -o "$remote/$label.pftrace" > "$out/$label-perfetto.txt" 2>&1 &
  local capture_pid=$!
  sleep 2
  for i in {1..10}; do
    "$adb_bin" shell input tap "$x" "$y"
    sleep 1
  done
  wait "$capture_pid"
  "$adb_bin" pull "$remote/$label.pftrace" "$out/$label.pftrace" >/dev/null
  "$adb_bin" shell dumpsys meminfo "$package" > "$out/$label-memory.txt"
  "$adb_bin" shell dumpsys thermalservice > "$out/$label-thermal.txt"
  # Return to the launcher and allow the device to cool; no force-stop or settings changes.
  "$adb_bin" shell input keyevent KEYCODE_HOME
  sleep "${BLOOD_BENCH_COOLDOWN_SECONDS:-30}"
}
for round in 1 2 3; do
  if (( round % 2 )); then
    capture "compose-$round" "$compose" "$compose/.benchmark.ComposeWaveformActivity" "$cx" "$cy"
    capture "blood-$round" "$blood" "$blood/android.app.NativeActivity" "$bx" "$by"
  else
    capture "blood-$round" "$blood" "$blood/android.app.NativeActivity" "$bx" "$by"
    capture "compose-$round" "$compose" "$compose/.benchmark.ComposeWaveformActivity" "$cx" "$cy"
  fi
done
"$adb_bin" shell dumpsys battery > "$out/battery-after.txt"
echo "Raw traces saved in $out. Inspect FrameTimeline per surface; do not compare HWUI-only gfxinfo counters."
