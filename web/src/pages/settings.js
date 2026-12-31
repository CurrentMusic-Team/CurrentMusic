import { mountSettingsNavigation } from '../settings-navigation.js';
import { startWelcome } from '../auth-flow.js';
import { manage2FA } from '../twofactor.js';
// 设置页：配色/音质/主题/下载目录/服务器/关于（与「我的」分离，顶栏齿轮直达）
import { mdui } from '../md.js';
import { api, settings, auth } from '../api.js';
import { player, playLevel } from '../player.js';
import { supportsBinauralAudio, supportsWasmSimd } from '../binaural-audio.js';
import { supportsAv3aAudio } from '../av3a-audio.js';
import { supportsNativeDolby, supportsOpenJocDolby } from '../songurl.js';
import { getSpatialOutputState, probeSpatialOutput, spatialRenderSummary, watchSpatialOutput } from '../spatial-output.js';

const FX_LABELS = { off: '关闭', jyeffect: '高清臻音', dolby: '杜比全景声', vivid: '臻音全景声', sky: '沉浸环绕声·5.1', 'sky-ste': '沉浸环绕声·环绕' };
import { libraryCall, libraryPreferences, platformLabels, sourceLabels } from '../library-v2.js';
const fxLabel = () => FX_LABELS[settings.effect] || '关闭';
import { esc, toast, promptDialog, confirmDialog, COLOR_SCHEMES, getColorSchemeKey, setColorSchemeKey, QUALITY_TIERS, tierLabel, FONT_SCALES, getFontScaleKey, setFontScaleKey, userTagsText } from '../ui.js';
import { checkUpdate } from '../update.js';
import { currentVersion, engineChrome, engineOutdated, ENGINE_MIN_RECOMMENDED } from '../version.js';
import { UI_PRESETS, uiPresetKey, uiPresetName, setUiPreset } from '../uipreset.js';
import { bgImage, glassBlur, glassTint, glassRange, setBgImage, setGlass, resetGlass, applyCustomize } from '../customize.js';
import { coverShape, setCoverShape } from '../customize.js';
import { openPlayerBackground } from '../player-background.js';


