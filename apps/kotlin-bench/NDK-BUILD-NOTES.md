# Kotlin bench — NDK build notes (llama.kt)

Upstream: `tensai-app/llama.kt` (git submodule `libs/llama.kt`), llama.cpp b11960.
Target: `arm64-v8a` only, `minSdk 29` → Sony 701SO (API 28) cannot install.

## Host prerequisites (macOS arm64)
- JDK 21, Android SDK platform 35, NDK **28.2.13676358**
- `brew install cmake shaderc gnu-sed`
- GNU sed first in PATH: `export PATH=/tmp/gnubin:/opt/homebrew/bin:$PATH`
  (upstream scripts assume GNU `sed -i`)

## Steps
1. `bash libs/llama.kt/scripts/bootstrap.sh` (vendors llama.cpp + builds
   Vulkan shaders; needs `glslc` + `cmake`).
2. `bash libs/llama.kt/scripts/build-opencl.sh` with
   `ANDROID_HOME=$HOME/Library/Android/sdk NDK_VERSION=28.2.13676358`
   → `llama-kt/src/main/jniLibs/arm64-v8a/libOpenCL.so` (runtime stub).
3. `./gradlew :app:assembleDebug` (JDK 21, `ANDROID_NDK_HOME`=ndk 28.2).

## Local patches vs upstream (build-compat only)
- `libs/llama.kt/llama-kt/build.gradle.kts`: AGP/Kotlin plugin versions
  inherited from parent (`8.7.0`/`2.2.0`), `ndkVersion 28.2.13676358`.
- `libs/llama.kt/scripts/build-opencl.sh`: `NDK_VERSION=${NDK_VERSION:-...}`.
- `libs/llama.kt/scripts/bootstrap.sh`: NOT patched (used via GNU-sed shim).
