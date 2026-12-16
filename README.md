# llama-bench

Benchmark on-device `llama.cpp` di Android lokal — 3 app pembanding, 1 folder model bersama.

- `apps/rn-bench` — React Native + `mybigday/llama.rn`
- `apps/kmp-bench` — Kotlin Multiplatform (Android target) + `fadizg/kmp-ai`
- `apps/kotlin-bench` — Native Kotlin + `tensai-app/llama.kt`

Model bersama (sekali unduh, dipakai ketiga app): `/sdcard/Download/llama-bench-models/`
- Qwen3.5 0.8B Q4_0 + mmproj Q8_0 (thinking + vision)
- LFM2.5-VL 450M Q4_0 + mmproj Q8_0 (vision)

Fitur tiap app: download model, load model, chat (tombol thinking + tombol input image sesuai dukungan model), benchmark kecepatan (PP/TG).

Lihat `docs/SRS.md`, `docs/ADR-001-shared-storage.md`, `shared/model-catalog.json`.
