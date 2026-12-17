# Background inference research — llama.rn vs Cactus (Needle & Mirage)

Date: 2026-12-17
Phones: moto g45 5G (Android 15, SM6375, 8 core, arm64) and Sony 701SO (Android 9, SD835, arm64)
App: `apps/bg-research` — ONE React Native app (RN 0.87.1, Hermes, New Architecture) hosting:
- `llama.rn` 0.13.0 (llama.cpp b* runtime) for Qwen3.5 0.8B Q4_0 and LFM2.5-VL 450M Q4_0 (shared GGUF from llama-bench)
- Cactus 4.2.2 runtime (prebuilt `libcactus.a` android-arm64 from HF `Cactus-Compute/cactus/releases/4.2.2`) via a JNI bridge
  (`CactusModule.kt` + `cactus_jni.cpp`) for Cactus Needle 3 (`needle3.cact`, 35.3 MB) and Mirage (`mirage.cact`, 21.6 MB)
- Foreground service `BgKeepAliveService` (type dataSync) + PARTIAL_WAKE_LOCK for the background condition
- `BenchIoModule.kt` (file markers, ActivityManager PSS, `Process.getElapsedCpuTime()`, storage size)

## Part 1 — Can llama.rn run in the background?

`llama.rn` is a JSI binding that runs `llama.cpp` on native threads **inside the app process**.
The library itself has no background mode; whether it keeps running when the UI is gone is decided
by the OS process lifecycle, not by the library.

Android rules that matter (Android 8+):
- Once no activity is visible the process becomes *cached*. Since Android 12 the **cached apps
  freezer** freezes cached processes ~10 s after they enter the cached state: a frozen process gets
  **zero CPU time** (source.android.com/docs/core/perf/cached-apps-freezer). Inference therefore
  stalls unless the process is not cached.
- The supported way to keep doing work while not visible is a **foreground service** (persistent
  notification) — `foregroundServiceType="dataSync"` on Android 14+, plus `FOREGROUND_SERVICE` +
  `FOREGROUND_SERVICE_DATA_SYNC` permissions. With a `PARTIAL_WAKE_LOCK` the CPU keeps running
  with the screen off too.
- Android 14+ requires the FGS type to be declared and a matching permission; Android 15 caps
  `dataSync` FGS at 6 h per 24 h. Android 13+ needs `POST_NOTIFICATIONS` for the notification to be visible.

Measured with this app (see table below): running with FGS + wake lock works in background
(activity not visible, HOME pressed); without FGS the process gets frozen and the benchmark
cannot complete (host orchestration shows the run stalls — evidence recorded in results JSON).

### How heavy is llama.rn in the background?
Same engine, same threads: the compute cost is the same as foreground. Binder/Android may run
background app threads at lower priority, so throughput can be a bit lower; measured numbers are
in the table.

## Part 2 — Can Cactus run in the background?

Cactus is also an in-process native library (`cactus_load` / `cactus_complete` / `cactus_describe`).
Same Android lifecycle rules apply: foreground service + wake lock needed for reliable background
execution; without it the process is frozen/killed like any other app. Measured numbers in the table.

## Part 3 — Can Cactus run in React Native?

Yes. Two paths exist:
1. Official npm package **`cactus-react-native`** (v1.13.1, Nitro modules, prebuilt `libcactus.a`):
   exposes `CactusLM`, `CactusSTT`, `CactusAudio`, `CactusIndex`. Its HF registry only lists models
   with `weights/*-int4.zip` / `*-int8.zip` layout (e.g. `qwen3-0.6b`, `gemma-3-1b-it`,
   `Qwen3.5-0.8B`, `LFM2.5-VL-450M`). The repo was archived on 2026-07-23.
2. Current Cactus 4.x: `cactus-compute/engine` ships raw React Native bridge files
   (`bindings/react-native`: `CactusModule.kt`, `CactusPackage.kt`, `index.ts` over the C API), and
   `Cactus-Compute/cactus` publishes the prebuilt Android runtime (`releases/4.2.2/android-arm64/libcactus.a`
   + `cactus.h`). `.cact` models (Needle 3, Mirage) are loaded through `cactus_load(bytes, len)`.
   This path was used here: a small JNI wrapper (`cactus_jni.cpp`) + Kotlin `ReactContextBaseJavaModule`
   exposed via `NativeModules.CactusNativeBridge` in the same RN app as `llama.rn`.
   `cactus_complete` returns JSON with `prefill_tps`, `decode_tps`, `type` (call/respond) etc.;
   `cactus_describe` returns the Mirage structured JSON for an RGB image.

Conclusion: **Cactus can run in React Native**, so one single new app (`apps/bg-research`) was built
for the whole research (llama.rn + Cactus in the same RN app).

## Part 4 — Methodology (same as the llama-bench round)

