/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package app.gyrolet.mpvrx.utils.media

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.Build

enum class VideoDecodeSupport {
  HARDWARE,
  SOFTWARE,
  UNSUPPORTED,
  UNKNOWN,
}

data class VideoCodecDescriptor(
  val label: String,
  val mimeType: String,
)

data class VideoCodecSupport(
  val codecLabel: String,
  val decodeSupport: VideoDecodeSupport,
)

object VideoCodecSupportInspector {
  private val mpvCodecIdsByMimeType =
    linkedMapOf(
      "video/avc" to "h264",
      "video/hevc" to "hevc",
      "video/av01" to "av1",
      "video/x-vnd.on2.vp9" to "vp9",
      "video/x-vnd.on2.vp8" to "vp8",
      "video/mpeg2" to "mpeg2video",
      "video/mp4v-es" to "mpeg4",
      "video/wvc1" to "vc1",
      "video/3gpp" to "h263",
    )

  private data class DecoderCapability(
    val isHardware: Boolean,
    val videoCapabilities: MediaCodecInfo.VideoCapabilities?,
    /** Guaranteed render points, or null when the vendor HAL reports none (pre-Android-10 HALs). */
    val performancePoints: List<MediaCodecInfo.VideoCapabilities.PerformancePoint>?,
    /** `CodecProfileLevel` profile constants this decoder claims, empty when the HAL reports none. */
    val profiles: List<Int> = emptyList(),
  )

