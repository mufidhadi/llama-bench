#!/usr/bin/env bash
# Bootstrap llama.kt (tensai-app/llama.kt) as libs/llama.kt submodule + vendored llama.cpp.
set -euo pipefail
cd "$(dirname "$0")/.."
if [ ! -d libs/llama.kt ]; then
  git submodule add https://github.com/tensai-app/llama.kt libs/llama.kt
fi
git -C libs/llama.kt submodule update --init --recursive
bash libs/llama.kt/scripts/bootstrap.sh
echo "Now uncomment :llama-kt in settings.gradle.kts and add implementation(project(\":llama-kt\"))"
