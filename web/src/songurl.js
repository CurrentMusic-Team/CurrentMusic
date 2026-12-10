// 播放地址解析：当前源 → YouTube Music（ytmusic）→ 匹配音源（match=only / /song/url/match）→ 旧版兜底
import { network, sourceIdentity } from './network.js';
import { api } from './api.js';
import { isKugouSong, resolveKugouSong } from './kugou.js';
import { bilibiliMediaUrl, isBilibiliSong, resolveBilibiliSong } from './bilibili.js';
import { buildYtmusicQuery, pickMatchingTrack, resolveYtmusicFallback } from './ytmusic.js';

const NCM_NUM_ID = /^[1-9]\d{0,17}$/;

// EC-3 解码能力由当前浏览器报告。实际输出由系统和音频设备决定。
function supportsDolby() {
  if (typeof Audio === 'undefined') return false;
  const support = new Audio().canPlayType?.('audio/mp4; codecs="ec-3"');
  return support === 'probably' || support === 'maybe';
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

function formatSongUrl(info, level, options) {
  const url = pickUrl(info);
  if (!url) return null;
  const autoSpatial = level === 'auto' && ((info?.level === 'dolby' && options.supportsDolby) ||
    (info?.level === 'vivid' && options.supportsVivid !== false)) ? info.level : '';
  return Object.assign({}, info, {
    url: info?.provider === 'bilibili' ? bilibiliMediaUrl(url) : url,
    type: (info && info.type) || 'mp3',
    level: (info && info.level) || level || 'auto',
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

async function findNcmIdForMeta(meta) {
  const query = buildYtmusicQuery(meta);
  if (!query) return 0;
  try {
    const res = await api.search(query, 0, 5, 'song');
    const songs = res?.songs || res?.result?.songs || [];
    return pickMatchedNcmId(songs, meta);
  } catch {
    return 0;
  }
}

async function resolveMatchedSource(ncmId, level, immerse, opts) {
  if (!ncmId) return null;
  let matchErr = null;
  try {
    const options = { alts: true, ...opts, match: 'only' };
    const info = await api.songUrl(ncmId, level || 'auto', immerse, options);
    const formatted = formatSongUrl(info, level || 'auto', options);
    if (formatted) return formatted;
  } catch (e) {
    if (e.status === 401) throw e;
    matchErr = e;
  }

  // 兼容未部署 match=only 的旧后端：主路径已返回 playback_match_failed 时跳过重复探测。
  if (matchErr?.code !== 'playback_match_failed') {
    try {
      const d = await api.ncm('/song/url/match', { id: ncmId });
      const url = pickUrl(d);
      if (url) return { url, type: 'mp3', level: 'unblock' };
    } catch { /* 解灰服务不可用时继续兜底 */ }
  }
  return null;
}

async function resolveCrossPlatformFallback(meta, opts, { ncmId = 0, level = 'auto', immerse } = {}) {
  if (!opts?.skipYtmusic) {
    const yt = await resolveYtmusicFallback(meta);
    if (yt) return yt;
  }
  const targetNcmId = ncmId || await findNcmIdForMeta(meta);
  if (targetNcmId) {
    const matched = await resolveMatchedSource(targetNcmId, level, immerse, opts);
    if (matched) return matched;
  }
  return null;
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
      return await resolveKugouSong(meta, level, opts?.supportsDolby ?? supportsDolby());
    } catch (e) {
      if (e.status === 401 || e.code === 'account_access_restricted' || opts?.noFallback) throw e;
      const fallback = await resolveCrossPlatformFallback(meta, opts);
      if (fallback) return fallback;
      e.noAutoNext = true;
      throw e;
    }
  }
  const identity = sourceIdentity();
  let info;
  try { info = await resolveProviderUrl(meta, level, immerse, opts); }
  catch (e) {
    if (/Key/.test(e.message || '') || identity !== sourceIdentity()) e.noAutoNext = true;
    throw e;
  }
  if (identity !== sourceIdentity()) throw Object.assign(new Error('音源设置已改变，请重新播放'), { noAutoNext: true });
  return info;
}

async function resolveProviderUrl(meta, level, immerse, opts, provider = network.provider) {
  if (!meta || !meta.ncm_id) throw new Error('缺少歌曲信息');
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

  // 1) 主路径：服务端官方档位择优（match=0 仅查官方，失败后再进入 ytmusic -> 匹配音源）
  try {
    const options = { alts: true, allowBilibili: true, match: '0', ...opts };
    if (level === 'auto' && options.supportsDolby === undefined) options.supportsDolby = supportsDolby();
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

  // 2) 跨平台回退链：优先 YouTube Music，失败再尝试匹配音源
  const fallback = await resolveCrossPlatformFallback(meta, opts, { ncmId: id, level, immerse });
  if (fallback) return fallback;

  // 3) 老接口兜底
  try {
    const d = await api.ncm('/song/url', { id, br: 320000 });
    const url = pickUrl(d);
    const song = Array.isArray(d?.data) ? d.data[0] : d?.data || d;
    if (url && !song?.freeTrialInfo) return { url, type: song?.type || 'mp3', level: 'legacy',
      size: song?.size, br: song?.br };
  } catch { /* 继续 */ }

  // 4) 明确失败原因：能区分「版权不可播」与「网络/上游异常」
  try {
    const c = await api.ncm('/check/music', { id });
    if (c && c.success === false) throw new Error('该歌曲当前不可播放（版权或地区限制）');
  } catch (e) {
    if (e && /不可播放/.test(e.message || '')) throw e;
  }

  throw new Error(lastErr && lastErr.message ? lastErr.message : '无法获取播放地址');
}
