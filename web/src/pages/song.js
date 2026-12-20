// 歌曲页（分享落地页）：
// - Android 外部浏览器扫码进入后自动向浏览器请求打开流声音乐 App（CurrentMusicX）；
// - 微信/QQ 等受限内置浏览器提供默认浏览器打开引导与复制链接兜底；
// - 展示升级后的歌曲主卡片与「服务器源（正式版）/ GitHub 源（CI 版）」双源下载推荐。
import { api } from '../api.js';
import { esc, toast, skelSong } from '../ui.js';
import { player } from '../player.js';
import { openShare, copyText, songUrl } from '../share.js';
import {
  defaultDownloadSources,
  detectAppLaunchEnv,
  fetchCurrentMusicXSources,
  launchSongInApp,
  shouldAutoLaunchSong,
  songHttpsIntentUrl,
} from '../app-launch.js';

let activeToken = 0;
let activeCleanup = null;

function disposeActive() {
  if (typeof activeCleanup === 'function') {
    const fn = activeCleanup;
    activeCleanup = null;
    fn();
  }
}

function fmtDuration(ms) {
  const sec = Math.floor((Number(ms) || 0) / 1000);
  if (sec <= 0) return '';
  const m = Math.floor(sec / 60);
  const s = sec % 60;
  return `${m}:${String(s).padStart(2, '0')}`;
}

function statusMeta(state, env) {
  if (state === 'launching') {
    return {
      tone: 'info',
      icon: 'open_in_new',
      title: '正在请求打开流声音乐 App…',
      desc: '请在浏览器弹窗中选择「允许」或「打开」以直接播放这首歌。',
    };
  }
  if (state === 'handed_off') {
    return {
      tone: 'ok',
      icon: 'check_circle',
      title: '已向浏览器发起打开请求',
      desc: '若未成功跳转，可点击下方「在流声音乐 App 中打开」重试，或直接在此收听。',
    };
  }
  if (state === 'fallback') {
    return {
      tone: 'warn',
      icon: 'info',
      title: '未检测到可唤起的流声音乐 App',
      desc: '可直接在网页端播放、在下方下载安装 CurrentMusicX，或点击「复制链接」后打开 App 自动识别播放。',
    };
  }
  if (state === 'not_opened') {
    return {
      tone: 'warn',
      icon: 'info',
      title: '浏览器未自动打开 App',
      desc: '请点击下方「在流声音乐 App 中打开」重试，也可「复制链接」后打开 App 自动识别播放或直接下载客户端。',
    };
  }
  return {
    tone: 'idle',
    icon: 'smartphone',
    title: '支持在流声音乐 App 中直达播放',
    desc: '已安装新版 CurrentMusicX 可一键唤起并自动播放当前歌曲。',
  };
}

function renderStatusBannerHTML(env, state) {
  if (env.isCmwa) return '';
  if (env.isInAppBlocked) {
    return `
      <div class="cm-songpage-banner is-guide" role="status">
        <span class="material-icons-outlined" aria-hidden="true">warning_amber</span>
        <div class="cm-sp-banner-body">
          <b>当前位于${esc(env.inAppName || '应用内置浏览器')}，无法直接唤起 App</b>
          <span>请点击右上角「···」选择「在默认浏览器打开」以自动跳转；也可先复制链接，再打开流声音乐 App 自动识别播放。</span>
        </div>
        <button type="button" class="cm-sp-banner-btn" data-sp-copy="1">复制链接</button>
      </div>`;
  }
  if (!env.canLaunchApp) return '';
  const info = statusMeta(state, env);
  return `
    <div class="cm-songpage-banner is-${info.tone}" id="spLaunchBanner" role="status" aria-live="polite">
      <span class="material-icons-outlined" data-sp-status-icon aria-hidden="true">${info.icon}</span>
      <div class="cm-sp-banner-body">
        <b data-sp-status-title>${esc(info.title)}</b>
        <span data-sp-status-desc>${esc(info.desc)}</span>
      </div>
    </div>`;
}

