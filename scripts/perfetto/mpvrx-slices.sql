-- mpvRx playback slices (PlaybackPerformanceTrace, prefix "mpvRx:") and long main-thread
-- slices for the app process. Run with:
--   trace_processor_shell -q scripts/perfetto/mpvrx-slices.sql <trace>
-- Instant marks (Trace.beginSection+endSection) appear as near-zero-duration slices, so
-- section counts are the signal there; begin/end sections carry real durations.

-- 1. mpvRx:* slices by name.
SELECT s.name AS slice, COUNT(*) AS n,
       ROUND(AVG(s.dur) / 1e6, 3) AS avg_ms,
       ROUND(MAX(s.dur) / 1e6, 3) AS max_ms
FROM slice s
JOIN thread_track tt ON tt.id = s.track_id
JOIN thread t ON t.utid = tt.utid
JOIN process p ON p.upid = t.upid
WHERE p.name = 'app.gyrolet.mpvrx' AND s.name LIKE 'mpvRx:%' AND s.dur >= 0
GROUP BY s.name
ORDER BY n DESC;

-- 2. Longest slices on the app main thread (tid == pid): main-thread blocking candidates.
SELECT s.name AS slice, ROUND(s.dur / 1e6, 3) AS dur_ms
FROM slice s
JOIN thread_track tt ON tt.id = s.track_id
JOIN thread t ON t.utid = tt.utid
JOIN process p ON p.upid = t.upid
WHERE p.name = 'app.gyrolet.mpvrx' AND t.tid = p.pid AND s.dur > 8000000
ORDER BY s.dur DESC
LIMIT 30;
