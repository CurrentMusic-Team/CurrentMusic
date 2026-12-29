import { auth, call, settings } from './api.js';

const SOURCE_ID = /^[a-z][a-z0-9-]{0,63}$/;
const PLATFORM_ID = /^[a-z][a-z0-9-]{0,31}$/;
const SUPPORTED_PLATFORMS = new Set(['netease', 'qqmusic', 'kugou', 'ytmusic']);
const PLATFORM_LABELS = {
  netease: '网易云',
  qqmusic: 'QQ 音乐',
  kugou: '酷狗概念版',
  ytmusic: 'YouTube Music',
};

function identifyServer() {
  const url = new URL(settings.base);
  if (url.protocol !== 'https:' || url.username || url.password || url.search || url.hash) {
    throw new Error('服务器音源需要有效的 HTTPS API 地址');
  }
  if (!auth.scope) throw new Error('请先登录后导入服务器音源');
  return { base: url.href.replace(/\/+$/, ''), scope: auth.scope };
}

function storageKey({ base, scope }) {
  return 'cm.serverAudioSource:' + JSON.stringify([base, scope]);
}

function normalizePlatforms(raw) {
  if (!Array.isArray(raw)) return ['netease'];
  const list = [];
  for (const item of raw) {
    if (typeof item === 'string' && PLATFORM_ID.test(item) && !list.includes(item)) {
      list.push(item);
    }
  }
  return list.length ? list : ['netease'];
}

export function formatServerSourcePlatforms(platforms) {
  const known = normalizePlatforms(platforms).filter(item => SUPPORTED_PLATFORMS.has(item));
  const labels = (known.length ? known : ['netease']).map(item => PLATFORM_LABELS[item] || item);
  return '支持' + labels.join('、') + '曲库';
}

function normalize(source) {
  if (!source || typeof source.id !== 'string' || !SOURCE_ID.test(source.id)
      || typeof source.name !== 'string' || !source.name.trim() || source.name.length > 120) return null;
  const platforms = normalizePlatforms(source.platforms);
  if (!platforms.some(item => SUPPORTED_PLATFORMS.has(item))) return null;
  return { id: source.id, name: source.name, platforms };
}

async function sourceRequest(server, path) {
  if (server.base !== identifyServer().base || server.scope !== auth.scope) {
    throw new Error('登录或服务器已改变，请重新选择音源');
  }
  const data = await call('GET', path, { base: server.base, auth: true, redirect: 'error' });
  if (server.base !== identifyServer().base || server.scope !== auth.scope) {
    throw new Error('登录或服务器已改变，请重新选择音源');
  }
  return data;
}

export function importedServerAudio() {
  try {
    const entry = JSON.parse(localStorage.getItem(storageKey(identifyServer())));
    const source = normalize(entry);
    return source ? { ...source, selected: entry.selected === true } : null;
  } catch { return null; }
}

export async function listServerAudio() {
  const server = identifyServer();
  let catalog;
  try { catalog = await sourceRequest(server, '/audio-sources'); }
  catch (error) {
    if (error.status === 404) throw new Error('当前服务器暂不支持音源导入');
    throw error;
  }
  if (catalog?.version !== 1 || !Array.isArray(catalog.sources)) throw new Error('服务器音源目录版本不受支持');
  const sources = catalog.sources
    .filter(item => Array.isArray(item?.platforms) && item.platforms.some(p => SUPPORTED_PLATFORMS.has(p)))
    .map(normalize)
    .filter(Boolean);
  return { server, sources };
}

export function importServerAudio(server, source) {
  const current = identifyServer();
  if (current.base !== server.base || current.scope !== server.scope) throw new Error('登录或服务器已改变，请重新载入音源目录');
  const config = normalize(source);
  if (!config) throw new Error('服务器音源配置无效');
  localStorage.setItem(storageKey(server), JSON.stringify({ ...config, selected: true }));
}

export function selectServerAudio(selected) {
  const source = importedServerAudio();
  if (source && source.selected !== selected) {
    localStorage.setItem(storageKey(identifyServer()), JSON.stringify({ ...source, selected }));
  }
}

export function removeServerAudio() {
  localStorage.removeItem(storageKey(identifyServer()));
}

