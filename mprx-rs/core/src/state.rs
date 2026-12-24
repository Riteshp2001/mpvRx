//! SQLite state persistence (PLAN.md §5.3) — Rust-owned, single file.
//!
//! The Kotlin layer has no database of its own (NFR-MAINT-03).

use rusqlite::{params, Connection, OptionalExtension, Row};
use std::path::Path;
use std::sync::Mutex;

/// A saved playback position (NFR-REL-01).
#[derive(Clone, Debug, PartialEq)]
pub struct PositionEntry {
    pub uri: String,
    pub pos_ms: i64,
    pub duration_ms: i64,
    pub updated_at: i64,
}

/// A playback bookmark (FR-PLST-04).
#[derive(Clone, Debug, PartialEq)]
pub struct BookmarkEntry {
    pub id: i64,
    pub uri: String,
    pub time_ms: i64,
    pub label: Option<String>,
    pub created_at: i64,
}

/// A pinned folder (FR-FB-03).
#[derive(Clone, Debug, PartialEq)]
pub struct PinEntry {
    pub uri: String,
    pub label: Option<String>,
    pub sort: i64,
}

/// Thread-safe wrapper around the state database connection.
pub struct StateDb {
    conn: Mutex<Connection>,
}

/// The canonical schema (PLAN.md §5.3, created in P1-07).
const SCHEMA: &str = "
CREATE TABLE IF NOT EXISTS settings(
    key TEXT PRIMARY KEY,
    value TEXT NOT NULL
);
CREATE TABLE IF NOT EXISTS playback_positions(
    uri TEXT PRIMARY KEY,
    pos_ms INTEGER NOT NULL,
    duration_ms INTEGER,
    updated_at INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS bookmarks(
    id INTEGER PRIMARY KEY,
    uri TEXT NOT NULL,
    time_ms INTEGER NOT NULL,
    label TEXT,
    created_at INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS watched(
    uri TEXT PRIMARY KEY,
    marked_at INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS downloads(
    id INTEGER PRIMARY KEY,
    info_hash TEXT,
    name TEXT,
    path TEXT,
    status TEXT,
    progress REAL,
    bytes_total INTEGER,
    created_at INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS pinned_folders(
    uri TEXT PRIMARY KEY,
    label TEXT,
    sort INT
);
CREATE TABLE IF NOT EXISTS custom_buttons(
    id INTEGER PRIMARY KEY,
    label TEXT,
    command TEXT,
    zone TEXT NOT NULL
);
";

impl StateDb {
    /// Opens (creating if needed) the database at `path`.
    pub fn open(path: &Path) -> Result<Self, String> {
        let conn = Connection::open(path).map_err(|e| e.to_string())?;
        Self::with_conn(conn)
    }

    /// In-memory database, for host tests.
    pub fn open_in_memory() -> Result<Self, String> {
        let conn = Connection::open_in_memory().map_err(|e| e.to_string())?;
        Self::with_conn(conn)
    }

    fn with_conn(conn: Connection) -> Result<Self, String> {
        conn.pragma_update(None, "journal_mode", "WAL")
            .map_err(|e| e.to_string())?;
        conn.pragma_update(None, "synchronous", "NORMAL")
            .map_err(|e| e.to_string())?;
        conn.execute_batch(SCHEMA).map_err(|e| e.to_string())?;
        Ok(Self {
            conn: Mutex::new(conn),
        })
    }

    // ---- settings ----------------------------------------------------------

    /// Typed key/value setting (`settings` table).
    pub fn set_setting(&self, key: &str, value: &str) -> Result<(), String> {
        self.conn
            .lock()
            .map_err(|e| e.to_string())?
            .execute(
                "INSERT INTO settings(key, value) VALUES(?1, ?2)
                 ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                params![key, value],
            )
            .map_err(|e| e.to_string())?;
        Ok(())
    }

    /// Reads a setting; `None` when unset.
    pub fn get_setting(&self, key: &str) -> Result<Option<String>, String> {
        self.conn
            .lock()
            .map_err(|e| e.to_string())?
            .query_row(
                "SELECT value FROM settings WHERE key = ?1",
                params![key],
                |r| r.get::<_, String>(0),
            )
            .optional()
            .map_err(|e| e.to_string())
    }

    /// Removes a setting.
    pub fn remove_setting(&self, key: &str) -> Result<(), String> {
        self.conn
            .lock()
            .map_err(|e| e.to_string())?
            .execute("DELETE FROM settings WHERE key = ?1", params![key])
            .map_err(|e| e.to_string())?;
        Ok(())
    }

    // ---- playback positions -------------------------------------------------

    /// Saves a position (throttled writer is the caller's responsibility).
    pub fn save_position(&self, uri: &str, pos_ms: i64, duration_ms: i64) -> Result<(), String> {
        self.conn
            .lock()
            .map_err(|e| e.to_string())?
            .execute(
                "INSERT INTO playback_positions(uri, pos_ms, duration_ms, updated_at)
                 VALUES(?1, ?2, ?3, ?4)
                 ON CONFLICT(uri) DO UPDATE SET
                   pos_ms = excluded.pos_ms,
                   duration_ms = excluded.duration_ms,
                   updated_at = excluded.updated_at",
                params![uri, pos_ms, duration_ms, now_ms()],
            )
            .map_err(|e| e.to_string())?;
        Ok(())
    }

    /// Reads one position.
    pub fn get_position(&self, uri: &str) -> Result<Option<PositionEntry>, String> {
        self.conn
            .lock()
            .map_err(|e| e.to_string())?
            .query_row(
                "SELECT uri, pos_ms, IFNULL(duration_ms, 0), updated_at
                 FROM playback_positions WHERE uri = ?1",
                params![uri],
                row_to_position,
            )
            .optional()
            .map_err(|e| e.to_string())
    }

    /// Deletes one position (fully-watched video).
    pub fn clear_position(&self, uri: &str) -> Result<(), String> {
        self.conn
            .lock()
            .map_err(|e| e.to_string())?
            .execute(
                "DELETE FROM playback_positions WHERE uri = ?1",
                params![uri],
            )
            .map_err(|e| e.to_string())?;
        Ok(())
    }

    /// Most recently updated positions, for Continue Watching (FR-PLST-05 /
    /// P1-08).
    pub fn list_positions(&self, limit: i64) -> Result<Vec<PositionEntry>, String> {
        let conn = self.conn.lock().map_err(|e| e.to_string())?;
        let mut stmt = conn
            .prepare(
                "SELECT uri, pos_ms, IFNULL(duration_ms, 0), updated_at
                 FROM playback_positions ORDER BY updated_at DESC LIMIT ?1",
            )
            .map_err(|e| e.to_string())?;
        let rows = stmt
            .query_map(params![limit], row_to_position)
            .map_err(|e| e.to_string())?;
        let mut out = Vec::new();
        for r in rows {
            out.push(r.map_err(|e| e.to_string())?);
        }
        Ok(out)
    }

    // ---- bookmarks -----------------------------------------------------------

    /// Adds a bookmark at `time_ms` with an optional label.
    pub fn add_bookmark(
        &self,
        uri: &str,
        time_ms: i64,
        label: Option<&str>,
    ) -> Result<i64, String> {
        let conn = self.conn.lock().map_err(|e| e.to_string())?;
        conn.execute(
            "INSERT INTO bookmarks(uri, time_ms, label, created_at) VALUES(?1, ?2, ?3, ?4)",
            params![uri, time_ms, label, now_ms()],
        )
        .map_err(|e| e.to_string())?;
        Ok(conn.last_insert_rowid())
    }

    /// Lists bookmarks for one video, oldest first.
    pub fn list_bookmarks(&self, uri: &str) -> Result<Vec<BookmarkEntry>, String> {
        let conn = self.conn.lock().map_err(|e| e.to_string())?;
        let mut stmt = conn
            .prepare(
                "SELECT id, uri, time_ms, label, created_at FROM bookmarks
                 WHERE uri = ?1 ORDER BY time_ms ASC",
            )
            .map_err(|e| e.to_string())?;
        let rows = stmt
            .query_map(params![uri], |r| {
                Ok(BookmarkEntry {
                    id: r.get(0)?,
                    uri: r.get(1)?,
                    time_ms: r.get(2)?,
                    label: r.get(3)?,
                    created_at: r.get(4)?,
                })
            })
            .map_err(|e| e.to_string())?;
        let mut out = Vec::new();
        for r in rows {
            out.push(r.map_err(|e| e.to_string())?);
        }
        Ok(out)
    }

    /// Renames a bookmark (any uri).
    pub fn rename_bookmark(&self, id: i64, label: &str) -> Result<(), String> {
        self.conn
            .lock()
            .map_err(|e| e.to_string())?
            .execute(
                "UPDATE bookmarks SET label = ?1 WHERE id = ?2",
                params![label, id],
            )
            .map_err(|e| e.to_string())?;
        Ok(())
    }

    /// Deletes a bookmark.
    pub fn remove_bookmark(&self, id: i64) -> Result<(), String> {
        self.conn
            .lock()
            .map_err(|e| e.to_string())?
            .execute("DELETE FROM bookmarks WHERE id = ?1", params![id])
            .map_err(|e| e.to_string())?;
        Ok(())
    }

    // ---- pinned folders -------------------------------------------------------

    /// Pins or unpins a folder (FR-FB-03).
    pub fn set_pin(&self, uri: &str, label: Option<&str>, on: bool) -> Result<(), String> {
        let conn = self.conn.lock().map_err(|e| e.to_string())?;
        if on {
            conn.execute(
                "INSERT INTO pinned_folders(uri, label, sort) VALUES(?1, ?2, 0)
                 ON CONFLICT(uri) DO UPDATE SET label = excluded.label",
                params![uri, label],
            )
            .map_err(|e| e.to_string())?;
        } else {
            conn.execute("DELETE FROM pinned_folders WHERE uri = ?1", params![uri])
                .map_err(|e| e.to_string())?;
        }
        Ok(())
    }

    /// Lists pinned folders in pin order then label order.
    pub fn list_pins(&self) -> Result<Vec<PinEntry>, String> {
        let conn = self.conn.lock().map_err(|e| e.to_string())?;
        let mut stmt = conn
            .prepare("SELECT uri, label, IFNULL(sort, 0) FROM pinned_folders ORDER BY sort ASC, label ASC")
            .map_err(|e| e.to_string())?;
        let rows = stmt
            .query_map([], |r| {
                Ok(PinEntry {
                    uri: r.get(0)?,
                    label: r.get(1)?,
                    sort: r.get(2)?,
                })
            })
            .map_err(|e| e.to_string())?;
        let mut out = Vec::new();
        for r in rows {
            out.push(r.map_err(|e| e.to_string())?);
        }
        Ok(out)
    }

    // ---- watched marks ---------------------------------------------------------

    /// Marks or unmarks a video as watched.
    pub fn set_watched(&self, uri: &str, on: bool) -> Result<(), String> {
        let conn = self.conn.lock().map_err(|e| e.to_string())?;
        if on {
            conn.execute(
                "INSERT INTO watched(uri, marked_at) VALUES(?1, ?2)
                 ON CONFLICT(uri) DO UPDATE SET marked_at = excluded.marked_at",
                params![uri, now_ms()],
            )
            .map_err(|e| e.to_string())?;
        } else {
            conn.execute("DELETE FROM watched WHERE uri = ?1", params![uri])
                .map_err(|e| e.to_string())?;
        }
        Ok(())
    }

    /// Lists watched uris.
    pub fn list_watched(&self) -> Result<Vec<String>, String> {
        let conn = self.conn.lock().map_err(|e| e.to_string())?;
        let mut stmt = conn
            .prepare("SELECT uri FROM watched")
            .map_err(|e| e.to_string())?;
        let rows = stmt
            .query_map([], |r| r.get::<_, String>(0))
            .map_err(|e| e.to_string())?;
        let mut out = Vec::new();
        for r in rows {
            out.push(r.map_err(|e| e.to_string())?);
        }
        Ok(out)
    }
}

fn row_to_position(r: &Row<'_>) -> rusqlite::Result<PositionEntry> {
    Ok(PositionEntry {
        uri: r.get(0)?,
        pos_ms: r.get(1)?,
        duration_ms: r.get(2)?,
        updated_at: r.get(3)?,
    })
}

fn now_ms() -> i64 {
    std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_millis() as i64)
        .unwrap_or(0)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn db() -> StateDb {
        StateDb::open_in_memory().expect("in-memory db")
    }

    #[test]
    fn settings_roundtrip() {
        let db = db();
        assert_eq!(db.get_setting("theme").unwrap(), None);
        db.set_setting("theme", "amoled").unwrap();
        assert_eq!(db.get_setting("theme").unwrap().as_deref(), Some("amoled"));
        db.set_setting("theme", "light").unwrap();
        assert_eq!(db.get_setting("theme").unwrap().as_deref(), Some("light"));
        db.remove_setting("theme").unwrap();
        assert_eq!(db.get_setting("theme").unwrap(), None);
    }

    #[test]
    fn position_upsert_and_recent() {
        let db = db();
        db.save_position("a", 83_000, 600_000).unwrap();
        db.save_position("b", 10_000, 300_000).unwrap();
        db.save_position("a", 90_000, 600_000).unwrap();

        let a = db.get_position("a").unwrap().expect("a present");
        assert_eq!(a.pos_ms, 90_000);
        assert_eq!(a.duration_ms, 600_000);

        let recent = db.list_positions(10).unwrap();
        assert_eq!(recent.len(), 2);
        assert_eq!(recent[0].uri, "a"); // most recently updated first

        db.clear_position("a").unwrap();
        assert!(db.get_position("a").unwrap().is_none());
    }

    #[test]
    fn bookmarks_crud() {
        let db = db();
        let id = db.add_bookmark("v", 42_000, None).unwrap();
        db.add_bookmark("v", 10_000, Some("start")).unwrap();
        let list = db.list_bookmarks("v").unwrap();
        assert_eq!(list.len(), 2);
        assert_eq!(list[0].time_ms, 10_000);
        assert_eq!(list[0].label.as_deref(), Some("start"));

        db.rename_bookmark(id, "intro").unwrap();
        db.remove_bookmark(id).unwrap();
        assert_eq!(db.list_bookmarks("v").unwrap().len(), 1);
    }

    #[test]
    fn pins_and_watched() {
        let db = db();
        db.set_pin("saf:1", Some("Movies"), true).unwrap();
        db.set_pin("saf:2", None, true).unwrap();
        db.set_pin("saf:1", Some("Movies"), true).unwrap(); // idempotent upsert
        let pins = db.list_pins().unwrap();
        assert_eq!(pins.len(), 2);
        db.set_pin("saf:2", None, false).unwrap();
        assert_eq!(db.list_pins().unwrap().len(), 1);

        db.set_watched("x", true).unwrap();
        db.set_watched("y", true).unwrap();
        db.set_watched("x", true).unwrap();
        let watched = db.list_watched().unwrap();
        assert_eq!(watched.len(), 2);
        db.set_watched("x", false).unwrap();
        assert_eq!(db.list_watched().unwrap().len(), 1);
    }
}
