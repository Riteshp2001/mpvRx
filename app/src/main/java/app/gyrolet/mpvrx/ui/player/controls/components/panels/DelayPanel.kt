/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player.controls.components.panels

import android.os.SystemClock
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.preferences.AudioPreferences
import app.gyrolet.mpvrx.preferences.SubtitlesPreferences
import app.gyrolet.mpvrx.presentation.components.OutlinedNumericChooser
import app.gyrolet.mpvrx.presentation.components.TrackShape
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.player.PlaybackSession
import app.gyrolet.mpvrx.ui.player.controls.components.sheets.playerSheetBorder
import app.gyrolet.mpvrx.ui.player.controls.components.sheets.playerSheetSelectionColor
import app.gyrolet.mpvrx.ui.theme.AppConnectedControlShapeTokens
import app.gyrolet.mpvrx.ui.theme.ConnectedLayout
import app.gyrolet.mpvrx.ui.theme.connectedShape
import app.gyrolet.mpvrx.ui.theme.spacing
import app.gyrolet.mpvrx.ui.utils.currentMpvConfigOverrideOptions
import kotlinx.coroutines.delay
import org.koin.compose.koinInject
import kotlin.math.roundToInt

@Composable
fun DelayPanel(
  type: DelayType,
  onDismissRequest: () -> Unit,
  modifier: Modifier = Modifier,
) {
  PlaybackPanel(
    onDismissRequest = onDismissRequest,
    modifier = modifier,
    maxPanelWidth = 424.dp,
    header = {
      PlaybackPanelHeader(title = delayTitle(type), onDismissRequest = onDismissRequest)
    },
  ) {
    if (type == DelayType.Audio) AudioDelaySection() else SubtitleDelaySection()
  }
}

@Composable
private fun delayTitle(type: DelayType) =
  stringResource(
    if (type == DelayType.Audio) {
      R.string.player_sheets_audio_delay_card_title
    } else {
      R.string.player_sheets_sub_delay_card_title
    },
  )

@Composable
internal fun TrackSyncRow(type: DelayType) {
  val audio = type == DelayType.Audio
  val options = currentMpvConfigOverrideOptions()
  val property = if (audio) "audio-delay" else SUB_DELAY_PROPERTY
  val enabled = property !in options
  if (!enabled && (audio || "sub-speed" in options)) return
  val delay by PlaybackSession.propDouble[property].collectAsState()
  val milliseconds = ((delay ?: 0.0) * 1000).roundToInt()

  fun setOffset(ms: Int) {
    if (!enabled) return
    PlaybackSession.setPropertyDouble(property, ms / 1000.0)
    if (!audio && SECONDARY_SUB_DELAY_PROPERTY !in options) {
      PlaybackSession.setPropertyDouble(SECONDARY_SUB_DELAY_PROPERTY, ms / 1000.0)
    }
  }

  var expanded by rememberSaveable(type) { mutableStateOf(false) }
  Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      Text(delayTitle(type), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
      TextButton(onClick = { setOffset(0) }, enabled = enabled && milliseconds != 0) {
        Text(stringResource(R.string.generic_reset))
      }
      IconButton(onClick = { expanded = !expanded }) {
        Icon(
          if (expanded) Icons.RoundedFilled.ExpandLess else Icons.RoundedFilled.ExpandMore,
          contentDescription = stringResource(R.string.player_sheets_sub_delay_card_delay),
        )
      }
    }
    if (enabled && !expanded) {
      Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppConnectedControlShapeTokens.spacing),
      ) {
        DelayStepButton(onStep = {
          setOffset(milliseconds - 50)
        }, shape = connectedShape(0, 3, ConnectedLayout.Horizontal, tokens = AppConnectedControlShapeTokens)) {
          Icon(Icons.RoundedFilled.Remove, stringResource(R.string.generic_decrease))
        }
        Surface(
          Modifier.weight(1f),
          color = playerSheetSelectionColor(false),
          border = playerSheetBorder(false),
          shape = connectedShape(1, 3, ConnectedLayout.Horizontal, tokens = AppConnectedControlShapeTokens),
        ) {
          Text(
            (if (milliseconds > 0) "+" else "") + "%.3f".format(milliseconds / 1000.0) + stringResource(R.string.ui_s),
            Modifier.padding(vertical = 10.dp),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.titleMedium,
          )
        }
        DelayStepButton(onStep = {
          setOffset(milliseconds + 50)
        }, shape = connectedShape(2, 3, ConnectedLayout.Horizontal, tokens = AppConnectedControlShapeTokens)) {
          Icon(Icons.RoundedFilled.Add, stringResource(R.string.generic_increase))
        }
      }
    }
    if (expanded) {
      if (audio) AudioDelaySection() else SubtitleDelaySection()
    }
  }
}

