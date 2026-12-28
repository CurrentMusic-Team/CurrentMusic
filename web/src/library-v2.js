import { auth, call, settings } from './api.js';
import { isKugouSong, kugouSong } from './kugou.js';
import { isQqSong, qqSession, qqSongs } from './qqmusic.js';

export const platformLabels = { netease: '网易云音乐', kugou: '酷狗概念版' };
export const trackProviderOrder = ['netease', 'kugou', 'qqmusic', 'qishui', 'bilibili'];
export const trackProviderLabels = {
  ...platformLabels,
  qqmusic: 'QQ 音乐',
  qishui: '汽水音乐',
  bilibili: '哔哩哔哩',
};
export const sourceLabels = { auto: '自动', native: 'App 歌单', aggregate: '流声聚合歌单' };

let _prefsCache = null;
export function invalidateLibraryPreferences() { _prefsCache = null; }
if (typeof window !== 'undefined') {
  window.addEventListener('cm-authchange', invalidateLibraryPreferences);
  window.addEventListener('cm-library-source', invalidateLibraryPreferences);
}

export async function libraryCall(method, path, { body, platform, source, provider, offset, withQqSession = false } = {}) {
  const base = settings.base, token = auth.token;
  const params = new URLSearchParams();
  if (platform) params.set('platform', platform);
  if (source) params.set('source', source);
  if (provider) params.set('provider', provider);
  if (offset) params.set('offset', offset);
  const query = params.size ? '?' + params : '';
  const session = withQqSession ? qqSession() : '';
  const result = await call(method, '/library/v2/' + path + query, {
    auth: !path.startsWith('shared/'), base, body, redirect: 'error', extraHeaders: session ? { 'X-QQ-Session': session } : undefined,
  });
  if (base !== settings.base || token !== auth.token) throw new Error('账号或服务器已切换，请重试');
  if (method === 'PUT' && path === 'preferences') {
    _prefsCache = { key: JSON.stringify([base, token]), at: Date.now(), data: result, promise: null };
  }
  return result;
}

export const libraryPreferences = () => {
  const key = JSON.stringify([settings.base, auth.token]);
  const now = Date.now();
  if (_prefsCache && _prefsCache.key === key) {
    if (_prefsCache.promise) return _prefsCache.promise;
    if (_prefsCache.data && now - _prefsCache.at < 30000) return Promise.resolve(_prefsCache.data);
  }
  const entry = { key, at: 0, data: null, promise: null };
  entry.promise = libraryCall('GET', 'preferences').then(data => {
    if (_prefsCache === entry) {
      entry.data = data;
      entry.at = Date.now();
      entry.promise = null;
    }
    return data;
  }).catch(err => {
    if (_prefsCache === entry) _prefsCache = null;
    throw err;
  });
  _prefsCache = entry;
  return entry.promise;
};
export const playlistPath = id => 'playlists/' + id;
export const libraryLink = id => '#/library/playlist/' + id;

export const isQishuiSong = song => song?.provider === 'qishui' || /^qishui:/.test(String(song?.ncm_id || ''));
export const isBilibiliRef = song => song?.provider === 'bilibili' || /^bili:/.test(String(song?.ncm_id || ''));

export function trackRef(track) {
  if (isQqSong(track)) return { provider: 'qqmusic', id: track.qq_mid };
  if (isKugouSong(track)) return { provider: 'kugou', id: track.kugou_id };
  if (isQishuiSong(track)) return { provider: 'qishui', id: String(track.qishui_id || String(track.ncm_id).slice(7)) };
  if (isBilibiliRef(track)) return { provider: 'bilibili', id: String(track.bilibili_id || String(track.ncm_id).slice(5)) };
  return { provider: 'netease', id: String(track.ncm_id) };
}

export function trackPayload(track) {
  const ref = trackRef(track);
  const payload = {
    provider: ref.provider,
    id: ref.id,
    name: track.name || '',
    artists: track.artists || '',
    album: track.album || '',
    artwork: track.pic || track.artwork || '',
    durationMs: Number(track.duration ?? track.durationMs) || 0,
  };
  const meta = { ...(track.meta || {}) };
  if (ref.provider === 'qqmusic' && track.qq_id) meta.qq_id = String(track.qq_id);
  if (ref.provider === 'bilibili' && ref.id.includes(':')) {
    const [bvid, cid] = ref.id.split(':');
    meta.bvid = bvid;
    meta.cid = cid;
  }
  if (Object.keys(meta).length) payload.meta = meta;
  return payload;
}

export function canPlayOnWeb(song) {
  if (!song) return false;
  if (song.provider === 'qishui') return false;
  if (song.provider === 'bilibili') {
    return /^BV[0-9a-zA-Z]{10}:[1-9][0-9]{0,17}$/.test(String(song.bilibili_id || ''));
  }
  if (song.provider === 'kugou') {
    return /^[a-f0-9]{32}-[1-9][0-9]{0,14}$/i.test(String(song.kugou_id || ''));
  }
  return true;
}

