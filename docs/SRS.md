# SRS — LlamaBench 3-App Android Benchmark (Draft)

## 1. Goal
Build 3 local Android benchmark apps sharing the same on-device GGUF files, install via adb on 2 phones, and compare tokens/sec.

## 2. Apps
- A1 `rn-bench`: React Native + `llama.rn` (mybigday).
- A2 `kmp-bench`: Kotlin Multiplatform Android target + `fadizg/kmp-ai` (`io.github.fadizg.kmpai:llm`) from Maven Central.
- A3 `kotlin-bench`: Native Kotlin + `tensai-app/llama.kt` (git submodule, JNI).

## 3. Models (shared, single copy)
Shared dir (primary): `/sdcard/Download/llama-bench-models/`
- `qwen3.5-0.8b-q4_0.gguf` <- `https://huggingface.co/ggml-org/Qwen3.5-0.8B-GGUF/resolve/main/Qwen3.5-0.8B-Q4_0.gguf` (~563 MB, thinking=true, vision=true + mmproj)
- `mmproj-qwen3.5-0.8b-q8_0.gguf` <- `https://huggingface.co/ggml-org/Qwen3.5-0.8B-GGUF/resolve/main/mmproj-Qwen3.5-0.8B-Q8_0.gguf`
- `lfm2.5-vl-450m-q4_0.gguf` <- `https://huggingface.co/LiquidAI/LFM2.5-VL-450M-GGUF/resolve/main/LFM2.5-VL-450M-Q4_0.gguf` (~219 MB, thinking=false, vision=true + mmproj)
- `mmproj-lfm2.5-vl-450m-q8_0.gguf` <- `https://huggingface.co/LiquidAI/LFM2.5-VL-450M-GGUF/resolve/main/mmproj-LFM2.5-VL-450m-Q8_0.gguf`

Fallback app-private copy only if scoped-storage blocks shared path; must log which path was used.

## 4. Features per app (identical)
1. Download model (resumable, progress %, SHA check if available, into shared dir).
2. Load model (params shown: n_ctx 2048, n_batch 512, n_ubatch 512, threads auto/big-core, gpu_layers configurable default 0 CPU to match PocketPal baseline, flash_attn off, kv f16).
3. Chat: text input, streaming output, thinking toggle (visible only if model supports thinking), image picker button (visible only if model supports vision + mmproj loaded).
4. Benchmark button: fixed prompt `Explain photosynthesis in one paragraph.` + fixed image (bundled asset) for VL; measures PP tok/s, TG tok/s, total ms, peak RSS; writes JSON to `/sdcard/Download/llama-bench-models/bench-<app>-<model>-<device>.json` and shows on screen. Same seed/temperature for comparability (temp 0 for bench).

## 5. Bench protocol (must be identical)
- Cold start, kill app before each run, 3 reps per model, airplane mode, same prompt.
- Record: device model, SoC, RAM, backend (cpu/opencl/vulkan), n_ctx/batch/threads, llama.cpp version, lib version, PP/TG/total/peak.
- Comparison table: rows = model x device, cols = A1/A2/A3 PP/TG.

## 6. Acceptance
- All 3 APKs install via `adb install` on Moto G45 (Android 15). Sony 701SO (Android 9) attempted; `llama.kt` minSdk 29 documented as incompatible if install fails.
- Shared-dir reuse verified: `adb shell ls -l <shared>` shows 4 files once, all apps load from same inode/path.
- Bench JSONs present for every installed app x model x device, table posted in chat.

## 7. Non-goals
No cloud, no training, no iOS build in this session.
