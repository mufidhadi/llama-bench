# kotlin-bench (Native Kotlin + `tensai-app/llama.kt`)

- `MainActivity.kt` (skeleton jalan): download ke shared dir, switch thinking (Qwen only), pick image (vision), slot `LlamaEngine` setelah `scripts/bootstrap-llama-kt.sh`.
- Setelah bootstrap: `load(path, nCtx=2048, nGpuLayers=0)` → `formatChat(msgs, enableThinking)` → `decode/chat` Flow → hitung PP/TG via `System.nanoTime` → tulis `bench-kotlin-<model>.json`.
- Catatan: `minSdk 29` → Sony 701SO (Android 9, API 28) tidak bisa install; didokumentasikan sebagai hasil uji juga.
- Bootstrap: `bash apps/kotlin-bench/scripts/bootstrap-llama-kt.sh` (butuh NDK r27+, ~rekaman llama.cpp besar).
