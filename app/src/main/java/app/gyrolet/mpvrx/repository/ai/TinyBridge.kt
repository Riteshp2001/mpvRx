package app.gyrolet.mpvrx.repository.ai

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.File
import java.security.MessageDigest
import java.security.DigestInputStream
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.zip.GZIPInputStream
import kotlin.math.roundToLong

internal object TinyBridge {
  external fun open(path: String, vad: String, lang: String): Long
  external fun push(handle: Long, pcm: FloatArray, count: Int)
  external fun next(handle: Long): ByteArray?
  external fun finish(handle: Long)
  external fun close(handle: Long)
}

internal val tinyPacks = listOf(
  "en-es-it-pt", "hi-mr-ur", "ja", "ko", "zh", "ta-te-kn-ml", "gu-bn-pa-si-or-as",
  "fr-de", "ar", "en-ru-uk", "fa", "id-ms", "tr-az", "vi", "en-km", "am",
  "be", "bg-sr-hr-bs-sl-mk", "el", "he", "hu-fi-et", "ka-hy", "kk-ky", "ku",
  "lt-lv", "mn", "my", "nl-sv-no-da-is-af", "pl-cs-sk", "ro-sq", "tg", "th-lo",
  "tk", "tt-ba", "uz", "yue",
)

private val modelLock = Mutex()
private val hashes = mapOf(
  "am.tzf" to "51a75b6df8bdc1b1d220015c5a9849499dfe63b8e1c59b7e9d4fa5777f6bb827",
  "ar.tzf" to "5fe1ead077de58c3ad899b9ca8f25bf64797872ca8f8a380d41a8ed927e8cbb4",
  "be.tzf" to "550c75a2e67f7d9a8f9a294a30d174ea3d4e6823035ce7905581f034c406f744",
  "bg-sr-hr-bs-sl-mk.tzf" to "633afa5ce0d5f8395bf340c40d74135e8c688e9039d7a29b2f3793ceb1fe55a9",
  "bn.tzf" to "acf676cdf33b97072f83224a5af7af105f1a4d86d7e448b6a4afc5d387cba791",
  "el.tzf" to "d3f8672c1908d2bcc34c92ee33b32ea89deea0c0e94559b923d5b4a7f3cc2361",
  "en-es-it-pt.tzf" to "7f2dcfcf16abd076769291aff538afa48ae08697c1ec69b90c7b9896f28b2e20",
  "en-fa.tzf" to "026ec5da9f9eede7619f2c18e1fe2766a389dd6368f998572d2edc7cb9e36411",
  "en-km.tzf" to "3c967ecf85208ef859f8610084df306b844f01a82f072aeda1413f960774d590",
  "en-ru-uk.tzf" to "5215d4e6c90b9c119f1267862d83833ba5b6ea9c28c5df4ebefe4265e26f2f53",
  "fa.tzf" to "aaec798b1752cac92070a21f76ade1eb5773d118990345006f92891978a81514",
  "fr-de.tzf" to "bad824503ae2250abab9004e36e863746e540209e01200a2294314e185a6b226",
  "gu-bn-pa-si-or-as.tzf" to "5199fb8981ed019731d7baa1b078043607814b9c10ee76f0ef741a4583d9c83d",
  "he.tzf" to "dcda824d137c690816796803af6dfccaab82beb3a1d9387e446803b12aa2d365",
  "hi-mr-ur.tzf" to "5f537351717b1770462a9d5b5c073e02a8f861b7610afcf517f7b7127cff3840",
  "hu-fi-et.tzf" to "1a9748a89206e1dd0d34111d36e9c26e6ce81118da9258287601adcaaebca353",
  "id-ms.tzf" to "6182c427226c7ac59e92690fb86cde8414eba8ecb41af1d048bfb19d0e552756",
  "ja.tzf" to "a45ae9ceefd835f445129186d305162ee40a2c7603b2c8bd762e4a51cbb303d7",
  "ka-hy.tzf" to "28977ea8f4dae34968e1bc8f717dc8c34773fdbad97e5991c4fa369e22e5d73b",
  "kk-ky.tzf" to "8cebf29c2f128fbbeed46a93681f47303dc80d0418a723671ba56fe2c2da1f06",
  "ko.tzf" to "90628502ceb88b0d06f7d47a0d01f2a2c5be7ff5df940050c8a58837396a24f0",
  "ku.tzf" to "9036cad19914bbdef6e57e75632c397bfea8a38fa2c247ac07098deb73e4b04a",
  "lt-lv.tzf" to "908d833e27a77289c20ff114b9567e45836d33eb7b79af037df649906b7d6991",
  "mn.tzf" to "4ad0c074a4996f2e7de27a96504b5967fb53dc218b1c701c7c7b34d87f50f295",
  "my.tzf" to "d0deec7b8c745e5f66424c3b98e745d300b0c5f881372a040216dfcbdffda7ce",
  "nl-sv-no-da-is-af.tzf" to "f3953e13b986071c11fc333ae6d9ca973fc0a67e9364fb5203e4ac7082e8d234",
  "pl-cs-sk.tzf" to "571550b959e5214de3d8426db75cf108eda63bb532795200c32f0838fbb91849",
  "ro-sq.tzf" to "3ded1e7a2330cf38ebabbf1521d90f91ab6f3c32fbf01be009910fc190546d91",
  "silero_vad.onnx" to "4f4fd094f7d05a852d037c5c190c91fd2c0b87047f4f788da63ad7322e7fbc13",
  "ta-te-kn-ml.tzf" to "650a602c38c3472f0edc7aed79419fa059dc1b8887dc2e49e2333503add04853",
  "tg.tzf" to "33eaf337b15c98673606e8865be06aa5847c329aed16fd623ac80cdf46592785",
  "th-lo.tzf" to "eb8454822468b5d6b84846cd51ad92b1714278d435cefb818f8b43de68916e5c",
  "tk.tzf" to "17c8a03f92f6a80f3d20536fea81b685b8fe801f7b2226c767cf0f27fb27c967",
  "tr-az.tzf" to "84120b4649fa4d0d44888ef149d03cac9e4cdfd895d3dd17739f07cc63c85f67",
  "tt-ba.tzf" to "ef115fb5378a2dfed47504c39383fb64a57561fdc417044e1732a2959b7feb7c",
  "uz.tzf" to "525696fb30a35ca5adb5615faec55553f451b9c2aa5401b33fa15bec2ae833b6",
  "vi.tzf" to "3181dd5e2382c447fb09e204b90dd43f5cf93d44dab32ee20bb2b162cee139bb",
  "yue.tzf" to "8e7cce5aed5c546930259bb7f0eb5073b72194c2a403775b5b30e00c32fec29e",
  "zh.tzf" to "5c381dab6ed388ac485c957835e3fe0d67edaebf00c98163b0666dabab478eea",
)

