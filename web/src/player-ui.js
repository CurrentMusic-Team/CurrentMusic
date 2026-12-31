// 播放器 UI：底部迷你条 + 全屏播放页（封面/歌词/进度/音质/点赞/收藏/加入歌单）。
import { allLibraryItems, libraryCall, libraryPreferences, platformLabels, trackRef, writePlaylist } from './library-v2.js';
import { mdui } from './md.js';
import { findVerbatim } from './lyric-match.js';
import { LyricsClock, lyricWords, timedLyrics } from './lyric-timeline.js';
import { createLyricSweep, lyricSweepSupported } from './lyric-sweep.js';
import { createPlayerGlow, getLatestGlowSnapshot, sampleDesktopGlowFromWave } from './player-glow.js';
import { readGlow } from './glow-preferences.js';
import { api, auth, settings } from './api.js';
import { esc, toast, fmtDur, fmtCount, fmtCompactCount, tierLabel, QUALITY_TIERS, getStatus, ensureStatus, isNcmLiked, ensureLikeState, toggleLikeDefault, dismissToasts, avatarHTML, skelComments, coverColors, getColorSchemeKey, applyColorScheme, setSongLoading } from './ui.js';
import { player, wave, on, sleepTimer, playLevel } from './player.js';
import { openShare } from './share.js';
import { castIconHTML, openCastDialog } from './cast.js';
import { openAskAI, ensureAiBot } from './ask-ai.js';
import { createMiniProgress, createPlayerProgress } from './playback-progress.js';
import { applyPlayerBackground, backgroundLabel, openPlayerBackground } from './player-background.js';
import { layoutRect, layoutScale } from './tablet-scale.js';
import { AIMO_ICONS, injectSlot, isAimo } from './aimo-icons.js';
import { PLAYER_ICONS, playerIcon } from './player-icons.js';
import { lyricOwner, lyricPreference, openLyricManager } from './lyric-manager.js';
import { lyricOffset, shiftLyricRows } from './local-lyrics.js';
import { isQqSong, qqCapabilities, qqQuality, QQ_QUALITIES, QQ_SERVER_QUALITIES, qqV1Request } from './qqmusic.js';
import { isKugouSong, kugouQuality, kugouRequest, KUGOU_QUALITIES } from './kugou.js';
import { hasAndroidAtmos } from './android-atmos.js';
import { supportsBinauralAudio, supportsWasmSimd } from './binaural-audio.js';
import { av3aCapabilities, supportsAv3aAudio } from './av3a-audio.js';
import { supportsNativeDolby, supportsOpenJocDolby } from './songurl.js';
import { BILI_BINAURAL, bilibiliQuality, bilibiliRequest, BILIBILI_QUALITIES, isBilibiliSong, supportsBilibiliDolby } from './bilibili.js';

const playSpinner = '<span class="cm-play-spinner" role="status" aria-label="正在准备播放"></span>';

function amPlayIcon() {
  if (player.playPending) return playSpinner;
  const icons = isAimo() ? AIMO_ICONS : PLAYER_ICONS;
  return player.isPlaying() ? icons.pause : icons.play;
}

function miniPlayIcon() {
  if (isAimo()) return amPlayIcon();
  return player.playPending ? playSpinner
    : playerIcon(player.isPlaying() ? 'pauseCircle' : 'playCircle');
}

function setPlayerIcon(container, iconName) {
  if (!container) return;
  const slot = container.querySelector('[data-pl-ic]');
  if (slot) slot.outerHTML = playerIcon(iconName);
}

// ---------- 网易云评论表情：方括号码 → emoji ----------
// NCM 客户端表情在接口里是纯文本码（如 [爱心]/[呲牙]），网页端直接显示会看到
// 原始方括号。这里映射为语义等价的通用 emoji（选用 Chrome58 即可渲染的早期码位）。

const overlay = () => document.getElementById('playerOverlay');
let syncModeControls = () => {};

// 主题「翱翔鸟Music」= 移植自独立项目 soaringbird-music 的 Apple Music 风格皮肤。
// 所有该主题的样式都限定在 html[data-ui-preset="soaringbird"] 之下，其余皮肤不受影响。
const isSoaringBirdTheme = () =>
  document.documentElement.getAttribute('data-ui-preset') === 'soaringbird';
// 翱翔鸟Music 用 lp-* 结构，其余皮肤沿用 pl-*；查询时统一走这两个选择器。
const lyricLineSel = () => (isSoaringBirdTheme() ? '.lp-lyric' : '.pl-lyric-line');
let closeTimer = 0;
let lpScrollRaf = 0;
let soarScrollRaf = 0;
let soarScrollY = 0;         // 歌词整段的当前纵向位移（px，正值向上）
let soarScrollTimer = 0;     // 手动拖动后短暂禁用过渡的计时器
let soarManualTimer = 0;     // 手动滑动后取消模糊的计时器

// Apple 风格的小图标（shuffle / repeat / translate / 汉堡菜单）
const SB_ICON = {
  shuffle: PLAYER_ICONS.shuffle,
  repeat: PLAYER_ICONS.repeat,
  translate: PLAYER_ICONS.translate,
  more: PLAYER_ICONS.moreHorizontal,
  star: PLAYER_ICONS.star,
  starFill: PLAYER_ICONS.starFill,
  speaker: PLAYER_ICONS.speaker,
};

// 滑块属于翱翔鸟主题。离开时恢复进入主题前的媒体音量。
let volumeBeforeSoaringBird = null;
function savedVolume() {
  const raw = localStorage.getItem('cm.volume');
  const v = raw == null || raw.trim() === '' ? NaN : Number(raw);
  return Number.isFinite(v) && v >= 0 && v <= 1 ? v : null;
}
function syncThemeVolume() {
  const a = player.audio;
  if (!a) return;
  let v;
  if (isSoaringBirdTheme()) {
    if (volumeBeforeSoaringBird == null) volumeBeforeSoaringBird = a.volume;
    v = savedVolume();
  } else {
    v = volumeBeforeSoaringBird;
    volumeBeforeSoaringBird = null;
  }
  if (v == null) return;
  try { a.volume = v; } catch { /* iOS 只读 */ }
}
on('song', syncThemeVolume);

function playerVisualsVisible() {
  const ov = overlay();
  return !document.hidden && !document.getElementById('commentOverlay') && ov && !ov.hidden && !ov.classList.contains('closing');
}
function syncPlayerVisuals() {
  const visible = playerVisualsVisible();
  overlay()?.classList.toggle('pl-background-paused', !visible || !player.isPlaying());
  if (!visible) {
    stopVisuals();
    if (springRaf) { cancelAnimationFrame(springRaf); springRaf = 0; }
  } else {
    curLyricIdx = -1;
    syncLyric();
    miniProgress?.update();
    fullProgress?.update();
    startVisuals();
  }
}
function syncGlowClass() {
  overlay()?.classList.toggle('pl-glow-on', readGlow().enabled);
}
document.addEventListener('cm-comments-visibility', syncPlayerVisuals);
document.addEventListener('visibilitychange', syncPlayerVisuals);
document.addEventListener('cm-wave-ready', () => { if (player.isPlaying()) startVisuals(); });
document.addEventListener('cm-player-glow', () => {
  syncGlowClass();
  if (player.isPlaying()) startVisuals();
});
// ---------- 迷你条 ----------

let miniProgress = null, miniMeta = null, fullProgress = null;
function renderMini() {
  const el = document.getElementById('mini');
  const sb = isSoaringBirdTheme();
  if (!player.meta) {
    if (miniProgress) miniProgress.destroy();
    miniProgress = miniMeta = null;
    // 翱翔鸟Music 桌面端：参考项目的播放条在未播放时也常驻（LCD 位置显示占位），
    // 这样底部的胶囊不会「时有时无」。移动端仍沿用原行为（无歌曲不占高度）。
    if (sb && window.innerWidth >= 900) {
      el.style.display = '';
      el.innerHTML = `
        <div class="cm-mini-inner sb-pb is-empty">
          <div class="sb-pb__controls">
            <button type="button" class="sb-pb__ctrl sb-pb__ctrl--side" disabled aria-label="随机播放">${SB_ICON.shuffle}</button>
            <button type="button" class="sb-pb__ctrl" disabled aria-label="上一首">${PLAYER_ICONS.prev}</button>
            <button type="button" class="sb-pb__ctrl sb-pb__ctrl--play" disabled aria-label="播放">${PLAYER_ICONS.play}</button>
            <button type="button" class="sb-pb__ctrl" disabled aria-label="下一首">${PLAYER_ICONS.next}</button>
            <button type="button" class="sb-pb__ctrl sb-pb__ctrl--side" disabled aria-label="单曲循环">${SB_ICON.repeat}</button>
          </div>
          <div class="sb-pb__lcd sb-pb__lcd--empty">
            <img class="sb-pb__logo" src="brand-icon.png?v=sage1" alt="">
          </div>
          <div class="sb-pb__actions">
            <button type="button" class="sb-pb__act" disabled aria-label="歌词">${playerIcon('lyrics')}</button>
            <button type="button" class="sb-pb__act" disabled aria-label="展开全屏">${playerIcon('chevronUp')}</button>
            <div class="sb-pb__volume">${SB_ICON.speaker}<input type="range" min="0" max="1" step="0.01" value="${savedVolume() ?? player.audio.volume}" disabled aria-label="音量"></div>
          </div>
        </div>`;
      return;
    }
    el.innerHTML = ''; el.style.display = 'none'; return;
  }
  el.style.display = '';
  const m = player.meta;
  const status = player.loading ? (player.fallbackNotice || '正在查找音源…') : player.starting ? '正在缓冲…'
    : player.urlInfo ? tierLabel(player.urlInfo.level) : '';
  const sub = [m.artists, status].filter(Boolean).join(' · ');
  // 播放/暂停和音质变化只更新内容，保留进度及正在操作的原生滑块。
  if (miniMeta === m && miniProgress) {
    const playBtn = el.querySelector('#miniPlay');
    if (sb) {
      if (playBtn) playBtn.innerHTML = amPlayIcon();
      const shuffle = el.querySelector('#miniShuffle');
      const repeat = el.querySelector('#miniRepeat');
      if (shuffle) shuffle.classList.toggle('is-on', player.playMode === 'shuffle');
      if (repeat) repeat.classList.toggle('is-on', player.playMode === 'one');
    } else if (playBtn) {
      playBtn.innerHTML = miniPlayIcon();
    }
    el.querySelector('.cm-mini-name').textContent = m.name || '';
    el.querySelector('.cm-mini-sub').textContent = sub;
    miniProgress.update();
    return;
  }
  if (miniProgress) miniProgress.destroy();
  miniMeta = m;
  if (sb) {
    el.innerHTML = `
      <div class="cm-mini-inner sb-pb">
        <div class="sb-pb__controls">
          <button type="button" class="sb-pb__ctrl sb-pb__ctrl--side${player.playMode === 'shuffle' ? ' is-on' : ''}" id="miniShuffle" aria-label="随机播放">${SB_ICON.shuffle}</button>
          <button type="button" class="sb-pb__ctrl" id="miniPrev" aria-label="上一首">${PLAYER_ICONS.prev}</button>
          <button type="button" class="sb-pb__ctrl sb-pb__ctrl--play" id="miniPlay" aria-label="播放/暂停">${amPlayIcon()}</button>
          <button type="button" class="sb-pb__ctrl" id="miniNext" aria-label="下一首">${PLAYER_ICONS.next}</button>
          <button type="button" class="sb-pb__ctrl sb-pb__ctrl--side${player.playMode === 'one' ? ' is-on' : ''}" id="miniRepeat" aria-label="单曲循环">${SB_ICON.repeat}</button>
        </div>
        <div class="sb-pb__lcd">
          <button type="button" class="sb-pb__art" id="miniArt" aria-label="展开全屏播放">
            ${m.pic ? `<img src="${esc(m.pic)}" alt="">` : playerIcon('musicNote')}
          </button>
          <button type="button" class="sb-pb__meta" id="miniMetaBtn">
            <span class="cm-mini-name">${esc(m.name)}</span>
            <span class="cm-mini-sub">${esc(sub)}</span>
          </button>
          <div class="cm-mini-prog"></div>
        </div>
        <div class="sb-pb__actions">
          <button type="button" class="sb-pb__act" id="miniLyrics" aria-label="歌词">${playerIcon('lyrics')}</button>
          <button type="button" class="sb-pb__act" id="miniExpand" aria-label="展开全屏">${playerIcon('chevronUp')}</button>
          <div class="sb-pb__volume">${SB_ICON.speaker}<input type="range" id="miniVolume" min="0" max="1" step="0.01" value="${savedVolume() ?? player.audio.volume}" aria-label="音量"></div>
        </div>
      </div>`;
    miniProgress = createMiniProgress(el.querySelector('.sb-pb__lcd .cm-mini-prog'), player);
    el.querySelector('#miniShuffle').onclick = e => {
      e.stopPropagation();
      player.choosePlayMode(player.playMode === 'shuffle' ? 'order' : 'shuffle');
    };
    el.querySelector('#miniPrev').onclick = e => { e.stopPropagation(); player.prev(); };
    el.querySelector('#miniPlay').onclick = e => { e.stopPropagation(); player.toggle(); };
    el.querySelector('#miniNext').onclick = e => { e.stopPropagation(); player.next(); };
    el.querySelector('#miniRepeat').onclick = e => {
      e.stopPropagation();
      player.choosePlayMode(player.playMode === 'one' ? 'order' : 'one');
    };
    const vol = el.querySelector('#miniVolume');
    vol.oninput = () => {
      localStorage.setItem('cm.volume', vol.value);
      const a = player.audio;
      if (a) { try { a.volume = Number(vol.value); } catch { /* iOS 只读 */ } }
    };
    ['#miniArt', '#miniMetaBtn', '#miniLyrics', '#miniExpand'].forEach(sel => {
      const btn = el.querySelector(sel);
      if (btn) btn.onclick = () => openFull();
    });
    return;
  }
  el.innerHTML = `
    <div class="cm-mini-prog"></div>
    <div class="cm-mini-inner">
      ${m.pic ? `<img src="${esc(m.pic)}">` : `<div class="cm-mini-ph">${playerIcon('musicNote')}</div>`}
      <div class="cm-mini-text">
        <div class="cm-mini-name">${esc(m.name)}</div>
        <div class="cm-mini-sub">${esc(sub)}</div>
      </div>
      <span class="cm-mini-btn" id="miniPlay">${miniPlayIcon()}</span>
      <span class="cm-mini-btn" id="miniNext">${playerIcon('skipNext')}</span>
    </div>`;
  miniProgress = createMiniProgress(el.querySelector('.cm-mini-prog'), player);
  el.querySelector('#miniPlay').onclick = e => { e.stopPropagation(); player.toggle(); };
  el.querySelector('#miniNext').onclick = e => { e.stopPropagation(); player.next(); };
  el.querySelector('.cm-mini-inner').onclick = () => openFull();
}

on('song', renderMini);

on('time', () => {
  if (!document.hidden && !document.getElementById('commentOverlay')) {
    miniProgress?.update();
    if (playerVisualsVisible()) {
      fullProgress?.update();
    }
  }
  if (!visualFrame || !player.isPlaying()) {
    syncLyric();
    if (playerVisualsVisible()) paintSweep(player.posMs());
  }
});

// ---------- 全屏播放页 ----------

let lyricLines = [];
let lyricHasTrans = false;
let lyricRequest;
let autoLyrics = localStorage.getItem('cm.autoLyrics') !== '0';

let showLyricSource = localStorage.getItem('cm.lyric.showSource') === '1';

function paintLyricSource() {
  const status = document.getElementById('mLyricSource');
  const badge = document.getElementById('plLyricSource');
  if (!status && !badge) return;
  const data = lyricRequest?.data;
  const sources = { 'lddc:qm': 'QQ 音乐', 'lddc:kg': '酷狗音乐', 'lddc:ne': '网易云音乐',
    'lddc:lrclib': 'LRCLIB', 'ncm:yrc': '网易云音乐', 'ncm:lrc': '网易云音乐', 'qqmusic:lrc': 'QQ 音乐', 'kugou:krc': '酷狗概念版', 'kugou:lrc': '酷狗概念版' };
  const wordSource = !!data?.wordLevel || lyricLines.some(line => line.wSynth);
  const timing = wordSource ? (lyricSweepSupported ? (data?.wordLevel ? '逐字' : '估算逐字') : '逐行') : '逐行';
  const source = data?.source?.startsWith('local:') ? '手动歌词' : sources[data?.source];
  const label = lyricRequest?.failed ? '歌词加载失败' : !data ? '正在查找歌词…'
    : data.instrumental ? '纯音乐' : !lyricLines.length ? '暂无歌词'
      : [source, timing].filter(Boolean).join(' · ');
  let origin = data?.crossMatched ? '跨源补全 · ' + label : label;
  if (!lyricSweepSupported && wordSource && data && !data.instrumental && lyricLines.length) origin += ' · 兼容模式';
  if (status) status.textContent = origin;
  if (badge) {
    badge.hidden = !showLyricSource || !lyricLines.length || !data;
    const estimated = lyricSweepSupported && !wordSource && timing === '逐行' && estimatedKaraoke && !data?.instrumental && data?.hasTimestamps !== false &&
      ['bi', 'orig', 'orig-roma'].includes(lyricMode);
    badge.textContent = badge.hidden ? '' : estimated ? origin + ' · 估算动画' : origin;
  }
}

