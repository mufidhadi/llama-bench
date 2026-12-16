package com.llamabench.kotlin

import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.tensai.llamakt.ChatMessage
import com.tensai.llamakt.LlamaEngine
import com.tensai.llamakt.SamplingParams
import com.tensai.llamakt.chat
import java.io.File
import java.io.FileOutputStream
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Kotlin benchmark app on top of tensai-app/llama.kt (plain Kotlin/JNI API).
// Vision note: llama.kt vendors mtmd but does not yet wire it through the
// Kotlin API, so chat/bench here is text-only; the image button is present
// and records the picked image URI for the future multimodal wiring.

class MainActivity : ComponentActivity() {
  companion object {
    const val TAG = "LlamaBenchKt"
    const val SHARED_DIR = "/sdcard/Download/llama-bench-models"
    const val PROMPT = "Explain photosynthesis in one paragraph."
  }

  private val models = listOf(
    Triple(
      "qwen3.5-0.8b-q4_0", "Qwen3.5 0.8B",
      "https://huggingface.co/ggml-org/Qwen3.5-0.8B-GGUF/resolve/main/Qwen3.5-0.8B-Q4_0.gguf",
    ),
    Triple(
      "lfm2.5-vl-450m-q4_0", "LFM2.5-VL 450M",
      "https://huggingface.co/LiquidAI/LFM2.5-VL-450M-GGUF/resolve/main/LFM2.5-VL-450M-Q4_0.gguf",
    ),
  )

  private var engine: LlamaEngine? = null
  private var modelId: String = models[0].first
  private var thinkingEnabled: Boolean = true
  private var imageUri: Uri? = null

  private lateinit var status: TextView
  private lateinit var log: TextView

