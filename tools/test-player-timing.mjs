// node tools/test-player-timing.mjs (Node 22)
import assert from 'node:assert/strict';
import { LyricsClock, SweepCursor, groupSweeps, lyricWords, timedLyrics } from '../web/src/lyric-timeline.js';
import { GLOW_DEFAULTS } from '../web/src/glow-preferences.js';
import { GlowEnvelope } from '../web/src/glow-envelope.js';
import { monetGlowPalette } from '../web/src/glow-monet.js';
import {
  DEFAULT_MONET_SEED,
  extractMonetSeedFromRgba,
  monetColorRoleTriplets,
  monetCoverPalette,
} from '../web/src/monet.js';
import { Hct, argbFromHex, differenceDegrees } from '../web/node_modules/@material/material-color-utilities/index.js';

// api.js installs one browser bridge hook at module scope. Only the pure
// cross-match helpers are exercised here; no network or storage is touched.
globalThis.window = { NativeApi: undefined };
const { crossMatchScore, lyricBodiesMatch, mergeCrossLyrics } = await import('../web/src/lyric-match.js');

const clock = new LyricsClock();
let source = 1000, samples = 0;
const read = () => { samples++; return source; };
assert.equal(clock.read(0, read), 1000);
assert.equal(clock.read(0, read), 1000);
assert.equal(samples, 1);
for (let i = 1; i <= 60; i++) assert.equal(clock.read(i * 10, read), 1000 + Math.min(500, i * 10));
source = 1480;
const corrected = clock.read(650, read);
assert(corrected > 1500 && corrected < 1550);
source = 100;
clock.reset();
assert.equal(clock.read(651, read), source);
assert.equal(clock.read(670, read, 2), source);
assert.equal(clock.read(690, read, 2), 140);

const words = [
  { start: 100, end: 500, text: '跨行' },
  { start: 400, end: 600, text: '并' },
  { start: 800, end: 1000, text: '停' },
];
assert.deepEqual(lyricWords({ txt: '跨行并停', words }, 1500, false), words);

// OpenCT PlayerLyrics sanitizes repeated onsets, point axes and estimates.
assert.deepEqual(lyricWords({
  t: 100, txt: '跨行并停',
  words: [
    { start: 100, end: 300, text: '跨' },
    { start: 100, end: 450, text: '行' },
    { start: 450, end: 600, text: '并' },
    { start: 800, end: 1000, text: '停' },
  ],
}, 2000, false), [
  { start: 100, end: 450, text: '跨行' },
  { start: 450, end: 600, text: '并' },
  { start: 800, end: 1000, text: '停' },
]);
assert.deepEqual(lyricWords({ t: 500, txt: '甲乙丙', w: [[100, '甲'], [500, '乙'], [600, '丙']] }, 2000, false), [
  { start: 500, end: 600, text: '甲乙' },
  { start: 600, end: 2000, text: '丙' },
]);
const estimate = lyricWords({ t: 0, txt: 'AB 中文' }, 5000, true);
assert.deepEqual(estimate.map(word => word.text), ['AB', ' ', '中', '文']);
assert(estimate.every((word, i) => word.start >= 0 && word.end > word.start &&
  (!i || word.start > estimate[i - 1].start)));
assert(estimate.at(-1).end >= 4999);

const normalized = timedLyrics({ wordLevel: false, lines: [
  { t: 2000, txt: '第二句' }, { t: 500, txt: '第一句' }, { t: 500, txt: '第一句' },
  { t: -1, txt: '无效时间' }, { t: 1000, txt: '   ' },
] });
assert.deepEqual(normalized.lines.map(line => line.txt), ['第一句', '第二句']);
assert.equal(normalized.wordLevel, false);
const verbatim = timedLyrics({ wordLevel: true, lines: [
  { t: 100, txt: '跨行并停', words: [
    { start: 100, end: 300, text: '跨' }, { start: 100, end: 450, text: '行' },
    { start: 450, end: 600, text: '并' }, { start: 800, end: 1000, text: '停' },
  ] },
  { t: 1200, txt: '副歌', wSynth: true, w: [[1200, '副'], [1250, '歌']] },
] });
assert.equal(verbatim.wordLevel, true);
assert.equal(verbatim.lines[0].words[0].text, '跨行');
assert.deepEqual(verbatim.lines[1].words, []);
assert.equal(verbatim.lines[1].wSynth, undefined);
assert.equal(timedLyrics({ wordLevel: true, instrumental: true, lines: [
  { t: 0, txt: '不应逐字', w: [[0, '不'], [100, '应'], [200, '逐'], [300, '字']] },
] }).wordLevel, false);

