# kmp-bench (Android consumer of KMP `fadizg/kmp-ai` 0.4.0)

- `MainActivity.kt`: download (shared dir) → load `ModelSource.LocalFile` ctx 2048 gpu 0 → chat `ChatSession(ChatML)` → benchmark (manual PP/TG via `countTokens` + first-token timing) → tulis `bench-kmp-<model>.json` ke shared dir.
- Thinking toggle hanya untuk Qwen (`supportsThinking`), tombol image selalu ada (kedua model vision + mmproj).
- Build: `./gradlew assembleDebug` (JDK 21, prebuilt AAR — tanpa NDK).
