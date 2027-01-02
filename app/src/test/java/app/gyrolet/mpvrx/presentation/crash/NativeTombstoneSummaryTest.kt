// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.presentation.crash

import org.junit.Assert.*
import org.junit.Test

class NativeTombstoneSummaryTest {
  private fun varint(value: Int): ByteArray {
    var n = value
    val bytes = mutableListOf<Byte>()
    while (n >= 128) {
      bytes += ((n and 127) or 128).toByte()
      n = n ushr 7
    }
    bytes += n.toByte()
    return bytes.toByteArray()
  }

  private fun int(
    field: Int,
    value: Int,
  ) = varint(field * 8) + varint(value)

  private fun blob(
    field: Int,
    bytes: ByteArray,
  ) = varint(field * 8 + 2) + varint(bytes.size) + bytes

  private fun str(
    field: Int,
    value: String,
  ) = blob(field, value.toByteArray())

  private fun thread(
    tid: Int,
    name: String,
    function: String,
  ): ByteArray =
    blob(
      16,
      int(1, tid) +
        blob(
          2,
          int(1, tid) + str(2, name) +
            blob(4, int(1, 1234) + str(4, function) + str(6, "/lib/libplayer.so") + str(8, "abc")),
        ),
    )

  @Test
  fun selectsCrashingThreadRatherThanFirstThread() {
    val bytes =
      int(5, 100) + int(6, 200) +
        blob(10, int(1, 11) + str(2, "SIGSEGV") + int(3, 2) + str(4, "SEGV_ACCERR")) +
        thread(100, "main", "notTheCrash") + thread(200, "event_thread", "acquire_jni_env")
    val result = NativeTombstoneSummary.parse(bytes)!!
    assertTrue(result.contains("tid: 200, name: event_thread"))
    assertTrue(result.contains("SIGSEGV"))
    assertTrue(result.contains("acquire_jni_env"))
    assertTrue(result.contains("BuildId: abc"))
    assertFalse(result.contains("notTheCrash"))
  }

  @Test
  fun malformedOrMissingThreadFallsBack() {
    assertNull(NativeTombstoneSummary.parse(byteArrayOf(0xff.toByte())))
    assertNull(NativeTombstoneSummary.parse(int(6, 99) + thread(100, "main", "wrong")))
  }
}
