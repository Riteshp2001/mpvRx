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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.preferences.DecoderPreferences
import app.gyrolet.mpvrx.preferences.preference.collectAsState
import app.gyrolet.mpvrx.ui.preferences.components.SwitchPreference
import app.gyrolet.mpvrx.ui.utils.LocalBackStack
import app.gyrolet.mpvrx.ui.utils.popSafely
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject
import app.gyrolet.mpvrx.ui.preferences.components.AppListPreference as ListPreference

@Serializable
object DecoderPreferencesScreen : ScrollableSettingsScreen {
  @OptIn(ExperimentalMaterial3Api::class)
  @Composable
  override fun Content() {
    val preferences = koinInject<DecoderPreferences>()
    val backStack = LocalBackStack.current
    Scaffold(
      contentWindowInsets = settingsContentWindowInsets(),
      topBar = {
        SettingsTopAppBar(
          title = stringResource(R.string.pref_decoder),
          onBack = { backStack.popSafely() },
        )
      },
    ) { padding ->
      ProvideExpressivePreferenceLocals {
        val (settingsListState, settingsHighlight) =
          rememberSettingsSearchList(DecoderPreferencesScreen, MaterialTheme.colorScheme.primary)
        LazyColumn(
          state = settingsListState,
          contentPadding = settingsContentPadding(),
          modifier =
            Modifier
              .fillMaxSize()
              .padding(padding)
              .then(settingsHighlight),
        ) {
          item {
            PreferenceSectionHeader(
              position = PreferenceSectionPosition.Single,
              title = stringResource(R.string.pref_decoder),
              modifier = Modifier.settingsSearchTarget(R.string.pref_decoder),
            )
          }

          item {
            PreferenceCard {
              val tryHardwareDecoding by preferences.tryHWDecoding.collectAsState()
              val directVideo by preferences.mediaCodecEmbed.collectAsState()
              SwitchPreference(
                modifier = Modifier.settingsSearchTarget(R.string.pref_decoder_try_hw_dec_title),
                value = tryHardwareDecoding || directVideo,
                enabled = !directVideo,
                onValueChange = preferences.tryHWDecoding::set,
                title = { Text(stringResource(R.string.pref_decoder_try_hw_dec_title)) },
                summary = {
                  Text(
                    stringResource(
                      if (directVideo) {
                        R.string.pref_kodi_decoder_hw_direct_summary
                      } else {
                        R.string.pref_kodi_decoder_hw_summary
                      },
                    ),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              ExpressivePreferenceItem {
                ListPreference(
                  modifier = Modifier.settingsSearchTarget(R.string.pref_kodi_decoder_output_title),
                  value = directVideo,
                  onValueChange = preferences.mediaCodecEmbed::set,
                  values = listOf(false, true),
                  valueToText = { AnnotatedString(stringResource(videoOutputTitle(it))) },
                  title = { Text(stringResource(R.string.pref_kodi_decoder_output_title)) },
                  summary = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                      Text(
                        stringResource(videoOutputTitle(directVideo)),
                        color = MaterialTheme.colorScheme.outline,
                      )
                      Text(
                        stringResource(R.string.pref_kodi_decoder_output_summary),
                        color = MaterialTheme.colorScheme.outline,
                        style = MaterialTheme.typography.bodySmall,
                      )
                    }
                  },
                )
              }
            }
          }
        }
      }
    }
  }
}

private fun videoOutputTitle(directVideo: Boolean): Int =
  if (directVideo) R.string.pref_kodi_decoder_output_direct else R.string.pref_kodi_decoder_output_gl