function updateLyricRows() {
  const rows = (lyricRequest?.data?.lines || []).filter(row => row.txt);
  lyricLines = shiftLyricRows(rows, lyricOffset(lyricPreference(player.meta?.ncm_id).offsetMs));
  lyricHasTrans = lyricLines.some(row => !!row.trans);
  curLyricIdx = -1;
  renderLyric();
  syncLyric(true);
  if (player.isPlaying()) startVisuals();
}

async function loadLyric() {
  const song = player.meta;
  const id = song?.ncm_id;
  if (!id) return;
  const owner = lyricOwner();
  const key = JSON.stringify([settings.base, owner, id, autoLyrics]);
  if (lyricRequest?.key === key && !lyricRequest.failed &&
      (!lyricRequest.retryAt || Date.now() < lyricRequest.retryAt)) {
    if (!document.getElementById('plLyric')?.hasChildNodes()) renderLyric();
    syncLyric(true);
    return;
  }
  const request = { id, key, owner, base: settings.base };
  if (lyricRequest?.id !== id || lyricRequest?.owner !== owner || lyricRequest?.base !== request.base) {
    lyricLines = [];
    lyricHasTrans = false;
    curLyricIdx = -1;
  }
  lyricRequest = request;
  renderLyric();
  pushDesktopLyric(-1, true);
  const current = () => request === lyricRequest && request.base === settings.base &&
    player.meta?.ncm_id === id && lyricOwner() === owner;
  const manual = lyricPreference(id).data;
  let data;
  try {
    const raw = manual || (isBilibiliSong(song) ? { lines: [] }
      : isQqSong(song) ? await qqV1Request('track.lyrics', { id: song.qq_mid })
        : isKugouSong(song) ? await kugouRequest('track.lyrics', { id: song.kugou_id })
        : await api.lyric(id, autoLyrics));
    data = timedLyrics(raw);
  } catch {
    request.failed = true;
  }
  if (!current()) return;
  request.data = data;
  updateLyricRows();

  // A slow alternate catalogue must not delay the first visible lyrics, nor
  // overwrite a manual import, a different account or a later song selection.
  if (!autoLyrics || manual || isBilibiliSong(song) || data?.instrumental || data?.wordLevel) return;
  const better = await findVerbatim(song, data || { lines: [] }, current);
  if (!current()) return;
  if (!better) {
    request.retryAt = Date.now() + 120000;
    return;
  }
  request.data = better;
  request.failed = false;
  updateLyricRows();
}

const PLAY_MODES = [
  { key: 'list', icon: 'repeat', plIcon: 'repeat', aimoIcon: 'repeat', label: '列表循环' },
  { key: 'one', icon: 'repeat_one', plIcon: 'repeatOne', aimoIcon: 'repeatOne', label: '单曲循环' },
  { key: 'order', icon: 'trending_flat', plIcon: 'arrowRight', aimoIcon: 'order', label: '顺序播放' },
  { key: 'shuffle', icon: 'shuffle', plIcon: 'shuffle', aimoIcon: 'shuffle', label: '随机播放' },
];

// ---------- 歌词多语言模式 ----------

const LYRIC_MODES = [
  { key: 'bi', label: '双语' },          // 原文 + 翻译
  { key: 'orig', label: '原文' },
  { key: 'trans', label: '翻译' },
  { key: 'roma', label: '罗马音' },
  { key: 'orig-roma', label: '原文+罗马' },
];
let lyricMode = LYRIC_MODES.find(mode => mode.key === localStorage.getItem('cm.lyricMode'))?.key || 'bi';

function lineParts(l) {
  const mode = lyricMode;
  let main = l.txt, sub = '';
  if (mode === 'trans') main = l.trans || l.txt;
  else if (mode === 'roma') main = l.roma || l.txt;
  else if (mode === 'bi') sub = lyricHasTrans ? (l.trans || '') : (l.roma || '');
  else if (mode === 'orig-roma') sub = l.roma || '';
  return { main: main || l.txt, sub };
}

// ---------- 桌面悬浮歌词（Android 原生窗口） ----------
// 原生窗口只负责显示，时间轴仍以播放器 currentTime 为唯一时钟；这里只在行变化时
// 推「当前行 + 下一行/翻译」，避免每帧跨 JS 桥。App 外/浏览器里没有 NativeApi 时静默跳过。
let lastDesktopLyric = '';
let lastDesktopPalette = null;
let desktopAudioTimer = 0;

function desktopPalettePayload() {
  if (lastDesktopPalette) return lastDesktopPalette;
  const snap = getLatestGlowSnapshot();
  if (snap?.palette) return snap.palette;
  return null;
}

function rgbToHex(rgb) {
  if (!Array.isArray(rgb) || rgb.length < 3) return '';
  const h = n => Math.max(0, Math.min(255, Math.round(n))).toString(16).padStart(2, '0');
  return `#${h(rgb[0])}${h(rgb[1])}${h(rgb[2])}`;
}

function stopDesktopAudioTimer() {
  if (desktopAudioTimer) {
    clearInterval(desktopAudioTimer);
    desktopAudioTimer = 0;
  }
}

function syncDesktopAudioTimer() {
  const b = window.NativeApi;
  const canStream = !!(b && typeof b.desktopLyricAudio === 'function' && player.isPlaying() && player.meta);
  if (!canStream) {
    stopDesktopAudioTimer();
    return;
  }
  if (desktopAudioTimer) return;
  desktopAudioTimer = setInterval(() => {
    const apiBridge = window.NativeApi;
    if (!apiBridge || typeof apiBridge.desktopLyricAudio !== 'function' || !player.isPlaying() || !player.meta) {
      stopDesktopAudioTimer();
      return;
    }
    const snap = (playerVisualsVisible() && glow)
      ? getLatestGlowSnapshot()
      : sampleDesktopGlowFromWave(wave);
    if (!snap) return;
    const bandsCsv = (snap.bands || []).map(v => Number(v || 0).toFixed(3)).join(',');
    try {
      apiBridge.desktopLyricAudio(
        Number(snap.energy || 0),
        Number(snap.beat || 0),
        Number(snap.vocal || 0),
        Number(snap.high || 0),
        bandsCsv
      );
    } catch { /* 忽略 */ }
  }, 66);
}

function pushDesktopLyric(index, loading, force) {
  const b = window.NativeApi;
  const hasRich = !!(b && typeof b.desktopLyricLine === 'function');
  const hasLegacy = !!(b && typeof b.desktopLyric === 'function');
  if (!hasRich && !hasLegacy) return;

  const m = player.meta;
  if (!m) {
    if (force || lastDesktopLyric) {
      lastDesktopLyric = 'idle';
      if (hasRich) {
        try {
          b.desktopLyricLine(JSON.stringify({
            songId: '', title: '', artist: '', coverUrl: '', durationMs: 0,
            playing: false, posMs: 0, rate: 1, hasLyrics: false, lineIndex: -1,
            txt: '', trans: '', startMs: 0, endMs: 0, words: [], palette: null,
          }));
        } catch { /* 忽略 */ }
      } else {
        try { b.desktopLyric('桌面歌词已开启', '播放歌曲后显示歌词'); } catch { /* 忽略 */ }
      }
    }
    return;
  }

  const durRaw = Number(player.audio?.duration);
  const durationMs = Number.isFinite(durRaw) && durRaw > 0 ? Math.round(durRaw * 1000) : Math.round(Number(m.dt || m.duration || 0));
  const posMs = Math.max(0, Math.round(player.posMs() || 0));
  const playing = !!player.isPlaying();
  const rate = Number(player.audio?.playbackRate || 1) || 1;
  const artist = Array.isArray(m.ar) ? m.ar.map(a => a?.name || a).filter(Boolean).join(' / ')
    : (typeof m.artist === 'string' ? m.artist : '');
  const palObj = desktopPalettePayload();
  const palette = palObj ? {
    primary: rgbToHex(palObj.primary || palObj.outerPrimary),
    secondary: rgbToHex(palObj.secondary || palObj.outerSecondary),
  } : null;

  const isLoading = !!(loading || (!lyricLines.length && lyricRequest?.id === m.ncm_id && !lyricRequest.data && !lyricRequest.failed));
  if (isLoading || !lyricLines.length) {
    const key = (isLoading ? 'loading' : 'empty') + '\u0000' + (m.ncm_id || '') + '\u0000' + (playing ? 1 : 0);
    if (!force && key === lastDesktopLyric) return;
    lastDesktopLyric = key;
    if (hasRich) {
      try {
        b.desktopLyricLine(JSON.stringify({
          songId: String(m.ncm_id || m.id || ''),
          title: String(m.name || ''),
          artist: String(artist || ''),
          coverUrl: String(m.pic || ''),
          durationMs,
          playing,
          posMs,
          rate,
          hasLyrics: false,
          lineIndex: -1,
          txt: '',
          trans: '',
          startMs: 0,
          endMs: 0,
          words: [],
          palette,
        }));
      } catch { /* 忽略 */ }
    } else {
      try { b.desktopLyric(isLoading ? '歌词加载中…' : '暂无歌词', m.name || ''); } catch { /* 忽略 */ }
    }
    return;
  }

  let i = typeof index === 'number' ? index : curLyricIdx;
  if (i < 0) {
    i = 0;
    for (let k = 0; k < lyricLines.length; k++) {
      if (lyricLines[k].t <= posMs) i = k; else break;
    }
  }
  i = Math.max(0, Math.min(i, lyricLines.length - 1));
  const cur = lyricLines[i];
  if (!cur) return;
  const next = lyricLines.slice(i + 1).find(l => l && l.txt);
  const trans = (cur.trans || (!lyricHasTrans && cur.roma) || '').trim();
  const second = (trans || (next && next.txt) || m.name || '').trim();
  const key = `${m.ncm_id || ''}\u0000${i}\u0000${cur.txt}\u0000${trans}\u0000${playing ? 1 : 0}`;
  if (!force && key === lastDesktopLyric) return;
  lastDesktopLyric = key;

  if (hasRich) {
    const startMs = Math.max(0, Math.round(cur.t || 0));
    const endMs = next?.t > startMs ? Math.round(next.t) : Math.max(startMs + 4000, durationMs || startMs + 4000);
    let words = [];
    if ((cur.words?.length && !cur.wSynth) || cur.w?.length) {
      const parsed = lyricWords(cur, next?.t, false);
      if (parsed.length) {
        words = parsed.map(w => ({ s: Math.round(w.start), e: Math.round(w.end), t: w.text }));
      }
    }
    try {
      b.desktopLyricLine(JSON.stringify({
        songId: String(m.ncm_id || m.id || ''),
        title: String(m.name || ''),
        artist: String(artist || ''),
        coverUrl: String(m.pic || ''),
        durationMs,
        playing,
        posMs,
        rate,
        hasLyrics: true,
        lineIndex: i,
        txt: String(cur.txt || ''),
        trans,
        startMs,
        endMs,
        words,
        palette,
      }));
    } catch { /* 忽略 */ }
  } else {
    try { b.desktopLyric(cur.txt || '', second); } catch { /* 忽略 */ }
  }
}
// 原生在开启桌面歌词/页面恢复时主动要一次当前行。
window.__cmDesktopLyricsRequest = () => {
  pushDesktopLyric(undefined, false, true);
  syncDesktopAudioTimer();
};

const LYRIC_SIZES = [
  { key: 's', label: 'Aa·小', fs: 15 },
  { key: 'm', label: 'Aa·中', fs: 17 },
  { key: 'l', label: 'Aa·大', fs: 19 },
  { key: 'xl', label: 'Aa·特大', fs: 22 },
];
let lyricSizeKey = localStorage.getItem('cm.lyricSize') || 'm';
let lyricKaraoke = localStorage.getItem('cm.karaoke') !== '0';   // 逐字歌词（卡拉OK），默认开启
let estimatedKaraoke = localStorage.getItem('cm.karaoke.estimated') !== '0';
let lyricAutoHide = localStorage.getItem('cm.lyric.autoHide') === '1';
let lyricIdleTimeout = 0;

function showLyricControls() {
  clearTimeout(lyricIdleTimeout);
  const ov = overlay();
  if (!ov) return;
  ov.classList.remove('cm-lyric-idle');
  const reveal = ov.querySelector('#plShowControls');
  if (!reveal || ov.hidden) return;
  const lyricsView = ov.querySelector('.pl-body.view-lyric, .lp.lp-mobile-lyrics');
  reveal.hidden = true;
  if (!lyricAutoHide || !lyricsView || !matchMedia('(max-width: 599px)').matches) return;
  lyricIdleTimeout = setTimeout(() => {
    if (ov.contains(document.activeElement) && document.activeElement !== reveal) return;
    ov.classList.add('cm-lyric-idle');
    reveal.hidden = false;
  }, 3000);
}

// 窄屏播放页视图：cover（封面+控制） ↔ lyric（整屏歌词），支持左右滑动或点击切换
let playerView = sessionStorage.getItem('cm.playerView') || 'cover';
let playerSwipeCleanup = null;
let playerSettleTimer = 0;
let playerSwipeSuppressClickUntil = 0;
function setPlayerView(v) {
  playerView = v;
  try { sessionStorage.setItem('cm.playerView', v); } catch { /* 隐私模式 */ }
  const bodyEl = document.querySelector('#playerOverlay .pl-body');
  if (bodyEl) {
    // 保留主题自定义的附加类（如翱翔鸟Music 的 sb-grid），只替换视图类
    const extra = Array.from(bodyEl.classList).filter(c => c !== 'pl-body' && !c.startsWith('view-')).join(' ');
    bodyEl.className = ('pl-body ' + extra + ' view-' + v).replace(/\s+/g, ' ').trim();
    bodyEl.style.setProperty('--pl-swipe-p', v === 'lyric' ? '1' : '0');
  }
  document.querySelectorAll('#plPagerDots .pl-pager-dot').forEach(dot => {
    const active = dot.dataset.view === v;
    dot.classList.toggle('is-active', active);
    dot.setAttribute('aria-selected', String(active));
  });
  if (v === 'lyric') {
    // 视图尺寸变化后：重算垫片并让当前行重新居中
    requestAnimationFrame(() => {
      layoutLyricPads();
      userScrollUntil = 0;
      curLyricIdx = -1;      // 强制 syncLyric 重新滚动到当前行
      syncLyric(true);
    });
  }
  showLyricControls();
  if (v === 'lyric' && player.isPlaying()) startVisuals();
}
function animatePlayerView(target) {
  const bodyEl = document.querySelector('#playerOverlay .pl-body');
  if (bodyEl) {
    clearTimeout(playerSettleTimer);
    bodyEl.classList.add('is-settling');
    playerSettleTimer = setTimeout(() => {
      bodyEl.classList.remove('is-settling');
    }, 260);
  }
  setPlayerView(target);
}

