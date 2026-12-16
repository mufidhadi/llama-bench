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

Target uji (prompt sama `Explain photosynthesis in one paragraph.`, ctx 2048, cpu):
| Perangkat | Model | RN llama.rn PP/TG | KMP kmp-ai PP/TG | Kotlin llama.kt PP/TG |
|---|---|---|---|---|
| D1 moto g45 | Qwen3.5 0.8B Q4_0 | **PP 40.37 / TG 16.89** (`docs/results/bench-rn-moto-g45-qwen3.5-0.8b-q4_0.json`, shared:true, 127 tok) | **PP 0.89 / TG 13.41** (`docs/results/bench-kmp-moto-g45-qwen3.5-0.8b-q4_0.json`, shared:true) | Tensai: **PP 84.40 / TG 17.66** (`docs/results/bench-kotlin-moto-g45-qwen3.5-0.8b-q4_0.json`, privat) / CS: GAGAL load (`qwen35` unsupported 0.1.0) |
| D1 moto g45 | LFM2.5-VL 450M Q4_0 | **PP 119.85 / TG 46.21** (`docs/results/bench-rn-moto-g45-lfm2.5-vl-450m-q4_0.json`, shared:true, 84 tok) | **PP 41.92 / TG 31.41** (`docs/results/bench-kmp-moto-g45-lfm2.5-vl-450m-q4_0.json`, shared:true) | Tensai: **PP 160.41 / TG 51.55** (`docs/results/bench-kotlin-moto-g45-lfm2.5-vl-450m-q4_0.json`, privat, rerun) / CS: **PP 13.65* / TG 16.50** (`docs/results/bench-kotlincs-moto-g45-lfm2.5-vl-450m-q4_0.json`, privat, *PP est) |
| D2 Sony 701SO | Qwen3.5 0.8B Q4_0 | **PP 21.81 / TG 8.24** (`docs/results/bench-rn-sony701so-qwen3.5-0.8b-q4_0.json`, SD835, shared:true, gen 127 tok) | **PP 9.25 / TG 4.71** (`docs/results/bench-kmp-sony701so-qwen3.5-0.8b-q4_0.json`, SD835, fallback-private) | TERBUKTI `INSTALL_FAILED_OLDER_SDK` (butuh 29, HP 28) |
| D2 Sony 701SO | LFM2.5-VL 450M Q4_0 | **PP 39.08 / TG 16.43** (`docs/results/bench-rn-sony701so-lfm2.5-vl-450m-q4_0.json`, SD835, shared:true, gen 84 tok EOS) | **PP 4.19 / TG 1.88** (`docs/results/bench-kmp-sony701so-lfm2.5-vl-450m-q4_0.json`, SD835, fallback-private) | TERBUKTI sama (lihat atas) |

Status:
- [x] Repo public https://github.com/mufidhadi/llama-bench
- [x] Shared dir di kedua HP
- [x] 4 file model (955 MB) di Moto ZP22223JL3 (terverifikasi `ls`); push ke Sony BH905CNG9A gagal (koneksi adb Sony flaky, lihat bawah)
- [x] APK kmp-bench 18M built + terinstall di Moto (`Success`, `package:com.llamabench.kmp`), launch OK via `am start` (logcat tanpa fatal)
- [ ] APK kmp-bench di Sony (butuh koneksi adb Sony stabil dulu)
- [x] Bench JSON kmp LFM Moto shared:true (`docs/results/...lfm2.5-vl-450m-q4_0.json`, TG 31.41)
- [x] Bench JSON kmp Qwen Moto shared:true (`docs/results/...qwen3.5-0.8b-q4_0.json`, TG 13.41)
- [ ] Bench JSON kmp di Sony (model belum kepush)
- [ ] APK kotlin-bench (tunggu bootstrap NDK llama.kt)
- [x] APK rn-bench (scaffold + autobench deeplink; build gradle berjalan)

Blokir Sony BH905CNG9A: tercantum di `adb devices` tapi tiap `adb shell`
timeout (exit 124); `adb reconnect` sempat memulihkan 1x (`echo hi` OK) lalu
hang lagi; proses `adb push` 537 MB macet 50 mnt (0:00.03 CPU). Dugaan kabel/
port USB atau adbd HP tua. Perlu pemilik HP: cek kabel/port lain, unlock
layar, cabut-colok, `Revoke USB debugging authorizations` lalu accept ulang.

Catatan scoped storage (temuan): di Android 15 targetSdk 35, path shared
`/sdcard/Download/llama-bench-models` tidak bisa dibuka native (`MediaProvider
permission denied`), jadi KMP mencatat `shared:false` + `modelPath` privat
(fallback ADR-001). Berbagi 1 file tetap berlaku di perangkat lama/dengan
akses All-files; di Android 15 perlu `MANAGE_EXTERNAL_STORAGE` + persetujuan
pengguna atau SAF picker.