internal class TinyTranscriber(private val dir: File, private val client: OkHttpClient) {
  private suspend fun fetch(name: String): File = modelLock.withLock {
    dir.mkdirs()
    val expected = hashes.getValue(name)
    val file = File(dir, "$expected-$name")
    if (file.isFile) return@withLock file
    val temp = File.createTempFile("pack", ".part", dir)
    try {
      val url = "https://raw.githubusercontent.com/dkaraush/tinyasr/c2e03f26442ab2e4b9e14c3919a85eede2f86d84/models/$name.gz"
      val digest = MessageDigest.getInstance("SHA-256")
      client.newCall(Request.Builder().url(url).build()).execute().use { response ->
        check(response.isSuccessful) { "Model download failed (HTTP ${response.code})" }
        GZIPInputStream(DigestInputStream(response.body.byteStream(), digest)).use { input ->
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
      }
      check(digest.digest().joinToString("") { "%02x".format(it) } == expected) { "Invalid TinyASR download" }
      check(temp.length() > 0 && temp.renameTo(file)) { "Cannot save TinyASR model" }
      file
    } finally {
      temp.delete()
    }
  }

  suspend fun run(
    lang: String,
    duration: Long,
    extract: suspend (Long, Long) -> File,
    allowEmpty: Boolean = false,
    microphone: (suspend () -> ByteArray)? = null,
    progress: (SubtitleGenerationProgress) -> Unit,
  ): List<SpeechSegment> {
    val pack = tinyPacks.first { lang in it.split('-') }
    progress(SubtitleGenerationProgress(0f, "Preparing TinyASR · $lang"))
    try {
      System.loadLibrary("mpvrx_asr")
    } catch (e: UnsatisfiedLinkError) {
      throw IllegalStateException("TinyASR requires a supported 64-bit build", e)
    }
    val model = fetch("$pack.tzf")
    val vad = fetch("silero_vad.onnx")
    val h = TinyBridge.open(model.path, vad.path, lang)
    check(h != 0L) { "Could not initialize TinyASR" }
    try {
      val cues = mutableListOf<SpeechSegment>()
      val line = StringBuilder()
      var start = 0L
      var end = 0L
      fun flush() {
        if (line.isNotBlank() && end > start) cues.add(SpeechSegment(start, end, line.toString()))
        line.clear()
      }
      suspend fun drain() {
        while (true) {
          currentCoroutineContext().ensureActive()
          val words = JSONArray((TinyBridge.next(h) ?: break).decodeToString())
          for (i in 0 until words.length()) {
            val word = words.getJSONObject(i)
            val text = word.getString("text").trim()
            if (text.isEmpty()) continue
            val t = (word.getDouble("start") * 1000).roundToLong().coerceIn(end, duration)
            if (t - end > 600 || t - start >= 5000 || line.length + text.length > 70) flush()
            if (line.isEmpty()) start = t
            else if (!word.optBoolean("join") && lang !in listOf("zh", "ja", "yue") && text.first() !in ".,!?;:") line.append(' ')
            line.append(text)
            end = (word.getDouble("end") * 1000).roundToLong().coerceAtLeast(t + 1).coerceAtMost(duration)
            if (text.last() in ".!?。！？।") flush()
          }
        }
      }
      val pcm = FloatArray(4096)
      var offset = 0L
      while (offset < duration) {
        currentCoroutineContext().ensureActive()
        val until = if (duration - offset <= 31000) duration else offset + 30000
        val wav = if (microphone == null) extract(offset, until) else null
        try {
          val bytes = wav?.readBytes() ?: requireNotNull(microphone).invoke()
          check(bytes.size >= 44)
          val samples = ((until - offset) * 16).toInt()
          var pos = 0
          while (pos < samples) {
            val count = minOf(samples - pos, pcm.size)
            for (i in 0 until count) {
              val j = 44 + (pos + i) * 2
              pcm[i] = if (j + 1 < bytes.size) {
                ((bytes[j].toInt() and 255) or (bytes[j + 1].toInt() shl 8)) / 32768f
              } else 0f
            }
            TinyBridge.push(h, pcm, count)
            drain()
            pos += count
          }
        } finally {
          wav?.delete()
        }
        offset = until
        progress(SubtitleGenerationProgress(0.98f * offset / duration, "Transcribing locally · $lang"))
      }
      TinyBridge.finish(h)
      drain()
      flush()
      check(allowEmpty || cues.isNotEmpty()) { "No speech recognized for $lang" }
      return cues
    } finally {
      TinyBridge.close(h)
    }
  }
}
