# Upstream Dependency Notice

The `wasm/av3a-wasm/` build scripts fetch and adapt:

- Repository: `https://github.com/1254qwer/avs3a-rust`
- License: MIT
- Pinned commit: `c3dee09e746ce35fef288ce185007f69f9aec14d`

During CI compilation (`scripts/prepare-upstream.py`):

1. All files under upstream `assets/` (the UWA-governed neural model and normative lookup tables) are deleted before Cargo compiles any Rust code.
2. Static `include_bytes!` embeds are replaced with runtime initialization (`avs3a::init_runtime_assets`) verified by exact length and FNV-1a checksum.
3. On `wasm32` targets, `mc_core.rs` switches its per-channel neural QC pass from `rayon::ThreadPool` to single-threaded sequential loops with `+simd128` vectorization.

Therefore, the `CurrentMusic` public repository and the resulting `av3a_wasm.wasm` binary contain zero UWA model/table bytes. Runtime assets are provisioned externally on the server under `CM_AV3A_ASSETS_DIR` and fetched on demand by the browser Worker.