const boundLyricBoxes = new WeakSet();
function renderLyric() {
  paintLyricSource();
  const box = document.getElementById('plLyric');
  if (!box) return;
  const soar = isSoaringBirdTheme();
  if (!lyricLines.length) {
    selectSweep(null, -1);
    depthRows.delete(box);
    box.innerHTML = lyricRequest && !lyricRequest.data && !lyricRequest.failed
      ? '<div class="pl-lyric-empty">歌词加载中…</div>' : soar
      ? `<div class="lp-nolyrics"><span class="lp-nolyrics__badge" aria-hidden="true">${playerIcon('musicNote')}</span><p class="lp-nolyrics__title">暂无歌词</p><p class="lp-nolyrics__sub">这首歌是纯音乐，或歌词尚未收录</p></div>`
      : `<div class="pl-lyric-empty">暂无歌词</div>`;
    return;
  }
  const size = LYRIC_SIZES.find(s => s.key === lyricSizeKey) || LYRIC_SIZES[1];
  // 歌词字号 = 用户选的档位 × 全局字体大小倍率：否则选了「特大」字体后歌词还是原大小
  box.style.setProperty('--pl-fs', `calc(${size.fs}px * var(--cm-fs, 1))`);
  // 翱翔鸟Music：1:1 复刻参考项目的 lp-lyrics 结构（首垫片 + 尾垫片，均可停到中线）
  if (soar) {
    box.style.setProperty('--active-i', String(curLyricIdx >= 0 ? curLyricIdx : 0));
    // 保留完整文本节点，逐字遮罩按浏览器实际排版计算。
    // 首垫片 = 半个面板高：否则第一句永远只能贴在顶部，滚不到中线（Apple 同款居中）。
    // 整列包进 __track：滚动改用 transform 位移（合成层），不再逐帧写 scrollTop。
    // scrollTop 会让「overflow + mask」的容器每帧重新栅格化整列文字，这是换行必卡的根因。
    box.innerHTML = `<div class="lp-lyrics__track">` +
      `<div class="lp-lyrics__start" aria-hidden="true"></div>` + lyricLines.map((l, i) => {
        const { main, sub } = lineParts(l);
        return `<div class="lp-lyric" data-i="${i}" style="--i:${i}"><span class="lp-lyric__text">${esc(main)}</span>${sub ? `<span class="lp-lyric__trans">${esc(sub)}</span>` : ''}</div>`;
      }).join('') + `<div class="lp-lyrics__end" aria-hidden="true">&nbsp;</div>` +
      `</div>`;
    soarScrollY = 0;
    box.classList.remove('is-manual', 'is-scrolling');
    // 首帧先禁用过渡：初始定位不应产生一次「大滚动」动画
    box.classList.add('is-scrolling');
    clearTimeout(soarScrollTimer);
    soarScrollTimer = setTimeout(() => box.classList.remove('is-scrolling'), 300);
    const track = box.querySelector('.lp-lyrics__track');
    if (track) track.style.transform = 'translate3d(0,0,0)';
  } else {
    // 关键：每行都渲染（缺翻译/罗马音回退原文），行号与 lyricLines 一一对应；
    // 首尾垫片让第一句/最后一句也能停在中线
    box.innerHTML =
      `<div class="pl-lyric-pad" id="padTop"></div>` +
      lyricLines.map((l, i) => {
        const { main, sub } = lineParts(l);
        const body = `<div class="lyr">${esc(main)}</div>`;
        return `<div class="pl-lyric-line" data-i="${i}" style="--i:${i}">${body}${sub ? `<div class="pl-lyric-trans">${esc(sub)}</div>` : ''}</div>`;
      }).join('') +
      `<div class="pl-lyric-pad" id="padBot"></div>`;
  }
  box.querySelectorAll('.pl-lyric-line, .lp-lyric').forEach(el => {
    let lp = null, lpFired = false;
    el.onclick = e => {
      e.stopPropagation();
      if (lpFired) { lpFired = false; return; }   // 长按已摘录：不要再 seek
      player.seek(lyricLines[+el.dataset.i].t / 1000);
    };
    // 长按摘录歌词（阶段二）：/song/lyrics/mark/add 是写操作，需登录 + 绑定网易云
    el.addEventListener('pointerdown', () => {
      lp = setTimeout(async () => {
        lp = null; lpFired = true;
        const line = lyricLines[+el.dataset.i];
        if (!line || !player.meta) return;
        const { addLyricMark } = await import('./pages/lyricmarks.js');
        addLyricMark(player.meta, line.txt);
      }, 600);
    });
    ['pointerup', 'pointerleave', 'pointercancel'].forEach(evt =>
      el.addEventListener(evt, () => { if (lp) { clearTimeout(lp); lp = null; } }));
  });
  // 重建后恢复当前行标记（syncLyric 在行号未变时会提前返回）
  if (soar && curLyricIdx >= 0) {
    box.style.setProperty('--active-i', String(curLyricIdx));
    box.querySelectorAll('.lp-lyric').forEach(el => {
      const idx = +el.dataset.i;
      el.classList.toggle('is-active', idx === curLyricIdx);
      el.classList.toggle('is-past', idx < curLyricIdx);
      el.classList.toggle('is-far', Math.abs(idx - curLyricIdx) >= 4);
      soarStagger(el, idx, curLyricIdx);
    });
  }
  if (soar) layoutSoarPads();
  if (!soar) layoutLyricPads();
  if (curLyricIdx >= 0) {
    selectSweep(box.querySelector(`${lyricLineSel()}[data-i="${curLyricIdx}"]`), curLyricIdx);
    paintSweep(player.posMs());
  }
  depthRows.set(box, box.querySelectorAll('.pl-lyric-line'));
  if (boundLyricBoxes.has(box)) return;
  boundLyricBoxes.add(box);
  // 只在真实用户输入时暂停自动跟随 3 秒。
  // 不要用 onscroll + 标志位判定——scrollTo 的平滑动画也会触发 scroll 事件，
  // 动画期间标志位被 setTimeout 重置后，后续动画事件会被误判为用户操作，
  // 误设 userScrollUntil → 自动跟随被禁 → 视觉上歌词"卡住不滚"。
  ['pointerdown', 'touchstart'].forEach(evt => {
    box.addEventListener(evt, () => {
      if (springRaf) { cancelAnimationFrame(springRaf); springRaf = 0; }   // 终止弹簧，交给用户
      if (lpScrollRaf) { cancelAnimationFrame(lpScrollRaf); lpScrollRaf = 0; }
      if (soarScrollRaf) { cancelAnimationFrame(soarScrollRaf); soarScrollRaf = 0; }
      userScrollUntil = Date.now() + 3000;
    }, { passive: true });
  });
  // 翱翔鸟Music 的歌词是 transform 轨道，没有原生滚动：滚轮/手指拖动自己算位移
  box.addEventListener('wheel', e => {
    if (!isSoaringBirdTheme()) return;
    e.preventDefault();
    if (lpScrollRaf) { cancelAnimationFrame(lpScrollRaf); lpScrollRaf = 0; }
    soarManualScroll(box, e.deltaY);
  }, { passive: false });
  let soarTouchY = 0;
  box.addEventListener('touchstart', e => {
    if (isSoaringBirdTheme() && e.touches[0]) soarTouchY = e.touches[0].clientY;
  }, { passive: true });
  box.addEventListener('touchmove', e => {
    if (!isSoaringBirdTheme() || !e.touches[0]) return;
    if (lpScrollRaf) { cancelAnimationFrame(lpScrollRaf); lpScrollRaf = 0; }
    soarManualScroll(box, soarTouchY - e.touches[0].clientY);
    soarTouchY = e.touches[0].clientY;
  }, { passive: true });
}

// 翱翔鸟Music：首垫片 = 半个面板高，让第一句也能滚到中线（尾垫片由 CSS 的 42vh 负责）
function layoutSoarPads() {
  const box = document.getElementById('plLyric');
  if (!box) return;
  const st = box.querySelector('.lp-lyrics__start');
  if (!st) return;
  const h = Math.max(0, Math.round(box.clientHeight / 2) - 22);
  const want = h + 'px';
  if (st.style.height !== want) st.style.height = want;
}

// 垫片高度 = 容器半高，使任意行（含首尾）都能滚动到垂直中线
function layoutLyricPads() {
  const box = document.getElementById('plLyric');
  if (!box) return;
  const h = Math.max(0, Math.round(box.clientHeight / 2) - 12);
  const top = document.getElementById('padTop'), bot = document.getElementById('padBot');
  if (top) top.style.height = h + 'px';
  if (bot) bot.style.height = h + 'px';
}

// Fullscreen lyrics and glow share one display clock and one animation loop.
// Background/desktop lyrics still use the player's native time events.
const lyricClock = new LyricsClock();
const sweep = createLyricSweep();
const readPosition = () => player.posMs();
let visualFrame = 0, glow, currentText, currentWords = [];

function selectSweep(row, index) {
  sweep.reset();
  currentText = row?.querySelector('.lyr, .lp-lyric__text');
  const line = lyricLines[index];
  const original = lyricMode === 'bi' || lyricMode === 'orig' || lyricMode === 'orig-roma';
  currentWords = [];
  const data = lyricRequest?.data;
  if (!lyricSweepSupported || !original || !line || currentText?.textContent !== line.txt ||
      data?.instrumental || data?.hasTimestamps === false) return;
  if (line.words?.length && !line.wSynth) {
    if (lyricKaraoke) currentWords = line.words;
  } else if (estimatedKaraoke && !data?.wordLevel) {
    currentWords = lyricWords(line, lyricLines[index + 1]?.t, true);
  }
}

function lyricAreaVisible() {
  const ov = overlay();
  if (!ov) return false;
  if (window.innerWidth >= 600 || isSoaringBirdTheme() || document.documentElement.dataset.uiPreset === 'mplus') return true;
  return playerView === 'lyric' || !!ov.querySelector('.pl-body')?.classList.contains('is-swiping');
}

function needsLyricFrame() {
  return !!(lyricLines.length && lyricAreaVisible());
}

function paintSweep(time) {
  if (!lyricSweepSupported || !currentWords.length || !currentText?.isConnected) return;
  // Compact themes can show lyrics even on the cover page.
  if (!lyricAreaVisible()) return;
  sweep.paint(currentText, currentWords, time);
}

function drawVisuals(frame) {
  visualFrame = 0;
  if (!playerVisualsVisible()) return;
  const playing = player.isPlaying();
  const wantLyrics = playing && needsLyricFrame();
  if (wantLyrics) {
    const time = lyricClock.read(frame, readPosition, player.audio?.playbackRate || 1);
    syncLyric(false, time);
    paintSweep(time);
  }
  // Freeze the word cursor on pause, but let OpenCT's release and existing
  // waves finish. Only a hidden/closed player should clear immediately.
  const animating = glow?.draw(frame, playing);
  if (animating || wantLyrics) visualFrame = requestAnimationFrame(drawVisuals);
}

function startVisuals() {
  if (!visualFrame && playerVisualsVisible() && player.isPlaying()) {
    visualFrame = requestAnimationFrame(drawVisuals);
  }
}

function stopVisuals() {
  cancelAnimationFrame(visualFrame);
  visualFrame = 0;
  lyricClock.reset();
  glow?.clear();
}

function refreshSweep() {
  sweep.reset();
  if (playerVisualsVisible()) paintSweep(player.posMs());
}

window.addEventListener('resize', () => {
  layoutLyricPads();
  layoutSoarPads();
  refreshSweep();
});
document.fonts?.addEventListener?.('loadingdone', refreshSweep);
on('seeked', () => {
  lyricClock.reset();
  glow?.seekReset?.();
  syncLyric();
  paintSweep(player.posMs());
});

let curLyricIdx = -1;
let userScrollUntil = 0;

// ---------- 弹簧滚动引擎 ----------
// 替代 CSS behavior:'smooth'（固定缓动、无弹性），用胡克定律做带微弹的跟随：
//   force = -k·(位移) - c·速度     → 轻微过冲后自然回稳（灵动感的来源）
const SPRING = { k: 130, c: 16, snapDist: 0.4, snapVel: 12 };
let springRaf = 0;

function springScrollTo(box, target) {
  if (springRaf) cancelAnimationFrame(springRaf);
  const start = box.scrollTop;
  const dist = target - start;
  if (Math.abs(dist) < 2) { box.scrollTop = target; updateLyricDepth(box); return; }
  let pos = start;
  let vel = dist * 3;            // 初速度朝目标方向（减少起步延迟）
  let last = performance.now();
  const step = (now) => {
    const dt = Math.min((now - last) / 1000, 0.05);
    last = now;
    const force = -SPRING.k * (pos - target) - SPRING.c * vel;
    vel += force * dt;
    pos += vel * dt;
    box.scrollTop = pos;
    updateLyricDepth(box);
    if (Math.abs(pos - target) < SPRING.snapDist && Math.abs(vel) < SPRING.snapVel) {
      box.scrollTop = target;    // 收敛后吸附
      updateLyricDepth(box);
      springRaf = 0;
      return;
    }
    springRaf = requestAnimationFrame(step);
  };
  springRaf = requestAnimationFrame(step);
}

// ---------- 距离感知渐变：离中心越远的行越淡（灵动层次感） ----------
const depthRows = new WeakMap();
let depthRaf = 0;
function updateLyricDepth(box) {
  if (depthRaf) return;
  depthRaf = requestAnimationFrame(() => {
    depthRaf = 0;
    const centerY = box.scrollTop + box.clientHeight / 2;
    const maxDist = box.clientHeight * 0.55;
    if (!maxDist) return;
    const lines = depthRows.get(box);
    if (!lines || !box.isConnected) return;
    // Locate the visible window first. Batch layout reads before writing styles.
    let lo = 0, hi = lines.length;
    while (lo < hi) {
      const mid = (lo + hi) >>> 1;
      if (lines[mid].offsetTop + lines[mid].offsetHeight < centerY - maxDist) lo = mid + 1;
      else hi = mid;
    }
    const depths = [];
    for (let j = lo; j < lines.length; j++) {
      const top = lines[j].offsetTop;
      if (top > centerY + maxDist) break;
      const distance = Math.abs(top + lines[j].offsetHeight / 2 - centerY);
      depths.push(Math.max(.30, .68 - distance / maxDist * .38).toFixed(2));
    }
    depths.forEach((value, index) => lines[lo + index].style.setProperty('--depth', value));
  });
}

/** 逐行错落：只改每行的 --sd 延时变量（不重写 transition 简写），
    以当前行上方 2 行为起点、每行 +200ms（封顶 5 行），模糊在换行时直接换值不参与动画。 */
function soarStagger(el, idx, active) {
  const order = Math.max(0, idx - (active - 2));
  const d = Math.min(5, order) * 200;
  el.style.setProperty('--sd', `${d}ms`);
}

function syncLyric(force = false, t = player.posMs()) {
  if (!lyricLines.length) {
    pushDesktopLyric(-1);
    return;
  }
  let start = 0, end = lyricLines.length;
  while (start < end) {
    const middle = (start + end) >>> 1;
    if (lyricLines[middle].t <= t) start = middle + 1;
    else end = middle;
  }
  const i = Math.max(0, start - 1);
  const previous = curLyricIdx;
  if (i !== previous) {
    curLyricIdx = i;
    pushDesktopLyric(i);
  }
  if ((i === previous && !force) || !playerVisualsVisible()) return;
  const box = document.getElementById('plLyric');
  if (!box) return;
  const soar = isSoaringBirdTheme();
  // 翱翔鸟Music 主题：纵深/停位交给 CSS（父级只更新 --active-i），并补 past 状态
  if (soar) {
    box.style.setProperty('--active-i', String(i));
    box.querySelectorAll('.lp-lyric').forEach(el => {
      const idx = +el.dataset.i;
      el.classList.toggle('is-active', idx === i);
      el.classList.toggle('is-past', idx < i);
      el.classList.toggle('is-far', Math.abs(idx - i) >= 4);
      soarStagger(el, idx, i);
    });
  } else {
    (force || previous < 0 ? box.querySelector('.pl-lyric-line.cur')
      : box.querySelector(`.pl-lyric-line[data-i="${previous}"]`))?.classList.remove('cur');
    box.querySelector(`.pl-lyric-line[data-i="${i}"]`)?.classList.add('cur');
  }
  const cur = box.querySelector(`${lyricLineSel()}[data-i="${i}"]`);
  selectSweep(cur, i);
  paintSweep(t);
  if (!cur) return;
  if (Date.now() < userScrollUntil) return;
  if (soar) {
    if (soarScrollRaf) cancelAnimationFrame(soarScrollRaf);
    soarScrollRaf = requestAnimationFrame(() => {
      soarScrollRaf = 0;
      if (curLyricIdx !== i) return;
      lpScrollToArtwork(box, cur);
    });
    return;
  }
  const target = Math.max(0, cur.offsetTop - box.clientHeight / 2 + cur.clientHeight / 2);
  springScrollTo(box, target);
}

/** 翱翔鸟Music：当前行对齐「封面中线」，expo-out 缓动（参考实现同款 560–1150ms）。
 *
 *  这里**不用 scrollTop**，而是给整列套一层 __track 做 translate3d 位移：
 *  scrollTop 每次赋值都会触发布局 + 让 overflow:auto 的容器（还带 mask）重新栅格化
 *  整列歌词文字，42 行带模糊的文字每帧重画就是「换行必卡」的真正来源；
 *  transform 只改合成层偏移，GPU 直接平移，帧率稳定。
 */
function soarTrack(box) {
  return box.querySelector('.lp-lyrics__track');
}

function soarApplyScroll(box, y) {
  const lines = box.querySelectorAll('.lp-lyric');
  if (!lines.length) return;
  soarScrollY = y;
  // 位移直接写到每一行：它与逐行的 --sd 延时共用同一个 transform 过渡，
  // 换行时就是「整段歌词按行依次上移」，而不是轨道先大位移、各行再补小延时。
  for (const el of lines) el.style.setProperty('--ly-shift', `${-y}px`);
}

function soarScrollMax(box) {
  const track = soarTrack(box);
  if (!track) return 0;
  return Math.max(0, track.offsetHeight - box.clientHeight);
}

function lpScrollToArtwork(box, el) {
  const track = soarTrack(box);
  if (!track || !el) return;
  const max = soarScrollMax(box);
  if (max < 2) return;               // 歌词比面板短：没有可滚动的余量
  const boxTop = layoutRect(box).top;
  const art = document.querySelector('#playerOverlay .lp-artwork');
  // 只有双栏布局才对齐「封面中线」；≤980 是单列，按封面中线算会得到负值，
  // 改为在歌词面板内居中。
  let anchor = box.clientHeight / 2;
  if (art && window.innerWidth > 980) {
    const ar = layoutRect(art);
    anchor = (ar.top + ar.height / 2) - boxTop;
    // 防御：封面还在入场动画/被遮挡时可能量到异常值，退回面板居中
    if (!(anchor >= 0 && anchor <= box.clientHeight * 1.5)) anchor = box.clientHeight / 2;
  }
  // offsetTop 是布局坐标：轨道本身不再有 transform，测出来就是原始位置
  const target = Math.min(max, Math.max(0, el.offsetTop - anchor + el.clientHeight / 2));
  soarApplyScroll(box, target);
}

