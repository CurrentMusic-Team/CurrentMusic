// OpenCT 0.8.11, LyricsPlaybackClock / KaraokeTimeline. Ported to DOM time in ms.
// Adapted from Mimikyu (MIT) and accompanist-lyrics-ui (Apache-2.0).
// Upstream revisions and changes are recorded in THIRD_PARTY_NOTICES.md.
const clamp = value => Math.max(0, Math.min(1, value));

// Only project display time. Never feed this value into seeks, statistics or audio.
export class LyricsClock {
  reset() { this.frame = undefined; }

  read(frame, position, rate = 1) {
    const fresh = this.frame == null || frame - this.frame > 750 || rate !== this.rate;
    if (!fresh && frame <= this.frame) return this.time;
    const elapsed = fresh ? 0 : frame - this.frame;
    this.frame = frame;
    this.rate = rate;
    const predicted = fresh ? 0 : this.time + elapsed * rate;
    if (fresh || frame - this.sample >= 48) {
      const source = position();
      this.sample = frame;
      if (fresh || source !== this.source) {
        this.source = source;
        this.error = source - predicted;
        if (fresh || Math.abs(this.error) > 750 * Math.max(1, rate)) {
          this.error = 0;
          this.time = source;
          return source;
        }
      }
    }
    const correction = this.error * (1 - Math.exp(-elapsed / 120));
    this.error -= correction;
    this.time = Math.max(this.time, Math.min(predicted + correction, this.source + 500 * rate));
    return this.time;
  }
}

// Preserve explicit word ends (including gaps). Never mix two different tokenizations.
export function lyricWords(line, nextStart, estimate) {
  const valid = words => words?.length && words.every((w, i) =>
    typeof w?.text === 'string' && Number.isFinite(w.start) && w.end > w.start &&
    Number.isFinite(w.end) && (!i || w.start >= words[i - 1].start)) &&
    words.map(w => w.text).join('') === line.txt;
  if (Array.isArray(line.words) && valid(line.words)) return line.words;
  const end = nextStart > line.t ? Math.min(nextStart, line.t + 8000) : line.t + 5000;
  if (Array.isArray(line.w)) {
    const points = line.w.map((point, i) => ({
      start: point?.[0], text: point?.[1],
      end: line.w[i + 1]?.[0] ?? Math.max(point?.[0] + 80, end),
    }));
    if (valid(points)) return points;
  }
  // Without word timestamps a single measured sweep covers the entire line.
  return estimate ? [{ start: line.t, end, text: line.txt }] : [];
}

export class SweepCursor {
  constructor(segments, fade) {
    this.segments = segments;
    this.index = 0;
    this.previous = -Infinity;
    const direction = segments[0].to < segments[0].from ? -1 : 1;
    this.extension = direction * fade;
  }

  center(time) {
    const s = this.segments;
    if (time < this.previous || time - this.previous > 1000) {
      let lo = 0, hi = s.length;
      while (lo < hi) {
        const mid = (lo + hi) >>> 1;
        if (s[mid].start <= time) lo = mid + 1;
        else hi = mid;
      }
      this.index = Math.max(0, lo - 1);
    }
    while (this.index + 1 < s.length && s[this.index + 1].start <= time) this.index++;
    this.previous = time;
    const { start, end, from, to } = s[this.index];
    const first = this.index === 0 ? from - this.extension : from;
    const last = this.index === s.length - 1 ? to + this.extension : to;
    return first + (last - first) * clamp((time - start) / (end - start));
  }
}

// Split a wrapped word by measured width, then merge contiguous, non-overlapping
// segments. Normally an entire line has just one cursor, even for fast rap.
export function groupSweeps(words, measure) {
  const groups = [];
  let offset = 0, group;
  for (const word of words) {
    const parts = measure(offset, offset + word.text.length);
    offset += word.text.length;
    const width = parts.reduce((sum, r) => sum + (r.right - r.left), 0);
    let start = word.start, advance = 0;
    for (const part of parts) {
      const { left, right, top, bottom, rtl } = part;
      advance += right - left;
      const end = part === parts[parts.length - 1] ? word.end
        : word.start + (word.end - word.start) * (advance / width);
      const from = rtl ? right : left;
      const to = rtl ? left : right;
      if (!group || group.rtl !== rtl || group.end > start || Math.abs(group.to - from) > 1 ||
          top >= group.bottom || bottom <= group.top) {
        group = { left, right, top, bottom, rtl, segments: [] };
        groups.push(group);
      }
      group.left = Math.min(group.left, left);
      group.right = Math.max(group.right, right);
      group.top = Math.min(group.top, top);
      group.bottom = Math.max(group.bottom, bottom);
      group.end = end;
      group.to = to;
      group.segments.push({ from, to, start, end });
      start = end;
    }
  }
  return groups;
}
