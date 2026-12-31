import { auth, call, settings } from './api.js';

const QQ_ID = /^[a-zA-Z0-9]{1,64}$/;
const QQ_VID = /^[a-zA-Z0-9]{2,32}$/;
const SESSION = /^[a-f0-9]{64}$/;
export const QQ_QUALITIES = [
  { key: 'auto', label: '自动' },
  { key: 'standard', label: '标准 128 kbps' },
  { key: 'exhigh', label: '极高 320 kbps' },
  { key: 'lossless', label: '无损 FLAC' },
];
export const QQ_SERVER_QUALITIES = [
  { key: 'auto', label: '自动·最高', spec: '杜比 / 空间 / SVIP 优先' },
  { key: 'dolby', label: '杜比全景声', spec: 'SVIP · E-AC-3 / AC-4' },
  { key: '360ra', label: '360 Reality Audio', spec: 'SVIP · MPEG-H' },
  { key: 'dtsx', label: 'DTS:X', spec: 'SVIP · 5.1' },
  { key: 'master', label: '臻品母带 4.0', spec: 'SVIP · 24bit/192k' },
  { key: 'atmos', label: '臻品全景声 4.0', spec: 'SVIP · 5.1 / 7.1.4' },
  { key: 'atmos2', label: '臻品音质 2.0', spec: 'SVIP · FLAC' },
  { key: 'hires', label: 'Hi-Res 无损', spec: 'SVIP · FLAC' },
  { key: 'lossless', label: 'SQ 无损 FLAC', spec: 'SQ · FLAC' },
  { key: 'ogg320', label: 'HQ OGG 320k', spec: 'OGG' },
  { key: 'exhigh', label: 'HQ MP3 320k', spec: 'MP3' },
  { key: 'ogg192', label: 'OGG 192k', spec: 'OGG' },
  { key: 'nac', label: 'NAC 品质', spec: 'AICodec' },
  { key: 'standard', label: '标准 128k', spec: 'MP3' },
  { key: 'm4a', label: '标准 M4A 96k', spec: 'AAC' },
];
const ALL_QQ_QUALITY_KEYS = new Set(QQ_SERVER_QUALITIES.map(item => item.key));
const CLASSIC_QQ_QUALITY_KEYS = new Set(QQ_QUALITIES.map(item => item.key));
const QQ_CAP_OK_TTL = 5 * 60 * 1000;
const QQ_CAP_FAIL_TTL = 60 * 1000;
const QQ_FATAL_CODES = new Set([
  'account_access_restricted',
  'qq_session_unavailable',
  'qq_catalog_unavailable',
  'qq_unavailable',
  'qq_https_required',
]);
let qqCapabilityCache = { base: '', at: 0, ok: false, data: null };

function connection() {
  const url = new URL(settings.base);
  if (url.protocol !== 'https:' || url.username || url.password || url.search || url.hash) {
    throw new Error('QQ 音乐需要有效的 HTTPS API 地址');
  }
  const base = url.href.replace(/\/+$/, '');
  return { base, identity: JSON.stringify([base, auth.scope ?? auth.user?.username]), token: auth.token };
}

function sessionKey(identity) { return 'cm.qq.session:' + identity; }

export function qqSession() {
  try {
    const site = connection();
    const session = site.token && sessionStorage.getItem(sessionKey(site.identity));
    return SESSION.test(session || '') ? session : '';
  } catch { return ''; }
}

export const hasQqSession = () => Boolean(qqSession());

export function qqQuality(value) {
  const key = 'cm.qq.quality:' + connection().identity;
  if (value && ALL_QQ_QUALITY_KEYS.has(value)) localStorage.setItem(key, value);
  const saved = localStorage.getItem(key);
  return ALL_QQ_QUALITY_KEYS.has(saved) ? saved : 'auto';
}

export async function qqCapabilities({ force = false } = {}) {
  const base = settings.base;
  if (!base) return null;
  const now = Date.now();
  if (!force && qqCapabilityCache.base === base) {
    const ttl = qqCapabilityCache.ok ? QQ_CAP_OK_TTL : QQ_CAP_FAIL_TTL;
    if (now - qqCapabilityCache.at < ttl) return qqCapabilityCache.data;
  }
  try {
    const response = await fetch(base.replace(/\/+$/, '') + '/qqmusic/capabilities', {
      method: 'GET',
      headers: { Accept: 'application/json' },
      credentials: 'omit',
      redirect: 'error',
      cache: 'no-store',
    });
    if (!response.ok) throw new Error('HTTP ' + response.status);
    const data = await response.json();
    if (settings.base === base) qqCapabilityCache = { base, at: now, ok: true, data };
    return data;
  } catch {
    if (settings.base === base) qqCapabilityCache = { base, at: now, ok: false, data: null };
    return null;
  }
}

