# AV3A-WASM v0.1.0

Pure-MIT WebAssembly AVS3-P3 (Audio Vivid / `av3a`) browser decoder and 7.1.4 / object spatial renderer, compiled from `wasm/av3a-wasm/` and pinned [`1254qwer/avs3a-rust`](https://github.com/1254qwer/avs3a-rust) (`c3dee09e746ce35fef288ce185007f69f9aec14d`) by GitHub Actions workflow `.github/workflows/wasm-av3a.yml`.

Normative neural-network model weights and lookup tables are never bundled in this directory; `wasm-bindings.js` loads and caches them at runtime from `/cm/spatial/av3a/assets/{name}` when enabled by the server operator.

- Built by GitHub Actions run `49836569841` (`av3a-wasm-v0.1.0`)
- `wasm/av3a_wasm.wasm`: 576,193 bytes, SHA-256 `bcc070a1708ed4cb2b0c0f50c07b4061c88a4f9fd8d20489f3b93bd56a6bc474`
