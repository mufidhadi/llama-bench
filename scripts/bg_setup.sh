#!/usr/bin/env bash
# Install bg-research APK on all connected devices, grant permissions, push Cactus models.
set -euo pipefail
cd "$(dirname "$0")/.."
APK=apps/bg-research/android/app/build/outputs/apk/debug/app-debug.apk
MODELS="$HOME/.cache/llama-bench-models"
DST=/sdcard/Download/llama-bench-models
PKG=com.llamabench.bgresearch

for s in $(adb devices | awk '$2=="device"{print $1}'); do
  echo "=== $s ==="
  adb -s "$s" install -r "$APK" 2>&1 | tail -1
  adb -s "$s" shell "appops set $PKG MANAGE_EXTERNAL_STORAGE allow || true" >/dev/null
  adb -s "$s" shell "pm grant $PKG android.permission.POST_NOTIFICATIONS 2>/dev/null || true" >/dev/null
  adb -s "$s" shell "pm grant $PKG android.permission.READ_EXTERNAL_STORAGE 2>/dev/null || true" >/dev/null
  adb -s "$s" shell "mkdir -p $DST"
  for f in needle3.cact mirage.cact mirage-overview.png; do
    if ! adb -s "$s" shell "[ -f $DST/$f ] && [ \$(stat -c %s $DST/$f) -gt 1000 ]" 2>/dev/null; then
      adb -s "$s" push "$MODELS/$f" "$DST/$f" 2>&1 | tail -1
    fi
  done
  adb -s "$s" shell "ls -lh $DST | grep -E 'cact|overview|gguf'"
done
