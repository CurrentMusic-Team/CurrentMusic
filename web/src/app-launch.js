// 歌曲落地页唤起 CurrentMusicX App 与双源下载元数据拉取（兼容 Chrome 58+）。
import { settings } from './api.js';

export const X_PACKAGE = 'com.bileizhen.currentmusic';
export const X_SCHEME = 'currentmusicx';
export const X_GITHUB_RELEASES_URL = 'https://github.com/bileizhen/CurrentMusicX/releases';
const PROJECT_HOSTS = [
  'music.20110208.xyz',
  'cm.bileizhen.top',
  'currentmusic.geekertao.com',
  'music.ctcehs.com',
];

const AUTO_LAUNCH_PREFIX = 'cm.song.autolaunch:';
const SECONDARY_SCHEME_MS = 650;
const LAUNCH_DETECT_MS = 1800;
const FETCH_TIMEOUT_MS = 6000;

function hasSessionFlag(key) {
  try { return sessionStorage.getItem(key) === '1'; } catch { return false; }
}

function setSessionFlag(key) {
  try { sessionStorage.setItem(key, '1'); } catch { /* 隐私模式忽略 */ }
}

export function detectAppLaunchEnv() {
  const isCmwa = !!(typeof window !== 'undefined' && window.NativeApi && window.NativeApi.versionCode);
  const ua = (typeof navigator !== 'undefined' && navigator.userAgent) || '';
  const platform = (typeof navigator !== 'undefined' && navigator.platform) || '';
  const touchPoints = (typeof navigator !== 'undefined' && navigator.maxTouchPoints) || 0;
  const isAndroid = /Android/i.test(ua);
  const isIOS = /iPhone|iPad|iPod/i.test(ua) || (platform === 'MacIntel' && touchPoints > 1);
  const isWeChat = /MicroMessenger/i.test(ua);
  const isQQ = /\bQQ\//i.test(ua) && !/MQQBrowser/i.test(ua);
  const isWeibo = /Weibo/i.test(ua);
  const isDingTalk = /DingTalk/i.test(ua);
  const isAlipay = /AlipayClient/i.test(ua);
  const isFeishu = /Feishu|Lark/i.test(ua);
  const isInAppBlocked = isWeChat || isQQ || isWeibo || isDingTalk || isAlipay || isFeishu;
  let inAppName = '';
  if (isWeChat) inAppName = '微信';
  else if (isQQ) inAppName = 'QQ';
  else if (isWeibo) inAppName = '微博';
  else if (isDingTalk) inAppName = '钉钉';
  else if (isAlipay) inAppName = '支付宝';
  else if (isFeishu) inAppName = '飞书';
  else if (isInAppBlocked) inAppName = '当前应用内置浏览器';

  // 所有外部 Android 浏览器优先使用携带 scheme=https 与包名的 intent://：
  // 已安装的 CurrentMusicX（v1.3.8 / CI 构建）及未来支持 currentmusicx:// 的版本均可直接响应；
  // 若浏览器忽略 intent:// 且页面仍停留前台，再短延迟尝试 currentmusicx:// 兜底。
  const preferAndroidIntent = isAndroid && !isInAppBlocked;

  return {
    isCmwa,
    isAndroid,
    isIOS,
    isMobile: isAndroid || isIOS,
    isInAppBlocked,
    inAppName,
    preferAndroidIntent,
    canLaunchApp: isAndroid && !isCmwa && !isInAppBlocked,
  };
}

export function songProjectHost() {
  const host = (typeof location !== 'undefined' && location.hostname) || '';
  return PROJECT_HOSTS.includes(host) ? host : PROJECT_HOSTS[0];
}

export function songSchemeUrl(id) {
  return `${X_SCHEME}://song/${encodeURIComponent(String(id))}`;
}

export function songFallbackUrl(id) {
  const base = location.href.split('#')[0];
  return `${base}#/song/${encodeURIComponent(String(id))}?app_fallback=1`;
}

export function songHttpsIntentUrl(id) {
  const sid = encodeURIComponent(String(id));
  const host = songProjectHost();
  const fallback = encodeURIComponent(songFallbackUrl(id));
  return `intent://${host}/app/#/song/${sid}#Intent;scheme=https;package=${X_PACKAGE};`
    + `action=android.intent.action.VIEW;category=android.intent.category.BROWSABLE;`
    + `S.browser_fallback_url=${fallback};end`;
}

