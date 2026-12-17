#!/usr/bin/env bash
# Push BG-research models (Cactus needle3.cact, mirage.cact, mirage image) to connected devices,
# alongside the GGUF models already used by llama-bench.
set -euo pipefail
SRC="$HOME/.cache/llama-bench-models"
DST="/sdcard/Download/llama-bench-models"
for s in $(adb devices | awk '$2=="device"{print $1}'); do
  echo "=== $s ==="
  adb -s "$s" shell "mkdir -p $DST"
  for f in needle3.cact mirage.cact mirage-overview.png; do
    adb -s "$s" push "$SRC/$f" "$DST/$f" 2>&1 | tail -1
  done
  adb -s "$s" shell "ls -lh $DST/ | grep -E 'cact|overview|gguf'"
done
