/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License,
 * or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package app.gyrolet.mpvrx.ui.browser.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import my.nanihadesuka.compose.InternalLazyColumnScrollbar
import my.nanihadesuka.compose.InternalLazyVerticalGridScrollbar
import my.nanihadesuka.compose.ScrollbarSettings

/** First-letter glyph for the fast-scroll bubble (digits collapse to "#"). */
internal fun fastScrollGlyph(value: String?): String? {
  val leadingChar =
    value
      .orEmpty()
      .trim()
      .firstOrNull { it.isLetterOrDigit() }
      ?: return null

  return if (leadingChar.isDigit()) {
    "#"
  } else {
    leadingChar.uppercaseChar().toString()
  }
}

/**
 * App scrollbar overlay for lazy lists/grids, backed by LazyColumnScrollbar: draggable thumb
 * with hide-after-scroll animation, plus the drag label bubble (first-letter glyph etc.)
 * shown next to the thumb while it is selected.
 *
 * Callers keep the previous API: pass exactly one of [listState]/[gridState], position with
 * the passed [modifier] (typically `Modifier.align(Alignment.CenterEnd).padding(...)` inside
 * the list's Box), and optionally a [dragLabelProvider] mapping item index to bubble text.
 */
@Composable
fun ExpressiveScrollBar(
  modifier: Modifier = Modifier,
  listState: LazyListState? = null,
  gridState: LazyGridState? = null,
  dragLabelProvider: ((Int) -> String?)? = null,
  dragLabelSize: Dp = 40.dp,
) {
  val primary = MaterialTheme.colorScheme.primary
  val settings =
    remember(primary) {
      ScrollbarSettings.Default.copy(
        // Hit area = 2*scrollbarPadding + thumbThickness (24dp here) while the thumb itself
        // stays hugging the screen edge (small padding inset); call-site modifier padding
        // (top/bottom/end) applies on top of this.
        scrollbarPadding = 4.dp,
        thumbThickness = 14.dp,
        thumbUnselectedColor = primary.copy(alpha = 0.45f),
        thumbSelectedColor = primary,
        hideDelayMillis = 700,
      )
    }
  val hostModifier = modifier.fillMaxHeight()

  val indicatorContent: (@Composable (Int, Boolean) -> Unit)? =
    dragLabelProvider?.let { provider ->
      { index: Int, isThumbSelected: Boolean ->
        // Letters only while manually dragging the thumb, never during ordinary scrolling.
        val label = if (isThumbSelected) provider(index) else null
        if (!label.isNullOrBlank()) {
          val scale by
            animateFloatAsState(
              targetValue = if (isThumbSelected) 1f else 0.82f,
              animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
              label = "scrollbar_drag_label_scale",
            )
          Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            tonalElevation = 6.dp,
            shadowElevation = 2.dp,
            modifier =
              Modifier.padding(end = 10.dp).size(dragLabelSize).graphicsLayer {
                scaleX = scale
                scaleY = scale
              },
          ) {
            Box(contentAlignment = Alignment.Center) {
              Text(
                text = label,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
              )
            }
          }
        }
      }
    }

  when {
    listState != null ->
      InternalLazyColumnScrollbar(
        state = listState,
        modifier = hostModifier,
        settings = settings,
        indicatorContent = indicatorContent,
      )
    gridState != null ->
      InternalLazyVerticalGridScrollbar(
        state = gridState,
        modifier = hostModifier,
        settings = settings,
        indicatorContent = indicatorContent,
      )
  }
}
