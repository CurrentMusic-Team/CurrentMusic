// 播放地址解析：网易云官方（含 OpenJOC / AV3A 软解）→ QQ 音乐（qqmusic）→ 酷狗概念版 → YouTube Music（ytmusic）→ 匹配音源（match=only / /song/url/match）→ 旧版兜底
import { network, sourceIdentity } from './network.js';
import { api, settings } from './api.js';
import { importedServerAudio, resolveServerAudio } from './server-audio-source.js';
import { hasQqSession, isQqSong, mapNeteaseToQqQuality, qqCapabilities, resolveQqFallback, resolveQqSong } from './qqmusic.js';
import { isKugouSong, kugouCapabilities, mapNeteaseToKugouQuality, resolveKugouFallback, resolveKugouSong } from './kugou.js';
import { bilibiliMediaUrl, isBilibiliSong, resolveBilibiliSong } from './bilibili.js';
import { supportsBinauralAudio } from './binaural-audio.js';
import { av3aCapabilities, supportsAv3aAudio } from './av3a-audio.js';
import { buildYtmusicQuery, pickMatchingTrack, preferredYtmusicFormat, resolveYtmusicFallback, ytmusicCapabilities } from './ytmusic.js';

let prewarmed = false;
export function prewarmFallbackCapabilities() {
  if (prewarmed) return;
  prewarmed = true;
  qqCapabilities().catch(() => null);
  kugouCapabilities().catch(() => null);
  ytmusicCapabilities().catch(() => null);
}

function createLinkedController(parentSignal, timeoutMs = 0) {
  const ctl = typeof AbortController !== 'undefined' ? new AbortController() : null;
  let timer = 0;
  let onAbort = null;
  if (ctl) {
    if (parentSignal?.aborted) ctl.abort();
    else if (parentSignal) {
      onAbort = () => ctl.abort();
      parentSignal.addEventListener('abort', onAbort, { once: true });
    }
    if (timeoutMs > 0) timer = setTimeout(() => ctl.abort(), timeoutMs);
  }
  const cleanup = () => {
    if (timer) clearTimeout(timer);
    if (parentSignal && onAbort) parentSignal.removeEventListener('abort', onAbort);
  };
  return { ctl, signal: ctl?.signal, cleanup };
}

function firstValidResult(factories, parentSignal) {
  if (!factories.length || parentSignal?.aborted) return Promise.resolve(null);
  const linked = createLinkedController(parentSignal, 0);
  return new Promise((resolve, reject) => {
    let remaining = factories.length;
    let settled = false;
    const finish = (fn, value) => {
      if (settled) return;
      settled = true;
      linked.ctl?.abort();
      linked.cleanup();
      fn(value);
    };
    const stepDone = () => {
      remaining--;
      if (!settled && remaining <= 0) finish(resolve, null);
    };
    for (const run of factories) {
      Promise.resolve().then(() => run(linked.signal)).then(
        res => {
          if (res && res.url) finish(resolve, res);
          else stepDone();
        },
        err => {
          if (err && (err.status === 401 || err.noAutoNext)) finish(reject, err);
          else stepDone();
        },
      );
    }
  });
}

const NCM_NUM_ID = /^[1-9]\d{0,17}$/;

// EC-3 原生解码能力由当前浏览器报告；若不支持则在网页端启用 OpenJOC 软件双耳渲染。
export function supportsNativeDolby() {
  if (typeof Audio === 'undefined') return false;
  const support = new Audio().canPlayType?.('audio/mp4; codecs="ec-3"');
  return support === 'probably' || support === 'maybe';
}

export function supportsOpenJocDolby() {
  return settings.spatialWeb && supportsBinauralAudio();
}

export function supportsDolby() {
  return supportsNativeDolby() || supportsOpenJocDolby();
}

/** 把上游三种不同的响应形状统一成 { url, type, level }。 */
function pickUrl(d) {
  if (!d) return null;
  if (typeof d === 'string') return d;
  if (typeof d.url === 'string' && d.url) return d.url;                       // /song/url
  if (typeof d.data === 'string' && d.data) return d.data;                    // /song/url/match
  if (d.data && typeof d.data.url === 'string' && d.data.url) return d.data.url; // /song/url/v1
  if (Array.isArray(d.data) && d.data[0] && d.data[0].url) return d.data[0].url;
  return null;
}

