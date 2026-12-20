// OpenCT 0.8.11 + Open-Source MIR Vocal Separation Pipeline:
//   1. Center-Cut Stereo Coherent Extraction (Avery Lee / Moitah / JSVocalRedIso)
//   2. Causal 2D Median HPSS with Driedger Margin (librosa / FitzGerald 2010 / Driedger 2014)
//   3. REPET-SIM Recurring Accompaniment Subtraction (librosa / Rafii & Pardo)
//   4. Spectral Flatness + MELODIA Harmonic Comb Pitch Salience (Essentia / Salamon)
// Mono tracks fall back cleanly when side energy is absent. All buffers pre-allocated.
import { GLOW_DEFAULTS } from './glow-preferences.js';

const clamp = x => Math.max(0, Math.min(1, x));
const approach = (x, target, dt, attack, release = attack) =>
  x + (target - x) * (1 - Math.exp(-dt * (target > x ? attack : release)));
const EDGES = [1, 2, 3, 5, 8, 12, 19, 30, 48, 76, 120, 190, 310];
const FORMANT_EDGES = [150, 260, 420, 660, 1020, 1560, 2350, 3300, 4400];
const HISTORY = 128, EPS = 1e-9, TAU = Math.PI * 2;
const HPSS_SLOTS = 3, HPSS_STEP = .03;
const PITCH_COUNT = 42, HARMONICS = 6;
const COMB_WEIGHTS = new Float32Array([1, .85, .7225, .614, .522, .444]);

function medianOf(arr, n) {
  for (let i = 1; i < n; i++) {
    const v = arr[i];
    let j = i - 1;
    while (j >= 0 && arr[j] > v) {
      arr[j + 1] = arr[j];
      j--;
    }
    arr[j + 1] = v;
  }
  return n & 1 ? arr[n >> 1] : (arr[(n >> 1) - 1] + arr[n >> 1]) * .5;
}

class VocalForeground {
  constructor(hz, bins) {
    this.lo = Math.max(1, Math.floor(120 / hz));
    this.hi = Math.min(bins, Math.floor(4600 / hz) + 1);
    this.hz = hz;
    this.history = new Float32Array(this.hi * HISTORY);
    this.norm = new Float32Array(HISTORY);
    this.background = new Float32Array(this.hi);
    this.sustain = new Float32Array(this.hi);
    this.centerMag = new Float32Array(this.hi);
    this.hpssRing = new Float32Array(this.hi * HPSS_SLOTS);
    this.harmCenter = new Float32Array(this.hi);
    this.fgMag = new Float32Array(this.hi);
    this.tmpT = new Float32Array(HPSS_SLOTS);
    this.tmpF = new Float32Array(7);
    this.binBand = new Int8Array(this.hi);
    this.binBand.fill(-1);
    for (let k = this.lo; k < this.hi; k++) {
      const f = k * hz;
      if (f >= FORMANT_EDGES[0] && f <= FORMANT_EDGES[8]) {
        for (let b = 0; b < 8; b++) {
          if (f <= FORMANT_EDGES[b + 1] || b === 7) {
            this.binBand[k] = b;
            break;
          }
        }
      }
    }
    // Precompute MELODIA harmonic comb bins for f0 in 95..820 Hz (log-spaced)
    this.combBins = new Int16Array(PITCH_COUNT * HARMONICS);
    for (let p = 0; p < PITCH_COUNT; p++) {
      const f0 = 95 * (820 / 95) ** (p / (PITCH_COUNT - 1));
      const base = p * HARMONICS;
      for (let h = 0; h < HARMONICS; h++) {
        const bin = Math.round((f0 * (h + 1)) / hz);
        this.combBins[base + h] = bin >= this.lo && bin < this.hi ? bin : -1;
      }
    }
    this.subPower = new Float32Array(8);
    this.subBands = new Float32Array(8);
    this.cursor = this.count = this.untilUpdate = this.average = this.level = this.stereoConfidence = 0;
    this.hpssCursor = this.hpssCount = this.hpssTimer = 0;
  }

