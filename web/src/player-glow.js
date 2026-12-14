import { GlowEnvelope } from './glow-envelope.js';

const POINTS = 48;
const TAU = Math.PI * 2;

export function glowEnabled() {
  return localStorage.getItem('cm.playerGlow') !== '0';
}

export function setGlowEnabled(enabled) {
  localStorage.setItem('cm.playerGlow', enabled ? '1' : '0');
  document.dispatchEvent(new Event('cm-player-glow'));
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

// Canvas belongs to the backdrop, independent of cover/lyrics paging. The
// player owns the frame loop. No extra AudioContext, audio sink or RAF.
export function createPlayerGlow(canvas, wave) {
  const ctx = canvas.getContext('2d');
  if (!ctx) return null;
  const reduced = matchMedia('(prefers-reduced-motion: reduce)');
  const x = new Float32Array(POINTS), y = new Float32Array(POINTS);
  let envelope, last, enabled = glowEnabled(), painted = false;
  let halo, corona, color;

  function palette(colors) {
    color = colors?.primary || '#9b87f5';
    const accent = colors?.accent || '#89d5ff';
    halo = radial(ctx, color, accent);
    corona = radial(ctx, accent, color);
  }

  function resize() {
    const w = canvas.clientWidth, h = canvas.clientHeight;
    if (!w || !h) return;
    const scale = Math.min(devicePixelRatio || 1, 960 / Math.max(w, h));
    canvas.width = Math.round(w * scale);
    canvas.height = Math.round(h * scale);
  }
  const observer = window.ResizeObserver && new ResizeObserver(resize);
  if (observer) observer.observe(canvas);
  else window.addEventListener('resize', resize);
  resize();
  palette(null);

  function clear() {
    if (painted) ctx.clearRect(0, 0, canvas.width, canvas.height);
    painted = false;
    last = undefined;
  }

  function draw(frame) {
    if (!enabled || reduced.matches || !wave.ready) return clear();
    const bins = wave.bins, rate = wave.sampleRate;
    if (!envelope || envelope.bytes.length !== bins || envelope.rate !== rate) {
      envelope = new GlowEnvelope(bins, rate);
    }
    const e = envelope;
    if (!wave.read(e.bytes)) return clear();
    const dt = last == null ? 1 / 60 : Math.max(.001, Math.min(.05, (frame - last) / 1000));
    last = frame;
    e.spectrum(wave, dt);
    const w = canvas.width, h = canvas.height;
    ctx.clearRect(0, 0, w, h);
    painted = true;
    if (e.luma < .002 && e.vocal < .002) return;

    const unit = Math.min(w, h);
    ctx.save();
    ctx.translate(w / 2, h / 2);
    ctx.rotate(e.phase * TAU);
    const radius = unit * (.31 + e.loud * .24 + e.bass * .12 + e.beat * .20 + e.vocal * .12 + e.pulse * .20);
    ctx.save();
    ctx.scale(radius, radius);
    ctx.globalAlpha = Math.min(.5, e.luma * .38 + e.vocal * .23);
    ctx.fillStyle = halo;
    ctx.fillRect(-1, -1, 2, 2);
    ctx.restore();

    let outer = 0;
    for (let i = 0; i < POINTS; i++) {
      const angle = (i + 4) * TAU / POINTS, r = e.radius(i) * unit;
      outer = Math.max(outer, r);
      x[i] = Math.cos(angle) * r;
      y[i] = Math.sin(angle) * r;
    }
    contour(ctx, x, y);
    ctx.save();
    ctx.scale(outer * 1.06, outer * 1.06);
    ctx.globalAlpha = Math.min(.42, e.luma * .26 + e.polar[9] * .08 + e.vocal * .13);
    ctx.fillStyle = corona;
    ctx.fill();
    ctx.restore();
    const rim = Math.min(.5, e.pulse * .58 + e.vocal * .85 + e.polar[9] * .12);
    ctx.globalAlpha = rim * .34;
    ctx.lineWidth = unit * .044;
    ctx.strokeStyle = color;
    ctx.stroke();
    ctx.globalAlpha = rim;
    ctx.lineWidth = unit * .009;
    ctx.strokeStyle = '#fff';
    ctx.stroke();
    ctx.restore();
  }

  function update() {
    enabled = glowEnabled();
    if (!enabled) clear();
  }
  document.addEventListener('cm-player-glow', update);
  return {
    draw, clear, palette,
    reset() { clear(); envelope = null; },
    destroy() {
      observer?.disconnect();
      window.removeEventListener('resize', resize);
      document.removeEventListener('cm-player-glow', update);
      clear();
    },
  };
}
