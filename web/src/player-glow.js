import { readGlow } from './glow-preferences.js';
import { backgroundSpeed } from './player-background.js';
import { GlowEnvelope } from './glow-envelope.js';

const POINTS = 48;
const TAU = Math.PI * 2;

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

function ring(ctx, color, wave = false) {
  const brush = ctx.createRadialGradient(0, 0, 0, 0, 0, 1);
  brush.addColorStop(wave ? .56 : .46, 'transparent');
  brush.addColorStop(wave ? .72 : .67, '#fff');
  brush.addColorStop(wave ? .84 : .77, color);
  brush.addColorStop(1, 'transparent');
  return brush;
}

function paint(ctx, brush, radius, alpha, path = false) {
  if (alpha <= .004) return;
  ctx.save();
  ctx.scale(radius, radius);
  ctx.globalAlpha = alpha;
  ctx.fillStyle = brush;
  if (path) ctx.fill();
  else ctx.fillRect(-1, -1, 2, 2);
  ctx.restore();
}

// Canvas belongs to the backdrop, independent of cover/lyrics paging. The
// player owns the frame loop. No extra AudioContext, audio sink or RAF.
export function createPlayerGlow(canvas, wave) {
  const ctx = canvas.getContext('2d');
  if (!ctx) return null;
  const reduced = matchMedia('(prefers-reduced-motion: reduce)');
  const x = new Float32Array(POINTS), y = new Float32Array(POINTS);
  const player = canvas.closest('#playerOverlay');
  const lyrics = player.querySelector('#plLyric');
  const controls = player.querySelector('.pl-left, .lp-left');
  let envelope, last, options = readGlow(), painted = false;
  let halo, body, corona, ripple, color;
  let left = 0, top = 0, width = 0, height = 0;

  function palette(colors) {
    color = colors?.primary || '#9b87f5';
    const accent = colors?.accent || '#89d5ff';
    halo = radial(ctx, color, accent);
    body = radial(ctx, accent, color);
    corona = ring(ctx, color);
    ripple = ring(ctx, accent, true);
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
    const panel = lyrics.getBoundingClientRect();
    const column = controls.getBoundingClientRect();
    const split = window.innerWidth >= 600 && column.width && panel.width && panel.height &&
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
  observer?.observe(lyrics);
  observer?.observe(controls);
  window.addEventListener('resize', resize);
  resize();
  palette(null);

  function clear() {
    if (painted) ctx.clearRect(0, 0, canvas.width, canvas.height);
    painted = false;
    last = undefined;
  }

  function draw(frame, playing) {
    if (!options.enabled || !width || !height || reduced.matches) return clear();
    if (!playing && !painted) return false;
    const bins = wave.bins, rate = wave.sampleRate;
    if (!envelope || envelope.bytes.length !== bins || envelope.rate !== rate) {
      envelope = new GlowEnvelope(bins, rate);
    }
    const e = envelope;
    const input = playing && wave.ready && wave.read(e.bytes) ? wave : null;
    const dt = last == null ? 1 / 60 : Math.max(.001, Math.min(.05, (frame - last) / 1000));
    last = frame;
    e.spectrum(input, dt, options, backgroundSpeed(), playing);
    if (!playing && e.settled) return clear();
    ctx.clearRect(0, 0, canvas.width, canvas.height);
    painted = true;


    // OpenCT expresses radii in fractions of the shorter drawing edge.
    const unit = Math.min(width, height);
    const amp = options.amplitude;
    const active = options.opacity * e.active;
    ctx.save();
    ctx.translate(left + width * (options.x ?? .5), top + height * options.y);
    ctx.scale(unit, unit);
    paint(ctx, halo, .31 + amp * (e.loud * .24 + e.bass * .12 + e.beat * .20 + e.vocal * .12 + e.pulse * .20),
      Math.min(.5, (.06 + e.luma * .38 + e.vocal * .23) * active));
    const orbit = .025 + amp * (e.mid * .10 + e.beat * .06);
    ctx.save();
    ctx.translate(Math.cos(e.orbit * TAU) * orbit, Math.sin(e.orbit * TAU) * orbit);
    paint(ctx, body, .25 + amp * (e.loud * .18 + e.mid * .18 + e.beat * .10),
      Math.min(.38, (.04 + e.luma * .22 + e.mid * .10) * active));
    ctx.restore();

    ctx.rotate(e.phase * TAU);
    let outer = 0;
    for (let i = 0; i < POINTS; i++) {
      const angle = (i + 4) * TAU / POINTS, r = e.radius(i, amp);
      outer = Math.max(outer, r);
      x[i] = Math.cos(angle) * r;
      y[i] = Math.sin(angle) * r;
    }
    contour(ctx, x, y);
    paint(ctx, body, outer * 1.06,
      Math.min(.42, (.05 + e.luma * .26 + e.high * .08 + e.vocal * .13) * active), true);
    const rim = Math.min(.5, (e.pulse * .58 + e.vocal * .85 + e.high * .12) * active);
    if (rim > .004) {
      ctx.globalAlpha = rim * .34;
      ctx.lineWidth = .044;
      ctx.strokeStyle = color;
      ctx.stroke();
      ctx.globalAlpha = rim;
      ctx.lineWidth = .009;
      ctx.strokeStyle = '#fff';
      ctx.stroke();
    }
    ctx.save();
    ctx.scale(.80, .80);
    contour(ctx, x, y);
    paint(ctx, halo, outer * 1.04, Math.min(.36, (.04 + e.luma * .22 + e.bass * .08) * active), true);
    ctx.restore();

    paint(ctx, corona, .32 + amp * (e.loud * .10 + e.bass * .08 + e.beat * .22 + e.vocal * .10 + e.pulse * .19),
      Math.min(.46, (.04 + e.coronaLuma * .36 + e.vocal * .31) * active));
    for (const { progress, strength } of e.waves) {
      if (!progress) continue;
      const fade = (1 - progress) ** 2;
      paint(ctx, ripple, .32 + (1 - fade) * (.16 + .44 * amp),
        Math.min(.40, Math.min(1, progress / .18) * fade * strength * .38 * active));
    }
    ctx.restore();
    return true;
  }

  function update() {
    options = readGlow();
    if (!options.enabled) clear();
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
