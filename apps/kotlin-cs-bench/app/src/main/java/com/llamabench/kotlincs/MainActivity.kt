package com.llamabench.kotlincs

import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import java.io.File
import java.io.FileOutputStream
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.codeshipping.llamakotlin.LlamaModel

// Kotlin benchmark on CodeShipping/llama-kotlin-android (Maven Central AAR, minSdk 24).
// No tokenize/timings API: TG from per-token Flow emissions + wall clock;
// promptTokens recorded from sibling runs (same ChatML-ish template) and PP marked estimated.

class MainActivity : ComponentActivity() {
  companion object {
    const val TAG = "LlamaBenchCs"
    const val SHARED_DIR = "/sdcard/Download/llama-bench-models"
    const val PROMPT = "Explain photosynthesis in one paragraph."
  }

  private data class BenchModel(val id: String, val label: String, val url: String, val estTokens: Int)

  private val models = listOf(
    BenchModel(
      "qwen3.5-0.8b-q4_0", "Qwen3.5 0.8B",
      "https://huggingface.co/ggml-org/Qwen3.5-0.8B-GGUF/resolve/main/Qwen3.5-0.8B-Q4_0.gguf",
      8,
    ),
    BenchModel(
      "lfm2.5-vl-450m-q4_0", "LFM2.5-VL 450M",
      "https://huggingface.co/LiquidAI/LFM2.5-VL-450M-GGUF/resolve/main/LFM2.5-VL-450M-Q4_0.gguf",
      7,
    ),
  )

  private var model: LlamaModel? = null
  private var modelId: String = models[0].first
  private var thinkingEnabled: Boolean = true
  private var imageUri: Uri? = null

  private lateinit var status: TextView
  private lateinit var log: TextView

