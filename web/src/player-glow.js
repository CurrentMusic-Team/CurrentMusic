import { readGlow } from './glow-preferences.js';
import { backgroundSpeed } from './player-background.js';
import { GlowEnvelope } from './glow-envelope.js';
import { monetGlowPalette } from './glow-monet.js';

const POINTS = 48;
const TAU = Math.PI * 2;

const clamp = (v, lo = 0, hi = 1) => Math.max(lo, Math.min(hi, v));

const DESKTOP_BAND_EDGES = [1, 2, 3, 5, 8, 12, 19, 30, 48, 76, 120, 190, 310];
let latestDesktopGlow = {
  energy: 0,
  beat: 0,
  vocal: 0,
  high: 0,
  bands: [0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0],
  palette: null,
};
let desktopWaveBuf = null;
let desktopAvgBass = 0;

export function getLatestGlowSnapshot() {
  return latestDesktopGlow;
}

export function sampleDesktopGlowFromWave(wave) {
  if (!wave?.ready || !wave.bins) return latestDesktopGlow;
  if (!desktopWaveBuf || desktopWaveBuf.length !== wave.bins) {
    desktopWaveBuf = new Uint8Array(wave.bins);
  }
  if (!wave.read(desktopWaveBuf)) return latestDesktopGlow;
  const maxBin = desktopWaveBuf.length - 1;
  const bands = new Array(12);
  let sumAll = 0;
  for (let b = 0; b < 12; b++) {
    const lo = Math.min(maxBin, DESKTOP_BAND_EDGES[b]);
    const hi = Math.max(lo + 1, Math.min(desktopWaveBuf.length, DESKTOP_BAND_EDGES[b + 1]));
    let acc = 0;
    for (let k = lo; k < hi; k++) acc += desktopWaveBuf[k];
    const v = clamp((acc / ((hi - lo) * 255)) * 1.45);
    bands[b] = v;
    sumAll += v;
  }
  const bass = (bands[0] + bands[1] + bands[2]) / 3;
  desktopAvgBass += (bass - desktopAvgBass) * 0.14;
  const beat = clamp((bass - desktopAvgBass * 0.92) * 3.4 + Math.max(0, bass - 0.45) * 0.5);
  const vocal = clamp((bands[3] + bands[4] + bands[5] + bands[6]) / 4 * 1.15);
  const high = clamp((bands[8] + bands[9] + bands[10] + bands[11]) / 4 * 1.2);
  const energy = clamp((sumAll / 12) * 1.35);
  latestDesktopGlow = {
    energy,
    beat,
    vocal,
    high,
    bands,
    palette: latestDesktopGlow.palette,
  };
  return latestDesktopGlow;
}

const PALETTE_KEYS = [
  'outerPrimary', 'outerSecondary', 'outerHighlight',
  'innerPrimary', 'innerSecondary', 'innerHighlight',
];

function copyPalette(pal) {
  const out = {};
  for (const key of PALETTE_KEYS) out[key] = [...pal[key]];
  return out;
}

function mixRgb(a, b, t) {
  return [
    Math.round(a[0] + (b[0] - a[0]) * t),
    Math.round(a[1] + (b[1] - a[1]) * t),
    Math.round(a[2] + (b[2] - a[2]) * t),
  ];
}

function stepRgb(cur, target, k) {
  cur[0] += (target[0] - cur[0]) * k;
  cur[1] += (target[1] - cur[1]) * k;
  cur[2] += (target[2] - cur[2]) * k;
}

function rgbDiff(a, b) {
  return Math.abs(a[0] - b[0]) + Math.abs(a[1] - b[1]) + Math.abs(a[2] - b[2]);
}

const rgbCss = rgb => `rgb(${Math.round(rgb[0])}, ${Math.round(rgb[1])}, ${Math.round(rgb[2])})`;