  reset() {
    this.history.fill(0);
    this.norm.fill(0);
    this.background.fill(0);
    this.sustain.fill(0);
    this.centerMag.fill(0);
    this.hpssRing.fill(0);
    this.harmCenter.fill(0);
    this.fgMag.fill(0);
    this.subPower.fill(0);
    this.subBands.fill(0);
    this.cursor = this.count = this.untilUpdate = this.average = this.level = this.stereoConfidence = 0;
    this.hpssCursor = this.hpssCount = this.hpssTimer = 0;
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

  analyze(mid, side, dt) {
    const { lo, hi } = this;
    let midTotal = 0, sideTotal = 0;
    if (side) {
      for (let k = lo; k < hi; k++) {
        midTotal += mid[k] * mid[k];
        sideTotal += side[k] * side[k];
      }
      if (sideTotal > midTotal * 1e-4) {
        this.stereoConfidence = approach(this.stereoConfidence, 1, dt, 12);
      } else if (midTotal > 1e-6) {
        this.stereoConfidence = approach(this.stereoConfidence, 0, dt, .15);
      }
    }
    const stereo = !!side && (sideTotal > midTotal * 1e-5 || this.stereoConfidence > .01);

    // Stage 1: Center-Cut coherent stereo extraction (Mid - 1.15 * Side suppression).
    let total = 0;
    for (let k = lo; k < hi; k++) {
      const m = mid[k], s = side ? side[k] : 0;
      const midPow = m * m, sidePow = s * s;
      total += midPow + sidePow;
      const centre = stereo ? Math.max(0, midPow - 1.15 * sidePow) / (midPow + sidePow + EPS) : .82;
      this.centerMag[k] = m * centre;
    }

    // Stage 2: Causal 2D Median HPSS with Driedger margin (beta = 1.6).
    const prior = Math.min(HPSS_SLOTS - 1, this.hpssCount);
    const tCount = 1 + prior;
    for (let k = lo; k < hi; k++) {
      this.tmpT[0] = this.centerMag[k];
      for (let a = 1; a <= prior; a++) {
        const slot = (this.hpssCursor + HPSS_SLOTS - a) % HPSS_SLOTS;
        this.tmpT[a] = this.hpssRing[slot * hi + k];
      }
      const H = medianOf(this.tmpT, tCount);
      for (let d = -3; d <= 3; d++) {
        const idx = k + d;
        this.tmpF[d + 3] = this.centerMag[idx < lo ? lo : idx >= hi ? hi - 1 : idx];
      }
      const P = medianOf(this.tmpF, 7);
      const h2 = H * H, p2 = (1.6 * P) ** 2;
      this.harmCenter[k] = this.centerMag[k] * (h2 / (h2 + p2 + EPS));
    }
    this.hpssTimer -= dt;
    if (this.hpssTimer <= 0) {
      const base = this.hpssCursor * hi;
      for (let k = lo; k < hi; k++) this.hpssRing[base + k] = this.centerMag[k];
      this.hpssCursor = (this.hpssCursor + 1) % HPSS_SLOTS;
      this.hpssCount = Math.min(HPSS_SLOTS, this.hpssCount + 1);
      this.hpssTimer += HPSS_STEP;
    }

    // Stage 3: REPET-SIM recurring accompaniment subtraction + vocal band & sustain mask.
    this.untilUpdate -= dt;
    if (this.untilUpdate <= 0) {
      this.remember(this.harmCenter);
      this.untilUpdate += .1;
    }
    let body = 0, presence = 0, flux = 0;
    this.subPower.fill(0);
    for (let k = lo; k < hi; k++) {
      const hz = k * this.hz, m = mid[k], hc = this.harmCenter[k], previous = this.sustain[k];
      flux += Math.max(0, m - previous) * m;
      this.sustain[k] = approach(previous, m, dt, 32, 10);
      const backing = Math.min(hc, this.background[k]);
      const residual = hc - backing;
      const foreground = (residual * residual) / (residual * residual + 2 * backing * backing + EPS);
      const band = clamp(Math.min((hz - 110) / 170, (4600 - hz) / 1200));
      const stability = .48 + .52 * clamp(previous / (m + .0001));
      const fg = hc * band * stability * (.30 + .70 * foreground);
      this.fgMag[k] = fg;
      const power = fg * fg;
      if (hz < 1050) body += power;
      else presence += power;
      const bi = this.binBand[k];
      if (bi >= 0) this.subPower[bi] += power;
    }

    // Stage 4: Spectral Flatness (SFM) + MELODIA Harmonic Comb Pitch Salience.
    const voice = body + presence;
    const nBins = Math.max(1, hi - lo);
    const arith = voice / nBins;
    let tonality = 0;
    if (arith > EPS) {
      const floor = Math.max(EPS, arith * 1e-4);
      let logSum = 0;
      for (let k = lo; k < hi; k++) logSum += Math.log(this.fgMag[k] * this.fgMag[k] + floor);
      const flatness = Math.exp(logSum / nBins) / arith;
      tonality = clamp(1 - flatness * 2.2);
    }
    let bestComb = 0;
    if (voice > EPS) {
      for (let p = 0; p < PITCH_COUNT; p++) {
        const base = p * HARMONICS;
        let comb = 0;
        for (let h = 0; h < HARMONICS; h++) {
          const b = this.combBins[base + h];
          if (b < 0) break;
          let peak = this.fgMag[b] ** 2;
          if (b > lo) { const prev = this.fgMag[b - 1] ** 2; if (prev > peak) peak = prev; }
          if (b + 1 < hi) { const next = this.fgMag[b + 1] ** 2; if (next > peak) peak = next; }
          comb += peak * COMB_WEIGHTS[h];
        }
        if (comb > bestComb) bestComb = comb;
      }
    }
    const pitchSalience = clamp((bestComb / (voice + EPS) - .18) / .52);
    const harmonicFactor = .45 + .55 * pitchSalience;

    const balance = clamp(Math.min(body / .18, presence / .045) / (voice + EPS));
    const share = clamp((voice / (total + EPS) - .035) / .29);
    const onset = clamp(flux / (total + EPS));
    const confidence = balance * share * (1 - onset * .55) * tonality * harmonicFactor;
    const volume = clamp((10 * Math.log10(voice / 3 + EPS) + 44) / 31);
    const strength = volume * confidence;
    this.average = approach(this.average, strength, dt, .55);
    const target = clamp(strength * .75 + Math.max(0, strength - this.average) * .80);
    this.level = approach(this.level, target, dt, 18, 4.2);
    for (let b = 0; b < 8; b++) {
      const dbVal = clamp((10 * Math.log10(this.subPower[b] / 3 + EPS) + 52) / 34) * confidence;
      this.subBands[b] = approach(this.subBands[b], dbVal, dt, 18, 4.5);
    }
    return this.level;
  }
}

export class GlowEnvelope {
  constructor(bins, rate) {
    this.rate = rate;
    this.bytes = new Uint8Array(bins);
    this.sideBytes = new Uint8Array(bins);
    this.mag = new Float32Array(bins);
    this.sideMag = new Float32Array(bins);
    this.amplitudes = new Float32Array(256);
    const hz = rate / (2 * bins);
    this.edges = EDGES.map(k => Math.min(bins - 1, Math.max(1, Math.round(k * 48000 / 1024 / hz))));
    this.foreground = new VocalForeground(hz, bins);
    this.filtered = new Float32Array(12);
    this.baseline = new Float32Array(12);
    this.bands = new Float32Array(12);
    this.fall = new Float32Array(12);
    this.polar = new Float32Array(12);
    this.polarTmp = new Float32Array(12);
    this.vocalBands = new Float32Array(8);
    this.vocalBaseline = new Float32Array(8);
    this.vocalFall = new Float32Array(8);
    this.vocalPolar = new Float32Array(8);
    this.vocalPolarTmp = new Float32Array(8);
    this.lobes = new Float32Array(3);
    this.outerLobes = new Float32Array(3);
    this.outerBaseline = new Float32Array(12);
    this.avgBass = this.avgLoud = this.avgFlux = this.passage = this.density = 0;
    this.beat = this.beatSoft = this.velocity = this.cooldown = this.pulse = this.phase = 0;
    this.rhythm = this.groove = this.grooveLock = this.groovePhase = 0;
    this.beatPeriod = .5;
    this.sinceRhythm = .5;
    this.rhythmCooldown = 0;
    this.sinceAccent = 2;
    this.active = this.mid = this.high = this.orbit = this.coronaLuma = 0;
    this.waveCooldown = 0;
    this.waves = [{ progress: 0, strength: 0 }, { progress: 0, strength: 0 }];
    this.loud = this.loudFilter = this.bass = this.luma = this.vocal = 0;
    this.vocalEnergy = this.vocalPresence = this.vocalPulse = this.vocalPhase = this.avgVocal = 0;
  }

