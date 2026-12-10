const ASSET_CACHE = 'cm-av3a-assets-v0.1.0';
const ASSET_NAMES = [
  'avs3a_hyper_model.bin',
  'avs3a_fd_tables.bin',
  'avs3a_mcr_rotations.bin',
  'avs3a_hoa_spatial_tables.bin',
];

async function sha256Hex(bytes) {
  if (!crypto?.subtle?.digest) return '';
  const digest = await crypto.subtle.digest('SHA-256', bytes);
  return Array.from(new Uint8Array(digest), b => b.toString(16).padStart(2, '0')).join('');
}

async function fetchAssetBytes(apiBase, name, expectedSha, signal) {
  const url = `${apiBase.replace(/\/+$/, '')}/spatial/av3a/assets/${name}`;
  let cache = null;
  try {
    if (typeof caches !== 'undefined') cache = await caches.open(ASSET_CACHE);
  } catch { cache = null; }

  const verify = async (bytes) => {
    if (!expectedSha || !crypto?.subtle?.digest) return true;
    return (await sha256Hex(bytes)) === expectedSha;
  };

  if (cache) {
    const hit = await cache.match(url);
    if (hit && hit.ok) {
      const bytes = new Uint8Array(await hit.arrayBuffer());
      if (await verify(bytes)) return bytes;
      await cache.delete(url);
    }
  }

  const response = await fetch(url, { credentials: 'omit', redirect: 'error', signal });
  if (!response.ok) throw new Error(`Failed to fetch AV3A asset ${name} (HTTP ${response.status})`);
  const bytes = new Uint8Array(await response.arrayBuffer());
  if (!(await verify(bytes))) throw new Error(`AV3A asset ${name} checksum mismatch`);
  if (cache) {
    try {
      await cache.put(url, new Response(bytes.slice().buffer, {
        headers: { 'Content-Type': 'application/octet-stream' },
      }));
    } catch { /* Quota/private-mode cache failures are non-fatal. */ }
  }
  return bytes;
}

async function instantiateWasm(wasmUrl, signal) {
  const response = await fetch(wasmUrl, { credentials: 'omit', redirect: 'error', signal });
  if (!response.ok) throw new Error(`Failed to load AV3A WASM (HTTP ${response.status})`);
  if (typeof WebAssembly.instantiateStreaming === 'function' &&
      (response.headers.get('Content-Type') || '').includes('application/wasm')) {
    try {
      const { instance } = await WebAssembly.instantiateStreaming(response.clone());
      return instance;
    } catch { /* Fall through to arrayBuffer instantiation. */ }
  }
  const buffer = await response.arrayBuffer();
  const { instance } = await WebAssembly.instantiate(buffer);
  return instance;
}

export async function loadAv3aWasm(wasmUrl, { apiBase, assetManifest = [], signal } = {}) {
  const instance = await instantiateWasm(wasmUrl, signal);
  const ex = instance.exports;
  const manifestMap = new Map((assetManifest || []).map(item => [item.name, item.sha256 || '']));

  const readError = () => {
    const ptr = ex.av3a_wasm_last_error_ptr();
    const len = ex.av3a_wasm_last_error_len();
    return new TextDecoder().decode(new Uint8Array(ex.memory.buffer, ptr, len));
  };

  const assets = await Promise.all(
    ASSET_NAMES.map(name => fetchAssetBytes(apiBase, name, manifestMap.get(name) || '', signal)),
  );
  const ptrs = assets.map((bytes) => {
    const ptr = ex.av3a_wasm_alloc(bytes.length);
    if (!ptr) throw new Error('Out of WASM memory allocating AV3A asset');
    new Uint8Array(ex.memory.buffer, ptr, bytes.length).set(bytes);
    return [ptr, bytes.length];
  });
  try {
    const rc = ex.av3a_wasm_init_assets(
      ptrs[0][0], ptrs[0][1],
      ptrs[1][0], ptrs[1][1],
      ptrs[2][0], ptrs[2][1],
      ptrs[3][0], ptrs[3][1],
    );
    if (rc !== 0) throw new Error(readError() || 'AV3A asset initialization failed');
  } finally {
    for (const [ptr, len] of ptrs) ex.av3a_wasm_dealloc(ptr, len);
  }

  return {
    createDecoder(renderMode = 'binaural') {
      const handle = ex.av3a_wasm_decoder_create(renderMode === 'stereo' ? 0 : 1);
      if (!handle) throw new Error(readError() || 'AV3A decoder creation failed');
      return {
        reset() {
          if (ex.av3a_wasm_decoder_reset(handle) !== 0) throw new Error(readError() || 'AV3A reset failed');
        },
        decodeFrame(frameBytes) {
          const ptr = ex.av3a_wasm_alloc(frameBytes.length);
          if (!ptr) throw new Error('Out of WASM memory allocating AV3A frame');
          new Uint8Array(ex.memory.buffer, ptr, frameBytes.length).set(frameBytes);
          let outSamples;
          try {
            outSamples = ex.av3a_wasm_decoder_decode_frame(handle, ptr, frameBytes.length);
          } finally {
            ex.av3a_wasm_dealloc(ptr, frameBytes.length);
          }
          if (outSamples < 0) throw new Error(readError() || 'AV3A frame decode failed');
          const pcmPtr = ex.av3a_wasm_decoder_pcm_ptr(handle);
          const samples = new Float32Array(ex.memory.buffer, pcmPtr, outSamples).slice();
          return {
            samples,
            sampleRate: ex.av3a_wasm_decoder_sample_rate(handle),
            inputChannels: ex.av3a_wasm_decoder_input_channels(handle),
            warmupFrames: ex.av3a_wasm_decoder_warmup_frames(handle),
          };
        },
        destroy() {
          ex.av3a_wasm_decoder_destroy(handle);
        },
      };
    },
  };
}
