// Web-only playback of NetEase Audio Vivid (AV3A) tracks via avs3a-rust WASM + Worker + AudioWorklet.
import { call, settings } from './api.js';
import { SpatialWorkletAudio, supportsBinauralAudio, supportsWasmSimd } from './binaural-audio.js';
import { probeSpatialOutput, resolveEffectiveRenderMode, watchSpatialOutput } from './spatial-output.js';

const AV3A_ASSETS_PATH = 'av3a-v0.1.0/';
const CAP_OK_TTL = 5 * 60 * 1000;
const CAP_FAIL_TTL = 60 * 1000;
const PROBE_BUDGET_MS = 150;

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
    const initialMode = resolveEffectiveRenderMode(settings.spatialRender);
    super({
      assets: AV3A_ASSETS_PATH,
      workerFile: 'worker.js?v=2',
      processorName: 'cm-av3a-output',
      sampleRate: info.sr || 44100,
      timeoutMs: 35000,
      openPayload: {
        apiBase: settings.base,
        renderMode: initialMode,
        assetManifest: info.av3aAssets || capabilityCache.data?.assets || [],
      },
    });
    this.renderMode = initialMode;
    this._unwatchOutput = watchSpatialOutput(state => {
      if (settings.spatialRender === 'auto') {
        this.setRenderMode(state.mode, { auto: true, label: state.label });
      }
    });
  }

  async prepare(url, position = 0) {
    if (settings.spatialRender === 'auto') {
      try {
        await Promise.race([
          probeSpatialOutput(),
          new Promise(resolve => setTimeout(resolve, PROBE_BUDGET_MS)),
        ]);
      } catch { /* Probe failures fall back to cached or default binaural mode. */ }
      if (!this.disposed && !this.error) {
        const mode = resolveEffectiveRenderMode('auto');
        this.renderMode = mode;
        this.openPayload.renderMode = mode;
      }
    }
    return super.prepare(url, position);
  }

  setRenderMode(mode, { auto = false, label = '' } = {}) {
    const nextMode = mode === 'stereo' ? 'stereo' : 'binaural';
    if (this.disposed || this.error || this.renderMode === nextMode) return false;
    this.renderMode = nextMode;
    this.openPayload.renderMode = nextMode;
    if (!this.worker || !this.readyState) return false;
    this.reset(this.currentTime || 0, 'mode');
    this.dispatchEvent(new CustomEvent('spatialrendermode', {
      detail: { mode: nextMode, auto, label },
    }));
    return true;
  }

  syncRenderMode() {
    return this.setRenderMode(resolveEffectiveRenderMode(settings.spatialRender));
  }

  dispose() {
    this._unwatchOutput?.();
    this._unwatchOutput = null;
    super.dispose();
  }
}
