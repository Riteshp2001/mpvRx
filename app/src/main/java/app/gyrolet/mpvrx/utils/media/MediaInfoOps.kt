/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.utils.media

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Process
import android.os.SystemClock
import android.util.LruCache
import android.webkit.MimeTypeMap
import androidx.compose.runtime.Immutable
import app.gyrolet.mpvrx.utils.logging.Log
import app.gyrolet.mpvrx.utils.storage.FileTypeUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import net.mediaarea.mediainfo.lib.MediaInfo
import java.io.File
import java.io.IOException
import java.util.Locale

object MediaInfoOps {
  /** A native stream inventory from the actual local file, never from guessed report labels. */
  internal data class EmbeddedExport(
    val descriptor: String,
    val kind: String,
    val index: Int,
    val ordinal: Int,
    val trackId: Int,
    val extension: String,
    val name: String,
  ) {
    val isSubtitle get() = kind == "s"
    val isAttachment get() = kind == "a"
    val canExport get() = extension.isNotBlank()
  }

  internal class ExportConfigurationRequired : IOException("Configuration folder is not writable")

  private val exportMutex = Mutex()
  private val exportLibraryAvailable by lazy {
    try {
      System.loadLibrary("media_info_export")
      true
    } catch (error: UnsatisfiedLinkError) {
      Log.w("MediaInfoOps", "Media export is unavailable on this build", error)
      false
    }
  }

  private external fun nativeListExports(fd: Int): Array<String?>?

  private external fun nativeExport(
    fd: Int,
    index: Int,
    expectedDescriptor: String,
    outputPath: String,
  ): Int

  /** Probe only when a subtitle/attachment tab is requested, on a seekable file descriptor. */
  internal suspend fun listEmbeddedExports(
    context: Context,
    uri: Uri,
  ): List<EmbeddedExport> {
    if (uri.scheme !in setOf("file", "content") || !exportLibraryAvailable) return emptyList()
    return try {
      runInterruptible(Dispatchers.IO) {
        context.contentResolver
          .openFileDescriptor(uri, "r")
          ?.use { descriptor ->
            nativeListExports(
              descriptor.fd,
            )?.filterNotNull()?.mapNotNull(MediaInfoExportPolicy::parseExportDescriptor).orEmpty()
          }.orEmpty()
      }
    } catch (cancellation: CancellationException) {
      throw cancellation
    } catch (error: Exception) {
      Log.w(TAG, "Unable to inspect embedded media exports", error)
      emptyList()
    } catch (error: UnsatisfiedLinkError) {
      Log.w(TAG, "Media export library does not match this build", error)
      emptyList()
    }
  }

