//! Browser tree model (FR-FB, PLAN.md P1-01).
//!
//! Kotlin enumerates via SAF/MediaStore (system APIs) and hands raw node lists
//! to the core; the core owns the *model*: sorting, natural/episode-aware
//! ordering, pin placement and counts. Kotlin only renders the result
//! (NFR-MAINT-03).

use serde::{Deserialize, Serialize};

/// One node handed in by the Kotlin enumeration layer.
#[derive(Clone, Debug, Deserialize, Serialize, PartialEq)]
pub struct NodeIn {
    pub uri: String,
    pub name: String,
    #[serde(rename = "type")]
    pub kind: String, // "folder" | "video"
    #[serde(default)]
    pub size: i64,
    #[serde(default)]
    pub duration_ms: i64,
    #[serde(default)]
    pub added_at: i64,
}

/// A node after the core has ordered and decorated it.
#[derive(Clone, Debug, Serialize, PartialEq)]
pub struct NodeOut {
    pub uri: String,
    pub name: String,
    #[serde(rename = "type")]
    pub kind: String,
    pub size: i64,
    pub duration_ms: i64,
    pub added_at: i64,
    pub pinned: bool,
}

/// Sort modes surfaced in the Files UI.
pub const SORT_NAME_ASC: &str = "nameAsc";
pub const SORT_NAME_DESC: &str = "nameDesc";
pub const SORT_DATE_DESC: &str = "dateDesc";
pub const SORT_SIZE_DESC: &str = "sizeDesc";

/// Builds the tree page: pinned folders first, then folders, then videos —
/// each group sorted by `sort_mode`. Input nodes are assumed to be the
/// direct children of one folder (Tree View, FR-FB-02).
pub fn build_tree(nodes: Vec<NodeIn>, pinned_uris: &[String], sort_mode: &str) -> Vec<NodeOut> {
    let pinned: Vec<NodeOut> = order_nodes(
        nodes
            .iter()
            .filter(|n| n.kind == "folder" && pinned_uris.contains(&n.uri))
            .cloned()
            .collect(),
        sort_mode,
    )
    .into_iter()
    .map(|mut n| {
        n.pinned = true;
        n
    })
    .collect();
    let pinned_set: Vec<String> = pinned.iter().map(|n| n.uri.clone()).collect();

    let mut folders = order_nodes(
        nodes
            .iter()
            .filter(|n| n.kind == "folder" && !pinned_set.contains(&n.uri))
            .cloned()
            .collect(),
        sort_mode,
    );
    let mut videos = order_nodes(
        nodes
            .iter()
            .filter(|n| n.kind == "video")
            .cloned()
            .collect(),
        sort_mode,
    );

    let mut out = pinned;
    out.append(&mut folders);
    out.append(&mut videos);
    out
}

fn order_nodes(mut nodes: Vec<NodeIn>, sort_mode: &str) -> Vec<NodeOut> {
    match sort_mode {
        SORT_NAME_ASC | SORT_NAME_DESC => nodes.sort_by(|a, b| natural_cmp(&a.name, &b.name)),
        SORT_DATE_DESC => nodes.sort_by(|a, b| {
            b.added_at
                .cmp(&a.added_at)
                .then_with(|| natural_cmp(&a.name, &b.name))
        }),
        SORT_SIZE_DESC => nodes.sort_by(|a, b| {
            b.size
                .cmp(&a.size)
                .then_with(|| natural_cmp(&a.name, &b.name))
        }),
        _ => nodes.sort_by(|a, b| natural_cmp(&a.name, &b.name)),
    }
    if sort_mode == SORT_NAME_DESC {
        nodes.reverse();
    }
    nodes
        .into_iter()
        .map(|n| NodeOut {
            uri: n.uri,
            name: n.name,
            kind: n.kind,
            size: n.size,
            duration_ms: n.duration_ms,
            added_at: n.added_at,
            pinned: false,
        })
        .collect()
}

