#!/usr/bin/env node
/** Exercise Web spatial audio capability gating (OpenJOC / AV3A) and classic MP4 stbl parsing. */
import assert from 'node:assert/strict';
import fs from 'node:fs';

function memoryStorage() {
  const store = new Map();
  return {
    getItem: key => (store.has(key) ? store.get(key) : null),
    setItem: (key, val) => store.set(String(key), String(val)),
    removeItem: key => store.delete(key),
    clear: () => store.clear(),
  };
}

let mockEc3Support = '';
globalThis.localStorage = memoryStorage();
globalThis.sessionStorage = memoryStorage();
globalThis.location = { protocol: 'https:', hostname: 'music.20110208.xyz', origin: 'https://music.20110208.xyz' };
globalThis.window = {
  isSecureContext: true,
  WebAssembly: globalThis.WebAssembly,
  Worker: class DummyWorker {},
  AudioWorkletNode: class DummyWorkletNode {},
  AudioContext: class DummyAudioContext { get audioWorklet() { return {}; } },
  dispatchEvent: () => true,
  addEventListener: () => {},
  removeEventListener: () => {},
};
globalThis.AudioContext = globalThis.window.AudioContext;
globalThis.AudioWorkletNode = globalThis.window.AudioWorkletNode;
globalThis.Worker = globalThis.window.Worker;
globalThis.CustomEvent = class CustomEvent {
  constructor(type, init = {}) {
    this.type = type;
    this.detail = init.detail;
  }
};
globalThis.Audio = class Audio {
  canPlayType(mime) {
    if (mime.includes('ec-3')) return mockEc3Support;
    if (mime.includes('opus')) return 'probably';
    return '';
  }
};

const { settings } = await import('../web/src/api.js');
const { resolveSongUrl } = await import('../web/src/songurl.js');
const { resetAv3aCapabilityCache } = await import('../web/src/av3a-audio.js');
const { network } = await import('../web/src/network.js');
const { loadMoovBox, parseClassicMp4Track } = await import('../web/vendor/av3a-v0.1.0/mp4-stbl.js');
const {
  classifyAudioOutputLabel,
  detectActiveOutputDevice,
  probeSpatialOutput,
  resolveEffectiveRenderMode,
  watchSpatialOutput,
} = await import('../web/src/spatial-output.js');

