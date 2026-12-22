/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License,
 * or (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.preferences

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The single layout contract for every settings page.
 *
 * Every settings screen — the root list, each category page and each page shown inside
 * the player settings panel — must use these values instead of inventing its own margins.
 * That keeps section headers, cards and rows aligned on one vertical grid:
 *
 * - [horizontalMargin] is the page edge every header and card sticks to, so the accent bar
 *   of a section header, the edge of its card and the title of the root list all line up.
 * - [cardVerticalPadding] is applied above and below each card/group, so two neighbouring
 *   cards are always [cardVerticalPadding] * 2 apart — the same gap as inside a group.
 * - [sectionHeaderTop] is the gap above a section following another section; the header
 *   itself sits [sectionHeaderBottom] above its first card.
 * - [rowHorizontalPadding] / [rowVerticalPadding] is the inset from a card edge to the
 *   text/control inside every row kind (switch, slider, list, navigation). Because pages
 *   add the [horizontalMargin] on top, row text always starts at the same x position.
 * - [iconCorner] is the one corner radius for every category icon tile.
 * - [panelHorizontalMargin] is the tighter page edge used inside the player panel, whose
 *   sheet already provides its own outer padding.
 */
internal object SettingsLayout {
  val horizontalMargin: Dp = 16.dp
  val panelHorizontalMargin: Dp = 12.dp
  val sectionHeaderTop: Dp = 24.dp
  val sectionHeaderBottom: Dp = 8.dp
  val cardVerticalPadding: Dp = 4.dp
  val rowHorizontalPadding: Dp = 16.dp
  val rowVerticalPadding: Dp = 12.dp
  val iconCorner: Dp = 16.dp
  val iconShape = RoundedCornerShape(iconCorner)
}
