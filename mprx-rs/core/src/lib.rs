//! mprx-core — the Rust core of mpvRx-rs.
//!
//! Layer discipline (PLAN.md §1 rule 9): all domain logic lives here;
//! Kotlin/Compose only renders and talks to system APIs. Persistence lives in
//! this crate only (SQLite via rusqlite).

pub mod browser;
pub mod events;
pub mod jni;
pub mod logging;
pub mod mpv;
pub mod state;

use std::sync::OnceLock;

/// Crate version reported through the JNI ping bridge (P0-02).
pub const CORE_VERSION: &str = env!("CARGO_PKG_VERSION");

/// Global process-wide core context (initialised from `JNI_OnLoad` path,
/// i.e. the first `nativeInit` call). Host tests never initialise it.
pub struct CoreContext {
    /// SQLite state database (PLAN.md §5.3), owned by the Rust core only.
    pub db: state::StateDb,
    /// Base directory (app files dir) for fonts config etc.
    pub files_dir: String,
}

static CONTEXT: OnceLock<CoreContext> = OnceLock::new();

/// Initialise the global core context. Returns an error string if the
/// context already exists or the database cannot be opened.
pub fn init_core(files_dir: &str) -> Result<(), String> {
    let db_path = format!("{files_dir}/state.db");
    let db = state::StateDb::open(std::path::Path::new(&db_path))?;
    CONTEXT
        .set(CoreContext {
            db,
            files_dir: files_dir.to_string(),
        })
        .map_err(|_| "core context already initialised".to_string())
}

/// Access the global core context. Returns `None` before `init_core`.
pub fn context() -> Option<&'static CoreContext> {
    CONTEXT.get()
}

/// Returns the core version string (`0.1.0`-style).
pub fn version() -> &'static str {
    CORE_VERSION
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn version_is_semver() {
        let parts: Vec<&str> = version().split('.').collect();
        assert!(
            parts.len() >= 2,
            "version should be semver-ish: {}",
            version()
        );
        for p in parts {
            assert!(
                p.chars().all(|c| c.is_ascii_digit()),
                "bad version part {p}"
            );
        }
    }
}
