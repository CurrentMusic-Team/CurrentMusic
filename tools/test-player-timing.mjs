// node tools/test-player-timing.mjs (Node 22)
import assert from 'node:assert/strict';
import { LyricsClock, SweepCursor, groupSweeps, lyricWords, timedLyrics } from '../web/src/lyric-timeline.js';
import { GLOW_DEFAULTS } from '../web/src/glow-preferences.js';
import { GlowEnvelope } from '../web/src/glow-envelope.js';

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
}
console.log('PASS display clock, word timing, bidirectional geometry and audio envelopes');