  resetVocal() {
    this.foreground.reset();
    this.vocalBands.fill(0);
    this.vocalBaseline.fill(0);
    this.vocalFall.fill(0);
    this.vocalPolar.fill(0);
    this.vocalEnergy = this.vocalPresence = this.vocalPulse = this.avgVocal = 0;
  }

  spectrum(wave, dt, options = GLOW_DEFAULTS, speed = 1, playing = true) {
    // A paused or muted analyser can retain its last FFT indefinitely. Feed silence
    // through the release filters without inserting silence into vocal history.
    const volumeGain = wave ? (wave.gain ?? 1) : 0;
    const hasInput = !!wave && volumeGain > 0;
    if (!hasInput) {
      this.bytes.fill(0);
      this.sideBytes.fill(0);
    }
    const { sensitivity, vocalBoost } = options;
    const gain = .55 + sensitivity * 1.15;
    const { bytes, sideBytes, mag, sideMag, edges, filtered, baseline, bands, fall, polar, polarTmp, vocalPolarTmp } = this;
    if (wave && (this.minDb !== wave.minDb || this.maxDb !== wave.maxDb)) {
      this.minDb = wave.minDb;
      this.maxDb = wave.maxDb;
      const step = (this.maxDb - this.minDb) / 255;
      for (let i = 1; i < 256; i++) this.amplitudes[i] = (2 / .42) * 10 ** ((this.minDb + i * step) / 20);
    }
    const hasSide = hasInput && typeof wave.readSide === 'function' && wave.readSide(sideBytes);
    let power = 0;
    // Blackman coherent gain .42, one-sided amplitude. Integrate the
    // windowed spectrum for RMS, using the actual analyser's dB range.
    for (let k = 1; k < bytes.length; k++) {
      const m = this.amplitudes[bytes[k]] * volumeGain;
      mag[k] = m;
      power += m * m;
      if (hasSide) sideMag[k] = this.amplitudes[sideBytes[k]] * volumeGain;
    }
    const rms = Math.sqrt(power / 3.454);
    const extVocal = hasInput && wave.vocalFrame && Number.isFinite(wave.vocalFrame.level) ? wave.vocalFrame : null;
    const rawVocal = !hasInput ? 0 : (extVocal ? clamp(extVocal.level) : this.foreground.analyze(mag, hasSide ? sideMag : null, dt));
    this.vocal = approach(this.vocal, clamp(rawVocal * vocalBoost * (1.25 + sensitivity * .85)), dt, 16, 4.5);

    // Independent vocal inner-ring envelope (decoupled from bass, beat, loud & outer pulse).
    const vActiveInput = hasInput && vocalBoost > 0;
    const vTarget = vActiveInput ? clamp(rawVocal * vocalBoost * (1.75 + sensitivity * 1.15)) : 0;
    this.vocalEnergy = approach(this.vocalEnergy, vTarget, dt, 15, 3.8);
    const vocalRise = Math.max(0, vTarget - this.avgVocal * .86);
    this.avgVocal = approach(this.avgVocal, vTarget, dt, 3.2);
    this.vocalPulse = approach(this.vocalPulse, vActiveInput ? clamp(vocalRise * 1.8 + Math.max(0, vTarget - .32) * .70) : 0, dt, 12, 3.8);
    const presentTarget = vActiveInput ? clamp((vTarget - .04) / .13) : 0;
    this.vocalPresence = approach(this.vocalPresence, presentTarget, dt, 10, 2.4);
    const extBands = extVocal && (Array.isArray(extVocal.bands) || ArrayBuffer.isView(extVocal.bands)) ? extVocal.bands : null;
    for (let b = 0; b < 8; b++) {
      const rawBand = extBands ? clamp(extBands[b] || 0) : this.foreground.subBands[b];
      const f = vActiveInput ? clamp(rawBand * vocalBoost * (1.45 + sensitivity * .75)) : 0;
      this.vocalBaseline[b] = approach(this.vocalBaseline[b], f, dt, 1.4, 2.8);
      const bandTarget = !vActiveInput ? 0 : clamp(f * .52 + Math.max(0, f - this.vocalBaseline[b] * .68) * 1.55);
      this.vocalBands[b] = approach(this.vocalBands[b], bandTarget, dt, 13, 3.8 + sensitivity * 1.0);
      this.vocalFall[b] = 0;
    }
    for (let b = 0; b < 8; b++) {
      vocalPolarTmp[b] = .25 * this.vocalBands[(b + 7) & 7] + .50 * this.vocalBands[b] + .25 * this.vocalBands[(b + 1) & 7];
    }
    for (let b = 0; b < 8; b++) {
      this.vocalPolar[b] = .25 * vocalPolarTmp[(b + 7) & 7] + .50 * vocalPolarTmp[b] + .25 * vocalPolarTmp[(b + 1) & 7];
    }
    if (playing) {
      this.vocalPhase = (this.vocalPhase + dt * .35 * speed * (.026 + this.vocalEnergy * .042)) % 1;
    }
    let flux = 0;
    for (let b = 0; b < 12; b++) {
      let peak = 0;
      for (let k = edges[b]; k <= edges[b + 1]; k++) peak = Math.max(peak, mag[k]);
      const db = 20 * Math.log10(Math.max(.0001, peak * (1 + b * .14)));
      const prev = filtered[b];
      const f = filtered[b] = approach(prev, clamp((db + 50) / 44) ** 1.38, dt, 22, 10);
      flux += Math.max(0, f - prev) * (b <= 2 ? .46 : b <= 6 ? .34 : .22);
      baseline[b] = approach(baseline[b], f, dt, 1, 2.2);
      const target = !hasInput ? 0 : clamp(f * (.38 - .10 * sensitivity) + Math.max(0, f - baseline[b] * .74) * 1.20 * gain) ** 1.12;
      bands[b] = approach(bands[b], target, dt, 14, 3.8 + sensitivity * 1.4);
      fall[b] = 0;
    }
    if (dt > 0) flux /= dt * 60;
    for (let b = 0; b < 12; b++) {
      polarTmp[b] = .25 * bands[(b + 11) % 12] + .50 * bands[b] + .25 * bands[(b + 1) % 12];
    }
    for (let b = 0; b < 12; b++) {
      polar[b] = .25 * polarTmp[(b + 11) % 12] + .50 * polarTmp[b] + .25 * polarTmp[(b + 1) % 12];
    }
    const bass = Math.max(filtered[0], filtered[1], filtered[2]) * .65 +
      (filtered[0] * .45 + filtered[1] * .35 + filtered[2] * .20) * .35;
    const rawLoud = .45 * clamp((20 * Math.log10(rms + EPS) + 38) / 34) ** 1.30 + .55 * clamp(rms * 2.15);
    const loud = this.loudFilter = approach(this.loudFilter, hasInput ? rawLoud : 0, dt, 24, 12);
    const mid = (polar[3] + polar[4] + polar[5] + polar[6]) / 4;
    const high = (polar[7] + polar[8] + polar[9] + polar[10] + polar[11]) / 5;
    this.mid = approach(this.mid, mid, dt, 12, 4.0 + sensitivity * 1.2);
    this.high = approach(this.high, high, dt, 13, 4.2 + sensitivity * 1.2);
    this.advance(dt, hasInput ? bass : 0, loud, flux, sensitivity, gain, speed, playing, hasInput);
  }