  /**
   * Export a selected embedded stream into the user-selected configuration root. Stage the
   * complete file privately first; never let native code write to a user-controlled path,
   * overwrite an existing config/document, or load the extracted attachment into mpv.
   */
  internal suspend fun exportEmbeddedMedia(
    context: Context,
    uri: Uri,
    fileName: String,
    entry: EmbeddedExport,
    configurationUri: String,
  ): String =
    withContext(Dispatchers.IO) {
      exportMutex.withLock {
        require(
          uri.scheme in setOf("file", "content") && entry.canExport &&
            entry.extension in MediaInfoExportPolicy.exportExtensions,
        )
        val root =
          openPersistedTreeDocument(context, configurationUri, requireWrite = true)
            ?.takeIf { it.canWrite() } ?: throw ExportConfigurationRequired()
        check(exportLibraryAvailable) { "Media export is unavailable" }
        val staged = File.createTempFile("mpvrx_media_export_", ".${entry.extension}", context.cacheDir)
        try {
          val result =
            runInterruptible {
              context.contentResolver.openFileDescriptor(uri, "r")?.use { descriptor ->
                nativeExport(descriptor.fd, entry.index, entry.descriptor, staged.absolutePath)
              } ?: -1
            }
          if (result < 0 || staged.length() <= 0L) throw IOException("Media extraction failed ($result)")
          currentCoroutineContext().ensureActive()
          val existing = root.listFiles()
          val existingNames = existing.mapNotNull { it.name }.map { it.lowercase(Locale.ROOT) }.toSet()
          val existingUris = existing.mapTo(mutableSetOf()) { it.uri }
          val requested =
            MediaInfoExportPolicy.uniqueExportName(
              MediaInfoExportPolicy.exportBaseName(fileName, entry),
              entry.extension,
              existingNames,
            )
          val mime =
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(entry.extension)
              ?: when (entry.extension) {
                "srt" -> "application/x-subrip"
                "ass" -> "text/x-ssa"
                "sup" -> "application/x-pgs"
                "mks" -> "video/x-matroska"
                else -> "application/octet-stream"
              }
          val document = root.createFile(mime, requested) ?: throw IOException("Could not create export")
          // A provider must return a new document. Never write to or delete a pre-existing URI.
          if (document.uri in existingUris ||
            root.uri == document.uri
          ) {
            throw IOException("Document provider returned an existing file")
          }
          var complete = false
          try {
            val actual = document.name ?: throw IOException("Export has no file name")
            if (!actual.substringAfterLast('.', "").equals(entry.extension, ignoreCase = true)) {
              // Some providers append the MIME type's default extension. Preserve the requested format.
              if (root.listFiles().any { it.uri != document.uri && it.name.equals(requested, ignoreCase = true) } ||
                !document.renameTo(requested) || document.uri in existingUris
              ) {
                throw IOException("Could not preserve export extension")
              }
            }
            val savedName = document.name ?: throw IOException("Export has no file name")
            if (!savedName.substringAfterLast('.', "").equals(entry.extension, ignoreCase = true) ||
              savedName.lowercase(Locale.ROOT) in existingNames
            ) {
              throw IOException("Document provider returned an unsafe export name")
            }
            context.contentResolver.openOutputStream(document.uri, "w")?.use { output ->
              staged.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                  currentCoroutineContext().ensureActive()
                  val count = input.read(buffer)
                  if (count < 0) break
                  output.write(buffer, 0, count)
                }
                output.flush()
              }
            } ?: throw IOException("Could not open export document")
            currentCoroutineContext().ensureActive()
            complete = true
            savedName
          } finally {
            if (!complete && document.uri !in existingUris) {
              try {
                document.delete()
              } catch (error: Exception) {
                Log.w(TAG, "Unable to remove incomplete media export", error)
              }
            }
          }
        } finally {
          staged.delete()
        }
      }
    }

  // Basic metadata is requested from several entry points (filesystem browser, playlists, recents,
  // thumbnail fallback and the persistent Room metadata repository). Keep the framework/Media3
  // probes behind one process-wide bounded cache so those paths do not repeatedly
  // parse the same container during a session. The persistent repository can still provide the
  // cross-process cache; this layer catches direct callers that previously bypassed it.
  private const val TAG = "MediaInfoOps"

  // 4: subtitle formats are read from the original mime type kept on transcoded text tracks.
  // Cached generic labels written by the version 3 probe are discarded and read again.
  internal const val BASIC_METADATA_VERSION = 4

  // A subtitle track whose format is unknown. Any specific label for the file replaces it.
  internal const val GENERIC_SUBTITLE_LABEL = "TEXT"
  private const val BASIC_METADATA_CACHE_ENTRIES = 512
  private val basicMetadataCache = LruCache<String, VideoMetadata>(BASIC_METADATA_CACHE_ENTRIES)
  private val videoCodecCache = LruCache<String, VideoCodecDescriptor>(BASIC_METADATA_CACHE_ENTRIES)
  private const val INCOMPLETE_PROBE_RETRY_MS = 60_000L

  private data class IncompleteProbe(
    val result: Result<VideoMetadata>,
    val attemptedAt: Long,
  )

  private val incompleteProbes = LruCache<String, IncompleteProbe>(BASIC_METADATA_CACHE_ENTRIES)
  private val incompleteCodecs = LruCache<String, Long>(BASIC_METADATA_CACHE_ENTRIES)

  // Independent folder/library/playlist jobs used to each start their own native probes.
  private val probeLocks = Array(64) { Mutex() }
  private val probeSlots = Semaphore(2)

  private fun basicMetadataCacheKey(
    uri: Uri,
    fileName: String,
  ): String {
    if (uri.scheme.equals("file", ignoreCase = true)) {
      val file = uri.path?.let(::File)
      if (file != null) {
        return "${file.absolutePath}|${file.length()}|${file.lastModified()}"
      }
    }
    return "$uri|$fileName"
  }

  internal data class Report(
    val data: MediaInfoData,
    val rawText: String,
  )

  /** Read structured fields and the complete report from one container analysis. */
  internal suspend fun getMediaInfoReport(
    context: Context,
    uri: Uri,
    fileName: String,
  ): Result<Report> =
    withContext(Dispatchers.IO) {
      if (!Process.is64Bit()) {
        // Keep the existing Android extractor fallback on 32-bit.
        return@withContext runCatching {
          val info =
            platformProbe(context, uri)?.toMediaInfoData(fileName)
              ?: throw IOException("No media information available")
          formatReport(info, fileName)
        }
      }
      runCatching {
        val mi = MediaInfo()
        try {
          val descriptor =
            context.contentResolver.openFileDescriptor(uri, "r")
              ?: throw IOException("Could not open media file")
          descriptor.use { mi.Open(it.detachFd(), fileName) }
          val info =
            MediaInfoData(
              general = extractGeneralInfo(mi),
              videoStreams = extractVideoStreams(mi),
              audioStreams = extractAudioStreams(mi),
              textStreams = extractTextStreams(mi),
            )
          mi.Option("Inform", "Text")
          val text =
            mi.Inform().takeIf(String::isNotBlank)
              ?: throw IOException("No media information available")
          Report(
            info,
            buildString {
              appendLine("=".repeat(60))
              appendLine("MEDIA INFO - $fileName")
              appendLine("=".repeat(60))
              appendLine(text)
              appendLine("=".repeat(60))
              appendLine("Generated by mpvRx using MediaInfoLib")
            },
          )
        } finally {
          mi.Close()
        }
      }
    }

  private fun MediaInfo.getInfo(
    stream: MediaInfo.Stream,
    index: Int,
    parameter: String,
  ): String = Get(stream, index, parameter)

  private fun extractGeneralInfo(mi: MediaInfo): GeneralInfo =
    GeneralInfo(
      completeName = mi.getInfo(MediaInfo.Stream.General, 0, "CompleteName"),
      format = mi.getInfo(MediaInfo.Stream.General, 0, "Format"),
      formatVersion = mi.getInfo(MediaInfo.Stream.General, 0, "Format_Version"),
      fileSize = mi.getInfo(MediaInfo.Stream.General, 0, "FileSize/String"),
      duration = mi.getInfo(MediaInfo.Stream.General, 0, "Duration/String3"),
      overallBitRate = mi.getInfo(MediaInfo.Stream.General, 0, "OverallBitRate/String"),
      frameRate = mi.getInfo(MediaInfo.Stream.General, 0, "FrameRate/String"),
      title = mi.getInfo(MediaInfo.Stream.General, 0, "Title"),
      encodedDate = mi.getInfo(MediaInfo.Stream.General, 0, "Encoded_Date"),
      writingApplication = mi.getInfo(MediaInfo.Stream.General, 0, "Encoded_Application/String"),
      writingLibrary = mi.getInfo(MediaInfo.Stream.General, 0, "Encoded_Library/String"),
    )

  private fun extractVideoStreams(mi: MediaInfo): List<VideoStreamInfo> {
    val count = mi.Count_Get(MediaInfo.Stream.Video)
    return (0 until count).map { i ->
      VideoStreamInfo(
        streamIndex = i,
        id = mi.getInfo(MediaInfo.Stream.Video, i, "ID"),
        format = mi.getInfo(MediaInfo.Stream.Video, i, "Format"),
        formatInfo = mi.getInfo(MediaInfo.Stream.Video, i, "Format/Info"),
        formatProfile = mi.getInfo(MediaInfo.Stream.Video, i, "Format_Profile"),
        codecId = mi.getInfo(MediaInfo.Stream.Video, i, "CodecID"),
        duration = mi.getInfo(MediaInfo.Stream.Video, i, "Duration/String3"),
        bitRate = mi.getInfo(MediaInfo.Stream.Video, i, "BitRate/String"),
        width = mi.getInfo(MediaInfo.Stream.Video, i, "Width/String"),
        height = mi.getInfo(MediaInfo.Stream.Video, i, "Height/String"),
        displayAspectRatio = mi.getInfo(MediaInfo.Stream.Video, i, "DisplayAspectRatio/String"),
        frameRate = mi.getInfo(MediaInfo.Stream.Video, i, "FrameRate/String"),
        frameRateMode = mi.getInfo(MediaInfo.Stream.Video, i, "FrameRate_Mode"),
        colorSpace = mi.getInfo(MediaInfo.Stream.Video, i, "ColorSpace"),
        chromaSubsampling = mi.getInfo(MediaInfo.Stream.Video, i, "ChromaSubsampling"),
        bitDepth = mi.getInfo(MediaInfo.Stream.Video, i, "BitDepth/String"),
        bitsPixelFrame = mi.getInfo(MediaInfo.Stream.Video, i, "Bits-(Pixel*Frame)"),
        streamSize = mi.getInfo(MediaInfo.Stream.Video, i, "StreamSize/String"),
        encodingLibrary = mi.getInfo(MediaInfo.Stream.Video, i, "Encoded_Library/String"),
        defaultStream = mi.getInfo(MediaInfo.Stream.Video, i, "Default/String"),
        forcedStream = mi.getInfo(MediaInfo.Stream.Video, i, "Forced/String"),
        hdrFormat = mi.getInfo(MediaInfo.Stream.Video, i, "HDR_Format"),
        hdrFormatCommercial = mi.getInfo(MediaInfo.Stream.Video, i, "HDR_Format_Commercial"),
        transferCharacteristics = mi.getInfo(MediaInfo.Stream.Video, i, "transfer_characteristics"),
        colorPrimaries = mi.getInfo(MediaInfo.Stream.Video, i, "colour_primaries"),
        maxCLL = mi.getInfo(MediaInfo.Stream.Video, i, "MaxCLL"),
        maxFALL = mi.getInfo(MediaInfo.Stream.Video, i, "MaxFALL"),
      )
    }
  }

  private fun extractAudioStreams(mi: MediaInfo): List<AudioStreamInfo> {
    val count = mi.Count_Get(MediaInfo.Stream.Audio)
    return (0 until count).map { i ->
      AudioStreamInfo(
        streamIndex = i,
        id = mi.getInfo(MediaInfo.Stream.Audio, i, "ID"),
        format = mi.getInfo(MediaInfo.Stream.Audio, i, "Format"),
        formatInfo = mi.getInfo(MediaInfo.Stream.Audio, i, "Format/Info"),
        codecId = mi.getInfo(MediaInfo.Stream.Audio, i, "CodecID"),
        duration = mi.getInfo(MediaInfo.Stream.Audio, i, "Duration/String3"),
        bitRate = mi.getInfo(MediaInfo.Stream.Audio, i, "BitRate/String"),
        channels = mi.getInfo(MediaInfo.Stream.Audio, i, "Channel(s)/String"),
        channelLayout = mi.getInfo(MediaInfo.Stream.Audio, i, "ChannelLayout"),
        samplingRate = mi.getInfo(MediaInfo.Stream.Audio, i, "SamplingRate/String"),
        frameRate = mi.getInfo(MediaInfo.Stream.Audio, i, "FrameRate/String"),
        compressionMode = mi.getInfo(MediaInfo.Stream.Audio, i, "Compression_Mode"),
        delay = mi.getInfo(MediaInfo.Stream.Audio, i, "Video_Delay/String3"),
        streamSize = mi.getInfo(MediaInfo.Stream.Audio, i, "StreamSize/String"),
        title = mi.getInfo(MediaInfo.Stream.Audio, i, "Title"),
        language = mi.getInfo(MediaInfo.Stream.Audio, i, "Language/String"),
        defaultStream = mi.getInfo(MediaInfo.Stream.Audio, i, "Default/String"),
        forcedStream = mi.getInfo(MediaInfo.Stream.Audio, i, "Forced/String"),
        formatProfile = mi.getInfo(MediaInfo.Stream.Audio, i, "Format_Profile"),
        commercialFormat = mi.getInfo(MediaInfo.Stream.Audio, i, "Format_Commercial_IfAny"),
        additionalFeatures = mi.getInfo(MediaInfo.Stream.Audio, i, "Format_AdditionalFeatures"),
        bitDepth = mi.getInfo(MediaInfo.Stream.Audio, i, "BitDepth"),
      )
    }
  }

  private fun extractTextStreams(mi: MediaInfo): List<TextStreamInfo> {
    val count = mi.Count_Get(MediaInfo.Stream.Text)
    return (0 until count).map { i ->
      TextStreamInfo(
        streamIndex = i,
        id = mi.getInfo(MediaInfo.Stream.Text, i, "ID"),
        format = mi.getInfo(MediaInfo.Stream.Text, i, "Format"),
        muxingMode = mi.getInfo(MediaInfo.Stream.Text, i, "MuxingMode"),
        codecId = mi.getInfo(MediaInfo.Stream.Text, i, "CodecID"),
        codecIdInfo = mi.getInfo(MediaInfo.Stream.Text, i, "CodecID/Info"),
        duration = mi.getInfo(MediaInfo.Stream.Text, i, "Duration/String3"),
        bitRate = mi.getInfo(MediaInfo.Stream.Text, i, "BitRate/String"),
        frameRate = mi.getInfo(MediaInfo.Stream.Text, i, "FrameRate/String"),
        countOfElements = mi.getInfo(MediaInfo.Stream.Text, i, "ElementCount"),
        streamSize = mi.getInfo(MediaInfo.Stream.Text, i, "StreamSize/String"),
        title = mi.getInfo(MediaInfo.Stream.Text, i, "Title"),
        language = mi.getInfo(MediaInfo.Stream.Text, i, "Language/String"),
        defaultStream = mi.getInfo(MediaInfo.Stream.Text, i, "Default/String"),
        forcedStream = mi.getInfo(MediaInfo.Stream.Text, i, "Forced/String"),
      )
    }
  }

  @Immutable
  data class MediaInfoData(
    val general: GeneralInfo,
    val videoStreams: List<VideoStreamInfo>,
    val audioStreams: List<AudioStreamInfo>,
    val textStreams: List<TextStreamInfo>,
  ) {
    companion object {
      fun empty() =
        MediaInfoData(
          general = GeneralInfo(),
          videoStreams = emptyList(),
          audioStreams = emptyList(),
          textStreams = emptyList(),
        )
    }
  }

  data class GeneralInfo(
    val completeName: String = "",
    val format: String = "",
    val formatVersion: String = "",
    val fileSize: String = "",
    val duration: String = "",
    val overallBitRate: String = "",
    val frameRate: String = "",
    val title: String = "",
    val encodedDate: String = "",
    val writingApplication: String = "",
    val writingLibrary: String = "",
  )

  data class VideoStreamInfo(
    val streamIndex: Int,
    val id: String = "",
    val format: String = "",
    val formatInfo: String = "",
    val formatProfile: String = "",
    val codecId: String = "",
    val duration: String = "",
    val bitRate: String = "",
    val width: String = "",
    val height: String = "",
    val displayAspectRatio: String = "",
    val frameRate: String = "",
    val frameRateMode: String = "",
    val colorSpace: String = "",
    val chromaSubsampling: String = "",
    val bitDepth: String = "",
    val bitsPixelFrame: String = "",
    val streamSize: String = "",
    val encodingLibrary: String = "",
    val defaultStream: String = "",
    val forcedStream: String = "",
    val hdrFormat: String = "",
    val maxCLL: String = "",
    val maxFALL: String = "",
    val hdrFormatCommercial: String = "",
    val transferCharacteristics: String = "",
    val colorPrimaries: String = "",
  )

  data class AudioStreamInfo(
    val streamIndex: Int,
    val id: String = "",
    val format: String = "",
    val formatInfo: String = "",
    val codecId: String = "",
    val duration: String = "",
    val bitRate: String = "",
    val channels: String = "",
    val channelLayout: String = "",
    val samplingRate: String = "",
    val frameRate: String = "",
    val compressionMode: String = "",
    val delay: String = "",
    val streamSize: String = "",
    val title: String = "",
    val language: String = "",
    val defaultStream: String = "",
    val forcedStream: String = "",
    val formatProfile: String = "",
    val commercialFormat: String = "",
    val additionalFeatures: String = "",
    val bitDepth: String = "",
  )

  data class TextStreamInfo(
    val streamIndex: Int,
    val id: String = "",
    val format: String = "",
    val muxingMode: String = "",
    val codecId: String = "",
    val codecIdInfo: String = "",
    val duration: String = "",
    val bitRate: String = "",
    val frameRate: String = "",
    val countOfElements: String = "",
    val streamSize: String = "",
    val title: String = "",
    val language: String = "",
    val defaultStream: String = "",
    val forcedStream: String = "",
    val hearingImpaired: Boolean = false,
  )

  /**
   * Background library enrichment must never pass untrusted files to MediaInfoLib.
   * Its AAC/MPEG-4 native finalizer has caused SIGSEGV on 32-bit devices.
   * Use framework metadata plus bounded Media3 parsing for missing subtitle tracks and frame rates.
   */
  suspend fun extractBasicMetadata(
    context: Context,
    uri: Uri,
    fileName: String,
    cacheKeyOverride: String? = null,
  ): Result<VideoMetadata> =
    withContext(Dispatchers.IO) {
      val cacheKey = cacheKeyOverride ?: basicMetadataCacheKey(uri, fileName)
      val versioned = cacheKeyOverride != null || uri.scheme.equals("file", ignoreCase = true)
      val lock = probeLocks[(cacheKey.hashCode() and Int.MAX_VALUE) % probeLocks.size]
      lock.withLock {
        basicMetadataCache.get(cacheKey)?.let { return@withLock Result.success(it) }
        if (versioned) {
          incompleteProbes.get(cacheKey)?.let { previous ->
            if (SystemClock.elapsedRealtime() - previous.attemptedAt < INCOMPLETE_PROBE_RETRY_MS) {
              return@withLock previous.result
            }
            incompleteProbes.remove(cacheKey)
          }
        }
        val result = probeSlots.withPermit { probeBasicMetadata(context, uri, fileName) }
        // A cancelled listing must not poison a later request for that media item.
        currentCoroutineContext().ensureActive()
        val metadata = result.getOrNull()
        if (metadata != null && metadata.durationMs > 0L) {
          basicMetadataCache.put(cacheKey, metadata)
          incompleteProbes.remove(cacheKey)
          if (metadata.videoCodec.isNotBlank()) {
            videoCodecCache.put(cacheKey, VideoCodecDescriptor(metadata.videoCodec, metadata.videoCodecMimeType))
          }
        } else if (versioned) {
          // Do not persist incomplete/failed reads in Room. Back off briefly for the same
          // version so simultaneous chip/cover refreshes do not reopen an unsupported file.
          incompleteProbes.put(cacheKey, IncompleteProbe(result, SystemClock.elapsedRealtime()))
        }
        result
      }
    }

  private suspend fun probeBasicMetadata(
    context: Context,
    uri: Uri,
    fileName: String,
  ): Result<VideoMetadata> =
    runCatching {
      val metadata =
        platformProbe(context, uri)?.metadata
          ?: throw IOException("Could not open media file")
      val isVideo = metadata.width > 0 || metadata.height > 0 || FileTypeUtils.isVideoFile(File(fileName))
      val missingFrameRate = !metadata.fps.isFinite() || metadata.fps <= 0f
      // Android's extractors skip most subtitle tracks (all of them in Matroska) and name others
      // only generically, so the container probe also runs unless every track already has a name.
      val container =
        if (isVideo && (missingFrameRate || !hasSpecificSubtitleLabels(metadata.subtitleCodec))) {
          ContainerMetadataProbe.read(
            context,
            uri,
            readFrameRate = missingFrameRate,
            readDuration = metadata.durationMs <= 0L,
          )
        } else {
          null
        }
      if (container == null) {
        metadata
      } else {
        metadata.copy(
          sizeBytes = metadata.sizeBytes.takeIf { it > 0L } ?: container.sizeBytes,
          durationMs = metadata.durationMs.takeIf { it > 0L } ?: container.durationMs,
          width = metadata.width.takeIf { it > 0 } ?: container.width,
          height = metadata.height.takeIf { it > 0 } ?: container.height,
          fps = metadata.fps.takeIf { it.isFinite() && it > 0f } ?: container.fps,
          hasEmbeddedSubtitles = metadata.hasEmbeddedSubtitles || container.hasEmbeddedSubtitles,
          subtitleCodec = mergeSubtitleLabels(metadata.subtitleCodec, container.subtitleCodec),
          videoCodec = metadata.videoCodec.ifBlank { container.videoCodec },
          videoCodecMimeType = metadata.videoCodecMimeType.ifBlank { container.videoCodecMimeType },
        )
      }
    }.onFailure { error ->
      if (error is CancellationException) throw error
      Log.w(TAG, "Could not read metadata for $fileName", error)
    }

  suspend fun extractVideoCodec(
    context: Context,
    uri: Uri,
    fileName: String,
    cacheKeyOverride: String? = null,
  ): VideoCodecDescriptor =
    withContext(Dispatchers.IO) {
      val cacheKey = cacheKeyOverride ?: basicMetadataCacheKey(uri, fileName)
      val versioned = cacheKeyOverride != null || uri.scheme.equals("file", ignoreCase = true)
      val lock = probeLocks[(cacheKey.hashCode() and Int.MAX_VALUE) % probeLocks.size]
      lock.withLock {
        videoCodecCache.get(cacheKey)?.let { return@withLock it }
        val basic = basicMetadataCache.get(cacheKey)
        val incomplete =
          incompleteProbes.get(cacheKey)?.takeIf {
            versioned && SystemClock.elapsedRealtime() - it.attemptedAt < INCOMPLETE_PROBE_RETRY_MS
          }
        if (basic?.videoCodec?.isNotBlank() == true || incomplete != null) {
          // The full probe already attempted the framework and container fallbacks.
          val metadata = basic ?: incomplete?.result?.getOrNull()
          return@withLock VideoCodecDescriptor(
            metadata?.videoCodec.orEmpty().ifBlank { "UNKNOWN" },
            metadata?.videoCodecMimeType.orEmpty(),
          )
        }
        if (versioned) {
          val lastAttempt = incompleteCodecs.get(cacheKey)
          if (lastAttempt != null && SystemClock.elapsedRealtime() - lastAttempt < INCOMPLETE_PROBE_RETRY_MS) {
            return@withLock VideoCodecDescriptor("UNKNOWN", "")
          }
        }

        // A persisted metadata hit may still need its codec. Keep this path a cheap framework
        // probe rather than starting a full container scan just for the codec indicator.
        val metadata =
          probeSlots.withPermit {
            runCatching { platformProbe(context, uri)?.metadata }
              .onFailure {
                if (it is CancellationException) throw it
              }.getOrNull()
          }
        currentCoroutineContext().ensureActive()
        val codec =
          metadata?.let { VideoCodecDescriptor(it.videoCodec.ifBlank { "UNKNOWN" }, it.videoCodecMimeType) }
            ?: VideoCodecDescriptor("UNKNOWN", "")
        if (codec.mimeType.isNotBlank()) {
          videoCodecCache.put(cacheKey, codec)
          incompleteCodecs.remove(cacheKey)
        } else if (versioned) {
          incompleteCodecs.put(cacheKey, SystemClock.elapsedRealtime())
        }
        codec
      }
    }

  private data class PlatformProbe(
    val metadata: VideoMetadata,
    val videoStreams: List<VideoStreamInfo>,
    val audioStreams: List<AudioStreamInfo>,
    val textStreams: List<TextStreamInfo>,
    val format: String,
    val rotation: Int,
  ) {
    fun toMediaInfoData(fileName: String): MediaInfoData =
      MediaInfoData(
        general =
          GeneralInfo(
            completeName = fileName,
            format = format,
            fileSize =
              metadata.sizeBytes
                .takeIf { it > 0L }
                ?.toString()
                .orEmpty(),
            duration =
              metadata.durationMs
                .takeIf { it > 0L }
                ?.let { "$it ms" }
                .orEmpty(),
          ),
        videoStreams = videoStreams,
        audioStreams = audioStreams,
        textStreams = textStreams,
      )
  }

  private fun MediaFormat.numberValue(key: String): Number? =
    runCatching { getInteger(key) }.getOrNull()
      ?: runCatching { getLong(key) }.getOrNull()
      ?: runCatching { getFloat(key) }.getOrNull()

  private fun MediaFormat.textValue(key: String): String = runCatching { getString(key) }.getOrNull().orEmpty()

  internal fun subtitleLabel(mime: String): String =
    when {
      mime.contains("pgs") || mime.contains("hdmv") -> "PGS"
      mime.contains("subrip") || mime.contains("srt") -> "SRT"
      mime.contains("advanced substation alpha") || mime.contains("ass") -> "ASS"
      mime.contains("substation alpha") || mime.contains("ssa") -> "SSA"
      mime.contains("vtt") -> "VTT"
      mime.contains("tx3g") || mime.contains("quicktime-text") || mime.contains("3gpp-tt") -> "TX3G"
      mime.contains("vobsub") || mime.contains("microdvd") -> "SUB"
      mime.contains("idx") -> "IDX"
      mime.contains("dvb") -> "DVB"
      mime.contains("cea-608") -> "CEA-608"
      mime.contains("cea-708") -> "CEA-708"
      mime.contains("ttml") || mime.contains("dfxp") || mime.contains("stpp") -> "TTML"
      mime.contains("sbv") -> "SBV"
      mime.contains("ebu-stl") -> "STL"
      mime.contains("subtitle") || mime.contains("subtitles") || mime.startsWith("text/") -> GENERIC_SUBTITLE_LABEL
      else -> ""
    }

  /** True when [labels] name at least one subtitle track, and none of them only generically. */
  private fun hasSpecificSubtitleLabels(labels: String): Boolean {
    val names = labels.split(" ").filter(String::isNotBlank)
    return names.isNotEmpty() && names.none { it == GENERIC_SUBTITLE_LABEL }
  }

  /**
   * Joins the subtitle labels of both probes. A generic label goes once any track has a specific
   * one: it is usually the same track, seen by a probe that could not tell its format.
   */
  internal fun mergeSubtitleLabels(vararg labels: String): String {
    val names = labels.flatMap { it.split(" ") }.filter(String::isNotBlank).distinct()
    return names.filter { it != GENERIC_SUBTITLE_LABEL }.ifEmpty { names }.joinToString(" ")
  }

  private fun platformProbe(
    context: Context,
    uri: Uri,
  ): PlatformProbe? {
    // Keep the descriptor owned by ParcelFileDescriptor. Never detach/close a raw
    // FD in multiple native libraries; each framework parser borrows it here.
    val descriptor = context.contentResolver.openFileDescriptor(uri, "r") ?: return null
    descriptor.use { pfd ->
      val fd = pfd.fileDescriptor
      var durationMs = 0L
      var width = 0
      var height = 0
      var fps = 0f
      var rotation = 0
      var mediaMime = ""
      val videoStreams = mutableListOf<VideoStreamInfo>()
      val audioStreams = mutableListOf<AudioStreamInfo>()
      val textStreams = mutableListOf<TextStreamInfo>()
      var videoCodec = VideoCodecDescriptor("", "")

      val retriever = MediaMetadataRetriever()
      try {
        retriever.setDataSource(fd)
        durationMs = retriever
          .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
          ?.toLongOrNull() ?: 0L
        width = retriever
          .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
          ?.toIntOrNull() ?: 0
        height = retriever
          .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
          ?.toIntOrNull() ?: 0
        fps = retriever
          .extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)
          ?.toFloatOrNull() ?: 0f
        rotation = retriever
          .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
          ?.toIntOrNull() ?: 0
        mediaMime = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE).orEmpty()
      } catch (e: Exception) {
        Log.w(TAG, "Framework retriever could not read ${uri.lastPathSegment}", e)
      } finally {
        retriever.release()
      }

      val extractor = MediaExtractor()
      try {
        extractor.setDataSource(fd)
        for (index in 0 until extractor.trackCount) {
          val track = extractor.getTrackFormat(index)
          val mime = track.textValue(MediaFormat.KEY_MIME).lowercase()
          val streamDuration =
            track
              .numberValue(MediaFormat.KEY_DURATION)
              ?.toLong()
              ?.takeIf { it > 0L }
              ?.div(1000L) ?: 0L
          if (durationMs <= 0L && streamDuration > durationMs) durationMs = streamDuration
          when {
            mime.startsWith("video/") -> {
              val trackWidth = track.numberValue(MediaFormat.KEY_WIDTH)?.toInt() ?: 0
              val trackHeight = track.numberValue(MediaFormat.KEY_HEIGHT)?.toInt() ?: 0
              val trackFps = track.numberValue(MediaFormat.KEY_FRAME_RATE)?.toFloat() ?: 0f
              if (width <= 0) width = trackWidth
              if (height <= 0) height = trackHeight
              if (videoStreams.isEmpty() && trackFps.isFinite() && trackFps > 0f) fps = trackFps
              if (videoCodec.mimeType.isBlank()) {
                videoCodec =
                  if (mime == "video/dolby-vision") {
                    VideoCodecDescriptor("DOLBY VISION", mime)
                  } else {
                    VideoCodecSupportInspector.descriptor(mime, mime)
                  }
              }
              videoStreams +=
                VideoStreamInfo(
                  streamIndex = videoStreams.size,
                  format = videoCodec.label,
                  codecId = mime,
                  width = trackWidth.takeIf { it > 0 }?.toString().orEmpty(),
                  height = trackHeight.takeIf { it > 0 }?.toString().orEmpty(),
                  frameRate = trackFps.takeIf { it > 0f }?.toString().orEmpty(),
                  duration = streamDuration.takeIf { it > 0L }?.let { "$it ms" }.orEmpty(),
                )
            }
            mime.startsWith("audio/") -> {
              audioStreams +=
                AudioStreamInfo(
                  streamIndex = audioStreams.size,
                  format = mime.substringAfter('/').uppercase(),
                  codecId = mime,
                  duration = streamDuration.takeIf { it > 0L }?.let { "$it ms" }.orEmpty(),
                  channels = track.numberValue(MediaFormat.KEY_CHANNEL_COUNT)?.toString().orEmpty(),
                  samplingRate = track.numberValue(MediaFormat.KEY_SAMPLE_RATE)?.toString().orEmpty(),
                  bitRate = track.numberValue(MediaFormat.KEY_BIT_RATE)?.toString().orEmpty(),
                  language = track.textValue(MediaFormat.KEY_LANGUAGE),
                )
            }
            else -> {
              val subtitle = subtitleLabel(mime)
              if (subtitle.isNotBlank()) {
                textStreams +=
                  TextStreamInfo(
                    streamIndex = textStreams.size,
                    format = subtitle,
                    codecId = mime,
                    language = track.textValue(MediaFormat.KEY_LANGUAGE),
                  )
              }
            }
          }
        }
      } catch (e: Exception) {
        // Missing tracks should not crash a library scan; keep retriever results.
        Log.w(TAG, "Framework extractor could not read ${uri.lastPathSegment}", e)
      } finally {
        extractor.release()
      }

      val subtitleCodecs = textStreams.map { it.format }.distinct().joinToString(" ")
      return PlatformProbe(
        metadata =
          VideoMetadata(
            sizeBytes = pfd.statSize.takeIf { it > 0L } ?: 0L,
            durationMs = durationMs,
            width = width,
            height = height,
            fps = fps,
            hasEmbeddedSubtitles = textStreams.isNotEmpty(),
            subtitleCodec = subtitleCodecs,
            videoCodec = videoCodec.label,
            videoCodecMimeType = videoCodec.mimeType,
          ),
        videoStreams = videoStreams,
        audioStreams = audioStreams,
        textStreams = textStreams,
        format = mediaMime,
        rotation = rotation,
      )
    }
  }

  internal fun formatReport(
    info: MediaInfoData,
    fileName: String,
    chapters: List<Pair<String, String>> = emptyList(),
  ): Report =
    Report(
      info,
      buildString {
        fun section(
          name: String,
          vararg fields: Pair<String, String>,
        ) {
          appendLine()
          appendLine(name)
          for ((label, value) in fields) {
            if (value.isNotBlank()) appendLine("$label : ${value.replace('\n', ' ').replace('\r', ' ')}")
          }
        }

        appendLine("MEDIA INFO - ${fileName.replace('\n', ' ').replace('\r', ' ')}")
        section(
          "General",
          "Complete name" to info.general.completeName,
          "Format" to info.general.format,
          "File size" to info.general.fileSize,
          "Duration" to info.general.duration,
          "Overall bit rate" to info.general.overallBitRate,
          "Title" to info.general.title,
        )
        info.videoStreams.forEach { stream ->
          section(
            "Video",
            "ID" to stream.id,
            "Format" to stream.format,
            "Format info" to stream.formatInfo,
            "Format profile" to stream.formatProfile,
            "Codec ID" to stream.codecId,
            "Width" to stream.width,
            "Height" to stream.height,
            "Frame rate" to stream.frameRate,
            "HDR format" to stream.hdrFormat,
            "Bit depth" to stream.bitDepth,
            "Bit rate" to stream.bitRate,
            "Color space" to stream.colorSpace,
          )
        }
        info.audioStreams.forEach { stream ->
          section(
            "Audio",
            "ID" to stream.id,
            "Format" to stream.format,
            "Format info" to stream.formatInfo,
            "Format profile" to stream.formatProfile,
            "Codec ID" to stream.codecId,
            "Channels" to stream.channels,
            "Channel layout" to stream.channelLayout,
            "Sampling rate" to stream.samplingRate,
            "Bit depth" to stream.bitDepth,
            "Bit rate" to stream.bitRate,
            "Title" to stream.title,
            "Language" to stream.language,
          )
        }
        info.textStreams.forEach { stream ->
          section(
            "Text",
            "ID" to stream.id,
            "Format" to stream.format,
            "Codec ID" to stream.codecId,
            "Title" to stream.title,
            "Language" to stream.language,
          )
        }
        if (chapters.isNotEmpty()) section("Menu", *chapters.toTypedArray())
      },
    )

  /**
   * Data class to hold basic video metadata (size, duration, resolution, and framerate)
   */
  data class VideoMetadata(
    val sizeBytes: Long,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val fps: Float,
    val hasEmbeddedSubtitles: Boolean,
    val subtitleCodec: String = "",
    val videoCodec: String = "",
    val videoCodecMimeType: String = "",
  )

  /**
   * Rotation only needs the Android retriever; do not open native MediaInfo for it.
   */
  suspend fun getRotation(
    context: Context,
    uri: Uri,
    fileName: String = "",
  ): Int =
    withContext(Dispatchers.IO) {
      runCatching {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { descriptor ->
          val retriever = MediaMetadataRetriever()
          try {
            retriever.setDataSource(descriptor.fileDescriptor)
            retriever
              .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
              ?.toFloatOrNull()
              ?.toInt() ?: 0
          } finally {
            retriever.release()
          }
        } ?: 0
      }.getOrDefault(0)
    }
}

