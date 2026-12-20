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

// OpenCT PlayerLyrics: preserve real ends, coalesce repeated onsets, then
// fall back to point timings only if the complete text still matches.
function axis(raw, line, end, points) {
  if (!Array.isArray(raw)) return [];
  const words = [];
  for (const item of raw) {
    const time = points ? item?.[0] : item?.start;
    const text = points ? item?.[1] : item?.text;
    if (!Number.isFinite(time) || time < 0 || typeof text !== 'string' || !text) continue;
    if (!points && (!Number.isFinite(item.end) || item.end <= time)) continue;
    const start = Math.max(line.t || 0, time);
    const last = words[words.length - 1];
    if (last && start <= last.start) {
      last.text += text;
      if (!points) last.end = Math.max(last.end, item.end);
    } else {
      if (points && last) last.end = start;
      words.push({ start, end: points ? Math.max(start + 80, end) : Math.max(start + 1, item.end), text });
    }
  }
  return words.map(word => word.text).join('') === line.txt ? words : [];
}

export function lyricWords(line, nextStart, estimate) {
  const start = line.t || 0;
  const end = nextStart > start ? Math.min(nextStart, start + 8000) : start + 5000;
  const objects = axis(line.words, line, end, false);
  if (objects.length) return objects;
  const points = axis(line.w, line, end, true);
  if (points.length || !estimate) return points;
  // The native estimate advances one CJK glyph or Latin word at a time.
  const tokens = line.txt.match(/[A-Za-z0-9]+(?:['’\-][A-Za-z0-9]+)*|[\s\S]/gu) || [];
  const weights = tokens.map(text => Math.max(.35, text.trim().length));
  const unit = Math.max(500, end - start) / Math.max(1, weights.reduce((a, b) => a + b, 0));
  let cursor = start;
  return tokens.map((text, i) => {
    const from = Math.floor(cursor);
    cursor += unit * weights[i];
    return { text, start: from, end: Math.max(from + 1, Math.floor(cursor)) };
  });
}

// Validate the actual axes before trusting wordLevel. This is run once per
// response, never from the animation loop. Keep estimates out of real tracks.
export function cleanLyricAux(value) {
  if (typeof value !== 'string') return '';
  const trimmed = value.trim();
  if (!trimmed || /^[/／]{2,}$/.test(trimmed.replace(/\s+/g, ''))) return '';
  return trimmed;
}

export function timedLyrics(data) {
  if (!Array.isArray(data?.lines)) throw new TypeError('歌词格式无效');
  const raw = data.lines.slice(0, 2000).filter(row => row &&
    typeof row.txt === 'string' && row.txt.trim() && Number.isFinite(row.t) && row.t >= 0);
  const hasTimestamps = data.hasTimestamps !== false;
  let rows = raw;
  if (hasTimestamps) {
    const seen = new Set();
    rows = raw.slice().sort((a, b) => a.t - b.t).filter(row => {
      const key = row.t + '\u0000' + row.txt;
      if (seen.has(key)) return false;
      seen.add(key);
      return true;
    });
  }
  const timed = hasTimestamps && !data.instrumental;
  const lines = rows.map((row, i) => {
    const text = String(row.txt).slice(0, 4000);
    const trans = cleanLyricAux(row.trans);
    const roma = cleanLyricAux(row.roma);
    const line = { ...row, txt: text, trans, roma };
    if (!timed) return { ...line, words: [] };
    const start = row.t, next = rows[i + 1]?.t;
    const end = next > start ? Math.min(next, start + 8000) : start + 5000;
    const objects = axis(line.words, line, end, false);
    const points = objects.length ? [] : axis(line.w, line, end, true);
    return { ...line, words: objects.length ? objects : points };
  });
  // A line-wide token is not evidence of word-level timing. Keep estimates
  // out of real verbatim tracks, but preserve them when the platform supplied them.
  const real = lines.filter(row => !row.wSynth && row.words.length > 1).length;
  const wordLevel = !!real && (!!data.wordLevel || real >= Math.max(2, Math.floor(lines.length / 2)));
  if (wordLevel) {
    for (const line of lines) {
      if (!line.wSynth) continue;
      line.words = [];
      delete line.w;
      delete line.wSynth;
    }
  }
  return { ...data, wordLevel, lines };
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
