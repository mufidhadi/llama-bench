# BG Research — results (moto g45 5G + Sony 701SO)

App: `apps/bg-research` — ONE React Native 0.87.1 app (llama.rn 0.13.0 + Cactus 4.2.2 JNI bridge
`libcactusjni.so`, FGS `BgKeepAliveService` dataSync + PARTIAL_WAKE_LOCK, `BenchIoModule`).
APK 102.1 MB (arm64-v8a only: llama.rn variants `v8` + `v8_2_dotprod_i8mm` + generic, `libcactusjni.so`).
App data 10.1 MB; models in `/sdcard/Download/llama-bench-models`.
Method: prompt `Explain photosynthesis in one paragraph.`, llama.rn `n_predict 128 temp 0 ctx 2048
threads 4 gpu 0`; Cactus Needle `cactus_complete(prompt, max_new_tokens=128)` with one `answer`
tool schema; Cactus Mirage `cactus_describe(256px mirage-overview.png, sections=[objects,text])`;
iters=3 (no-FGS=1). Conditions: `fg` = activity visible; `bg` = HOME pressed with FGS + wake lock;
`control` = same app idle, no LLM loaded. TG = decode tokens/s from the engine; RAM = ActivityManager
totalPss peak; CPU = `Process.getElapsedCpuTime()` delta / wall delta (% of 1 core).
Total storage = APK 102.1 + data 10.1 + model file.

## moto g45 5G (SM6375, Android 15)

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

## Sony 701SO (SD835, Android 9)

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


### Sony 701SO — detail usage resource (RAM/CPU/storage)

| Config | Cond | PSS after load (MB) | PSS peak (MB) | Host VmRSS peak / VmHWM (MB) | CPU avg (% 1 core) | host CPU % | CPU time / wall (3 run) ms | Model / APK / data / total (MB) |
|---|---|---|---|---|---|---|---|---|
| control | fg | 69.7 | 71.7 | 104.9 / 105.9 | 19.3 | 20.6 | 2943 / 15269 | 0 / 102.1 / 10.1 / 112.2 |
| control | bg | 73.4 | 73.4 | 107.6 / 110.8 | 2.0 | 2.9 | 305 / 15244 | 0 / 102.1 / 10.1 / 112.2 |
| llama.rn + Qwen3.5 0.8B | fg | 1249.9 | 1256.1 | 1294.3 / 1294.5 | 402.8 | 391.5 | 159330 / 39551 | 563.0 / 102.1 / 10.1 / 675.2 |
| llama.rn + Qwen3.5 0.8B | bg | 1243.9 | 1243.9 | 1213.8 / 1273.4 | 395.0 | 384.6 | 167010 / 42277 | 563.0 / 102.1 / 10.1 / 675.2 |
| llama.rn + LFM2.5-VL 450M | fg | 478.4 | 482.6 | 521.4 / 521.9 | 403.8 | 376.0 | 49939 / 12368 | 219.3 / 102.1 / 10.1 / 331.5 |
| llama.rn + LFM2.5-VL 450M | bg | 487.4 | 489.8 | 521.1 / 521.1 | 392.7 | 376.1 | 51992 / 13241 | 219.3 / 102.1 / 10.1 / 331.5 |
| llama.rn + LFM2.5 (no-FGS bg) | bg | 477.8 | 479.8 | 520.9 / 523.3 | 381.4 | 344.7 | 20579 / 5395 | 219.3 / 102.1 / 10.1 / 331.5 |
| Cactus Needle 3 | fg | 172.7 | 172.7 | 212.0 / 212.3 | 408.7 | 294.2 | 8714 / 2132 | 35.3 / 102.1 / 10.1 / 147.5 |
| Cactus Needle 3 | bg | 174.3 | 174.3 | 212.2 / 212.3 | 394.8 | 331.4 | 10198 / 2583 | 35.3 / 102.1 / 10.1 / 147.5 |
| Cactus Mirage | fg | 150.1 | 243.4 | 284.2 / 286.1 | 388.5 | 376.9 | 60851 / 15662 | 21.6 / 102.1 / 10.1 / 133.8 |
| Cactus Mirage | bg | 148.3 | 242.7 | 280.1 / 285.4 | 387.2 | 370.6 | 61827 / 15966 | 21.6 / 102.1 / 10.1 / 133.8 |

Storage breakdown (via `BenchIoModule.storageInfo`): APK 102,147,348 B (102.1 MB), app data dir 10,076,448 B
(10.1 MB; filesDir 24 B, cacheDir 0 B); model file per config (`needle3.cact` 35,335,380 B; `mirage.cact`
21,611,043 B; LFM GGUF 219,311,264 B; Qwen GGUF 563,036,064 B). Mirage PSS grows from ~150 MB after load
to ~243 MB during runs (working buffers for image describe).

## Cross-device findings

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
