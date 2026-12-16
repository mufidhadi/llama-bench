#!/usr/bin/env bash
# Download GGUF + mmproj once, push to BOTH phones' shared dir.
set -euo pipefail
cd "$(dirname "$0")/.."
OUT="$HOME/.cache/llama-bench-models"
mkdir -p "$OUT"
dl() { # url file
  if [ ! -f "$OUT/$2" ]; then curl -L --progress-bar -o "$OUT/$2" "$1"; else echo "cached $2"; fi
}
dl "https://huggingface.co/ggml-org/Qwen3.5-0.8B-GGUF/resolve/main/Qwen3.5-0.8B-Q4_0.gguf" "qwen3.5-0.8b-q4_0.gguf"
dl "https://huggingface.co/ggml-org/Qwen3.5-0.8B-GGUF/resolve/main/mmproj-Qwen3.5-0.8B-Q8_0.gguf" "mmproj-qwen3.5-0.8b-q8_0.gguf"
dl "https://huggingface.co/LiquidAI/LFM2.5-VL-450M-GGUF/resolve/main/LFM2.5-VL-450M-Q4_0.gguf" "lfm2.5-vl-450m-q4_0.gguf"
dl "https://huggingface.co/LiquidAI/LFM2.5-VL-450M-GGUF/resolve/main/mmproj-LFM2.5-VL-450m-Q8_0.gguf" "mmproj-lfm2.5-vl-450m-q8_0.gguf"
for s in $(adb devices | awk '$2=="device"{print $1}'); do
  echo "=== push to $s ==="
  adb -s "$s" shell mkdir -p /sdcard/Download/llama-bench-models
  adb -s "$s" push "$OUT/" /sdcard/Download/llama-bench-models/
  adb -s "$s" shell "ls -lh /sdcard/Download/llama-bench-models/"
done