  // OpenCT motion rate .8. Beat is a critically
  // damped spring. Closely spaced accents and louder passages drive the ring.
  advance(dt, bass, loud, flux, sensitivity, gain, speed, playing, hasAudio) {
    const subRise = Math.max(0, bass - this.avgBass * 1.02);
    const rise = Math.max(0, loud - this.avgLoud * 1.02);
    this.avgBass = approach(this.avgBass, bass, dt, 3.8);
    this.avgLoud = approach(this.avgLoud, loud, dt, 2.8);
    this.avgFlux = approach(this.avgFlux, flux, dt, 3.5);
    const excess = Math.max(0, flux - this.avgFlux * (1.28 - sensitivity * .35));
    const onset = clamp((subRise * 2.4 + rise * 2.1 + excess * 3.2) * gain * clamp((loud - .04) / .16));
    this.cooldown -= dt;
    const omega = 11.5 + sensitivity * 3.0;
    if (this.cooldown <= 0 && onset > .42 - sensitivity * .18 && loud > .08) {
      const impulse = onset * omega * 2.45;
      if (impulse > this.velocity) this.velocity = this.velocity * .45 + impulse * .55;
      this.cooldown = .17;
    }
    const steps = Math.max(3, Math.ceil(dt * 300));
    const subDt = dt / steps;
    for (let i = 0; i < steps; i++) {
      this.velocity -= omega * (omega * this.beat + 2 * this.velocity) * subDt;
      this.beat = clamp(this.beat + this.velocity * subDt);
    }
    this.beatSoft = approach(this.beatSoft, !hasAudio ? 0 : this.beat, dt, 18, 6.5);
    this.loud = approach(this.loud, !hasAudio ? 0 : clamp(loud * (.50 - .12 * sensitivity) + rise * 1.9 * gain + this.beat * .32), dt, 15, 4.5 + sensitivity * 1.4);
    this.bass = approach(this.bass, !hasAudio ? 0 : clamp(bass * (.45 - .10 * sensitivity) + subRise * 2 * gain + this.beat * .30), dt, 16, 4.8 + sensitivity * 1.4);
    this.luma = approach(this.luma, !hasAudio ? 0 : loud * .46 + this.loud * .34 + this.beat * .22, dt, 8.5, 3.8);
    this.sinceAccent += dt;
    this.density *= Math.exp(-dt / .82);
    if (this.sinceAccent >= .155 && loud > .11 && (excess > .055 || loud > this.avgLoud + .10)) {
      this.density = clamp(this.density + clamp((.64 - this.sinceAccent) / .34) * .66);
      this.sinceAccent = 0;
    }
    this.passage = approach(this.passage, loud, dt, .55);
    const drive = Math.max(this.density, clamp((loud - this.passage) * 2.8 + (loud - .5) * 1.6));
    let bassSum = 0, bassMax = 0, midSum = 0, midMax = 0, highSum = 0, highMax = 0;
    for (let b = 0; b < 12; b++) {
      const f = hasAudio ? this.filtered[b] : 0;
      this.outerBaseline[b] = approach(this.outerBaseline[b], f, dt, 3.0, 3.0);
      const s = hasAudio ? Math.max(0, f - this.outerBaseline[b] * 1.02) : 0;
      if (b < 3) { bassSum += s; if (s > bassMax) bassMax = s; }
      else if (b < 7) { midSum += s; if (s > midMax) midMax = s; }
      else { highSum += s; if (s > highMax) highMax = s; }
    }
    const bassNovel = clamp((bassMax * .60 + (bassSum / 3) * .40) * 3.6);
    const midNovel = clamp((midMax * .60 + (midSum / 4) * .40) * 4.0);
    const highNovel = clamp((highMax * .60 + (highSum / 5) * .40) * 4.4);
    const rhythmRaw = clamp((bassNovel * .42 + midNovel * .56 + highNovel * .48 + excess * 1.8) *
      (.72 + sensitivity * .45) * clamp((loud - .03) / .14));
    this.rhythm = approach(this.rhythm, !hasAudio ? 0 : rhythmRaw, dt, 12, 4.6);
    this.sinceRhythm += dt;
    this.rhythmCooldown -= dt;
    const rhythmAccent = hasAudio && this.rhythmCooldown <= 0 && loud > .07 &&
      (onset > .42 - sensitivity * .18 || rhythmRaw > .34 - sensitivity * .12);
    if (rhythmAccent) {
      if (this.sinceRhythm >= .18 && this.sinceRhythm <= 1.6) {
        let period = this.sinceRhythm;
        while (period < .32) period *= 2;
        while (period > .78) period *= .5;
        this.beatPeriod = this.beatPeriod * .72 + period * .28;
      }
      const err = this.groovePhase > .5 ? this.groovePhase - 1 : this.groovePhase;
      this.groovePhase = (this.groovePhase - err * .25 + 1) % 1;
      this.grooveLock = approach(this.grooveLock, 1, .14, 5.5);
      this.sinceRhythm = 0;
      this.rhythmCooldown = .22;
    } else {
      const lockTarget = hasAudio && this.sinceRhythm < .95 && this.rhythm > .14 ? Math.min(.85, this.rhythm * 1.15) : 0;
      this.grooveLock = approach(this.grooveLock, lockTarget, dt, 2.6, 3.2);
    }
    if (playing && hasAudio) {
      this.groovePhase = (this.groovePhase + dt / this.beatPeriod) % 1;
    }
    const grooveWave = (.5 + .5 * Math.cos(this.groovePhase * TAU)) * this.grooveLock;
    this.groove = approach(this.groove, !hasAudio ? 0 : grooveWave * clamp(this.rhythm * 1.15 + this.beatSoft * .65), dt, 10, 4.5);
    this.pulse = approach(this.pulse, !hasAudio ? 0 : drive * clamp(this.beatSoft * 1.35 + this.rhythm * .85 + rise * 1.6), dt, 14, 4.8);
    for (let i = 0; i < 3; i++) {
      const b = 3 + i * 2;
      const target = this.vocal * clamp(.3 + (this.filtered[b] + this.filtered[b + 1]) * .775);
      this.lobes[i] = approach(this.lobes[i], target, dt, 18);
    }
    const outerTargets = !hasAudio ? [0, 0, 0] : [
      clamp(this.beatSoft * .75 + this.rhythm * .42 + subRise * 1.05 + bassNovel * .75),
      clamp(this.rhythm * .68 + this.pulse * .55 + this.beatSoft * .32 + midNovel * .95),
      clamp(this.rhythm * .62 + this.pulse * .42 + this.beatSoft * .28 + highNovel * 1.05),
    ];
    for (let i = 0; i < 3; i++) {
      this.outerLobes[i] = approach(this.outerLobes[i], outerTargets[i], dt, 14, 4.8);
    }
    this.coronaLuma = approach(this.coronaLuma, !hasAudio ? 0 : this.loud * .24 + this.beatSoft * .54 + this.rhythm * .34 + this.groove * .14, dt, 10, 4.0);
    this.active = approach(this.active, playing ? 1 : 0, dt, 6, 2.6);
    if (playing) {
      this.phase = (this.phase + dt * .35 * speed * (.032 + drive * .040 + this.rhythm * .026)) % 1;
      this.orbit = (this.orbit + dt * .38 * speed / 11 * (.65 + this.loud * .65)) % 1;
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
      this.beatSoft < .004 && this.rhythm < .004 && this.groove < .004 &&
      this.grooveLock < .004 && this.luma < .004 && this.vocal < .004 &&
      this.vocalPresence < .004 && this.vocalEnergy < .004 &&
      !this.waves.some(w => w.progress);
  }

  radius(i, amplitude = GLOW_DEFAULTS.amplitude, vocalRing = false) {
    const bin = (i >> 1) % 12;
    const band = bin < 6 ? bin * 2 : (11 - bin) * 2 + 1;
    const taper = clamp(1 - Math.abs(i % 16 - 8) / 4);
    const lobe = vocalRing ? this.outerLobes[i >> 4] : this.lobes[i >> 4];
    const extension = lobe * taper ** 2 * (3 - 2 * taper);
    if (vocalRing) {
      return .30 + amplitude * (this.loud * .030 + this.beatSoft * .13 + this.rhythm * .14 +
        this.groove * .085 + this.pulse * .18 +
        this.polar[band] * (.065 + this.rhythm * .17 + this.beatSoft * .14) + extension * .46);
    }
    return .30 + amplitude * (this.loud * .085 + this.beatSoft * .10 + this.pulse * .19 +
      this.polar[band] * (.14 + this.beatSoft * .08) + extension * .48);
  }

  innerRadius(i, amplitude = GLOW_DEFAULTS.amplitude) {
    const phase = (i % 24) / 24;
    const pos = (phase <= .5 ? phase * 2 : (1 - phase) * 2) * 7;
    const lo = Math.floor(pos), hi = Math.min(7, lo + 1), frac = pos - lo;
    const band = this.vocalPolar[lo] * (1 - frac) + this.vocalPolar[hi] * frac;
    const wave3 = .5 + .5 * Math.cos(i * Math.PI * 6 / 48);
    return Math.min(.36, .105 + amplitude * (this.vocalEnergy * .17 +
      this.vocalPulse * (.085 + .095 * wave3) + band * (.155 + this.vocalEnergy * .095)));
  }
}