function isLightSurface() {
  const root = document.documentElement;
  return root.dataset.uiPreset === 'aimo' && !root.classList.contains('mdui-theme-dark');
}

// Draw a closed Catmull-Rom curve without allocating control points per frame.
function contour(ctx, x, y) {
  ctx.beginPath();
  ctx.moveTo(x[0], y[0]);
  for (let i = 0; i < POINTS; i++) {
    const p = (i + POINTS - 1) % POINTS, n = (i + 1) % POINTS, q = (i + 2) % POINTS;
    ctx.bezierCurveTo(x[i] + (x[n] - x[p]) / 6, y[i] + (y[n] - y[p]) / 6,
      x[n] - (x[q] - x[i]) / 6, y[n] - (y[q] - y[i]) / 6, x[n], y[n]);
  }
  ctx.closePath();
}

function radial(ctx, primary, accent) {
  const gradient = ctx.createRadialGradient(0, 0, 0, 0, 0, 1);
  gradient.addColorStop(0, primary);
  gradient.addColorStop(.56, accent);
  gradient.addColorStop(1, 'transparent');
  return gradient;
}

function ring(ctx, color, highlight, wave = false) {
  const brush = ctx.createRadialGradient(0, 0, 0, 0, 0, 1);
  brush.addColorStop(wave ? .56 : .46, 'transparent');
  brush.addColorStop(wave ? .72 : .67, highlight);
  brush.addColorStop(wave ? .84 : .77, color);
  brush.addColorStop(1, 'transparent');
  return brush;
}

function paint(ctx, brush, radius, alpha, shape = 'circle', inner = 0) {
  if (alpha <= .004 || radius <= 0) return;
  ctx.save();
  ctx.scale(radius, radius);
  ctx.globalAlpha = alpha;
  ctx.fillStyle = brush;
  if (shape === 'path') {
    ctx.fill();
  } else if (inner > 0) {
    ctx.beginPath();
    ctx.arc(0, 0, 1, 0, TAU);
    ctx.arc(0, 0, inner, 0, TAU, true);
    ctx.fill('evenodd');
  } else {
    ctx.beginPath();
    ctx.arc(0, 0, 1, 0, TAU);
    ctx.fill();
  }
  ctx.restore();
}

function strokeSoftRim(ctx, rim, colorCss, midCss, highlightCss, widthScale = 1) {
  if (rim <= .004) return;
  ctx.save();
  ctx.lineJoin = 'round';
  ctx.lineCap = 'round';
  ctx.globalAlpha = rim * .24;
  ctx.lineWidth = .074 * widthScale;
  ctx.strokeStyle = colorCss;
  ctx.stroke();
  ctx.globalAlpha = rim * .34;
  ctx.lineWidth = .036 * widthScale;
  ctx.strokeStyle = midCss;
  ctx.stroke();
  ctx.globalAlpha = rim * .46;
  ctx.lineWidth = .015 * widthScale;
  ctx.strokeStyle = highlightCss;
  ctx.stroke();
  ctx.restore();
}