export function libraryTrack(row) {
  const directFlags = {
    directOnly: !!row.directOnly,
    playbackMode: row.playbackMode || (row.directOnly ? 'direct' : 'engine'),
    origin: row.origin || 'server',
    meta: row.meta || null,
  };
  if (row.provider === 'kugou') {
    const full = kugouSong(row);
    if (full) return { ...full, ...directFlags };
    if (/^[a-f0-9]{32}$/i.test(row.id || '')) {
      return {
        ncm_id: 'kg:' + row.id.toLowerCase(),
        provider: 'kugou',
        kugou_id: row.id.toLowerCase(),
        name: row.name,
        artists: row.artists || '',
        album: row.album || '',
        pic: row.artwork || '',
        duration: row.durationMs || 0,
        ...directFlags,
      };
    }
    return null;
  }
  if (row.provider === 'qqmusic') {
    const song = qqSongs([{ ...row, pic: row.artwork, duration: row.durationMs }])[0];
    return song ? { ...song, ...directFlags } : null;
  }
  if (row.provider === 'qishui') {
    if (!/^[0-9]{1,30}$/.test(row.id || '')) return null;
    return {
      ncm_id: 'qishui:' + row.id,
      provider: 'qishui',
      qishui_id: row.id,
      name: row.name,
      artists: row.artists || '',
      album: row.album || '',
      pic: row.artwork || '',
      duration: row.durationMs || 0,
      ...directFlags,
      directOnly: row.directOnly !== false,
      playbackMode: 'direct',
    };
  }
  if (row.provider === 'bilibili') {
    if (!/^BV[0-9a-zA-Z]{10}(?::[1-9][0-9]{0,17})?$/.test(row.id || '')) return null;
    return {
      ncm_id: 'bili:' + row.id,
      provider: 'bilibili',
      bilibili_id: row.id,
      name: row.name,
      artists: row.artists || '',
      album: row.album || '',
      pic: row.artwork || '',
      duration: row.durationMs || 0,
      mv: row.id.includes(':') ? row.id : 0,
      ...directFlags,
    };
  }
  if (row.provider !== 'netease' || !/^[1-9][0-9]*$/.test(row.id)) return null;
  return { ncm_id: Number(row.id), provider: 'netease', name: row.name, artists: row.artists, album: row.album,
    pic: row.artwork, duration: row.durationMs, mv: Number(row.videoId) || 0, ...directFlags };
}

export async function allLibraryItems(path, request) {
  const items = [];
  let offset = 0;
  do {
    const page = await libraryCall('GET', path, { ...request, offset });
    items.push(...page.items);
    offset = page.nextOffset;
  } while (offset !== null);
  return items;
}

export async function writePlaylist(playlist, action, data = {}) {
  const paths = { edit: '', delete: '', add: '/tracks', remove: '/tracks', order: '/order' };
  const methods = { edit: 'PUT', delete: 'DELETE', add: 'POST', remove: 'DELETE', order: 'PUT' };
  return libraryCall(methods[action], playlistPath(playlist.id) + paths[action],
    { body: { ...data, version: playlist.version } });
}

export async function favoriteStates(songs, sources = {}) {
  const groups = new Map();
  for (const song of songs) {
    const ref = trackRef(song);
    const key = ref.provider;
    if (!groups.has(key)) groups.set(key, []);
    groups.get(key).push(ref);
  }
  const answers = await Promise.all([...groups].map(async ([platform, tracks]) => {
    const selected = [];
    const aggregateOnly = platform === 'qqmusic' || platform === 'qishui' || platform === 'bilibili';
    const requestParams = aggregateOnly
      ? { source: 'aggregate' }
      : { platform, source: sources[platform] };
    for (let i = 0; i < tracks.length; i += 100) {
      const result = await libraryCall('POST', 'favorites/status', {
        ...requestParams,
        body: { tracks: tracks.slice(i, i + 100) },
      });
      selected.push(...result.selected.map(track => track.provider + ':' + track.id));
    }
    return selected;
  }));
  return new Set(answers.flat());
}

export const favoriteKey = song => {
  const { provider, id } = trackRef(song);
  return provider + ':' + id;
};

export async function syncAggregateFavorites(provider, tracks, { origin = 'server', force = false } = {}) {
  if (!auth.token || !tracks?.length) return 0;
  const scopeKey = `cm.agg.sync:${settings.base}:${auth.user?.id || 'me'}:${provider}`;
  try {
    if (!force && sessionStorage.getItem(scopeKey) === '1') return 0;
  } catch { /* ignore storage errors */ }
  let added = 0;
  const payloads = tracks.map(track => (track && track.provider === provider && track.id ? track : trackPayload(track))).filter(t => t?.id);
  for (let i = 0; i < payloads.length; i += 200) {
    const res = await libraryCall('POST', 'favorites/sync', {
      body: { provider, origin, mode: 'merge', tracks: payloads.slice(i, i + 200) },
    });
    added += Number(res?.added) || 0;
  }
  try { sessionStorage.setItem(scopeKey, '1'); } catch { /* ignore */ }
  return added;
}
