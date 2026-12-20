#!/usr/bin/env node
/** Validate av3a_wasm.wasm ABI, asset initialization, and optional real-stream RTF benchmark. */
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { performance } from 'node:perf_hooks';

const [wasmPath, assetDir, samplePath, modeArg = 'binaural'] = process.argv.slice(2);
if (!wasmPath) {
  console.error('Usage: smoke-and-bench.mjs <av3a_wasm.wasm> [assetDir] [sample.m4a] [binaural|stereo]');
  process.exit(2);
}

const REQUIRED_EXPORTS = [
  'memory',
  'av3a_wasm_alloc',
  'av3a_wasm_dealloc',
  'av3a_wasm_last_error_ptr',
  'av3a_wasm_last_error_len',
  'av3a_wasm_init_assets',
  'av3a_wasm_decoder_create',
  'av3a_wasm_decoder_destroy',
  'av3a_wasm_decoder_reset',
  'av3a_wasm_decoder_decode_frame',
  'av3a_wasm_decoder_pcm_ptr',
  'av3a_wasm_decoder_pcm_len',
  'av3a_wasm_decoder_sample_rate',
  'av3a_wasm_decoder_input_channels',
  'av3a_wasm_decoder_warmup_frames',
];

const wasmBytes = fs.readFileSync(wasmPath);
const { instance } = await WebAssembly.instantiate(wasmBytes);
const ex = instance.exports;
for (const name of REQUIRED_EXPORTS) {
  assert.ok(ex[name], `Missing WASM export: ${name}`);
}

const readError = () => {
  const ptr = ex.av3a_wasm_last_error_ptr();
  const len = ex.av3a_wasm_last_error_len();
  return Buffer.from(ex.memory.buffer, ptr, len).toString('utf8');
};

// Before assets are loaded, decoder creation must refuse safely.
assert.equal(ex.av3a_wasm_decoder_create(1), 0);
assert.match(readError(), /assets/i);

if (!assetDir) {
  console.log(`WASM exports OK (${wasmBytes.length} bytes); assetDir skipped`);
  process.exit(0);
}

const ASSET_NAMES = [
  'avs3a_hyper_model.bin',
  'avs3a_fd_tables.bin',
  'avs3a_mcr_rotations.bin',
  'avs3a_hoa_spatial_tables.bin',
];
const allocCopy = (buf) => {
  const ptr = ex.av3a_wasm_alloc(buf.length);
  assert.ok(ptr !== 0);
  new Uint8Array(ex.memory.buffer, ptr, buf.length).set(buf);
  return [ptr, buf.length];
};

const ptrs = ASSET_NAMES.map(name => allocCopy(fs.readFileSync(path.join(assetDir, name))));
try {
  const rc = ex.av3a_wasm_init_assets(
    ptrs[0][0], ptrs[0][1],
    ptrs[1][0], ptrs[1][1],
    ptrs[2][0], ptrs[2][1],
    ptrs[3][0], ptrs[3][1],
  );
  assert.equal(rc, 0, `av3a_wasm_init_assets failed: ${readError()}`);
} finally {
  for (const [ptr, len] of ptrs) ex.av3a_wasm_dealloc(ptr, len);
}

const renderMode = modeArg === 'stereo' ? 0 : 1;
const dec = ex.av3a_wasm_decoder_create(renderMode);
assert.ok(dec !== 0, `decoder_create failed: ${readError()}`);

if (!samplePath) {
  ex.av3a_wasm_decoder_destroy(dec);
  console.log(`WASM exports + asset initialization OK (${wasmBytes.length} bytes)`);
  process.exit(0);
}

const { parseClassicMp4Track, loadMoovBox } = await import(
  new URL('../../../web/vendor/av3a-v0.1.0/mp4-stbl.js', import.meta.url)
);
const fileBuf = new Uint8Array(fs.readFileSync(samplePath));
const moov = await loadMoovBox(fileBuf, fileBuf.length, async (s, e) => fileBuf.subarray(s, e + 1));
const track = parseClassicMp4Track(moov, 'av3a');
const maxFrames = Math.min(track.samples.length, 60);

let totalAudioSec = 0;
let totalMs = 0;
let sumSq = 0;
let totalSamples = 0;
let sampleRate = 0;
let inputChannels = 0;

for (let i = 0; i < maxFrames; i++) {
  const s = track.samples[i];
  if (s.offset + s.size > fileBuf.length) break;
  const frameBytes = fileBuf.subarray(s.offset, s.offset + s.size);
  const inPtr = ex.av3a_wasm_alloc(frameBytes.length);
  new Uint8Array(ex.memory.buffer, inPtr, frameBytes.length).set(frameBytes);
  const t0 = performance.now();
  const outSamples = ex.av3a_wasm_decoder_decode_frame(dec, inPtr, frameBytes.length);
  const dt = performance.now() - t0;
  ex.av3a_wasm_dealloc(inPtr, frameBytes.length);
  assert.ok(outSamples > 0, `decode failed at frame ${i}: ${readError()}`);
  totalMs += dt;
  sampleRate = ex.av3a_wasm_decoder_sample_rate(dec);
  inputChannels = ex.av3a_wasm_decoder_input_channels(dec);
  const pcmPtr = ex.av3a_wasm_decoder_pcm_ptr(dec);
  const pcm = new Float32Array(ex.memory.buffer, pcmPtr, outSamples);
  for (let k = 0; k < pcm.length; k++) {
    assert.ok(Number.isFinite(pcm[k]), `non-finite sample at frame ${i}`);
    assert.ok(Math.abs(pcm[k]) <= 1.05, `sample out of range at frame ${i}: ${pcm[k]}`);
    sumSq += pcm[k] * pcm[k];
  }
  totalSamples += pcm.length;
  totalAudioSec += (pcm.length / 2) / sampleRate;
}

const rms = Math.sqrt(sumSq / Math.max(1, totalSamples));
const rtf = (totalAudioSec * 1000) / Math.max(0.01, totalMs);
assert.ok(rms > 1e-4, `Decoded PCM looks silent: rms=${rms}`);
ex.av3a_wasm_decoder_destroy(dec);

console.log(JSON.stringify({
  mode: modeArg,
  wasmBytes: wasmBytes.length,
  sampleRate,
  inputChannels,
  frames: maxFrames,
  audioSec: Number(totalAudioSec.toFixed(3)),
  decodeMs: Number(totalMs.toFixed(2)),
  rtf: Number(rtf.toFixed(2)),
  rms: Number(rms.toFixed(5)),
}));