/** 用户滚轮 / 手指拖动歌词：直接写位移，3 秒内不自动跟随；期间取消模糊便于阅读/点选。 */
function soarManualScroll(box, dy) {
  const track = soarTrack(box);
  if (!track) return;
  const max = soarScrollMax(box);
  const y = Math.min(max, Math.max(0, soarScrollY + dy / layoutScale()));
  // 拖动期间临时关掉行过渡（松手后恢复），保证 1:1 跟手
  box.classList.add('is-scrolling');
  clearTimeout(soarScrollTimer);
  soarScrollTimer = setTimeout(() => box.classList.remove('is-scrolling'), 180);
  soarApplyScroll(box, y);
  userScrollUntil = Date.now() + 3000;
  box.classList.add('is-manual');
  clearTimeout(soarManualTimer);
  soarManualTimer = setTimeout(() => box.classList.remove('is-manual'), 3200);
}

function bindMobileSwipePager(ov, bodyEl) {
  const leftEl = bodyEl.querySelector('.pl-left');
  const dotsEl = bodyEl.querySelector('#plPagerDots');
  const ctrlEl = bodyEl.querySelector('.pl-ctrl');
  const syncDockHeight = () => {
    if (!bodyEl.isConnected || !leftEl) return;
    if (window.innerWidth >= 600 || getComputedStyle(leftEl).display === 'contents') {
      bodyEl.style.removeProperty('--pl-dock-h');
      return;
    }
    const anchor = dotsEl && getComputedStyle(dotsEl).display !== 'none' ? dotsEl : ctrlEl;
    if (!anchor) return;
    const dockH = Math.max(0, Math.round(layoutRect(bodyEl).bottom - layoutRect(anchor).top));
    if (dockH > 0) bodyEl.style.setProperty('--pl-dock-h', dockH + 'px');
  };
  requestAnimationFrame(syncDockHeight);
  let ro = null;
  if (typeof ResizeObserver !== 'undefined' && leftEl) {
    ro = new ResizeObserver(syncDockHeight);
    ro.observe(bodyEl);
    if (ctrlEl) ro.observe(ctrlEl);
  }
  window.addEventListener('resize', syncDockHeight);

  let active = false, locked = '', startX = 0, startY = 0, lastX = 0, lastT = 0, vx = 0, base = 0, stageW = 320;
  const reset = () => { active = false; locked = ''; vx = 0; };
  const onTouchStart = e => {
    if (window.innerWidth >= 600 || !e.touches || e.touches.length !== 1) return reset();
    if (e.target.closest('.pl-seekbar, input, .pl-ctrl, .pl-transport, .pl-top, .pl-lyric-tools, .pl-pager-dots, button, a')) return reset();
    const t = e.touches[0];
    active = true; locked = '';
    startX = lastX = t.clientX; startY = t.clientY;
    lastT = Date.now(); vx = 0;
    base = playerView === 'lyric' ? 1 : 0;
    stageW = Math.max(180, layoutRect(bodyEl).width || window.innerWidth);
  };
  const onTouchMove = e => {
    if (!active || !e.touches || e.touches.length !== 1) return;
    const t = e.touches[0];
    const dx = t.clientX - startX;
    const dy = t.clientY - startY;
    if (!locked) {
      if (Math.abs(dx) < 10 && Math.abs(dy) < 10) return;
      if (Math.abs(dy) > Math.abs(dx) * 1.1) { locked = 'vertical'; reset(); return; }
      locked = 'horizontal';
      syncDockHeight();
      clearTimeout(playerSettleTimer);
      bodyEl.classList.remove('is-settling');
      bodyEl.classList.add('is-swiping');
      if (player.isPlaying()) startVisuals();
      if (base === 0) {
        requestAnimationFrame(() => {
          layoutLyricPads();
          userScrollUntil = 0;
          curLyricIdx = -1;
          syncLyric(true);
        });
      }
    }
    if (locked === 'horizontal') {
      e.preventDefault();
      const now = Date.now();
      const dt = now - lastT;
      if (dt > 0) vx = (t.clientX - lastX) / dt;
      lastX = t.clientX; lastT = now;
      const raw = base - dx / stageW;
      const p = raw < 0 ? raw * 0.25 : raw > 1 ? 1 + (raw - 1) * 0.25 : raw;
      bodyEl.style.setProperty('--pl-swipe-p', String(p));
    }
  };
  const onTouchEnd = e => {
    if (!active) return;
    const wasHorizontal = locked === 'horizontal';
    const endX = (e.changedTouches && e.changedTouches[0] ? e.changedTouches[0].clientX : lastX);
    const dx = endX - startX;
    const endV = vx;
    reset();
    if (!wasHorizontal) return;
    bodyEl.classList.remove('is-swiping');
    playerSwipeSuppressClickUntil = Date.now() + 320;
    const target = base === 0
      ? (dx < -stageW * 0.22 || endV < -0.35 ? 'lyric' : 'cover')
      : (dx > stageW * 0.22 || endV > 0.35 ? 'cover' : 'lyric');
    animatePlayerView(target);
  };

  bodyEl.addEventListener('touchstart', onTouchStart, { passive: true });
  bodyEl.addEventListener('touchmove', onTouchMove, { passive: false });
  bodyEl.addEventListener('touchend', onTouchEnd, { passive: true });
  bodyEl.addEventListener('touchcancel', onTouchEnd, { passive: true });
  return () => {
    window.removeEventListener('resize', syncDockHeight);
    ro?.disconnect();
    bodyEl.removeEventListener('touchstart', onTouchStart);
    bodyEl.removeEventListener('touchmove', onTouchMove);
    bodyEl.removeEventListener('touchend', onTouchEnd);
    bodyEl.removeEventListener('touchcancel', onTouchEnd);
  };
}

function bindSoaringBirdSwipe(ov) {
  const lp = ov.querySelector('.lp');
  if (!lp) return null;
  let active = false, locked = '', startX = 0, startY = 0, lastX = 0, lastT = 0, vx = 0;
  const reset = () => { active = false; locked = ''; vx = 0; };
  const onTouchStart = e => {
    if (window.innerWidth > 680 || !e.touches || e.touches.length !== 1) return reset();
    if (e.target.closest('.lp-scrubber, .lp-volume, .lp-controls, .lp-menu, input, button')) return reset();
    const t = e.touches[0];
    active = true; locked = ''; startX = lastX = t.clientX; startY = t.clientY; lastT = Date.now(); vx = 0;
  };
  const onTouchMove = e => {
    if (!active || !e.touches || e.touches.length !== 1) return;
    const t = e.touches[0];
    const dx = t.clientX - startX, dy = t.clientY - startY;
    if (!locked) {
      if (Math.abs(dx) < 12 && Math.abs(dy) < 12) return;
      if (Math.abs(dy) > Math.abs(dx) * 1.1) { reset(); return; }
      locked = 'horizontal';
    }
    const now = Date.now();
    if (now > lastT) vx = (t.clientX - lastX) / (now - lastT);
    lastX = t.clientX; lastT = now;
  };
  const onTouchEnd = e => {
    if (!active) return;
    const wasH = locked === 'horizontal';
    const endX = (e.changedTouches && e.changedTouches[0] ? e.changedTouches[0].clientX : lastX);
    const dx = endX - startX, endV = vx;
    reset();
    if (!wasH) return;
    const inLyrics = lp.classList.contains('lp-mobile-lyrics');
    if (!inLyrics && (dx < -56 || endV < -0.35)) ov.querySelector('#plLyricView')?.click();
    else if (inLyrics && (dx > 56 || endV > 0.35)) ov.querySelector('#plLyricView')?.click();
  };
  lp.addEventListener('touchstart', onTouchStart, { passive: true });
  lp.addEventListener('touchmove', onTouchMove, { passive: true });
  lp.addEventListener('touchend', onTouchEnd, { passive: true });
  lp.addEventListener('touchcancel', onTouchEnd, { passive: true });
  return () => {
    lp.removeEventListener('touchstart', onTouchStart);
    lp.removeEventListener('touchmove', onTouchMove);
    lp.removeEventListener('touchend', onTouchEnd);
    lp.removeEventListener('touchcancel', onTouchEnd);
  };
}

function setPlayerBackdrop(pic) {
  applyPlayerBackground(pic);
  const target = glow;
  if (!pic) {
    lastDesktopPalette = null;
    target?.palette(null);
    return;
  }
  coverColors(pic, { fallback: false }).then(colors => {
    if (pic === (player.meta?.pic || '')) {
      lastDesktopPalette = colors ? { primary: colors.primary, secondary: colors.accent || colors.primary } : null;
      if (target === glow) target?.palette(colors);
      pushDesktopLyric(undefined, false, true);
    }
  });
}

