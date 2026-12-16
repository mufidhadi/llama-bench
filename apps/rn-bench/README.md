# rn-bench (React Native + llama.rn 0.13.0)

- `App.tsx`: chat + thinking toggle (Qwen only) + image note (vision via mmproj) + benchmark PP/TG via `timings`.
- Shared models: `/sdcard/Download/llama-bench-models/` — download via `shared/fetch-models.sh`, load via absolute path + `initLlama({n_ctx:2048, n_batch:512, n_gpu_layers:0})`.
- Build: `yarn install && yarn android` (New Architecture wajib untuk llama.rn v0.10+).