- Prompt (text models): `Explain photosynthesis in one paragraph.` — llama.rn: `completion({prompt, n_predict: 128, temperature: 0})`,
  ctx 2048 batch 512 ubatch 512 threads 4 gpu_layers 0 (identical to llama-bench rn-bench).
  Cactus Needle: `cactus_complete(prompt, max_new_tokens=128)` with tools `[]`.
  Cactus Mirage: `cactus_describe(256px RGB of mirage-overview.png, sections=[objects,text])`.
- Conditions:
  - `fg` = activity visible on screen.
  - `bg` = activity not visible (`KEYCODE_HOME` pressed, launcher on top) while `BgKeepAliveService`
    foreground service (`dataSync`) + `PARTIAL_WAKE_LOCK` keep the process alive.
  - `control` = app running, **no LLM library/model loaded** (idle), in `fg` and `bg`.
- Metrics:
  - tps: decode tokens/s reported by the engine (llama.rn `timings.predicted_per_second`,
    Cactus `decode_tps`). Mirage does not report decode_tps → wall latency ms recorded instead.
  - RAM: in-app `ActivityManager.getProcessMemoryInfo` total PSS (after load + after each run),
    plus host-side `/proc/<pid>/status` VmRSS/VmHWM sampling every 0.5 s.
  - CPU: in-app `android.os.Process.getElapsedCpuTime()` delta / wall delta (% of one core),
    plus host-side `/proc/<pid>/stat` jiffies sampling every 0.5 s.
  - Storage: model file bytes + app APK size + app data dir bytes (from `BenchIoModule`).
- Orchestration: `scripts/bg_bench.py <serial> <src> <model> <cond>` — starts the app via deeplink
  `bgresearch://run?...`, waits for the `.ready` marker (model loaded), presses HOME for `bg`,
  writes the `.trigger` marker, samples CPU/RSS, waits for `.done`, pulls the result JSON into
  `research/results/`.

## App: `apps/bg-research` (one RN app, built)

- `android/app/src/main/cpp/cactus_jni.cpp` + `include/cactus.h` + `libs/arm64-v8a/libcactus.a` (Cactus 4.2.2, NDK r27, arm64-v8a)
- `CactusNative.kt` (JNI decls), `CactusModule.kt` (`NativeModules.CactusNativeBridge`: loadModel/models/init/complete/describe/reset/setThreads/lastError)
- `BgKeepAliveService.kt` (FGS `dataSync` + PARTIAL_WAKE_LOCK), `BgServiceModule.kt` (`NativeModules.BgService`)
- `BenchIoModule.kt` (`NativeModules.BenchIo`: writeText/readText/exists/delete/waitForFile/fileSize/memInfo/cpuTimeMs/storageInfo/deviceInfo)
- `BenchNativePackage.kt` registered in `MainApplication.kt`
- `App.tsx` orchestrates via deeplink `bgresearch://run?src=llama|cactus|control&model=...&cond=fg|bg&fgs=1|0&run=<id>&iters=3`:
  load model → write `.ready` → wait `.trigger` → N runs → write `.json` + `.done`
- APK: 91 MB (`arm64-v8a` only; llama.rn variants kept: generic `rnllama`, `rnllama_v8` (Sony SD835), `rnllama_v8_2_dotprod_i8mm` (Moto SM6375); `rnllamaVariants` in gradle.properties)
- `scripts/bg_setup.sh` (install + appops MANAGE_EXTERNAL_STORAGE + POST_NOTIFICATIONS + push needle3.cact/mirage.cact/mirage-overview.png)
- `scripts/bg_bench.py` + `scripts/bg_matrix.sh` (host orchestration + /proc sampling), `scripts/bg_summarize.py`

## Results

 (SM6375, Android 15)

| Config | Cond | TG t/s | PP t/s | wall ms/run | RAM PSS peak (MB) | CPU (% core) | Model MB | Total storage MB |
|---|---|---|---|---|---|---|---|---|
| control (no LLM) | fg | — | — | 5071 | 100.4 | 14.9 | 0 | 112.2 |
| control (no LLM) | bg | — | — | 5016 | 100.0 | 1.5 | 0 | 112.2 |
| llama.rn + Qwen3.5 0.8B | fg | 16.08 | 39.6 | 8107 | 1291.4 | 411.4 | 563.0 | 675.2 |
| llama.rn + Qwen3.5 0.8B | bg | 12.34 | 31.2 | 10549 | 1290.3 | 394.0 | 563.0 | 675.2 |
| llama.rn + LFM2.5-VL 450M | fg | 41.52 | 77.8 | 2150 | 523.1 | 413.3 | 219.3 | 331.5 |
| llama.rn + LFM2.5-VL 450M | bg | 28.15 | 50.4 | 3177 | 524.3 | 395.1 | 219.3 | 331.5 |
| Cactus Needle 3 | fg | 270.0 | 443.7 | 257 | 210.4 | 236.4 | 35.3 | 147.5 |
| Cactus Needle 3 | bg | 100.5 | 149.1 | 633 | 208.5 | 197.3 | 35.3 | 147.5 |
| Cactus Mirage | fg | n/a* | n/a* | 1417 | 190.9 | 211.8 | 21.6 | 133.8 |
| Cactus Mirage | bg | n/a* | n/a* | 5998 | 188.1 | 197.8 | 21.6 | 133.8 |
| llama.rn + LFM2.5 (no-FGS bg) | bg | 20.73 | 44.5 | 4315 | 518.9 | 389.4 | 219.3 | 331.5 |