async function openFull() {
  const ov = overlay();
  const m = player.meta;
  if (!m) return;
  const st = getStatus(m.ncm_id);
  clearTimeout(closeTimer);
  ov.classList.remove('closing');
  ov.hidden = false;
  document.body.classList.add('player-open');
  // 翱翔鸟Music 使用独立的 Apple Music 歌词页布局。
  const sb = isSoaringBirdTheme();
  const backdrop = `<div class="pl-background" id="plBg" aria-hidden="true"><div class="pl-ambient"></div><canvas class="pl-glow" id="plGlow"></canvas></div>`;
  ov.classList.toggle('pl-background-paused', !playerVisualsVisible() || !player.isPlaying());
  syncGlowClass();
  const qualityNow = visibleQuality();
  const modeNow = PLAY_MODES.find(x => x.key === player.playMode);
  const heartNow = player.heartMode && player.heartEligible(player.meta);
  const modeLabelNow = heartNow ? '心动' : modeNow.label;
  const modeTitleNow = heartNow ? '心动模式：长按关闭，点击退出到顺序播放' : `${modeNow.label}：点击切换播放顺序，长按开关心动模式`;
  const plAi = `<span class="pl-ai-btn" id="plAskAi" title="问 CurrentMusicAI"><span class="pl-ai-ava">${playerIcon('sparkles')}</span><b>问AI</b></span>`;
  const plActions = `${plAi}${castIconHTML()}<span class="pl-btn" id="plMore" title="更多（歌词/背景/下载）">${playerIcon('moreVertical')}</span>`;
  const plCtrlIcons = `
            <button type="button" class="pl-btn ${st.liked ? 'on' : ''}" id="plLike" title="选择收录到哪个我喜欢">${playerIcon(st.liked ? 'heartFilled' : 'heart')}<i class="cm-ncmdot" id="plNcmBadge" hidden></i><span class="pl-caption" id="plLikeCaption">喜欢</span></button>
            <button type="button" class="pl-btn" id="plAdd">${playerIcon('listPlus')}<span class="pl-caption">加歌单</span></button>
            <button type="button" class="pl-btn" id="plComments" title="评论区">${playerIcon('messageCircle')}<span class="pl-caption" id="plCommentsCaption">评论</span></button>
            <button type="button" class="pl-btn ${(heartNow || player.playMode !== 'order') ? 'on' : ''}" id="plMode" title="${modeTitleNow}" aria-label="${modeTitleNow}" aria-pressed="${heartNow}">${playerIcon(heartNow ? 'sparkles' : modeNow.plIcon)}<span class="pl-caption">${modeLabelNow}</span></button>
            <button type="button" class="pl-btn" id="plQueue" title="当前播放列表">${playerIcon('listMusic')}<span class="pl-caption">队列</span></button>`;
  const plStall = `<div class="pl-stall" id="plStall" hidden>
              <mdui-circular-progress style="width:13px;height:13px"></mdui-circular-progress>
              <span id="plStallText">缓冲中…</span>
            </div>`;

  // 翱翔鸟Music：1:1 复刻参考项目 NowPlaying 的 lp-* 结构。
  // 参考页只有「封面 / 元信息 / 进度+音质 / 走带 / 音量 / 歌词」；
  // 其余功能（喜欢、歌单、评论、播放模式、心动、队列、AI、投屏、更多）折叠进右上角汉堡菜单。
  const sbMenu = `
    <button type="button" class="lp-menu__item" id="plLike"><span>喜欢</span><em id="plLikeMenuCount"></em><span class="lp-menu__ic">${playerIcon(st.liked ? 'heartFilled' : 'heart')}</span><i class="cm-ncmdot" id="plNcmBadge" hidden></i></button>
    <button type="button" class="lp-menu__item" id="plAdd"><span>加入歌单</span><span class="lp-menu__ic">${playerIcon('listPlus')}</span></button>
    <button type="button" class="lp-menu__item" id="plComments"><span>评论</span><em id="plCommentsMenuCount"></em><span class="lp-menu__ic">${playerIcon('messageCircle')}</span></button>
    <button type="button" class="lp-menu__item ${(heartNow || player.playMode !== 'order') ? 'is-on' : ''}" id="plMode" aria-label="${modeTitleNow}" aria-pressed="${heartNow}"><span class="pl-mode-title">${heartNow ? '心动模式' : '播放模式'}</span><em>${heartNow ? '已开启' : modeNow.label}</em><span class="lp-menu__ic">${playerIcon(heartNow ? 'sparkles' : modeNow.plIcon)}</span></button>
    <button type="button" class="lp-menu__item" id="plQueue"><span>播放队列</span><span class="lp-menu__ic">${playerIcon('listMusic')}</span></button>
    <button type="button" class="lp-menu__item" id="plAskAi"><span>问 AI</span><span class="lp-menu__ic pl-ai-ava">${playerIcon('sparkles')}</span></button>
    <div class="lp-menu__row" id="plCastSlot"><span>投屏</span>${castIconHTML()}</div>
    <button type="button" class="lp-menu__item" id="plMore"><span>更多设置</span><span class="lp-menu__ic">${playerIcon('moreHorizontal')}</span></button>`;

  ov.innerHTML = sb ? `
    <div class="lp" role="dialog" aria-label="正在播放">
      ${backdrop}

      <button type="button" class="lp-close" id="plClose" aria-label="收起">
        ${playerIcon('chevronDown')}
      </button>

      <button type="button" class="lp-trans ${lyricMode !== 'orig' ? 'is-on' : ''}" id="plTrans" title="歌词翻译开关" aria-label="歌词翻译开关">
        ${SB_ICON.translate}
      </button>
      <!-- 手机端：封面/歌词切换（Apple Music 同款逻辑，桌面隐藏） -->
      <button type="button" class="lp-lyricview" id="plLyricView" aria-label="歌词">
        ${playerIcon('lyrics')}
      </button>

      <div class="lp-grid">
        <div class="lp-left">
          <div class="lp-artwork" id="plCoverWrap">
            <span class="lp-artwork__glow" aria-hidden="true">${m.pic ? `<img src="${esc(m.pic)}" alt="">` : ''}</span>
            <img id="plCover" src="${esc(m.pic)}" onerror="this.style.visibility='hidden'">
          </div>

          <div class="lp-meta">
            <div class="lp-meta__text">
              <h2 class="pl-name">${esc(m.name)}</h2>
              <p class="pl-artist" id="plArtist">${artistLineHTML(m)}</p>
              <div class="lp-stats" id="plStats" hidden></div>
            </div>
            <button type="button" class="lp-menu-btn lp-star-btn${st.liked ? ' is-on' : ''}" id="plStar" aria-label="收藏" title="收藏">${st.liked ? SB_ICON.starFill : SB_ICON.star}</button>
            <button type="button" class="lp-menu-btn" id="plMenuBtn" aria-label="更多操作" aria-haspopup="menu" aria-expanded="false">${SB_ICON.more}</button>
            <div class="lp-menu" id="plMenu" role="menu" hidden>${sbMenu}</div>
          </div>

          <div class="lp-scrubber">
            <div class="pl-seekbar" id="plSeekbar"></div>
            <div class="lp-scrubber__times">
              <span id="plCur">0:00</span>
              <div class="lp-quality">
                <button type="button" class="lp-quality__chip" id="plQuality" title="播放音质">
                  <span class="lp-quality__ico">${playerIcon('audioLines')}</span>
                  <span class="lp-quality__label">${esc(qualityNow)}</span>
                </button>
              </div>
              <span id="plDur">−0:00</span>
            </div>
            <div class="lp-scrubber__stall">${plStall}</div>
          </div>

          <div class="lp-controls">
            <button type="button" class="lp-ctl lp-ctl--side ${player.playMode === 'shuffle' ? 'is-on' : ''}" id="plShuffle" aria-label="随机播放">${SB_ICON.shuffle}</button>
            <button type="button" class="lp-ctl" id="plPrev" aria-label="上一首">${PLAYER_ICONS.prev}</button>
            <button type="button" class="lp-ctl lp-ctl--play" id="plPlay" aria-label="播放/暂停">${amPlayIcon()}</button>
            <button type="button" class="lp-ctl" id="plNext" aria-label="下一首">${PLAYER_ICONS.next}</button>
            <button type="button" class="lp-ctl lp-ctl--side ${player.playMode === 'one' ? 'is-on' : ''}" id="plRepeat" aria-label="单曲循环">${SB_ICON.repeat}</button>
          </div>

          <div class="lp-volume">
            <span class="lp-volume__icon" aria-hidden="true">${SB_ICON.speaker}</span>
            <input type="range" id="plVolume" min="0" max="1" step="0.01" value="${savedVolume() ?? player.audio.volume}" aria-label="音量">
          </div>
        </div>

        <div class="lp-right">
          <div class="pl-source" id="plLyricSource" hidden></div>
          <div class="lp-lyrics" id="plLyric"></div>
        </div>
      </div>
    </div>` : `
    ${backdrop}
    <div class="pl-page">
      <div class="pl-top">
        <span class="pl-btn" id="plClose">${playerIcon('chevronDown')}</span>
        <div class="pl-quality" id="plQuality">${qualityNow}</div>
        <span class="pl-topact">
          ${plActions}
        </span>
      </div>
      <div class="pl-body view-${playerView}" style="--pl-swipe-p:${playerView === 'lyric' ? 1 : 0}">
        <div class="pl-left">
          <div class="pl-cover-pane" id="plCoverPane">
            <div class="pl-cover-wrap" id="plCoverWrap" title="点击或左滑查看歌词">
              <img id="plCover" src="${esc(m.pic)}" onerror="this.style.visibility='hidden'">
            </div>
            <div class="pl-info">
              <div class="pl-name" title="${esc(m.name)}">${esc(m.name)}</div>
              <div class="pl-artist" id="plArtist">${artistLineHTML(m)}</div>
              <div class="pl-stats" id="plStats"></div>
            </div>
          </div>
          <div class="pl-pager-dots" id="plPagerDots" role="tablist" aria-label="播放页视图">
            <button type="button" class="pl-pager-dot ${playerView === 'cover' ? 'is-active' : ''}" data-view="cover" role="tab" aria-selected="${playerView === 'cover'}" aria-label="封面"></button>
            <button type="button" class="pl-pager-dot ${playerView === 'lyric' ? 'is-active' : ''}" data-view="lyric" role="tab" aria-selected="${playerView === 'lyric'}" aria-label="歌词"></button>
          </div>
          <div class="pl-ctrl">${plCtrlIcons}</div>
          <div class="pl-progress-stack">
            <div class="pl-seekbar" id="plSeekbar"></div>
            <div class="pl-seek-times">
              <span id="plCur">0:00</span>
              <span id="plDur">−0:00</span>
            </div>
            ${plStall}
          </div>
          <div class="pl-transport">
            <span class="pl-btn big" id="plPrev" title="上一首">${PLAYER_ICONS.prev}</span>
            <span class="pl-btn huge" id="plPlay" title="播放/暂停">${amPlayIcon()}</span>
            <span class="pl-btn big" id="plNext" title="下一首">${PLAYER_ICONS.next}</span>
          </div>
        </div>
        <div class="pl-right">
          <div class="pl-lyric-head" id="plLyricHead" title="点击或右滑返回封面">
            <img class="pl-lyric-head-cover" id="plLyricCover" src="${esc(m.pic)}" alt="" onerror="this.style.visibility='hidden'">
            <div class="pl-lyric-head-text">
              <div class="pl-lyric-head-name">${esc(m.name)}</div>
              <div class="pl-lyric-head-artist">${artistLineHTML(m)}</div>
            </div>
          </div>
          <div class="pl-source" id="plLyricSource" hidden></div>
          <div class="pl-lyric" id="plLyric"></div>
        </div>
      </div>
    </div>`;

  ov.querySelector('#plClose').onclick = closeFull;
  syncProviderControls(ov);
  const reveal = document.createElement('button');
  reveal.type = 'button';
  reveal.id = 'plShowControls';
  reveal.className = 'cm-show-lyric-controls';
  reveal.textContent = '显示播放控制';
  reveal.hidden = true;
  reveal.onclick = () => {
    showLyricControls();
    ov.querySelector('#plClose')?.focus();
  };
  ov.appendChild(reveal);
  ov.onpointerdown = event => { if (event.target !== reveal) showLyricControls(); };
  ov.onkeydown = event => { if (event.target !== reveal) showLyricControls(); };
  showLyricControls();
  const askAi = ov.querySelector('#plAskAi');
  if (askAi) {
    askAi.onclick = () => openAskAI(player.meta);
    ensureAiBot().then(bot => {
      const ava = askAi.querySelector('.pl-ai-ava');
      if (bot && ava) ava.outerHTML = `<span class="pl-ai-ava">${avatarHTML(bot, 22)}</span>`;
    });
  }
  bindArtistLinks(ov);

  // 翱翔鸟Music：右上角 Apple 扁平风汉堡菜单（多余功能折叠于此）
  const menuBtn = ov.querySelector('#plMenuBtn');
  const menu = ov.querySelector('#plMenu');
  if (menuBtn && menu) {
    const onDoc = e => {
      if (menu.hidden) return;
      if (e.target.closest('#plMenu') || e.target.closest('#plMenuBtn')) return;
      setMenu(false);
    };
    const onKey = e => { if (e.key === 'Escape') setMenu(false); };
    function setMenu(open) {
      menu.hidden = !open;
      menuBtn.classList.toggle('is-open', open);
      menuBtn.setAttribute('aria-expanded', String(open));
      if (open) {
        // 菜单改成 position:fixed 后由这里定位：跟随三点按钮右缘，下方放不下就向上弹出，
        // 这样窄屏/矮窗口也不会被 .lp 的 overflow:hidden 裁掉。
        const r = layoutRect(menuBtn);
        const width = window.innerWidth / layoutScale();
        const height = window.innerHeight / layoutScale();
        const mw = Math.min(236, width - 24);
        menu.style.width = mw + 'px';
        const mh = Math.min(menu.scrollHeight || 360, height - 24);
        let top = r.bottom + 8;
        if (top + mh > height - 12) top = Math.max(12, r.top - mh - 8);
        menu.style.top = top + 'px';
        menu.style.left = 'auto';
        menu.style.right = Math.max(12, width - r.right) + 'px';
        document.addEventListener('pointerdown', onDoc, true);
        document.addEventListener('keydown', onKey);
      } else {
        document.removeEventListener('pointerdown', onDoc, true);
        document.removeEventListener('keydown', onKey);
      }
    }
    menuBtn.onclick = e => { e.stopPropagation(); setMenu(menu.hidden); };
    menu.addEventListener('click', e => {
      if (e.target.closest('.lp-menu__item')) setTimeout(() => setMenu(false), 0);
    });
    ov.__cmSbMenuClose = () => setMenu(false);
  }
  // 参考页右上角的「翻译」开关：双语 ↔ 原文
  const transBtn = ov.querySelector('#plTrans');
  if (transBtn) {
    transBtn.onclick = () => {
      lyricMode = lyricMode === 'orig' ? (localStorage.getItem('cm.lyricModePrev') || 'bi') : 'orig';
      if (lyricMode === 'orig') localStorage.setItem('cm.lyricModePrev', transBtn.dataset.prev || 'bi');
      else localStorage.setItem('cm.lyricModePrev', lyricMode);
      try { localStorage.setItem('cm.lyricMode', lyricMode); } catch { /* 隐私模式 */ }
      transBtn.classList.toggle('is-on', lyricMode !== 'orig');
      curLyricIdx = -1;
      renderLyric();
      syncLyric();
    };
    transBtn.dataset.prev = lyricMode !== 'orig' ? lyricMode : 'bi';
  }
  // 参考页的随机 / 单曲循环按钮（与汉堡菜单里的「播放模式」同源）
  const shuffleBtn = ov.querySelector('#plShuffle');
  const repeatBtn = ov.querySelector('#plRepeat');
  const syncModeBtns = () => {
    const pm = PLAY_MODES.find(x => x.key === player.playMode) || PLAY_MODES[0];
    const heart = player.heartMode && player.heartEligible(player.meta);
    if (shuffleBtn) shuffleBtn.classList.toggle('is-on', player.playMode === 'shuffle' && !heart);
    if (repeatBtn) repeatBtn.classList.toggle('is-on', player.playMode === 'one' && !heart);
    const mb = ov.querySelector('#plMode');
    if (!mb) return;
    mb.classList.toggle('on', heart || pm.key !== 'order');
    mb.classList.toggle('is-on', heart || pm.key !== 'order');
    mb.setAttribute('aria-pressed', String(heart));
    const title = heart ? '心动模式：长按关闭，点击退出到顺序播放' : `${pm.label}：点击切换播放顺序，长按开关心动模式`;
    mb.title = title;
    mb.setAttribute('aria-label', title);
    setPlayerIcon(mb, heart ? 'sparkles' : pm.plIcon);
    const cap = mb.querySelector('.pl-caption');
    if (cap) cap.textContent = heart ? '心动' : pm.label;
    const em = mb.querySelector('em');
    if (em) em.textContent = heart ? '已开启' : pm.label;
    const modeTitle = mb.querySelector('.pl-mode-title');
    if (modeTitle) modeTitle.textContent = heart ? '心动模式' : '播放模式';
    injectSlot(mb, heart ? 'sparkles' : pm.aimoIcon);
  };
  syncModeControls = syncModeBtns;
  if (shuffleBtn) shuffleBtn.onclick = () => {
    player.choosePlayMode(player.playMode === 'shuffle' ? 'list' : 'shuffle');
    syncModeBtns(); toast(PLAY_MODES.find(x => x.key === player.playMode).label);
  };
  if (repeatBtn) repeatBtn.onclick = () => {
    player.choosePlayMode(player.playMode === 'one' ? 'list' : 'one');
    syncModeBtns(); toast(PLAY_MODES.find(x => x.key === player.playMode).label);
  };
  // 音量（参考页底部一条 4px 细线）
  const vol = ov.querySelector('#plVolume');
  if (vol) {
    const paintVol = () => vol.style.setProperty('--vol', (Number(vol.value) * 100) + '%');
    paintVol();
    vol.addEventListener('input', () => {
      const v = Number(vol.value);
      paintVol();
      try { localStorage.setItem('cm.volume', String(v)); } catch { /* 隐私模式 */ }
      const a = player.audio;
      if (a) { try { a.volume = v; } catch { /* iOS 只读 */ } }
    });
    vol.addEventListener('click', e => e.stopPropagation());
  }

  // 窄屏：滑动或点击封面/周围空白 ↔ 整屏歌词 双视图切换（≥600px 双栏不参与）
  const bodyEl = ov.querySelector('.pl-body');
  if (playerSwipeCleanup) { playerSwipeCleanup(); playerSwipeCleanup = null; }
  if (!sb && bodyEl) {
    bodyEl.addEventListener('click', e => {
      if (Date.now() < playerSwipeSuppressClickUntil) return;
      if (window.matchMedia('(min-width: 600px)').matches) return;
      if (e.target.closest('.pl-ctrl, .pl-progress-stack, .pl-transport, .pl-pager-dots')) return;
      if (e.target.closest('.pl-lyric-line, .pl-artist-link')) return;
      animatePlayerView(playerView === 'cover' ? 'lyric' : 'cover');
    });
    ov.querySelectorAll('#plPagerDots .pl-pager-dot').forEach(dot => {
      dot.onclick = e => {
        e.stopPropagation();
        if (dot.dataset.view) animatePlayerView(dot.dataset.view);
      };
    });
    playerSwipeCleanup = bindMobileSwipePager(ov, bodyEl);
  } else if (sb) {
    playerSwipeCleanup = bindSoaringBirdSwipe(ov);
  }

  ov.querySelector('#plPlay').onclick = () => player.toggle();
  ov.querySelector('#plPrev').onclick = () => player.prev();
  ov.querySelector('#plNext').onclick = () => player.next();
  const modeBtn = ov.querySelector('#plMode');
  injectSlot(modeBtn, heartNow ? 'sparkles' : modeNow.aimoIcon);
  let modeHold = 0, modeHoldLong = false, modeHoldX = 0, modeHoldY = 0;
  const cancelModeHold = () => { if (modeHold) clearTimeout(modeHold); modeHold = 0; };
  const longPressHeart = async () => {
    modeHold = 0; modeHoldLong = true;
    await player.toggleHeart();
    syncModeBtns();
  };
  modeBtn.addEventListener('pointerdown', e => {
    if (e.pointerType === 'mouse' && e.button !== 0) return;
    cancelModeHold(); modeHoldLong = false;
    modeHoldX = e.clientX; modeHoldY = e.clientY;
    modeHold = setTimeout(longPressHeart, 520);
  });
  modeBtn.addEventListener('pointermove', e => {
    if (modeHold && Math.hypot(e.clientX - modeHoldX, e.clientY - modeHoldY) > 8) cancelModeHold();
  });
  const cancelLongPress = () => { cancelModeHold(); };
  modeBtn.addEventListener('pointerup', cancelLongPress);
  modeBtn.addEventListener('pointercancel', cancelLongPress);
  modeBtn.addEventListener('pointerleave', cancelLongPress);
  modeBtn.addEventListener('contextmenu', e => { e.preventDefault(); cancelModeHold(); if (player.heartMode || player.heartEligible(player.meta)) player.toggleHeart().then(syncModeBtns); });
  modeBtn.addEventListener('keydown', e => {
    if (e.key === 'ContextMenu' || (e.shiftKey && e.key === 'F10')) {
      e.preventDefault(); if (player.heartMode || player.heartEligible(player.meta)) player.toggleHeart().then(syncModeBtns);
    }
  });
  modeBtn.addEventListener('click', e => {
    if (modeHoldLong) { e.preventDefault(); e.stopPropagation(); modeHoldLong = false; return; }
    player.cyclePlayMode();
    syncModeBtns();
  });
  syncModeBtns();
  ov.querySelector('#plQueue').onclick = openQueue;
  if (fullProgress) fullProgress.destroy();
  fullProgress = createPlayerProgress(ov.querySelector('#plSeekbar'), player,
    ov.querySelector('#plCur'), ov.querySelector('#plDur'));
  glow?.destroy();
  glow = createPlayerGlow(ov.querySelector('#plGlow'), wave, () => {
    if (player.isPlaying()) startVisuals();
  });
  ov.querySelector('#plQuality').onclick = qualityMenu;
  ov.querySelector('#plMore').onclick = openMoreDrawer;
  const castBtn = ov.querySelector('#plCast');
  const castSlot = ov.querySelector('#plCastSlot');
  if (castSlot) castSlot.onclick = () => openCastDialog();
  else if (castBtn) castBtn.onclick = () => openCastDialog();
  setPlayerBackdrop(m.pic || '');
  applyDynamicScheme();
  ov.querySelector('#plComments').onclick = () => openComments(player.meta);
  const likeBtn = ov.querySelector('#plLike');
  injectSlot(likeBtn, st.liked ? 'heartFilled' : 'heart');
  likeBtn.onclick = async () => {
    await toggleLikeDefault(player.meta, () => syncPlayerLike(player.meta));
  };
  // 汉堡菜单左侧的五角星：复用「喜欢」逻辑，状态由 syncPlayerLike 同步
  const star = ov.querySelector('#plStar');
  if (star) star.onclick = () => ov.querySelector('#plLike').click();
  // 手机端封面/歌词切换：进入歌词视图后重新居中当前行
  const lyricViewBtn = ov.querySelector('#plLyricView');
  if (lyricViewBtn) lyricViewBtn.onclick = () => {
    const lp = ov.querySelector('.lp');
    if (!lp) return;
    lp.classList.toggle('lp-mobile-lyrics');
    showLyricControls();
    if (lp.classList.contains('lp-mobile-lyrics')) {
      requestAnimationFrame(() => {
        const box = ov.querySelector('#plLyric');
        const cur = ov.querySelector('.lp-lyric.is-active');
        if (box && cur) lpScrollToArtwork(box, cur);
      });
    }
  };
  ov.querySelector('#plAdd').onclick = () => addToPlaylist([player.meta]);

  loadLyric();
  loadStats();
  startVisuals();
  syncPlayerLike(m);
  syncStallNotice();
}

let statsRevision = 0;
const isExternalTrack = m => !m || isQqSong(m) || isKugouSong(m) || isBilibiliSong(m);

function applyLikeCountUI(count, m = player.meta) {
  const show = !isExternalTrack(m) && count > 0;
  const text = show ? fmtCompactCount(count) : '';
  const caption = document.getElementById('plLikeCaption');
  if (caption) {
    caption.textContent = show ? text : '喜欢';
    caption.classList.toggle('is-stat', show);
  }
  const menuCount = document.getElementById('plLikeMenuCount');
  if (menuCount) menuCount.textContent = text;
  const statNode = document.getElementById('plLikeStat');
  if (statNode) statNode.textContent = `${text || '0'} 红心`;
  const star = document.getElementById('plStar');
  if (star) {
    const liked = star.classList.contains('is-on');
    const base = liked ? '已收藏' : '收藏';
    star.title = show ? `${base} · ${text} 红心` : base;
  }
}

