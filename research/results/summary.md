# BG Research — Moto g45 5G results

Device: moto g45 5G · SM6375 · 8 cores · Android 15 (SDK 35) · arm64-v8a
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
