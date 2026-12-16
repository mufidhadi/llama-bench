#!/usr/bin/env bash
# Install all 3 APKs to all connected devices + dump bench JSONs.
set -euo pipefail
cd "$(dirname "$0")/.."
KMP_APK=$(find apps/kmp-bench -name "*.apk" | head -1)
KOT_APK=$(find apps/kotlin-bench -name "*.apk" | head -1)
RN_APK=$(find apps/rn-bench -name "*.apk" | head -1)
echo "KMP=$KMP_APK KOT=$KOT_APK RN=$RN_APK"
for s in $(adb devices | awk '$2=="device"{print $1}'); do
  echo "=== $s ==="
  adb -s "$s" shell getprop ro.product.model
  [ -n "${KMP_APK:-}" ] && adb -s "$s" install -r "$KMP_APK" || echo "skip kmp (no apk yet)"
  [ -n "${KOT_APK:-}" ] && adb -s "$s" install -r "$KOT_APK" || echo "skip kotlin (no apk yet)"
  [ -n "${RN_APK:-}" ] && adb -s "$s" install -r "$RN_APK" || echo "skip rn (no apk yet)"
  adb -s "$s" shell "ls -lh /sdcard/Download/llama-bench-models/ || true"
done