export function songCustomIntentUrl(id) {
  const sid = encodeURIComponent(String(id));
  const fallback = encodeURIComponent(songFallbackUrl(id));
  return `intent://song/${sid}#Intent;scheme=${X_SCHEME};package=${X_PACKAGE};`
    + `action=android.intent.action.VIEW;category=android.intent.category.BROWSABLE;`
    + `S.browser_fallback_url=${fallback};end`;
}

export function songIntentUrl(id) {
  return songHttpsIntentUrl(id);
}

export function shouldAutoLaunchSong(id, query, env = detectAppLaunchEnv()) {
  if (!id || id <= 0) return false;
  if (!env.canLaunchApp) return false;
  if (query && query.app_fallback === '1') return false;
  if (hasSessionFlag(AUTO_LAUNCH_PREFIX + id)) return false;
  return true;
}

/**
 * 尝试向浏览器请求打开流声音乐 App（CurrentMusicX）。
 * 返回清理函数，用于在页面卸载/切换时移除监听与定时器。
 */
export function launchSongInApp(id, { auto = false, env = detectAppLaunchEnv(), onStatus, skipNavigation = false } = {}) {
  if (!id || id <= 0 || env.isCmwa) return () => {};
  if (auto) setSessionFlag(AUTO_LAUNCH_PREFIX + id);

  const primaryUrl = env.preferAndroidIntent ? songHttpsIntentUrl(id) : songSchemeUrl(id);
  const secondaryUrl = env.preferAndroidIntent ? songSchemeUrl(id) : '';
  let settled = false;
  let timer = null;
  let secondaryTimer = null;

  const cleanup = () => {
    if (secondaryTimer !== null) {
      clearTimeout(secondaryTimer);
      secondaryTimer = null;
    }
    if (timer !== null) {
      clearTimeout(timer);
      timer = null;
    }
    document.removeEventListener('visibilitychange', onLeave);
    window.removeEventListener('pagehide', onLeave);
    window.removeEventListener('blur', onLeave);
  };

  const finish = (status) => {
    if (settled) return;
    settled = true;
    cleanup();
    if (typeof onStatus === 'function') onStatus(status);
  };

  const onLeave = (e) => {
    if (e && e.type === 'visibilitychange' && !document.hidden) return;
    finish('handed_off');
  };

  if (typeof onStatus === 'function') onStatus('launching');
  document.addEventListener('visibilitychange', onLeave);
  window.addEventListener('pagehide', onLeave);
  window.addEventListener('blur', onLeave);

  if (secondaryUrl) {
    secondaryTimer = setTimeout(() => {
      secondaryTimer = null;
      if (settled || document.hidden) return;
      if (/[?&]app_fallback=1(?:&|$)/.test(location.hash || '')) return;
      try {
        location.href = secondaryUrl;
      } catch { /* 忽略不支持的自定义协议 */ }
    }, SECONDARY_SCHEME_MS);
  }

  timer = setTimeout(() => {
    if (document.hidden) finish('handed_off');
    else finish('not_opened');
  }, LAUNCH_DETECT_MS);

  if (!skipNavigation) {
    try {
      location.href = primaryUrl;
    } catch {
      finish('not_opened');
    }
  }

  return cleanup;
}

export function formatApkSize(bytes) {
  const n = Number(bytes);
  if (!Number.isFinite(n) || n <= 0) return '';
  if (n >= 1024 * 1024 * 1024) return `${(n / (1024 * 1024 * 1024)).toFixed(2)} GB`;
  if (n >= 1024 * 1024) return `${(n / (1024 * 1024)).toFixed(1)} MB`;
  if (n >= 1024) return `${Math.round(n / 1024)} KB`;
  return `${Math.round(n)} B`;
}

