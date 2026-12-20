// OpenCT's cross-platform lyric search, limited to the two best recordings.
// The source's own text and timing remain visible while this runs.
import { api } from './api.js';
import { kugouRequest, kugouSong } from './kugou.js';
import { cleanLyricAux, timedLyrics } from './lyric-timeline.js';

const key = text => String(text || '').toLowerCase().replace(/[\s·・.,，。!！?？:：;；'"“”‘’()（）\[\]【】<>《》/\\\-—_~～]+/g, '');
// Keep the native PlayerLyrics credit filter, including its leading-whitespace tolerance.
const CREDITS = /^\s*(?:(?:作词|作詞|作曲|编曲|編曲|制作|製作|监制|監制|录音|錄音|混音|母带|母帶|和声|和聲|和音|合声|配唱|出品|演唱|原唱|翻唱|歌词|歌詞|吉他|贝斯|貝斯|鼓|弦乐|弦樂|键盘|鍵盤|统筹|統籌|企划|企劃|宣发|宣發|发行|發行|音乐制作|OP|SP|Lyricist|Composer|Arranger|Producer|Lyrics|Music|Vocal|Guitar|Bass|Drum|Mix|Master)[^:：\n]{0,36}|(?:词|詞|曲)(?:\s*[A-Za-z][A-Za-z\s/]{0,24})?)\s*[:：]/i;
const ARTIST_SPLIT = /\s*(?:\/|,|、|&|feat\.?|ft\.?)\s*/i;
const PRIMARY_ARTIST_SPLIT = /\s*(?:\/|,|、|&)\s*/;

function trackArtists(value) {
  if (Array.isArray(value)) {
    return value.map(item => typeof item === 'string' ? item : item?.name).filter(Boolean).join(' / ');
  }
  return String(value || '');
}

function artists(value) {
  return trackArtists(value).split(ARTIST_SPLIT).map(name => name.trim()).filter(Boolean);
}

function durationMs(song) {
  const value = Number(song?.duration ?? song?.durationMs);
  return Number.isFinite(value) && value > 0 ? value : 0;
}

function commonLength(a, b) {
  const row = new Uint16Array(b.length + 1);
  for (let i = 0; i < a.length; i++) {
    let diagonal = 0;
    for (let j = 1; j <= b.length; j++) {
      const prev = row[j];
      row[j] = a[i] === b[j - 1] ? diagonal + 1 : Math.max(prev, row[j - 1]);
      diagonal = prev;
    }
  }
  return row[b.length];
}

function similarity(a, b) {
  a = a.slice(0, 1200);
  b = b.slice(0, 1200);
  if (!a.length || !b.length) return 0;
  return 2 * commonLength(a, b) / (a.length + b.length);
}

export function crossMatchScore(song, candidate) {
  const a = key(song?.name), b = key(candidate?.name);
  if (!a || !b) return -1;
  const first = durationMs(song), second = durationMs(candidate);
  const delta = first && second ? Math.abs(first - second) : null;
  if (delta !== null && delta > 6500) return -1;
  const title = a.includes(b) || b.includes(a) ? Math.min(a.length, b.length) / Math.max(a.length, b.length)
    : similarity(a, b);
  if (title < .65) return -1;
  const target = artists(song?.artists).map(key).filter(Boolean);
  const found = artists(candidate?.artists).map(key).filter(Boolean);
  if (target.length && !(found.length ? target.some(x => found.some(y =>
    x === y || (Math.min(x.length, y.length) >= 2 && (x.includes(y) || y.includes(x)))))
    : delta !== null && delta <= 5000)) return -1;
  return title + (found.length ? .2 : 0) + (delta == null ? 0 : .25 * (1 - delta / 6500));
}

function body(lines) {
  return (Array.isArray(lines) ? lines : []).slice(0, 2000).filter((line, i) =>
    !CREDITS.test(String(line?.txt || '').trim()) &&
    (i || line.t > 1500 || !String(line.txt).includes(' - '))).map(line => key(line.txt)).filter(Boolean);
}

export function lyricBodiesMatch(base, candidate) {
  // Plain/untimed reference documents have no timing order to contradict.
  if (base?.hasTimestamps === false) return true;
  const a = body(base?.lines);
  if (a.length < 3) return true;
  const b = body(candidate?.lines);
  if (!b.length) return false;
  if (2 * commonLength(a, b) > Math.max(a.length, b.length)) return true;
  const x = a.join(''), y = b.join('');
  const min = Math.min(x.length, y.length), max = Math.max(x.length, y.length);
  return min >= 40 && max > 0 && min / max >= .72 && similarity(x, y) >= .78;
}

export function mergeCrossLyrics(base, candidate) {
  const remaining = new Set(base?.lines || []);
  const lines = candidate.lines.map(line => {
    const text = key(line.txt);
    let best, distance = Infinity;
    for (const row of remaining) {
      const delta = Math.abs(line.t - row.t);
      const exact = key(row.txt) === text;
      if (!exact && delta > 600) continue;
      const rank = exact ? delta : delta + 1e9;
      if (rank < distance) { best = row; distance = rank; }
    }
    if (!best) return line;
    remaining.delete(best);
    return {
      ...line,
      trans: cleanLyricAux(line.trans) || cleanLyricAux(best.trans),
      roma: cleanLyricAux(line.roma) || cleanLyricAux(best.roma),
    };
  });
  return { ...candidate, lines, crossMatched: true };
}

function providersFor(song) {
  switch (song?.provider) {
    case 'kugou': return ['netease'];
    case 'qqmusic': case 'qq': return ['netease', 'kugou'];
    case 'ytmusic': return ['netease', 'kugou'];
    case 'bilibili': return ['kugou', 'netease'];
    default: return ['kugou'];
  }
}

async function lookup(song, base, query, provider, signal) {
  const kg = provider === 'kugou';
  let tracks;
  if (kg) {
    const found = await kugouRequest('catalog.search', { query, kind: 'song', offset: 0, limit: 6 }, signal);
    tracks = (found?.items || []).map(kugouSong).filter(Boolean);
  } else {
    const found = await api.search(query, 0, 6, 'song', { signal });
    tracks = (found?.songs || []).filter(Boolean);
  }
  const ranked = tracks.map(track => ({ track, rank: crossMatchScore(song, track) }))
    .filter(item => item.rank > 0).sort((a, b) => b.rank - a.rank).slice(0, 2);
  for (const { track } of ranked) {
    if (signal?.aborted) break;
    try {
      const raw = kg ? await kugouRequest('track.lyrics', { id: track.kugou_id }, signal)
        : await api.lyric(track.ncm_id, true, signal);
      const candidate = timedLyrics(raw);
      if (candidate.wordLevel && lyricBodiesMatch(base, candidate)) return mergeCrossLyrics(base, candidate);
    } catch { /* The second recording may still have a usable axis. */ }
  }
  return null;
}

export async function findVerbatim(song, base, current) {
  const title = String(song?.name || '').trim();
  const primary = trackArtists(song?.artists).split(PRIMARY_ARTIST_SPLIT).map(value => value.trim()).filter(Boolean)[0] || '';
  const query = [title, primary].filter(Boolean).join(' ').slice(0, 60);
  const reference = base || { lines: [] };
  if (!title || !query || reference.wordLevel || reference.instrumental) return null;
  for (const provider of providersFor(song)) {
    if (current && !current()) break;
    const controller = typeof AbortController === 'function' ? new AbortController() : null;
    let timer;
    try {
      const timeout = new Promise(resolve => { timer = setTimeout(() => resolve(null), 4500); });
      const result = await Promise.race([lookup(song, reference, query, provider, controller?.signal), timeout]);
      if (result) return result;
    } catch { /* Retain the original track if a secondary catalogue is unavailable. */ }
    finally {
      clearTimeout(timer);
      controller?.abort();
    }
  }
  return null;
}
