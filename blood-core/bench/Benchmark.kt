// SPDX-License-Identifier: AGPL-3.0-or-later
package mpvrx.bloodbench

import kotlin.random.Random

object Native {
  init {
    System.loadLibrary("mpvrx_blood_bench")
  }

  external fun clip(times: LongArray, duration: Long): Boolean
  external fun scanRows(argb: IntArray, rows: IntArray): Boolean
}

fun kotlinClip(times: LongArray, duration: Long): Boolean {
  if (duration < 0 || times.size % 2 != 0) return false
  for (i in times.indices step 2) {
    val start = times[i].coerceIn(0L, duration)
    times[i] = start
    times[i + 1] = times[i + 1].coerceIn(start, duration)
  }
  return true
}

fun main() {
  val random = Random(0x4D5056)
  val edge = longArrayOf(Long.MIN_VALUE, Long.MAX_VALUE, 1000, -1, 0, 0, -1, 7)
  val odd = longArrayOf(1, 2, 3)
  val cases = listOf(edge, odd, longArrayOf(), longArrayOf(1, 2)) +
    List(500) { LongArray(random.nextInt(0, 128) * 2) { random.nextLong(-10000, 20000) } }

  for (duration in listOf(-1L, 0L, 1000L, Long.MAX_VALUE)) {
    for (input in cases) {
      val kotlin = input.copyOf()
      val blood = input.copyOf()
      check(kotlinClip(kotlin, duration) == Native.clip(blood, duration))
      check(kotlin.contentEquals(blood)) { "Blood timing mismatch at duration=$duration" }
    }
  }
  println("Parity passed: ${cases.size * 4} cases")
  println("pairs,kotlin_median_ns,blood_jni_median_ns")
  for (size in listOf(8, 128, 2048, 32768)) {
    val input = LongArray(size * 2) { random.nextLong(-1000, 10000) }
    val expected = input.copyOf().also { check(kotlinClip(it, 5000)) }
    val kotlin = LongArray(input.size)
    val blood = LongArray(input.size)
    fun kotlinRun() {
      input.copyInto(kotlin)
      check(kotlinClip(kotlin, 5000))
      check(kotlin.contentEquals(expected))
    }
    fun bloodRun() {
      input.copyInto(blood)
      check(Native.clip(blood, 5000))
      check(blood.contentEquals(expected))
    }
    repeat(1000) { kotlinRun(); bloodRun() }
    val k = LongArray(101)
    val b = LongArray(101)
    fun measure(run: () -> Unit): Long {
      val start = System.nanoTime()
      repeat(20) { run() }
      return (System.nanoTime() - start) / 20
    }
    for (i in k.indices) {
      if (i % 2 == 0) {
        k[i] = measure(::kotlinRun)
        b[i] = measure(::bloodRun)
      } else {
        b[i] = measure(::bloodRun)
        k[i] = measure(::kotlinRun)
      }
    }
    println("$size,${k.sorted()[50]},${b.sorted()[50]}")
  }
  benchmarkRows(random)
}

private fun kotlinScanRows(argb: IntArray, rows: IntArray): Boolean {
  if (argb.size != 20480 || rows.size != 1024) return false
  for (row in 0 until 256) {
    var lit = 0
    var left = 0
    var right = 0
    var bright = 0
    for (x in 0 until 80) {
      val c = argb[row * 80 + x]
      val y = 54 * (c shr 16 and 255) + 183 * (c shr 8 and 255) + 19 * (c and 255)
      if (y >= 11 * 256) {
        lit++
        if (x < 20) left++
        if (x >= 60) right++
      }
      if (y >= 28 * 256) bright++
    }
    rows[row * 4] = lit
    rows[row * 4 + 1] = left
    rows[row * 4 + 2] = right
    rows[row * 4 + 3] = bright
  }
  return true
}

private fun benchmarkRows(random: Random) {
  val cases = listOf(IntArray(20480), IntArray(20480) { -1 },
    IntArray(20480) { if (it / 80 in 24..231) 0xff1c1c1c.toInt() else 0xff0a0a0a.toInt() }) +
    List(100) { IntArray(20480) { random.nextInt() } }
  val kotlin = IntArray(1024)
  val blood = IntArray(1024)
  for (pixels in cases) {
    check(kotlinScanRows(pixels, kotlin))
    check(Native.scanRows(pixels, blood))
    check(kotlin.contentEquals(blood))
  }
  check(!Native.scanRows(IntArray(1), blood))
  check(!Native.scanRows(cases[0], IntArray(1)))
  println("Letterbox row parity passed: ${cases.size} bitmaps")
  val pixels = cases.last()
  fun kotlinRun() = check(kotlinScanRows(pixels, kotlin))
  fun bloodRun() = check(Native.scanRows(pixels, blood))
  repeat(1000) { kotlinRun(); bloodRun() }
  fun measure(run: () -> Unit): Long {
    val start = System.nanoTime()
    repeat(20) { run() }
    return (System.nanoTime() - start) / 20
  }
  val k = LongArray(101)
  val b = LongArray(101)
  for (i in k.indices) {
    if (i % 2 == 0) {
      k[i] = measure(::kotlinRun); b[i] = measure(::bloodRun)
    } else {
      b[i] = measure(::bloodRun); k[i] = measure(::kotlinRun)
    }
    check(kotlin.contentEquals(blood))
  }
  println("letterbox_rows,kotlin_median_ns,blood_jni_median_ns")
  println("256,${k.sorted()[50]},${b.sorted()[50]}")
}