function serverMetaText(server) {
  const parts = [];
  if (server.version) parts.push(server.version);
  if (server.sizeText) parts.push(server.sizeText);
  if (server.mirrored === true) parts.push('服务器高速镜像');
  else if (server.mirrored === false) parts.push('镜像同步中 · 自动回退 GitHub');
  else parts.push(server.loaded ? '服务器直连通道' : '服务器直连镜像 · 稳定版');
  return parts.join(' · ');
}

function ciMetaText(ci) {
  const parts = [];
  if (ci.tag) parts.push(ci.tag);
  if (ci.sizeText) parts.push(ci.sizeText);
  if (ci.date) parts.push(ci.date);
  return parts.length ? parts.join(' · ') : 'GitHub Actions 最新构建';
}

function renderDownloadCardHTML(env, sources) {
  if (env.isCmwa) return '';
  const srv = sources.server;
  const ci = sources.githubCi;
  const iosTip = env.isIOS
    ? ' · 当前为 iOS 设备，可直接在本页网页端收听'
    : '';
  return `
    <section class="cm-songpage-appcard" aria-labelledby="spAppHeading">
      <div class="cm-sp-app-head">
        <div class="cm-sp-app-icon" aria-hidden="true">
          <span class="material-icons-outlined">smartphone</span>
        </div>
        <div class="cm-sp-app-title">
          <div class="cm-sp-app-name">
            <h3 id="spAppHeading">下载流声音乐 App</h3>
            <span class="cm-sp-badge">推荐</span>
          </div>
          <p>CurrentMusicX 原生 Android 客户端，带来更流畅的播控体验与扫码直达播放。</p>
        </div>
      </div>

      <div class="cm-sp-features" aria-label="客户端亮点">
        <span><span class="material-icons-outlined" aria-hidden="true">auto_awesome</span>原生流畅</span>
        <span><span class="material-icons-outlined" aria-hidden="true">album</span>多音源聚合</span>
        <span><span class="material-icons-outlined" aria-hidden="true">music_note</span>灵动岛桌面歌词</span>
        <span><span class="material-icons-outlined" aria-hidden="true">open_in_new</span>扫码直达播放</span>
      </div>

      <div class="cm-songpage-sources">
        <article class="cm-sp-src is-primary">
          <div class="cm-sp-src-top">
            <span class="cm-sp-src-tag">国内高速 · 推荐</span>
            <span class="material-icons-outlined cm-sp-src-ic" aria-hidden="true">cloud</span>
          </div>
          <h4>服务器源（正式版）</h4>
          <p class="cm-sp-src-meta" id="spSrvMeta">${esc(serverMetaText(srv))}</p>
          <a class="cm-sp-dl-btn is-filled" id="spSrvLink" href="${esc(srv.url)}" target="_blank" rel="noopener noreferrer">
            <span class="material-icons-outlined" aria-hidden="true">download</span>
            <span>下载正式版 APK</span>
          </a>
        </article>

        <article class="cm-sp-src is-ci">
          <div class="cm-sp-src-top">
            <span class="cm-sp-src-tag is-ci">抢先体验 · 最新提交</span>
            <span class="material-icons-outlined cm-sp-src-ic" aria-hidden="true">open_in_new</span>
          </div>
          <h4>GitHub 源（CI 版）</h4>
          <p class="cm-sp-src-meta" id="spCiMeta">${esc(ciMetaText(ci))}</p>
          <a class="cm-sp-dl-btn is-tonal" id="spCiLink" href="${esc(ci.url)}" target="_blank" rel="noopener noreferrer">
            <span class="material-icons-outlined" aria-hidden="true">download</span>
            <span id="spCiBtnText">${ci.hasDirectApk ? '下载最新 CI 版' : '前往 Releases 下载'}</span>
          </a>
          <a class="cm-sp-src-sub" id="spCiAllLink" href="${esc(ci.releasesUrl)}" target="_blank" rel="noopener noreferrer">
            查看 GitHub Releases 全部版本
            <span class="material-icons-outlined" aria-hidden="true">open_in_new</span>
          </a>
        </article>
      </div>

      <p class="cm-sp-app-note">Android 8.0 及以上 · 正式版稳定省心，CI 版包含最新提交与本页一键唤起支持${esc(iosTip)}</p>
    </section>`;
}