export function formatShortDate(value) {
  if (!value) return '';
  const d = new Date(value);
  if (Number.isNaN(d.getTime())) return '';
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${y}-${m}-${day}`;
}

export function isSafeDownloadUrl(url) {
  if (typeof url !== 'string' || !url) return false;
  try {
    const parsed = new URL(url, location.href);
    if (parsed.protocol === 'https:') return true;
    return parsed.protocol === 'http:' && parsed.origin === location.origin;
  } catch {
    return false;
  }
}

export function defaultDownloadSources() {
  const base = String(settings.base || '').replace(/\/+$/, '');
  const serverUrl = `${base}/x/download/latest`;
  return {
    server: {
      url: isSafeDownloadUrl(serverUrl) ? serverUrl : X_GITHUB_RELEASES_URL,
      version: '',
      sizeText: '',
      date: '',
      mirrored: null,
      loaded: false,
    },
    githubCi: {
      url: X_GITHUB_RELEASES_URL,
      releasesUrl: X_GITHUB_RELEASES_URL,
      tag: '',
      sizeText: '',
      date: '',
      hasDirectApk: false,
      loaded: false,
    },
  };
}

async function fetchJsonWithTimeout(url, parentSignal) {
  const ctrl = typeof AbortController !== 'undefined' ? new AbortController() : null;
  let timer = null;
  const onParentAbort = () => { if (ctrl) ctrl.abort(); };
  if (ctrl && parentSignal) {
    if (parentSignal.aborted) ctrl.abort();
    else parentSignal.addEventListener('abort', onParentAbort, { once: true });
  }
  if (ctrl) timer = setTimeout(() => ctrl.abort(), FETCH_TIMEOUT_MS);
  try {
    const resp = await fetch(url, {
      method: 'GET',
      credentials: 'omit',
      headers: { Accept: 'application/json' },
      signal: ctrl ? ctrl.signal : undefined,
    });
    if (!resp.ok) throw new Error(`HTTP ${resp.status}`);
    return await resp.json();
  } finally {
    if (timer !== null) clearTimeout(timer);
    if (parentSignal) parentSignal.removeEventListener('abort', onParentAbort);
  }
}

export async function fetchCurrentMusicXSources({ signal } = {}) {
  const result = defaultDownloadSources();
  const base = String(settings.base || '').replace(/\/+$/, '');

  const [serverRes, ciRes] = await Promise.allSettled([
    fetchJsonWithTimeout(`${base}/x/version/latest`, signal),
    fetchJsonWithTimeout(`${base}/x/releases?channel=ci`, signal),
  ]);

  if (serverRes.status === 'fulfilled' && serverRes.value && typeof serverRes.value === 'object') {
    const data = serverRes.value;
    const apk = data.apk && typeof data.apk === 'object' ? data.apk : {};
    const ver = String(data.tag || (data.version ? `v${data.version}` : '') || '').trim();
    result.server = {
      url: isSafeDownloadUrl(`${base}/x/download/latest`)
        ? `${base}/x/download/latest`
        : (isSafeDownloadUrl(apk.githubUrl) ? apk.githubUrl : X_GITHUB_RELEASES_URL),
      version: ver,
      sizeText: formatApkSize(apk.size),
      date: formatShortDate(data.publishedAtIso || (data.publishedAt ? data.publishedAt * 1000 : '')),
      mirrored: typeof apk.mirrored === 'boolean' ? apk.mirrored : (typeof data.mirrored === 'boolean' ? data.mirrored : null),
      loaded: true,
    };
  }

  if (ciRes.status === 'fulfilled' && Array.isArray(ciRes.value)) {
    const latest = ciRes.value.find(item => item && typeof item === 'object' && item.tag_name);
    if (latest) {
      const assets = Array.isArray(latest.assets) ? latest.assets : [];
      const apkAsset = assets.find(a =>
        a && typeof a === 'object'
        && typeof a.name === 'string' && /\.apk$/i.test(a.name)
        && isSafeDownloadUrl(a.browser_download_url)
      );
      const htmlUrl = isSafeDownloadUrl(latest.html_url) ? latest.html_url : X_GITHUB_RELEASES_URL;
      result.githubCi = {
        url: apkAsset ? apkAsset.browser_download_url : htmlUrl,
        releasesUrl: htmlUrl,
        tag: String(latest.tag_name || '').trim(),
        sizeText: apkAsset ? formatApkSize(apkAsset.size) : '',
        date: formatShortDate(latest.published_at),
        hasDirectApk: !!apkAsset,
        loaded: true,
      };
    }
  }

  return result;
}