function applyCommentCountUI(total, topLiked = 0) {
  const show = total != null && total > 0;
  const text = show ? fmtCompactCount(total) : '';
  const caption = document.getElementById('plCommentsCaption');
  if (caption) {
    caption.textContent = show ? text : '评论';
    caption.classList.toggle('is-stat', show);
  }
  const menuCount = document.getElementById('plCommentsMenuCount');
  if (menuCount) menuCount.textContent = text;
  const btn = document.getElementById('plComments');
  if (btn) {
    btn.title = show
      ? (topLiked > 0 ? `评论区（${fmtCount(total)} 条评论 · 热评最高 ${fmtCompactCount(topLiked)} 赞）` : `评论区（${fmtCount(total)} 条评论）`)
      : '评论区';
  }
}

async function loadStats() {
  const revision = ++statsRevision;
  const m = player.meta;
  const el = document.getElementById('plStats');
  if (el) {
    el.classList.remove('is-ready');
    el.innerHTML = '';
    if (el.classList.contains('lp-stats')) el.hidden = true;
  }
  if (isExternalTrack(m)) {
    applyLikeCountUI(0, m);
    applyCommentCountUI(null, 0);
    return;
  }
  const cachedStatus = getStatus(m.ncm_id);
  applyLikeCountUI(cachedStatus.count || 0, m);
  applyCommentCountUI(null, 0);

  const [detailRes, ccRes, statusRes] = await Promise.allSettled([
    api.songDetail([m.ncm_id]),
    api.commentCount(m.ncm_id),
    ensureStatus(m.ncm_id),
  ]);
  if (revision !== statsRevision || !player.meta || player.meta.ncm_id !== m.ncm_id) return;

  const detailSongs = detailRes.status === 'fulfilled' ? detailRes.value?.songs : null;
  const pop = (detailSongs && detailSongs[0]?.pop) || m.pop || 0;
  const cc = ccRes.status === 'fulfilled' ? ccRes.value : null;
  const comments = cc && cc.total != null ? Number(cc.total) : null;
  const topLiked = cc?.topLiked || 0;
  const st = statusRes.status === 'fulfilled' ? statusRes.value : cachedStatus;
  const count = st?.count || 0;
  const playCount = st?.playCount || 0;

  applyLikeCountUI(count, m);
  applyCommentCountUI(comments, topLiked);

  const target = document.getElementById('plStats');
  if (!target) return;
  const sep = '<span class="pl-stat-sep" aria-hidden="true">·</span>';
  const items = target.classList.contains('lp-stats')
    ? [
        count > 0 ? `<span class="pl-stat-item" id="plLikeStat" title="网易云红心 ${fmtCount(count)}">${fmtCompactCount(count)} 红心</span>` : '',
        comments > 0 ? `<button type="button" class="pl-stat-item pl-stat-link" id="plCmtStat" title="打开评论区（${fmtCount(comments)} 条）">${fmtCompactCount(comments)} 评论</button>` : '',
        playCount > 0 ? `<span class="pl-stat-item" title="站内累计播放 ${playCount} 次">${fmtCompactCount(playCount)} 播放</span>` : '',
        pop > 0 ? `<span class="pl-stat-item" title="网易云歌曲热度 ${pop}/100">热度 ${pop}</span>` : '',
      ].filter(Boolean)
    : [
        playCount > 0 ? `<span class="pl-stat-item" title="站内累计播放 ${playCount} 次">${playerIcon('headphones')}<span>${fmtCompactCount(playCount)} 播放</span></span>` : '',
        pop > 0 ? `<span class="pl-stat-item" title="网易云歌曲热度 ${pop}/100">${playerIcon('flame')}<span>热度 ${pop}</span></span>` : '',
        topLiked > 0 ? `<button type="button" class="pl-stat-item pl-stat-link" id="plTopLikeStat" title="打开评论区查看高赞热评">${playerIcon('thumbUp')}<span>热评 ${fmtCompactCount(topLiked)} 赞</span></button>` : '',
      ].filter(Boolean);

  target.innerHTML = items.join(sep);
  if (target.classList.contains('lp-stats')) target.hidden = !items.length;
  target.classList.toggle('is-ready', items.length > 0);
  target.querySelector('#plCmtStat')?.addEventListener('click', () => openComments(player.meta));
  target.querySelector('#plTopLikeStat')?.addEventListener('click', () => openComments(player.meta));
}

function closeFull() {
  const ov = overlay();
  if (ov.hidden) return;
  clearTimeout(lyricIdleTimeout);
  ov.classList.remove('cm-lyric-idle');
  if (fullProgress) { fullProgress.destroy(); fullProgress = null; }
  stopVisuals();
  selectSweep(null, -1);
  glow?.destroy();
  glow = null;
  if (playerSwipeCleanup) { playerSwipeCleanup(); playerSwipeCleanup = null; }
  clearTimeout(playerSettleTimer);
  if (springRaf) { cancelAnimationFrame(springRaf); springRaf = 0; }
  if (soarScrollRaf) { cancelAnimationFrame(soarScrollRaf); soarScrollRaf = 0; }
  if (lpScrollRaf) { cancelAnimationFrame(lpScrollRaf); lpScrollRaf = 0; }
  if (typeof ov.__cmSbMenuClose === 'function') { ov.__cmSbMenuClose(); ov.__cmSbMenuClose = null; }
  ov.classList.add('closing');
  clearTimeout(closeTimer);
  closeTimer = setTimeout(() => {
    ov.hidden = true;
    ov.innerHTML = '';
    ov.classList.remove('closing');
    document.body.classList.remove('player-open');
  }, 240);
}

// ---------- 均衡器 ----------
function openEqDialog() {
  import('./eq.js').then(({ EQ_PRESETS, EQ_BANDS, EQ_GAIN_MAX, eqConfig, setEqConfig, eqActive }) => {
    let cfg = eqConfig();
    const presetChips = () => Object.keys(EQ_PRESETS).map(k =>
      `<mdui-chip data-p="${k}" ${cfg.preset === k ? 'selected' : ''}>${EQ_PRESETS[k].label}</mdui-chip>`).join('');
    const sliders = () => cfg.gains.map((g, i) => `
      <div class="cm-eq-row">
        <span class="cm-eq-label">${EQ_BANDS[i] >= 1000 ? (EQ_BANDS[i] / 1000) + ' kHz' : EQ_BANDS[i] + ' Hz'}</span>
        <input type="range" class="cm-eq-slider" data-i="${i}" aria-label="${EQ_BANDS[i]} Hz 增益" min="${-EQ_GAIN_MAX}" max="${EQ_GAIN_MAX}" step="1" value="${g}">
        <span class="cm-eq-val">${g > 0 ? '+' : ''}${g}dB</span>
      </div>`).join('');
    const diag = mdui.dialog({
      headline: '均衡器',
      body: `<div class="cm-eq">
        <div class="cm-more-chips" id="eqPresets">${presetChips()}</div>
        <div id="eqSliders">${sliders()}</div>
        <div class="cm-more-s" id="eqHint" style="margin-top:8px">${cfg.legacyGains ? '当前保留原有五段设置，调节后应用十段。'
          : eqActive() ? '' : '均衡器在浏览器音频处理可用时生效。'}</div>
      </div>`,
      actions: [{ text: '关闭' }],
    });
    const presets = diag.querySelector('#eqPresets');
    const slidersBox = diag.querySelector('#eqSliders');
    const paint = () => {
      presets.innerHTML = presetChips();
      diag.querySelector('#eqHint').textContent = eqActive() ? '' : '均衡器在浏览器音频处理可用时生效。';
    };
    presets.onclick = event => {
      const key = event.target.closest('[data-p]')?.dataset.p;
      if (!key) return;
      cfg = { preset: key, gains: EQ_PRESETS[key].gains.slice() };
      setEqConfig(cfg);
      slidersBox.innerHTML = sliders();
      paint();
      presets.querySelector(`[data-p="${key}"]`)?.focus();
    };
    slidersBox.oninput = event => {
      const slider = event.target;
      const i = Number(slider.dataset.i), value = Number(slider.value);
      cfg.gains[i] = value;
      cfg.preset = 'custom';
      slider.closest('.cm-eq-row').querySelector('.cm-eq-val').textContent = (value > 0 ? '+' : '') + value + 'dB';
      setEqConfig(cfg);
      paint();
    };
  }).catch(() => toast('均衡器加载失败'));
}

// ---------- 更多抽屉：语言 / 字号 / 渐变背景 / 下载 ----------

function chipsHTML(list, curKey, group) {
  return list.map(it =>
    `<mdui-chip ${it.key === curKey ? 'selected' : ''} data-g="${group}" data-k="${it.key}">${it.label.replace(/^Aa·/, '')}</mdui-chip>`).join('');
}

function openMoreDrawer() {
  dismissToasts();
  const m = player.meta;
  if (!m) return toast('当前没有播放中的歌曲');
  const tier = player.urlInfo ? tierLabel(player.urlInfo.level) : tierLabel(settings.quality);
  const diag = mdui.dialog({
    headline: '更多',
    body: `<div class="cm-more">
      <div class="cm-more-hero">
        ${m.pic ? `<img src="${esc(m.pic)}?param=96y96" alt="">` : `<span class="cm-more-hero-ph">${playerIcon('musicNote')}</span>`}
        <div class="cm-more-hero-t">
          <div class="cm-more-hero-name">${esc(m.name)}</div>
          <div class="cm-more-hero-sub">${esc(m.artists || '')}</div>
        </div>
        <span class="cm-more-hero-q">${esc(tier)}</span>
      </div>
      <div class="cm-more-grid">
        <div class="cm-more-col">
          <section class="cm-more-card">
            <div class="cm-more-h">${playerIcon('subtitles')}歌词显示</div>
            <button type="button" class="cm-more-nav" id="mLyricManager">
              <span class="cm-more-nav-ic">${playerIcon('penLine')}</span>
              <span class="cm-more-t">歌词管理</span>
              ${playerIcon('chevronRight', 'cm-more-chev')}
            </button>
            <div class="cm-more-row">
              <div><div class="cm-more-t">歌词自动择优</div><div class="cm-more-s">QQ 逐字优先，逐行兜底</div><div class="cm-more-s" id="mLyricSource" aria-live="polite"></div></div>
              <mdui-switch id="mAutoLyrics" aria-label="歌词自动择优" ${autoLyrics ? 'checked' : ''}></mdui-switch>
            </div>
            <div class="cm-more-row">
              <div class="cm-more-t">显示歌词来源</div>
              <mdui-switch id="mShowSource" aria-label="显示歌词来源" ${showLyricSource ? 'checked' : ''}></mdui-switch>
            </div>
            <div class="cm-more-field">
              <span class="cm-more-fl">语言</span>
              <div class="cm-more-chips" id="chipsLang">${chipsHTML(LYRIC_MODES, lyricMode, 'lang')}</div>
            </div>
            <div class="cm-more-field">
              <span class="cm-more-fl">字号</span>
              <div class="cm-more-chips" id="chipsSize">${chipsHTML(LYRIC_SIZES, lyricSizeKey, 'size')}</div>
            </div>
          </section>
          <section class="cm-more-card">
            <div class="cm-more-h">${playerIcon('sparkles')}播放增强</div>
            <div class="cm-more-row">
              <div><div class="cm-more-t">逐字歌词</div><div class="cm-more-s">${lyricSweepSupported ? '原文、双语或原文加罗马音模式下，按真实词轴点亮原文' : '当前浏览器不支持逐字动画，已回退为逐行高亮'}</div></div>
              <mdui-switch id="mKara" aria-label="逐字歌词" ${lyricKaraoke ? 'checked' : ''} ${lyricSweepSupported ? '' : 'disabled'}></mdui-switch>
            </div>
            <div class="cm-more-row">
              <div><div class="cm-more-t">逐行歌词估算逐字</div>${lyricSweepSupported ? '' : '<div class="cm-more-s">当前浏览器不支持逐字动画</div>'}</div>
              <mdui-switch id="mEstimatedKara" aria-label="逐行歌词估算逐字" ${estimatedKaraoke ? 'checked' : ''} ${lyricSweepSupported ? '' : 'disabled'}></mdui-switch>
            </div>
            <div class="cm-more-row">
              <div><div class="cm-more-t">歌词页自动隐藏播放控制</div><div class="cm-more-s">手机歌词视图 3 秒无操作后隐藏</div></div>
              <mdui-switch id="mLyricAutoHide" aria-label="歌词页自动隐藏播放控制" ${lyricAutoHide ? 'checked' : ''}></mdui-switch>
            </div>
            <button type="button" class="cm-more-nav" id="mBackground">
              <span class="cm-more-nav-ic">${playerIcon('image')}</span>
              <span><span class="cm-more-t">播放背景</span><span class="cm-more-s">${backgroundLabel()}</span></span>
              ${playerIcon('chevronRight', 'cm-more-chev')}
            </button>
          </section>
        </div>
        <div class="cm-more-col">
          <section class="cm-more-card">
            <div class="cm-more-h">${playerIcon('sliders')}工具</div>
            <button type="button" class="cm-more-nav" id="mSleep">
              <span class="cm-more-nav-ic">${playerIcon('moon')}</span>
              <span class="cm-more-t">定时关闭</span>
              ${playerIcon('chevronRight', 'cm-more-chev')}
            </button>
            ${player.playlist ? `<button type="button" class="cm-more-nav" id="mLocateSong">
              <span class="cm-more-nav-ic">${playerIcon('crosshair')}</span>
              <span class="cm-more-t">在歌单中定位歌曲</span>
              ${playerIcon('chevronRight', 'cm-more-chev')}
            </button>` : ''}
            <button type="button" class="cm-more-nav" id="mEq">
              <span class="cm-more-nav-ic">${playerIcon('audioLines')}</span>
              <span><span class="cm-more-t">均衡器</span><span class="cm-more-s">十段 EQ · 预设与自定义</span></span>
              ${playerIcon('chevronRight', 'cm-more-chev')}
            </button>
            <button type="button" class="cm-more-nav" id="mShare">
              <span class="cm-more-nav-ic">${playerIcon('share')}</span>
              <span><span class="cm-more-t">分享歌曲</span><span class="cm-more-s">分享图 / 链接 / 歌曲信息</span></span>
              ${playerIcon('chevronRight', 'cm-more-chev')}
            </button>
          </section>
          <section class="cm-more-card">
            <div class="cm-more-h">${playerIcon('bookOpen')}歌曲资料</div>
            <button type="button" class="cm-more-nav" id="mWiki">
              <span class="cm-more-nav-ic">${playerIcon('fileText')}</span>
              <span><span class="cm-more-t">歌曲百科</span><span class="cm-more-s">创作信息 / 基本信息 / 百科正文</span></span>
              ${playerIcon('chevronRight', 'cm-more-chev')}
            </button>
            <button type="button" class="cm-more-nav" id="mSongInfo">
              <span class="cm-more-nav-ic">${playerIcon('info')}</span>
              <span><span class="cm-more-t">查看歌曲详情</span><span class="cm-more-s">音质档位 / 副歌时间 / 红心数 / 创作者 / 相似歌曲</span></span>
              ${playerIcon('chevronRight', 'cm-more-chev')}
            </button>
          </section>
        </div>
      </div>
      <section class="cm-more-card cm-more-dl">
        <div class="cm-more-h">${playerIcon('download')}下载到本机</div>
        <div class="cm-more-chips" id="chipsDl">${QUALITY_TIERS.filter(t => t.key !== 'vivid' && t.key !== 'dolby').map(t =>
          `<mdui-chip data-g="dl" data-k="${t.key}" ${t.key === (settings.quality === 'vivid' || settings.quality === 'dolby' ? 'auto' : settings.quality) ? 'selected' : ''}>${t.label}</mdui-chip>`).join('')}</div>
        <div class="cm-more-s" style="margin-top:8px">目录：Music/${esc(localStorage.getItem('cm.downloadDir') || 'CurrentMusic')}（可在「我的-快捷功能」修改）</div>
      </section>
    </div>`,
    actions: [{ text: '关闭' }],
  });
  diag.classList.add('cm-more-dialog');
  if (isQqSong(m) || isKugouSong(m)) {
    for (const id of ['#mWiki', '.cm-more-dl']) diag.querySelector(id)?.remove();
  }
  setTimeout(() => {
    const msh = diag.querySelector('#mShare');
    if (msh) msh.onclick = () => {
      if (!player.meta) return toast('当前没有播放中的歌曲');
      diag.open = false;
      openShare(player.meta);
    };
    const meq = diag.querySelector('#mEq');
    if (meq) meq.onclick = () => { diag.open = false; openEqDialog(); };
    const wk = diag.querySelector('#mWiki');
    if (wk) wk.onclick = () => {
      diag.open = false;
      import('./wiki.js').then(x => x.openWiki(player.meta)).catch(() => toast('百科加载失败'));
    };
    const si = diag.querySelector('#mSongInfo');
    if (si) si.onclick = () => {
      diag.open = false;
      import('./songinfo.js').then(x => x.openSongInfo(player.meta)).catch(() => {});
    };
    diag.querySelectorAll('mdui-chip[data-g="lang"]').forEach(ch => {
      ch.onclick = () => {
        lyricMode = ch.dataset.k;
        localStorage.setItem('cm.lyricMode', lyricMode);
        diag.querySelectorAll('mdui-chip[data-g="lang"]').forEach(x => x.selected = x === ch);
        curLyricIdx = -1;
        renderLyric(); syncLyric();
      };
    });
    diag.querySelectorAll('mdui-chip[data-g="size"]').forEach(ch => {
      ch.onclick = () => {
        lyricSizeKey = ch.dataset.k;
        localStorage.setItem('cm.lyricSize', lyricSizeKey);
        diag.querySelectorAll('mdui-chip[data-g="size"]').forEach(x => x.selected = x === ch);
        renderLyric(); syncLyric();
      };
    });
    diag.querySelector('#mShowSource').onchange = e => {
      showLyricSource = e.target.checked;
      localStorage.setItem('cm.lyric.showSource', showLyricSource ? '1' : '0');
      paintLyricSource();
      syncLyric(true);
    };
    diag.querySelector('#mKara').addEventListener('change', e => {
      lyricKaraoke = e.target.checked;
      localStorage.setItem('cm.karaoke', lyricKaraoke ? '1' : '0');
      renderLyric();
      syncLyric(true);
    });
    paintLyricSource();
    diag.querySelector('#mLyricManager').onclick = () => {
      const song = player.meta;
      if (!song) return;
      const current = () => player.meta?.ncm_id === song.ncm_id;
      diag.open = false;
      openLyricManager(song, {
        current,
        data: () => lyricRequest?.id === song.ncm_id ? lyricRequest.data : null,
        changed: reload => {
          if (reload) { lyricRequest = null; loadLyric(); }
          else updateLyricRows();
        },
      });
    };
    diag.querySelector('#mEstimatedKara').onchange = e => {
      estimatedKaraoke = e.target.checked;
      localStorage.setItem('cm.karaoke.estimated', estimatedKaraoke ? '1' : '0');
      renderLyric();
      syncLyric(true);
    };
    diag.querySelector('#mLyricAutoHide').onchange = e => {
      lyricAutoHide = e.target.checked;
      localStorage.setItem('cm.lyric.autoHide', lyricAutoHide ? '1' : '0');
      showLyricControls();
    };
    diag.querySelector('#mSleep').onclick = () => {
      diag.open = false;
      openSleepTimer();
    };
    const locate = diag.querySelector('#mLocateSong');
    if (locate) locate.onclick = () => {
      const track = player.meta?.ncm_id;
      if (!player.playlist || !track) return;
      diag.open = false;
      closeFull();
      location.hash = player.playlist + '?track=' + encodeURIComponent(track);
    };
    diag.querySelector('#mAutoLyrics').addEventListener('change', e => {
      autoLyrics = e.target.checked;
      localStorage.setItem('cm.autoLyrics', autoLyrics ? '1' : '0');
      loadLyric();
    });
    diag.querySelector('#mBackground').onclick = () => {
      diag.open = false;
      openPlayerBackground(() => player.meta?.pic || '');
    };
    diag.querySelectorAll('mdui-chip[data-g="dl"]').forEach(ch => {
      ch.onclick = () => { diag.open = false; doDownload(ch.dataset.k); };
    });
  }, 0);
}

