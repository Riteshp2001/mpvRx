/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package app.gyrolet.mpvrx.ui.player.floating

import kotlin.math.roundToInt

internal enum class PopupCorner(
  val left: Boolean,
  val top: Boolean,
) {
  TOP_LEFT(true, true),
  TOP_RIGHT(false, true),
  BOTTOM_RIGHT(false, false),
  BOTTOM_LEFT(true, false),
  ;

  companion object {
    fun at(
      x: Float,
      y: Float,
      width: Int,
      height: Int,
      touchSize: Int,
    ): PopupCorner? {
      if (x < 0 || y < 0 || x >= width || y >= height) return null
      val edgeX = minOf(touchSize.toFloat(), width / 2f)
      val edgeY = minOf(touchSize.toFloat(), height / 2f)
      val left = x < edgeX
      val top = y < edgeY
      if ((!left && x < width - edgeX) || (!top && y < height - edgeY)) return null
      return if (top) {
        if (left) TOP_LEFT else TOP_RIGHT
      } else {
        if (left) BOTTOM_LEFT else BOTTOM_RIGHT
      }
    }
  }
}

internal data class PopupWindowBounds(
  val x: Int,
  val y: Int,
  val width: Int,
  val height: Int,
) {
  private val right: Int get() = x + width
  private val bottom: Int get() = y + height

  fun resizeFrom(
    corner: PopupCorner,
    dx: Float,
    dy: Float,
    aspect: Float,
    screen: PopupWindowBounds,
    minimumWidth: Int,
    minimumHeight: Int,
  ): PopupWindowBounds {
    val anchorX = if (corner.left) right else x
    val anchorY = if (corner.top) bottom else y
    val roomX = if (corner.left) anchorX - screen.x else screen.right - anchorX
    val roomY = if (corner.top) anchorY - screen.y else screen.bottom - anchorY
    // Project the drag onto the corner's resize diagonal, keeping the opposite corner fixed.
    val outwardX = if (corner.left) -dx else dx
    val outwardY = if (corner.top) -dy else dy
    val change = (outwardX * aspect + outwardY) * aspect / (aspect * aspect + 1f)
    val newWidth = fittedPopupWidth((width + change).roundToInt(), aspect, roomX, roomY, minimumWidth, minimumHeight)
    val newHeight = (newWidth / aspect).roundToInt().coerceIn(1, roomY)
    return PopupWindowBounds(
      x = if (corner.left) anchorX - newWidth else anchorX,
      y = if (corner.top) anchorY - newHeight else anchorY,
      width = newWidth,
      height = newHeight,
    )
  }
}

internal fun fittedPopupWidth(
  requested: Int,
  aspect: Float,
  availableWidth: Int,
  availableHeight: Int,
  minimumWidth: Int,
  minimumHeight: Int,
): Int {
  val maxWidth = minOf(availableWidth, (availableHeight * aspect).toInt()).coerceAtLeast(1)
  val minWidth = maxOf(minimumWidth, (minimumHeight * aspect).roundToInt()).coerceAtMost(maxWidth)
  return requested.coerceIn(minWidth, maxWidth)
}
