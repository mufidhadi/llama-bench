# Hasil benchmark (berjalan)

Perangkat:
- D1 `ZP22223JL3` — moto g45 5G, Android 15, SM6375, 8 core, 7.3 GB, Adreno 619, OpenCL support
- D2 `BH905CNG9A` — 701SO Sony, Android 9, msm8998, arm64-v8a

Baseline PocketPal (D1, CPU `n_gpu_layers 0`, ctx 2048/batch 512, dari screenshot):
| Model | PP (t/s) | TG (t/s) | Total | Peak mem |
|---|---|---|---|---|
| SmolVLM2-500M Q8_0 | 118.14 | 19.69 | 32s | 950 MB |
| MiniCPM5-1B Q4_K_M | 64.37 | 12.52 | 55s | 838 MB |
| LFM2.5-VL 450M | 188.30 | 39.36 | 18s | 838 MB |
| Qwen3.5 0.8B | 67.98 | 13.82 | 50s | ~2 GB |
| Gemma 3 1B | 35.50 | 10.59 | 1m20s | 19.7% |

Target uji (prompt sama `Explain photosynthesis in one paragraph.`, ctx 2048, cpu, TG = token/s decode):
| Perangkat | Model | PocketPal TG | KMP (`kmp-ai` 0.4.0) TG | RN (`llama.rn` 0.13) TG | Kotlin-Tensai (`llama.kt` b11960) TG | Kotlin-CS (`CodeShipping` 0.1.0) TG |
|---|---|---|---|---|---|---|
| Moto g45 (SM6375) | Qwen3.5 0.8B Q4_0 | 13.82 | **13.41** shared | **16.89** shared | **17.66** privat | GAGAL load (`qwen35` unsupported) |
| Moto g45 | LFM2.5-VL 450M Q4_0 | 39.36 | **31.41** shared | **46.21** shared | **51.55** privat | **16.50** privat (*PP est) |
| Sony 701SO (SD835) | Qwen3.5 0.8B Q4_0 | — | **4.71** privat | **8.24** shared | TERBUKTI `INSTALL_FAILED_OLDER_SDK` | GAGAL load (sama, bukti logcat) |
| Sony 701SO | LFM2.5-VL 450M Q4_0 | — | **1.88** privat | **16.43** shared | TERBUKTI sama | **16.52** shared (*PP est) |

Catatan:
- Semua JSON di `docs/results/` (13 file). PP ikut tercatat di tiap JSON; TG adalah metrik pembanding utama.
- `shared:true` = model dibaca dari `/sdcard/Download/llama-bench-models` (1 copy dipakai bersama). `privat` = fallback copy app-private (ADR-001) karena scoped storage Android 15 / izin baca.
- CS PP bertanda *est: lib tidak expose tokenize; promptTokens memakai acuan ChatML (Qwen 8 / LFM 7), TG solid dari token Flow.
- CS Qwen gagal di `nativeLoadModel` di KEDUA HP: llama.cpp bawaan AAR 0.1.0 belum kenal arsitektur `qwen35` (rilis 2026).
- Link USB Sony flaky untuk transfer besar; APK CS 13 MB lolos setelah `adb kill-server` + retry.
