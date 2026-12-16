# ADR-001 — Shared model storage on Android

Status: Accepted
Date: 2026-12-16

## Context
3 apps must share the same GGUF files to avoid wasting phone storage (~1 GB total). Android 10+ scoped storage restricts cross-app file access.

## Options
1. Shared `/sdcard/Download/llama-bench-models/` + `READ_EXTERNAL_STORAGE` / `MANAGE_EXTERNAL_STORAGE` + Storage Access Framework picker fallback.
2. Each app private `files/models/` + manual copy (wastes 3x storage).
3. ContentProvider / FileProvider sharing (complex, needs signature match).

## Decision
Option 1 primary, Option 2 fallback with explicit logging. Rationale: simplest, works via adb push once, all three stacks (RN JSI, KMP, JNI FD passing) can open an absolute path; `llama.kt` already uses FD passing which tolerates Download dir.

## Consequences
- Must request legacy storage flags and handle Android 13+ photo picker for image input separately.
- Bench JSON also written to shared dir for easy `adb pull`.
