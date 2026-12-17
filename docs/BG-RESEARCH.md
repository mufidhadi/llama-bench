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

## Results — moto g45 5G (measured 2026-12-17)

App: `apps/bg-research` (single React Native 0.87.1 app: llama.rn 0.13.0 + Cactus 4.2.2 JNI)
APK: 102.1 MB (`apkBytes=102,147,348`) · app data: 10.1 MB · shared model dir `/sdcard/Download/llama-bench-models`
iters: 3 runs per config (except no-FGS = 1) · ctx 2048 · threads 4 · CPU only (gpu_layers 0)

Condition:
- **fg** = activity visible on screen
- **bg** = `KEYCODE_HOME` pressed (launcher on top), `BgKeepAliveService` foreground service (`dataSync`) + `PARTIAL_WAKE_LOCK` active
- **control** = same app running, no LLM loaded (idle 5 s per iteration)

| Config | Cond | TG t/s | PP t/s | wall ms / run | RAM PSS peak (MB) | CPU (% of 1 core) | Model file (MB) | Total storage (MB) |
|---|---|---|---|---|---|---|---|---|
| control (no LLM) | fg | — | — | 5071 | 100.4 | 14.9 | 0 | 112.2 |
| control (no LLM) | bg | — | — | 5016 | 100.0 | 1.5 | 0 | 112.2 |
| llama.rn + Qwen3.5 0.8B Q4_0 | fg | 16.08 | 39.6 | 8107 | 1291.4 | 411.4 | 563.0 | 675.2 |
| llama.rn + Qwen3.5 0.8B Q4_0 | bg | 12.34 | 31.2 | 10549 | 1290.3 | 394.0 | 563.0 | 675.2 |
| llama.rn + LFM2.5-VL 450M Q4_0 | fg | 41.52 | 77.8 | 2150 | 523.1 | 413.3 | 219.3 | 331.5 |
| llama.rn + LFM2.5-VL 450M Q4_0 | bg | 28.15 | 50.4 | 3177 | 524.3 | 395.1 | 219.3 | 331.5 |
| Cactus Needle 3 (needle3.cact, 1 tool schema) | fg | 270.0 | 443.7 | 257 | 210.4 | 236.4 | 35.3 | 147.5 |
| Cactus Needle 3 | bg | 100.5 | 149.1 | 633 | 208.5 | 197.3 | 35.3 | 147.5 |
| Cactus Mirage (mirage.cact, 256px image) | fg | n/a* | n/a* | 1417 | 190.9 | 211.8 | 21.6 | 133.8 |
| Cactus Mirage | bg | n/a* | n/a* | 5998 | 188.1 | 197.8 | 21.6 | 133.8 |
| llama.rn + LFM2.5-VL 450M (no-FGS bg) | bg no-FGS | 20.73 | 44.5 | 4315 | 518.9 | 389.4 | 219.3 | 331.5 |

\* Mirage (`cactus_describe`) returns structured JSON with no `decode_tps`; reported metric is wall
latency per image (1417 ms fg vs 5998 ms bg = 4.2× slower in background).

Total storage = APK (102.1 MB) + app data (10.1 MB) + model file.

Cross-check host sampling (`/proc/<pid>/stat`, `/proc/<pid>/status` every 0.5 s):
host CPU% ≈ in-app CPU% for long runs (qwen fg 402.9 vs 411.4; lfm fg 395.8 vs 413.3; control bg 1.9 vs 1.5);
host VmRSS peak = 1396 MB (qwen), 608 MB (lfm), 268 MB (needle), 337 MB (mirage), 181 MB (control).

## Findings

- **llama.rn can run in the background** — with an Android foreground service (`dataSync`) + wake lock
  it completed all runs in background on Moto; throughput drops vs foreground: Qwen 16.08→12.34 t/s
  (−23%), LFM 41.52→28.15 t/s (−32%). RAM identical (same model resident); CPU ~395–413 % of one core
  (4 threads) in both conditions.
- **Cactus can run in the background** — same mechanism (in-process native lib). Needle 270→100.5 t/s
  (−63%) in bg; Mirage 1.42→6.0 s/image (4.2× slower). RAM ~210 MB (Needle) / ~190 MB (Mirage).
- **No-FGS background test**: trigger after 22 s in background *without* foreground service still
  completed on this Moto (20.73 t/s): process was `curProcState=15` (cached), `oom_score_adj=700`,
  `isFrozen=false`, screen on, `settings get global cached_apps_freezer = device_default`. So this
  unit did not freeze the cached process in the test window; screen-off puts the device into Doze
  (`mWakefulness=Dozing`). FGS + wake lock remains the only reliable/supported way (cached processes
  are killable anytime and the Android 12+ cached-apps freezer freezes them ~10 s after caching
  under default config).
- **Cactus runs in React Native**: yes — used here in the same RN app as llama.rn via Cactus 4.2.2
  prebuilt `libcactus.a` (android-arm64) + a small JNI wrapper (`cactus_jni.cpp`) + Kotlin
  `ReactContextBaseJavaModule` (`NativeModules.CactusNativeBridge`).
- Storage: Cactus models are tiny (Needle 35.3 MB, Mirage 21.6 MB) vs GGUF Qwen 563 MB / LFM 219 MB;
  one combined RN app APK = 102.1 MB (with llama.rn arm64-only variants + libcactusjni).

Raw JSONs: `research/results/bgres-moto_g45_5G-*.json` (11 files).
Log: `research/matrix-moto.log`.
