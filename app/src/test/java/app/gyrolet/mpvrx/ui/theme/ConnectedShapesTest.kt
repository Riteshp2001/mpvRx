// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.ui.theme

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class ConnectedShapesTest {
  private val tokens = ConnectedShapeTokens(outerCorner = 28.dp, innerCorner = 6.dp)

  private fun radii(ts: Int, te: Int, be: Int, bs: Int) =
    ConnectedCornerRadii(ts.dp, te.dp, be.dp, bs.dp)

  @Test
  fun singleItemKeepsAllOuterCorners() {
    for (layout in ConnectedLayout.entries) {
      assertEquals(radii(28, 28, 28, 28), connectedCornerRadii(0, 1, layout, 3, tokens))
    }
  }

  @Test
  fun verticalAndHorizontalGroupsOnlyRoundExposedCorners() {
    val vertical = listOf(radii(28, 28, 6, 6), radii(6, 6, 6, 6), radii(6, 6, 28, 28))
    val horizontal = listOf(radii(28, 6, 6, 28), radii(6, 6, 6, 6), radii(6, 28, 28, 6))
    for (index in 0..2) {
      assertEquals(vertical[index], connectedCornerRadii(index, 3, ConnectedLayout.Vertical, tokens = tokens))
      assertEquals(horizontal[index], connectedCornerRadii(index, 3, ConnectedLayout.Horizontal, tokens = tokens))
    }
  }

  @Test
  fun partialGridDoesNotInventMissingNeighbors() {
    val expected = listOf(
      radii(28, 6, 6, 6),
      radii(6, 6, 6, 6),
      radii(6, 28, 28, 6),
      radii(6, 6, 6, 28),
      radii(6, 6, 28, 6),
    )
    for (index in expected.indices) {
      assertEquals(expected[index], connectedCornerRadii(index, 5, ConnectedLayout.Grid, 3, tokens))
    }
  }
}
