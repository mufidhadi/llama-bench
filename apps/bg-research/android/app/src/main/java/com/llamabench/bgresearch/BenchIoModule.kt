package com.llamabench.bgresearch

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReactContextBaseJavaModule
import com.facebook.react.bridge.ReactMethod
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

/**
 * File + process metric helpers for the headless benchmark orchestration
 * (RN JS has no filesystem / no direct access to PSS or CPU time).
 */
class BenchIoModule(rc: ReactApplicationContext) : ReactContextBaseJavaModule(rc) {
    private val exec = Executors.newSingleThreadExecutor()

    override fun getName(): String = "BenchIo"

    private fun run(promise: Promise, block: () -> Any?) {
        exec.execute {
            try {
                when (val v = block()) {
                    null -> promise.resolve(null)
                    is String -> promise.resolve(v)
                    is Boolean -> promise.resolve(v)
                    is Int -> promise.resolve(v)
                    is Double -> promise.resolve(v)
                    is Long -> promise.resolve(v.toDouble())
                    else -> promise.resolve(v.toString())
                }
            } catch (t: Throwable) {
                promise.reject("BENCHIO_ERROR", t.message ?: t.toString())
            }
        }
    }

    @ReactMethod
    fun writeText(path: String, content: String, promise: Promise) = run(promise) {
        val f = File(path.removePrefix("file://"))
        f.parentFile?.mkdirs()
        f.writeText(content)
        true
    }

    @ReactMethod
    fun readText(path: String, promise: Promise) = run(promise) {
        val f = File(path.removePrefix("file://"))
        if (!f.exists()) null else f.readText()
    }

    @ReactMethod
    fun exists(path: String, promise: Promise) = run(promise) {
        File(path.removePrefix("file://")).exists()
    }

    @ReactMethod
    fun delete(path: String, promise: Promise) = run(promise) {
        File(path.removePrefix("file://")).delete()
    }

    @ReactMethod
    fun waitForFile(path: String, timeoutMs: Double, promise: Promise) {
        exec.execute {
            try {
                val f = File(path.removePrefix("file://"))
                val end = System.currentTimeMillis() + timeoutMs.toLong()
                while (System.currentTimeMillis() < end) {
                    if (f.exists()) {
                        promise.resolve(true)
                        return@execute
                    }
                    Thread.sleep(100)
                }
                promise.resolve(false)
            } catch (t: Throwable) {
                promise.reject("BENCHIO_ERROR", t.message ?: t.toString())
            }
        }
    }

    @ReactMethod
    fun fileSize(path: String, promise: Promise) = run(promise) {
        val f = File(path.removePrefix("file://"))
        if (f.exists()) f.length().toDouble() else -1.0
    }

    /** totalPss in KB plus breakdown from ActivityManager.Debug.MemoryInfo. */
    @ReactMethod
    fun memInfo(promise: Promise) = run(promise) {
        val am = reactApplicationContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val pid = android.os.Process.myPid()
        val infos = am.getProcessMemoryInfo(intArrayOf(pid))
        val mi = infos[0]
        val o = JSONObject()
        o.put("pid", pid)
        o.put("totalPssKb", mi.totalPss)
        o.put("nativePssKb", if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) mi.getMemoryStat("summary.native-pss").toLongOrNull() ?: -1L else -1L)
        o.put("javaHeapKb", mi.dalvikPss)
        o.put("summaryTotalPssKb", mi.totalPss)
        val stat = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) mi.getMemoryStat("summary.total-pss") else null
        o.put("summaryTotalPssStat", stat ?: "")
        o.toString()
    }

    /** Elapsed CPU time (user+system, all threads) of this process in ms. */
    @ReactMethod
    fun cpuTimeMs(promise: Promise) = run(promise) {
        android.os.Process.getElapsedCpuTime().toDouble()
    }

    private fun dirBytes(dir: File): Long {
        var sum = 0L
        dir.walkTopDown().forEach { if (it.isFile) sum += it.length() }
        return sum
    }

    @ReactMethod
    fun storageInfo(promise: Promise) = run(promise) {
        val ctx = reactApplicationContext
        val ai = ctx.applicationInfo
        val apk = File(ai.sourceDir)
        val o = JSONObject()
        o.put("apkBytes", apk.length())
        o.put("nativeLibDirBytes", dirBytes(File(ai.nativeLibraryDir)))
        o.put("filesDirBytes", dirBytes(ctx.filesDir))
        o.put("cacheDirBytes", dirBytes(ctx.cacheDir))
        o.put("dataDirBytes", dirBytes(ctx.dataDir))
        o.put("packageName", ctx.packageName)
        o.toString()
    }

    @ReactMethod
    fun deviceInfo(promise: Promise) = run(promise) {
        val o = JSONObject()
        o.put("model", Build.MODEL)
        o.put("manufacturer", Build.MANUFACTURER)
        o.put("sdkInt", Build.VERSION.SDK_INT)
        o.put("release", Build.VERSION.RELEASE)
        o.put("cores", Runtime.getRuntime().availableProcessors())
        try {
            val soc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MODEL else ""
            o.put("soc", soc)
        } catch (_: Throwable) {
            o.put("soc", "")
        }
        o.toString()
    }
}
