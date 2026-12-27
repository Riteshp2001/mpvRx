package app.gyrolet.mpvrx.ui.background

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackdropMotionTest {
  @Test
  fun gustsStayBoundedAndJoinWithoutJumps() {
    for (seed in 0..80) {
      for (index in 0..60) {
        val t = index.toFloat()
        val start = 2f * hash01(index, seed) - 1f
        val end = 2f * hash01(index + 1, seed) - 1f
        assertEquals(start, driftAt(t - 0.001f, seed), 0.00001f)
        assertEquals(start, driftAt(t + 0.001f, seed), 0.00001f)
        for (step in 0..16) {
          val value = driftAt(t + step / 16f, seed)
          assertTrue(value in minOf(start, end) - 0.00001f..maxOf(start, end) + 0.00001f)
        }
      }
    }
  }
}