export async function resolveServerAudio(
  id,
  level,
  {
    platform = 'netease',
    refresh = false,
    proxy = false,
    supportsDolby = false,
    supportsVivid = true,
    supports360ra = false,
    supportsDtsX = false,
    strict = false,
    title = '',
    artist = '',
    durationMs = 0,
    format = 'auto',
    match = '',
  } = {},
) {
  const source = importedServerAudio();
  if (!source?.selected) throw new Error('请先导入并选择服务器音源');
  const query = new URLSearchParams();
  if (platform && platform !== 'netease') query.set('platform', platform);
  if (id) query.set('id', String(id));
  if (platform === 'ytmusic') {
    if (!id && title) {
      query.set('title', String(title));
      if (artist) query.set('artist', String(artist));
      if (Number(durationMs) > 0) query.set('durationMs', String(Math.round(Number(durationMs))));
    }
    query.set('level', level || 'auto');
    if (format && format !== 'auto') query.set('format', format);
  } else if (platform === 'qqmusic') {
    if (!id && title) {
      query.set('title', String(title));
      if (artist) query.set('artist', String(artist));
      if (Number(durationMs) > 0) query.set('durationMs', String(Math.round(Number(durationMs))));
    }
    const validQq = [
      'auto', 'dolby', '360ra', 'dtsx', 'master', 'atmos', 'atmos2', 'hires', 'lossless',
      'ogg320', 'exhigh', 'ogg192', 'nac', 'standard', 'm4a',
    ].includes(level) ? level : 'auto';
    query.set('level', validQq);
    if (refresh) query.set('refresh', '1');
    if (proxy) query.set('proxy', '1');
    if (strict) query.set('strict', '1');
    if (validQq === 'auto' && supportsDolby) query.set('supportsDolby', '1');
    if (validQq === 'auto' && supports360ra) query.set('supports360ra', '1');
    if (validQq === 'auto' && supportsDtsX) query.set('supportsDtsX', '1');
  } else if (platform === 'kugou') {
    if (!id && title) {
      query.set('title', String(title));
      if (artist) query.set('artist', String(artist));
      if (Number(durationMs) > 0) query.set('durationMs', String(Math.round(Number(durationMs))));
    }
    const validKugou = ['auto', 'standard', 'exhigh', 'lossless'].includes(level) ? level : 'auto';
    query.set('level', validKugou);
  } else {
    query.set('level', level || 'auto');
    if (refresh) query.set('refresh', '1');
    if (supportsDolby) query.set('supportsDolby', '1');
    if (level === 'auto' && !supportsVivid) query.set('supportsVivid', '0');
    if (match !== undefined && match !== '') query.set('match', String(match));
    if (format && format !== 'auto') query.set('format', format);
  }
  const server = identifyServer();
  const result = await sourceRequest(server, '/audio-sources/' + source.id + '/resolve?' + query);
  if (typeof result?.url !== 'string') throw new Error('服务器音源未提供可用地址');
  const url = new URL(result.url);
  if (url.protocol !== 'https:' || url.username || url.password) throw new Error('服务器音源未提供安全 HTTPS 地址');
  let safeProxyUrl = '';
  if (typeof result.proxyUrl === 'string' && result.proxyUrl) {
    try {
      const base = new URL(server.base);
      const purl = new URL(result.proxyUrl);
      if (purl.protocol === 'https:' && !purl.username && !purl.password
          && purl.origin === base.origin
          && purl.pathname.startsWith(base.pathname.replace(/\/$/, '') + '/qqmusic/media/')) {
        safeProxyUrl = purl.href;
      }
    } catch { /* ignore invalid proxyUrl */ }
  }
  const autoSpatial = platform === 'netease' && level === 'auto' && ((result.level === 'dolby' && supportsDolby) ||
    (result.level === 'vivid' && supportsVivid)) ? result.level : '';
  const { proxyUrl: _rawProxyUrl, ...rest } = result;
  return {
    ...rest,
    url: url.href,
    ...(safeProxyUrl ? { proxyUrl: safeProxyUrl } : {}),
    provider: result.provider || 'server',
    autoSpatial,
  };
}
