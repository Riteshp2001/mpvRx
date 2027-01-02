/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package app.gyrolet.mpvrx.ui.editor

import app.gyrolet.mpvrx.ui.editor.MpvNativeBuild.ALL
import app.gyrolet.mpvrx.ui.editor.MpvNativeBuild.FONGMI

// mpvlibAndroid v1.1.11.5 release source commits and FongMi/mpv's fongmi option/command tables.
// The upstream manual can refresh independently; it does not describe the shipped Android branches.
internal val mpvNativeHelpEntries =
  listOf(
    option(
      "audio-crossfade=<0..30>",
      "Seconds to overlap consecutive playlist items. 0 disables it. Uses PCM and needs an eligible next item.",
      ALL,
    ),
    option(
      "audio-crossfade-next=<yes|no>",
      "Arm crossfade when an application loads the next file itself instead of advancing mpv's playlist. Varies per transition.",
      ALL,
    ),
    option(
      "af=skipsilence[=threshold=-30:min-duration=0.1:retention=0.2:max-keep=2:floor=10]",
      "Shorten quiet sections. Threshold is in dB, min-duration and max-keep in seconds, retention is a fraction, " +
        "and floor is a percentage. Use af-add to keep existing filters.",
      ALL,
      name = "af=skipsilence",
    ),
    option(
      "hr-seek-continue=<0..60>",
      "For close forward precise seeks, decode toward the target instead of seeking back to a keyframe. " +
        "Default: 2 seconds. Set 0 to disable.",
      ALL,
    ),
    option(
      "sub-back-radius=<0..1000>",
      "Round text subtitle background boxes (sub-border-style=background-box). Units match the subtitle style. Default: 0.",
      ALL,
    ),
    option("bluray-region=<auto|a|b|c>", "Set the Blu-ray player region used by disc menus. Default: auto.", ALL),
    option(
      "bluray-uo-restriction=<auto|disabled|relaxed|safe|compliant>",
      "Choose how strictly Blu-ray navigation respects the disc's prohibited operations. Default: auto.",
      ALL,
    ),
    option(
      "bluray-min-title-length=<0..86400>",
      "Hide Blu-ray playlists shorter than this many seconds. 0 lists all titles. If all are too short, keep the full list.",
      ALL,
    ),
    option("bluray-key-file=<path>", "Select the path to the key configuration file used by libbluray.", ALL),
    option("dvd-region=<auto|1..8>", "Choose the DVD player region used by disc navigation. Default: auto.", ALL),
    property(
      "android-video-rect",
      "Android video viewport and bounds as width:height:left:top:right:bottom, in pixels.",
      ALL,
    ),
    option(
      "android-dolby-vision-output=<configured|direct>",
      "Keep the selected renderer (configured, default), or let MediaCodec draw only Dolby Vision tracks directly. " +
        "Direct needs a Dolby Vision decoder, hwdec=mediacodec, a native SurfaceView and mpvRx's subtitle/OSD layer. " +
        "It bypasses GPU tone mapping and filters.",
    ),
    option(
      "demuxer-dovi-profile7=<preserve|hdr10|p81|auto|auto-hdr10>",
      "Profile 7 only: preserve keeps both layers and metadata; hdr10 uses just the base; p81 converts metadata " +
        "and drops the extra layer. auto chooses by device and stream layout; auto-hdr10 uses HDR10 as the FEL fallback. " +
        "Native default: preserve. The app's Auto policy uses its own renderer-aware policy.",
    ),
    option(
      "android-dovi-fel=<no|auto|require>",
      "Reconstruct the full Profile 7 enhancement layer with two MediaCodec decoders. Use gpu-next, Vulkan, " +
        "hwdec=mediacodec and configured Dolby Vision output. no is the default. auto can reopen seekable input " +
        "with its compatibility mode; require needs preserve and fails instead of falling back.",
    ),
    option(
      "android-vulkan-aimagereader-backend=<auto|direct|compute|fragment>",
      "Choose how Vulkan imports zero-copy MediaCodec frames. auto prefers direct YCbCr sampling; forcing " +
        "a backend disables fallback between import methods. Reopen playback to compare.",
    ),
    option(
      "android-keep-video-frame=<yes|no>",
      "Keep the last submitted frame on the same Android surface until new video arrives. Requires force-window=yes.",
    ),
    option(
      "motion-interpolation=<0..240>",
      "FongMi builds: generate motion-compensated frames on a supported gpu-next/Vulkan renderer with " +
        "display sync. The number is a target FPS; 0 disables it. Separate from upstream interpolation.",
    ),
    option(
      "interpolation=<no|yes|motion>",
      "Frame interpolation mode. \"motion\" generates motion-compensated frames through libplacebo " +
        "(needs PL_API_VER >= 418 and display sync); \"yes\" is the older frame mixing. mpvRx drives " +
        "\"motion\" for motion interpolation on Standard/No-Vulkan builds.",
    ),
    option(
      "demuxer-lavf-hls-hint=<yes|no>",
      "Help probe an HLS playlist at a nonstandard URL. Only supplies the MIME hint after an extended M3U header; " +
        "does not force the demuxer. Native default: no. mpvRx enables it on FongMi builds.",
    ),
    option("proxy-url=<url>", "Base URL for explicit proxy:// inputs. It does not proxy ordinary HTTP URLs."),
    option("force-iso=<yes|no>", "Open a disc image without a recognizable .iso suffix. Prefer a per-file option."),
    option("sub-font-file=<path>[,<index>[,<family>]]", "Prefer a specific local subtitle font file and face."),
    option(
      "sub-font-size-em=<0..9000>",
      "Set converted text and TTML subtitle size in em pixels at 720p. 0 uses sub-font-size. Native ASS is unchanged.",
    ),
    option("sub-offset-y=<-100..100>", "Move rendered primary subtitles vertically, in percent of the viewport."),
    option("secondary-sub-offset-y=<-100..100>", "Move rendered secondary subtitles vertically."),
    option("image-subs-brightness=<0.5..2.0>", "Multiply the brightness of bitmap subtitles. Default: 1."),
    option(
      "image-subs-override=<yes|no>",
      "Use a custom color for bitmap subtitles instead of their original palette.",
    ),
    option("image-subs-color=<color>", "Set the replacement color used with image-subs-override=yes."),
    option(
      "config-ignore-options=<option1,option2,...>",
      "Client startup option that protects named settings from configuration files and profiles. Not an mpv.conf setting.",
      hostOnly = true,
    ),
    option("android-osd-wid=<id>", "Native window handle supplied by the app for subtitles and OSD.", hostOnly = true),
    option("android-osd-surface-size=<WxH>", "Size in pixels of the app's separate OSD surface.", hostOnly = true),
    option(
      "android-video-surface-transform=<yes|no>",
      "Delegate fitting, scaling and panning to host geometry instead of applying them again in mpv.",
      hostOnly = true,
    ),
    command("unload-script <client-id>", "Ask a script returned by load-script to shut down asynchronously."),
    command(
      "android-set-gpu-output <gpu-next> <vulkan>",
      "Switch the running Android GPU output. Both arguments are yes/no. The native command rolls back on failure.",
      hostOnly = true,
    ),
    command(
      "android-video-geometry <view-width> <view-height> <left> <top> <right> <bottom> [<subtitle-aspect>]",
      "Publish the host's viewport and video rectangle in pixels as one update.",
      hostOnly = true,
    ),
    command("android-video-geometry-clear", "Release the host's published geometry.", hostOnly = true),
    command(
      "android-surface-frame <token> <width> <height>",
      "Request a frame at the new surface size and use android-video-surface-frame to observe completion.",
      hostOnly = true,
    ),
    property("media-live", "Reports live media when the demuxer knows; unavailable while detection is undecided."),
    property(
      "hls-ad-timeline",
      "Original HLS VOD duration and removed intervals, in microseconds, if the demuxer reports them.",
    ),
    property("vo-presentation-delay", "Measured time from a frame's audio-clock deadline to display, in seconds."),
    property(
      "audio-passthrough-failed",
      "Whether the current audio chain fell back to PCM after passthrough failed to open.",
    ),
    property(
      "motion-interpolation-info",
      "Motion renderer state, capability, target FPS, frame counters and GPU timings.",
    ),
    property(
      "android-gpu-output-switch-supported",
      "Whether Android can currently use its live renderer switch command.",
    ),
    property("android-video-surface-transform-active", "Whether the current renderer is using host geometry."),
    property(
      "android-video-surface-frame",
      "Last output submission matching the active request, as token:width:height.",
    ),
    property("disc-navigation-active", "Whether the current optical-disc stream has navigation enabled."),
    property("disc-menu-supported", "Whether the current DVD or Blu-ray can open a menu."),
    property("sub-bitmap", "Decoded primary bitmap subtitle frame, independently of visibility."),
    property("secondary-sub-bitmap", "Decoded secondary bitmap subtitle frame, independently of visibility."),
    property(
      "track-list/N/source-dolby-vision-profile",
      "Original Dolby Vision profile before any demuxer conversion.",
    ),
    property("track-list/N/source-dolby-vision-level", "Original Dolby Vision level before any demuxer conversion."),
    property(
      "dolby-vision-fel-active",
      "Whether gpu-next submitted video from the dual-MediaCodec Profile 7 FEL path.",
    ),
    property(
      "dolby-vision-fel-info",
      "While dolby-vision-fel-active: bl-decoder and el-decoder names plus rendered-frames, the count of " +
        "enhancement-layer frames reconstructed since the last output reset.",
    ),
    property(
      "track-list/N/albumart-data",
      "Encoded cover-art bytes for an attached-image track, exposed via the native API.",
    ),
    property("user-data/stats/text", "Plain-text stats from FongMi's stats script when it exports the general page."),
  )

