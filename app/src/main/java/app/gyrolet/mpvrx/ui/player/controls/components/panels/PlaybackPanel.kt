/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

@file:Suppress("ktlint:standard:no-wildcard-imports")

package app.gyrolet.mpvrx.ui.player.controls.components.panels

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.presentation.components.PlaybackOverlay
import app.gyrolet.mpvrx.presentation.components.PlaybackPanelStyle
import app.gyrolet.mpvrx.presentation.components.PlayerSheetAction
import app.gyrolet.mpvrx.ui.icons.Icons

@Composable
internal fun PlaybackPanel(
  onDismissRequest: () -> Unit,
  modifier: Modifier = Modifier,
  header: @Composable () -> Unit,
  scrollContent: Boolean = true,
  maxPanelWidth: Dp = 640.dp,
  stableHeight: Boolean = false,
  content: @Composable () -> Unit,
) {
  PlaybackOverlay(onDismissRequest, modifier, maxPanelWidth, stableHeight = stableHeight) {
    header()
    if (scrollContent) {
      Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())) {
        content()
      }
    } else {
      Box(Modifier.fillMaxWidth().weight(1f)) { content() }
    }
  }
}

@Composable
internal fun PlaybackPanelHeader(
  title: String,
  onDismissRequest: () -> Unit,
  modifier: Modifier = Modifier,
  subtitle: String? = null,
  actions: (@Composable RowScope.() -> Unit)? = null,
  showClose: Boolean = true,
  leadingContent: (@Composable () -> Unit)? = null,
) {
  BoxWithConstraints(modifier.fillMaxWidth().padding(horizontal = PlaybackPanelStyle.headerInset)) {
    val actionWidth = (maxWidth * 0.40f).coerceAtMost(192.dp)
    Row(
      Modifier.fillMaxWidth().heightIn(min = PlaybackPanelStyle.headerMinHeight),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(PlaybackPanelStyle.headerSpacing),
    ) {
      leadingContent?.invoke()
      Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
        Text(
          title,
          Modifier.semantics { heading() },
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.SemiBold,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        if (!subtitle.isNullOrBlank()) {
          Text(
            subtitle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
      if (actions != null) {
        Row(
          Modifier.widthIn(max = actionWidth).horizontalScroll(rememberScrollState()),
          verticalAlignment = Alignment.CenterVertically,
          content = actions,
        )
      }
      if (showClose) PlayerSheetAction(Icons.RoundedFilled.Close, stringResource(R.string.ui_close), onDismissRequest)
    }
  }
  HorizontalDivider(Modifier.padding(horizontal = PlaybackPanelStyle.headerInset), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
}