assert(crossMatchScore({ name: 'secret base ~君がくれたもの~', artists: 'ZONE', duration: 295659 },
  { name: 'secret base ～君がくれたもの～', artists: 'ZONE', duration: 296000 }) > .65);
assert.equal(crossMatchScore({ name: '同名', artists: '甲', duration: 1000 },
  { name: '同名', artists: '乙', duration: 1000 }), -1);
assert.equal(crossMatchScore({ name: '同名', artists: '甲', duration: 1000 },
  { name: '同名', artists: '甲', duration: 9000 }), -1);
const reference = { lines: [
  { t: 0, txt: '第一句歌词' }, { t: 1000, txt: '第二句歌词' },
  { t: 2000, txt: '第三句歌词' }, { t: 3000, txt: '第四句歌词' },
] };
assert(lyricBodiesMatch(reference, reference));
assert(!lyricBodiesMatch(reference, { lines: [
  { t: 0, txt: '毫不相关' }, { t: 1000, txt: '完全不同' },
  { t: 2000, txt: '没有一句相同' }, { t: 3000, txt: '仍然无法匹配' },
] }));
const merged = mergeCrossLyrics({ lines: [
  { t: 0, txt: '第一句歌词', trans: 'first' }, { t: 1000, txt: '第二句歌词', trans: 'second' },
] }, { lines: [
  { t: 20, txt: '第一句歌词', words: [{ start: 20, end: 500, text: '第一句歌词' }] },
  { t: 1010, txt: '第二句歌词', words: [{ start: 1010, end: 1500, text: '第二句歌词' }] },
] });
assert.equal(merged.crossMatched, true);
assert.deepEqual(merged.lines.map(line => line.trans), ['first', 'second']);
assert.deepEqual(lyricWords({ txt: '不匹配', words }, 1500, false), []);
const parts = [
  [{ left: 70, right: 100, top: 0, bottom: 20 }, { left: 0, right: 10, top: 20, bottom: 40 }],
  [{ left: 10, right: 20, top: 20, bottom: 40 }],
  [{ left: 20, right: 30, top: 20, bottom: 40 }],
];
const groups = groupSweeps(words, start => parts[start ? start - 1 : 0]);
assert.equal(groups.length, 3);
assert.equal(groups[0].end, 400, 'three quarters of the word fit on the first row');
const [, wrapped, overlap] = groups.map(g => new SweepCursor(g.segments, 0));
assert.equal(wrapped.center(450), 5);
assert.equal(overlap.center(450), 12.5);
assert.equal(overlap.center(700), 20);
assert.equal(overlap.center(1000), 30);
assert.equal(overlap.center(500), 15, 'backward seek');
const rtl = new SweepCursor([{ start: 20, end: 100, from: 80, to: 0 }], 4);
assert.equal(rtl.center(0), 84);
assert.equal(rtl.center(60), 40);
assert.equal(rtl.center(100), -4);