  private val pickImage =
    registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
      imageUri = uri
      status.text = if (uri == null) "no image" else "image: $uri (noted; mtmd not wired yet)"
    }

  private fun supportsThinking(id: String) = id.startsWith("qwen")

  private fun sharedFile(id: String) = File(SHARED_DIR, "$id.gguf")

  /** Resolve a readable model path: shared dir first (ADR-001), else app-private. */
  private suspend fun resolveModelFile(id: String): File = withContext(Dispatchers.IO) {
    val shared = sharedFile(id)
    if (shared.canRead() && shared.length() > 0) return@withContext shared
    val dst = File(filesDir, "$id.gguf")
    if (!dst.exists() || dst.length() == 0L) {
      val url = models.first { it.first == id }.third
      URL(url).openStream().use { ins ->
        FileOutputStream(dst).use { ous -> ins.copyTo(ous) }
      }
    }
    dst
  }

  private suspend fun headlessBench(id: String): String {
    val file = resolveModelFile(id)
    val shared = file.absolutePath.startsWith(SHARED_DIR)
    val eng = LlamaEngine()
    try {
      eng.load(file.absolutePath, nGpuLayers = 0, nCtx = 2048)
      val msgs = listOf(
        ChatMessage("system", "You are a helpful assistant."),
        ChatMessage("user", PROMPT),
      )
      var genTokens = 0
      eng.chat(msgs, SamplingParams(nPredict = 128, temperature = 0f), enableThinking = supportsThinking(id) && thinkingEnabled)
        .collect { genTokens++ }
      val perf = eng.lastPerf()
      val pp = perf?.promptTokPerSec ?: 0.0
      val tg = perf?.evalTokPerSec ?: 0.0
      val json =
        """{"app":"kotlin-bench","model":"$id","promptTokens":${perf?.promptTokens ?: 0},"genTokens":$genTokens,"prefillMs":${perf?.promptMs ?: 0},"decodeMs":${perf?.evalMs ?: 0},"pp":$pp,"tg":$tg,"backend":"cpu","ctx":2048,"shared":$shared,"modelPath":"${file.absolutePath}"}"""
      Log.i(TAG, json)
      try {
        File(SHARED_DIR, "bench-kotlin-$id.json").writeText(json)
      } catch (_: Exception) {}
      try {
        File(filesDir, "bench-kotlin-$id.json").writeText(json)
      } catch (_: Exception) {}
      return json
    } finally {
      try {
        eng.free()
      } catch (_: Exception) {}
    }
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    buildUi()
    if (intent?.getBooleanExtra("autobench", false) == true) {
      intent.getStringExtra("model")?.let { id ->
        modelId = id
        status.text = "autobench loading $id…"
        lifecycleScope.launch(Dispatchers.IO) {
          try {
            val json = headlessBench(id)
            runOnUiThread { status.text = "autobench done" }
          } catch (t: Throwable) {
            Log.e(TAG, "autobench failed", t)
            runOnUiThread { status.text = "autobench failed: ${t.message}" }
          }
        }
      }
    }
  }

  override fun onNewIntent(intent: android.content.Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    if (intent.getBooleanExtra("autobench", false)) {
      intent.getStringExtra("model")?.let { id ->
        modelId = id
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
    }
  }

  private fun buildUi() {
    val root = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(24, 24, 24, 24)
    }
    val title = TextView(this).apply { text = "LlamaBench Kotlin (llama.kt)"; textSize = 18f }
    status = TextView(this).apply { text = "idle" }
    val modelSel = Spinner(this).apply {
      adapter = ArrayAdapter(
        this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
        models.map { it.second },
      )
    }
    modelSel.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
      override fun onItemSelected(p: android.widget.AdapterView<*>?, v: android.view.View?, pos: Int, id: Long) {
        modelId = models[pos].first
      }
      override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
    }
    val thinkSwitch = Switch(this).apply {
      text = "thinking (Qwen only)"
      isChecked = true
      setOnCheckedChangeListener { _, v -> thinkingEnabled = v }
    }
    val btnLoad = Button(this).apply { text = "Load" }
    val btnBench = Button(this).apply { text = "Benchmark" }
    val btnImage = Button(this).apply { text = "Pick image (vision noted)" }
    val input = EditText(this).apply { hint = "chat…" }
    val btnSend = Button(this).apply { text = "Send" }
    log = TextView(this).apply { text = "" }

    btnLoad.setOnClickListener {
      lifecycleScope.launch(Dispatchers.IO) {
        try {
          runOnUiThread { status.text = "loading…" }
          val file = resolveModelFile(modelId)
          val eng = LlamaEngine()
          eng.load(file.absolutePath, nGpuLayers = 0, nCtx = 2048)
          engine = eng
          runOnUiThread { status.text = "ready: $modelId" }
        } catch (t: Throwable) {
          runOnUiThread { status.text = "load failed: ${t.message}" }
        }
      }
    }
    btnBench.setOnClickListener {
      lifecycleScope.launch(Dispatchers.IO) {
        try {
          runOnUiThread { status.text = "benchmarking…" }
          headlessBench(modelId)
          runOnUiThread { status.text = "bench done (see logcat LlamaBenchKt)" }
        } catch (t: Throwable) {
          runOnUiThread { status.text = "bench failed: ${t.message}" }
        }
      }
    }
    btnImage.setOnClickListener { pickImage.launch("image/*") }
    btnSend.setOnClickListener {
      val eng = engine ?: return@setOnClickListener
      val text = input.text.toString().trim()
      if (text.isEmpty()) return@setOnClickListener
      input.setText("")
      log.text = "${log.text}\nUSER: $text"
      lifecycleScope.launch(Dispatchers.IO) {
        try {
          val sb = StringBuilder()
          val msgs = listOf(
            ChatMessage("system", "You are a helpful assistant."),
            ChatMessage("user", text),
          )
          eng.chat(msgs, SamplingParams(nPredict = 256, temperature = 0.7f), enableThinking = supportsThinking(modelId) && thinkingEnabled)
            .collect { sb.append(it) }
          runOnUiThread { log.text = "${log.text}\nAI: ${sb.toString().trim()}" }
        } catch (t: Throwable) {
          runOnUiThread { log.text = "${log.text}\nERR: ${t.message}" }
        }
      }
    }

    root.addView(title); root.addView(status); root.addView(modelSel)
    root.addView(thinkSwitch); root.addView(btnLoad); root.addView(btnBench)
    root.addView(btnImage); root.addView(input); root.addView(btnSend); root.addView(log)
    setContentView(root)
  }

  override fun onDestroy() {
    try {
      engine?.free()
    } catch (_: Exception) {}
    super.onDestroy()
  }
}