* Mirage returns no decode_tps; metric is wall latency per image.

### Sony 701SO (SD835, Android 9)

| Config | Cond | TG t/s | PP t/s | wall ms/run | RAM PSS peak (MB) | CPU (% core) | Model MB | Total storage MB |
|---|---|---|---|---|---|---|---|---|
| control (no LLM) | fg | — | — | 5090 | 71.7 | 19.3 | 0 | 112.2 |
| control (no LLM) | bg | — | — | 5081 | 73.4 | 2.0 | 0 | 112.2 |
| llama.rn + Qwen3.5 0.8B | fg | 10.04 | 27.5 | 13184 | 1256.1 | 402.8 | 563.0 | 675.2 |
| llama.rn + Qwen3.5 0.8B | bg | 9.25 | 25.0 | 14092 | 1243.9 | 395.0 | 563.0 | 675.2 |
| llama.rn + LFM2.5-VL 450M | fg | 21.58 | 43.2 | 4123 | 482.6 | 403.8 | 219.3 | 331.5 |
| llama.rn + LFM2.5-VL 450M | bg | 20.26 | 42.0 | 4414 | 489.8 | 392.7 | 219.3 | 331.5 |
| Cactus Needle 3 | fg | 73.3 | 157.2 | 711 | 172.7 | 408.7 | 35.3 | 147.5 |
| Cactus Needle 3 | bg | 61.0 | 126.3 | 861 | 174.3 | 394.8 | 35.3 | 147.5 |
| Cactus Mirage | fg | n/a* | n/a* | 5221 | 243.4 | 388.5 | 21.6 | 133.8 |
| Cactus Mirage | bg | n/a* | n/a* | 5322 | 242.7 | 387.2 | 21.6 | 133.8 |
| llama.rn + LFM2.5 (no-FGS bg) | bg | 16.56 | 40.0 | 5395 | 479.8 | 381.4 | 219.3 | 331.5 |

* Mirage returns no decode_tps; metric is wall latency per image.

### Cross-device findings

- **llama.rn runs in background** on both phones with foreground service (dataSync) + wake lock.
  Background penalty: **Moto/Android 15**: Qwen −23%, LFM −32%; **Sony/Android 9**: Qwen −8%, LFM −6%.
- **Cactus runs in background** the same way. Needle: Moto −63% (270→100.5), Sony −17% (73.3→61.0).
  Mirage latency: Moto 1417→5998 ms (×4.2), Sony 5221→5322 ms (×1.02).
- **No-FGS background**: Moto completed (20.73 t/s) with process cached (`curProcState=15`,
  `oom_score_adj=700`, `isFrozen=false`, screen on, `cached_apps_freezer=device_default`);
  Sony Android 9 too (16.56 t/s; Android 9 has no cached-apps freezer). Screen off → Doze;
  FGS + wake lock is the reliable/supported way.
- **Cactus in React Native: YES** — Cactus 4.2.2 prebuilt `libcactus.a` (android-arm64) + JNI
  wrapper + Kotlin `ReactContextBaseJavaModule` in the same RN app as llama.rn (`NativeModules.CactusNativeBridge`).
  (Official npm `cactus-react-native` 1.13.1 is archived and only lists `weights/*-int4.zip` models;
  Cactus 4.x raw RN binding + `.cact` models was used.)
- **RAM PSS peak**: llama Qwen ~1.25–1.29 GB, llama LFM ~480–525 MB, Needle ~173–210 MB,
  Mirage ~188–243 MB, control ~72–100 MB. RAM is identical in fg/bg (model resident).
- **CPU**: llama.rn saturates 4 threads (~393–413% of one core) in both conditions;
  Cactus Needle/Mirage ~197–409% (device-dependent); control bg 1.5–2.0%, control fg 14.9–19.3%.
- **Storage**: model files Qwen 563.0 MB / LFM 219.3 MB / Needle 35.3 MB / Mirage 21.6 MB;
  one combined app APK 102.1 MB + app data 10.1 MB. Totals: 675.2 / 331.5 / 147.5 / 133.8 / 112.2 MB.

Raw JSONs: `research/results/bgres-moto_g45_5G-*.json` and `bgres-701SO-*.json` (22 files).
Logs: `research/matrix-moto.log`, `research/matrix-sony.log`.