@Composable
private fun DelayStepButton(
  onStep: () -> Unit,
  shape: Shape = TrackShape,
  content: @Composable () -> Unit,
) {
  val interactions = remember { MutableInteractionSource() }
  val pressed by interactions.collectIsPressedAsState()
  val step by rememberUpdatedState(onStep)
  // A tap can begin and end between frames. Let Material handle clicks and use
  // the pressed state only to repeat while the button is held.
  FilledTonalIconButton(onClick = onStep, shape = shape, interactionSource = interactions, content = content)
  LaunchedEffect(pressed) {
    if (!pressed) return@LaunchedEffect
    delay(350)
    var interval = 160L
    while (true) {
      step()
      delay(interval)
      interval = (interval - 15).coerceAtLeast(85L)
    }
  }
}

@Composable
private fun AudioDelaySection() {
  val preferences = koinInject<AudioPreferences>()
  val audioDelayEnabled = "audio-delay" !in currentMpvConfigOverrideOptions()
  val delay by PlaybackSession.propDouble["audio-delay"].collectAsState()
  val delayFloat by remember { derivedStateOf { (delay ?: 0.0).toFloat() } }

  DelayCardContent(
    delay = delayFloat,
    onDelayChange = { PlaybackSession.setPropertyDouble("audio-delay", it.toDouble()) },
    onApply = { preferences.defaultAudioDelay.set((delayFloat * 1000).roundToInt()) },
    onReset = { PlaybackSession.setPropertyDouble("audio-delay", 0.0) },
    delayType = DelayType.Audio,
    delayControlEnabled = audioDelayEnabled,
    actionsEnabled = audioDelayEnabled,
  )
}

@Composable
private fun SubtitleDelaySection() {
  val preferences = koinInject<SubtitlesPreferences>()
  val configOwnedOptions = currentMpvConfigOverrideOptions()
  val delayEnabled = SUB_DELAY_PROPERTY !in configOwnedOptions
  val secondaryDelayEnabled = SECONDARY_SUB_DELAY_PROPERTY !in configOwnedOptions
  val speedEnabled = "sub-speed" !in configOwnedOptions

  /**
   * mpv keeps `sub-delay` and `secondary-sub-delay` as two independent properties, but
   * setupSubtitlesOptions initialises both from the same default. Writing only `sub-delay`
   * left the secondary track stuck on the startup value, so a secondary subtitle could never
   * be synced at all. Keep the two in lockstep, each one only while mpvRx still owns it.
   */
  fun setSubtitleDelay(seconds: Float) {
    if (delayEnabled) PlaybackSession.setPropertyDouble(SUB_DELAY_PROPERTY, seconds.toDouble())
    if (secondaryDelayEnabled) PlaybackSession.setPropertyDouble(SECONDARY_SUB_DELAY_PROPERTY, seconds.toDouble())
  }

  val delay by PlaybackSession.propDouble[SUB_DELAY_PROPERTY].collectAsState()
  val delayFloat by remember { derivedStateOf { (delay ?: 0.0).toFloat() } }
  val speed by PlaybackSession.propDouble["sub-speed"].collectAsState()
  val speedFloat by remember { derivedStateOf { (speed ?: 1.0).toFloat() } }

  SubtitleDelayCardContent(
    delay = delayFloat,
    onDelayChange = ::setSubtitleDelay,
    speed = speedFloat,
    onSpeedChange = { PlaybackSession.setPropertyDouble("sub-speed", it.toDouble()) },
    onApply = {
      if (delayEnabled) preferences.defaultSubDelay.set((delayFloat * 1000).roundToInt())
      val currentSpeed = speed ?: 1.0
      if (speedEnabled && currentSpeed in 0.1..10.0) preferences.defaultSubSpeed.set(currentSpeed.toFloat())
    },
    onReset = {
      setSubtitleDelay(preferences.defaultSubDelay.get() / 1000f)
      if (speedEnabled) PlaybackSession.setPropertyDouble("sub-speed", preferences.defaultSubSpeed.get().toDouble())
    },
    delayEnabled = delayEnabled,
    speedEnabled = speedEnabled,
  )
}

private const val SUB_DELAY_PROPERTY = "sub-delay"
private const val SECONDARY_SUB_DELAY_PROPERTY = "secondary-sub-delay"

