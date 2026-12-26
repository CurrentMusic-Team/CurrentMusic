import { auth, call, settings } from './api.js';

const VIDEO_ID = /^[A-Za-z0-9_-]{11}$/;
const MEDIA_TICKET = /^[A-Za-z0-9_-]{32}$/;
const ASCII_POLLUTION = /\b(?:live|cover|remix|dj|karaoke|ktv|instrumental|acoustic|sped\s*up|slowed|nightcore|8d|piano\s*version)\b/i;
const CJK_POLLUTION = /(翻唱|伴奏|纯音乐|純音樂|吉他版|钢琴版|鋼琴版|现场版|現場版)/;
const CAP_OK_TTL = 5 * 60 * 1000;
const CAP_FAIL_TTL = 60 * 1000;

let capabilityCache = { base: '', at: 0, ok: false, data: null };

export function ytmusicMediaUrl(value) {
  const base = new URL(settings.base);
  const url = new URL(value);
  const prefix = base.pathname.replace(/\/$/, '') + '/ytmusic/media/';
  if (url.protocol !== 'https:' || url.origin !== base.origin || url.username || url.password || url.search || url.hash ||
      !url.pathname.startsWith(prefix) || !MEDIA_TICKET.test(url.pathname.slice(prefix.length))) {
    throw new Error('YouTube Music 未返回有效的流声引擎播放地址');
  }
  return url.href;
}

export function preferredYtmusicFormat() {
  if (typeof Audio !== 'undefined') {
    try {
      const support = new Audio().canPlayType?.('audio/webm; codecs="opus"');
      if (support === 'probably' || support === 'maybe') return 'auto';
    } catch { /* Fall back to m4a for restrictive browsers. */ }
  }
  return 'm4a';
}

export async function ytmusicCapabilities({ force = false } = {}) {
  const base = settings.base;
  if (!base) return null;
  const now = Date.now();
  if (!force && capabilityCache.base === base) {
    const ttl = capabilityCache.ok ? CAP_OK_TTL : CAP_FAIL_TTL;
    if (now - capabilityCache.at < ttl) return capabilityCache.data;
  }
  try {
    const data = await call('GET', '/ytmusic/capabilities', { base, auth: false, redirect: 'error' });
    if (settings.base === base) capabilityCache = { base, at: now, ok: true, data };
    return data;
  } catch {
    if (settings.base === base) capabilityCache = { base, at: now, ok: false, data: null };
    return null;
  }
}

export function resetYtmusicCapabilityCache() {
  capabilityCache = { base: '', at: 0, ok: false, data: null };
}

function normalizeTitle(text) {
  return String(text || '')
    .normalize('NFKC')
    .toLowerCase()
    .replace(/\([^)]*\)|\[[^\]]*\]|【[^】]*】|（[^）]*）/g, ' ')
    .replace(/[^\p{L}\p{N}]+/gu, ' ')
    .trim();
}

function compactText(text) {
  return String(text || '')
    .normalize('NFKC')
    .toLowerCase()
    .replace(/[^\p{L}\p{N}]/gu, '');
}

function pollutionTags(text) {
  const value = String(text || '').normalize('NFKC');
  const tags = new Set();
  const ascii = value.match(new RegExp(ASCII_POLLUTION.source, 'gi')) || [];
  for (const hit of ascii) tags.add(hit.toLowerCase().replace(/\s+/g, ' '));
  const cjk = value.match(new RegExp(CJK_POLLUTION.source, 'g')) || [];
  for (const hit of cjk) tags.add(hit);
  return tags;
}

function textOverlapScore(left, right) {
  const a = compactText(left);
  const b = compactText(right);
  if (!a || !b) return 0;
  if (a === b) return 1;
  if (a.includes(b) || b.includes(a)) return 0.85;
  const charsA = new Set(a);
  const charsB = new Set(b);
  let shared = 0;
  for (const ch of charsA) if (charsB.has(ch)) shared++;
  return shared / Math.max(charsA.size, charsB.size);
}

export function primaryArtistName(artists) {
  return String(artists || '').split(/[\/、,，&]/)[0].trim();
}

export function buildYtmusicQuery(meta) {
  const title = normalizeTitle(meta?.name) || String(meta?.name || '').trim();
  const artist = primaryArtistName(meta?.artists);
  return [title, artist].filter(Boolean).join(' ').slice(0, 120).trim();
}

