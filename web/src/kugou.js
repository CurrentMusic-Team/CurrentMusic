import { auth, call, settings } from './api.js';
import { supportsBinauralAudio } from './binaural-audio.js';
import { buildYtmusicQuery, rankMatchingTracks } from './ytmusic.js';

const TRACK_ID = /^[a-f0-9]{32}-[1-9][0-9]{0,14}$/;
const CAP_OK_TTL = 5 * 60 * 1000;
const CAP_FAIL_TTL = 60 * 1000;
const KUGOU_FATAL_CODES = new Set([
  'account_access_restricted',
  'kugou_session_unavailable',
  'kugou_unavailable',
  'kugou_busy',
  'kugou_timeout',
]);
let capabilityCache = { base: '', at: 0, ok: false, data: null };
export const KUGOU_QUALITIES = [
  { key: 'auto', label: '自动' }, { key: 'standard', label: '标准' },
  { key: 'exhigh', label: '高品质' }, { key: 'lossless', label: '无损' },
];

export function isKugouSong(song) { return song?.provider === 'kugou'; }

export function kugouScope() { return JSON.stringify([settings.base, auth.user?.id ?? '']); }

export function kugouQuality(value) {
  const key = 'cm.kugou.quality:' + kugouScope();
  if (KUGOU_QUALITIES.some(item => item.key === value)) localStorage.setItem(key, value);
  const saved = localStorage.getItem(key);
  return KUGOU_QUALITIES.some(item => item.key === saved) ? saved : 'auto';
}

export async function kugouRequest(operation, body, signal) {
  const base = settings.base, token = auth.token;
  const needsAuth = /^(playback|library|history|roaming)\./.test(operation) || ['discover.recommendations', 'track.comment.add'].includes(operation);
  const response = await call(operation === 'capabilities' ? 'GET' : 'POST',
    operation === 'capabilities' ? '/kugou/capabilities' : '/kugou/v1/' + operation,
    { base, body, signal, auth: needsAuth, keepalive: operation === 'history.record', redirect: 'error' });
  if (base !== settings.base || token !== auth.token) throw new Error('账号或服务器已切换，请重试');
  return response;
}

export async function kugouAccountRequest(method = 'GET', suffix = '', body) {
  const base = settings.base, token = auth.token;
  if (new URL(base).protocol !== 'https:') throw new Error('酷狗账号绑定需要 HTTPS 服务');
  const data = await call(method, '/kugou/account' + suffix, { auth: true, base, body, redirect: 'error' });
  if (base !== settings.base || token !== auth.token) throw new Error('账号或服务器已切换，请重试');
  return data;
}

export function kugouSong(item) {
  if (!TRACK_ID.test(item?.id || '')) return null;
  return { ncm_id: 'kg:' + item.id, provider: 'kugou', kugou_id: item.id, name: item.name,
    artists: item.artists, album: item.album, pic: item.artwork, duration: item.durationMs, lyricMatch: item.snippet,
    mv: /^[a-f0-9]{32}$/.test(item.videoId || '') ? item.videoId : '' };
}

export async function resolveKugouSong(song, level, supportsDolby = false) {
  try {
    const quality = KUGOU_QUALITIES.some(item => item.key === level) ? level : kugouQuality();
    const result = await kugouRequest('playback.resolve', { id: song.kugou_id, quality, supportsDolby });
    if (result.provider === 'bilibili') {
      const { bilibiliMediaUrl } = await import('./bilibili.js');
      const nativeEc3 = typeof Audio !== 'undefined' && !!new Audio().canPlayType?.('audio/mp4; codecs="ec-3"');
      const useOpenJoc = !nativeEc3 && !window.NativeApi && settings.spatialWeb && supportsBinauralAudio();
      return {
        ...result,
        url: bilibiliMediaUrl(result.url),
        level: 'dolby',
        type: result.format,
        br: result.bitrate,
        ...(useOpenJoc ? { binaural: true, decoder: 'openjoc' } : {}),
        autoSpatial: 'dolby',
      };
    }
    return { url: kugouMediaUrl(result.url), provider: 'kugou', level: result.quality, type: result.format, br: result.bitrate };
  } catch (error) {
    error.noAutoNext = true;
    throw error;
  }
}