export function resetQqCapabilityCache() {
  qqCapabilityCache = { base: '', at: 0, ok: false, data: null };
}

const IP_HOST = /^(?:\d{1,3}(?:\.\d{1,3}){3}|\[.*\])$/;

export function qqProxyMediaUrl(value) {
  const base = new URL(settings.base);
  const url = new URL(value);
  if (url.protocol !== 'https:' || url.origin !== base.origin || url.username || url.password
      || !url.pathname.startsWith(base.pathname.replace(/\/$/, '') + '/qqmusic/media/')) {
    throw new Error('QQ 音乐未返回有效的流声引擎播放地址');
  }
  return url.href;
}

function isTrustedQqCdnUrl(url) {
  const host = (url.hostname || '').toLowerCase();
  if (url.protocol !== 'https:' || !host || url.username || url.password || IP_HOST.test(host)) return false;
  return host.endsWith('.tc.qq.com') || host.endsWith('.qqmusic.qq.com');
}

export function qqMediaUrl(value) {
  const url = new URL(value);
  if (isTrustedQqCdnUrl(url)) return url.href;
  return qqProxyMediaUrl(value);
}

function safeQqProxyUrl(value) {
  if (typeof value !== 'string' || !value) return '';
  try { return qqProxyMediaUrl(value); } catch { return ''; }
}

export function supportsDtsX() {
  if (typeof document === 'undefined' || typeof document.createElement !== 'function') return false;
  try {
    const audio = document.createElement('audio');
    return Boolean(
      audio?.canPlayType &&
      (audio.canPlayType('audio/mp4; codecs="dtsx"') || audio.canPlayType('audio/mp4; codecs="dtse"')),
    );
  } catch {
    return false;
  }
}

export function mapNeteaseToQqQuality(level) {
  const map = {
    dolby: 'dolby',
    '360ra': '360ra',
    qq_360ra: '360ra',
    dtsx: 'dtsx',
    qq_dts_x: 'dtsx',
    jymaster: 'master',
    qq_master: 'master',
    sky: 'atmos',
    vivid: 'atmos',
    qq_surround: 'atmos',
    jyeffect: 'atmos2',
    qq_studio: 'atmos2',
    hires: 'hires',
    lossless: 'lossless',
    exhigh: 'exhigh',
    higher: 'ogg192',
    nac: 'nac',
    qq_nac: 'nac',
    standard: 'standard',
  };
  return map[String(level || '').toLowerCase()] || 'auto';
}

function createQqLinkedController(parentSignal, ms) {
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
      reject(Object.assign(new Error('QQ 音乐解析超时'), { code: 'qq_timeout' }));
    }, ms);
  });
  const cleanup = () => {
    clearTimeout(timer);
    if (parentSignal && onParentAbort) parentSignal.removeEventListener('abort', onParentAbort);
  };
  return { signal: ctl?.signal, timeout, cleanup };
}

export async function resolveQqServerSong(song, level, { signal, refresh = false, proxy = false, supportsDolby = false, supports360ra = false, strict = false } = {}) {
  const site = connection();
  if (!site.token) throw Object.assign(new Error('请先登录 CurrentMusic'), { status: 401, noAutoNext: true });
  const selected = ALL_QQ_QUALITY_KEYS.has(level) ? level : qqQuality();
  const query = new URLSearchParams({ platform: 'qqmusic', id: song.qq_mid, level: selected });
  if (selected === 'auto' && supportsDolby) query.set('supportsDolby', '1');
  if (selected === 'auto' && supports360ra) query.set('supports360ra', '1');
  if (selected === 'auto' && supportsDtsX()) query.set('supportsDtsX', '1');
  if (strict) query.set('strict', '1');
  if (refresh) query.set('refresh', '1');
  if (proxy) query.set('proxy', '1');
  const response = await fetch(site.base + '/audio-sources/currentmusic-engine/resolve?' + query, {
    method: 'GET',
    headers: { Accept: 'application/json', Authorization: 'Bearer ' + site.token },
    credentials: 'omit',
    redirect: 'error',
    cache: 'no-store',
    signal,
  });
  const result = await response.json().catch(() => null);
  const current = connection();
  if (current.identity !== site.identity || site.token !== current.token) {
    throw new Error('账号或服务器已切换，请重试');
  }
  if (!response.ok) {
    throw Object.assign(
      new Error(result?.error || 'QQ 音乐服务端取流失败（HTTP ' + response.status + '）'),
      { status: response.status, code: result?.code || '' },
    );
  }
  const proxyUrl = safeQqProxyUrl(result.proxyUrl);
  return {
    ...result,
    url: qqMediaUrl(result.url),
    ...(proxyUrl ? { proxyUrl } : {}),
    delivery: result.delivery || (proxyUrl ? 'direct' : 'proxy'),
    host: result.host || '',
    provider: 'qqmusic',
    level: result.quality || result.level || selected,
    quality: result.quality || selected,
    type: result.type || result.format || 'flac',
  };
}