/** Pure descriptor matching and output naming policies, usable without Android/JNI. */
internal object MediaInfoExportPolicy {
  fun parseExportDescriptor(descriptor: String): MediaInfoOps.EmbeddedExport? {
    val parts = descriptor.split('|', limit = 7)
    if (parts.size != 7 || parts[0] !in setOf("s", "a")) return null
    val index = parts[1].toIntOrNull()?.takeIf { it >= 0 } ?: return null
    val ordinal = parts[2].toIntOrNull()?.takeIf { it >= 0 } ?: return null
    val trackId = parts[3].toIntOrNull() ?: return null
    val extension = parts[5].takeIf { it.isEmpty() || it in exportExtensions } ?: return null
    val encodedName = parts[6]
    if (encodedName.length % 2 != 0 || encodedName.length > 1024) return null
    val bytes = ByteArray(encodedName.length / 2)
    for (index in bytes.indices) {
      bytes[index] = encodedName.substring(index * 2, index * 2 + 2).toIntOrNull(16)?.toByte() ?: return null
    }
    val name = bytes.toString(Charsets.UTF_8)
    return MediaInfoOps.EmbeddedExport(descriptor, parts[0], index, ordinal, trackId, extension, name)
  }

  val exportExtensions =
    setOf(
      "srt",
      "ass",
      "vtt",
      "sup",
      "mks",
      "mp4",
      "mov",
      "ttf",
      "otf",
      "ttc",
      "woff",
      "woff2",
      "png",
      "jpg",
      "gif",
      "webp",
      "bmp",
    )