export function renderGlowPreview(canvas, options = readGlow(), colors = null) {
  const ctx = canvas?.getContext('2d');
  if (!ctx) return;
  const w = canvas.clientWidth, h = canvas.clientHeight;
  if (!w || !h) return;
  const scale = Math.min(devicePixelRatio || 1, 320 / Math.max(w, h));
  const cw = Math.max(1, Math.round(w * scale)), ch = Math.max(1, Math.round(h * scale));
  if (canvas.width !== cw) canvas.width = cw;
  if (canvas.height !== ch) canvas.height = ch;
  ctx.clearRect(0, 0, cw, ch);
  if (!options?.enabled) return;

  const light = isLightSurface();
  const pal = monetGlowPalette(colors, light);
  const p = pal.outerPrimary;
  const a = pal.outerSecondary;
  const mid = mixRgb(p, a, .5);
  const hi = pal.outerHighlight;
  const pCss = rgbCss(p), aCss = rgbCss(a), midCss = rgbCss(mid), hiCss = rgbCss(hi);
  const vocalCss = rgbCss(pal.innerPrimary);
  const vocalMidCss = rgbCss(pal.innerSecondary);
  const vocalHiCss = rgbCss(pal.innerHighlight);
  const halo = radial(ctx, pCss, aCss);
  const body = radial(ctx, aCss, pCss);
  const corona = ring(ctx, pCss, hiCss);
  const vocalCore = radial(ctx, vocalHiCss, vocalCss);
  const vocalBody = radial(ctx, vocalCss, vocalMidCss);

  const unit = Math.min(cw, ch);
  const amp = options.amplitude ?? .5;
  const active = options.opacity ?? .45;
  const vocal = .55 * (options.vocalBoost ?? .7);
  const splitVocal = options.vocalRing !== false;
  const outerVocal = splitVocal ? 0 : vocal;
  const outerTri = splitVocal ? .42 : vocal;
  const x = new Float32Array(POINTS), y = new Float32Array(POINTS);

  ctx.save();
  ctx.translate(cw * (options.x ?? .5), ch * (options.y ?? .5));
  ctx.scale(unit, unit);
  paint(ctx, halo, .34 + amp * .36, Math.min(.55, (.12 + .30 + outerVocal * .20) * active));
  paint(ctx, body, .28 + amp * .22, Math.min(.42, (.08 + .20) * active));
  for (let i = 0; i < POINTS; i++) {
    const angle = (i + 4) * TAU / POINTS;
    const wave = .5 + .5 * Math.sin(angle * 3 - .6);
    const r = .30 + amp * (.10 + .12 * wave + outerTri * .18 * Math.max(0, Math.cos(angle * 3)));
    x[i] = Math.cos(angle) * r;
    y[i] = Math.sin(angle) * r;
  }
  contour(ctx, x, y);
  paint(ctx, body, (.30 + amp * .30) * 1.04, Math.min(.46, (.10 + .22 + outerVocal * .12) * active), 'path');
  strokeSoftRim(ctx, Math.min(.55, (.24 + outerVocal * .65) * active), pCss, midCss, hiCss);
  paint(ctx, corona, .34 + amp * .28, Math.min(.48, (.08 + .26 + outerVocal * .24) * active), 'circle', .46);

  if (splitVocal && vocal > 0) {
    paint(ctx, vocalCore, .11 + amp * (.06 + vocal * .18), Math.min(.48, (.08 + vocal * .38) * active));
    let innerMax = 0;
    for (let i = 0; i < POINTS; i++) {
      const angle = i * TAU / POINTS;
      const wave = .5 + .5 * Math.cos(angle * 4 + .4);
      const r = Math.min(.34, .11 + amp * (.05 + vocal * .14 + wave * .075 * (.4 + vocal)));
      innerMax = Math.max(innerMax, r);
      x[i] = Math.cos(angle) * r;
      y[i] = Math.sin(angle) * r;
    }
    contour(ctx, x, y);
    paint(ctx, vocalBody, innerMax * 1.05, Math.min(.46, (.10 + vocal * .36) * active), 'path');
    strokeSoftRim(ctx, Math.min(.72, (.22 + vocal * .70) * active), vocalCss, vocalMidCss, vocalHiCss, .78);
  }

  ctx.save();
  ctx.globalAlpha = clamp(active * 1.4, .35, .95);
  ctx.fillStyle = hiCss;
  ctx.beginPath();
  ctx.arc(0, 0, .035, 0, TAU);
  ctx.fill();
  ctx.restore();
  ctx.restore();
}

