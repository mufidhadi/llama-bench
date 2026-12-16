package com.llamabench.kotlin

import android.net.Uri
import android.os.Bundle
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import java.io.File
import java.io.FileOutputStream
import java.net.URL
import kotlinx.coroutines.*

// NOTE: llama.kt wiring enabled after scripts/bootstrap-llama-kt.sh
// import com.tensai.llamakt.ChatMessage
// import com.tensai.llamakt.LlamaEngine
// import com.tensai.llamakt.SamplingParams
// import com.tensai.llamakt.chat
// import com.tensai.llamakt.decode

class MainActivity : ComponentActivity() {
  companion object {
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

  // private var engine: LlamaEngine? = null
  private var modelId: String = models[0].first
  private var thinkingEnabled: Boolean = true
  private var imageUri: Uri? = null

  private lateinit var status: TextView
  private lateinit var log: TextView

  private val pickImage =
    registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
      imageUri = uri
      status.text = if (uri == null) "no image" else "image: $uri"
    }

  private fun supportsThinking(id: String) = id.startsWith("qwen")

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    val root = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(24, 24, 24, 24)
    }
    val title = TextView(this).apply { text = "LlamaBench Kotlin (llama.kt)"; textSize = 18f }
    status = TextView(this).apply { text = "idle — wire llama.kt via scripts/bootstrap-llama-kt.sh" }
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
    val btnDownload = Button(this).apply { text = "Download" }
    val btnLoad = Button(this).apply { text = "Load" }
    val btnBench = Button(this).apply { text = "Benchmark" }
    val btnImage = Button(this).apply { text = "Pick image (vision)" }
    val input = EditText(this).apply { hint = "chat…" }
    val btnSend = Button(this).apply { text = "Send" }
    log = TextView(this).apply { text = "" }

    btnDownload.setOnClickListener { download(modelId) }
    btnLoad.setOnClickListener { status.text = "load: wire llama.kt first (see README)" }
    btnBench.setOnClickListener { runBenchStub() }
    btnImage.setOnClickListener { pickImage.launch("image/*") }
    btnSend.setOnClickListener { status.text = "chat: wire llama.kt first (see README)" }

    root.addView(title); root.addView(status); root.addView(modelSel)
    root.addView(thinkSwitch); root.addView(btnDownload); root.addView(btnLoad)
    root.addView(btnBench); root.addView(btnImage); root.addView(input)
    root.addView(btnSend); root.addView(log)
    setContentView(root)
  }

  private fun download(id: String) {
    val m = models.first { it.first == id }
    lifecycleScope.launch(Dispatchers.IO) {
      try {
        runOnUiThread { status.text = "downloading ${m.second}…" }
        File(SHARED_DIR).mkdirs()
        val out = File(SHARED_DIR, "$id.gguf")
        if (!out.exists()) {
          URL(m.third).openStream().use { ins ->
            FileOutputStream(out).use { ous -> ins.copyTo(ous) }
          }
        }
        runOnUiThread { status.text = "downloaded -> ${out.absolutePath}" }
      } catch (t: Throwable) {
        runOnUiThread { status.text = "download failed: ${t.message}" }
      }
    }
  }

  private fun runBenchStub() {
    // Real impl after llama.kt wired: load(path, nCtx=2048, nGpuLayers=0),
    // formatChat(messages, enableThinking), decode + System.nanoTime PP/TG,
    // write /sdcard/Download/llama-bench-models/bench-kotlin-<model>.json
    status.text = "benchmark: wire llama.kt first"
  }
}