  private val hardwareDecoderMimeTypes by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
    runCatching {
      MediaCodecList(MediaCodecList.ALL_CODECS)
        .codecInfos
        .asSequence()
        .filterNot { it.isEncoder }
        .filter(::isHardwareDecoder)
        .flatMap { it.supportedTypes.asSequence() }
        .map { it.lowercase() }
        .toSet()
    }.getOrDefault(emptySet())
  }

  private val decoderCapabilities by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
    val capabilities = mutableMapOf<String, MutableList<DecoderCapability>>()
    val _ =
      runCatching {
        MediaCodecList(MediaCodecList.ALL_CODECS)
          .codecInfos
          .asSequence()
          .filterNot { it.isEncoder }
          .forEach { codecInfo ->
            val isHardware = isHardwareDecoder(codecInfo)
            codecInfo.supportedTypes.forEach { mimeType ->
              val key = mimeType.lowercase()
              val videoCapabilities =
                runCatching { codecInfo.getCapabilitiesForType(mimeType).videoCapabilities }.getOrNull()
              capabilities.getOrPut(key, ::mutableListOf).add(
                DecoderCapability(
                  isHardware = isHardware,
                  videoCapabilities = videoCapabilities,
                  performancePoints =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                      runCatching { videoCapabilities?.supportedPerformancePoints?.toList() }.getOrNull()
                    } else {
                      null
                    },
                  profiles =
                    runCatching {
                      codecInfo.getCapabilitiesForType(mimeType).profileLevels?.map { it.profile }?.toList()
                    }.getOrNull().orEmpty(),
                ),
              )
            }
          }
      }
    capabilities
  }

  fun hardwareDecoderCodecIds(): List<String> =
    mpvCodecIdsByMimeType.mapNotNull { (mimeType, codecId) ->
      codecId.takeIf { mimeType in hardwareDecoderMimeTypes }
    }

  /**
   * Whether some hardware VP9 decoder on this device claims the given VP9 [profile] (0-3).
   * Advertising `vp9` in `hwdec-codecs` from MIME type alone is not enough: a HAL that lists the
   * VP9 MIME type but only implements Profile 0 accepts Profile 2 files at decoder init and then
   * rejects every frame, leaving a black screen with audio (#1138). When no hardware decoder
   * reports any profiles, the claims carry no information, so this returns true and keeps the
   * previous behaviour for those devices.
   */
  fun hardwareSupportsVp9Profile(profile: Int): Boolean {
    val mediaCodecProfile =
      when (profile) {
        0 -> MediaCodecInfo.CodecProfileLevel.VP9Profile0
        1 -> MediaCodecInfo.CodecProfileLevel.VP9Profile1
        2 -> MediaCodecInfo.CodecProfileLevel.VP9Profile2
        3 -> MediaCodecInfo.CodecProfileLevel.VP9Profile3
        else -> return false
      }
    val hardware = decoderCapabilities["video/x-vnd.on2.vp9"].orEmpty().filter { it.isHardware }
    if (hardware.none { it.profiles.isNotEmpty() }) return true
    return hardware.any { mediaCodecProfile in it.profiles }
  }

  fun descriptor(
    format: String,
    codecId: String,
  ): VideoCodecDescriptor {
    val signature = "$format $codecId".uppercase()
    return when {
      "DOLBY VISION" in signature || "DVHE" in signature || "DOVI" in signature ->
        VideoCodecDescriptor("DOLBY VISION", "video/dolby-vision")
      "HEVC" in signature || "H.265" in signature || "H265" in signature ->
        VideoCodecDescriptor("HEVC", "video/hevc")
      "AVC" in signature || "H.264" in signature || "H264" in signature ->
        VideoCodecDescriptor("H.264", "video/avc")
      "AV1" in signature || "AV01" in signature ->
        VideoCodecDescriptor("AV1", "video/av01")
      "VP9" in signature || "VP09" in signature ->
        VideoCodecDescriptor("VP9", "video/x-vnd.on2.vp9")
      "VP8" in signature || "VP08" in signature ->
        VideoCodecDescriptor("VP8", "video/x-vnd.on2.vp8")
      "MPEG-4 VISUAL" in signature || "MP4V" in signature ->
        VideoCodecDescriptor("MPEG-4", "video/mp4v-es")
      "MPEG VIDEO" in signature || "MPEG-2" in signature ->
        VideoCodecDescriptor("MPEG-2", "video/mpeg2")
      "H.263" in signature || "H263" in signature ->
        VideoCodecDescriptor("H.263", "video/3gpp")
      "VC-1" in signature || "WVC1" in signature ->
        VideoCodecDescriptor("VC-1", "video/wvc1")
      else ->
        VideoCodecDescriptor(
          label = format.ifBlank { codecId }.ifBlank { "UNKNOWN" }.uppercase(),
          mimeType = "",
        )
    }
  }

  fun inspect(
    codecLabel: String,
    mimeType: String,
    width: Int = 0,
    height: Int = 0,
    frameRate: Float = 0f,
  ): VideoCodecSupport {
    if (codecLabel.isBlank()) {
      return VideoCodecSupport("UNKNOWN", VideoDecodeSupport.UNKNOWN)
    }
    if (mimeType.isBlank()) {
      return VideoCodecSupport(codecLabel, VideoDecodeSupport.UNKNOWN)
    }

    val matchingDecoders =
      decoderCapabilities[mimeType.lowercase()].orEmpty().filter { decoder ->
        decoder.supports(width = width, height = height, frameRate = frameRate)
      }
    val support =
      when {
        matchingDecoders.any { it.isHardware } -> VideoDecodeSupport.HARDWARE
        matchingDecoders.any { !it.isHardware } -> VideoDecodeSupport.SOFTWARE
        else -> VideoDecodeSupport.UNSUPPORTED
      }
    return VideoCodecSupport(codecLabel, support)
  }

  /**
   * Whether some hardware decoder for [mimeType] guarantees [width]x[height]@[frameRate] through
   * its supported performance points (https://developer.android.com/media/optimize/performance/codec):
   * a point at or above the target in every dimension means the platform guarantees that rate
   * without frame drops. Null when no hardware decoder reports points at all (software-only
   * codec, or a vendor HAL old enough to predate the data), so callers can fall back to the
   * codec's own size/rate claims.
   */
  fun hardwareCoversPerformancePoint(
    mimeType: String,
    width: Int,
    height: Int,
    frameRate: Float,
  ): Boolean? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || width <= 0 || height <= 0 || frameRate <= 0f) return null
    val hardware = decoderCapabilities[mimeType.lowercase()].orEmpty().filter { it.isHardware }
    if (hardware.none { it.performancePoints != null }) return null
    // PerformancePoint's rate is an integer count; truncating 59.94 to 59 keeps a 60 fps
    // point covering 59.94 content, which is the intent of the guarantee.
    val target =
      runCatching {
        MediaCodecInfo.VideoCapabilities.PerformancePoint(width, height, frameRate.toInt())
      }.getOrNull() ?: return null
    return hardware.any { decoder ->
      decoder.performancePoints.orEmpty().any { it.covers(target) }
    }
  }

  /** This device's best guaranteed hardware-decoding point for [mimeType], formatted for display. */
  fun bestHardwarePerformancePoint(mimeType: String): String? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
    val points =
      decoderCapabilities[mimeType.lowercase()]
        .orEmpty()
        .filter { it.isHardware }
        .flatMap { it.performancePoints.orEmpty() }
    val best =
      points.maxByOrNull { point ->
        val (w, h, fps) = parsePerformancePoint(point)
        w.toLong() * h.toLong() * fps.toLong()
      } ?: return null
    return formatPerformancePoint(best)
  }

  /**
   * Formats a point as "3840x2160@60fps". The framework class exposes no dimension accessors,
   * only `toString()` ("WxH@F"), so the label is rebuilt from that string when it parses.
   */
  fun formatPerformancePoint(point: MediaCodecInfo.VideoCapabilities.PerformancePoint): String {
    val (width, height, fps) = parsePerformancePoint(point)
    return if (width > 0 && height > 0 && fps > 0) {
      "%dx%d@%dfps".format(width, height, fps)
    } else {
      point.toString()
    }
  }

  private fun parsePerformancePoint(point: MediaCodecInfo.VideoCapabilities.PerformancePoint): Triple<Int, Int, Int> {
    val text = point.toString()
    val width = text.substringBefore('x').toIntOrNull() ?: 0
    val height = text.substringAfter('x').substringBefore('@').toIntOrNull() ?: 0
    val fps = text.substringAfter('@').toIntOrNull() ?: 0
    return Triple(width, height, fps)
  }

  private fun DecoderCapability.supports(
    width: Int,
    height: Int,
    frameRate: Float,
  ): Boolean {
    if (width <= 0 || height <= 0) return true
    // A guaranteed performance point is positive evidence even when the codec's own
    // size/rate claim (from the vendor XML) is narrower than what it actually renders.
    if (frameRate > 0f && performancePoints != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      val target =
        runCatching {
          MediaCodecInfo.VideoCapabilities.PerformancePoint(width, height, frameRate.toInt())
        }.getOrNull()
      if (target != null && performancePoints.any { it.covers(target) }) return true
    }
    val capabilities = videoCapabilities ?: return true
    return runCatching {
      if (frameRate > 0f) {
        capabilities.areSizeAndRateSupported(width, height, frameRate.toDouble()) ||
          capabilities.areSizeAndRateSupported(height, width, frameRate.toDouble())
      } else {
        capabilities.isSizeSupported(width, height) || capabilities.isSizeSupported(height, width)
      }
    }.getOrDefault(false)
  }

  private fun isHardwareDecoder(codecInfo: MediaCodecInfo): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      codecInfo.isHardwareAccelerated
    } else {
      !isSoftwareDecoder(codecInfo.name)
    }

  private fun isSoftwareDecoder(name: String): Boolean {
    val normalized = name.lowercase()
    return normalized.startsWith("omx.google.") ||
      normalized.startsWith("c2.android.") ||
      normalized.startsWith("omx.ffmpeg.") ||
      normalized.contains(".sw.") ||
      normalized.contains("software")
  }
}
