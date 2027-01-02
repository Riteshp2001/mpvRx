-- Ported verbatim from perf/compose-motion (motionbench/frame-timing.sql).
-- Run with: trace_processor_shell -q scripts/perfetto/frame-timing.sql <trace>
-- Aggregate one app layer at a time. Concurrent video and UI frames are separate populations.
WITH frames AS (
  SELECT a.layer_name AS layer, a.dur / 1e6 AS frame_ms,
         (a.ts + a.dur - e.ts - e.dur) / 1e6 AS overrun_ms,
         CASE WHEN a.jank_type = 'None' THEN 0 ELSE 1 END AS jank
  FROM actual_frame_timeline_slice a
  JOIN expected_frame_timeline_slice e
    ON a.upid = e.upid AND a.surface_frame_token = e.surface_frame_token
  JOIN process p ON p.upid = a.upid
  WHERE p.name = 'app.gyrolet.mpvrx' AND a.dur > 0 AND e.dur > 0
    AND a.surface_frame_token IS NOT NULL AND a.layer_name IS NOT NULL
)
SELECT layer, COUNT(*) AS frames, ROUND(AVG(jank) * 100, 3) AS jank_pct,
       ROUND(PERCENTILE(frame_ms, 50), 3) AS p50_ms,
       ROUND(PERCENTILE(frame_ms, 90), 3) AS p90_ms,
       ROUND(PERCENTILE(frame_ms, 95), 3) AS p95_ms,
       ROUND(PERCENTILE(frame_ms, 99), 3) AS p99_ms,
       ROUND(PERCENTILE(overrun_ms, 95), 3) AS p95_overrun_ms
FROM frames GROUP BY layer ORDER BY frames DESC;
