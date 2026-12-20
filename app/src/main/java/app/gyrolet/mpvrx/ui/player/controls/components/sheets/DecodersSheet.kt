/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player.controls.components.sheets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.BuildConfig
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.presentation.components.PlayerSheet
import app.gyrolet.mpvrx.ui.player.Decoder
import app.gyrolet.mpvrx.ui.player.MediaCodecEmbed
import app.gyrolet.mpvrx.ui.player.PlaybackSession
import app.gyrolet.mpvrx.ui.player.RendererBackendPolicy
import app.gyrolet.mpvrx.ui.theme.AppConnectedShapeTokens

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
  // MediaCodec embed shows only MediaCodec's own buffers.
  val mediaCodecEmbed = MediaCodecEmbed.isActive()
  val context = LocalContext.current

  PlayerSheet(onDismissRequest, title = stringResource(R.string.btn_label_decoder)) {
    val decoders = Decoder.entries.minusElement(Decoder.Auto)
    LazyColumn(
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(AppConnectedShapeTokens.spacing),
    ) {
      itemsIndexed(decoders, key = { _, decoder -> decoder.name }) { index, decoder ->
        AudioTrackRow(
          title = stringResource(R.string.player_sheets_decoder_formatted, decoder.title, decoder.value),
          isSelected = selectedDecoder == decoder,
          // HW+ stays tappable when unavailable so the tap can explain why (below)
          // instead of the row silently doing nothing.
          enabled = if (mediaCodecEmbed) decoder == Decoder.HWPlus else true,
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
          groupIndex = index,
          groupSize = decoders.size,
        )
      }
    }
  }
}