function formatSongUrl(info, level, options = {}) {
  const url = pickUrl(info);
  if (!url) return null;
  const resultLevel = (info && info.level) || level || 'auto';
  const rawType = String(info?.type || '').toLowerCase();
  const isDolbyContainer = !rawType || rawType === 'm4a' || rawType === 'mp4' || rawType === 'ec-3' || rawType === 'eac3' || rawType === 'dolby';
  const openjoc = resultLevel === 'dolby' && isDolbyContainer && !info?.nativeAtmos && !supportsNativeDolby() && supportsOpenJocDolby();
  const isAv3aContainer = !rawType || rawType === 'av3a' || rawType === 'm4a' || rawType === 'mp4';
  const av3a = resultLevel === 'vivid' && isAv3aContainer && supportsAv3aAudio() && !!options.av3aReady;
  const autoSpatial = level === 'auto' && ((resultLevel === 'dolby' && options.supportsDolby) ||
    (resultLevel === 'vivid' && options.supportsVivid !== false)) ? resultLevel : '';
  return Object.assign({}, info, {
    url: info?.provider === 'bilibili' ? bilibiliMediaUrl(url) : url,
    type: (info && info.type) || 'mp3',
    level: resultLevel,
    ...(openjoc ? { binaural: true, decoder: 'openjoc' } : {}),
    ...(av3a ? { av3a: true, decoder: 'av3a', av3aAssets: options.av3aAssets } : {}),
    autoSpatial,
  });
}

export function pickMatchedNcmId(songs, meta) {
  const picked = pickMatchingTrack(songs, meta, {
    getId: s => s?.ncm_id != null ? String(s.ncm_id) : '',
    getDuration: s => s?.duration,
    idPattern: NCM_NUM_ID,
  });
  return picked ? Number(picked.ncm_id) : 0;
}

async function findNcmIdForMeta(meta, { signal, timeoutMs = 4000 } = {}) {
  const query = buildYtmusicQuery(meta);
  if (!query || signal?.aborted) return 0;
  const linked = createLinkedController(signal, timeoutMs);
  try {
    const res = await api.search(query, 0, 5, 'song', { signal: linked.signal });
    const songs = res?.songs || res?.result?.songs || [];
    return pickMatchedNcmId(songs, meta);
  } catch {
    return 0;
  } finally {
    linked.cleanup();
  }
}

async function resolveMatchedSource(ncmId, level, immerse, opts) {
  if (!ncmId || opts?.signal?.aborted) return null;
  const linked = createLinkedController(opts?.signal, opts?.timeoutMs || 12000);
  let matchErr = null;
  try {
    try {
      const options = { alts: true, ...opts, signal: linked.signal, match: 'only' };
      const info = await api.songUrl(ncmId, level || 'auto', immerse, options);
      const formatted = formatSongUrl(info, level || 'auto', options);
      if (formatted) return formatted;
    } catch (e) {
      if (e.status === 401) throw e;
      matchErr = e;
    }

    // 兼容未部署 match=only 的旧后端：主路径已返回 playback_match_failed 或已取消时跳过重复探测。
    if (!linked.signal?.aborted && matchErr?.code !== 'playback_match_failed') {
      try {
        const d = await api.ncm('/song/url/match', { id: ncmId }, { signal: linked.signal });
        const url = pickUrl(d);
        if (url) return { url, type: 'mp3', level: 'unblock' };
      } catch { /* 解灰服务不可用时继续兜底 */ }
    }
    return null;
  } finally {
    linked.cleanup();
  }
}

async function resolveLegacyNetease(ncmId, signal) {
  if (!ncmId || signal?.aborted) return null;
  try {
    const d = await api.ncm('/song/url', { id: ncmId, br: 320000 }, { signal });
    const url = pickUrl(d);
    const song = Array.isArray(d?.data) ? d.data[0] : d?.data || d;
    if (url && !song?.freeTrialInfo) {
      return { url, type: song?.type || 'mp3', level: 'legacy', size: song?.size, br: song?.br };
    }
  } catch { /* 忽略 */ }
  return null;
}

