// SPDX-License-Identifier: AGPL-3.0-or-later

package app.gyrolet.mpvrx.ui.player.controls.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.player.controls.LocalPlayerButtonsClickEvent
import app.gyrolet.mpvrx.ui.player.controls.playerTitleHeight
import app.gyrolet.mpvrx.ui.player.controls.playerTitleMarquee

@Composable
internal fun PlayerTitlePill(
  title: String?,
  playlistInfo: String?,
  onOpenInfo: () -> Unit,
  onOpenPlaylist: (() -> Unit)?,
  modifier: Modifier = Modifier,
) {
  val titleStyle = MaterialTheme.typography.titleMedium
  val detailStyle = MaterialTheme.typography.labelSmall
  val height = playerTitleHeight(48.dp, titleStyle.lineHeight)
  val foreground = playerButtonContentColor()
  val clickEvent = LocalPlayerButtonsClickEvent.current
  PlayerControlSurface(CircleShape, modifier) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      IconButton(onClick = {
        clickEvent()
        onOpenInfo()
      }) {
        Icon(
          imageVector = Icons.RoundedFilled.Info,
          contentDescription = stringResource(R.string.ui_media_info),
          tint = foreground,
          modifier = Modifier.size(20.dp),
        )
      }
      if (!title.isNullOrBlank()) {
        Column(
          modifier =
            Modifier
              .weight(1f, fill = false)
              .heightIn(min = height)
              .then(
                if (onOpenPlaylist != null) {
                  Modifier.clip(CircleShape).clickable(role = Role.Button) {
                    clickEvent()
                    onOpenPlaylist()
                  }
                } else {
                  Modifier
                },
              ).padding(end = 14.dp, top = 4.dp, bottom = 4.dp),
          verticalArrangement = Arrangement.Center,
        ) {
          Text(
            text = title,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = titleStyle,
            fontWeight = FontWeight.SemiBold,
            color = foreground,
            modifier = Modifier.playerTitleMarquee(),
          )
          if (!playlistInfo.isNullOrBlank()) {
            Text(
              text = playlistInfo,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              style = detailStyle,
              color = foreground.copy(alpha = 0.78f),
            )
          }
        }
      }
    }
  }
}