  // The framework extractor may omit PGS/ASS tracks. Never try to attach a native
  // export to an incomplete report row by position; present the actual inventory instead.
  fun fallbackSubtitleExports(
    entries: List<MediaInfoOps.EmbeddedExport>,
    reportCount: Int,
  ): List<MediaInfoOps.EmbeddedExport> = entries.filter { it.isSubtitle }.takeIf { it.size != reportCount }.orEmpty()

  fun fallbackAttachmentExports(
    entries: List<MediaInfoOps.EmbeddedExport>,
    reportNames: List<String>,
  ): List<MediaInfoOps.EmbeddedExport> = if (reportNames.isEmpty()) entries.filter { it.isAttachment } else emptyList()

  fun subtitleExportProperties(entry: MediaInfoOps.EmbeddedExport): List<Pair<String, String>> =
    buildList {
      val format =
        when (entry.extension) {
          "srt" -> "SubRip"
          "ass" -> "ASS"
          "vtt" -> "WebVTT"
          "sup" -> "PGS"
          else -> null
        }
      format?.let { add("Format" to it) }
      if (entry.trackId > 0) add("ID" to entry.trackId.toString())
      if (entry.name.isNotBlank()) add("Language" to entry.name)
      if (entry.extension.isNotBlank()) add("Export format" to entry.extension.uppercase(Locale.ROOT))
    }

