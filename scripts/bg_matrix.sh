#!/usr/bin/env bash
# Run the full BG research matrix on one connected device.
# usage: bash scripts/bg_matrix.sh <serial> [outdir]
set -uo pipefail
SERIAL=${1:?serial}
OUT=${2:-research/results}
cd "$(dirname "$0")/.."
mkdir -p "$OUT"

run() {
  echo ""
  echo "=============================================================="
  echo ">>> $SERIAL $*"
  echo "=============================================================="
  python3 scripts/bg_bench.py "$SERIAL" "$@" --outdir "$OUT" || echo "(exit $?)"
  sleep 2
}

run control none fg --iters 3
run control none bg --iters 3
for cond in fg bg; do
  run llama qwen "$cond" --iters 3
  run llama lfm "$cond" --iters 3
  run cactus needle "$cond" --iters 3
  run cactus mirage "$cond" --iters 3
done
# negative test: background WITHOUT foreground service (expected to stall/freeze)
if [ "${SKIP_NOFGS:-0}" != "1" ]; then
  run llama lfm bg --fgs 0 --iters 1 --timeout 60 --suffix nofgs
fi