for (const rate of [44100, 48000, 96000]) {
  const e = new GlowEnvelope(1024, rate);
  const wave = { minDb: -110, maxDb: -10 };
  for (const hz of [90, 440, 1500]) e.bytes[Math.round(2048 * hz / rate)] = 225;
  for (let frame = 0; frame < 12; frame++) e.spectrum(wave, 1 / 60);
  assert(e.luma > .02 && e.vocal > 0 && e.beat > 0);
  for (let i = 0; i < 48; i++) assert(Number.isFinite(e.radius(i)));
  assert(e.waves.some(w => w.progress > 0));
  assert(Math.abs(e.radius(8) - (.30 + (e.radius(8, 1) - .30) / 2)) < 1e-8);
  const instrumental = new GlowEnvelope(1024, rate);
  instrumental.bytes.set(e.bytes);
  const options = { ...GLOW_DEFAULTS, vocalBoost: 0 };
  for (let frame = 0; frame < 12; frame++) instrumental.spectrum(wave, 1 / 60, options, 2);
  assert.equal(instrumental.vocal, 0);
  assert.equal(instrumental.phase, e.phase * 2);
  e.bytes.fill(0);
  for (let frame = 0; frame < 120; frame++) e.spectrum(wave, 1 / 60);
  assert(e.luma < .002 && e.vocal < .002 && e.pulse < .002);

  const paused = new GlowEnvelope(1024, rate);
  for (const hz of [90, 440, 1500]) paused.bytes[Math.round(2048 * hz / rate)] = 225;
  for (let frame = 0; frame < 12; frame++) paused.spectrum(wave, 1 / 60);
  const phase = paused.phase, orbit = paused.orbit;
  assert(paused.active > .5);
  for (let frame = 0; frame < 240; frame++) paused.spectrum(null, 1 / 60, GLOW_DEFAULTS, 1, false);
  assert(paused.settled, 'paused envelope must settle and release its glow');
  assert.equal(paused.phase, phase, 'paused glow must freeze its ring rotation');
  assert.equal(paused.orbit, orbit, 'paused glow must freeze its orbit');
  for (const hz of [90, 440, 1500]) paused.bytes[Math.round(2048 * hz / rate)] = 225;
  for (let frame = 0; frame < 12; frame++) paused.spectrum(wave, 1 / 60);
  assert(paused.active > .2 && paused.loud > 0, 'resuming must fade the glow back in');

  // High-refresh frame-rate consistency (60Hz vs 120Hz over 100ms beat window)
  const e60 = new GlowEnvelope(1024, rate);
  const e120 = new GlowEnvelope(1024, rate);
  for (const hz of [90, 440, 1500]) {
    const bin = Math.round(2048 * hz / rate);
    e60.bytes[bin] = 225;
    e120.bytes[bin] = 225;
  }
  for (let i = 0; i < 6; i++) e60.spectrum(wave, 1 / 60);
  for (let i = 0; i < 12; i++) e120.spectrum(wave, 1 / 120);
  assert(Math.abs(e120.loud - e60.loud) < .04, `120Hz loud drift (${e120.loud} vs ${e60.loud})`);
  assert(Math.abs(e120.beat - e60.beat) < .05, `120Hz beat drift (${e120.beat} vs ${e60.beat})`);
  assert(Math.abs(e120.luma - e60.luma) < .04, `120Hz luma drift (${e120.luma} vs ${e60.luma})`);
  assert(e120.waves.some(w => w.progress > 0), '120Hz must also trigger beat ripples');

  // Volume gain compensation & mute gating
  const lowVol = new GlowEnvelope(1024, rate);
  const waveGain4 = { minDb: -110, maxDb: -10, gain: 4 };
  for (const hz of [90, 440, 1500]) lowVol.bytes[Math.round(2048 * hz / rate)] = 194; // ~ -12 dB
  for (let i = 0; i < 6; i++) lowVol.spectrum(waveGain4, 1 / 60);
  assert(Math.abs(lowVol.loud - e60.loud) < .03, `gain=4 must compensate -12dB (${lowVol.loud} vs ${e60.loud})`);
  assert(Math.abs(lowVol.beat - e60.beat) < .04, `gain=4 beat match (${lowVol.beat} vs ${e60.beat})`);
  assert(lowVol.vocal > 0, 'gain=4 must preserve vocal foreground');

  const muted = new GlowEnvelope(1024, rate);
  const waveMuted = { minDb: -110, maxDb: -10, gain: 0 };
  for (const hz of [90, 440, 1500]) muted.bytes[Math.round(2048 * hz / rate)] = 225;
  for (let i = 0; i < 12; i++) muted.spectrum(waveMuted, 1 / 60);
  assert.equal(muted.loud, 0);
  assert.equal(muted.beat, 0);
  assert(!muted.waves.some(w => w.progress > 0));

  // resetVocal() clears foreground history and inner vocal state without zeroing outer glow
  lowVol.resetVocal();
  assert.equal(lowVol.foreground.count, 0);
  assert.equal(lowVol.vocalEnergy, 0);
  assert.equal(lowVol.vocalPresence, 0);
  assert.equal(lowVol.vocalPulse, 0);
  assert(lowVol.active > 0 && lowVol.luma > 0 && lowVol.loud > 0);

  // Independent vocal inner ring: stereo center vs hard-panned accompaniment
  const centered = new GlowEnvelope(1024, rate);
  const panned = new GlowEnvelope(1024, rate);
  const stereoSide = new Uint8Array(1024);
  for (const hz of [440, 1500, 2400]) {
    const bin = Math.round(2048 * hz / rate);
    centered.bytes[bin] = 225;
    panned.bytes[bin] = 225;
    stereoSide[bin] = 225;
  }
  // Seed a tiny non-zero side harmonic on centered so the stream is detected as stereo
  const centeredSide = new Uint8Array(1024);
  centeredSide[Math.round(2048 * 7000 / rate)] = 190;
  // Side energy in 120..4600 Hz triggers stereo mode with clean centered vocals
  const sideRefBin = Math.round(2048 * 3900 / rate);
  centeredSide[sideRefBin] = 110;
  const waveCentered = { minDb: -110, maxDb: -10, readSide: u8 => { u8.set(centeredSide); return true; } };
  const wavePanned = { minDb: -110, maxDb: -10, readSide: u8 => { u8.set(stereoSide); return true; } };
  for (let i = 0; i < 18; i++) {
    centered.spectrum(waveCentered, 1 / 60);
    panned.spectrum(wavePanned, 1 / 60);
  }
  assert(centered.vocalEnergy > panned.vocalEnergy * 3, `center vs panned (${centered.vocalEnergy} vs ${panned.vocalEnergy})`);
  assert(centered.vocalPresence > .4, `centered vocalPresence (${centered.vocalPresence})`);
  assert(panned.vocalEnergy < .01 && panned.vocalPresence === 0,
    `panned rejection (${panned.vocalEnergy}, ${panned.vocalPresence})`);
  for (let i = 0; i < 48; i++) {
    const rHalf = centered.innerRadius(i, .5), rFull = centered.innerRadius(i, 1);
    assert(Number.isFinite(rHalf) && rHalf >= .105 && rHalf <= .36);
    assert(Number.isFinite(rFull) && rFull >= .105 && rFull <= .36);
  }

  // Outer/inner decoupling: kick + hard-panned instruments expand outer ring without waking inner ring
  const instStereo = new GlowEnvelope(1024, rate);
  const instSide = new Uint8Array(1024);
  for (const hz of [75, 95]) instStereo.bytes[Math.round(2048 * hz / rate)] = 235;
  for (const hz of [440, 1500]) {
    const bin = Math.round(2048 * hz / rate);
    instStereo.bytes[bin] = 215;
    instSide[bin] = 215;
  }
  const waveInst = { minDb: -110, maxDb: -10, readSide: u8 => { u8.set(instSide); return true; } };
  for (let i = 0; i < 12; i++) instStereo.spectrum(waveInst, 1 / 60);
  assert(instStereo.beat > .1, `instrumental beat (${instStereo.beat})`);
  assert(instStereo.radius(8, .5, true) > .34, `outer instrumental radius (${instStereo.radius(8, .5, true)})`);
  assert(instStereo.radius(8, .5, true) > instStereo.radius(0, .5, true) + .04,
    'outer ring preserves accompaniment-driven 3-lobe protrusion');
  const peakOuter = instStereo.radius(8, .5, true);
  for (let i = 0; i < 90; i++) instStereo.spectrum(waveInst, 1 / 60);
  const steadyOuter = instStereo.radius(8, .5, true);
  assert(peakOuter - steadyOuter > .08 && steadyOuter < .39,
    `outer ring retracts cleanly on steady tone (${peakOuter.toFixed(3)} -> ${steadyOuter.toFixed(3)})`);
  for (const hz of [75, 95]) instStereo.bytes[Math.round(2048 * hz / rate)] = 0;
  for (let i = 0; i < 10; i++) instStereo.spectrum(waveInst, 1 / 60);
  for (const hz of [75, 95]) instStereo.bytes[Math.round(2048 * hz / rate)] = 235;
  for (let i = 0; i < 6; i++) instStereo.spectrum(waveInst, 1 / 60);
  const rebounceOuter = instStereo.radius(8, .5, true);
  assert(rebounceOuter > steadyOuter + .12,
    `outer ring snaps back on next beat (${steadyOuter.toFixed(3)} -> ${rebounceOuter.toFixed(3)})`);
  assert(instStereo.vocalPresence < .05 && instStereo.vocalEnergy < .05,
    `inner vocal stays silent on panned inst (${instStereo.vocalPresence}, ${instStereo.vocalEnergy})`);
  const centeredNoVocal = new GlowEnvelope(1024, rate);
  centeredNoVocal.bytes.set(centered.bytes);
  for (let i = 0; i < 18; i++) centeredNoVocal.spectrum(waveCentered, 1 / 60, { ...GLOW_DEFAULTS, vocalBoost: 0 });
  assert(centered.vocalEnergy > .3 && centeredNoVocal.vocalEnergy === 0);
  assert(Math.abs(centered.radius(8, .5, true) - centeredNoVocal.radius(8, .5, true)) < 1e-9,
    'split outer ring stays strictly independent of vocalBoost');

  // External AI vocal envelope hook works even when FFT has bass only
  const aiHook = new GlowEnvelope(1024, rate);
  aiHook.bytes[Math.round(2048 * 80 / rate)] = 230;
  const waveAi = {
    minDb: -110, maxDb: -10,
    vocalFrame: { level: .85, bands: [.4, .7, .8, .6, .5, .4, .3, .2] },
  };
  for (let i = 0; i < 15; i++) aiHook.spectrum(waveAi, 1 / 60);
  assert(aiHook.vocalEnergy > .4 && aiHook.vocalPresence > .4, 'external vocalFrame drives inner ring');
  for (let i = 0; i < 240; i++) aiHook.spectrum(null, 1 / 60, GLOW_DEFAULTS, 1, false);
  assert(aiHook.vocalPresence < .004 && aiHook.settled, 'paused AI vocal envelope settles');

  // Causal HPSS centered snare/transient rejection
  const snare = new GlowEnvelope(1024, rate);
  const snareLo = Math.max(1, Math.round(2048 * 150 / rate));
  const snareHi = Math.min(1023, Math.round(2048 * 4500 / rate));
  const quietSide = new Uint8Array(1024);
  quietSide[Math.round(2048 * 3900 / rate)] = 90;
  const waveSnare = { minDb: -110, maxDb: -10, readSide: u8 => { u8.set(quietSide); return true; } };
  snare.bytes[Math.round(2048 * 3900 / rate)] = 90;
  for (let i = 0; i < 10; i++) snare.spectrum(waveSnare, 1 / 60);
  for (let k = snareLo; k <= snareHi; k++) snare.bytes[k] = 205;
  for (let i = 0; i < 2; i++) snare.spectrum(waveSnare, 1 / 60);
  assert(snare.vocalPresence < .05 && snare.vocalEnergy < .05,
    `centered transient snare rejected (${snare.vocalPresence}, ${snare.vocalEnergy})`);

  // Driedger HPSS + Spectral Flatness centered broadband noise rejection
  const noise = new GlowEnvelope(1024, rate);
  for (let k = snareLo; k <= snareHi; k++) noise.bytes[k] = 195;
  const noiseSide = new Uint8Array(1024);
  noiseSide[Math.round(2048 * 3900 / rate)] = 100;
  const waveNoise = { minDb: -110, maxDb: -10, readSide: u8 => { u8.set(noiseSide); return true; } };
  for (let i = 0; i < 20; i++) noise.spectrum(waveNoise, 1 / 60);
  assert(noise.vocalPresence < .05 && noise.vocalEnergy < .05,
    `centered broadband noise rejected (${noise.vocalPresence}, ${noise.vocalEnergy})`);

  // MELODIA harmonic comb singing voice + stereo accompaniment separation
  const singer = new GlowEnvelope(1024, rate);
  const singerSide = new Uint8Array(1024);
  const f0 = 261.63;
  for (let h = 1; h <= 6; h++) {
    singer.bytes[Math.round(2048 * f0 * h / rate)] = 228 - h * 4;
  }
  for (const bgHz of [196, 330, 659, 988, 2200]) {
    const bin = Math.round(2048 * bgHz / rate);
    singer.bytes[bin] = 215;
    singerSide[bin] = 215;
  }
  const waveSinger = { minDb: -110, maxDb: -10, readSide: u8 => { u8.set(singerSide); return true; } };
  for (let i = 0; i < 20; i++) singer.spectrum(waveSinger, 1 / 60);
  const litBands = singer.vocalBands.filter(v => v > .2).length;
  assert(singer.vocalEnergy > .50 && singer.vocalPresence > .65,
    `harmonic singer extracted (${singer.vocalEnergy}, ${singer.vocalPresence})`);
  assert(litBands >= 3, `at least 3 vocal sub-bands lit (${litBands})`);
  let minInner = 1, maxInner = 0;
  for (let i = 0; i < 48; i++) {
    const r = singer.innerRadius(i, .5);
    if (r < minInner) minInner = r;
    if (r > maxInner) maxInner = r;
  }
  assert(maxInner > .22 && maxInner - minInner > .04,
    `inner vocal excursion (${minInner.toFixed(3)}..${maxInner.toFixed(3)})`);

  // Balanced fast response: 50ms outer beat snap & 67ms mid-song vocal entry
  const fastOuter = new GlowEnvelope(1024, rate);
  for (const hz of [75, 95, 440]) fastOuter.bytes[Math.round(2048 * hz / rate)] = 235;
  for (let i = 0; i < 3; i++) fastOuter.spectrum(wave, 1 / 60);
  assert(fastOuter.beat > .25 && fastOuter.radius(8, .5, true) > .40,
    `50ms outer beat snap (${fastOuter.beat.toFixed(3)}, ${fastOuter.radius(8, .5, true).toFixed(3)})`);
  const fastVocal = new GlowEnvelope(1024, rate);
  const fastSide = new Uint8Array(1024);
  fastSide[Math.round(2048 * 3900 / rate)] = 90;
  fastVocal.bytes[Math.round(2048 * 3900 / rate)] = 90;
  const waveFastVocal = { minDb: -110, maxDb: -10, readSide: u8 => { u8.set(fastSide); return true; } };
  for (let i = 0; i < 10; i++) fastVocal.spectrum(waveFastVocal, 1 / 60);
  for (let h = 1; h <= 6; h++) fastVocal.bytes[Math.round(2048 * 261.63 * h / rate)] = 228 - h * 4;
  for (let i = 0; i < 4; i++) fastVocal.spectrum(waveFastVocal, 1 / 60);
  assert(fastVocal.vocalEnergy > .20 && fastVocal.vocalPresence > .28,
    `67ms mid-song vocal entry (${fastVocal.vocalEnergy.toFixed(3)}, ${fastVocal.vocalPresence.toFixed(3)})`);

  // Anti-twitch smoothness: reject rapid frame-to-frame FFT flicker (±24 byte)
  const smooth = new GlowEnvelope(1024, rate);
  const smoothSide = new Uint8Array(1024);
  const waveSmooth = { minDb: -110, maxDb: -10, readSide: u8 => { u8.set(smoothSide); return true; } };
  const setSmoothFrame = delta => {
    smooth.bytes.fill(0);
    smoothSide.fill(0);
    for (const hz of [75, 95]) smooth.bytes[Math.round(2048 * hz / rate)] = 200 + delta;
    for (let h = 1; h <= 6; h++) smooth.bytes[Math.round(2048 * 261.63 * h / rate)] = 200 - h * 4 + delta;
    for (const bgHz of [330, 988, 2200]) {
      const bin = Math.round(2048 * bgHz / rate);
      smooth.bytes[bin] = 190 + delta;
      smoothSide[bin] = 190 + delta;
    }
  };
  setSmoothFrame(0);
  for (let i = 0; i < 30; i++) smooth.spectrum(waveSmooth, 1 / 60);
  const prevOuter = Array.from({ length: 48 }, (_, v) => smooth.radius(v, .5, true));
  const prevInner = Array.from({ length: 48 }, (_, v) => smooth.innerRadius(v, .5));
  let maxOuterStep = 0, maxInnerStep = 0;
  for (let i = 0; i < 30; i++) {
    setSmoothFrame(i & 1 ? 24 : -24);
    smooth.spectrum(waveSmooth, 1 / 60);
    for (let v = 0; v < 48; v++) {
      const ro = smooth.radius(v, .5, true), ri = smooth.innerRadius(v, .5);
      maxOuterStep = Math.max(maxOuterStep, Math.abs(ro - prevOuter[v]));
      maxInnerStep = Math.max(maxInnerStep, Math.abs(ri - prevInner[v]));
      prevOuter[v] = ro;
      prevInner[v] = ri;
    }
  }
  assert(maxOuterStep < .018 && maxInnerStep < .012,
    `anti-twitch smoothness (outerStep=${maxOuterStep.toFixed(4)}, innerStep=${maxInnerStep.toFixed(4)})`);

  // Non-kick rhythmic groove: mid chords + 8th hi-hat drive rhythm, groove & outer swing without kick
  const grooveTest = new GlowEnvelope(1024, rate);
  const chords = [
    [262, 392, 523],
    [294, 440, 587],
    [330, 494, 659],
    [349, 523, 698],
  ];
  let sumRhythm = 0, maxGroove = 0;
  let minBody = 1, maxBody = 0, minLobe = 1, maxLobe = 0;
  for (let f = 0; f < 180; f++) {
    grooveTest.bytes.fill(0);
    for (const pad of [110, 165, 220, 440, 880]) grooveTest.bytes[Math.round(2048 * pad / rate)] = 190;
    const step = Math.floor(f / 15) % 4;
    const within = f % 15;
    const cAmp = within < 5 ? 215 : 192;
    for (const hz of chords[step]) grooveTest.bytes[Math.round(2048 * hz / rate)] = cAmp;
    if (within >= 7 && within <= 10) grooveTest.bytes[Math.round(2048 * 6500 / rate)] = 205;
    grooveTest.spectrum(wave, 1 / 60);
    if (f >= 60) {
      sumRhythm += grooveTest.rhythm;
      if (grooveTest.groove > maxGroove) maxGroove = grooveTest.groove;
      const rBody = grooveTest.radius(0, .5, true);
      const rLobe = Math.max(grooveTest.radius(8, .5, true), grooveTest.radius(24, .5, true), grooveTest.radius(40, .5, true));
      minBody = Math.min(minBody, rBody); maxBody = Math.max(maxBody, rBody);
      minLobe = Math.min(minLobe, rLobe); maxLobe = Math.max(maxLobe, rLobe);
    }
  }
  const avgRhythm = sumRhythm / 120;
  assert(avgRhythm > .22 && maxGroove > .15,
    `non-kick groove tracks rhythm & tempo (avgRhythm=${avgRhythm.toFixed(3)}, maxGroove=${maxGroove.toFixed(3)})`);
  assert(maxBody - minBody > .06,
    `non-kick groove moves outer ring body (${minBody.toFixed(3)}..${maxBody.toFixed(3)})`);
  assert(maxLobe > .48 && maxLobe - minLobe > .12,
    `non-kick groove drives outer lobe swing (${minLobe.toFixed(3)}..${maxLobe.toFixed(3)})`);
}