export async function resolveQqFallback(meta, { level = 'auto', timeoutMs = 9000, signal, refresh = false, proxy = false, supportsDolby = false, supports360ra = false } = {}) {
  if (signal?.aborted) return null;
  const base = settings.base, token = auth.token;
  if (!base || !token || !meta?.name) return null;
  const caps = await qqCapabilities();
  if (signal?.aborted || !caps?.catalog || !caps?.playback) return null;
  const mappedLevel = mapNeteaseToQqQuality(level);
  const query = new URLSearchParams({
    platform: 'qqmusic',
    title: String(meta.name),
    level: mappedLevel,
  });
  if (mappedLevel === 'auto' && supportsDolby) query.set('supportsDolby', '1');
  if (mappedLevel === 'auto' && supports360ra) query.set('supports360ra', '1');
  if (mappedLevel === 'auto' && supportsDtsX()) query.set('supportsDtsX', '1');
  if (refresh) query.set('refresh', '1');
  if (proxy) query.set('proxy', '1');
  if (meta.artists) query.set('artist', String(meta.artists));
  if (Number(meta.duration) > 0) query.set('durationMs', String(Math.round(Number(meta.duration))));
  const linked = createQqLinkedController(signal, timeoutMs);
  try {
    const response = await Promise.race([
      fetch(base.replace(/\/+$/, '') + '/audio-sources/currentmusic-engine/resolve?' + query, {
        method: 'GET',
        headers: { Accept: 'application/json', Authorization: 'Bearer ' + token },
        credentials: 'omit',
        redirect: 'error',
        cache: 'no-store',
        signal: linked.signal,
      }),
      linked.timeout,
    ]);
    if (signal?.aborted) return null;
    if (settings.base !== base || auth.token !== token) {
      throw Object.assign(new Error('账号或服务器已切换，请重试'), { noAutoNext: true });
    }
    const result = await response.json().catch(() => null);
    if (!response.ok) {
      if (response.status === 401) throw Object.assign(new Error(result?.error || '登录已失效'), { status: 401 });
      if (QQ_FATAL_CODES.has(result?.code)) return null;
      return null;
    }
    if (!result?.url) return null;
    const proxyUrl = safeQqProxyUrl(result.proxyUrl);
    return {
      url: qqMediaUrl(result.url),
      ...(proxyUrl ? { proxyUrl } : {}),
      delivery: result.delivery || (proxyUrl ? 'direct' : 'proxy'),
      host: result.host || '',
      provider: 'qqmusic',
      level: 'qqmusic',
      quality: result.quality || 'auto',
      type: result.type || result.format || 'flac',
      br: result.bitrate || result.br || 0,
      durationMs: result.durationMs || 0,
      sourceId: result.sourceId || '',
      sourceTitle: result.sourceTitle || meta.name,
      fallback: true,
    };
  } catch (err) {
    if (err?.status === 401 || err?.noAutoNext) throw err;
    return null;
  } finally {
    linked.cleanup();
  }
}

export async function qqRequest(path, { query, body, requireLogin = false, withSession = true, signal } = {}) {
  const site = connection();
  const key = sessionKey(site.identity);
  const session = withSession && site.token ? sessionStorage.getItem(key) : '';
  if (requireLogin && !site.token) throw new Error('请先登录 CurrentMusic');
  const headers = { Accept: 'application/json' };
  if (requireLogin || session) headers.Authorization = 'Bearer ' + site.token;
  if (session) headers['X-QQ-Session'] = session;
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  const qs = query ? '?' + new URLSearchParams(query) : '';
  const response = await fetch(site.base + '/qqmusic' + path + qs, {
    method: body !== undefined ? 'POST' : 'GET', headers,
    body: body !== undefined ? JSON.stringify(body) : undefined,
    credentials: 'omit', redirect: 'error', cache: 'no-store', signal,
  });
  const result = await response.json().catch(() => null);
  const current = connection();
  if (current.identity !== site.identity || site.token !== current.token) {
    throw new Error('账号或服务器已切换，请重试');
  }
  if (!response.ok) {
    if (response.status === 401 && session && sessionStorage.getItem(key) === session) sessionStorage.removeItem(key);
    throw Object.assign(new Error(result?.error || 'QQ 音乐请求失败（HTTP ' + response.status + '）'), { status: response.status });
  }
  if (!result || ![undefined, 0, 200, 800, 801, 802, 803].includes(result.code)) {
    throw new Error(result?.message || 'QQ 音乐上游未完成请求');
  }
  if (path === '/login/refresh' && SESSION.test(result.data?.token || '')) sessionStorage.setItem(key, result.data.token);
  if (path === '/logout') sessionStorage.removeItem(key);
  return result;
}

