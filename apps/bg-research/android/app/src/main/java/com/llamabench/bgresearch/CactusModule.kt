package com.llamabench.bgresearch

import android.graphics.BitmapFactory
import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReactContextBaseJavaModule
import com.facebook.react.bridge.ReactMethod
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * React Native bridge to the Cactus 4.x runtime (libcactus.a 4.2.2, arm64-v8a).
 * Runs in-process; no network, no telemetry.
 */
class CactusModule(rc: ReactApplicationContext) : ReactContextBaseJavaModule(rc) {
    private val exec = Executors.newSingleThreadExecutor()

    override fun getName(): String = "CactusNativeBridge"

    private fun run(promise: Promise, block: () -> Any?) {
        exec.execute {
            try {
                val v = block()
                if (v == null) promise.resolve(null) else promise.resolve(v)
            } catch (t: Throwable) {
                promise.reject("CACTUS_ERROR", t.message ?: t.toString())
            }
        }
    }

    @ReactMethod
    fun loadModel(path: String, promise: Promise) = run(promise) {
        val clean = path.removePrefix("file://")
        val bytes = File(clean).readBytes()
        val rc = CactusNative.nativeLoad(bytes)
        if (rc < 0) throw RuntimeException(CactusNative.nativeLastError())
        rc
    }

    @ReactMethod
    fun models(promise: Promise) = run(promise) { CactusNative.nativeModels() }

    @ReactMethod
    fun init(systemPrompt: String, toolsJson: String, toolIndexPath: String, promise: Promise) = run(promise) {
        val rc = CactusNative.nativeInit(systemPrompt, toolsJson, toolIndexPath)
        if (rc < 0) throw RuntimeException(CactusNative.nativeLastError())
        rc
    }

    @ReactMethod
    fun complete(input: String, maxNewTokens: Int, promise: Promise) = run(promise) {
        CactusNative.nativeComplete(input, maxNewTokens)
    }

    /**
     * Decode an image file to RGB888 (scaled to maxSide px on the longest side),
     * then run cactus_describe.
     */
    @ReactMethod
    fun describe(imagePath: String, maxSide: Int, optionsJson: String, language: String, promise: Promise) = run(promise) {
        val clean = imagePath.removePrefix("file://")
        var bmp = BitmapFactory.decodeFile(clean) ?: throw RuntimeException("cannot decode image: $clean")
        val w = bmp.width
        val h = bmp.height
        if (maxSide > 0 && max(w, h) > maxSide) {
            val scale = maxSide.toFloat() / max(w, h)
            bmp = android.graphics.Bitmap.createScaledBitmap(
                bmp, (w * scale).roundToInt().coerceAtLeast(1), (h * scale).roundToInt().coerceAtLeast(1), true
            )
        }
        val bw = bmp.width
        val bh = bmp.height
        val pixels = IntArray(bw * bh)
        bmp.getPixels(pixels, 0, bw, 0, 0, bw, bh)
        val rgb = ByteArray(bw * bh * 3)
        var j = 0
        for (p in pixels) {
            rgb[j++] = ((p shr 16) and 0xFF).toByte()
            rgb[j++] = ((p shr 8) and 0xFF).toByte()
            rgb[j++] = (p and 0xFF).toByte()
        }
        val out = CactusNative.nativeDescribe(rgb, bw, bh, optionsJson, language)
        // Surface engine error text as resolved string prefixed with ERR: (caller checks)
        if (!out.startsWith("{")) {
            val err = CactusNative.nativeLastError()
            if (err.isNotEmpty()) return@run "{\"error\":\"${err.replace("\"", "\\\"")}\"}"
        }
        out
    }

    @ReactMethod
    fun reset(promise: Promise) = run(promise) { CactusNative.nativeReset(); true }

    @ReactMethod
    fun setThreads(n: Int, promise: Promise) = run(promise) { CactusNative.nativeSetThreads(n); true }

    @ReactMethod
    fun lastError(promise: Promise) = run(promise) { CactusNative.nativeLastError() }
}