/** 时间戳 → 「2026-10-05 23:10」（授权管理里展示授权/最近使用时间）。 */
function fmtTime(sec) {
  if (!sec) return '—';
  const d = new Date(sec * 1000);
  const p = n => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}`;
}

function desktopLyricsState() {
  try {
    return JSON.parse(window.NativeApi.desktopLyricsState()) || {};
  } catch {
    return {};
  }
}

export function applyTheme() {
  const root = document.documentElement;
  root.classList.remove('mdui-theme-light', 'mdui-theme-dark', 'mdui-theme-auto');
  if (settings.theme === 'light') root.classList.add('mdui-theme-light');
  else if (settings.theme === 'dark') root.classList.add('mdui-theme-dark');
  else {
    // 翱翔鸟Music：auto 默认保持浅色，不跟随系统半夜自动变黑（用户反馈「莫名变深色」）。
    // 需要深色时在设置里显式选「深色」即可。
    if (root.getAttribute('data-ui-preset') === 'soaringbird') {
      root.classList.add('mdui-theme-light');
      return;
    }
    if (root.getAttribute('data-ui-preset') === 'mplus') {
      root.classList.add('mdui-theme-dark');
      return;
    }
    // auto：Android 壳里跟随系统（桥查询），浏览器里用 media query
    const sysDark = typeof window.NativeApi !== 'undefined' && window.NativeApi.isDarkMode
      ? window.NativeApi.isDarkMode()
      : window.matchMedia('(prefers-color-scheme: dark)').matches;
    root.classList.add(sysDark ? 'mdui-theme-dark' : 'mdui-theme-light');
  }
}

export function themeName() {
  return { auto: '跟随系统', light: '浅色', dark: '深色' }[settings.theme] || settings.theme;
}

function homeStyleKey() {
  return localStorage.getItem('cm-home-style') || 'standard';
}

function homeStyleName() {
  return homeStyleKey() === 'cmx-simple' ? 'CurrentMusicX 简洁版' : '标准版';
}

export async function render(el) {
  el._unwatchSpatialOutput?.();
  el._unwatchSpatialOutput = null;
  const u = auth.user || {};
  const roleText = userTagsText(u);   // 头衔 / 超级管理员 / 管理员（纯文本版，用于「当前账号」这一行）
  const isApp = !!(window.NativeApi && window.NativeApi.versionCode);   // App 内不显示网页专属入口
  const hasDesktopLyrics = !!(isApp && window.NativeApi
    && typeof window.NativeApi.desktopLyricsState === 'function');
  const hasDesktopConfig = !!(hasDesktopLyrics && typeof window.NativeApi.getDesktopLyricsConfig === 'function');
  const desktopState = hasDesktopLyrics ? desktopLyricsState() : {};
  let desktopCfg = null;
  if (hasDesktopConfig) {
    try { desktopCfg = JSON.parse(window.NativeApi.getDesktopLyricsConfig()) || {}; } catch { desktopCfg = {}; }
  }
  const desktopSummary = cfg => {
    const mode = cfg?.effect === 'precise' ? '精致' : '舞台';
    const glowTxt = cfg?.glow === false ? '辉光关' : '辉光开';
    return `${mode} · ${glowTxt}`;
  };
  el.innerHTML = `
    <div class="cm-sec-head"><h2>外观</h2></div>
    <div class="cm-setting-list">
      <div class="cm-setting" id="scheme"><span class="material-icons-outlined">palette</span>配色方案<i>${esc((COLOR_SCHEMES.find(s => s.key === getColorSchemeKey()) || {}).label || '莫奈动态取色')}</i></div>
      <div class="cm-setting" id="theme"><span class="material-icons-outlined">dark_mode</span>外观主题<i>${themeName()}</i></div>
      <div class="cm-setting" id="uiPreset"><span class="material-icons-outlined">auto_awesome</span>界面风格<i>${esc(uiPresetName())}</i></div>
      <div class="cm-setting" id="homeStyle"><span class="material-icons-outlined">home</span>首页风格<i>${homeStyleName()}</i></div>
      <div class="cm-setting" id="coverShape"><span class="material-icons-outlined">album</span>播放页封面形状<i>${coverShape() === 'circle' ? '圆形' : '圆角方形（MD3）'}</i></div>
        <div class="cm-setting" id="bgImage"><span class="material-icons-outlined">wallpaper</span>背景图片<i>${bgImage() ? '已自定义' : '默认'}</i></div>
        <div class="cm-setting" id="glassFx"><span class="material-icons-outlined">blur_on</span>玻璃效果<i>${glassTint() == null ? '默认' : '已自定义'}</i></div>
        <button type="button" class="cm-setting" id="playerGlow"><span class="material-icons-outlined">flare</span>辉光律动<i>播放背景与律动设置</i></button>
        <div class="cm-setting" id="soundFx"><span class="material-icons-outlined">spatial_audio_off</span>音效<i>${fxLabel() || '关闭'}</i></div>
        <div class="cm-setting" id="fontScale"><span class="material-icons-outlined">format_size</span>字体大小<i>${esc((FONT_SCALES.find(x => x.key === getFontScaleKey()) || {}).label || '标准')}</i></div>
    </div>
    <div class="cm-sec-head"><h2>播放与下载</h2></div>
    <div class="cm-setting-list">
      <div class="cm-setting" id="quality"><span class="material-icons-outlined">high_quality</span>默认音质<i>${tierLabel(settings.quality)}</i></div>
      ${!isApp && supportsBinauralAudio() ? `<div class="cm-setting" id="spatialWeb"><span class="material-icons-outlined">surround_sound</span>Web 空间音频软解<i>OpenJOC / AV3A</i><mdui-switch id="spatialWebSw" ${settings.spatialWeb ? 'checked' : ''} style="margin-left:8px"></mdui-switch></div>
      <div class="cm-setting" id="spatialRender"><span class="material-icons-outlined">headphones</span>空间音频渲染<i>${esc(spatialRenderSummary(settings.spatialRender))}</i></div>` : ''}
      <div class="cm-setting" id="restoreQueue"><span class="material-icons-outlined" aria-hidden="true">restore</span>恢复播放队列<mdui-switch id="restoreQueueSw" aria-label="恢复播放队列" ${localStorage.getItem('cm.restoreQueue') === '0' ? '' : 'checked'}></mdui-switch></div>
      <div class="cm-setting" id="dlDir"><span class="material-icons-outlined">download</span>下载目录<i>Music/<wbr>${esc(localStorage.getItem('cm.downloadDir') || 'CurrentMusic')}</i></div>
      ${hasDesktopLyrics ? `<div class="cm-setting" id="desktopLyrics"><span class="material-icons-outlined">subtitles</span>桌面歌词<i id="desktopLyricsV">${desktopState.enabled ? '已开启' : desktopState.permission ? '已关闭' : '未授权'}</i><mdui-switch id="desktopLyricsSw" ${desktopState.enabled ? 'checked' : ''} style="margin-left:8px"></mdui-switch></div>` : ''}
      ${hasDesktopConfig ? `<button type="button" class="cm-setting" id="desktopLyricsStyle"><span class="material-icons-outlined">tune</span>桌面歌词外观与律动<i id="desktopLyricsStyleV">${desktopSummary(desktopCfg)}</i></button>` : ''}
    </div>
    ${auth.token ? `<div class="cm-sec-head"><h2>歌单与收藏来源</h2></div>
    <div class="cm-setting-list" id="librarySources">
      ${Object.entries(platformLabels).map(([key, name]) => `<div class="cm-setting" data-library-platform="${key}">
        <span class="material-icons-outlined">library_music</span>${name}<i>加载中…</i></div>`).join('')}
    </div>` : ''}
    <div class="cm-sec-head"><h2>隐私</h2></div>
    <div class="cm-setting-list">
      <div class="cm-setting" id="sqPublic">
        <span class="material-icons-outlined">public</span>在「发现」页公开我
        <i>${u.publicSquare === false ? '已关闭' : '公开中'}</i>
        <mdui-switch id="sqPublicSw" ${u.publicSquare === false ? '' : 'checked'} style="margin-left:8px"></mdui-switch>
      </div>
    </div>
    <div class="cm-sec-head"><h2>CurrentStation 通行证</h2></div>
    <div class="cm-setting-list">
      <div class="cm-setting" id="ppId"><span class="material-icons-outlined">badge</span>通行证 ID<i id="ppIdV">${u.passportUid ? esc(u.passportUid) : '—'}</i></div>
      ${auth.token ? `<div class="cm-setting" id="bindEmail"><span class="material-icons-outlined">mail</span>绑定邮箱<i id="bindEmailV">${u.hasEmail ? '已绑定' : '未绑定'}</i></div>` : ''}
      <div class="cm-setting" id="ppGrants"><span class="material-icons-outlined">key</span>授权管理<i id="ppGrantV">—</i></div>
      <div class="cm-setting" id="ppDev"><span class="material-icons-outlined">developer_mode</span>开发者平台<i>独立页面 · 登记应用</i></div>
      <div class="cm-setting" id="ppDocs"><span class="material-icons-outlined">menu_book</span>接入文档<i>OAuth 2.0 · PKCE</i></div>
    </div>
    <div class="cm-sec-head"><h2>服务器</h2></div>
    <div class="cm-setting-list">
      <div class="cm-setting" id="secure"><span class="material-icons-outlined">lock</span>安全连接<i>${settings.secureMode ? 'HTTPS 已启用' : '已关闭'}</i></div>
      <div class="cm-setting" id="network"><span class="material-icons-outlined">network_check</span>CDN 与音源<i>自动测速 · 可用性测试</i></div>
      ${auth.token ? `<div class="cm-setting" id="lxSource"><span class="material-icons-outlined">extension</span>落雪音乐音源<i>LX Music · 令牌管理</i></div>` : ''}
      <div class="cm-setting" id="server"><span class="material-icons-outlined">dns</span>服务器地址<i>${esc(settings.base).replace(/(:\/\/|\/|\.)/g, '$1<wbr>')}</i></div>
    </div>
    <div class="cm-sec-head"><h2>关于</h2></div>
    <div class="cm-setting-list">
      ${!isApp ? `<div class="cm-setting" id="dlApk"><span class="material-icons-outlined">android</span>下载安卓版 APP<i>APK · 支持后台播放</i></div>` : ''}
      ${auth.token ? `<div class="cm-setting" id="donateEntry"><span class="material-icons-outlined">volunteer_activism</span>捐赠支持<i>官方捐赠码 · 自愿参与</i></div>` : ''}
      <button type="button" class="cm-setting" id="feedbackEntry"><span class="material-icons-outlined">feedback</span>意见反馈<i>问题与建议</i></button>
      <div class="cm-setting" id="checkUpd"><span class="material-icons-outlined">system_update</span>检查更新<i>v${esc(currentVersion().name)}<span class="material-icons-outlined" style="font-size:calc(15px * var(--cm-fs, 1));vertical-align:-3px;margin-left:4px">chevron_right</span></i></div>
      <div class="cm-setting" id="passkeys"><span class="material-icons-outlined">fingerprint</span>通行密钥<i>绑定与管理 · 免密码登录</i></div>
      <div class="cm-setting" id="accountInfo"><span class="material-icons-outlined">person</span>当前账号<i id="acctRole">${esc(u.nickname || u.username || '未登录')}${roleText ? ' · ' + esc(roleText) : ''}</i></div>
      ${(auth.user && auth.user.isAdmin) ? `<div class="cm-setting" id="adminEntry"><span class="material-icons-outlined">admin_panel_settings</span>管理员面板<i>用户/设备/系统</i></div>` : ''}
      ${auth.token ? `<div class="cm-setting" id="securityQuestion"><span class="material-icons-outlined">quiz</span>登录密保问题<i>加载中…</i></div>` : ''}
      ${auth.token ? `<div class="cm-setting" id="twoFactor"><span class="material-icons-outlined">verified_user</span>两步验证<i>加载中…</i></div>` : ''}
      ${auth.token ? `<div class="cm-setting" id="devices"><span class="material-icons-outlined">devices</span>登录设备<i id="devCount">—</i></div>` : ''}
      <div class="cm-setting" id="engine"><span class="material-icons-outlined">public</span>系统 WebView<i>${engineChrome() ? 'Chromium ' + engineChrome() : (isApp ? '未知' : '浏览器')}${engineOutdated() ? ' · 建议更新' : ''}</i></div>
      ${auth.token ? `<button type="button" class="cm-setting" id="replayWelcome"><span class="material-icons-outlined">auto_awesome</span>重新观看引导<i>从头了解 CurrentMusic</i></button>` : ''}
      <div class="cm-setting" id="privacyPolicy"><span class="material-icons-outlined">shield</span>隐私政策<i>数据处理与用户权利</i></div>
      <div class="cm-setting" id="userTerms"><span class="material-icons-outlined">gavel</span>用户协议<i>服务与使用规则</i></div>
    </div>`;

  mountSettingsNavigation(el);
  el.querySelector('#passkeys').onclick = () => { location.hash = '#/passkeys'; };
  el.querySelector('#network').onclick = () => { location.hash = '#/network'; };
  const donateEntry = el.querySelector('#donateEntry');
  if (donateEntry) donateEntry.onclick = () => { location.hash = '#/donate'; };
  el.querySelector('#feedbackEntry').onclick = () => { location.hash = '#/feedback'; };

  const replayWelcome = el.querySelector('#replayWelcome');
  if (replayWelcome) replayWelcome.onclick = () => startWelcome({ replay: true });

  const securityQuestion = el.querySelector('#securityQuestion');
  if (securityQuestion) {
    securityQuestion.onclick = () => { location.hash = '#/security-question'; };
    api.securityQuestionStatus().then(r => { securityQuestion.querySelector('i').textContent = r.enabled ? '已开启' : r.twoFactorEnabled ? '已使用验证器 2FA' : '未开启'; }).catch(() => { securityQuestion.querySelector('i').textContent = '点击重试'; });
  }

  const twoFactor = el.querySelector('#twoFactor');
  if (twoFactor) {
    const update = enabled => { twoFactor.querySelector('i').textContent = enabled ? '已开启' : '未开启'; };
    api.twoFactorStatus().then(r => { update(r.enabled); if (r.securityQuestionEnabled) twoFactor.querySelector('i').textContent = '已使用密保问题'; }).catch(() => { twoFactor.querySelector('i').textContent = '点击重试'; });
    twoFactor.onclick = () => manage2FA();
  }
  // 公开到发现页广场：关闭后不出现在广场列表（主页仍可被链接访问）
  el.querySelector('#spatialWebSw')?.addEventListener('change', event => {
    const enabled = !!event.target.checked;
    settings.spatialWeb = enabled;
    toast(enabled ? '已开启 Web 空间音频软解' : '已关闭 Web 空间音频软解');
    if (player.meta && player.isPlaying && player.isPlaying()) player.changeQuality(playLevel().level);
  });
  const spatialRenderRow = el.querySelector('#spatialRender');
  if (spatialRenderRow) {
    const refreshRowSummary = state => {
      const val = spatialRenderRow.querySelector('i');
      if (val) val.textContent = spatialRenderSummary(settings.spatialRender, state);
    };
    probeSpatialOutput().then(state => {
      if (el.isConnected) refreshRowSummary(state);
    }).catch(() => {});
    el._unwatchSpatialOutput = watchSpatialOutput(state => {
      if (!el.isConnected) {
        el._unwatchSpatialOutput?.();
        el._unwatchSpatialOutput = null;
        return;
      }
      refreshRowSummary(state);
    });
    spatialRenderRow.onclick = () => {
      const items = [
        ['auto', '自动切换（推荐）', '自动识别外放/耳机，插拔设备实时切换'],
        ['binaural', '耳机模式（双耳 HRTF）', '保留 7.1.4 / 对象空间定位'],
        ['stereo', '外放模式（立体声缩混）', '外放友好，更省算力'],
      ];
      const canProbe = !!(typeof navigator !== 'undefined' && navigator.mediaDevices?.getUserMedia);
      const statusHtml = state => {
        const modeDesc = state.detected === 'stereo'
          ? '外放 / 扬声器'
          : state.detected === 'binaural'
            ? '耳机'
            : '暂未识别（默认按耳机）';
        const devName = state.label ? ` · ${esc(state.label)}` : '';
        const hint = !state.labelsAvailable && canProbe
          ? `<div style="margin-top:6px;opacity:.75">浏览器需短暂授权音频设备权限以读取耳机/外放名称，不会录音${state.permissionDenied ? '（上次已拒绝，可在浏览器地址栏恢复）' : ''}。</div>
             <div style="margin-top:8px"><mdui-button variant="tonal" id="grantSpatialOutputBtn">授权识别输出设备</mdui-button></div>`
          : '';
        return `<div style="margin-top:10px;padding:10px 12px;border-radius:12px;background:rgba(128,128,128,.12);font-size:12px;line-height:1.5">
          <div>当前识别：<b>${modeDesc}</b>${devName}</div>${hint}
        </div>`;
      };
      const cur = settings.spatialRender;
      const diag = mdui.dialog({
        headline: '空间音频渲染方式',
        body: `<div class="cm-qm">${items.map(([k, name, desc]) =>
          `<div class="cm-qm-item" data-v="${k}">${name}${k === cur ? '<span class="material-icons-outlined">check</span>' : `<div style="font-size:11px;opacity:.55;margin-left:auto;margin-right:6px">${desc}</div>`}</div>`).join('')}</div>
          <div id="spatialOutputStatus">${statusHtml(getSpatialOutputState())}</div>`,
        actions: [{ text: '关闭' }],
      });
      const bindGrant = () => {
        const btn = diag.querySelector('#grantSpatialOutputBtn');
        if (!btn) return;
        btn.onclick = async () => {
          btn.disabled = true;
          const next = await probeSpatialOutput({ requestPermission: true });
          const box = diag.querySelector('#spatialOutputStatus');
          if (box) box.innerHTML = statusHtml(next);
          bindGrant();
          if (el.isConnected) refreshRowSummary(next);
          if (player.meta && player.urlInfo?.av3a) player.syncSpatialRenderMode();
          toast(next.labelsAvailable
            ? `已识别输出设备：${next.detected === 'stereo' ? '外放' : '耳机'}${next.label ? ' · ' + next.label : ''}`
            : '未能获取输出设备名称，将默认按耳机双耳渲染');
        };
      };
      setTimeout(() => {
        bindGrant();
        diag.querySelectorAll('.cm-qm-item').forEach(it => {
          it.onclick = async () => {
            const nextPref = it.dataset.v;
            settings.spatialRender = nextPref;
            if (nextPref === 'auto' && !getSpatialOutputState().labelsAvailable) {
              await probeSpatialOutput({ requestPermission: true });
            }
            diag.open = false;
            render(el);
            toast(`空间音频渲染：${spatialRenderSummary(settings.spatialRender)}`);
            if (player.meta && player.urlInfo?.av3a && !player.syncSpatialRenderMode()) {
              player.changeQuality(playLevel().level);
            }
          };
        });
      }, 0);
    };
  }
  el.querySelector('#restoreQueueSw').onchange = event => {
    const enabled = event.target.checked;
    localStorage.setItem('cm.restoreQueue', enabled ? '1' : '0');
    if (enabled) player.persist();
    else player.clearCheckpoint();
  };
  const sqSw = el.querySelector('#sqPublicSw');
  if (sqSw) {
    // 本地缓存的用户对象可能没有该字段（老会话）：进页面时用服务端值纠正显示
    if (auth.token) api.me().then(me => {
      // 头衔/角色可能刚被管理员改过：用服务端最新资料纠正本地缓存 + 「当前账号」这一行
      if (me && me.username) { try { auth.saveLogin(auth.token, me); } catch { /* 隐私模式 */ } }
      const roleEl = el.querySelector('#acctRole');
      if (roleEl) {
        const rt = userTagsText(me);
        roleEl.textContent = (me.nickname || me.username || '未登录') + (rt ? ' · ' + rt : '');
      }
      const on = me.publicSquare !== false;
      sqSw.checked = on;
      const i = el.querySelector('#sqPublic i');
      if (i) i.textContent = on ? '公开中' : '已关闭';
    }).catch(() => {});
    sqSw.addEventListener('change', async () => {
      const on = !!sqSw.checked;
      try {
        const r = await api.setSquarePublic(on);
        auth.saveLogin(auth.token, r);            // 同步本地缓存的用户信息
        const i = el.querySelector('#sqPublic i');
        if (i) i.textContent = on ? '公开中' : '已关闭';
        toast(on ? '已公开到「发现」页' : '已从「发现」页隐藏');
      } catch (e) {
        sqSw.checked = !on;                     // 回滚
        toast('设置失败：' + e.message);
      }
    });
  }

  // 桌面歌词：原生悬浮窗开关。状态由 Android 桥回推（__cmDesktopLyricsState），
  // 这样从通知栏开关、或从悬浮窗权限页返回时，设置页也会同步。
  const dlSw = el.querySelector('#desktopLyricsSw');
  if (dlSw) {
    const label = el.querySelector('#desktopLyricsV');
    const applyState = st => {
      const s = st || {};
      dlSw.checked = !!s.enabled;
      if (label) label.textContent = s.enabled ? '已开启' : (s.permission ? '已关闭' : '未授权');
    };
    window.__cmDesktopLyricsState = applyState;
    applyState(desktopState);
    dlSw.addEventListener('change', () => {
      const on = !!dlSw.checked;
      if (label) label.textContent = on ? '正在开启…' : '已关闭';
      try {
        const b = window.NativeApi;
        if (!b || typeof b.setDesktopLyricsEnabled !== 'function') throw new Error('当前版本不支持');
        b.setDesktopLyricsEnabled(on);
      } catch (e) {
        dlSw.checked = !on;
        applyState(desktopLyricsState());
        toast('桌面歌词不可用：' + e.message);
      }
    });
  }

  // 桌面歌词外观与律动设置弹窗（灵动岛双窗口 + 岛内辉光律动）
  const dlStyleBtn = el.querySelector('#desktopLyricsStyle');
  if (dlStyleBtn && hasDesktopConfig) {
    const styleLabel = el.querySelector('#desktopLyricsStyleV');
    const PRESETS = ['#FFFFFFFF', '#FFE0E0E0', '#FF80DEFF', '#FF9DE6BA', '#FFFFD58A', '#FFFFAACC', '#FFC5B5FF', '#FF20232A'];
    const cssHex = argb => {
      if (typeof argb !== 'string') return '#ffffff';
      const s = argb.replace('#', '');
      return s.length === 8 ? '#' + s.slice(2) : '#' + s;
    };
    const readCfg = () => {
      try {
        const raw = JSON.parse(window.NativeApi.getDesktopLyricsConfig()) || {};
        return {
          effect: raw.effect === 'precise' ? 'precise' : 'stage',
          fontSize: Number(raw.fontSize) || 14,
          opacity: Number(raw.opacity ?? 0.85),
          showTranslation: raw.showTranslation !== false,
          glow: raw.glow !== false,
          glowStrength: Number(raw.glowStrength ?? 0.65),
          textGlowEnabled: raw.textGlowEnabled !== false,
          textGlowStrength: Number(raw.textGlowStrength ?? 1),
          textGlowSpread: Number(raw.textGlowSpread ?? 1),
          textColor: raw.textColor || '#FFFFFFFF',
          textGlowColor: raw.textGlowColor || '#FFE0E0E0',
          vertical: raw.vertical == null ? 0.05 : Number(raw.vertical),
          locked: !!raw.locked,
          hideInForeground: !!raw.hideInForeground,
          offset: Number(raw.offset || 0),
          maxAlpha: Number(raw.maxAlpha ?? 0.79),
        };
      } catch {
        return {
          effect: 'stage', fontSize: 14, opacity: 0.85, showTranslation: true,
          glow: true, glowStrength: 0.65, textGlowEnabled: true, textGlowStrength: 1,
          textGlowSpread: 1, textColor: '#FFFFFFFF', textGlowColor: '#FFE0E0E0',
          vertical: 0.05, locked: false, hideInForeground: false, offset: 0, maxAlpha: 0.79,
        };
      }
    };

    dlStyleBtn.addEventListener('click', () => {
      const cfg = readCfg();
      const save = () => {
        try {
          window.NativeApi.setDesktopLyricsConfig(JSON.stringify(cfg));
          if (styleLabel) styleLabel.textContent = desktopSummary(cfg);
        } catch (e) { toast('保存失败：' + e.message); }
      };
      try { window.NativeApi.setDesktopLyricsPreviewOpen?.(true); } catch { /* 忽略 */ }
      const swatchesHtml = (kind, active) => PRESETS.map(c =>
        `<button type="button" data-swatch="${kind}" data-color="${c}" aria-label="${c}" style="width:26px;height:26px;border-radius:50%;background:${cssHex(c)};border:${c.toUpperCase() === (active || '').toUpperCase() ? '2.5px solid #80DEFF' : '1px solid rgba(255,255,255,.28)'};padding:0;cursor:pointer"></button>`
      ).join('');

      const dialog = mdui.dialog({
        headline: '桌面歌词外观与律动',
        body: `<div id="dlCfgBody" style="display:flex;flex-direction:column;gap:12px;max-height:68vh;overflow-y:auto;padding-right:4px">
          <div style="background:linear-gradient(180deg,#303646,#161A25);border-radius:18px;padding:12px;display:flex;justify-content:center;align-items:center">
            <div id="dlPrevPill" style="position:relative;overflow:hidden;width:100%;max-width:320px;border-radius:999px;background:linear-gradient(180deg,#11141B,#080B10);border:1px solid rgba(255,255,255,.16);padding:6px 14px 6px 6px;display:flex;align-items:center;gap:8px;box-sizing:border-box">
              <div id="dlPrevGlow" style="position:absolute;inset:0;pointer-events:none;background:radial-gradient(circle at 38% 50%,rgba(128,222,255,.35),rgba(197,181,255,.18) 55%,transparent 82%)"></div>
              <div style="position:relative;width:30px;height:30px;border-radius:50%;flex:none;background:linear-gradient(135deg,#4F6BFF,#9C6BFF,#282C38);display:flex;align-items:center;justify-content:center">
                <div style="width:7px;height:7px;border-radius:50%;background:#0A0D12"></div>
              </div>
              <div style="position:relative;width:16px;height:22px;flex:none;display:flex;align-items:center;gap:2px">
                <div style="width:2px;height:20px;border-radius:99px;background:rgba(255,255,255,.22);overflow:hidden;display:flex;align-items:flex-end">
                  <div style="width:100%;height:65%;background:rgba(255,255,255,.95)"></div>
                </div>
                <span style="font-size:7px;font-family:monospace;color:rgba(255,255,255,.88);transform:rotate(-90deg);white-space:nowrap">1:42</span>
              </div>
              <div style="position:relative;min-width:0;flex:1;line-height:1.25">
                <div id="dlPrevMain" style="font-weight:700;white-space:nowrap;overflow:hidden;text-overflow:ellipsis">灵动岛桌面歌词 · 辉光</div>
                <div id="dlPrevSub" style="opacity:.75;white-space:nowrap;overflow:hidden;text-overflow:ellipsis">Dynamic Island Lyrics</div>
              </div>
            </div>
          </div>
          <div id="dlAlphaWarn" style="font-size:12px;color:#FFD58A;display:none"></div>
          <div style="display:flex;gap:8px;align-items:center">
            <span style="font-size:13px;font-weight:600;margin-right:auto">动画模式</span>
            <button type="button" data-eff="stage" class="cm-btn-chip">舞台</button>
            <button type="button" data-eff="precise" class="cm-btn-chip">精致</button>
          </div>
          <label style="font-size:13px">字号 <i id="dlFontV">${Math.round(cfg.fontSize)} sp</i><input id="dlFont" type="range" min="12" max="24" step="1" value="${cfg.fontSize}" style="width:100%"></label>
          <label style="font-size:13px">不透明度 <i id="dlOpaV">${Math.round(cfg.opacity * 100)}%</i><input id="dlOpa" type="range" min="35" max="100" step="1" value="${Math.round(cfg.opacity * 100)}" style="width:100%"></label>
          <div style="display:flex;justify-content:space-between;align-items:center;font-size:13px"><span>显示翻译</span><input id="dlTrans" type="checkbox" ${cfg.showTranslation ? 'checked' : ''}></div>
          <div style="font-size:13px">文字颜色<div style="display:flex;gap:8px;flex-wrap:wrap;margin-top:6px">${swatchesHtml('text', cfg.textColor)}</div></div>
          <hr style="opacity:.15;width:100%;margin:2px 0">
          <div style="display:flex;justify-content:space-between;align-items:center;font-size:13px"><span>岛内辉光律动（舞台模式）</span><input id="dlGlow" type="checkbox" ${cfg.glow ? 'checked' : ''}></div>
          <label style="font-size:13px">律动强度 <i id="dlGlowSV">${Math.round(cfg.glowStrength * 100)}%</i><input id="dlGlowS" type="range" min="10" max="100" step="1" value="${Math.round(cfg.glowStrength * 100)}" style="width:100%"></label>
          <div style="display:flex;justify-content:space-between;align-items:center;font-size:13px"><span>文字外发光</span><input id="dlTGlow" type="checkbox" ${cfg.textGlowEnabled ? 'checked' : ''}></div>
          <label style="font-size:13px">外发光强度 <i id="dlTGlowSV">${Math.round(cfg.textGlowStrength * 100)}%</i><input id="dlTGlowS" type="range" min="0" max="150" step="5" value="${Math.round(cfg.textGlowStrength * 100)}" style="width:100%"></label>
          <label style="font-size:13px">外发光扩散 <i id="dlTGlowRV">${Math.round(cfg.textGlowSpread * 100)}%</i><input id="dlTGlowR" type="range" min="50" max="150" step="5" value="${Math.round(cfg.textGlowSpread * 100)}" style="width:100%"></label>
          <div style="font-size:13px">发光颜色<div style="display:flex;gap:8px;flex-wrap:wrap;margin-top:6px">${swatchesHtml('glow', cfg.textGlowColor)}</div></div>
          <hr style="opacity:.15;width:100%;margin:2px 0">
          <label style="font-size:13px">垂直位置 <i id="dlVertV">${Math.round(cfg.vertical * 100)}%</i><input id="dlVert" type="range" min="0" max="100" step="1" value="${Math.round(cfg.vertical * 100)}" style="width:100%"></label>
          <div style="display:flex;justify-content:space-between;align-items:center;font-size:13px"><span>锁定并穿透触摸</span><input id="dlLock" type="checkbox" ${cfg.locked ? 'checked' : ''}></div>
          <div style="display:flex;justify-content:space-between;align-items:center;font-size:13px"><span>应用在前台时隐藏</span><input id="dlHideFg" type="checkbox" ${cfg.hideInForeground ? 'checked' : ''}></div>
          <label style="font-size:13px">歌词偏移 <i id="dlOffV">${Math.round(cfg.offset)} ms</i><input id="dlOff" type="range" min="-60000" max="60000" step="100" value="${Math.round(cfg.offset)}" style="width:100%"></label>
          <div style="display:flex;gap:8px">
            <button type="button" id="dlOffMinus" class="cm-btn-chip">延后 100ms</button>
            <button type="button" id="dlOffZero" class="cm-btn-chip">归零</button>
            <button type="button" id="dlOffPlus" class="cm-btn-chip">提前 100ms</button>
          </div>
          <div style="font-size:12px;opacity:.7">手势：轻点封面播放/暂停 · 轻点歌词切换 FPS · 左右滑切歌 · 上滑收起 · 长按拖动位置</div>
        </div>`,
        actions: [{ text: '完成' }],
      });

      const refreshPreview = () => {
        const pill = dialog.querySelector('#dlPrevPill');
        const gEl = dialog.querySelector('#dlPrevGlow');
        const main = dialog.querySelector('#dlPrevMain');
        const sub = dialog.querySelector('#dlPrevSub');
        const warn = dialog.querySelector('#dlAlphaWarn');
        const effAlpha = Math.min(cfg.opacity, cfg.maxAlpha || 0.79);
        if (pill) pill.style.opacity = String(effAlpha);
        if (warn) {
          if (cfg.opacity > (cfg.maxAlpha || 0.79) + 0.005) {
            warn.style.display = 'block';
            warn.textContent = `系统限制触摸穿透窗口最高不透明度为 ${Math.round((cfg.maxAlpha || 0.79) * 100)}%，已自动适配`;
          } else warn.style.display = 'none';
        }
        if (gEl) {
          const on = cfg.effect === 'stage' && cfg.glow;
          gEl.style.display = on ? 'block' : 'none';
          gEl.style.opacity = String(Math.max(0.15, cfg.glowStrength));
        }
        if (main) {
          main.style.fontSize = Math.min(18, Math.max(12, cfg.fontSize * 0.92)) + 'px';
          main.style.color = cssHex(cfg.textColor);
          const mult = cfg.effect === 'stage' ? 1 : 0.5;
          if (cfg.textGlowEnabled && cfg.textGlowStrength > 0.01) {
            const blur = Math.round(6 * (0.5 + (cfg.textGlowSpread - 0.5) * 0.2) * 1.4);
            main.style.textShadow = `0 0 ${blur}px ${cssHex(cfg.textGlowColor)}`;
            main.style.filter = mult < 1 ? 'brightness(0.98)' : 'none';
          } else {
            main.style.textShadow = 'none';
          }
        }
        if (sub) {
          sub.style.display = cfg.showTranslation ? 'block' : 'none';
          sub.style.fontSize = Math.max(10, Math.min(13, cfg.fontSize * 0.68)) + 'px';
          sub.style.color = cssHex(cfg.textColor);
        }
        dialog.querySelectorAll('[data-eff]').forEach(btn => {
          const active = btn.dataset.eff === cfg.effect;
          btn.style.background = active ? 'rgba(128,222,255,.22)' : 'rgba(255,255,255,.06)';
          btn.style.border = active ? '1px solid rgba(128,222,255,.6)' : '1px solid rgba(255,255,255,.15)';
          btn.style.color = active ? '#80DEFF' : 'inherit';
          btn.style.borderRadius = '999px';
          btn.style.padding = '4px 12px';
        });
      };
      refreshPreview();

      dialog.querySelectorAll('[data-eff]').forEach(btn => btn.onclick = () => { cfg.effect = btn.dataset.eff; save(); refreshPreview(); });
      dialog.querySelector('#dlFont')?.addEventListener('input', e => { cfg.fontSize = Number(e.target.value); dialog.querySelector('#dlFontV').textContent = `${cfg.fontSize} sp`; save(); refreshPreview(); });
      dialog.querySelector('#dlOpa')?.addEventListener('input', e => { cfg.opacity = Number(e.target.value) / 100; dialog.querySelector('#dlOpaV').textContent = `${e.target.value}%`; save(); refreshPreview(); });
      dialog.querySelector('#dlTrans')?.addEventListener('change', e => { cfg.showTranslation = !!e.target.checked; save(); refreshPreview(); });
      dialog.querySelector('#dlGlow')?.addEventListener('change', e => { cfg.glow = !!e.target.checked; save(); refreshPreview(); });
      dialog.querySelector('#dlGlowS')?.addEventListener('input', e => { cfg.glowStrength = Number(e.target.value) / 100; dialog.querySelector('#dlGlowSV').textContent = `${e.target.value}%`; save(); refreshPreview(); });
      dialog.querySelector('#dlTGlow')?.addEventListener('change', e => { cfg.textGlowEnabled = !!e.target.checked; save(); refreshPreview(); });
      dialog.querySelector('#dlTGlowS')?.addEventListener('input', e => { cfg.textGlowStrength = Number(e.target.value) / 100; dialog.querySelector('#dlTGlowSV').textContent = `${e.target.value}%`; save(); refreshPreview(); });
      dialog.querySelector('#dlTGlowR')?.addEventListener('input', e => { cfg.textGlowSpread = Number(e.target.value) / 100; dialog.querySelector('#dlTGlowRV').textContent = `${e.target.value}%`; save(); refreshPreview(); });
      dialog.querySelector('#dlVert')?.addEventListener('input', e => { cfg.vertical = Number(e.target.value) / 100; dialog.querySelector('#dlVertV').textContent = `${e.target.value}%`; save(); });
      dialog.querySelector('#dlLock')?.addEventListener('change', e => { cfg.locked = !!e.target.checked; save(); try { window.NativeApi.setDesktopLyricsLocked?.(cfg.locked); } catch { /* 忽略 */ } });
      dialog.querySelector('#dlHideFg')?.addEventListener('change', e => { cfg.hideInForeground = !!e.target.checked; save(); });
      const setOff = val => {
        cfg.offset = Math.max(-60000, Math.min(60000, Math.round(val)));
        const sl = dialog.querySelector('#dlOff');
        if (sl) sl.value = String(cfg.offset);
        const lb = dialog.querySelector('#dlOffV');
        if (lb) lb.textContent = `${cfg.offset} ms`;
        save();
      };
      dialog.querySelector('#dlOff')?.addEventListener('input', e => setOff(Number(e.target.value)));
      dialog.querySelector('#dlOffMinus')?.addEventListener('click', () => setOff(cfg.offset - 100));
      dialog.querySelector('#dlOffZero')?.addEventListener('click', () => setOff(0));
      dialog.querySelector('#dlOffPlus')?.addEventListener('click', () => setOff(cfg.offset + 100));
      dialog.querySelectorAll('[data-swatch]').forEach(btn => btn.onclick = () => {
        const kind = btn.dataset.swatch;
        const c = btn.dataset.color;
        if (kind === 'text') cfg.textColor = c; else cfg.textGlowColor = c;
        dialog.querySelectorAll(`[data-swatch="${kind}"]`).forEach(other => {
          other.style.border = other.dataset.color === c ? '2.5px solid #80DEFF' : '1px solid rgba(255,255,255,.28)';
        });
        save();
        refreshPreview();
      });

      dialog.addEventListener('closed', () => {
        try { window.NativeApi.setDesktopLyricsPreviewOpen?.(false); } catch { /* 忽略 */ }
      }, { once: true });
    });
  }

  el.querySelector('#dlApk')?.addEventListener('click', () => {
    location.href = settings.base + '/download/latest';   // 后端 302 到最新版安装包
  });

  const sources = el.querySelector('#librarySources');
  if (sources) libraryPreferences().then(({ providers }) => {
    if (!sources.isConnected) return;
    for (const row of sources.querySelectorAll('[data-library-platform]')) {
      const platform = row.dataset.libraryPlatform;
      let mode = providers[platform].mode;
      const label = row.querySelector('i');
      label.textContent = sourceLabels[mode];
      row.onclick = () => {
        const dialog = mdui.dialog({ headline: platformLabels[platform] + '歌单与收藏来源', body: `<div class="cm-qm">
          ${Object.entries(sourceLabels).map(([value, text]) => `<button type="button" class="cm-qm-item" data-mode="${value}">${text}${mode === value ? ' ✓' : ''}</button>`).join('')}
          <p>歌单页已同时展示平台 App 歌单与流声聚合歌单。此处的来源设置用于控制默认红心与「我喜欢」写入目标。</p></div>`, actions: [{ text: '关闭' }] });
        dialog.querySelectorAll('[data-mode]').forEach(button => button.onclick = async () => {
          try {
            const choice = button.dataset.mode;
            await libraryCall('PUT', 'preferences', { body: { providers: { [platform]: choice } } });
            mode = choice;
            label.textContent = sourceLabels[mode];
            dialog.open = false;
            window.dispatchEvent(new Event('cm-library-source'));
            toast('歌单与收藏来源已更新');
          } catch (error) { toast(error.message); }
        });
      };
    }
  }).catch(() => sources.querySelectorAll('i').forEach(label => { label.textContent = '暂不可用'; }));

  el.querySelector('#scheme').onclick = () => {
    const cur = getColorSchemeKey();
    const diag = mdui.dialog({
      headline: '配色方案',
      body: `<div class="cm-more">
        <div class="cm-more-chips">${COLOR_SCHEMES.map(s =>
          `<mdui-chip ${s.key === cur ? 'selected' : ''} data-k="${s.key}"><i class="cm-swatch ${s.key === 'dynamic' ? 'dyn' : ''}" style="background:${s.color || 'linear-gradient(135deg,#6750a4,#e65100)'}"></i>${s.label}</mdui-chip>`).join('')}</div>
        <div class="cm-more-s" style="margin-top:10px">莫奈动态取色：遵循 Material You（HCT / TonalSpot），从正在播放的封面提取种子色并生成全套主题色阶</div>
      </div>`,
      actions: [{ text: '关闭' }],
    });
    setTimeout(() => {
      diag.querySelectorAll('mdui-chip').forEach(ch => {
        ch.onclick = () => {
          setColorSchemeKey(ch.dataset.k);
          toast(`配色：${ch.textContent.trim()}`);
          diag.open = false;
          render(el);
        };
      });
    }, 0);
  };
  el.querySelector('#uiPreset').onclick = () => {
    const cur = uiPresetKey();
    // 「液体玻璃」暂不对外提供：实现完整保留（uipreset.js / app.css / glass.js），
    // 想恢复入口删掉 HIDING_PRESETS 里的 'glass' 即可。
    // 当前正处于该皮肤时仍要显示，否则用户会被锁在里面无法切走。
    const HIDING_PRESETS = ['glass'];
    const picks = UI_PRESETS.filter(p => !HIDING_PRESETS.includes(p.key) || p.key === cur);
    const diag = mdui.dialog({
      headline: '界面风格',
      body: `<div class="cm-more">
        <div class="cm-more-chips">${picks.map(p =>
          `<mdui-chip ${p.key === cur ? 'selected' : ''} data-k="${p.key}"><i class="cm-swatch ${p.swatch}"></i>${p.name}</mdui-chip>`).join('')}</div>
        <div class="cm-more-s" style="margin-top:10px">${esc((UI_PRESETS.find(p => p.key === cur) || {}).desc || '')}</div>
        <div class="cm-more-s" style="margin-top:6px">「Aimo 设计」采用中性纸墨底色、沉稳黑白主操作、衬线大字标题与严谨档案微排版。「简约玻璃」把玻璃只用在顶栏/底栏/弹窗等浮层，内容卡片走磨砂白 + 发丝线、不用投影。Material 3 为无玻璃的原版样式。CurrentMusicX 风格采用浅灰底、白色大圆角卡片、蓝色强调和悬浮胶囊导航（默认风格不受影响）。</div>
      </div>`,
      actions: [{ text: '关闭' }],
    });
    setTimeout(() => {
      diag.querySelectorAll('mdui-chip').forEach(ch => {
        ch.onclick = () => {
          setUiPreset(ch.dataset.k);
          applyTheme();
          toast(`界面风格：${ch.textContent.trim()}`);
          diag.open = false;
          render(el);
        };
      });
    }, 0);
  };
  // ---- 首页风格：标准版 / CurrentMusicX 简洁版 ----
  el.querySelector('#homeStyle').onclick = () => {
    const cur = homeStyleKey();
    const diag = mdui.dialog({
      headline: '首页风格',
      body: `<div class="cm-more">
        <div class="cm-more-chips">
          <mdui-chip ${cur === 'standard' ? 'selected' : ''} data-k="standard">标准版</mdui-chip>
          <mdui-chip ${cur === 'cmx-simple' ? 'selected' : ''} data-k="cmx-simple">CurrentMusicX 简洁版</mdui-chip>
        </div>
        <div class="cm-more-s" style="margin-top:10px">${cur === 'cmx-simple'
          ? '显示搜索、平台切换和 3 首每日推荐。'
          : '显示完整的每日推荐、听歌快捷入口、猜你喜欢和最近播放。'}</div>
      </div>`,
      actions: [{ text: '关闭' }],
    });
    setTimeout(() => {
      diag.querySelectorAll('mdui-chip').forEach(ch => {
        ch.onclick = () => {
          const k = ch.dataset.k;
          if (k === 'standard') {
            localStorage.removeItem('cm-home-style');
          } else {
            localStorage.setItem('cm-home-style', k);
          }
          toast(`首页风格：${ch.textContent.trim()}`);
          diag.open = false;
          render(el);
        };
      });
    }, 0);
  };
  // ---- 背景图片：URL 或本地上传（存 localStorage，dataURL 过大时拒绝）----
  el.querySelector('#bgImage').onclick = () => {
    const cur = bgImage();
    const diag = mdui.dialog({
      headline: '背景图片',
      body: `<div class="cm-more">
        <mdui-text-field id="bgUrl" label="图片地址（https:// 或 http://）" variant="outlined" value="${esc(cur.startsWith('data:') ? '' : cur)}" style="width:100%"></mdui-text-field>
        <div class="cm-more-row">
          <div>
            <div class="cm-more-t">本地上传</div>
            <div class="cm-more-s">转成数据内联保存，仅适合小图（&lt; 1.5MB）</div>
          </div>
          <mdui-button variant="tonal" id="bgPick">选择图片</mdui-button>
        </div>
        <div class="cm-more-s" style="margin-top:8px">设置后图片铺满屏幕并固定，内容与玻璃浮层浮在其上；「简约玻璃」下配合玻璃效果可直观看到磨砂变化。留空并点确定即恢复默认背景。</div>
      </div>`,
      actions: [
        { text: '清除', onClick: () => { setBgImage(''); toast('已恢复默认背景'); render(el); } },
        { text: '取消' },
        {
          text: '确定',
          onClick: () => {
            const v = (diag.querySelector('#bgUrl')?.value || '').trim();
            setBgImage(v);
            toast(v ? '背景图片已应用' : '已恢复默认背景');
            diag.open = false;
            render(el);
          },
        },
      ],
    });
    setTimeout(() => {
      const pick = diag.querySelector('#bgPick');
      if (!pick) return;
      pick.onclick = () => {
        const fi = document.createElement('input');
        fi.type = 'file'; fi.accept = 'image/*';
        fi.onchange = () => {
          const f = fi.files && fi.files[0];
          if (!f) return;
          if (f.size > 1.5 * 1024 * 1024) { toast('图片过大（' + Math.round(f.size / 1024) + 'KB），请压缩到 1.5MB 以内或改用图片链接'); return; }
          const r = new FileReader();
          r.onload = () => {
            const data = String(r.result);
            try { localStorage.setItem('cm.bgImage', data); } catch (e) {
              toast('保存失败：本地存储空间不足，建议改用图片链接'); return;
            }
            setBgImage(data);
            toast('背景图片已应用');
            diag.open = false;
            render(el);
          };
          r.readAsDataURL(f);
        };
        fi.click();
      };
    }, 0);
  };

  // ---- CurrentStation 通行证：我的 ID / 授权管理 / 文档 / （管理员）应用登记 ----
  // 与开发者平台共用统一文档站的通行证接入专题。
  const openPassportDocs = () => {
    const url = settings.base.replace(/\/cm\/?$/, '') + '/api-docs/reference/guide-passport-api/';
    const w = window.open(url, '_blank');
    if (!w) location.href = url;
  };
  el.querySelector('#ppDocs')?.addEventListener('click', openPassportDocs);

  // ---- 落雪音乐（LX Music）音源：专用令牌的获取 / 轮换 / 撤销 ----
  // 明文令牌只在「生成 / 轮换」响应里出现一次；本机缓存到 localStorage 以便随时复制。
  // 换设备或清缓存后拿不到明文，找回方式就是轮换一次（旧客户端随之失效）。
  const LX_LINK_KEY = 'cm.lxSourceUrl';
  const lxRemember = url => { try { localStorage.setItem(LX_LINK_KEY, url); } catch { /* 私隐模式等：忽略 */ } };
  const lxForget = () => { try { localStorage.removeItem(LX_LINK_KEY); } catch { /* 忽略 */ } };

  function openLxSource() {
    const diag = mdui.dialog({
      headline: '落雪音乐音源',
      body: `<div id="lxBody"><div class="cm-more-s" style="text-align:center;padding:12px 0">正在加载音源状态…</div></div>`,
      actions: [{ text: '关闭' }],
    });
    // mdui dialog 的 body 渲染进 light DOM slot：固定容器 + 自绘按钮行，
    // 全部用 querySelector 操作，不依赖组件内部结构。
    const bodyEl = () => diag.querySelector('#lxBody');
    const setBody = html => { const n = bodyEl(); if (n) n.innerHTML = html; };
    const desc = `把 CurrentMusic 流声引擎接入落雪音乐（LX Music）：其「设置 → 自定义源 → 从 URL 导入」粘贴直链后，「网易音乐」源的播放与歌词走你的账号（自动音质、灰色曲目匹配、翻译/罗马音歌词）。`;
    const warn = `直链是仅限取链的<b>专用令牌</b>（不能登录、不能读资料），仍请勿分享；泄露或换设备时<b>轮换</b>即可让旧直链立即失效。`;

    const renderActive = (info, rememberedUrl) => {
      const url = rememberedUrl || '';
      const stat = `创建于 ${fmtTime(info.createdAt)}${info.lastSeen ? ` · 最近使用 ${fmtTime(info.lastSeen)}` : ' · 尚未使用'}`;
      setBody(`
        <div class="cm-more">
          <div class="cm-more-s">${desc}</div>
          ${url ? `<mdui-text-field id="lxLink" label="音源直链（含专用令牌）" variant="outlined" readonly value="${esc(url)}" style="width:100%;margin-top:10px"></mdui-text-field>` : ''}
          <div class="cm-more-s" style="margin-top:8px">${esc(stat)}${url ? '' : '<br>本机没有保存直链明文（令牌只在生成/轮换时显示一次）。点「轮换」取得新直链，旧客户端需更新。'}</div>
          <div class="cm-more-s" style="margin-top:6px;opacity:.85">${warn}</div>
          <div style="display:flex;gap:8px;flex-wrap:wrap;justify-content:flex-end;margin-top:14px">
            <mdui-button variant="tonal" id="lxCopy">复制直链</mdui-button>
            <mdui-button variant="tonal" id="lxRotate">轮换令牌</mdui-button>
            <mdui-button variant="tonal" id="lxRevoke" style="--mdui-color-primary:var(--mdui-color-error,#b3261e)">撤销</mdui-button>
          </div>
        </div>`);
      const show = (id, on) => { const n = diag.querySelector(id); if (n) n.style.display = on ? '' : 'none'; };
      show('#lxCopy', !!url);
      diag.querySelector('#lxCopy')?.addEventListener('click', () => {
        navigator.clipboard.writeText(url)
          .then(() => toast('已复制，请在 LX Music「自定义源 → 从 URL 导入」粘贴'))
          .catch(() => { diag.querySelector('#lxLink')?.focus(); toast('复制失败，请长按手动复制'); });
      });
      diag.querySelector('#lxRotate')?.addEventListener('click', () => confirmDialog({
        title: '轮换音源令牌？',
        body: `<div class="cm-more-s">旧直链立即失效，所有已导入的落雪客户端都要改用新直链。继续？</div>`,
        onOk: async () => {
          const d = await api.lxTokenRotate();
          lxRemember(d.sourceUrl);
          renderActive(d, d.sourceUrl);
          toast('已轮换，请在落雪客户端更新直链');
        },
      }));
      diag.querySelector('#lxRevoke')?.addEventListener('click', () => confirmDialog({
        title: '撤销音源令牌？',
        body: `<div class="cm-more-s">全部落雪客户端的直链立即失效，音源功能停用。之后可随时重新生成。</div>`,
        onOk: async () => {
          await api.lxTokenRevoke();
          lxForget();
          renderDisabled();
          toast('已撤销');
        },
      }));
    };

    const renderDisabled = () => {
      setBody(`
        <div class="cm-more">
          <div class="cm-more-s">${desc}</div>
          <div class="cm-more-s" style="margin-top:8px">${warn}</div>
          <div style="display:flex;gap:8px;flex-wrap:wrap;justify-content:flex-end;margin-top:14px">
            <mdui-button variant="tonal" id="lxGen">生成直链</mdui-button>
          </div>
        </div>`);
      diag.querySelector('#lxGen')?.addEventListener('click', async () => {
        try {
          const d = await api.lxTokenCreate();
          if (!d.created) { renderActive(d, ''); return; }   // 已有令牌：只回状态
          lxRemember(d.sourceUrl);
          renderActive(d, d.sourceUrl);
          toast('已生成，请在 LX Music「自定义源 → 从 URL 导入」粘贴');
        } catch (e) { toast(e.message); }
      });
    };

    api.lxTokenStatus()
      .then(info => { info.enabled ? renderActive(info, localStorage.getItem(LX_LINK_KEY) || '') : renderDisabled(); })
      .catch(e => setBody(`<div class="cm-more-s" style="padding:8px 0">加载失败：${esc(e.message)}</div>`));
  }
  el.querySelector('#lxSource')?.addEventListener('click', openLxSource);

  // ---- 玻璃效果：模糊 + 浓度，拖动即时生效（关闭时才重建折射透镜）----
  el.querySelector('#glassFx').onclick = () => {
    let blur = glassBlur(), tint = glassTint();
    // 浓度默认值 = app.css 里 --frs-alpha 的皮肤值（上游 hyalite 的 .13），
    // 仅用于滑杆初值：用户没自定义时显示为「默认」，拖动才写入。
    const tintDef = 0.13;
    const diag = mdui.dialog({
      headline: '玻璃效果',
      body: `<div class="cm-more">
        <div class="cm-more-row">
          <div class="cm-more-t">模糊强度</div>
          <span id="fxBlurV" style="font-size:calc(12px * var(--cm-fs, 1));opacity:.7">${blur}</span>
        </div>
        <input type="range" id="fxBlur" min="${glassRange.BLUR_MIN}" max="${glassRange.BLUR_MAX}" step="0.5" value="${blur}" style="width:100%">
        <div class="cm-more-row" style="margin-top:10px">
          <div class="cm-more-t">玻璃浓度</div>
          <span id="fxTintV" style="font-size:calc(12px * var(--cm-fs, 1));opacity:.7">${tint == null ? '默认' : Math.round(tint * 100) + '%'}</span>
        </div>
        <input type="range" id="fxTint" min="${Math.round(glassRange.TINT_MIN * 100)}" max="${Math.round(glassRange.TINT_MAX * 100)}" step="1" value="${Math.round((tint == null ? tintDef : tint) * 100)}" style="width:100%">
        <div class="cm-more-s" style="margin-top:10px">作用于「简约玻璃」的全部玻璃浮层：顶栏、底栏胶囊、迷你播放条、对话框与菜单、评论输入条、播放页工具条。默认值取自上游 hyalite（透镜霜化 1px、玻璃着色 13%）：低浓度 + 低模糊 = 清澈、靠边缘折射成形。浓度调低更通透、调高更实；模糊只影响折射的柔和度。</div>
      </div>`,
      actions: [
        { text: '恢复默认', onClick: () => { resetGlass(); toast('玻璃效果已恢复默认'); diag.open = false; render(el); } },
        { text: '关闭', onClick: () => { applyCustomize({ rebuild: true }); } },
      ],
    });
  // 开发者平台是**独立页面**（不属于 CurrentMusic 客户端）：这里只做外链
  const openDeveloper = () => {
    const url = settings.base.replace(/\/cm\/?$/, '') + '/developer';
    const w = window.open(url, '_blank');
    if (!w) location.href = url;
  };
  el.querySelector('#ppDev')?.addEventListener('click', openDeveloper);

  // 绑定/换绑邮箱（v1.28.32）：验证码证明所有权；绑定后即可用「验证码登录」
  el.querySelector('#bindEmail')?.addEventListener('click', () => {
    const diag = mdui.dialog({
      headline: '绑定 / 换绑邮箱',
      body: `<div class="cm-form">
        <mdui-text-field id="beMail" label="新邮箱地址" variant="outlined" type="email" style="width:100%"></mdui-text-field>
        <div class="cm-email-row">
          <mdui-text-field id="beCode" label="验证码" variant="outlined" style="flex:1"></mdui-text-field>
          <mdui-button variant="tonal" id="beSend">获取验证码</mdui-button>
        </div>
        <div style="font-size:calc(12px * var(--cm-fs, 1));opacity:.6">绑定后即可用「邮箱验证码登录」；验证码 5 分钟内有效。</div>
      </div>`,
      actions: [
        { text: '取消' },
        {
          text: '绑定',
          onClick: async () => {
            const email = diag.querySelector('#beMail').value.trim();
            const code = diag.querySelector('#beCode').value.trim();
            if (!/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(email)) { toast('请填写正确的邮箱地址'); return false; }
            if (!code) { toast('请填写验证码'); return false; }
            try {
              const me = await api.bindEmail(email, code);
              toast('邮箱绑定成功，现在可以用验证码登录了');
              try { auth.saveLogin(auth.token, me); } catch { /* 隐私模式 */ }
              const v = el.querySelector('#bindEmailV'); if (v) v.textContent = '已绑定';
              diag.open = false;
            } catch (e) { toast(e.message); return false; }
            return false;
          },
        },
      ],
    });
    const sendBtn = diag.querySelector('#beSend');
    sendBtn.onclick = async () => {
      const email = diag.querySelector('#beMail').value.trim();
      if (!/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(email)) return toast('请先填写正确的邮箱地址');
      try {
        sendBtn.loading = true;
        await api.bindEmailCode(email);
        toast('验证码已发送，请查收邮箱（注意垃圾箱）');
        let left = 60; sendBtn.disabled = true;
        const t = setInterval(() => {
          sendBtn.textContent = `${left}s 后重发`;
          if (left-- <= 0) { clearInterval(t); sendBtn.disabled = false; sendBtn.textContent = '获取验证码'; }
        }, 1000);
      } catch (e) { toast(e.message); }
      finally { sendBtn.loading = false; }
    };
    setTimeout(() => diag.querySelector('#beMail')?.focus?.(), 200);
  });

  el.querySelector('#ppId')?.addEventListener('click', async () => {
    let sub = (auth.user || {}).passportUid || '';
    if (!sub) {
      try { sub = (await api.me()).passportUid || ''; } catch { /* 离线 */ }
    }
    if (!sub) { toast('暂时拿不到通行证 ID（需要联网）'); return; }
    const d = mdui.dialog({
      headline: '我的通行证 ID',
      body: `<div class="cm-more">
        <div class="cm-more-s">这是你的统一身份标识（sub）：所有接入 CurrentStation 通行证的应用看到的都是它，与邮箱/手机号无关，可以公开。</div>
        <div style="font:13px/1.7 ui-monospace,monospace;word-break:break-all;padding:10px 12px;border-radius:10px;background:rgba(120,128,145,.12);margin-top:8px">${esc(sub)}</div>
      </div>`,
      actions: [
        { text: '复制', onClick: () => { navigator.clipboard.writeText(sub).then(() => toast('已复制通行证 ID')).catch(() => toast('复制失败，请手动选择')); return false; } },
        { text: '关闭' },
      ],
    });
    void d;
  });

  el.querySelector('#ppGrants')?.addEventListener('click', async () => {
    const diag = mdui.dialog({
      headline: '通行证授权管理',
      body: `<div class="cm-more"><div id="ppGList" class="cm-more-s">正在读取…</div></div>`,
      actions: [{ text: '接入文档', onClick: () => { openPassportDocs(); return false; } }, { text: '关闭' }],
    });
    const box = diag.querySelector('#ppGList');
    const load = async () => {
      try {
        const r = await api.passportGrants();
        const list = r.grants || [];
        if (box === null) return;
        const badge = el.querySelector('#ppGrantV');
        if (badge) badge.textContent = list.length ? `${list.length} 个应用` : '暂无';
        if (!list.length) {
          box.innerHTML = '还没有应用使用你的通行证登录。用通行证登录过的应用会显示在这里，可随时解除授权。';
          return;
        }
        box.innerHTML = list.map(g => `
          <div style="display:flex;align-items:flex-start;gap:10px;padding:10px 0;border-top:1px solid rgba(120,128,145,.16)">
            <div style="flex:1;min-width:0">
              <div style="font-weight:600">${esc(g.app || g.clientId)}${g.firstParty ? ' <span class="cm-tag">官方</span>' : ''}</div>
              <div style="opacity:.72;font-size:calc(12px * var(--cm-fs, 1));margin-top:2px">
                ${esc((g.scopes || []).map(s => s.label || s.scope).join(' · ') || g.scope)}
              </div>
              <div style="opacity:.55;font-size:calc(11.5px * var(--cm-fs, 1));margin-top:2px">
                授权于 ${fmtTime(g.createdAt)}${g.lastUsed ? ' · 最近使用 ' + fmtTime(g.lastUsed) : ''}
              </div>
            </div>
            <mdui-button variant="text" data-gid="${esc(g.id)}" style="flex:none">解除</mdui-button>
          </div>`).join('');
        box.querySelectorAll('mdui-button[data-gid]').forEach(b => {
          b.onclick = async () => {
            try {
              await api.passportRevokeGrant(b.dataset.gid);
              toast('已解除该应用的授权，它的令牌立即失效');
              load();
            } catch (e) { toast(e.message || '解除失败'); }
          };
        });
      } catch (e) {
        if (box) box.textContent = '读取失败：' + (e.message || '未知错误');
      }
    };
    load();
  });

    setTimeout(() => {
      const b = diag.querySelector('#fxBlur'), t = diag.querySelector('#fxTint');
      const bv = diag.querySelector('#fxBlurV'), tv = diag.querySelector('#fxTintV');
      if (!b || !t) return;
      b.oninput = () => {
        blur = parseFloat(b.value);
        bv.textContent = String(blur);
        setGlass({ blur });          // 即时生效（不重建透镜，拖动才流畅）
      };
      t.oninput = () => {
        tint = parseInt(t.value, 10) / 100;
        tv.textContent = Math.round(tint * 100) + '%';
        setGlass({ tint });
      };
    }, 0);
  };

  el.querySelector('#soundFx').onclick = () => {
    const items = [
      ['off', '关闭', '按普通音质播放'],
      ['jyeffect', '高清臻音', '96kHz/24bit 上采样增强'],
      ['dolby', '杜比全景声', '支持原生或 Web OpenJOC 双耳软解，不可用时自动降档'],
      ['vivid', '臻音全景声', '支持 Web AV3A 软解（7.1.4/对象），不可用时自动回退'],
      ['sky', '沉浸环绕声·5.1', '5.1 声道（c51）'],
      ['sky-ste', '沉浸环绕声·环绕', '环绕立体声类型（ste）'],
    ];
    const cur = settings.effect;
    const diag = mdui.dialog({
      headline: '音效',
      body: `<div class="cm-qm">${items.map(([k, name, desc]) =>
        `<div class="cm-qm-item" data-v="${k}">${name}${k === cur ? '<span class="material-icons-outlined">check</span>' : `<div style="font-size:11px;opacity:.55;margin-left:auto;margin-right:6px">${desc}</div>`}</div>`).join('')}
        <div class="cm-more-s" style="margin-top:8px">音效来自网易云（/song/url/v1 音效档位）；开启后播放优先使用所选音效，音质档位设置对其无效。部分音效需设备支持。</div></div>`,
      actions: [{ text: '关闭' }],
    });
    setTimeout(() => {
      diag.querySelectorAll('.cm-qm-item').forEach(it => {
        it.onclick = () => {
          settings.effect = it.dataset.v;
          diag.open = false;
          toast(`音效：${it.textContent.replace('check', '').trim()}`);
          render(el);
          // 正在播就切到该音效（保留播放位置）
          if (player.meta && player.isPlaying && player.isPlaying()) player.changeQuality(playLevel().level);
          else if (player.meta) player.changeQuality(playLevel().level);
        };
      });
    }, 0);
  };

  el.querySelector('#playerGlow').onclick = () => openPlayerBackground(() => player.meta?.pic || '');
  el.querySelector('#coverShape').onclick = () => {
    const current = coverShape();
    const diag = mdui.dialog({
      headline: '播放页封面形状',
      body: `<div class="cm-qm">${[['rounded', '圆角方形（MD3，默认）'], ['circle', '圆形']].map(([key, label]) =>
        `<div class="cm-qm-item" data-shape="${key}">${label}${key === current ? '<span class="material-icons-outlined">check</span>' : ''}</div>`).join('')}
        <div class="cm-more-s" style="margin-top:8px">适用于所有界面风格，切换后立即生效。</div></div>`,
      actions: [{ text: '关闭' }],
    });
    setTimeout(() => {
      diag.querySelectorAll('[data-shape]').forEach(row => {
        row.onclick = () => {
          setCoverShape(row.dataset.shape);
          diag.open = false;
          render(el);
        };
      });
    }, 0);
  };

  // 字体大小：档位 + **实时预览**。点一下立即全站生效（对话后面的界面同时变化），
  // 预览区再给一份直观对照（列表行 / 歌词 / 正文三种典型文字）。
  el.querySelector('#fontScale').onclick = () => {
    const preview = k => {
      const f = FONT_SCALES.find(x => x.key === k) || FONT_SCALES[1];
      return `
      <div class="cm-fsprev" style="--cm-fs:${f.f}">
        <div class="cm-fsprev-row">
          <div class="cm-fsprev-pic"><span class="material-icons-outlined">music_note</span></div>
          <div class="cm-fsprev-main">
            <div class="cm-fsprev-name">晴天</div>
            <div class="cm-fsprev-sub">周杰伦 · 叶惠美</div>
          </div>
          <span class="material-icons-outlined cm-fsprev-play">play_circle</span>
        </div>
        <div class="cm-fsprev-lyric">故事的小黄花，从出生那年就飘着</div>
        <div class="cm-fsprev-body">列表、歌词、设置项都会跟着变；只放大文字，行高与间距不变，版面不会被撑乱。</div>
      </div>`;
    };
    const cur = getFontScaleKey();
    const diag = mdui.dialog({
      headline: '字体大小',
      body: `<div class="cm-more">
        <div class="cm-more-chips">${FONT_SCALES.map(x =>
          `<mdui-chip ${x.key === cur ? 'selected' : ''} data-k="${x.key}">${x.label}</mdui-chip>`).join('')}</div>
        <div class="cm-more-s" style="margin-top:10px" id="fsDesc"></div>
        <div class="cm-more-s" style="margin:16px 0 8px">预览</div>
        <div id="fsPrev">${preview(cur)}</div>
        <div class="cm-more-s" style="margin-top:12px">默认「标准」。本 App <b>不跟随系统字体大小</b>
          （否则同一份设置在不同手机上大小不一致），只看这里的档位。</div>
      </div>`,
      actions: [{ text: '完成' }],
    });
    setTimeout(() => {
      const desc = diag.querySelector('#fsDesc'), prev = diag.querySelector('#fsPrev');
      const paint = k => {
        const f = FONT_SCALES.find(x => x.key === k) || FONT_SCALES[1];
        desc.textContent = f.desc;
        prev.innerHTML = preview(k);
      };
      paint(cur);
      diag.querySelectorAll('mdui-chip').forEach(ch => {
        ch.onclick = () => {
          const k = setFontScaleKey(ch.dataset.k);          // 立即生效
          diag.querySelectorAll('mdui-chip').forEach(c => { c.selected = c.dataset.k === k; });
          paint(k);
          toast('字体大小：' + ((FONT_SCALES.find(x => x.key === k) || {}).label || ''));
        };
      });
    }, 0);
  };

  el.querySelector('#theme').onclick = () => {
    const order = ['auto', 'light', 'dark'];
    const next = order[(order.indexOf(settings.theme) + 1) % 3];
    settings.theme = next;
    applyTheme();
    toast(`主题：${themeName()}`);
    render(el);
  };
  el.querySelector('#quality').onclick = () => {
    const av3aBrowserOk = supportsAv3aAudio();
    const vividSpec = !settings.spatialWeb && supportsBinauralAudio() && supportsWasmSimd()
      ? '需先开启 Web 空间音频软解'
      : '当前环境暂不支持 AV3A 软解';
    const nativeDolby = supportsNativeDolby();
    const dolbyOk = nativeDolby || supportsOpenJocDolby();
    const dolbySpec = !settings.spatialWeb && supportsBinauralAudio()
      ? '需先开启 Web 空间音频软解'
      : '当前环境暂不支持杜比软解';
    const renderItems = list => list.map(t => {
      const disabled = (t.key === 'vivid' && !av3aBrowserOk) || (t.key === 'dolby' && !dolbyOk);
      const baseSpec = t.key === 'dolby' ? (nativeDolby ? '原生 EC-3' : 'OpenJOC 双耳软解') : t.spec;
      const spec = disabled ? (t.key === 'vivid' ? vividSpec : dolbySpec) : baseSpec;
      return `<div class="cm-qm-item" ${disabled ? 'aria-disabled="true"' : `data-v="${t.key}"`}>${t.label}${spec ? `<em class="cm-qm-spec">${spec}</em>` : ''}${t.key === settings.quality ? '<span class="material-icons-outlined">check</span>' : ''}</div>`;
    }).join('');
    const diag = mdui.dialog({
      headline: '默认音质',
      body: `<div class="cm-qm"><div class="cm-qm-group">高保真立体声</div>${renderItems(QUALITY_TIERS.filter(t => t.group !== 'spatial'))}<div class="cm-qm-group">空间与环绕声<em>建议佩戴耳机</em></div>${renderItems(QUALITY_TIERS.filter(t => t.group === 'spatial'))}</div>`,
      actions: [{ text: '关闭' }],
    });
    setTimeout(() => {
      diag.querySelectorAll('.cm-qm-item[data-v]').forEach(it => {
        it.onclick = () => {
          settings.quality = it.dataset.v;
          toast(`默认音质：${tierLabel(it.dataset.v)}`);
          diag.close();
          render(el);
        };
      });
    }, 0);
  };
  el.querySelector('#dlDir').onclick = () => promptDialog({
    title: '下载目录', label: 'Music/ 下的子目录名', value: localStorage.getItem('cm.downloadDir') || 'CurrentMusic',
    onOk: v => { localStorage.setItem('cm.downloadDir', v.trim() || 'CurrentMusic'); toast('已保存'); render(el); },
  });
  el.querySelector('#engine').onclick = () => {
    const v = engineChrome();
    if (!engineOutdated()) return toast(`当前 WebView：Chromium ${v || '未知'}，无需更新`);
    mdui.dialog({
      headline: '建议更新系统 WebView',
      body: `<div style="font-size:calc(13.5px * var(--cm-fs, 1));line-height:1.8">
        当前内核为 <b>Chromium ${v}</b>，低于建议版本 ${ENGINE_MIN_RECOMMENDED}，
        部分界面效果或播放体验可能受影响。<br>
        在应用商店更新「Android System WebView」（或 Chrome）后重启 App 即可恢复最佳效果。
      </div>`,
      actions: [
        { text: '稍后' },
        { text: '去更新', onClick: () => {
            if (window.NativeApi && window.NativeApi.openWebViewUpdate) window.NativeApi.openWebViewUpdate();
            else toast('请到应用商店搜索「Android System WebView」');
          } },
      ],
    });
  };
  el.querySelector('#adminEntry')?.addEventListener('click', () => { location.hash = '#/admin'; });
  el.querySelector('#privacyPolicy').onclick = () => { location.hash = '#/legal/privacy'; };
  el.querySelector('#userTerms').onclick = () => { location.hash = '#/legal/terms'; };

  const devRow = el.querySelector('#devices');
  if (devRow) {
    const fmtTime = ts => {
      if (!ts) return '—';
      const d = new Date(ts * 1000), now = new Date();
      const diff = (now - d) / 1000;
      if (diff < 120) return '刚刚活跃';
      if (diff < 3600) return Math.floor(diff / 60) + ' 分钟前';
      if (d.toDateString() === now.toDateString()) return '今天 ' + d.getHours() + ':' + String(d.getMinutes()).padStart(2, '0');
      return `${d.getMonth() + 1}/${d.getDate()} ${d.getHours()}:${String(d.getMinutes()).padStart(2, '0')}`;
    };
    let sessions = [], deviceDialog = null;
    const riskText = () => `已登录 ${sessions.length} 台设备，超过 5 台，账号安全风险较高。请核对并退出不认识或不再使用的设备。`;
    const refresh = async () => {
      try {
        const d = await api.sessions();
        sessions = d.sessions || [];
        const c = el.querySelector('#devCount');
        if (c) c.textContent = `${sessions.length} 台`;
        if (deviceDialog && deviceDialog.open) {
          deviceDialog.headline = `登录设备（${sessions.length} 台）`;
          const risk = deviceDialog.querySelector('.cm-dev-risk');
          if (risk) {
            risk.hidden = sessions.length <= 5;
            risk.querySelector('p').textContent = riskText();
          }
        }
        return true;
      } catch (e) {
        const c = el.querySelector('#devCount');
        if (c) c.textContent = '查看';
        return false;
      }
    };
    refresh();
    devRow.onclick = async () => {
      if (!await refresh()) { toast('无法加载登录设备，请稍后重试'); return; }
      const diag = mdui.dialog({
        headline: `登录设备（${sessions.length} 台）`,
        body: `<div class="cm-devs">
          <div class="cm-dev-risk" role="status" aria-live="polite" ${sessions.length <= 5 ? 'hidden' : ''}>
            <span class="material-icons-outlined" aria-hidden="true">warning_amber</span><p>${riskText()}</p>
          </div>
          ${sessions.map(s => `
            <div class="cm-dev">
              <span class="material-icons-outlined">${s.platform === 'web' ? 'language' : 'smartphone'}</span>
              <div class="cm-dev-main">
                <div>${esc(s.device)}${s.current ? '<span class="cm-dev-cur">本机</span>' : ''}</div>
                <div class="cm-dev-sub">登录于 ${fmtTime(s.createdAt)} · ${fmtTime(s.lastSeen)}</div>
              </div>
              ${s.current ? '' : `<span class="cm-dev-kick" data-id="${s.id}">退出</span>`}
            </div>`).join('') || '<div class="cm-empty small">暂无设备</div>'}
        </div>`,
        actions: [
          { text: '关闭' },
          { text: '退出其他设备', onClick: () => {
              api.revokeOtherSessions().then(r => {
                toast(`已退出 ${r.removed} 台设备`);
                diag.open = false;
                render(el);
              }).catch(e => toast(e.message));
              return false;
            } },
        ],
      });
      deviceDialog = diag;
      setTimeout(() => {
        diag.querySelectorAll('.cm-dev-kick').forEach(k => {
          k.onclick = async () => {
            try {
              await api.revokeSession(k.dataset.id);
              toast('该设备已下线');
              k.closest('.cm-dev').remove();
              await refresh();
            } catch (e) { toast(e.message); }
          };
        });
      }, 0);
    };
  }

  el.querySelector('#checkUpd').onclick = async () => {
    toast('正在检查更新…');
    await checkUpdate({ silent: false });
  };
  el.querySelector('#secure').onclick = () => {
    const next = !settings.secureMode;
    settings.secureMode = next;
    toast(next ? '安全连接已启用（HTTPS）' : '安全连接已关闭（允许 HTTP）');
    render(el);
  };
  el.querySelector('#server').onclick = () => promptDialog({
    title: '服务器地址', label: 'API 基址', value: settings.base,
    onOk: v => { settings.base = v.replace(/\/+$/, ''); toast('已保存'); render(el); },
  });
}