/// Natural comparison that also understands episode numbering: embedded digit
/// runs compare numerically, so `Ep 2` < `Ep 10`, and `S01E02` ordering is
/// stable (FR-TR-08 parser is a later phase; this covers browser ordering).
pub fn natural_cmp(a: &str, b: &str) -> std::cmp::Ordering {
    let (mut ai, mut bi) = (0, 0);
    let (ab, bb) = (a.as_bytes(), b.as_bytes());
    loop {
        if ai >= ab.len() || bi >= bb.len() {
            if ai >= ab.len() && bi >= bb.len() {
                return std::cmp::Ordering::Equal;
            }
            if ai >= ab.len() {
                return std::cmp::Ordering::Less;
            }
            return std::cmp::Ordering::Greater;
        }
        let (ca, cb) = (ab[ai], bb[bi]);
        if ca.is_ascii_digit() && cb.is_ascii_digit() {
            // Extract the full numeric runs.
            let na = numeric_run(ab, &mut ai);
            let nb = numeric_run(bb, &mut bi);
            let ord = na.cmp(&nb);
            if ord != std::cmp::Ordering::Equal {
                return ord;
            }
        } else {
            let ord = ca.to_ascii_lowercase().cmp(&cb.to_ascii_lowercase());
            if ord != std::cmp::Ordering::Equal {
                return ord;
            }
            ai += 1;
            bi += 1;
        }
    }
}

fn numeric_run(bytes: &[u8], i: &mut usize) -> u64 {
    let start = *i;
    while *i < bytes.len() && bytes[*i].is_ascii_digit() {
        *i += 1;
    }
    bytes[start..*i]
        .iter()
        .try_fold(0u64, |acc, d| {
            acc.checked_mul(10)
                .and_then(|a| a.checked_add((d - b'0') as u64))
        })
        .unwrap_or(u64::MAX)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn n(uri: &str, name: &str, kind: &str, added: i64, size: i64) -> NodeIn {
        NodeIn {
            uri: uri.into(),
            name: name.into(),
            kind: kind.into(),
            size,
            duration_ms: 0,
            added_at: added,
        }
    }

    #[test]
    fn natural_episode_ordering() {
        assert_eq!(natural_cmp("Ep 2", "Ep 10"), std::cmp::Ordering::Less);
        assert_eq!(natural_cmp("Ep 10", "Ep 2"), std::cmp::Ordering::Greater);
        assert_eq!(natural_cmp("S01E02", "S01E10"), std::cmp::Ordering::Less);
        assert_eq!(natural_cmp("abc", "abc"), std::cmp::Ordering::Equal);
        assert_eq!(natural_cmp("a", "B"), std::cmp::Ordering::Less); // case-insensitive
    }

    #[test]
    fn folders_before_videos_with_pins_on_top() {
        let nodes = vec![
            n("v1", "Ep 10.mkv", "video", 1, 10),
            n("f1", "Movies", "folder", 0, 0),
            n("v2", "Ep 2.mkv", "video", 2, 20),
            n("f2", "Pinned", "folder", 0, 0),
        ];
        let out = build_tree(nodes, &["f2".to_string()], SORT_NAME_ASC);
        let uris: Vec<&str> = out.iter().map(|n| n.uri.as_str()).collect();
        assert_eq!(uris, vec!["f2", "f1", "v2", "v1"]);
        assert!(out[0].pinned);
        assert!(!out[1].pinned);
    }

    #[test]
    fn date_desc_sort() {
        let nodes = vec![
            n("a", "a.mkv", "video", 10, 0),
            n("b", "b.mkv", "video", 30, 0),
            n("c", "c.mkv", "video", 20, 0),
        ];
        let out = build_tree(nodes, &[], SORT_DATE_DESC);
        let uris: Vec<&str> = out.iter().map(|n| n.uri.as_str()).collect();
        assert_eq!(uris, vec!["b", "c", "a"]);
    }

    #[test]
    fn unknown_sort_mode_falls_back_to_name() {
        let nodes = vec![
            n("a", "z.mkv", "video", 0, 0),
            n("b", "a.mkv", "video", 0, 0),
        ];
        let out = build_tree(nodes, &[], "nonsense");
        assert_eq!(out[0].uri, "b");
    }
}