// Material You Monet dual-ring color separation across dark/light & monochrome/identical seeds
const rgbDist = (a, b) => Math.hypot(a[0] - b[0], a[1] - b[1], a[2] - b[2]);
const monetSeeds = [
  null, '', '#000000', '#ffffff', '#808080',
  '#ff0000', '#00ff00', '#0000ff', '#ffff00', '#ff00ff', '#00ffff',
  '#6750A4', '#1565C0', '#00695C', '#2E7D32', '#AD1457', '#E65100',
];
for (const lightSurface of [false, true]) {
  for (const seed of monetSeeds) {
    const pal = monetGlowPalette(seed ? { primary: seed, accent: seed } : null, lightSurface);
    assert(pal.hueSeparation >= 50,
      `Monet primary/tertiary hue separation >= 50° (${seed}, light=${lightSurface}, got ${pal.hueSeparation.toFixed(1)}°)`);
    assert(rgbDist(pal.outerPrimary, pal.innerPrimary) >= 50,
      `Monet outer/inner primary RGB distance >= 50 (${seed}, light=${lightSurface})`);
    assert(rgbDist(pal.outerSecondary, pal.innerPrimary) >= 45,
      `Monet outer secondary vs inner primary RGB distance >= 45 (${seed}, light=${lightSurface})`);
  }
}
const identicalPair = monetGlowPalette({ primary: '#4488cc', accent: '#4488cc' }, false);
assert(identicalPair.hueSeparation >= 50 && rgbDist(identicalPair.outerPrimary, identicalPair.innerPrimary) >= 50,
  `identical cover primary/accent yields distinct Monet dual rings (${identicalPair.hueSeparation.toFixed(1)}°)`);