  private val pickImage =
    registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
      imageUri = uri
      status.text = if (uri == null) "no image" else "image: $uri (noted; lib has no mmproj API)"
    }

  private fun supportsThinking(id: String) = id.startsWith("qwen")

  private suspend fun resolveModelFile(id: String): Pair<File, Boolean> = withContext(Dispatchers.IO) {
    val shared = File(SHARED_DIR, "$id.gguf")
    if (shared.canRead() && shared.length() > 0) return@withContext shared to true
    val dst = File(filesDir, "$id.gguf")
    if (!dst.exists() || dst.length() == 0L) {
      val url = models.first { it.id == id }.url
      URL(url).openStream().use { ins ->
        FileOutputStream(dst).use { ous -> ins.copyTo(ous) }
      }
    }
    dst to false
  }

  private fun templatedPrompt(id: String, text: String): String {
    val m = model
    val prefix = if (supportsThinking(id) && !thinkingEnabled) "[answer directly, no thinking] " else ""
    return try {
      val json = """[{"role":"system","content":"You are a helpful assistant."},{"role":"user","content":"$prefix$text"}]"""
      m?.applyChatTemplate(json, true) ?: (prefix + text)
    } catch (_: Exception) {
      prefix + text
    }
  }

  private suspend fun headlessBench(id: String): String {
    val (file, shared) = resolveModelFile(id)
    val estPromptTokens = models.first { it.id == id }.estTokens
    val eng = LlamaModel.load(file.absolutePath) {
      contextSize = 2048
      batchSize = 512
      maxTokens = 128
      temperature = 0f
    }
    try {
      val prompt = withContext(Dispatchers.Default) { templatedPrompt(id, PROMPT) }
      val t0 = System.nanoTime()
      var genTokens = 0
      var firstMs: Long? = null
      eng.generateStream(prompt).collect {
        if (firstMs == null) firstMs = (System.nanoTime() - t0) / 1_000_000
        genTokens++
      }
      val totalMs = (System.nanoTime() - t0) / 1_000_000
      val prefill = firstMs ?: totalMs
      val decode = (totalMs - prefill).coerceAtLeast(1)
      val pp = estPromptTokens * 1000.0 / prefill.coerceAtLeast(1)
      val tg = genTokens * 1000.0 / decode
      val json =
        """{"app":"kotlin-cs-bench","model":"$id","promptTokens":$estPromptTokens,"promptTokensEst":true,"genTokens":$genTokens,"prefillMs":$prefill,"decodeMs":$decode,"pp":$pp,"tg":$tg,"backend":"cpu","ctx":2048,"shared":$shared,"modelPath":"${file.absolutePath}"}"""
      Log.i(TAG, json)
      try {
        File(SHARED_DIR, "bench-kotlincs-$id.json").writeText(json)
      } catch (_: Exception) {}
      try {
        File(filesDir, "bench-kotlincs-$id.json").writeText(json)
      } catch (_: Exception) {}
      return json
    } finally {
      try {
        eng.close()
      } catch (_: Exception) {}
    }
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    buildUi()
    if (intent?.getBooleanExtra("autobench", false) == true) {
      intent.getStringExtra("model")?.let { id ->
        modelId = id
        runBench(id)
      }
    }
  }

  override fun onNewIntent(intent: android.content.Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    if (intent.getBooleanExtra("autobench", false)) {
      intent.getStringExtra("model")?.let { id ->
        modelId = id
        runBench(id)
      }
    }
  }

  private fun runBench(id: String) {
    status.text = "autobench loading $id…"
    lifecycleScope.launch(Dispatchers.IO) {
      try {
        headlessBench(id)
        runOnUiThread { status.text = "autobench done" }
      } catch (t: Throwable) {
        Log.e(TAG, "autobench failed", t)
        runOnUiThread { status.text = "autobench failed: ${t.message}" }
      }
    }
  }

  private fun buildUi() {
    val root = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(24, 24, 24, 24)
    }
    val title = TextView(this).apply { text = "LlamaBench KotlinCS (CodeShipping)"; textSize = 18f }
    status = TextView(this).apply { text = "idle" }
    val modelSel = Spinner(this).apply {
      adapter = ArrayAdapter(
        this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
        models.map { it.label },
      )
    }
    modelSel.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
      override fun onItemSelected(p: android.widget.AdapterView<*>?, v: android.view.View?, pos: Int, id: Long) {
        modelId = models[pos].id
      }
      override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
    }
    val thinkSwitch = Switch(this).apply {
      text = "thinking (Qwen only)"
      isChecked = true
      setOnCheckedChangeListener { _, v -> thinkingEnabled = v }
    }
    val btnBench = Button(this).apply { text = "Benchmark" }
    val btnImage = Button(this).apply { text = "Pick image (noted only)" }
    val input = EditText(this).apply { hint = "chat…" }
    val btnSend = Button(this).apply { text = "Send" }
    log = TextView(this).apply { text = "" }

    btnBench.setOnClickListener { runBench(modelId) }
    btnImage.setOnClickListener { pickImage.launch("image/*") }
    btnSend.setOnClickListener {
      val eng = model ?: run {
        status.text = "load a model first (bench auto-loads)"
        return@setOnClickListener
      }
      val text = input.text.toString().trim()
      if (text.isEmpty()) return@setOnClickListener
      input.setText("")
      log.text = "${log.text}\nUSER: $text"
      lifecycleScope.launch(Dispatchers.IO) {
        try {
          val sb = StringBuilder()
          eng.generateStream(templatedPrompt(modelId, text)).collect { sb.append(it) }
          runOnUiThread { log.text = "${log.text}\nAI: ${sb.toString().trim()}" }
        } catch (t: Throwable) {
          runOnUiThread { log.text = "${log.text}\nERR: ${t.message}" }
        }
      }
    }

    root.addView(title); root.addView(status); root.addView(modelSel)
    root.addView(thinkSwitch); root.addView(btnBench); root.addView(btnImage)
    root.addView(input); root.addView(btnSend); root.addView(log)
    setContentView(root)

    // eager load for chat
    lifecycleScope.launch(Dispatchers.IO) {
      try {
        val (file, _) = resolveModelFile(modelId)
        model = LlamaModel.load(file.absolutePath) {
          contextSize = 2048
          batchSize = 512
          maxTokens = 256
          temperature = 0.7f
        }
        runOnUiThread { status.text = "ready: $modelId" }
      } catch (t: Throwable) {
        runOnUiThread { status.text = "load failed: ${t.message}" }
      }
    }
  }

  override fun onDestroy() {
    try {
      model?.close()
    } catch (_: Exception) {}
    super.onDestroy()
  }

}
