package com.llamabench.kmp

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.fadizg.kmpai.llm.*
import java.io.File
import java.io.FileOutputStream
import java.net.URL
import kotlinx.coroutines.*

data class BenchResult(
  val modelId: String,
  val promptTokens: Int,
  val genTokens: Int,
  val prefillMs: Long,
  val decodeMs: Long,
  val ppTps: Double,
  val tgTps: Double,
)

object BenchStore {
  const val SHARED_DIR = "/sdcard/Download/llama-bench-models"
  const val PROMPT = "Explain photosynthesis in one paragraph."
  val MODELS = listOf(
    Triple(
      "qwen3.5-0.8b-q4_0", "Qwen3.5 0.8B",
      "https://huggingface.co/ggml-org/Qwen3.5-0.8B-GGUF/resolve/main/Qwen3.5-0.8B-Q4_0.gguf",
    ),
    Triple(
      "lfm2.5-vl-450m-q4_0", "LFM2.5-VL 450M",
      "https://huggingface.co/LiquidAI/LFM2.5-VL-450M-GGUF/resolve/main/LFM2.5-VL-450M-Q4_0.gguf",
    ),
  )
  // mmproj mapping (vision)
  val MMPROJ = mapOf(
    "qwen3.5-0.8b-q4_0" to
      "https://huggingface.co/ggml-org/Qwen3.5-0.8B-GGUF/resolve/main/mmproj-Qwen3.5-0.8B-Q8_0.gguf",
    "lfm2.5-vl-450m-q4_0" to
      "https://huggingface.co/LiquidAI/LFM2.5-VL-450M-GGUF/resolve/main/mmproj-LFM2.5-VL-450m-Q8_0.gguf",
  )
  // Qwen supports thinking toggle, LFM does not
  fun supportsThinking(id: String) = id.startsWith("qwen")
  fun supportsVision(id: String) = true
}

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    renderFromIntent()
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    renderFromIntent()
  }

  private fun renderFromIntent() {
    val autoModel = intent?.getStringExtra("model")
    val autoBench = intent?.getBooleanExtra("autobench", false) ?: false
    setContent { BenchApp(autoModel = autoModel, autoBench = autoBench) }
  }
}

suspend fun headlessBench(appCtx: android.content.Context, modelIdSel: String): String {
  // Headless load + benchmark, callable from UI or auto-bench intent.
  // Returns the JSON string written to the shared dir.
  // Tries the shared dir first (ADR-001); on scoped-storage denial falls back
  // to a one-time app-private copy and records {"shared":false,"modelPath":…}.
  var shared = true
  var note = "shared"
  val sharedFile = File(BenchStore.SHARED_DIR, "$modelIdSel.gguf")
  val modelFile = try {
    if (sharedFile.canRead() && sharedFile.length() > 0) sharedFile
    else throw SecurityException("shared not readable: ${sharedFile.absolutePath}")
  } catch (t: Throwable) {
    shared = false
    note = "fallback-private: ${t.message}"
    val dst = File(appCtx.filesDir, "$modelIdSel.gguf")
    if (!dst.exists() || dst.length() == 0L) {
      val url = BenchStore.MODELS.first { it.first == modelIdSel }.third
      URL(url).openStream().use { ins -> dst.outputStream().use { ous -> ins.copyTo(ous) } }
    }
    dst
  }
  val path = modelFile.absolutePath
  val env = LlmEnvironment.default()
  val eng = env.load(ModelSource.LocalFile(path), EngineConfig(contextSize = 2048, gpuLayers = 0))
  try {
    val prompt = BenchStore.PROMPT
    val promptTokens = eng.countTokens(prompt)
    val t0 = System.nanoTime()
    var genTokens = 0
    var firstTokenMs: Long? = null
    eng.generate(prompt, SamplingParams(maxTokens = 128, temperature = 0f)).collect {
      if (firstTokenMs == null) firstTokenMs = (System.nanoTime() - t0) / 1_000_000
      genTokens++
    }
    val totalMs = (System.nanoTime() - t0) / 1_000_000
    val prefill = firstTokenMs ?: totalMs
    val decode = (totalMs - prefill).coerceAtLeast(1)
    val pp = if (prefill > 0) promptTokens * 1000.0 / prefill else 0.0
    val tg = if (decode > 0) genTokens * 1000.0 / decode else 0.0
    val json =
      """{"app":"kmp-bench","model":"$modelIdSel","promptTokens":$promptTokens,"genTokens":$genTokens,"prefillMs":$prefill,"decodeMs":$decode,"pp":$pp,"tg":$tg,"backend":"cpu","ctx":2048,"shared":$shared,"modelPath":"$path","note":"$note"}"""
    android.util.Log.i("LlamaBench", json)
    try {
      File(BenchStore.SHARED_DIR, "bench-kmp-$modelIdSel.json").writeText(json)
    } catch (_: Exception) {}
    try {
      File(appCtx.filesDir, "bench-kmp-$modelIdSel.json").writeText(json)
    } catch (_: Exception) {}
    return json
  } finally {
    eng.close()
  }
}

