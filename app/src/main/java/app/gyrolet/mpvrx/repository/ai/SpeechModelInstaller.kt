// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.repository.ai

import app.gyrolet.mpvrx.R
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.net.URL

private val packLock = kotlinx.coroutines.sync.Mutex()

internal suspend fun installSpeechModel(
  app: android.content.Context,
  language: String,
  detector: Boolean,
  allowed: () -> Boolean,
  onProgress: (Float) -> Unit,
  onStatus: (String) -> Unit,
  paragraph: Boolean = false,
) {
  packLock.lock()
  try {
    val model = asrModel(app, language)
    val vad = File(model.parentFile, "silero_vad.onnx")
    val catalog =
      org.json.JSONObject(
        app.assets
          .open("tinyasr-models.json")
          .bufferedReader()
          .use { it.readText() },
      )
    model.parentFile?.mkdirs()
    val targets =
      if (paragraph) {
        listOf(
          File(model.parentFile, "tinypar.tpar"),
        )
      } else {
        listOf(vad, if (detector) File(model.parentFile, "tinylid.bin") else model)
      }
    val expected = targets.filterNot { it.isFile }.sumOf { catalog.getJSONObject(it.name).getLong("size") }
    var received = 0L
    val hadVad = vad.isFile
    for (target in targets) {
      if (target.isFile) continue
      val temp = File.createTempFile("tiny", ".part", target.parentFile)
      try {
        val url = "https://raw.githubusercontent.com/dkaraush/tinyasr/c2e03f26442ab2e4b9e14c3919a85eede2f86d84/models/${target.name}"

        fun fetch(address: String) =
          URL(address)
            .openConnection()
            .apply {
              check(allowed()) { "Waiting for a permitted network" }
              connectTimeout = 15000
              readTimeout = 30000
              setRequestProperty("Accept-Encoding", "identity")
            }.getInputStream()
        val entry = catalog.getJSONObject(target.name)
        val size = entry.getLong("size")
        // Verify the pinned Git blob (including the Git object header) before native parsing.
        val digest = java.security.MessageDigest.getInstance("SHA-1")
        digest.update("blob $size\u0000".toByteArray())
        val compressed = File.createTempFile("tiny", ".gz", target.parentFile)
        try {
          val stream = fetch("$url.gz")
          stream.buffered().use { input ->
            compressed.outputStream().use { output ->
              val buffer = ByteArray(65536)
              var bytes = 0L
              while (true) {
                currentCoroutineContext().ensureActive()
                val n = input.read(buffer)
                if (n < 0) break
                check(allowed()) { "Download stopped after network changed" }
                bytes += n
                check(bytes <= size)
                digest.update(buffer, 0, n)
                output.write(buffer, 0, n)
                onProgress((received + bytes).toFloat() / expected)
              }
              check(
                bytes == size && digest.digest().joinToString("") { "%02x".format(it) } == entry.getString("blob"),
              ) {
                app.getString(R.string.tiny_incomplete_or_invalid_model_download)
              }
            }
          }
          received += size
          java.util.zip.GZIPInputStream(compressed.inputStream().buffered()).use { input ->
            temp.outputStream().use { output ->
              val buffer = ByteArray(65536)
              while (true) {
                currentCoroutineContext().ensureActive()
                val n = input.read(buffer)
                if (n < 0) break
                output.write(buffer, 0, n)
              }
            }
          }
        } finally {
          compressed.delete()
        }
        currentCoroutineContext().ensureActive()
        check(temp.renameTo(target)) { app.getString(R.string.tiny_could_not_install_model) }
      } finally {
        temp.delete()
      }
    }
    if (paragraph) {
      onStatus(app.getString(R.string.speech_tinypar_installed))
      return
    }
    if (detector) {
      onStatus(app.getString(R.string.tiny_detector_ready))
      return
    }
    onStatus(app.getString(R.string.tiny_checking_language_pack))
    try {
      Tiny.LiveSession(app, language).use { }
    } catch (error: IllegalStateException) {
      model.delete()
      if (!hadVad) vad.delete()
      throw error
    }
    onStatus(app.getString(R.string.tiny_ready_for_offline_use))
  } finally {
    packLock.unlock()
  }
}