  fun matchSubtitleExport(
    entries: List<MediaInfoOps.EmbeddedExport>,
    reportCount: Int,
    ordinal: Int,
    reportId: Int?,
  ): MediaInfoOps.EmbeddedExport? {
    val subtitles = entries.filter { it.isSubtitle }
    if (reportId != null && reportId > 0) {
      subtitles.singleOrNull { it.trackId == reportId }?.let { return it }
    }
    return subtitles.takeIf { it.size == reportCount }?.singleOrNull { it.ordinal == ordinal }
  }

  fun matchAttachmentExport(
    entries: List<MediaInfoOps.EmbeddedExport>,
    reportNames: List<String>,
    ordinal: Int,
    reportName: String,
  ): MediaInfoOps.EmbeddedExport? {
    val attachments = entries.filter { it.isAttachment }
    attachments.singleOrNull { it.name == reportName }?.let { return it }
    // Duplicate attachment names are safe to address only if the inventory's ordering matches.
    if (attachments.map { it.name } == reportNames) return attachments.getOrNull(ordinal)
    return null
  }

  fun exportBaseName(
    fileName: String,
    entry: MediaInfoOps.EmbeddedExport,
  ): String =
    if (entry.isAttachment) {
      entry.name
        .substringAfterLast('/')
        .substringAfterLast('\\')
        .substringBeforeLast('.')
        .ifBlank { "attachment-${entry.index + 1}" }
    } else {
      val source = fileName.substringAfterLast('/').substringAfterLast('\\').substringBeforeLast('.')
      val language =
        entry.name
          .takeIf { it.matches(Regex("[A-Za-z0-9_-]{1,16}")) }
          ?.let { "-$it" }
          .orEmpty()
      "$source-subtitle-${entry.ordinal + 1}$language"
    }

  fun uniqueExportName(
    base: String,
    extension: String,
    existingLowercaseNames: Set<String>,
  ): String {
    require(extension in exportExtensions)
    // Drop traversal, hidden files, separators, reserved/control characters and oversized names.
    val safe =
      base
        .replace(Regex("[\\p{Cntrl}\\p{Cf}<>:\"/\\\\|?*]"), "_")
        .trim(' ', '.')
        .take(80)
        .trimEnd(' ', '.')
        .ifBlank { "media-export" }
    val candidate = "$safe.$extension"
    if (candidate.lowercase(Locale.ROOT) !in existingLowercaseNames) return candidate
    for (number in 1..10000) {
      val alternate = "$safe ($number).$extension"
      if (alternate.lowercase(Locale.ROOT) !in existingLowercaseNames) return alternate
    }
    throw IOException("No unique export file name")
  }
}
