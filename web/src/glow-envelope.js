// OpenCT 0.8.11: SpectrumAudioProcessor, VocalForeground and GlowEnvelope.
// AnalyserNode supplies a mono downmix. Use the app's mono mask, not a
// synthetic stereo difference channel. All scratch storage belongs to one player.
import { GLOW_DEFAULTS } from './glow-preferences.js';

const clamp = x => Math.max(0, Math.min(1, x));
const approach = (x, target, dt, attack, release = attack) =>
  x + (target - x) * Math.min(1, dt * (target > x ? attack : release));
const EDGES = [1, 2, 3, 5, 8, 12, 19, 30, 48, 76, 120, 190, 310];
const HISTORY = 128, EPS = 1e-9;

class VocalForeground {
  constructor(hz, bins) {
    this.lo = Math.max(1, Math.floor(120 / hz));
    this.hi = Math.min(bins, Math.floor(4600 / hz) + 1);
    this.hz = hz;
    this.history = new Float32Array(this.hi * HISTORY);
    this.norm = new Float32Array(HISTORY);
    this.background = new Float32Array(this.hi);
    this.sustain = new Float32Array(this.hi);
    this.cursor = this.count = this.untilUpdate = this.average = this.level = 0;
  }

  // At 10 Hz, find three similar past spectra excluding the last 1.5 s.
  // Their median estimates recurring accompaniment without storing raw audio.
  remember(mag) {
    const { lo, hi, history, cursor, norm } = this;
    let power = 0;
    for (let k = lo; k < hi; k++) power += mag[k] ** 2;
    const length = Math.sqrt(power);
    let first = -1, second = -1, third = -1, a = 0, b = 0, c = 0;
    for (let age = 16; length > .002 && age <= this.count; age++) {
      const slot = (cursor + HISTORY - age) % HISTORY;
      const base = slot * hi;
      let dot = 0;
      for (let k = lo; k < hi; k++) dot += mag[k] * history[base + k];
      const score = dot / (length * norm[slot] + EPS);
      if (score > a) {
        third = second; c = b; second = first; b = a; first = base; a = score;
      } else if (score > b) {
        third = second; c = b; second = base; b = score;
      } else if (score > c) {
        third = base; c = score;
      }
    }
    const confidence = clamp((c - .28) / .48);
    for (let k = lo; k < hi; k++) {
      const x = history[first + k], y = history[second + k], z = history[third + k];
      this.background[k] = third < 0 ? 0 : Math.max(Math.min(x, y), Math.min(Math.max(x, y), z)) * confidence;
      history[cursor * hi + k] = mag[k];
    }
    norm[cursor] = length;
    this.cursor = (cursor + 1) % HISTORY;
    this.count = Math.min(HISTORY, this.count + 1);
  }

  analyze(mag, dt) {
    this.untilUpdate -= dt;
    if (this.untilUpdate <= 0) {
      this.remember(mag);
      this.untilUpdate += .1;
    }
    let total = 0, body = 0, presence = 0, flux = 0;
    for (let k = this.lo; k < this.hi; k++) {
      const hz = k * this.hz, m = mag[k], previous = this.sustain[k];
      total += m * m;
      const backing = Math.min(m, this.background[k]);
      const residual = (m - backing) ** 2;
      const foreground = residual / (residual + 2 * backing ** 2 + EPS);
      flux += Math.max(0, m - previous) * m;
      this.sustain[k] = approach(previous, m, dt, 24, 10);
      const band = clamp(Math.min((hz - 110) / 170, (4600 - hz) / 1200));
      const mask = .82 * band * clamp(previous / (m + .0001)) * (.30 + .70 * foreground);
      const power = (m * mask) ** 2;
      if (hz < 1050) body += power;
      else presence += power;
    }
    const voice = body + presence;
    const balance = clamp(Math.min(body / .18, presence / .045) / (voice + EPS));
    const volume = clamp((10 * Math.log10(voice / 3 + EPS) + 44) / 31);
    const strength = volume * balance * clamp((voice / (total + EPS) - .035) / .29) *
      (1 - clamp(flux / (total + EPS)));
    this.average = approach(this.average, strength, dt, .55);
    const target = clamp(strength * .75 + Math.max(0, strength - this.average) * .80);
    this.level = approach(this.level, target, dt, 20, 6);
    return this.level;
  }
}

