// node tools/test-player-timing.mjs (Node 22)
import assert from 'node:assert/strict';
import { LyricsClock, SweepCursor, groupSweeps, lyricWords } from '../web/src/lyric-timeline.js';
import { GLOW_DEFAULTS } from '../web/src/glow-preferences.js';
import { GlowEnvelope } from '../web/src/glow-envelope.js';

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
assert.equal(lyricWords({ txt: '跨行并停', words }, 1500, false), words);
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
}
console.log('PASS display clock, word timing, bidirectional geometry and audio envelopes');