function jsonResponse(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

function buildClassicMp4Fixture(entryType = 'av3a') {
  const chunks = [];
  const box = (type, payload) => {
    const out = new Uint8Array(8 + payload.length);
    const dv = new DataView(out.buffer);
    dv.setUint32(0, out.length);
    for (let i = 0; i < 4; i++) out[4 + i] = type.charCodeAt(i);
    out.set(payload, 8);
    return out;
  };
  const concat = (arrs) => {
    const total = arrs.reduce((s, a) => s + a.length, 0);
    const out = new Uint8Array(total);
    let off = 0;
    for (const a of arrs) { out.set(a, off); off += a.length; }
    return out;
  };
  const u32 = (n) => { const b = new Uint8Array(4); new DataView(b.buffer).setUint32(0, n); return b; };

  const ftyp = box('ftyp', new TextEncoder().encode('isom\x00\x00\x02\x00isom'));
  const tkhd = box('tkhd', concat([u32(0), u32(0), u32(0), u32(1), new Uint8Array(68)]));
  const mdhd = box('mdhd', concat([u32(0), u32(0), u32(0), u32(44100), u32(2048), u32(0)]));
  const hdlr = box('hdlr', concat([u32(0), u32(0), new TextEncoder().encode('soun'), new Uint8Array(12)]));
  const entry = box(entryType, new Uint8Array(28));
  const stsd = box('stsd', concat([u32(0), u32(1), entry]));
  const stts = box('stts', concat([u32(0), u32(1), u32(2), u32(1024)]));
  const stsc = box('stsc', concat([u32(0), u32(1), u32(1), u32(2), u32(1)]));
  const stsz = box('stsz', concat([u32(0), u32(0), u32(2), u32(10), u32(12)]));
  const mdatPayload = new Uint8Array(22).fill(0x5a);
  const mdat = box('mdat', mdatPayload);

  // Measure moov size first with dummy stco, then rewrite mdat offset.
  const makeMoov = (offset) => {
    const stco = box('stco', concat([u32(0), u32(1), u32(offset)]));
    const stbl = box('stbl', concat([stsd, stts, stsc, stsz, stco]));
    const minf = box('minf', stbl);
    const mdia = box('mdia', concat([mdhd, hdlr, minf]));
    const trak = box('trak', concat([tkhd, mdia]));
    return box('moov', trak);
  };
  const moovSize = makeMoov(0).length;
  const mdatDataOffset = ftyp.length + moovSize + 8;
  return concat([ftyp, makeMoov(mdatDataOffset), mdat]);
}

async function testRouting() {
  const BASE = 'https://music.20110208.xyz/cm';
  localStorage.clear();
  sessionStorage.clear();
  localStorage.setItem('cm.base', BASE);
  localStorage.setItem('cm.token', 'cm_session_token_fixture');
  network.provider = 'currentmusic';

  const queries = [];
  let scenario = {};
  globalThis.fetch = async (url) => {
    const u = new URL(url);
    queries.push(u.pathname + u.search);
    if (u.pathname === '/cm/spatial/av3a/capabilities') {
      return jsonResponse({
        enabled: scenario.av3aEnabled ?? true,
        version: '0.1.0',
        assets: [{ name: 'avs3a_hyper_model.bin', size: 79930, sha256: 'ab'.repeat(32) }],
      });
    }
    if (u.pathname === '/cm/ncm/song/url') {
      return jsonResponse({
        url: 'https://cdn.example.test/track.m4a',
        level: scenario.returnedLevel || 'dolby',
        type: scenario.returnedType || 'm4a',
      });
    }
    throw new Error('Unexpected URL: ' + u.pathname);
  };

  const track = { ncm_id: 2060083093, name: 'Test Spatial', artists: 'Tester', duration: 200000 };

  // 1. Standard stereo-first `auto`: omits supportsDolby=1 and passes supportsVivid=0 by default.
  mockEc3Support = '';
  settings.spatialWeb = true;
  resetAv3aCapabilityCache();
  queries.length = 0;
  scenario = { av3aEnabled: true, returnedLevel: 'jymaster', returnedType: 'flac' };
  let res = await resolveSongUrl(track, 'auto');
  assert.equal(res.level, 'jymaster');
  assert.equal(res.decoder, undefined);
  assert.ok(queries.some(q => !q.includes('supportsDolby=1') && q.includes('supportsVivid=0')));
  assert.ok(!queries.some(q => q.includes('/spatial/av3a/capabilities')));

  // 2. Explicit `dolby` requests route to OpenJOC for non-native browsers when spatialWeb=true.
  queries.length = 0;
  scenario = { av3aEnabled: true, returnedLevel: 'dolby', returnedType: 'm4a' };
  res = await resolveSongUrl(track, 'dolby');
  assert.equal(res.decoder, 'openjoc');
  assert.equal(res.binaural, true);

  // Explicit `dolby` on an MP3 fallback never attaches OpenJOC.
  scenario = { av3aEnabled: true, returnedLevel: 'exhigh', returnedType: 'mp3' };
  res = await resolveSongUrl(track, 'dolby');
  assert.equal(res.decoder, undefined);
  assert.equal(res.binaural, undefined);

  // Native EC-3 browser stays on native passthrough for explicit `dolby`.
  mockEc3Support = 'probably';
  scenario = { av3aEnabled: true, returnedLevel: 'dolby', returnedType: 'm4a' };
  res = await resolveSongUrl(track, 'dolby');
  assert.equal(res.decoder, undefined);
  assert.equal(res.binaural, undefined);

  // Non-native browser with spatialWeb=false rejects explicit `dolby`.
  mockEc3Support = '';
  settings.spatialWeb = false;
  await assert.rejects(() => resolveSongUrl(track, 'dolby', undefined, { noFallback: true }), /杜比/);

  // 3. Explicit `vivid` requests use AV3A only for AV3A/M4A/MP4 containers, not MP3/FLAC fallbacks.
  settings.spatialWeb = true;
  resetAv3aCapabilityCache();
  scenario = { av3aEnabled: true, returnedLevel: 'vivid', returnedType: 'av3a' };
  res = await resolveSongUrl(track, 'vivid');
  assert.equal(res.decoder, 'av3a');
  assert.equal(res.av3a, true);
  assert.equal(res.av3aAssets?.[0]?.name, 'avs3a_hyper_model.bin');

  scenario = { av3aEnabled: true, returnedLevel: 'vivid', returnedType: 'mp3' };
  res = await resolveSongUrl(track, 'vivid');
  assert.equal(res.decoder, undefined);
  assert.equal(res.av3a, undefined);

  // Server lacking AV3A assets or spatialWeb=false rejects explicit `vivid`.
  resetAv3aCapabilityCache();
  scenario = { av3aEnabled: false, returnedLevel: 'jymaster' };
  await assert.rejects(() => resolveSongUrl(track, 'vivid', undefined, { noFallback: true }), /臻音全景声/);

  settings.spatialWeb = false;
  resetAv3aCapabilityCache();
  await assert.rejects(() => resolveSongUrl(track, 'vivid', undefined, { noFallback: true }), /臻音全景声/);
}

async function testMp4Stbl() {
  for (const codec of ['ec-3', 'av3a']) {
    const file = buildClassicMp4Fixture(codec);
    const moov = await loadMoovBox(file.subarray(0, 64), file.length, async (s, e) => file.subarray(s, e + 1));
    const parsed = parseClassicMp4Track(moov, codec);
    assert.equal(parsed.timescale, 44100);
    assert.equal(parsed.totalDurationSamples, 2048);
    assert.equal(parsed.samples.length, 2);
    assert.deepEqual(parsed.samples[0].size, 10);
    assert.deepEqual(parsed.samples[1].size, 12);
    assert.equal(parsed.samples[1].offset, parsed.samples[0].offset + 10);
    assert.equal(parsed.samples[1].ptsSamples, 1024);
  }
}

async function testSettingsNavigation() {
  const src = fs.readFileSync(new URL('../web/src/settings-navigation.js', import.meta.url), 'utf8');
  for (const id of ['spatialWeb', 'spatialRender']) {
    assert.ok(src.includes(`'${id}'`), `settings-navigation CATEGORIES missing ${id}`);
    assert.ok(src.includes(`${id}:`), `settings-navigation ALIASES missing ${id}`);
  }
  const uiSrc = fs.readFileSync(new URL('../web/src/ui.js', import.meta.url), 'utf8');
  const tiersMatch = uiSrc.match(/export const QUALITY_TIERS = \[[\s\S]*?\];/);
  assert.ok(tiersMatch, 'QUALITY_TIERS missing');
  for (const key of ['auto', 'jymaster', 'hires', 'jyeffect', 'lossless', 'exhigh', 'standard', 'vivid', 'dolby', 'sky']) {
    assert.ok(tiersMatch[0].includes(`key: '${key}'`), `QUALITY_TIERS missing ${key}`);
  }
  assert.ok(tiersMatch[0].includes("group: 'stereo'") && tiersMatch[0].includes("group: 'spatial'"), 'QUALITY_TIERS missing groups');
  assert.ok(tiersMatch[0].indexOf("key: 'hires'") < tiersMatch[0].indexOf("key: 'jyeffect'"), 'hires should precede jyeffect');
}

async function testOutputDetection() {
  // 1. Label classification
  assert.equal(classifyAudioOutputLabel('AirPods Pro'), 'binaural');
  assert.equal(classifyAudioOutputLabel('Default - WH-1000XM5 Stereo'), 'binaural');
  assert.equal(classifyAudioOutputLabel('默认 - 华为蓝牙耳机'), 'binaural');
  assert.equal(classifyAudioOutputLabel('Headphones (Realtek High Definition Audio)'), 'binaural');
  assert.equal(classifyAudioOutputLabel('MacBook Pro Speakers'), 'stereo');
  assert.equal(classifyAudioOutputLabel('Default - Speakers (Realtek(R) Audio)'), 'stereo');
  assert.equal(classifyAudioOutputLabel('默认 - 蓝牙音箱 Marshall'), 'stereo');
  assert.equal(classifyAudioOutputLabel('Bluetooth Speaker'), 'stereo');
  assert.equal(classifyAudioOutputLabel('DELL U2720Q HDMI Display Audio'), 'stereo');
  assert.equal(classifyAudioOutputLabel('内置扬声器'), 'stereo');
  assert.equal(classifyAudioOutputLabel(''), null);
  assert.equal(classifyAudioOutputLabel('Realtek(R) Audio'), null);

  // 2. Chromium default + groupId sibling fallback
  const winSpeakers = detectActiveOutputDevice([
    { kind: 'audiooutput', deviceId: 'default', groupId: 'g1', label: 'Default - Realtek(R) Audio' },
    { kind: 'audiooutput', deviceId: 'hw1', groupId: 'g1', label: 'Speakers (Realtek(R) Audio)' },
    { kind: 'audiooutput', deviceId: 'hw2', groupId: 'g2', label: 'Headphones (AirPods)' },
  ]);
  assert.equal(winSpeakers.mode, 'stereo');
  assert.equal(winSpeakers.detected, 'stereo');
  assert.equal(winSpeakers.labelsAvailable, true);

  // 3. Privacy-hidden labels fall back safely to unknown + binaural default
  const hidden = detectActiveOutputDevice([
    { kind: 'audiooutput', deviceId: 'default', groupId: '', label: '' },
  ]);
  assert.equal(hidden.labelsAvailable, false);
  assert.equal(hidden.detected, 'unknown');
  assert.equal(hidden.mode, 'binaural');

  // 4. List without `default` (e.g. Firefox / Safari)
  const safariList = detectActiveOutputDevice([
    { kind: 'audiooutput', deviceId: 'out-1', groupId: 'g3', label: 'Built-in Output' },
  ]);
  assert.equal(safariList.mode, 'stereo');
  assert.equal(safariList.detected, 'stereo');

  // 5. settings.spatialRender persistence & defaults
  localStorage.removeItem('cm.spatialRender');
  assert.equal(settings.spatialRender, 'auto');
  settings.spatialRender = 'binaural';
  assert.equal(settings.spatialRender, 'binaural');
  settings.spatialRender = 'stereo';
  assert.equal(settings.spatialRender, 'stereo');
  settings.spatialRender = 'auto';
  assert.equal(settings.spatialRender, 'auto');

  // 6. watchSpatialOutput reacts to mocked devicechange events
  let devices = [
    { kind: 'audiooutput', deviceId: 'default', groupId: 'g1', label: 'Default - AirPods Pro' },
  ];
  const listeners = new Set();
  const prevNavDesc = Object.getOwnPropertyDescriptor(globalThis, 'navigator');
  Object.defineProperty(globalThis, 'navigator', {
    configurable: true,
    value: {
      mediaDevices: {
        enumerateDevices: async () => devices,
        addEventListener: (type, fn) => { if (type === 'devicechange') listeners.add(fn); },
        removeEventListener: (type, fn) => { if (type === 'devicechange') listeners.delete(fn); },
      },
    },
  });
  try {
    await probeSpatialOutput();
    assert.equal(resolveEffectiveRenderMode('auto'), 'binaural');
    const seen = [];
    const unwatch = watchSpatialOutput(s => seen.push(s.mode));
    devices = [
      { kind: 'audiooutput', deviceId: 'default', groupId: 'g2', label: 'Default - MacBook Pro Speakers' },
    ];
    for (const fn of listeners) fn();
    await new Promise(resolve => setTimeout(resolve, 320));
    unwatch();
    assert.deepEqual(seen, ['stereo']);
    assert.equal(resolveEffectiveRenderMode('auto'), 'stereo');
    assert.equal(resolveEffectiveRenderMode('binaural'), 'binaural');
  } finally {
    if (prevNavDesc) Object.defineProperty(globalThis, 'navigator', prevNavDesc);
    else delete globalThis.navigator;
  }
}

await testRouting();
await testMp4Stbl();
await testSettingsNavigation();
await testOutputDetection();
console.log('Web spatial routing & MP4 stbl tests: OK');