// Material You Monet cover seed extraction (QuantizerCelebi + Score) & full 54-role TonalSpot tokens
assert.equal(extractMonetSeedFromRgba(new Uint8ClampedArray(64 * 64 * 4)), null,
  'fully transparent buffer returns null');

const monochromeRgba = new Uint8ClampedArray(32 * 32 * 4);
for (let i = 0; i < monochromeRgba.length; i += 4) {
  monochromeRgba[i] = 128; monochromeRgba[i + 1] = 128; monochromeRgba[i + 2] = 128; monochromeRgba[i + 3] = 255;
}
const grayExtracted = extractMonetSeedFromRgba(monochromeRgba);
assert(grayExtracted && grayExtracted.seed.toLowerCase() === DEFAULT_MONET_SEED.toLowerCase(),
  `pure gray falls back to DEFAULT_MONET_SEED (got ${grayExtracted?.seed})`);

const crimsonBordered = new Uint8ClampedArray(64 * 64 * 4);
for (let p = 0; p < 64 * 64; p++) {
  const i = p * 4;
  if (p < Math.floor(64 * 64 * 0.7)) {
    crimsonBordered[i] = 245; crimsonBordered[i + 1] = 245; crimsonBordered[i + 2] = 245; crimsonBordered[i + 3] = 255;
  } else {
    crimsonBordered[i] = 229; crimsonBordered[i + 1] = 57; crimsonBordered[i + 2] = 53; crimsonBordered[i + 3] = 255;
  }
}
const crimsonSeed = extractMonetSeedFromRgba(crimsonBordered);
assert(crimsonSeed && crimsonSeed.seed, 'crimson cover yields a Monet seed');
const crimsonHct = Hct.fromInt(argbFromHex(crimsonSeed.seed));
const targetCrimsonHct = Hct.fromInt(argbFromHex('#e53935'));
assert(crimsonHct.chroma >= 25 && differenceDegrees(crimsonHct.hue, targetCrimsonHct.hue) < 20,
  `Monet Score extracts vibrant red instead of white/gray border (${crimsonSeed.seed}, chroma=${crimsonHct.chroma.toFixed(1)})`);