export class GlowEnvelope {
  constructor(bins, rate) {
    this.rate = rate;
    this.bytes = new Uint8Array(bins);
    this.mag = new Float32Array(bins);
    this.amplitudes = new Float32Array(256);
    const hz = rate / (2 * bins);
    this.edges = EDGES.map(k => Math.min(bins - 1, Math.max(1, Math.round(k * 48000 / 1024 / hz))));
    this.foreground = new VocalForeground(hz, bins);
    this.filtered = new Float32Array(12);
    this.baseline = new Float32Array(12);
    this.bands = new Float32Array(12);
    this.fall = new Float32Array(12);
    this.polar = new Float32Array(12);
    this.lobes = new Float32Array(3);
    this.avgBass = this.avgLoud = this.avgFlux = this.passage = this.density = 0;
    this.beat = this.velocity = this.cooldown = this.pulse = this.phase = 0;
    this.sinceAccent = 2;
    this.active = this.mid = this.high = this.orbit = this.coronaLuma = 0;
    this.waveCooldown = 0;
    this.waves = [{ progress: 0, strength: 0 }, { progress: 0, strength: 0 }];
    this.loud = this.bass = this.luma = this.vocal = 0;
  }

  spectrum(wave, dt, options = GLOW_DEFAULTS, speed = 1, playing = true) {
    // A paused analyser can retain its last FFT indefinitely. Feed silence
    // through the release filters without inserting silence into vocal history.
    if (!wave) this.bytes.fill(0);
    const { sensitivity, vocalBoost } = options;
    const gain = .55 + sensitivity * 1.15;
    const { bytes, mag, edges, filtered, baseline, bands, fall, polar } = this;
    if (wave && (this.minDb !== wave.minDb || this.maxDb !== wave.maxDb)) {
      this.minDb = wave.minDb;
      this.maxDb = wave.maxDb;
      const step = (this.maxDb - this.minDb) / 255;
      for (let i = 1; i < 256; i++) this.amplitudes[i] = (2 / .42) * 10 ** ((this.minDb + i * step) / 20);
    }
    let power = 0;
    // Blackman coherent gain .42, one-sided amplitude. Integrate the
    // windowed spectrum for RMS, using the actual analyser's dB range.
    for (let k = 1; k < bytes.length; k++) {
      const m = this.amplitudes[bytes[k]];
      mag[k] = m;
      power += m * m;
    }
    const rms = Math.sqrt(power / 3.454);
    this.vocal = approach(this.vocal, clamp((wave ? this.foreground.analyze(mag, dt) : 0) * vocalBoost * (1.25 + sensitivity * .85)), dt, 28, 9);
    let flux = 0;
    for (let b = 0; b < 12; b++) {
      let peak = 0;
      for (let k = edges[b]; k <= edges[b + 1]; k++) peak = Math.max(peak, mag[k]);
      const db = 20 * Math.log10(Math.max(.0001, peak * (1 + b * .14)));
      const prev = filtered[b];
      const f = filtered[b] = approach(prev, clamp((db + 50) / 44) ** 1.38, dt, 22);
      flux += Math.max(0, f - prev) * (b <= 2 ? .62 : b <= 7 ? .26 : 0);
      baseline[b] = approach(baseline[b], f, dt, 1, 2.2);
      const target = !wave ? 0 : clamp(f * (.38 - .10 * sensitivity) + Math.max(0, f - baseline[b] * .74) * 1.20 * gain) ** 1.12;
      if (target >= bands[b]) {
        bands[b] = approach(bands[b], target, dt, 26);
        fall[b] = 0;
      } else {
        fall[b] = Math.min(1.2, fall[b] + dt);
        bands[b] = Math.max(target, bands[b] - (6.5 + sensitivity * 5.5) * fall[b] * dt);
      }
    }
    for (let b = 0; b < 12; b++) {
      polar[b] = .22 * bands[Math.max(0, b - 1)] + .56 * bands[b] + .22 * bands[Math.min(11, b + 1)];
    }
    const bass = Math.max(filtered[0], filtered[1], filtered[2]) * .65 +
      (filtered[0] * .45 + filtered[1] * .35 + filtered[2] * .20) * .35;
    const loud = .45 * clamp((20 * Math.log10(rms + EPS) + 38) / 34) ** 1.30 + .55 * clamp(rms * 2.15);
    const mid = (polar[3] + polar[4] + polar[5] + polar[6]) / 4;
    const high = (polar[7] + polar[8] + polar[9] + polar[10] + polar[11]) / 5;
    this.mid = approach(this.mid, mid, dt, 22, 6.5 + sensitivity * 2);
    this.high = approach(this.high, high, dt, 24, 7 + sensitivity * 2);
    this.advance(dt, wave ? bass : 0, loud, flux, sensitivity, gain, speed, playing, !!wave);
  }