async function doDownload(level) {
  const m = player.meta;
  if (!m) return;
  toast('正在解析下载地址…');
  try {
    // 优先用上游「客户端下载链接」（/song/download/url/v1）：直接给出带 size/md5/type 的下载地址，
    // 拿不到再回退到播放用的音源地址。
    let info = null;
    try {
      const d = await api.ncm('/song/download/url/v1', { id: m.ncm_id, level: level || 'exhigh' });
      const dd = d.data || {};
      if (dd.url) info = { url: dd.url, type: dd.type || 'mp3' };
    } catch { /* 回退 */ }
    if (!info) {
      // 第二层：老版客户端下载链接（参数是码率 br，不是档位名）
      try {
        const d2 = await api.ncm('/song/download/url', { id: m.ncm_id, br: 320000 });
        const dd2 = d2.data || d2;
        if (dd2 && dd2.url) info = { url: dd2.url, type: dd2.type || 'mp3' };
      } catch { /* 继续回退 */ }
    }
    if (!info) info = await api.songUrl(m.ncm_id, level);
    const ext = (info.type || 'mp3').toLowerCase();
    const name = `${m.name} - ${m.artists}.${ext}`.replace(/[\\/:*?"<>|]/g, '_');
    const dir = localStorage.getItem('cm.downloadDir') || 'CurrentMusic';
    if (window.NativeApi && window.NativeApi.download) {
      window.NativeApi.download(info.url, name, dir);
    } else {
      window.open(info.url, '_blank');
      toast('浏览器环境：已打开音频，可手动保存');
    }
  } catch (e) {
    toast(`下载失败：${e.message}`);
  }
}

// ---------- 播放页背景 ----------

// 动态取色：配色方案为 dynamic 时随封面切换全局主色（含深色档/强调色，见 applyColorScheme）
async function applyDynamicScheme() {
  if (getColorSchemeKey() !== 'dynamic' || !player.meta) return;
  const meta = player.meta;
  const cs = await coverColors(meta.pic);
  // 快速切歌时，较慢的上一张封面不能反过来覆盖当前歌曲的配色。
  if (cs && player.meta === meta && getColorSchemeKey() === 'dynamic') applyColorScheme(cs.seed || cs.primary, cs);
}
on('song', () => { applyDynamicScheme(); });
document.addEventListener('cm-colorscheme-mode', e => {
  if (e.detail && e.detail.key === 'dynamic') applyDynamicScheme();
});
// 缓冲进度：progress 事件与 tick 都会驱动，这里保证进度条上的缓冲区间实时更新
on('buffer', () => {
  if (document.hidden || document.getElementById('commentOverlay')) return;
  miniProgress?.updateBuffer();
  if (playerVisualsVisible()) fullProgress?.updateBuffer();
});
// 卡顿/回退提示：waiting/stalled 时显示「缓冲中…」，回退源时展示回退提示，恢复即隐藏
function syncStallNotice(on = player.stalling) {
  const box = document.getElementById('plStall');
  const txt = document.getElementById('plStallText');
  if (!box) return;
  if (player.loading && player.fallbackNotice) {
    if (txt) txt.textContent = player.fallbackNotice;
    box.hidden = false;
    return;
  }
  if (txt) txt.textContent = '缓冲中…';
  box.hidden = !on;
}
on('stalling', syncStallNotice);

/** 切歌时轻量更新播放页的歌曲字段（封面/标题/歌手/统计/音质），不重建 overlay——
 * 重建会导致歌词区被清空再异步填充，产生"突然消失又出现"的闪烁。 */
/** 歌手行：每位歌手各自可点（跳其主页）；无 id 时退化为纯文本。 */
function artistLineHTML(m) {
  const ids = m.artist_ids || [];
  const names = String(m.artists || '').split(' / ');
  const parts = names.map((n, i) => ids[i]
    ? `<span class="pl-artist-link" data-aid="${ids[i]}" title="查看 ${esc(n)} 的主页">${esc(n)}</span>`
    : esc(n));
  return parts.join(' / ') + (m.album ? ' · ' + esc(m.album) : '');
}

/** 绑定歌手名的点击（打开歌手主页前先收起播放页） */
function bindArtistLinks(scope) {
  (scope || document).querySelectorAll('.pl-artist-link').forEach(el => {
    el.onclick = e => {
      e.stopPropagation();
      const aid = el.dataset.aid;
      if (!aid) return;
      const ov = overlay();
      if (ov && !ov.hidden) closeFull();          // 先收播放页，避免盖住目标页
      setTimeout(() => { location.hash = `#/artist/${aid}`; }, 180);
    };
  });
}

/** 按「默认红心目标」同步播放页红心、网易云小圆点与红心数。 */
let playerLikeRevision = 0;
async function syncPlayerLike(m, refresh = true) {
  if (!m) return;
  const revision = ++playerLikeRevision;
  try {
    const s = await ensureLikeState(m);
    if (revision !== playerLikeRevision || !player.meta || player.meta.ncm_id !== m.ncm_id) return;
    const btn = document.getElementById('plLike');
    if (btn) {
      btn.classList.toggle('on', s.liked);
      btn.classList.toggle('is-on', s.liked);
      setPlayerIcon(btn, s.liked ? 'heartFilled' : 'heart');
      injectSlot(btn, s.liked ? 'heartFilled' : 'heart');
      const likeBase = s.source === 'ncm' ? '红心到网易云' : '加入 CurrentMusic 我喜欢';
      btn.title = s.count > 0 && !isExternalTrack(m) ? `${likeBase} · ${fmtCompactCount(s.count)} 红心` : likeBase;
    }
    const star = document.getElementById('plStar');
    if (star) {
      star.classList.toggle('is-on', s.liked);
      star.innerHTML = s.liked ? SB_ICON.starFill : SB_ICON.star;
      star.title = s.liked ? '已收藏' : '收藏';
    }
    const badge = document.getElementById('plNcmBadge');
    if (badge) badge.hidden = !(s.bound && s.source === 'local' && isNcmLiked(m.ncm_id));
    applyLikeCountUI(s.count || 0, m);
    // 红心先更新；较慢的统计请求只补数量，不能用旧状态覆盖新的点击结果。
    if (refresh && !isKugouSong(m) && !isQqSong(m)) {
      const latest = await ensureStatus(m.ncm_id);
      if (revision === playerLikeRevision && player.meta?.ncm_id === m.ncm_id) {
        applyLikeCountUI(latest.count || 0, m);
        if (btn && latest.count > 0 && !isExternalTrack(m)) {
          const likeBase = s.source === 'ncm' ? '红心到网易云' : '加入 CurrentMusic 我喜欢';
          btn.title = `${likeBase} · ${fmtCompactCount(latest.count)} 红心`;
        }
        if (s.source === 'local' && btn?.isConnected) {
          btn.classList.toggle('on', latest.liked);
          setPlayerIcon(btn, latest.liked ? 'heartFilled' : 'heart');
          injectSlot(btn, latest.liked ? 'heartFilled' : 'heart');
        }
      }
    }
  } catch { /* 未绑定/网络失败：保留当前 UI */ }
}
window.addEventListener('cm-likechange', event => {
  if (!player.meta) return;
  if (event.detail?.id && String(player.meta.ncm_id) !== String(event.detail.id)) return;
  if (typeof event.detail?.liked === 'boolean') {
    const liked = event.detail.liked;
    const btn = document.getElementById('plLike');
    if (btn) {
      btn.classList.toggle('on', liked);
      btn.classList.toggle('is-on', liked);
      setPlayerIcon(btn, liked ? 'heartFilled' : 'heart');
      injectSlot(btn, liked ? 'heartFilled' : 'heart');
    }
    const star = document.getElementById('plStar');
    if (star) {
      star.classList.toggle('is-on', liked);
      star.innerHTML = liked ? SB_ICON.starFill : SB_ICON.star;
      star.title = liked ? '已收藏' : '收藏';
    }
    return;
  }
  syncPlayerLike(player.meta, false);
});

function updateSongInfo() {
  const ov = overlay();
  const m = player.meta;
  if (!ov || ov.hidden || !m) return;
  syncProviderControls(ov);
  const cover = document.getElementById('plCover');
  if (cover) { cover.style.visibility = ''; cover.src = m.pic || ''; }
  const lyricCover = document.getElementById('plLyricCover');
  if (lyricCover) { lyricCover.style.visibility = ''; lyricCover.src = m.pic || ''; }
  const glow = ov.querySelector('.lp-artwork__glow img, .sb-artwork-glow img');
  if (glow) glow.src = m.pic || '';
  const name = ov.querySelector('.pl-name');
  if (name) { name.textContent = m.name; name.title = m.name || ''; }
  const lyricName = ov.querySelector('.pl-lyric-head-name');
  if (lyricName) lyricName.textContent = m.name || '';
  const menuTitle = ov.querySelector('.lp-menu__title');
  if (menuTitle) menuTitle.textContent = m.name;
  const artist = ov.querySelector('.pl-artist');
  if (artist) { artist.innerHTML = artistLineHTML(m); bindArtistLinks(artist); }
  const lyricArtist = ov.querySelector('.pl-lyric-head-artist');
  if (lyricArtist) { lyricArtist.innerHTML = artistLineHTML(m); bindArtistLinks(lyricArtist); }
  paintQuality();
  if (fullProgress) fullProgress.update();
  syncPlayerLike(m);
  // 更新背景
  setPlayerBackdrop(m.pic || '');
}

function syncProviderControls(ov) {
  const bili = isBilibiliSong(player.meta);
  const visible = isQqSong(player.meta) || isKugouSong(player.meta) || bili ? 'none' : '';
  ['plAskAi', 'plCast', 'plCastSlot'].forEach(id => {
    const node = ov.querySelector('#' + id);
    if (node) node.style.display = visible;
  });
  for (const id of ['plAdd', 'plLike', 'plStar']) {
    const node = ov.querySelector('#' + id);
    if (node) node.style.display = bili ? 'none' : '';
  }
  const comments = ov.querySelector('#plComments');
  if (comments) comments.style.display = bili ? 'none' : '';
}

function visibleQuality() {
  if (player.urlInfo?.provider === 'ytmusic') {
    return player.urlInfo.type ? `YouTube Music · ${player.urlInfo.type.toUpperCase()}` : 'YouTube Music';
  }
  if (player.urlInfo?.provider === 'bilibili') {
    const info = player.urlInfo;
    const label = info.binaural ? (info.decoder === 'openjoc' ? '杜比全景声 · OpenJOC' : BILI_BINAURAL.label)
      : info.level === 'dolby'
      ? (info.nativeAtmos && !player.audio.readyState ? '正在准备杜比音轨' : '杜比全景声')
      : 'AAC';
    return `哔哩哔哩 · ${label}`;
  }
  if (isBilibiliSong(player.meta)) return BILIBILI_QUALITIES.find(item => item.key === bilibiliQuality())?.label || '自动';
  if (player.urlInfo?.provider === 'qqmusic' && player.urlInfo?.fallback) {
    const q = player.urlInfo.quality;
    return q ? `QQ 音乐 · ${tierLabel(q)}` : (player.urlInfo.type ? `QQ 音乐 · ${player.urlInfo.type.toUpperCase()}` : 'QQ 音乐');
  }
  if (isQqSong(player.meta)) {
    const info = player.urlInfo;
    const key = info?.quality || info?.level || qqQuality();
    return key ? tierLabel(key) : '自动';
  }
  if (player.urlInfo?.provider === 'kugou' && player.urlInfo?.fallback) {
    return player.urlInfo.type ? `酷狗概念版 · ${player.urlInfo.type.toUpperCase()}` : '酷狗概念版';
  }
  if (isKugouSong(player.meta)) {
    const info = player.urlInfo;
    if (info?.type) return info.type.toUpperCase() + (info.br ? ` · ${Math.round(info.br / 1000)} kbps` : '');
    return KUGOU_QUALITIES.find(item => item.key === kugouQuality())?.label || '自动';
  }
  if (player.urlInfo?.decoder === 'openjoc' && player.urlInfo?.level === 'dolby') {
    return '杜比全景声 · OpenJOC';
  }
  if (player.urlInfo?.decoder === 'av3a' && player.urlInfo?.level === 'vivid') {
    return '臻音全景声 · AV3A';
  }
  try { return tierLabel(player.urlInfo?.level || (isQqSong(player.meta) ? qqQuality() : settings.quality)); }
  catch { return tierLabel('auto'); }
}

/** 音质胶囊：翱翔鸟Music 的 chip 里还有图标，不能直接写 textContent（会清空结构）。 */
function paintQuality() {
  const q = document.getElementById('plQuality');
  if (!q) return;
  const txt = visibleQuality();
  const bilibiliTitle = player.urlInfo?.provider === 'bilibili' ? player.urlInfo.sourceTitle : '';
  const sourceTitle = bilibiliTitle
    || ((player.urlInfo?.provider === 'qqmusic' && player.urlInfo?.fallback) ? player.urlInfo.sourceTitle : '')
    || ((player.urlInfo?.provider === 'kugou' && player.urlInfo?.fallback) ? player.urlInfo.sourceTitle : '')
    || (player.urlInfo?.provider === 'ytmusic' ? player.urlInfo.sourceTitle : '');
  q.title = sourceTitle || '播放音质';
  let source = q.parentElement.querySelector('[data-bilibili-version]');
  if (bilibiliTitle && !source) {
    source = document.createElement('small');
    source.dataset.bilibiliVersion = '';
    q.after(source);
  }
  if (source) { source.textContent = bilibiliTitle || ''; source.hidden = !bilibiliTitle; }
  const label = q.querySelector('.lp-quality__label');
  if (label) label.textContent = txt; else q.textContent = txt;
}

on('song', () => {
  if (!player.meta) {
    lyricRequest = null;
    lyricLines = [];
    lyricHasTrans = false;
    lastDesktopPalette = null;
    stopDesktopAudioTimer();
    pushDesktopLyric(-1, false, true);
    if (!overlay().hidden) closeFull();
    return;
  }
  if (!overlay().hidden) {
    updateSongInfo();           // 只更新歌曲字段，不重建整个 overlay（重建会清空歌词区 → 闪烁）
  }
  lyricClock.reset();
  glow?.reset();
  selectSweep(null, -1);
  loadLyric();
  loadStats();
});
on('state', () => {
  setSongLoading(player.playPending ? player.meta?.ncm_id : null);
  syncModeControls();
  overlay()?.classList.toggle('pl-background-paused', !playerVisualsVisible() || !player.isPlaying());
  if (player.isPlaying()) startVisuals();
  else {
    lyricClock.reset();
    syncLyric();
    paintSweep(player.posMs());
  }
  const b = document.getElementById('plPlay');
  if (b) b.innerHTML = amPlayIcon();
  if (fullProgress) fullProgress.update();
  syncStallNotice();
  renderMini();
  pushDesktopLyric(undefined, false, true);
  syncDesktopAudioTimer();
});

async function qualityMenu() {
  const qq = isQqSong(player.meta);
  const kugou = isKugouSong(player.meta);
  const bili = isBilibiliSong(player.meta);
  const preference = bili ? bilibiliQuality() : kugou ? kugouQuality() : qq ? qqQuality()
    : (settings.effect && settings.effect !== 'off' ? playLevel().level : settings.quality);
  const cur = bili && player.urlInfo?.binaural ? BILI_BINAURAL.key
    : bili && preference === 'dolby' && player.urlInfo?.level === 'standard' ? 'standard' : preference;
  let tiers = qq ? QQ_QUALITIES : QUALITY_TIERS;
  let vividUnavailable = false;
  let vividDisabledSpec = '';
  let dolbyUnavailable = false;
  let dolbyDisabledSpec = '';
  if (qq) {
    const track = player.meta;
    const caps = await qqCapabilities().catch(() => null);
    if (player.meta !== track) return;
    if (caps?.playback) {
      const available = await qqV1Request('playback.qualities', { id: track.qq_mid }).catch(() => null);
      if (player.meta !== track) return;
      tiers = available?.levels?.length
        ? QQ_SERVER_QUALITIES.filter(item => item.key === 'auto' || available.levels.includes(item.key))
        : QQ_SERVER_QUALITIES;
    }
  } else if (bili || kugou) {
    const track = player.meta;
    try {
      const available = bili ? await bilibiliRequest('playback.qualities', { id: track.bilibili_id })
        : await kugouRequest('playback.qualities', { id: track.kugou_id });
      if (player.meta !== track) return;
      tiers = (bili ? BILIBILI_QUALITIES : KUGOU_QUALITIES).filter(item => item.key === 'auto' || available.levels?.includes(item.key));
      if (bili && available.levels?.includes('dolby') && supportsBinauralAudio()) {
        tiers.splice(tiers.findIndex(item => item.key === 'dolby') + 1, 0, BILI_BINAURAL);
      }
      if (bili && !supportsBilibiliDolby()) {
        dolbyUnavailable = true;
        dolbyDisabledSpec = hasAndroidAtmos() ? '未检测到原生全景声输出' : '当前浏览器不支持';
      }
    } catch (error) { if (player.meta === track) toast(error.message); return; }
  } else if (!qq) {
    const track = player.meta;
    const av3aBrowserOk = supportsAv3aAudio();
    const caps = av3aBrowserOk ? await av3aCapabilities() : null;
    if (player.meta !== track) return;
    vividUnavailable = !av3aBrowserOk || !caps?.enabled;
    if (vividUnavailable) {
      vividDisabledSpec = !settings.spatialWeb && supportsBinauralAudio() && supportsWasmSimd()
        ? '需在设置开启 Web 空间音频软解'
        : !av3aBrowserOk
        ? '当前环境暂不支持 AV3A 软解'
        : '服务端暂未启用 AV3A 模型';
    }
    const nativeDolby = supportsNativeDolby();
    dolbyUnavailable = !nativeDolby && !supportsOpenJocDolby();
    if (dolbyUnavailable) {
      dolbyDisabledSpec = !settings.spatialWeb && supportsBinauralAudio()
        ? '需在设置开启 Web 空间音频软解'
        : '当前环境暂不支持杜比软解';
    }
  }
  const renderItems = list => list.map(t => {
    const disabled = (dolbyUnavailable && t.key === 'dolby') || (vividUnavailable && t.key === 'vivid');
    const baseSpec = t.key === 'dolby' && !bili && !qq && !kugou
      ? (supportsNativeDolby() ? '原生 EC-3' : 'OpenJOC 双耳软解')
      : t.spec;
    const spec = disabled ? (t.key === 'vivid' ? vividDisabledSpec : dolbyDisabledSpec) : baseSpec;
    return `<div class="cm-qm-item" ${disabled ? 'aria-disabled="true"' : `data-v="${t.key}"`}>${t.label}${spec ? `<em class="cm-qm-spec">${spec}</em>` : ''}${t.key === cur ? playerIcon('check') : ''}</div>`;
  }).join('');
  const bodyHtml = !qq && !kugou && !bili
    ? `<div class="cm-qm-group">高保真立体声</div>${renderItems(tiers.filter(t => t.group !== 'spatial'))}<div class="cm-qm-group">空间与环绕声<em>建议佩戴耳机</em></div>${renderItems(tiers.filter(t => t.group === 'spatial'))}`
    : renderItems(tiers);
  const diag = mdui.dialog({
    headline: '选择音质',
    body: `<div class="cm-qm">${bodyHtml}</div>`,
    actions: [{ text: '关闭' }],
  });
  diag.classList.add('cm-glass-dialog');
  setTimeout(() => {
    diag.querySelectorAll('.cm-qm-item[data-v]').forEach(it => {
      it.onclick = () => {
        const v = it.dataset.v;
        player.changeQuality(v, { clearEffect: true });
        paintQuality();
        diag.open = false;
      };
    });
  }, 0);
}


// ---------- 当前播放列表 ----------

export function openQueue() {
  if (!player.queue.length) return toast('播放列表为空');
  const diag = mdui.dialog({
    headline: '当前播放',
    body: '<div class="cm-queue"></div>',
    actions: [{ text: '关闭' }],
  });
  diag.classList.add('cm-queue-dialog', 'cm-glass-dialog');
  const list = diag.querySelector('.cm-queue');
  const centerCurrent = () => {
    const body = diag.shadowRoot?.querySelector('[part="body"]');
    const cur = list.querySelector('.cm-queue-item.cur');
    if (!body || !cur || !cur.isConnected) return;
    const br = body.getBoundingClientRect(), cr = cur.getBoundingClientRect();
    const target = Math.max(0, body.scrollTop + cr.top - br.top - (br.height - cr.height) / 2);
    try { body.scrollTo({ top: target, behavior: 'instant' }); } catch { body.scrollTop = target; }
  };
  const action = (key, icon, label, disabled = false) =>
    `<button type="button" class="cm-queue-action" data-queue-action="${key}" aria-label="${label}" title="${label}" ${disabled ? 'disabled' : ''}>${playerIcon(icon)}</button>`;
  function paint() {
    const queue = player.queue;
    list.innerHTML = queue.length ? `<div class="cm-queue-head"><span>${queue.length} 首</span>
      <mdui-button variant="text" data-queue-action="clear">清空队列</mdui-button></div>` + queue.map((song, i) => {
      const current = player.index === i;
      return `<div class="cm-queue-item ${current ? 'cur' : ''}" data-i="${i}">
        <button type="button" class="cm-queue-play" data-queue-action="play" ${current ? 'aria-current="true"' : ''}>
          <span class="q-idx" aria-hidden="true">${i + 1}</span>
          <span class="q-main"><span class="q-name">${esc(song.name)}</span><span class="q-sub">${esc(song.artists || '')}</span></span>
        </button>
        ${action('up', 'chevronUp', '上移', i === 0)}
        ${action('down', 'chevronDown', '下移', i === queue.length - 1)}
        ${action('remove', 'close', '移除')}
      </div>`;
    }).join('') : '<div class="cm-empty">播放列表为空</div>';
  }
  list.onclick = event => {
    const button = event.target.closest('[data-queue-action]');
    if (!button) return;
    const key = button.dataset.queueAction;
    const index = Number(button.closest('[data-i]')?.dataset.i);
    if (key === 'play') {
      if (index === player.index) player.play();
      else player.playAt(index);
      diag.open = false;
      return;
    }
    if (key === 'clear') {
      mdui.dialog({
        headline: '清空播放队列？',
        actions: [{ text: '取消' }, { text: '清空', onClick: () => { player.clearQueue(); paint(); } }],
      });
      return;
    }
    const target = key === 'up' ? index - 1 : index + 1;
    if (key === 'remove') player.removeQueueItem(index);
    else player.moveQueueItem(index, target);
    paint();
    requestAnimationFrame(centerCurrent);
    const next = key === 'remove' ? Math.min(index, player.queue.length - 1) : target;
    const row = list.querySelector(`[data-i="${next}"]`);
    const equivalent = row?.querySelector(`[data-queue-action="${key}"]:not(:disabled)`);
    (equivalent || row?.querySelector('.cm-queue-play'))?.focus();
  };
  const centerSoon = () => requestAnimationFrame(() => requestAnimationFrame(centerCurrent));
  diag.addEventListener('opened', centerSoon);
  paint();
  centerSoon(); setTimeout(centerSoon, 90); setTimeout(centerSoon, 320);
  setTimeout(() => document.dispatchEvent(new Event('cm-layout')), 60);
}

function openSleepTimer() {
  let interval = 0;
  const diag = mdui.dialog({
    headline: '定时关闭',
    body: `<form id="cmSleepForm" class="cm-form">
      <p id="cmSleepStatus"></p>
      <div class="cm-sleep-presets">${[10, 20, 30, 45, 60, 90].map(m =>
        `<mdui-button type="button" variant="tonal" data-minutes="${m}">${m} 分钟</mdui-button>`).join('')}</div>
      <label>自定义分钟数 <input id="cmSleepMinutes" type="number" min="1" max="1439" value="30" required></label>
      <label><input type="checkbox" id="cmSleepFinish"> 到时播完当前歌曲</label>
      <mdui-button type="button" variant="filled" id="cmSleepStart">开始计时</mdui-button>
      <mdui-button type="button" variant="text" id="cmSleepCancel">取消定时</mdui-button>
    </form>`,
    actions: [{ text: '关闭' }],
  });
  diag.classList.add('cm-glass-dialog');
  const form = diag.querySelector('#cmSleepForm');
  const minutes = form.querySelector('#cmSleepMinutes');
  function paint() {
    const { end, waiting } = sleepTimer.state;
    const remaining = Math.max(0, Math.ceil((end - Date.now()) / 1000));
    form.querySelector('#cmSleepStatus').textContent = !end ? '尚未开启定时'
      : waiting ? '当前歌曲播完后暂停' : `剩余 ${Math.floor(remaining / 60)}:${String(remaining % 60).padStart(2, '0')}`;
    form.querySelector('#cmSleepCancel').disabled = !end;
  }
  function start() {
    if (minutes.reportValidity()) sleepTimer.start(Number(minutes.value), form.querySelector('#cmSleepFinish').checked);
    paint();
  }
  form.onsubmit = event => { event.preventDefault(); start(); };
  form.querySelectorAll('[data-minutes]').forEach(button => {
    button.onclick = () => { minutes.value = button.dataset.minutes; start(); };
  });
  form.querySelector('#cmSleepStart').onclick = start;
  form.querySelector('#cmSleepCancel').onclick = () => { sleepTimer.cancel(); paint(); };
  diag.addEventListener('closed', () => clearInterval(interval), { once: true });
  paint();
  interval = setInterval(paint, 1000);
}

// ---------- 评论区（内容同步网易云，发评走绑定账号） ----------


// 歌曲评论：统一走通用评论抽屉（web/src/comments.js），覆盖 6 个维度
// 说明：此处原先是一份 200 行的「只在歌曲维度可用」的实现，已抽到 comments.js，
// 以免同一套热门/最新/楼层/点赞/回复逻辑在多处分叉。
export async function openComments(meta) {
  if (!meta) return;
  const { openComments: openEntityComments } = await import('./comments.js');
  if (isQqSong(meta)) return openEntityComments({ id: meta.qq_mid, title: meta.name, provider: 'qqmusic' });
  if (isKugouSong(meta)) return openEntityComments({ id: meta.kugou_id, title: meta.name, provider: 'kugou' });
  return openEntityComments({ type: 0, id: meta.ncm_id, title: meta.name || '歌曲' });
}


// ---------- 加入歌单 bottom sheet ----------

export async function addToPlaylist(songs) {
  if (!auth.token) return toast('登录后才能操作歌单');
  if (!songs?.length) return;
  const tracks = songs.map(trackRef);
  const platform = tracks[0].provider;
  const singlePlatform = tracks.every(track => track.provider === platform);
  try {
    const { providers } = await libraryPreferences();
    const mode = providers[platform];
    const useNative = singlePlatform && mode?.binding === 'bound' && mode?.writable;
    const aggregatePlatform = ['netease', 'kugou'].includes(platform) ? platform : 'netease';
    const [aggregate, native] = await Promise.all([
      allLibraryItems('playlists', { platform: aggregatePlatform, source: 'aggregate' }),
      useNative ? allLibraryItems('playlists', { platform, source: 'native' }) : [],
    ]);
    const playlists = [...native, ...aggregate].filter(playlist => playlist.editable);
    const diagonal = mdui.dialog({ headline: `加入歌单（${tracks.length} 首）`, body: `<div class="cm-pl-pick">
      ${playlists.map(p => `<button type="button" class="cm-pl-pick-item" data-id="${esc(p.id)}">
        ${playerIcon('listMusic')}<div>${esc(p.name)}<div class="sub">${p.source === 'aggregate' ? '流声聚合歌单' : platformLabels[p.source] + ' App'}</div></div></button>`).join('')}
      ${useNative ? '<button type="button" class="cm-pl-pick-item new" data-create="native">新建 App 歌单</button>' : ''}
      <button type="button" class="cm-pl-pick-item new" data-create="aggregate">新建流声聚合歌单</button></div>`, actions: [{ text: '取消' }] });
    const append = async (playlist, start = 0) => {
      for (let i = start; i < tracks.length; i += 50) {
        const result = await writePlaylist(playlist, 'add', { tracks: tracks.slice(i, i + 50) });
        playlist = result.resource;
      }
      toast(`已加入「${playlist.name}」`);
    };
    diagonal.querySelectorAll('[data-id]').forEach(button => button.onclick = async () => {
      button.disabled = true;
      try { await append(playlists.find(playlist => playlist.id === button.dataset.id)); diagonal.open = false; }
      catch (error) { toast(error.message); button.disabled = false; }
    });
    diagonal.querySelectorAll('[data-create]').forEach(button => button.onclick = async () => {
      diagonal.open = false;
      const { promptDialog } = await import('./ui.js');
      promptDialog({ title: '新建歌单', label: '歌单名称', onOk: async name => {
        const source = button.dataset.create;
        const initial = source === 'aggregate' ? tracks.slice(0, 50) : [];
        const { resource } = await libraryCall('POST', 'playlists', { platform: source === 'aggregate' ? aggregatePlatform : platform, source, body: { name, tracks: initial } });
        await append(resource, initial.length);
      } });
    });
  } catch (error) { toast(error.message); }
}

export function initPlayerUI() {
  syncThemeVolume();
  renderMini();
  window.addEventListener('cm-library-source', () => syncPlayerLike(player.meta));
  applyDynamicScheme();   // 启动即随上次播放的封面取色（配色为 dynamic 时）
  // 切换皮肤时若播放页正开着：按新主题重建一次结构与背景（其它皮肤走原模板，等价于原样重开）
  document.addEventListener('cm-uipreset', () => {
    syncThemeVolume();
    const ov = overlay();
    if (ov && !ov.hidden) openFull();
    // 迷你播放条是**按主题生成不同 DOM** 的：切换皮肤后必须强制重建，
    // 否则会把翱翔鸟的三段式胶囊留在 cmx/frost/glass 下（看起来就是「其他主题乱掉了」）。
    // 切换皮肤：先彻底清空迷你条，再按当前主题重建，杜绝旧皮肤 DOM 残留
    const miniEl = document.getElementById('mini');
    if (miniEl) { miniEl.innerHTML = ''; miniEl.style.display = ''; }
    if (miniProgress) { miniProgress.destroy(); miniProgress = null; }
    miniMeta = null;
    renderMini();
  });
}