internal fun withNativeExtensions(upstream: List<HelpEntry>): List<HelpEntry> =
  (mpvNativeHelpEntries + upstream).distinctBy { it.kind to it.name }

private fun option(
  signature: String,
  description: String,
  build: MpvNativeBuild = FONGMI,
  hostOnly: Boolean = false,
  name: String = signature.substringBefore('='),
) = nativeEntry(name, HelpEntryKind.OPTION, signature, description, build, hostOnly)

private fun command(
  signature: String,
  description: String,
  hostOnly: Boolean = false,
) = nativeEntry(signature.substringBefore(' '), HelpEntryKind.COMMAND, signature, description, FONGMI, hostOnly)

private fun property(
  name: String,
  description: String,
  build: MpvNativeBuild = FONGMI,
) = nativeEntry(name, HelpEntryKind.PROPERTY, name, description, build, hostOnly = false)

private fun nativeEntry(
  name: String,
  kind: HelpEntryKind,
  signature: String,
  description: String,
  build: MpvNativeBuild,
  hostOnly: Boolean,
) = HelpEntry(
  name = name,
  kind = kind,
  category = if (build == FONGMI) "Android extensions: FongMi / Google Play" else "Android extensions: All builds",
  signature = signature,
  description = description,
  nativeBuild = build,
  hostOnly = hostOnly,
)