const triplets = monetColorRoleTriplets('#e53935');
const requiredRoles = [
  '--cm-m3-primary-light', '--cm-m3-primary-dark',
  '--cm-m3-on-primary-light', '--cm-m3-on-primary-dark',
  '--cm-m3-secondary-light', '--cm-m3-secondary-dark',
  '--cm-m3-tertiary-light', '--cm-m3-tertiary-dark',
  '--cm-m3-surface-light', '--cm-m3-surface-dark',
  '--cm-m3-surface-dim-dark', '--cm-m3-surface-bright-light',
  '--cm-m3-surface-container-light', '--cm-m3-surface-container-dark',
  '--cm-m3-surface-container-highest-light', '--cm-m3-surface-container-highest-dark',
  '--cm-m3-outline-variant-dark', '--cm-m3-surface-tint-color-dark',
];
const parseRgb = v => v.split(',').map(x => Number(x.trim()));
for (const role of requiredRoles) {
  const val = triplets[role];
  assert(typeof val === 'string', `missing Monet role ${role}`);
  const rgb = parseRgb(val);
  assert(rgb.length === 3 && rgb.every(n => Number.isInteger(n) && n >= 0 && n <= 255),
    `invalid RGB triplet for ${role}: ${val}`);
}
const luma = rgb => 0.2126 * rgb[0] + 0.7152 * rgb[1] + 0.0722 * rgb[2];
assert(luma(parseRgb(triplets['--cm-m3-surface-light'])) > luma(parseRgb(triplets['--cm-m3-surface-dark'])),
  'Monet light surface is brighter than dark surface');

const coverPal = monetCoverPalette('#1565c0');
for (const k of ['seed', 'primary', 'primaryLight', 'deep', 'dark', 'accent', 'accentDeep']) {
  assert(/^#[0-9a-f]{6}$/i.test(coverPal[k]), `monetCoverPalette.${k} valid hex (${coverPal[k]})`);
}
const palSep = differenceDegrees(
  Hct.fromInt(argbFromHex(coverPal.primary)).hue,
  Hct.fromInt(argbFromHex(coverPal.accent)).hue,
);
assert(palSep >= 45, `monetCoverPalette primary/accent hue separation >= 45° (${palSep.toFixed(1)}°)`);

console.log('PASS display clock, word timing, bidirectional geometry and audio envelopes');
