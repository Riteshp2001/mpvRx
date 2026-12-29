/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player.controls.components.sheets

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.BuildConfig
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.preferences.DecoderPreferences
import app.gyrolet.mpvrx.preferences.MpvConfigOverridePolicy
import app.gyrolet.mpvrx.presentation.components.LocalPlaybackSheets
import app.gyrolet.mpvrx.presentation.components.PlayerSheet
import app.gyrolet.mpvrx.presentation.components.TrackSheet
import app.gyrolet.mpvrx.ui.player.Decoder
import app.gyrolet.mpvrx.ui.player.FongMiMpv
import app.gyrolet.mpvrx.ui.player.MediaCodecEmbed
import app.gyrolet.mpvrx.ui.player.PlaybackSession
import app.gyrolet.mpvrx.ui.player.RendererBackendPolicy
import app.gyrolet.mpvrx.ui.theme.AppConnectedShapeTokens
import app.gyrolet.mpvrx.ui.theme.ConnectedLayout
import app.gyrolet.mpvrx.ui.theme.connectedShape
import org.koin.compose.koinInject

@Composable
fun DecodersSheet(
  selectedDecoder: Decoder,
  onSelect: (Decoder) -> Unit,
  onDismissRequest: () -> Unit,
) {
  val gpuApi by PlaybackSession.propString["gpu-api"].collectAsState()
  val isVulkanActive = gpuApi == "vulkan"
  val directMediaCodecAllowed =
    RendererBackendPolicy.canUseDirectMediaCodec(
      usesVulkan = isVulkanActive,
      buildSupportsMediaCodecVulkan = BuildConfig.MPV_SUPPORTS_MEDIACODEC_VULKAN,
    )
  val liveOutput = FongMiMpv.isBuildSupported &&
    listOf("vo", "gpu-api", "gpu-context", "hwdec").none { MpvConfigOverridePolicy.isOwnedByMpvConf(it) }
  val output = if (liveOutput) PlaybackSession.propString["current-vo"].collectAsState().value else null
  val currentOutput = RendererBackendPolicy.effectiveVideoOutput(output, PlaybackSession.videoOutput)
  val mediaCodecEmbed = currentOutput == MediaCodecEmbed.VO
  val availability by PlaybackSession.decoderAvailability.collectAsState()
  val playback by PlaybackSession.state.collectAsState()
  val failure = availability.takeIf { it.generation == playback.generation }
  val preferences = koinInject<DecoderPreferences>()
  val context = LocalContext.current

  val outputs = listOf("gpu", "gpu-next", MediaCodecEmbed.VO)
  val showOutput = liveOutput && currentOutput in outputs
  val useTrackSheet = showOutput && LocalPlaybackSheets.current
  val outputRows: LazyListScope.() -> Unit = {
    item { TrackSectionTitle(stringResource(R.string.player_video_output)) }
    itemsIndexed(outputs, key = { _, vo -> "output-$vo" }) { index, vo ->
      val unavailable = vo == MediaCodecEmbed.VO && failure?.embedUnavailable == true
      AudioTrackRow(
        modifier = if (useTrackSheet) Modifier.padding(horizontal = 8.dp, vertical = 2.dp) else Modifier,
        shape = connectedShape(index, outputs.size, ConnectedLayout.Vertical),
        title = when (vo) {
          "gpu" -> "GPU"
          "gpu-next" -> "GPU Next"
          else -> "MediaCodec Embed"
        },
        details = if (unavailable) stringResource(R.string.player_settings_dependency) else stringResource(
          when (vo) {
            "gpu" -> R.string.decoder_gpu_detail
            "gpu-next" -> R.string.decoder_gpu_next_detail
            else -> R.string.pref_decoder_mediacodec_embed_summary
          },
        ),
        isSelected = currentOutput == vo && !unavailable,
        enabled = !unavailable,
        onClick = {
          if (vo != MediaCodecEmbed.VO) preferences.gpuNext.set(vo == "gpu-next")
          preferences.mediaCodecEmbed.set(vo == MediaCodecEmbed.VO)
        },
      )
    }
  }
  val decoderRows: LazyListScope.() -> Unit = {
    val decoders = Decoder.entries.minusElement(Decoder.Auto)
    if (showOutput) item { TrackSectionTitle(stringResource(R.string.player_decoding_method)) }
    itemsIndexed(decoders, key = { _, decoder -> decoder.name }) { index, decoder ->
      val unavailable = failure?.failedModes?.contains(decoder.value) == true ||
        (mediaCodecEmbed && decoder == Decoder.HWPlus && failure?.embedUnavailable == true)
      AudioTrackRow(
        modifier = if (useTrackSheet) Modifier.padding(horizontal = 8.dp, vertical = 2.dp) else Modifier,
        shape = connectedShape(index, decoders.size, ConnectedLayout.Vertical),
        title = decoder.title,
        details = if (unavailable) stringResource(R.string.player_settings_dependency) else stringResource(
          when (decoder) {
            Decoder.SW -> R.string.decoder_software_detail
            Decoder.HW -> R.string.decoder_hw_copy_detail
            Decoder.HWPlus -> R.string.decoder_hw_direct_detail
            else -> R.string.decoder_auto_detail
          },
        ),
        isSelected = !unavailable && (if (mediaCodecEmbed) decoder == Decoder.HWPlus else selectedDecoder == decoder),
        // Unsupported renderer/build combinations retain the existing explanatory tap.
        // A decoder proven unavailable for this video is instead disabled.
        enabled = !unavailable && (!mediaCodecEmbed || decoder == Decoder.HWPlus),
        onClick = {
          if (decoder == Decoder.HWPlus && !mediaCodecEmbed && !directMediaCodecAllowed) {
            val messageRes =
              if (isVulkanActive && !BuildConfig.MPV_SUPPORTS_MEDIACODEC_VULKAN) {
                R.string.toast_hwplus_unsupported_build
              } else {
                R.string.toast_hwplus_requires_vulkan
              }
            Toast.makeText(context, context.getString(messageRes), Toast.LENGTH_SHORT).show()
          } else {
            onSelect(decoder)
          }
        },
      )
    }
  }
  val title = stringResource(R.string.btn_label_decoder)
  if (useTrackSheet) {
    TrackSheet(
      title = title,
      onDismissRequest = onDismissRequest,
      modifier = Modifier,
      adjustmentsFirst = false,
      adjustments = outputRows,
      tracks = decoderRows,
    )
  } else {
    PlayerSheet(onDismissRequest, title = title) {
      BoxWithConstraints(Modifier.fillMaxWidth()) {
        val padding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
        val spacing = Arrangement.spacedBy(AppConnectedShapeTokens.spacing)
        if (showOutput && maxWidth >= 536.dp) {
          Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LazyColumn(Modifier.weight(1f), contentPadding = padding, verticalArrangement = spacing, content = outputRows)
            LazyColumn(Modifier.weight(1f), contentPadding = padding, verticalArrangement = spacing, content = decoderRows)
          }
        } else {
          LazyColumn(contentPadding = padding, verticalArrangement = spacing) {
            decoderRows()
            if (showOutput) outputRows()
          }
        }
      }
    }
  }
}