export function saveQqSession(confirmed) {
  if (!SESSION.test(confirmed || '')) throw new Error('QQ 音乐未返回可用的会话');
  sessionStorage.setItem(sessionKey(connection().identity), confirmed);
}

export function isQqSong(song) { return song?.provider === 'qqmusic'; }

export async function qqV1Request(operation, body = {}, signal) {
  const base = settings.base, token = auth.token;
  const needsAuth = /^(playback|library|history|roaming)\./.test(operation) || operation === 'discover.recommendations';
  const response = await call(operation === 'capabilities' ? 'GET' : 'POST',
    operation === 'capabilities' ? '/qqmusic/capabilities' : '/qqmusic/v1/' + operation,
    { base, body, signal, auth: needsAuth, keepalive: operation === 'history.record', redirect: 'error' });
  if (base !== settings.base || token !== auth.token) throw new Error('账号或服务器已切换，请重试');
  return response;
}

export const qqV1Write = (operation, body = {}) => qqV1Request(operation, { ...body, confirm: true });

export function qqSongs(rows) {
  if (!Array.isArray(rows)) return [];
  return rows.flatMap(raw => {
    const row = raw?.songInfo || raw?.musicData || raw;
    const mid = String(row?.qq_mid || row?.mid || row?.songmid || row?.id || '');
    if (!QQ_ID.test(mid)) return [];
    const source = Array.isArray(row.singer) ? row.singer : [];
    const albumMid = row.album?.mid;
    const numericRaw = row.qq_id || row.songid || (/^\d+$/.test(String(row.id || '')) ? row.id : '');
    const number = Number(numericRaw);
    const rawMv = row.videoId || (typeof row.mv === 'string' ? row.mv : row.mv?.vid || '');
    const mv = QQ_VID.test(String(rawMv || '')) ? String(rawMv) : '';
    return [{
      provider: 'qqmusic', ncm_id: 'qq:' + mid, qq_mid: mid,
      qq_id: Number.isSafeInteger(number) && number > 0 ? String(number) : '',
      name: row.name || row.title || row.songname || '未知单曲',
      artists: row.artists || source.map(artist => artist.name).filter(Boolean).join(' / '),
      album: typeof row.album === 'string' ? row.album : row.album?.name || '',
      pic: row.pic || row.artwork || (QQ_ID.test(albumMid || '') ? 'https://y.gtimg.cn/music/photo_new/T002R300x300M000' + albumMid + '.jpg' : ''),
      duration: Number(row.duration ?? row.durationMs ?? (row.interval ? row.interval * 1000 : 0)) || 0,
      ...(mv ? { mv } : {}),
    }];
  });
}

export const qqSong = row => qqSongs([row])[0] || null;

export async function resolveQqSong(song, level, opts = {}) {
  const selected = ALL_QQ_QUALITY_KEYS.has(level) ? level : qqQuality();
  const svipOnly = !CLASSIC_QQ_QUALITY_KEYS.has(selected);
  const hasSession = hasQqSession();
  const caps = (!hasSession || svipOnly) ? await qqCapabilities() : null;
  if ((!hasSession || svipOnly) && caps?.playback) {
    try {
      return await resolveQqServerSong(song, selected, opts);
    } catch (error) {
      if (!hasSession) {
        error.noAutoNext = true;
        throw error;
      }
    }
  }
  if (!hasSession) {
    throw Object.assign(new Error('请在歌单页扫码登录 QQ 音乐后再播放'), { noAutoNext: true });
  }
  try {
    const classicLevel = CLASSIC_QQ_QUALITY_KEYS.has(selected) ? selected : 'auto';
    const result = await qqRequest('/song/url', { query: { id: song.qq_mid, level: classicLevel }, requireLogin: true });
    const url = new URL(result.url);
    if (url.protocol !== 'https:' || url.username || url.password) throw new Error('QQ 音乐未提供安全 HTTPS 音源');
    return { ...result, url: url.href, provider: 'qqmusic', type: result.type || result.format || 'mp3' };
  } catch (error) {
    const fallbackCaps = caps || await qqCapabilities();
    if (fallbackCaps?.playback && error?.status !== 401) {
      try {
        return await resolveQqServerSong(song, selected, opts);
      } catch { /* fall through to original error */ }
    }
    error.noAutoNext = true;
    throw error;
  }
}