async function resolveCrossPlatformFallback(meta, opts, { ncmId = 0, level = 'auto', immerse, includeLegacy = false, skipQqmusic = false, skipKugou = false } = {}) {
  if (opts?.signal?.aborted) return null;

  // 顺位 1：QQ 音乐（服务端注入 Cookie）
  if (!opts?.skipQqmusic && !skipQqmusic) {
    try { opts?.onFallback?.('qqmusic'); } catch { /* 忽略 */ }
    const qq = await resolveQqFallback(meta, {
      level,
      timeoutMs: 9000,
      signal: opts?.signal,
      refresh: !!opts?.refresh,
      supportsDolby: opts?.supportsDolby ?? supportsDolby(),
    });
    if (qq?.url) return qq;
    if (opts?.signal?.aborted) return null;
  }

  // 顺位 2：酷狗概念版
  if (!opts?.skipKugou && !skipKugou) {
    try { opts?.onFallback?.('kugou'); } catch { /* 忽略 */ }
    const kugou = await resolveKugouFallback(meta, { level, timeoutMs: 9000, signal: opts?.signal });
    if (kugou?.url) return kugou;
    if (opts?.signal?.aborted) return null;
  }

  // 顺位 3：YouTube Music
  if (!opts?.skipYtmusic) {
    try { opts?.onFallback?.('ytmusic'); } catch { /* 忽略 */ }
    const ytmusic = await resolveYtmusicFallback(meta, { timeoutMs: 9000, signal: opts?.signal });
    if (ytmusic?.url) return ytmusic;
    if (opts?.signal?.aborted) return null;
  }

  // 顺位 4（最终兜底）：匹配音源（UNM / 落月 QQ）∥ 旧版 /song/url
  try { opts?.onFallback?.('match'); } catch { /* 忽略 */ }
  const branches = [
    async signal => {
      const targetNcmId = ncmId || await findNcmIdForMeta(meta, { signal, timeoutMs: 4000 });
      if (!targetNcmId || signal?.aborted) return null;
      return resolveMatchedSource(targetNcmId, level, immerse, { ...opts, signal, timeoutMs: 12000 });
    },
  ];
  if (includeLegacy && ncmId) {
    branches.push(signal => resolveLegacyNetease(ncmId, signal));
  }
  return firstValidResult(branches, opts?.signal);
}

/**
 * 解析可播放地址。
 * @param {object} meta 歌曲对象（需 ncm_id）
 * @param {string} level 音质档（auto 时由服务端择优）
 * @param {string} [immerse] 仅 sky 生效：c51(5.1) / ste(环绕立体声)
 * @param {object} [opts] 透传给后端的开关：{ refresh:true 重拿地址、host: 指定 CDN 边缘 }
 * @returns {Promise<{url:string,type:string,level:string,host?:string,hosts?:string[]}>}
 */
export async function resolveSongUrl(meta, level, immerse, opts) {
  if (isBilibiliSong(meta)) return resolveBilibiliSong(meta, level, opts);
  if (isKugouSong(meta)) {
    try {
      const serverSource = network.provider === 'server' ? importedServerAudio() : null;
      if (serverSource?.selected && serverSource.platforms?.includes('kugou')) {
        const raw = await resolveServerAudio(meta.kugou_id, level, {
          platform: 'kugou',
          refresh: !!opts?.refresh,
        });
        return formatSongUrl(raw, level) || raw;
      }
      return await resolveKugouSong(meta, level, opts?.supportsDolby ?? supportsDolby());
    } catch (e) {
      if (e.status === 401 || e.code === 'account_access_restricted' || opts?.noFallback) throw e;
      const fallback = await resolveCrossPlatformFallback(meta, opts, { skipKugou: true });
      if (fallback) return fallback;
      e.noAutoNext = true;
      throw e;
    }
  }
  if (isQqSong(meta)) {
    const qqDolby = opts?.supportsDolby ?? supportsDolby();
    try {
      const serverSource = network.provider === 'server' ? importedServerAudio() : null;
      if (serverSource?.selected && serverSource.platforms?.includes('qqmusic')) {
        const raw = await resolveServerAudio(meta.qq_mid, level, {
          platform: 'qqmusic',
          refresh: !!opts?.refresh,
          supportsDolby: qqDolby,
        });
        return formatSongUrl(raw, level, { supportsDolby: qqDolby }) || raw;
      }
      return await resolveQqSong(meta, level, { ...opts, supportsDolby: qqDolby });
    } catch (e) {
      const caps = await qqCapabilities().catch(() => null);
      if ((!hasQqSession() && !caps?.playback) || e.status === 401 || e.code === 'account_access_restricted' || opts?.noFallback) throw e;
      const fallback = await resolveCrossPlatformFallback(meta, opts, { skipQqmusic: true });
      if (fallback) return fallback;
      e.noAutoNext = true;
      throw e;
    }
  }
  const identity = sourceIdentity();
  let info;
  try { info = await resolveProviderUrl(meta, level, immerse, opts); }
  catch (e) {
    if (network.provider === 'server' || /Key/.test(e.message || '') || identity !== sourceIdentity()) e.noAutoNext = true;
    throw e;
  }
  if (identity !== sourceIdentity()) throw Object.assign(new Error('音源设置已改变，请重新播放'), { noAutoNext: true });
  return info;
}