export function rankMatchingTracks(
  items,
  meta,
  { getId = c => c?.id, getDuration = c => c?.durationMs, idPattern = VIDEO_ID, limit = 10 } = {},
) {
  if (!Array.isArray(items) || !items.length || !meta?.name) return [];
  const origTags = pollutionTags(meta.name);
  const origTitle = normalizeTitle(meta.name) || meta.name;
  const origArtist = primaryArtistName(meta.artists);
  const expectedMs = Number(meta.duration) || 0;
  const maxDiff = expectedMs > 0 ? Math.max(5000, Math.min(12000, expectedMs * 0.04)) : Infinity;

  const scored = [];
  items.slice(0, 10).forEach((cand, rank) => {
    const ident = String(getId(cand) ?? '');
    if (!cand || !idPattern.test(ident)) return;
    const candTags = pollutionTags(cand.name);
    for (const tag of candTags) {
      if (!origTags.has(tag)) return;
    }
    const candMs = Number(getDuration(cand)) || 0;
    const diff = expectedMs > 0 && candMs > 0 ? Math.abs(candMs - expectedMs) : 0;
    if (expectedMs > 0 && candMs > 0 && diff > maxDiff) return;

    const titleOverlap = textOverlapScore(origTitle, normalizeTitle(cand.name) || cand.name);
    const artistOverlap = origArtist ? textOverlapScore(origArtist, cand.artists || '') : 0;
    const strictTopMatch = rank < 2 && expectedMs > 0 && candMs > 0 && diff <= 5000;
    if (titleOverlap < 0.2 && !strictTopMatch) return;

    let score = titleOverlap * 55 + artistOverlap * 25 + Math.max(0, 3 - rank) * 4;
    if (expectedMs > 0 && candMs > 0) score += Math.max(0, 1 - diff / maxDiff) * 20;
    scored.push({ score, rank, cand });
  });
  scored.sort((a, b) => (b.score - a.score) || (a.rank - b.rank));
  return scored.slice(0, Math.max(1, limit)).map(entry => entry.cand);
}

export function pickMatchingTrack(items, meta, opts = {}) {
  return rankMatchingTracks(items, meta, { ...opts, limit: 1 })[0] || null;
}

export function pickYtmusicCandidate(items, meta) {
  return pickMatchingTrack(items, meta);
}

function createLinkedController(parentSignal, ms) {
  const ctl = typeof AbortController !== 'undefined' ? new AbortController() : null;
  let timer = 0;
  let onParentAbort = null;
  if (ctl) {
    if (parentSignal?.aborted) ctl.abort();
    else if (parentSignal) {
      onParentAbort = () => ctl.abort();
      parentSignal.addEventListener('abort', onParentAbort, { once: true });
    }
  }
  const timeout = new Promise((_, reject) => {
    timer = setTimeout(() => {
      if (ctl && !ctl.signal.aborted) ctl.abort();
      reject(Object.assign(new Error('YouTube Music 解析超时'), { code: 'ytmusic_timeout' }));
    }, ms);
  });
  const cleanup = () => {
    clearTimeout(timer);
    if (parentSignal && onParentAbort) parentSignal.removeEventListener('abort', onParentAbort);
  };
  return { signal: ctl?.signal, timeout, cleanup };
}

export async function resolveYtmusicFallback(meta, { timeoutMs = 9000, signal } = {}) {
  if (signal?.aborted) return null;
  const base = settings.base, token = auth.token;
  if (!base || !token || !meta?.name) return null;
  const caps = await ytmusicCapabilities();
  if (signal?.aborted || !caps?.playback) return null;
  const query = buildYtmusicQuery(meta);
  if (!query) return null;

  const linked = createLinkedController(signal, timeoutMs);
  try {
    const search = await Promise.race([
      call('POST', '/ytmusic/v1/catalog.search', {
        base, body: { query, kind: 'song', limit: 10 }, auth: false, redirect: 'error', signal: linked.signal,
      }),
      linked.timeout,
    ]);
    if (signal?.aborted) return null;
    if (settings.base !== base || auth.token !== token) {
      throw Object.assign(new Error('账号或服务器已切换，请重试'), { noAutoNext: true });
    }
    const candidate = pickYtmusicCandidate(search?.items, meta);
    if (!candidate) return null;

    const resolved = await Promise.race([
      call('POST', '/ytmusic/v1/playback.resolve', {
        base,
        body: { id: candidate.id, quality: 'auto', format: preferredYtmusicFormat() },
        auth: true,
        redirect: 'error',
        signal: linked.signal,
      }),
      linked.timeout,
    ]);
    if (signal?.aborted) return null;
    if (settings.base !== base || auth.token !== token) {
      throw Object.assign(new Error('账号或服务器已切换，请重试'), { noAutoNext: true });
    }
    return {
      url: ytmusicMediaUrl(resolved.url),
      provider: 'ytmusic',
      level: 'ytmusic',
      type: resolved.format || 'webm',
      codec: resolved.codec || '',
      br: resolved.bitrate || 0,
      durationMs: resolved.durationMs || candidate.durationMs || 0,
      sourceId: resolved.id || candidate.id,
      sourceTitle: candidate.name || meta.name,
      fallback: true,
    };
  } catch (err) {
    if (err?.status === 401 || err?.noAutoNext) throw err;
    return null;
  } finally {
    linked.cleanup();
  }
}