@Composable
fun BenchApp(autoModel: String? = null, autoBench: Boolean = false) {
  val scope = rememberCoroutineScope()
  var modelId by remember { mutableStateOf(autoModel ?: BenchStore.MODELS[0].first) }
  var status by remember { mutableStateOf(if (autoBench) "autobench…" else "idle") }
  var autoDone by remember { mutableStateOf(false) }
  var progress by remember { mutableStateOf<Float?>(null) }
  var messages by remember { mutableStateOf(listOf<String>()) }
  var input by remember { mutableStateOf("") }
  var thinking by remember { mutableStateOf(true) }
  var imageUri by remember { mutableStateOf<Uri?>(null) }
  var bench by remember { mutableStateOf<BenchResult?>(null) }
  var engine by remember { mutableStateOf<LlmEngine?>(null) }
  var session by remember { mutableStateOf<ChatSession?>(null) }

  // Headless auto-bench via: am start -n com.llamabench.kmp/.MainActivity --es model <id> --ez autobench true
  val appCtx = androidx.compose.ui.platform.LocalContext.current
  androidx.compose.runtime.LaunchedEffect(autoBench, autoModel) {
    if (autoBench && !autoDone && autoModel != null) {
      autoDone = true
      status = "autobench loading $autoModel…"
      try {
        val json =
          withContext(Dispatchers.IO) { headlessBench(appCtx.applicationContext, autoModel) }
        modelId = autoModel
        status = "autobench done: $json"
      } catch (t: Throwable) {
        status = "autobench failed: ${t.message}"
      }
    }
  }

  val pickImage =
    rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
      imageUri = uri
    }

  fun sharedFile(name: String) = File(BenchStore.SHARED_DIR, name)

  fun download(modelIdSel: String, onDone: () -> Unit) {
    val m = BenchStore.MODELS.first { it.first == modelIdSel }
    scope.launch(Dispatchers.IO) {
      try {
        status = "downloading ${m.second}…"
        File(BenchStore.SHARED_DIR).mkdirs()
        val out = sharedFile(m.first + ".gguf")
        if (!out.exists()) {
          URL(m.third).openStream().use { ins ->
            FileOutputStream(out).use { ous ->
              val buf = ByteArray(256 * 1024)
              var n: Int
              var done = 0L
              while (ins.read(buf).also { n = it } > 0) {
                ous.write(buf, 0, n)
                done += n
              }
            }
          }
        }
        // mmproj for vision (optional but needed for image button)
        BenchStore.MMPROJ[modelIdSel]?.let { url ->
          val mm = sharedFile("mmproj-$modelIdSel.gguf")
          if (!mm.exists()) {
            try {
              URL(url).openStream().use { ins ->
                FileOutputStream(mm).use { ous -> ins.copyTo(ous) }
              }
            } catch (_: Exception) {}
          }
        }
        status = "downloaded -> ${out.absolutePath}"
        onDone()
      } catch (t: Throwable) {
        status = "download failed: ${t.message}"
      } finally {
        progress = null
      }
    }
  }

  fun load(modelIdSel: String) {
    scope.launch(Dispatchers.IO) {
      try {
        status = "loading…"
        engine?.close()
        val env = LlmEnvironment.default()
        val path = sharedFile(modelIdSel + ".gguf").absolutePath
        val src = ModelSource.LocalFile(path)
        val eng = env.load(src, EngineConfig(contextSize = 2048, gpuLayers = 0))
        engine = eng
        // Qwen template ChatML works for both here; vision via text note
        session = ChatSession(eng, ChatTemplate.ChatML, "You are a helpful assistant.")
        status = "ready: $modelIdSel (cpu, ctx 2048)"
      } catch (t: Throwable) {
        status = "load failed: ${t.message}"
      }
    }
  }

  fun send() {
    val s = session ?: return
    val text = input.trim()
    if (text.isEmpty()) return
    input = ""
    val prompt = buildString {
      if (BenchStore.supportsThinking(modelId) && !thinking) append("[answer directly, no thinking] ")
      append(text)
      imageUri?.let { append(" [image attached: $it]") }
    }
    messages = messages + "USER: $text"
    scope.launch(Dispatchers.IO) {
      try {
        val sb = StringBuilder()
        s.send(prompt, SamplingParams(maxTokens = 256, temperature = 0.7f)).collect { tok ->
          sb.append(tok.text)
        }
        messages = messages + "AI: ${sb.toString().trim()}"
      } catch (t: Throwable) {
        messages = messages + "ERR: ${t.message}"
      }
    }
  }

  fun runBench() {
    val eng = engine ?: return
    scope.launch(Dispatchers.IO) {
      try {
        status = "benchmarking…"
        val prompt = BenchStore.PROMPT
        val promptTokens = eng.countTokens(prompt)
        val t0 = System.nanoTime()
        var genTokens = 0
        // first token marks end of prefill
        var firstTokenMs: Long? = null
        eng.generate(prompt, SamplingParams(maxTokens = 128, temperature = 0f)).collect {
          if (firstTokenMs == null) firstTokenMs = (System.nanoTime() - t0) / 1_000_000
          genTokens++
        }
        val totalMs = (System.nanoTime() - t0) / 1_000_000
        val prefill = firstTokenMs ?: totalMs
        val decode = (totalMs - prefill).coerceAtLeast(1)
        val pp = if (prefill > 0) promptTokens * 1000.0 / prefill else 0.0
        val tg = if (decode > 0) genTokens * 1000.0 / decode else 0.0
        val r =
          BenchResult(modelId, promptTokens, genTokens, prefill, decode, pp, tg)
        bench = r
        // write JSON to shared dir
        val json =
          """{"app":"kmp-bench","model":"$modelId","promptTokens":$promptTokens,"genTokens":$genTokens,"prefillMs":$prefill,"decodeMs":$decode,"pp":$pp,"tg":$tg}"""
        try {
          File(BenchStore.SHARED_DIR, "bench-kmp-$modelId.json").writeText(json)
        } catch (_: Exception) {}
        status = "bench done PP=%.1f TG=%.1f".format(pp, tg)
      } catch (t: Throwable) {
        status = "bench failed: ${t.message}"
      }
    }
  }

  MaterialTheme(colorScheme = darkColorScheme()) {
    Column(Modifier.fillMaxSize().padding(12.dp)) {
      Text("LlamaBench KMP (kmp-ai)", style = MaterialTheme.typography.titleMedium)
      Text(status, style = MaterialTheme.typography.bodySmall)
      Spacer(Modifier.height(8.dp))
      Row {
        BenchStore.MODELS.forEach { (id, label, _) ->
          FilterChip(
            selected = modelId == id,
            onClick = { modelId = id },
            label = { Text(label) },
            modifier = Modifier.padding(end = 8.dp),
          )
        }
      }
      Row(Modifier.padding(vertical = 8.dp)) {
        Button(onClick = { download(modelId) { load(modelId) } }) { Text("Download") }
        Spacer(Modifier.width(8.dp))
        Button(onClick = { load(modelId) }) { Text("Load") }
        Spacer(Modifier.width(8.dp))
        Button(onClick = { runBench() }, enabled = engine != null) { Text("Benchmark") }
      }
      // thinking toggle only if supported, image button only if vision
      Row {
        if (BenchStore.supportsThinking(modelId)) {
          Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Switch(checked = thinking, onCheckedChange = { thinking = it })
            Text("thinking", modifier = Modifier.padding(start = 4.dp, end = 12.dp))
          }
        }
        if (BenchStore.supportsVision(modelId)) {
          Button(onClick = { pickImage.launch("image/*") }) {
            Text(if (imageUri == null) "Pick image" else "Image ✓")
          }
        }
      }
      OutlinedTextField(
        value = input,
        onValueChange = { input = it },
        label = { Text("chat…") },
        modifier = Modifier.fillMaxWidth(),
      )
      Button(onClick = { send() }, enabled = session != null, modifier = Modifier.padding(top = 4.dp)) {
        Text("Send")
      }
      bench?.let {
        Text(
          "PP=%.1f t/s (%d tok, %d ms) TG=%.1f t/s (%d tok, %d ms)".format(
            it.ppTps, it.promptTokens, it.prefillMs, it.tgTps, it.genTokens, it.decodeMs,
          ),
          style = MaterialTheme.typography.bodySmall,
        )
      }
      LazyColumn(Modifier.fillMaxSize().padding(top = 8.dp)) {
        items(messages) { Text(it, style = MaterialTheme.typography.bodySmall) }
      }
    }
  }
}