async function resolveProviderUrl(meta, level, immerse, opts, provider = network.provider) {
  if (!meta || !meta.ncm_id) throw new Error('缺少歌曲信息');
  if (provider === 'server') {
    const serverOpts = { ...opts, supportsDolby: level === 'auto' && opts?.supportsDolby === true && supportsDolby() };
    if (level === 'auto') {
      if (serverOpts.supportsVivid === true) {
        const caps = supportsAv3aAudio() ? await av3aCapabilities() : null;
        if (!caps?.enabled) serverOpts.supportsVivid = false;
        else { serverOpts.av3aReady = true; serverOpts.av3aAssets = caps.assets; }
      } else {
        serverOpts.supportsVivid = false;
      }
    } else if (level === 'dolby') {
      if (!supportsDolby()) throw new Error('当前环境暂不支持杜比全景声解码');
    } else if (level === 'vivid') {
      const caps = supportsAv3aAudio() ? await av3aCapabilities() : null;
      if (caps?.enabled) {
        serverOpts.av3aReady = true;
        serverOpts.av3aAssets = caps.assets;
      } else {
        throw new Error('当前环境暂不支持臻音全景声软件解码');
      }
    }
    const serverSource = importedServerAudio();
    const skipPrimary = !!(opts?.skipQqmusic || opts?.skipKugou || opts?.skipYtmusic);
    let primaryErr = null;
    if (!skipPrimary) {
      try {
        const raw = await resolveServerAudio(meta.ncm_id, level, {
          ...serverOpts,
          format: preferredYtmusicFormat(),
        });
        const formatted = formatSongUrl(raw, level, serverOpts) || raw;
        if (raw?.matchSource === 'qqmusic' || raw?.matchSource === 'kugou' || raw?.matchSource === 'ytmusic') {
          return {
            ...formatted,
            provider: raw.provider || raw.matchSource,
            level: raw.matchSource,
            fallback: true,
          };
        }
        return formatted;
      } catch (err) {
        primaryErr = err;
      }
    }
    if (
      !opts?.noFallback &&
      primaryErr?.status !== 401 &&
      primaryErr?.code !== 'account_access_restricted' &&
      serverSource?.selected &&
      meta?.name
    ) {
      const canQqmusic = !opts?.skipQqmusic && serverSource.platforms?.includes('qqmusic');
      const canKugou = !opts?.skipKugou && serverSource.platforms?.includes('kugou');
      const canYtmusic = !opts?.skipYtmusic && serverSource.platforms?.includes('ytmusic');
      if (canQqmusic) {
        try { opts?.onFallback?.('qqmusic'); } catch { /* 忽略 */ }
        try {
          const fallback = await resolveServerAudio('', mapNeteaseToQqQuality(level), {
            platform: 'qqmusic',
            title: meta.name,
            artist: meta.artists || '',
            durationMs: Number(meta.duration) || 0,
            refresh: !!opts?.refresh,
            supportsDolby: serverOpts.supportsDolby,
          });
          if (fallback?.url) return { ...fallback, provider: 'qqmusic', level: 'qqmusic', fallback: true };
        } catch { /* fall through to KuGou */ }
      }
      if (canKugou) {
        try { opts?.onFallback?.('kugou'); } catch { /* 忽略 */ }
        try {
          const fallback = await resolveServerAudio('', mapNeteaseToKugouQuality(level), {
            platform: 'kugou',
            title: meta.name,
            artist: meta.artists || '',
            durationMs: Number(meta.duration) || 0,
          });
          if (fallback?.url) return { ...fallback, provider: 'kugou', level: 'kugou', fallback: true };
        } catch { /* fall through to YouTube Music */ }
      }
      if (canYtmusic) {
        try { opts?.onFallback?.('ytmusic'); } catch { /* 忽略 */ }
        try {
          const fallback = await resolveServerAudio('', 'auto', {
            platform: 'ytmusic',
            title: meta.name,
            artist: meta.artists || '',
            durationMs: Number(meta.duration) || 0,
            format: preferredYtmusicFormat(),
          });
          if (fallback?.url) return { ...fallback, provider: 'ytmusic', level: 'ytmusic', fallback: true };
        } catch { /* fall through to primary error */ }
      }
    }
    throw primaryErr || new Error('服务器音源未提供可用地址');
  }
  if (provider === 'leiz') {
    const key = network.key;
    if (!key) throw new Error('请先填写 LeiZ API Key');
    try {
      const ctl = new AbortController(), timer = setTimeout(() => ctl.abort(), 15000);
      try {
        const q = new URLSearchParams({ id: meta.ncm_id, level: level === 'auto' ? 'jymaster' : (level || 'exhigh') });
        const r = await fetch('https://api.bileizhen.top/api/netease?' + q,
          { headers: { 'x-api-key': key, Accept: 'application/json' }, credentials: 'omit', redirect: 'error', signal: ctl.signal });
        if (!r.ok) throw Error(r.status === 401 || r.status === 403 ? 'LeiZ API Key 无效或无权限' : 'LeiZ 请求失败（HTTP ' + r.status + '）');
        const d = await r.json();
        if (d.success !== true || !d.data || !d.data.url) throw Error('LeiZ 未提供可用音源');
        const url = new URL(d.data.url);
        if (url.protocol !== 'https:' || url.username || url.password) throw Error('音源未提供安全 HTTPS 地址');
        return { ...d.data, url: url.href, provider };
      } finally { clearTimeout(timer); }
    } catch (e) {
      if (/Key/.test(e.message || '') || opts?.noFallback) throw e;
      const fallback = await resolveCrossPlatformFallback(meta, opts, { ncmId: meta.ncm_id });
      if (fallback) return fallback;
      throw e;
    }
  }
  return resolveCurrentMusicUrl(meta, level, immerse, opts);
}

