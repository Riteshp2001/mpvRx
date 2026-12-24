package com.mprx.rs.media

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import org.json.JSONArray
import org.json.JSONObject

/** A browser node mirrored through the Rust core (core/src/browser.rs). */
data class MediaNode(
    val uri: String,
    val name: String,
    val isFolder: Boolean,
    val size: Long = 0,
    val durationMs: Long = 0,
    val addedAt: Long = 0,
    val pinned: Boolean = false,
)

/** One "Continue Watching" entry. */
data class ContinueEntry(
    val uri: String,
    val posMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
) {
    val title: String get() = displayNameOf(uri)

    companion object {
        fun displayNameOf(uri: String): String =
            uri.substringAfterLast('/').substringBeforeLast('.')
    }
}

/**
 * MediaStore queries (system API — Kotlin side per NFR-MAINT-03). The tree
 * model (sorting/pins) is owned by the Rust core; this class only
 * enumerates and feeds JSON into `nativeBrowserBuild`.
 */
object MediaStoreUtil {

    private val VIDEO_PROJECTION = arrayOf(
        MediaStore.Video.Media._ID,
        MediaStore.Video.Media.DISPLAY_NAME,
        MediaStore.Video.Media.BUCKET_ID,
        MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
        MediaStore.Video.Media.RELATIVE_PATH,
        MediaStore.Video.Media.SIZE,
        MediaStore.Video.Media.DURATION,
        MediaStore.Video.Media.DATE_ADDED,
    )

    /** All video folders as nodes (bucket id → folder node). */
    fun videoFolders(context: Context): List<MediaNode> {
        val folders = LinkedHashMap<String, Pair<String, Int>>()
        context.contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            arrayOf(
                MediaStore.Video.Media.BUCKET_ID,
                MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
            ),
            null,
            null,
            "${MediaStore.Video.Media.BUCKET_DISPLAY_NAME} ASC",
        )?.use { c ->
            val idIx = c.getColumnIndex(MediaStore.Video.Media.BUCKET_ID)
            val nameIx = c.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
            while (c.moveToNext()) {
                val id = c.getString(idIx)
                if (id != null && !folders.containsKey(id)) {
                    val name = c.getString(nameIx) ?: "Videos"
                    folders[id] = name to 0
                }
            }
        }
        return folders.map { (id, nameCount) ->
            MediaNode(
                uri = "mediastore:folder:${id}",
                name = nameCount.first,
                isFolder = true,
            )
        }
    }

    /** Videos inside one MediaStore folder (bucket). */
    fun videosInFolder(context: Context, folderUri: String): List<MediaNode> {
        val bucketId = folderUri.removePrefix("mediastore:folder:")
        val videos = ArrayList<MediaNode>()
        context.contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            VIDEO_PROJECTION,
            "${MediaStore.Video.Media.BUCKET_ID} = ?",
            arrayOf(bucketId),
            null,
        )?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(c.getColumnIndexOrThrow(MediaStore.Video.Media._ID))
                val name = c.getString(c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME))
                    ?: continue
                videos.add(
                    MediaNode(
                        uri = ContentUris.withAppendedId(
                            MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id,
                        ).toString(),
                        name = name,
                        isFolder = false,
                        size = c.getLong(c.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)),
                        durationMs = c.getLong(c.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)),
                        addedAt = c.getLong(c.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)) * 1000L,
                    ),
                )
            }
        }
        return videos
    }

    /** Converts nodes to the JSON the Rust `build_tree` expects. */
    fun nodesToJson(nodes: List<MediaNode>): String {
        val arr = JSONArray()
        for (n in nodes) {
            arr.put(
                JSONObject()
                    .put("uri", n.uri)
                    .put("name", n.name)
                    .put("type", if (n.isFolder) "folder" else "video")
                    .put("size", n.size)
                    .put("duration_ms", n.durationMs)
                    .put("added_at", n.addedAt),
            )
        }
        return arr.toString()
    }

    /** Parses the tree JSON returned by `nativeBrowserBuild`. */
    fun treeFromJson(json: String?): List<MediaNode> {
        if (json.isNullOrEmpty()) return emptyList()
        val arr = JSONArray(json)
        val out = ArrayList<MediaNode>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out.add(
                MediaNode(
                    uri = o.getString("uri"),
                    name = o.getString("name"),
                    isFolder = o.getString("type") == "folder",
                    size = o.optLong("size"),
                    durationMs = o.optLong("duration_ms"),
                    addedAt = o.optLong("added_at"),
                    pinned = o.optBoolean("pinned"),
                ),
            )
        }
        return out
    }

    /** Continue Watching entries from the state DB via the core. */
    fun continueWatching(limit: Long = 20): List<ContinueEntry> {
        val json = com.mprx.rs.bridge.NativeBridge.nativeListPositions(limit) ?: return emptyList()
        val arr = JSONArray(json)
        val out = ArrayList<ContinueEntry>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out.add(
                ContinueEntry(
                    uri = o.getString("uri"),
                    posMs = o.getLong("posMs"),
                    durationMs = o.getLong("durationMs"),
                    updatedAt = o.getLong("updatedAt"),
                ),
            )
        }
        return out
    }

    fun uriToPlayUri(uri: String): Uri = Uri.parse(uri)
}