  // OpenCT motion rate .8. Beat is a critically
  // damped spring. Closely spaced accents and louder passages drive the ring.
  advance(dt, bass, loud, flux, sensitivity, gain, speed, playing, hasAudio) {
    const subRise = Math.max(0, bass - this.avgBass * .92);
    const rise = Math.max(0, loud - this.avgLoud * .92);
    this.avgBass = approach(this.avgBass, bass, dt, 3.8);
    this.avgLoud = approach(this.avgLoud, loud, dt, 2.8);
    this.avgFlux = approach(this.avgFlux, flux, dt, 3.5);
    const excess = Math.max(0, flux - this.avgFlux * (1.28 - sensitivity * .35));
    const onset = clamp((subRise * 2.4 + rise * 2.1 + excess * 3.2) * gain * clamp((loud - .04) / .16));
    this.cooldown -= dt;
    const omega = 11.5 + sensitivity * 4.5;
    if (this.cooldown <= 0 && onset > .42 - sensitivity * .18 && loud > .08) {
      const impulse = onset * omega * 2.45;
      if (impulse > this.velocity) this.velocity = this.velocity * .3 + impulse * .7;
      this.cooldown = .14;
    }
    for (let i = 0; i < 2; i++) {
      this.velocity -= omega * (omega * this.beat + 2 * this.velocity) * dt / 2;
      this.beat = clamp(this.beat + this.velocity * dt / 2);
    }
    this.loud = approach(this.loud, !hasAudio ? 0 : clamp(loud * (.50 - .12 * sensitivity) + rise * 1.9 * gain + this.beat * .32), dt, 24, 7 + sensitivity * 2.5);
    this.bass = approach(this.bass, !hasAudio ? 0 : clamp(bass * (.45 - .10 * sensitivity) + subRise * 2 * gain + this.beat * .30), dt, 28, 7.5 + sensitivity * 2.5);
    this.luma = approach(this.luma, !hasAudio ? 0 : loud * .46 + this.loud * .34 + this.beat * .22, dt, 9.5, 3.8);
    this.sinceAccent += dt;
    this.density *= Math.exp(-dt / .82);
    if (this.sinceAccent >= .155 && loud > .11 && (excess > .055 * dt * 60 || loud > this.avgLoud + .10)) {
      this.density = clamp(this.density + clamp((.64 - this.sinceAccent) / .34) * .66);
      this.sinceAccent = 0;
    }
    this.passage = approach(this.passage, loud, dt, .55);
    const drive = Math.max(this.density, clamp((loud - this.passage) * 2.8 + (loud - .5) * 1.6));
    this.pulse = approach(this.pulse, !hasAudio ? 0 : drive * clamp(this.beat * 1.55 + rise * 1.8), dt, 24, 10);
    for (let i = 0; i < 3; i++) {
      const b = 3 + i * 2;
      const target = this.vocal * clamp(.3 + (this.filtered[b] + this.filtered[b + 1]) * .775);
      this.lobes[i] = approach(this.lobes[i], target, dt, 18);
    }
    this.coronaLuma = approach(this.coronaLuma, !hasAudio ? 0 : this.loud * .28 + this.beat * .72, dt, 13, 4.6);
    this.active = approach(this.active, playing ? 1 : 0, dt, 6, 2.6);
    if (playing) {
      this.phase = (this.phase + dt * .8 * speed * (.038 + drive * .055)) % 1;
      this.orbit = (this.orbit + dt * .8 * speed / 11 * (.65 + this.loud * .70)) % 1;
    }
    this.waveCooldown -= dt;
    if (this.waveCooldown <= 0 && onset > .50 - sensitivity * .20 && loud > .09) {
      const [a, b] = this.waves;
      const wave = !a.progress || (b.progress && a.progress > b.progress) ? a : b;
      wave.progress = .001;
      wave.strength = .45 + onset * .55;
      this.waveCooldown = .22;
    }
    for (const wave of this.waves) {
      if (wave.progress > 0) wave.progress += dt * 1.45;
      if (wave.progress >= 1) wave.progress = 0;
    }
  }

  get settled() {
    return this.active < .01 && this.loud < .004 && this.beat < .004 &&
      this.luma < .004 && this.vocal < .004 && !this.waves.some(w => w.progress);
  }

  radius(i, amplitude = GLOW_DEFAULTS.amplitude) {
    const bin = (i >> 1) % 12;
    const band = bin < 6 ? bin * 2 : (11 - bin) * 2 + 1;
    const taper = clamp(1 - Math.abs(i % 16 - 8) / 4);
    const extension = this.lobes[i >> 4] * taper ** 2 * (3 - 2 * taper);
    return .30 + amplitude * (this.loud * .085 + this.beat * .10 + this.pulse * .19 +
      this.polar[band] * (.14 + this.beat * .08) + extension * .48);
  }
}
