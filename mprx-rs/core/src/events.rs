//! Player events forwarded to the Kotlin layer (PLAN.md §5.2).
//!
//! Events are serialised to compact JSON and delivered through a single JNI
//! callback (`NativeBridge.onEvent(String)`). Kotlin never polls mpv.

use serde::Serialize;

/// A player event, tagged with `"type"` in JSON.
#[derive(Serialize, Clone, Debug, PartialEq)]
#[serde(tag = "type", rename_all = "camelCase")]
pub enum PlayerEvent {
    /// Playback time (throttled to ~500 ms by the core, see decision log).
    Time { pos_ms: i64, duration_ms: i64 },
    /// Pause state changed.
    Paused { value: bool },
    /// Speed changed (long-press gesture / speed selector).
    SpeedChanged { value: f64 },
    /// A new file finished loading; tracks are now queryable.
    FileLoaded,
    /// Playback of the current file ended.
    Ended { reason: String },
    /// A seek started (overlay feedback).
    SeekStarted,
    /// Rendering continued after a seek or pause.
    PlaybackRestart,
    /// The mpv render context has a new frame ready (GL invalidation).
    RenderUpdate,
    /// Core-side error surfaced to the UI.
    Error { message: String },
}

impl PlayerEvent {
    /// Serialise to the compact JSON form delivered over JNI.
    pub fn to_json(&self) -> String {
        serde_json::to_string(self).unwrap_or_else(|_| "{}".to_string())
    }
}

/// Maps an mpv `end-file` reason code to a stable string tag.
pub fn end_file_reason(code: i32) -> &'static str {
    match code {
        0 => "eof",
        1 => "stop",
        2 => "quit",
        3 => "error",
        4 => "redirect",
        _ => "unknown",
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn time_event_serialises() {
        let ev = PlayerEvent::Time {
            pos_ms: 1234,
            duration_ms: 90000,
        };
        let json = ev.to_json();
        assert_eq!(json, r#"{"type":"time","pos_ms":1234,"duration_ms":90000}"#);
        assert!(json.contains("time"));
    }

    #[test]
    fn paused_event_serialises() {
        let ev = PlayerEvent::Paused { value: true };
        assert_eq!(ev.to_json(), r#"{"type":"paused","value":true}"#);
    }

    #[test]
    fn all_reasons_nonempty() {
        for code in 0..=4 {
            assert!(!end_file_reason(code).is_empty());
        }
    }
}