async function resolveCurrentMusicUrl(meta, level, immerse, opts) {
  if (!meta || !meta.ncm_id) throw new Error('缺少歌曲信息');
  const id = meta.ncm_id;
  let lastErr = null;

  // 1) 主路径：服务端官方档位择优（match=0 仅查官方，失败后再依次进入 QQ 音乐 → 酷狗概念版 → ytmusic → 匹配音源）
  try {
    const options = { alts: true, allowBilibili: true, match: '0', ...opts };
    if (level === 'auto') {
      options.supportsDolby = opts?.supportsDolby === true && supportsDolby();
      if (opts?.supportsVivid === true) {
        const caps = supportsAv3aAudio() ? await av3aCapabilities() : null;
        if (caps?.enabled) {
          options.av3aReady = true;
          options.av3aAssets = caps.assets;
        } else {
          options.supportsVivid = false;
        }
      } else {
        options.supportsVivid = false;
      }
    } else if (level === 'dolby') {
      if (!supportsDolby()) throw new Error('当前环境暂不支持杜比全景声解码');
    } else if (level === 'vivid') {
      const caps = supportsAv3aAudio() ? await av3aCapabilities() : null;
      if (caps?.enabled) {
        options.av3aReady = true;
        options.av3aAssets = caps.assets;
      } else {
        throw new Error('当前环境暂不支持臻音全景声软件解码');
      }
    }
    const info = await api.songUrl(id, level, immerse, options);
    const formatted = formatSongUrl(info, level, options);
    if (formatted) return formatted;
    lastErr = new Error('该音质档位无可用地址');
  } catch (e) {
    if (e.status === 401) throw e;
    lastErr = e;
  }

  if (opts?.noFallback) {
    throw new Error(lastErr && lastErr.message ? lastErr.message : '该音质档位无可用地址');
  }

  // 2) 跨平台顺序回退：QQ 音乐 → 酷狗概念版 → YouTube Music → 匹配音源 ∥ 老接口兜底
  const fallback = await resolveCrossPlatformFallback(meta, opts, { ncmId: id, level, immerse, includeLegacy: true });
  if (fallback) return fallback;

  // 3) 明确失败原因：能区分「版权不可播」与「网络/上游异常」
  if (!opts?.signal?.aborted) {
    try {
      const c = await api.ncm('/check/music', { id }, { signal: opts?.signal });
      if (c && c.success === false) throw new Error('该歌曲当前不可播放（版权或地区限制）');
    } catch (e) {
      if (e && /不可播放/.test(e.message || '')) throw e;
    }
  }

  throw new Error(lastErr && lastErr.message ? lastErr.message : '无法获取播放地址');
}
