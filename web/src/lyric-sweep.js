// DOM adaptation of OpenCT KaraokeText (accompanist-lyrics-ui, Apache-2.0).
// Measure the original text node, retaining kerning, browser wrapping and selection.
import { SweepCursor, groupSweeps } from './lyric-timeline.js';

function measureWords(el, words) {
  const text = el.firstChild;
  const bounds = el.getBoundingClientRect();
  if (!text || !bounds.width || !bounds.height) return [];
  const scaleX = el.offsetWidth / bounds.width;
  const scaleY = el.offsetHeight / bounds.height;
  const range = document.createRange();
  return groupSweeps(words, (start, end) => {
    range.setStart(text, start);
    range.setEnd(text, end);
    const rects = Array.from(range.getClientRects()).filter(r => r.width > 0 && r.height > 0);
    // Range rects follow logical order. Detect direction from the first glyph
    // in each fragment, including RTL text embedded in a Latin paragraph.
    const parts = [];
    let cursor = start;
    for (const rect of rects) {
      let rtl = false;
      while (cursor < end) {
        const first = cursor;
        cursor += text.data.codePointAt(first) > 0xffff ? 2 : 1;
        range.setStart(text, first);
        range.setEnd(text, cursor);
        const glyph = range.getBoundingClientRect();
        if (!glyph.width || glyph.top >= rect.bottom || glyph.bottom <= rect.top ||
            glyph.left < rect.left - 1 || glyph.right > rect.right + 1) continue;
        rtl = glyph.width >= rect.width - 1
          ? /[\u0590-\u08ff\ufb1d-\ufeff]/.test(text.data[first])
          : glyph.left - rect.left > rect.right - glyph.right;
        break;
      }
      parts.push({
        left: (rect.left - bounds.left) * scaleX, right: (rect.right - bounds.left) * scaleX,
        top: (rect.top - bounds.top) * scaleY, bottom: (rect.bottom - bounds.top) * scaleY, rtl,
      });
    }
    return parts;
  });
}

function maskLayer(group, single) {
  const { left, top, right, bottom, rtl, segments } = group;
  const fade = Math.min((bottom - top) * .28, (right - left) / 2);
  const cursor = new SweepCursor(segments, fade);
  const origin = single ? 0 : left;
  const position = single ? '' : ' ' + left + 'px ' + top + 'px / ' +
    (right - left) + 'px ' + (bottom - top) + 'px no-repeat';
  const dim = 'rgba(0,0,0,.38)';
  const before = rtl ? dim : '#000', after = rtl ? '#000' : dim;
  let previous, value;
  return time => {
    const center = cursor.center(time) - origin;
    if (center !== previous) {
      previous = center;
      value = 'linear-gradient(90deg,' + before + ' ' + (center - fade).toFixed(2) +
        'px,' + after + ' ' + (center + fade).toFixed(2) + 'px)' + position;
    }
    return value;
  };
}

// One mask on the original text, not a second accessibility tree or a span per letter.
export function createLyricSweep() {
  const prop = 'mask' in document.documentElement.style ? 'mask' : 'webkitMask';
  let active, layers, previous, width, height, lastTime;
  // Font scaling and split panels can reflow text without a window resize.
  const observer = window.ResizeObserver && new ResizeObserver(() => {
    if (!active || (width === active.offsetWidth && height === active.offsetHeight)) return;
    const el = active, words = activeWords;
    reset();
    if (el.isConnected) paint(el, words, lastTime);
  });
  let activeWords;
  function reset() {
    if (active) active.style[prop] = '';
    observer?.disconnect();
    active = activeWords = layers = previous = null;
  }
  function paint(el, words, time) {
    if (!el || !words.length) return reset();
    lastTime = time;
    if (el !== active || words !== activeWords) {
      reset();
      const groups = measureWords(el, words);
      if (!groups.length) return;
      layers = groups.map(group => maskLayer(group, groups.length === 1));
      active = el;
      activeWords = words;
      width = el.offsetWidth;
      height = el.offsetHeight;
      observer?.observe(el);
    }
    let value = layers[0](time);
    for (let i = 1; i < layers.length; i++) value += ',' + layers[i](time);
    if (value !== previous) active.style[prop] = previous = value;
  }
  return { paint, reset };
}