// Canvas belongs to the backdrop, independent of cover/lyrics paging. The
// player owns the frame loop. No extra AudioContext, audio sink or RAF.
export function createPlayerGlow(canvas, wave, onWake) {
  const ctx = canvas?.getContext('2d');
  if (!ctx) return null;
  const reduced = matchMedia('(prefers-reduced-motion: reduce)');
  const x = new Float32Array(POINTS), y = new Float32Array(POINTS);
  const ix = new Float32Array(POINTS), iy = new Float32Array(POINTS);
  const player = canvas.closest('#playerOverlay');
  const lyrics = player?.querySelector('#plLyric') || null;
  const controls = player?.querySelector('.pl-left, .lp-left') || null;
  let envelope, last, options = readGlow(), painted = false;
  let halo, body, corona, ripple, vocalCore, vocalBody;
  let rawColors = null;
  let curPal = null, targetPal = null;
  let colorCss = '#b9a7ec', midCss = '#8ea1d4', highlightCss = '#f4edff';
  let vocalCss = '#ffaac6', vocalMidCss = '#e993b2', vocalHiCss = '#ffe7ef';
  let paletteDirty = false, lightMode = isLightSurface();
  let left = 0, top = 0, width = 0, height = 0;

  function buildBrushes() {
    lightMode = isLightSurface();
    const pCss = rgbCss(curPal.outerPrimary);
    const aCss = rgbCss(curPal.outerSecondary);
    colorCss = pCss;
    midCss = rgbCss(mixRgb(curPal.outerPrimary, curPal.outerSecondary, .5));
    highlightCss = rgbCss(curPal.outerHighlight);
    vocalCss = rgbCss(curPal.innerPrimary);
    vocalMidCss = rgbCss(curPal.innerSecondary);
    vocalHiCss = rgbCss(curPal.innerHighlight);
    halo = radial(ctx, pCss, aCss);
    body = radial(ctx, aCss, pCss);
    corona = ring(ctx, pCss, highlightCss);
    ripple = ring(ctx, aCss, highlightCss, true);
    vocalCore = radial(ctx, vocalHiCss, vocalCss);
    vocalBody = radial(ctx, vocalCss, vocalMidCss);
  }

  function palette(colors) {
    rawColors = colors ? { primary: colors.primary, accent: colors.accent } : null;
    const next = monetGlowPalette(rawColors, isLightSurface());
    targetPal = copyPalette(next);
    if (!curPal) {
      curPal = copyPalette(next);
      paletteDirty = false;
      buildBrushes();
    } else {
      paletteDirty = PALETTE_KEYS.some(key => rgbDiff(curPal[key], targetPal[key]) >= 1.2);
    }
  }

  function resize() {
    const w = canvas.clientWidth, h = canvas.clientHeight;
    if (!w || !h) return;
    const scale = Math.min(devicePixelRatio || 1, 960 / Math.max(w, h));
    const cw = Math.round(w * scale), ch = Math.round(h * scale);
    if (canvas.width !== cw) canvas.width = cw;
    if (canvas.height !== ch) canvas.height = ch;

    // Theme-specific insets and column widths are only measured on resize.
    const rect = canvas.getBoundingClientRect();
    if (!rect.width || !rect.height) return;
    const panel = lyrics?.getBoundingClientRect();
    const column = controls?.getBoundingClientRect();
    const split = window.innerWidth >= 600 && column?.width && panel?.width && panel?.height &&
      panel.left >= column.right - 1 && panel.left < rect.right;
    const area = split ? panel : rect;
    const sx = cw / rect.width, sy = ch / rect.height;
    left = (area.left - rect.left) * sx;
    top = (area.top - rect.top) * sy;
    width = area.width * sx;
    height = area.height * sy;
  }
  const observer = window.ResizeObserver && new ResizeObserver(resize);
  observer?.observe(canvas);
  if (lyrics) observer?.observe(lyrics);
  if (controls) observer?.observe(controls);
  window.addEventListener('resize', resize);
  resize();
  palette(null);

  function clear() {
    if (painted) ctx.clearRect(0, 0, canvas.width, canvas.height);
    painted = false;
    last = undefined;
  }

  function draw(frame, playing) {
    if (!options.enabled || !width || !height || reduced.matches) {
      clear();
      return false;
    }
    const canRead = !!(playing && wave?.ready);
    if (!canRead && !painted) return false;
    const bins = wave.bins, rate = wave.sampleRate;
    if (!envelope || envelope.bytes.length !== bins || envelope.rate !== rate) {
      envelope = new GlowEnvelope(bins, rate);
    }
    const e = envelope;
    const input = canRead && wave.read(e.bytes) ? wave : null;
    const dt = last == null ? 1 / 60 : Math.max(.001, Math.min(.05, (frame - last) / 1000));
    last = frame;
    if (isLightSurface() !== lightMode) {
      palette(rawColors);
    }
    if (paletteDirty) {
      const k = 1 - Math.exp(-dt * 7.5);
      let done = true;
      for (const key of PALETTE_KEYS) {
        stepRgb(curPal[key], targetPal[key], k);
        if (rgbDiff(curPal[key], targetPal[key]) >= 1.2) done = false;
      }
      if (done) {
        curPal = copyPalette(targetPal);
        paletteDirty = false;
      }
      buildBrushes();
    }
    e.spectrum(input, dt, options, backgroundSpeed(), canRead);
    if (!canRead && e.settled) {
      clear();
      return false;
    }
    ctx.clearRect(0, 0, canvas.width, canvas.height);
    painted = true;
    latestDesktopGlow = {
      energy: clamp(e.loud),
      beat: clamp(e.beatSoft),
      vocal: clamp(e.vocalEnergy || e.vocal || 0),
      high: clamp(e.high),
      bands: Array.from({ length: 12 }, (_, idx) => clamp(e.polarBands ? e.polarBands[idx] : (e.smoothed ? e.smoothed[idx] : 0))),
      palette: curPal ? {
        primary: curPal.outerPrimary.map(v => Math.round(v)),
        secondary: curPal.outerSecondary.map(v => Math.round(v)),
      } : null,
    };

    // OpenCT expresses radii in fractions of the shorter drawing edge.
    const unit = Math.min(width, height);
    const amp = options.amplitude;
    const active = options.opacity * e.active;
    const splitVocal = options.vocalRing !== false;
    const outerVocal = splitVocal ? 0 : e.vocal;
    const cx = options.x == null ? left + width * .5 : canvas.width * options.x;
    const cy = top + height * options.y;
    ctx.save();
    ctx.translate(cx, cy);
    ctx.scale(unit, unit);
    paint(ctx, halo,
      splitVocal ? .28 + amp * (e.loud * .06 + e.bass * .06 + e.beatSoft * .24 + e.rhythm * .20 + e.groove * .11 + e.pulse * .22)
        : .31 + amp * (e.loud * .24 + e.bass * .12 + e.beatSoft * .20 + outerVocal * .12 + e.pulse * .20),
      splitVocal ? Math.min(.48, (.05 + e.luma * .22 + e.beatSoft * .18 + e.rhythm * .16 + e.groove * .08 + e.pulse * .14) * active)
        : Math.min(.5, (.06 + e.luma * .38 + outerVocal * .23) * active));
    const orbit = .025 + amp * (e.mid * .10 + e.rhythm * .07 + e.beatSoft * .05);
    ctx.save();
    ctx.translate(Math.cos(e.orbit * TAU) * orbit, Math.sin(e.orbit * TAU) * orbit);
    paint(ctx, body, .25 + amp * (e.loud * .18 + e.mid * .18 + e.beatSoft * .10),
      Math.min(.38, (.04 + e.luma * .22 + e.mid * .10) * active));
    ctx.restore();

    ctx.save();
    ctx.rotate(e.phase * TAU);
    let outer = 0;
    for (let i = 0; i < POINTS; i++) {
      const angle = (i + 4) * TAU / POINTS, r = e.radius(i, amp, splitVocal);
      outer = Math.max(outer, r);
      x[i] = Math.cos(angle) * r;
      y[i] = Math.sin(angle) * r;
    }
    contour(ctx, x, y);
    paint(ctx, body, outer * 1.06,
      Math.min(.42, (.05 + e.luma * .26 + e.high * .08 + outerVocal * .13) * active), 'path');
    const rim = splitVocal
      ? Math.min(.52, (.06 + e.beatSoft * .36 + e.rhythm * .34 + e.groove * .16 + e.pulse * .52 + e.high * .14) * active)
      : Math.min(.5, (e.pulse * .58 + outerVocal * .85 + e.high * .12) * active);
    strokeSoftRim(ctx, rim, colorCss, midCss, highlightCss);
    if (!splitVocal) {
      ctx.save();
      ctx.scale(.80, .80);
      contour(ctx, x, y);
      paint(ctx, halo, outer * 1.04, Math.min(.36, (.04 + e.luma * .22 + e.bass * .08) * active), 'path');
      ctx.restore();
    }
    ctx.restore();

    paint(ctx, corona,
      splitVocal ? .29 + amp * (e.loud * .04 + e.bass * .05 + e.beatSoft * .22 + e.rhythm * .18 + e.groove * .10 + e.pulse * .20)
        : .32 + amp * (e.loud * .10 + e.bass * .08 + e.beatSoft * .22 + outerVocal * .10 + e.pulse * .19),
      Math.min(.46, (.04 + e.coronaLuma * .34 + (splitVocal ? e.rhythm * .12 : 0) + outerVocal * .31) * active), 'circle', .46);
    for (const { progress, strength } of e.waves) {
      if (!progress) continue;
      const fade = (1 - progress) ** 2;
      paint(ctx, ripple, .32 + (1 - fade) * (.16 + .44 * amp),
        Math.min(.40, Math.min(1, progress / .18) * fade * strength * .38 * active), 'circle', .56);
    }

    if (splitVocal && e.vocalPresence > .004) {
      const vActive = active * e.vocalPresence;
      paint(ctx, vocalCore, .11 + amp * (e.vocalEnergy * .22 + e.vocalPulse * .14),
        Math.min(.48, (.08 + e.vocalEnergy * .38 + e.vocalPulse * .12) * vActive));
      ctx.save();
      ctx.rotate(-e.vocalPhase * TAU);
      let innerMax = 0;
      for (let i = 0; i < POINTS; i++) {
        const angle = i * TAU / POINTS, r = e.innerRadius(i, amp);
        innerMax = Math.max(innerMax, r);
        ix[i] = Math.cos(angle) * r;
        iy[i] = Math.sin(angle) * r;
      }
      contour(ctx, ix, iy);
      paint(ctx, vocalBody, innerMax * 1.05,
        Math.min(.46, (.09 + e.vocalEnergy * .34 + e.vocalPulse * .12) * vActive), 'path');
      strokeSoftRim(ctx, Math.min(.72, (.20 + e.vocalEnergy * .78 + e.vocalPulse * .35) * vActive),
        vocalCss, vocalMidCss, vocalHiCss, .78);
      ctx.restore();
    }
    ctx.restore();
    return true;
  }

  function update() {
    options = readGlow();
    if (!options.enabled) clear();
    else onWake?.();
  }
  function onReduced() {
    if (reduced.matches) clear();
    else onWake?.();
  }
  document.addEventListener('cm-player-glow', update);
  reduced.addEventListener?.('change', onReduced);
  return {
    draw, clear, palette,
    seekReset() { envelope?.resetVocal(); },
    reset() { clear(); envelope = null; },
    destroy() {
      observer?.disconnect();
      window.removeEventListener('resize', resize);
      document.removeEventListener('cm-player-glow', update);
      reduced.removeEventListener?.('change', onReduced);
      clear();
    },
  };
}