export async function kugouCapabilities({ force = false } = {}) {
  const base = settings.base;
  if (!base) return null;
  const now = Date.now();
  if (!force && capabilityCache.base === base) {
    const ttl = capabilityCache.ok ? CAP_OK_TTL : CAP_FAIL_TTL;
    if (now - capabilityCache.at < ttl) return capabilityCache.data;
  }
  try {
    const data = await call('GET', '/kugou/capabilities', { base, auth: false, redirect: 'error' });
    if (settings.base === base) capabilityCache = { base, at: now, ok: true, data };
    return data;
  } catch {
    if (settings.base === base) capabilityCache = { base, at: now, ok: false, data: null };
    return null;
  }
}

export function resetKugouCapabilityCache() {
  capabilityCache = { base: '', at: 0, ok: false, data: null };
}

export function mapNeteaseToKugouQuality(level) {
  return level === 'standard' || level === 'exhigh' || level === 'lossless' ? level : 'auto';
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
      reject(Object.assign(new Error('酷狗概念版解析超时'), { code: 'kugou_timeout' }));
    }, ms);
  });
  const cleanup = () => {
    clearTimeout(timer);
    if (parentSignal && onParentAbort) parentSignal.removeEventListener('abort', onParentAbort);
  };
  return { signal: ctl?.signal, timeout, cleanup };
}

export async function resolveKugouFallback(meta, { level = 'auto', timeoutMs = 9000, signal } = {}) {
  if (signal?.aborted) return null;
  const base = settings.base, token = auth.token;
  if (!base || !token || !meta?.name) return null;
  const caps = await kugouCapabilities();
  if (signal?.aborted || !caps?.catalog || !caps?.playback) return null;
  const query = buildYtmusicQuery(meta);
  if (!query) return null;

  const linked = createLinkedController(signal, timeoutMs);
  try {
    const search = await Promise.race([
      call('POST', '/kugou/v1/catalog.search', {
        base, body: { query, kind: 'song', limit: 10 }, auth: false, redirect: 'error', signal: linked.signal,
      }),
      linked.timeout,
    ]);
    if (signal?.aborted) return null;
    if (settings.base !== base || auth.token !== token) {
      throw Object.assign(new Error('账号或服务器已切换，请重试'), { noAutoNext: true });
    }
    const candidates = rankMatchingTracks(search?.items, meta, { idPattern: TRACK_ID, limit: 2 });
    if (!candidates.length) return null;
    const quality = mapNeteaseToKugouQuality(level);
    for (const cand of candidates) {
      if (signal?.aborted) return null;
      try {
        const resolved = await Promise.race([
          call('POST', '/kugou/v1/playback.resolve', {
            base,
            body: { id: cand.id, quality, supportsDolby: false },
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
          url: kugouMediaUrl(resolved.url),
          provider: 'kugou',
          level: 'kugou',
          quality: resolved.quality || 'auto',
          type: resolved.format || 'mp3',
          br: resolved.bitrate || 0,
          durationMs: cand.durationMs || 0,
          sourceId: cand.id,
          sourceTitle: cand.name || meta.name,
          fallback: true,
        };
      } catch (err) {
        if (err?.status === 401 || err?.noAutoNext) throw err;
        if (KUGOU_FATAL_CODES.has(err?.code)) return null;
      }
    }
    return null;
  } catch (err) {
    if (err?.status === 401 || err?.noAutoNext) throw err;
    return null;
  } finally {
    linked.cleanup();
  }
}

export function kugouMediaUrl(value) {
  const base = new URL(settings.base);
  const url = new URL(value);
  if (url.protocol !== 'https:' || url.origin !== base.origin || url.username || url.password ||
      !url.pathname.startsWith(base.pathname.replace(/\/$/, '') + '/kugou/media/')) {
    throw new Error('酷狗未返回有效的流声引擎播放地址');
  }
  return url.href;
}