@Composable
private fun SubtitleDelayCardContent(
  delay: Float,
  onDelayChange: (Float) -> Unit,
  speed: Float,
  onSpeedChange: (Float) -> Unit,
  onApply: () -> Unit,
  onReset: () -> Unit,
  delayEnabled: Boolean,
  speedEnabled: Boolean,
) {
  DelayCardContent(
    delay = delay,
    onDelayChange = onDelayChange,
    onApply = onApply,
    onReset = onReset,
    delayType = DelayType.Subtitle,
    delayControlEnabled = delayEnabled,
    actionsEnabled = delayEnabled || speedEnabled,
    extraSettings = {
      OutlinedNumericChooser(
        label = { Text(stringResource(R.string.player_sheets_sub_delay_card_speed)) },
        value = speed,
        onChange = onSpeedChange,
        max = 10f,
        step = 0.01f,
        min = 0.1f,
        increaseIcon = Icons.RoundedFilled.Add,
        decreaseIcon = Icons.RoundedFilled.Remove,
        valueFormatter = { "%.2f".format(it) },
        enabled = speedEnabled,
      )
    },
  )
}

@Composable
fun DelayCardContent(
  delay: Float,
  onDelayChange: (Float) -> Unit,
  onApply: () -> Unit,
  onReset: () -> Unit,
  delayType: DelayType,
  delayControlEnabled: Boolean = true,
  actionsEnabled: Boolean = true,
  extraSettings: @Composable ColumnScope.() -> Unit = {},
) {
  Column(
    Modifier.padding(MaterialTheme.spacing.medium),
    verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.medium),
  ) {
    var isDirectionPositive by remember { mutableStateOf<Boolean?>(null) }
    var startedAt by remember { mutableStateOf(0L) }

    fun mark(positive: Boolean) {
      val direction = isDirectionPositive
      val now = SystemClock.elapsedRealtime()
      if (direction == null) {
        startedAt = now
        isDirectionPositive = positive
      } else {
        val seconds = (now - startedAt) / 1000f
        onDelayChange(delay + if (direction) seconds else -seconds)
        isDirectionPositive = null
      }
    }
    OutlinedNumericChooser(
      label = { Text(stringResource(R.string.player_sheets_sub_delay_card_delay)) },
      value = delay,
      onChange = onDelayChange,
      step = 0.05f,
      min = Float.NEGATIVE_INFINITY,
      max = Float.POSITIVE_INFINITY,
      suffix = {
        Text(
          androidx.compose.ui.res
            .stringResource(app.gyrolet.mpvrx.R.string.ui_s),
        )
      },
      increaseIcon = Icons.RoundedFilled.Add,
      decreaseIcon = Icons.RoundedFilled.Remove,
      valueFormatter = { "%.3f".format(it) },
      enabled = delayControlEnabled && isDirectionPositive == null,
    )
    Column(
      modifier = Modifier.animateContentSize(),
    ) { extraSettings() }
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Button(
        onClick = {
          mark(delayType == DelayType.Audio)
        },
        modifier = Modifier.weight(1f).heightIn(min = 64.dp),
        shape = TrackShape,
        enabled = delayControlEnabled && isDirectionPositive != (delayType == DelayType.Audio),
      ) {
        Text(
          stringResource(
            if (delayType == DelayType.Audio) {
              R.string.player_sheets_sub_delay_audio_sound_heard
            } else {
              R.string.player_sheets_sub_delay_subtitle_voice_heard
            },
          ),
        )
      }
      Button(
        onClick = {
          mark(delayType != DelayType.Audio)
        },
        modifier = Modifier.weight(1f).heightIn(min = 64.dp),
        shape = TrackShape,
        enabled = delayControlEnabled && isDirectionPositive != (delayType == DelayType.Subtitle),
      ) {
        Text(
          stringResource(
            if (delayType == DelayType.Audio) {
              R.string.player_sheets_sub_delay_sound_sound_spotted
            } else {
              R.string.player_sheets_sub_delay_subtitle_text_seen
            },
          ),
        )
      }
    }
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Button(
        onClick = onApply,
        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
        shape = TrackShape,
        enabled = actionsEnabled && isDirectionPositive == null,
      ) {
        Text(stringResource(R.string.player_sheets_delay_set_as_default))
      }
      FilledIconButton(
        onClick = onReset,
        modifier = Modifier.size(48.dp),
        shape = TrackShape,
        enabled = actionsEnabled && isDirectionPositive == null,
      ) {
        Icon(Icons.RoundedFilled.Refresh, contentDescription = stringResource(R.string.generic_reset))
      }
    }
  }
}

enum class DelayType {
  Audio,
  Subtitle,
}
