// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.presentation.crash

/**
 * Extract only the crashing thread and signal from Android debuggerd's Tombstone protobuf.
 * Field numbers follow AOSP system/core/debuggerd/proto/tombstone.proto. Unknown fields are
 * skipped; malformed or unsupported tombstones fall back to the original printable-text report.
 */
internal object NativeTombstoneSummary {
  fun parse(bytes: ByteArray): String? {
    return runCatching {
      val fields = Reader(bytes).fields()
      val tid = fields.firstOrNull { it.number == 6 }?.value ?: return null
      val pid = fields.firstOrNull { it.number == 5 }?.value
      val signal = fields.firstOrNull { it.number == 10 }?.children().orEmpty()
      val abort = fields.firstOrNull { it.number == 14 }?.text()
      val thread =
        fields
          .asSequence()
          .filter { it.number == 16 }
          .map { it.children() }
          .firstOrNull { entry -> entry.firstOrNull { it.number == 1 }?.value == tid }
          ?.firstOrNull { it.number == 2 }
          ?.children() ?: return null
      val frames = thread.filter { it.number == 4 }.take(64)
      if (frames.isEmpty()) return null
      buildString {
        appendLine("Native crash (crashing thread from Android tombstone)")
        appendLine(
          "pid: ${pid ?: "unknown"}, tid: $tid, name: ${thread.firstOrNull { it.number == 2 }?.text().orEmpty()}",
        )
        val number = signal.firstOrNull { it.number == 1 }?.value
        val name = signal.firstOrNull { it.number == 2 }?.text().orEmpty()
        val code = signal.firstOrNull { it.number == 3 }?.value?.toInt()
        val codeName = signal.firstOrNull { it.number == 4 }?.text().orEmpty()
        if (number != null) appendLine("signal $number ($name), code ${code ?: "unknown"} ($codeName)")
        if (signal.firstOrNull { it.number == 8 }?.value == 1L) {
          signal.firstOrNull { it.number == 9 }?.value?.let { appendLine("fault addr: 0x${it.toULong().toString(16)}") }
        }
        if (!abort.isNullOrBlank()) appendLine("Abort message: $abort")
        appendLine("backtrace:")
        frames.forEachIndexed { index, field ->
          val frame = field.children()
          val pc = frame.firstOrNull { it.number == 1 }?.value ?: 0L
          val function = frame.firstOrNull { it.number == 4 }?.text().orEmpty()
          val offset = frame.firstOrNull { it.number == 5 }?.value ?: 0L
          val file = frame.firstOrNull { it.number == 6 }?.text().orEmpty()
          val buildId = frame.firstOrNull { it.number == 8 }?.text().orEmpty()
          append("  #${index.toString().padStart(2, '0')} pc ${pc.toULong().toString(16).padStart(8, '0')} $file")
          if (function.isNotBlank()) append(" ($function+$offset)")
          if (buildId.isNotBlank()) append(" (BuildId: $buildId)")
          appendLine()
        }
      }
    }.getOrNull()
  }

  private data class Field(
    val number: Int,
    val value: Long? = null,
    val bytes: ByteArray? = null,
  ) {
    fun children(): List<Field> = bytes?.let { Reader(it).fields() }.orEmpty()

    fun text(): String? = bytes?.toString(Charsets.UTF_8)
  }

  private class Reader(
    private val bytes: ByteArray,
  ) {
    private var position = 0

    fun fields(): List<Field> =
      buildList {
        while (position < bytes.size) {
          val tag = varint()
          val number = (tag ushr 3).toInt()
          require(number in 1..0x1fffffff)
          when ((tag and 7).toInt()) {
            0 -> add(Field(number, value = varint()))
            1 -> skip(8)
            2 -> {
              val size = varint()
              require(size >= 0 && size <= bytes.size - position)
              val end = position + size.toInt()
              add(Field(number, bytes = bytes.copyOfRange(position, end)))
              position = end
            }
            5 -> skip(4)
            else -> error("Unsupported protobuf wire type")
          }
        }
      }

    private fun skip(count: Int) {
      require(count <= bytes.size - position)
      position += count
    }

    private fun varint(): Long {
      var value = 0L
      for (shift in 0..63 step 7) {
        require(position < bytes.size)
        val byte = bytes[position++].toInt() and 0xff
        require(shift != 63 || byte <= 1)
        value = value or ((byte and 0x7f).toLong() shl shift)
        if ((byte and 0x80) == 0) return value
      }
      error("Malformed protobuf varint")
    }
  }
}