export async function render(el, params) {
  disposeActive();
  const token = ++activeToken;
  const id = parseInt((params && params[0]) || 0, 10);
  const query = (params && params.query) || {};
  const env = detectAppLaunchEnv();
  const abortCtrl = typeof AbortController !== 'undefined' ? new AbortController() : null;
  let rafId = 0;
  let delayTimer = null;
  let stopLaunch = null;
  let launchState = query.app_fallback === '1'
    ? 'fallback'
    : (shouldAutoLaunchSong(id, query, env) ? 'launching' : 'idle');

  const cleanupAll = () => {
    if (rafId) { cancelAnimationFrame(rafId); rafId = 0; }
    if (delayTimer !== null) { clearTimeout(delayTimer); delayTimer = null; }
    if (stopLaunch) { stopLaunch(); stopLaunch = null; }
    if (abortCtrl) abortCtrl.abort();
    window.removeEventListener('hashchange', onLeaveRoute);
  };
  const onLeaveRoute = () => {
    if (activeToken === token) {
      activeCleanup = null;
      cleanupAll();
    }
  };
  activeCleanup = cleanupAll;
  window.addEventListener('hashchange', onLeaveRoute, { once: true });

  const isAlive = () => activeToken === token && el.isConnected;

  const updateLaunchUI = (state) => {
    launchState = state;
    if (!isAlive()) return;
    const banner = el.querySelector('#spLaunchBanner');
    if (!banner) return;
    const info = statusMeta(state, env);
    banner.className = `cm-songpage-banner is-${info.tone}`;
    const iconEl = banner.querySelector('[data-sp-status-icon]');
    const titleEl = banner.querySelector('[data-sp-status-title]');
    const descEl = banner.querySelector('[data-sp-status-desc]');
    if (iconEl) iconEl.textContent = info.icon;
    if (titleEl) titleEl.textContent = info.title;
    if (descEl) descEl.textContent = info.desc;
  };

  const triggerLaunch = (auto, { skipNavigation = false } = {}) => {
    if (!id || id <= 0 || !env.canLaunchApp) return;
    if (stopLaunch) { stopLaunch(); stopLaunch = null; }
    stopLaunch = launchSongInApp(id, {
      auto,
      env,
      skipNavigation,
      onStatus: (state) => {
        updateLaunchUI(state);
        if (!auto && state === 'not_opened' && isAlive()) {
          toast('未检测到流声音乐 App，可在下方下载安装或复制链接打开');
          const appCard = el.querySelector('.cm-songpage-appcard');
          if (appCard && typeof appCard.scrollIntoView === 'function') {
            appCard.scrollIntoView({ behavior: 'smooth', block: 'nearest' });
          }
        }
      },
    });
  };

  const copyShareLink = async (song) => {
    const shareTarget = song || { type: 'song', id, ncm_id: id };
    const url = id > 0 ? songUrl(shareTarget) : location.href;
    const ok = await copyText(url);
    toast(ok ? '歌曲链接已复制' : '复制失败，请手动复制地址栏链接');
  };

  let sources = defaultDownloadSources();
  const applySourcesToDom = () => {
    if (!isAlive()) return;
    const srvMeta = el.querySelector('#spSrvMeta');
    const srvLink = el.querySelector('#spSrvLink');
    const ciMeta = el.querySelector('#spCiMeta');
    const ciLink = el.querySelector('#spCiLink');
    const ciBtnText = el.querySelector('#spCiBtnText');
    const ciAllLink = el.querySelector('#spCiAllLink');
    if (srvMeta) srvMeta.textContent = serverMetaText(sources.server);
    if (srvLink) srvLink.href = sources.server.url;
    if (ciMeta) ciMeta.textContent = ciMetaText(sources.githubCi);
    if (ciLink) ciLink.href = sources.githubCi.url;
    if (ciBtnText) ciBtnText.textContent = sources.githubCi.hasDirectApk ? '下载最新 CI 版' : '前往 Releases 下载';
    if (ciAllLink) ciAllLink.href = sources.githubCi.releasesUrl;
  };

  // 先展示骨架屏，并在首帧后立刻发起自动唤起（不阻塞等待歌曲详情接口）
  el.innerHTML = skelSong();

  const sourcesPromise = env.isCmwa
    ? null
    : fetchCurrentMusicXSources({ signal: abortCtrl ? abortCtrl.signal : undefined })
      .then((next) => {
        if (!isAlive()) return;
        sources = next;
        applySourcesToDom();
      })
      .catch(() => { /* 保留默认兜底链接 */ });

  if (shouldAutoLaunchSong(id, query, env)) {
    rafId = requestAnimationFrame(() => {
      rafId = 0;
      delayTimer = setTimeout(() => {
        delayTimer = null;
        if (isAlive()) triggerLaunch(true);
      }, 120);
    });
  }

  let s = null;
  if (id > 0) {
    try {
      const d = await api.songDetail([id]);
      // /ncm/song/detail 已是归一化结构（ncm_id / artists 字符串 / album / pic），
      // 不要再套 ncmSongs（它要求 s.id，会把整条过滤成空——分享链接会显示"不存在"）。
      const hit = (d.songs || [])[0];
      s = hit && hit.ncm_id ? hit : null;
    } catch (e) { /* 下面统一显示错误态，同时保留唤起与下载入口 */ }
  }
  if (!isAlive()) return;

  const bindCommonActions = (song) => {
    const openBtn = el.querySelector('#spOpenApp');
    if (openBtn) {
      openBtn.onclick = () => {
        toast('正在请求打开流声音乐 App…');
        // 不调用 preventDefault，保留浏览器对原生 <a href="intent://..."> 的完整手势唤起能力
        triggerLaunch(false, { skipNavigation: true });
      };
    }
    el.querySelectorAll('[data-sp-copy]').forEach((btn) => {
      btn.onclick = () => copyShareLink(song);
    });
  };

  const openHref = id > 0 && env.canLaunchApp ? songHttpsIntentUrl(id) : '';

  if (!s) {
    el.innerHTML = `
      <div class="cm-page cm-songpage">
        ${renderStatusBannerHTML(env, launchState)}
        <section class="cm-songpage-hero is-error">
          <div class="cm-sp-eyebrow">CurrentMusic · 歌曲分享</div>
          <div class="cm-songpage-cover is-empty">
            <span class="material-icons-outlined" aria-hidden="true">music_note</span>
          </div>
          <h2>${id > 0 ? '歌曲信息暂时无法加载' : '无效的歌曲链接'}</h2>
          <div class="cm-songpage-sub">${id > 0
            ? '可能受网络波动或版权状态影响，你仍可尝试打开 App 或稍后重试。'
            : '请确认二维码或分享链接是否完整。'}</div>
          <div class="cm-songpage-acts">
            ${id > 0 && env.canLaunchApp ? `
              <a class="cm-sp-open-btn" id="spOpenApp" href="${esc(openHref)}">
                <span class="material-icons-outlined" aria-hidden="true">open_in_new</span>
                <span>在流声音乐 App 中打开</span>
              </a>` : ''}
            ${id > 0 ? `
              <div class="cm-songpage-subacts">
                <mdui-button variant="tonal" id="spRetry">
                  <span class="material-icons-outlined" slot="icon" aria-hidden="true">refresh</span>
                  重新加载
                </mdui-button>
                <mdui-button variant="outlined" data-sp-copy="1">
                  <span class="material-icons-outlined" slot="icon" aria-hidden="true">content_copy</span>
                  复制链接
                </mdui-button>
              </div>` : ''}
          </div>
        </section>
        ${renderDownloadCardHTML(env, sources)}
        <div class="cm-songpage-tip">来自 CurrentMusic 流声音乐的歌曲分享</div>
      </div>`;
    bindCommonActions(null);
    const retryBtn = el.querySelector('#spRetry');
    if (retryBtn) retryBtn.onclick = () => render(el, params);
    if (sourcesPromise) applySourcesToDom();
    return;
  }

  const duration = fmtDuration(s.duration);
  const mvId = Number(s.mv) || 0;
  const coverSrc = s.pic ? `${s.pic}?param=600y600` : '';
  const coverBgSrc = s.pic ? `${s.pic}?param=180y180` : '';
  const showOpenAppPrimary = env.canLaunchApp;

  el.innerHTML = `
    <div class="cm-page cm-songpage">
      ${renderStatusBannerHTML(env, launchState)}
      <section class="cm-songpage-hero">
        ${coverBgSrc ? `<img class="cm-songpage-bg" src="${esc(coverBgSrc)}" alt="" aria-hidden="true">` : ''}
        <div class="cm-songpage-scrim" aria-hidden="true"></div>
        <div class="cm-songpage-hero-inner">
          <div class="cm-sp-eyebrow">CurrentMusic · 歌曲分享</div>
          <div class="cm-songpage-cover">${coverSrc
            ? `<img src="${esc(coverSrc)}" alt="${esc(s.name)} 封面">`
            : '<span class="material-icons-outlined" aria-hidden="true">music_note</span>'}</div>
          <h2>${esc(s.name)}</h2>
          <div class="cm-songpage-sub">${esc(s.artists || '未知歌手')}</div>
          ${(s.album || duration || mvId > 0) ? `
            <div class="cm-songpage-meta">
              ${s.album ? `<span class="cm-sp-chip"><span class="material-icons-outlined" aria-hidden="true">album</span>${esc(s.album)}</span>` : ''}
              ${duration ? `<span class="cm-sp-chip"><span class="material-icons-outlined" aria-hidden="true">schedule</span>${esc(duration)}</span>` : ''}
              ${mvId > 0 ? `<a class="cm-sp-chip is-link" href="#/mv/${mvId}"><span class="material-icons-outlined" aria-hidden="true">videocam</span>查看 MV</a>` : ''}
            </div>` : ''}
          <div class="cm-songpage-acts">
            ${showOpenAppPrimary ? `
              <a class="cm-sp-open-btn" id="spOpenApp" href="${esc(openHref)}">
                <span class="material-icons-outlined" aria-hidden="true">open_in_new</span>
                <span>在流声音乐 App 中打开</span>
              </a>
              <div class="cm-songpage-subacts">
                <mdui-button variant="tonal" id="spPlay">
                  <span class="material-icons-outlined" slot="icon" aria-hidden="true">play_arrow</span>
                  网页端播放
                </mdui-button>
                <mdui-button variant="outlined" id="spShare">
                  <span class="material-icons-outlined" slot="icon" aria-hidden="true">share</span>
                  分享
                </mdui-button>
                <mdui-button variant="outlined" data-sp-copy="1">
                  <span class="material-icons-outlined" slot="icon" aria-hidden="true">content_copy</span>
                  复制链接
                </mdui-button>
              </div>
            ` : `
              <mdui-button variant="filled" id="spPlay" class="cm-sp-primary-btn">
                <span class="material-icons-outlined" slot="icon" aria-hidden="true">play_arrow</span>
                立即播放
              </mdui-button>
              <div class="cm-songpage-subacts">
                <mdui-button variant="tonal" id="spShare">
                  <span class="material-icons-outlined" slot="icon" aria-hidden="true">share</span>
                  分享
                </mdui-button>
                <mdui-button variant="outlined" data-sp-copy="1">
                  <span class="material-icons-outlined" slot="icon" aria-hidden="true">content_copy</span>
                  复制链接
                </mdui-button>
              </div>
            `}
          </div>
        </div>
      </section>
      ${renderDownloadCardHTML(env, sources)}
      <div class="cm-songpage-tip">来自 CurrentMusic 流声音乐的歌曲分享</div>
    </div>`;

  bindCommonActions(s);
  el.querySelector('#spPlay').onclick = () => {
    player.playList([s], 0);
    toast('开始播放：' + s.name);
  };
  el.querySelector('#spShare').onclick = () => openShare(s);
  if (sourcesPromise) applySourcesToDom();
}

