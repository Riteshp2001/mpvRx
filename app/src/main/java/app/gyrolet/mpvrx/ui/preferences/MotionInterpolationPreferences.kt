/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.preferences

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.roundToInt
import app.gyrolet.mpvrx.BuildConfig
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.domain.motion.MotionAvailability
import app.gyrolet.mpvrx.domain.motion.MotionBackend
import app.gyrolet.mpvrx.domain.motion.MotionEnginePreference
import app.gyrolet.mpvrx.domain.motion.MotionInterpolation
import app.gyrolet.mpvrx.domain.motion.MotionTargetMode
import app.gyrolet.mpvrx.domain.motion.MotionUpstreamAlgo
import app.gyrolet.mpvrx.preferences.DecoderPreferences
import app.gyrolet.mpvrx.preferences.preference.collectAsState
import app.gyrolet.mpvrx.ui.preferences.components.AppSliderPreference as SliderPreference
import app.gyrolet.mpvrx.ui.preferences.components.SwitchPreference
import app.gyrolet.mpvrx.ui.preferences.components.AppListPreference as ListPreference

/** Auto first, then the fixed rates; null stands for Auto. */
private val TARGET_CHOICES: List<Int?> = listOf(null) + MotionInterpolation.FIXED_TARGET_FPS

/**
 * GPU motion interpolation settings. An open player applies every change immediately;
 * switching on waits until the renderer this build's motion backend needs is selected.
 */
@Composable
internal fun MotionInterpolationPreferences(
  preferences: DecoderPreferences,
  rendererConfigOwned: Boolean,
) {
  val context = LocalContext.current
  val enabled by preferences.motionInterpolationEnabled.collectAsState()
  val gpuNext by preferences.gpuNext.collectAsState()
  val useVulkan by preferences.useVulkan.collectAsState()
  val mode by preferences.motionInterpolationMode.collectAsState()
  val targetFps by preferences.motionInterpolationTargetFps.collectAsState()
  val engine by preferences.motionEngine.collectAsState()
  val upstreamAlgo by preferences.motionUpstreamAlgo.collectAsState()
  val upstreamStrength by preferences.motionUpstreamStrength.collectAsState()
  val config = MotionInterpolation.config(enabled, mode, targetFps)
  val selectedTarget = config.targetFps.takeIf { config.mode == MotionTargetMode.FIXED }

  val barrier = remember(gpuNext, useVulkan) { MotionInterpolation.barrier(context, preferences) }
  // Keep the stored switch in step with the barrier, e.g. after Vulkan is switched off.
  LaunchedEffect(barrier, enabled) {
    if (enabled && barrier.blocksEnabling) preferences.motionInterpolationEnabled.set(false)
  }
  val platformSupported =
    barrier != MotionAvailability.UNSUPPORTED_BUILD && barrier != MotionAvailability.UNSUPPORTED_DEVICE

  PreferenceCard {
    SwitchPreference(
      modifier = Modifier.settingsSearchTarget(R.string.motion_title),
      value = enabled && !barrier.blocksEnabling,
      onValueChange = { preferences.motionInterpolationEnabled.set(it) },
      // Off is always reachable; on waits for the requirements below.
      enabled = enabled || !barrier.blocksEnabling,
      title = { Text(stringResource(R.string.motion_title)) },
      summary = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(stringResource(R.string.motion_summary), color = MaterialTheme.colorScheme.outline)
          barrier.messageRes?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
          if (barrier == MotionAvailability.NEEDS_RENDERER && !rendererConfigOwned) {
            FilledTonalButton(
              onClick = {
                preferences.gpuNext.set(true)
                if (BuildConfig.MPV_SUPPORTS_VULKAN) preferences.useVulkan.set(true)
              },
              modifier = Modifier.align(Alignment.End),
            ) {
              Text(
                stringResource(
                  if (BuildConfig.MPV_SUPPORTS_VULKAN) {
                    R.string.motion_use_gpu_next_vulkan
                  } else {
                    R.string.motion_use_gpu_next
                  }
                )
              )
            }
          }
        }
      },
    )

    if (platformSupported) {
      if (MotionInterpolation.supportsBothEngines) {
        PreferenceDivider()

        ExpressivePreferenceItem {
          ListPreference(
            modifier = Modifier.settingsSearchTarget(R.string.motion_engine_title),
            value = engine,
            onValueChange = { preferences.motionEngine.set(it) },
            values = MotionEnginePreference.entries,
            valueToText = { AnnotatedString(stringResource(it.titleRes)) },
            title = { Text(stringResource(R.string.motion_engine_title)) },
          )
        }
      }

      if (MotionInterpolation.activeBackend(preferences) == MotionBackend.UPSTREAM_LIBPLACEBO) {
        PreferenceDivider()

        ExpressivePreferenceItem {
          ListPreference(
            modifier = Modifier.settingsSearchTarget(R.string.motion_upstream_algo_title),
            value = upstreamAlgo,
            onValueChange = { preferences.motionUpstreamAlgo.set(it) },
            values = MotionUpstreamAlgo.entries,
            valueToText = { AnnotatedString(stringResource(it.titleRes)) },
            title = { Text(stringResource(R.string.motion_upstream_algo_title)) },
          )
        }

        PreferenceDivider()

        ExpressivePreferenceItem {
          SliderPreference(
            modifier = Modifier.settingsSearchTarget(R.string.motion_upstream_strength_title),
            value = upstreamStrength,
            onValueChange = { preferences.motionUpstreamStrength.set(snapStrength(it)) },
            sliderValue = upstreamStrength,
            onSliderValueChange = { preferences.motionUpstreamStrength.set(snapStrength(it)) },
            valueRange = -1f..1f,
            valueSteps = 19,
            title = { Text(stringResource(R.string.motion_upstream_strength_title)) },
            valueText = { Text(String.format(Locale.US, "%.1f", upstreamStrength)) },
          )
        }
      }

      PreferenceDivider()

      ExpressivePreferenceItem {
        ListPreference(
          modifier = Modifier.settingsSearchTarget(R.string.motion_target_title),
          value = selectedTarget,
          onValueChange = { fps ->
            // The rate first, so switching to a fixed target never applies the previous one.
            fps?.let { preferences.motionInterpolationTargetFps.set(it) }
            preferences.motionInterpolationMode.set(if (fps == null) MotionTargetMode.AUTO else MotionTargetMode.FIXED)
          },
          values = TARGET_CHOICES,
          valueToText = { AnnotatedString(targetLabel(it)) },
          title = { Text(stringResource(R.string.motion_target_title)) },
          summary = {
            Text(
              "${targetLabel(selectedTarget)} · ${stringResource(config.mode.summaryRes)}",
              color = MaterialTheme.colorScheme.outline,
            )
          },
        )
      }
    }
  }
}

@Composable
private fun targetLabel(fps: Int?): String =
  if (fps == null) stringResource(R.string.motion_target_auto) else stringResource(R.string.motion_fps_value, fps)

private fun snapStrength(value: Float): Float = ((value * 10).roundToInt() / 10f).coerceIn(-1f, 1f)
