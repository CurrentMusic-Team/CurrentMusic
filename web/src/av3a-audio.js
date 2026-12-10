// Web-only playback of NetEase Audio Vivid (AV3A) tracks via avs3a-rust WASM + Worker + AudioWorklet.
import { call, settings } from './api.js';
import { SpatialWorkletAudio, supportsBinauralAudio, supportsWasmSimd } from './binaural-audio.js';

const AV3A_ASSETS_PATH = 'av3a-v0.1.0/';
const CAP_OK_TTL = 5 * 60 * 1000;
const CAP_FAIL_TTL = 60 * 1000;

let capabilityCache = { base: '', at: 0, ok: false, data: null };

export function supportsAv3aAudio() {
  return settings.spatialWeb && supportsBinauralAudio() && supportsWasmSimd();
}

export async function av3aCapabilities({ force = false } = {}) {
  const base = settings.base;
  if (!base) return null;
  const now = Date.now();
  if (!force && capabilityCache.base === base) {
    const ttl = capabilityCache.ok ? CAP_OK_TTL : CAP_FAIL_TTL;
    if (now - capabilityCache.at < ttl) return capabilityCache.data;
  }
  try {
    const data = await call('GET', '/spatial/av3a/capabilities', { base, auth: false, redirect: 'error' });
    if (settings.base === base) capabilityCache = { base, at: now, ok: true, data };
    return data;
  } catch {
    if (settings.base === base) capabilityCache = { base, at: now, ok: false, data: null };
    return null;
  }
}

export function resetAv3aCapabilityCache() {
  capabilityCache = { base: '', at: 0, ok: false, data: null };
}

export class Av3aAudio extends SpatialWorkletAudio {
  constructor(info = {}) {
    super({
      assets: AV3A_ASSETS_PATH,
      processorName: 'cm-av3a-output',
      sampleRate: info.sr || 44100,
      timeoutMs: 35000,
      openPayload: {
        apiBase: settings.base,
        renderMode: settings.spatialRender,
        assetManifest: info.av3aAssets || capabilityCache.data?.assets || [],
      },
    });
  }
}
