import { kugouSongs } from './music-platform.js';
import { kugouWrite } from './kugou-library.js';
import { network, probeLines, swapLine, lineBest, famOf, sourceIdentity, testAudio } from './network.js';
// 播放引擎：单例 audio、队列、自动音质、循环/随机、MediaSession。
import { mdui } from './md.js';
import { api, auth, settings, ncmSongs } from './api.js';
import { toast, tierLabel } from './ui.js';
import { resolveSongUrl, prewarmFallbackCapabilities } from './songurl.js';   // 三级音源回退（P2）
import { buildEqChain, removeEqChain } from './eq.js';   // 均衡器链（挂进音频图）
import { updateBrowserMediaSession, updateBrowserMediaState } from './media-session.js';
import { createSongTraffic } from './song-traffic.js';
import { readCheckpoint, saveCheckpoint } from './playback-checkpoint.js';
import { createSleepTimer } from './sleep-timer.js';
import { hasQqSession, isQqSong, qqQuality, qqSongs, qqV1Request, qqV1Write } from './qqmusic.js';
import { isKugouSong, kugouQuality, kugouRequest } from './kugou.js';

import { AndroidAtmosAudio, hasAndroidAtmos } from './android-atmos.js';
import { BinauralAudio, supportsBinauralAudio, unlockSpatialAudio } from './binaural-audio.js';
import { Av3aAudio } from './av3a-audio.js';
import { attachBilibiliDashAudio, BILI_BINAURAL, bilibiliQuality, isBilibiliSong, supportsBilibiliDolby, supportsDashDolby } from './bilibili.js';

const isExternalSong = song => isQqSong(song) || isKugouSong(song) || isBilibiliSong(song);
const HEART_BATCH = 20;
const heartEligible = song => { const id = String(song?.ncm_id || ''); return id.startsWith('kg:') || id.startsWith('qq:') || /^[1-9]\d*$/.test(id); };
const isSpatialAudio = el => el instanceof BinauralAudio || el instanceof Av3aAudio;
const isSpatialDecoderInfo = info => info?.decoder === 'openjoc' || info?.decoder === 'av3a' || !!info?.binaural || !!info?.av3a;
const createSpatialAudio = info => (info?.decoder === 'av3a' || info?.av3a ? new Av3aAudio(info) : new BinauralAudio());
let qualityRequest = 0;
let qualityProbe;
function discardQualityProbe() {
  const probe = qualityProbe;
  qualityProbe = null;
  probe?.dispose();
}

const TRAFFIC_PLATFORMS = new Set(['netease', 'qqmusic', 'kugou', 'bilibili', 'ytmusic', 'currenttv']);
function trafficPlatformHint(meta, info) {
  if (TRAFFIC_PLATFORMS.has(info?.provider)) return info.provider;
  if (TRAFFIC_PLATFORMS.has(info?.matchSource)) return info.matchSource;
  if (isQqSong(meta)) return 'qqmusic';
  if (isKugouSong(meta)) return 'kugou';
  if (isBilibiliSong(meta)) return 'bilibili';
  if (info?.provider === 'leiz' || info?.level === 'matched' || info?.level === 'unblock') return 'other';
  return 'netease';
}

const songTraffic = createSongTraffic(api.reportSongTraffic);
window.addEventListener('pagehide', () => {
  songTraffic.sample(audio);
  if (player._prefetch?.el) songTraffic.sample(player._prefetch.el);
  songTraffic.flush(true);
});


// 播放实际请求的档位：开了「音效」（杜比全景声/臻音全景声/沉浸环绕声/高清臻音）时
// 优先用音效档，否则用用户选的音质档。沉浸环绕声的声道类型（c51/ste）作为 immerse 传出。
export function playLevel() {
  const fx = settings.effect;
  if (fx && fx !== 'off') {
    if (fx === 'sky-ste') return { level: 'sky', immerse: 'ste' };
    return { level: fx, immerse: undefined };
  }
  return { level: settings.quality, immerse: undefined };
}
// 曾因漏 import 上线即 ReferenceError 全站无法播放——见 tools/check-js-refs.py

// ---------- 音频元素（可替换） ----------
// 为什么要"可替换"：可视化需要把 <audio> 接入 Web Audio 图，而**一旦接入，
// 元素音频就只走图输出**（不再直出）。若某个音源是跨域"污染"的（无 CORS 头），
// 图输入恒为静音 → 声音会彻底消失。所以遇到这种情况必须**换一个新元素**才能
// 恢复直出，不能只是断开节点。详见下文 loadUrl() 的 CORS 策略。
// 分析器档位（辉光根据实际量程把 byte 还原成 dB）
const MIN_DB = -110, MAX_DB = -10;

// 旧版 iOS/iPadOS 的 Web Audio 图在静音模式或后台切换后可能无声，即使上下文仍在运行。
const browserUA = navigator.userAgent;
const mobileApple = /iPhone|iPad|iPod/.test(browserUA);
const desktopIPad = /Macintosh/.test(browserUA) && navigator.maxTouchPoints > 1;
const appleVersion = (mobileApple ? /\bOS (\d+)[_.]/ : /\bVersion\/(\d+)/).exec(browserUA);
const nativeIOSAudio = (mobileApple || desktopIPad) && !!appleVersion && Number(appleVersion[1]) < 18;

let audio = makeAudio();

// Web Audio 分析器状态：analyser 非空即代表「可视化可用」
let actx = null, analyser = null, sideAnalyser = null, sideInput = null, sideSplitter = null, sideGainL = null, sideGainR = null, sideSink = null;
let srcNode = null, graphEl = null;
let vizUnsupported = false; // 系统级不可用（无 AudioContext）→ 永久跳过
let vizDegraded = false;    // 运行时临时降级（上下文挂起等）→ 下次手势/切歌自动尝试恢复
const mediaSourceMap = new WeakMap(); // HTMLMediaElement -> { ctx, node }（规范禁止同一元素重复 createMediaElementSource）
const CORS_FAIL_TTL_MS = 5 * 60 * 1000;
const corsFailHosts = {};     // 不支持 CORS 的域名 -> 过期时间戳（5 分钟后允许重试，不永久拉黑）

function isCorsFailedHost(host) {
  if (!host || host === hostOf(settings.base)) return false;
  const until = corsFailHosts[host];
  if (!until) return false;
  if (Date.now() < until) return true;
  delete corsFailHosts[host];
  return false;
}

function activeAnalyser() {
  if (isSpatialAudio(audio) && audio.analyser && audio.context) {
    return { node: audio.analyser, side: audio.sideAnalyser || null, ctx: audio.context };
  }
  return { node: analyser, side: sideAnalyser, ctx: actx };
}

function notifyWaveReady() {
  if (typeof document !== 'undefined') document.dispatchEvent(new Event('cm-wave-ready'));
}

/** 供可视化层读取频谱；不可用时返回 false，辉光随之停止。 */
export const wave = {
  get ready() { return !!activeAnalyser().node; },
  get bins() { const a = activeAnalyser().node; return a ? a.frequencyBinCount : 1024; },
  get sampleRate() { const a = activeAnalyser().ctx; return a ? a.sampleRate : 48000; },
  get minDb() { return MIN_DB; },
  get maxDb() { return MAX_DB; },
  get gain() {
    if (!audio || audio.muted || !(audio.volume > 0)) return 0;
    if (isSpatialAudio(audio)) return 1;
    return Math.min(8, 1 / Math.max(0.125, audio.volume));
  },
  read(u8) {
    const { node, ctx } = activeAnalyser();
    if (!node || !ctx || ctx.state !== 'running') return false;
    try { node.getByteFrequencyData(u8); return true; } catch (e) { return false; }
  },
  readSide(u8) {
    const { side, ctx } = activeAnalyser();
    if (!side || !ctx || ctx.state !== 'running') return false;
    try { side.getByteFrequencyData(u8); return true; } catch (e) { return false; }
  },
  /** 用户手势后恢复上下文（自动播放策略可能让新建的上下文停在 suspended）。 */
  resume() {
    resumeContext();
  },
};

// 必须在真实手势的同步调用栈里解锁，不能等音源解析/loadedmetadata 后才创建。
// Safari 从后台返回还可能处于 interrupted；保留同一个已解锁上下文供切歌复用。
function resumeContext() {
  try {
    if (actx && (actx.state === 'suspended' || actx.state === 'interrupted')) {
      const pending = actx.resume();
      if (pending && pending.catch) pending.catch(() => {});
    }
  } catch (e) { /* 下次手势重试，播放看门狗负责直出兜底 */ }
}

function unlockAudio(event) {
  if (nativeIOSAudio || !event.isTrusted) return;
  if (document.hidden && typeof window.NativeApi === 'undefined') return;
  const AC = window.AudioContext || window.webkitAudioContext;
  if (!AC) return;
  if (actx && actx.state === 'running' && graphEl === audio) return;
  try {
    if (!actx || actx.state === 'closed') actx = new AC();
    const ctx = actx;
    // resume() 可能异步完成；此处不创建/替换媒体元素，也不改变播放状态。
    Promise.resolve(ctx.state === 'running' ? undefined : ctx.resume()).then(() => {
      if (actx !== ctx || ctx.state !== 'running') return;
      vizDegraded = false;
      if (!graphEl && audio.crossOrigin && audio.readyState >= 1) buildGraph(audio);
      watchGraph();
    }).catch(() => {});
  } catch (e) { /* 不支持 Web Audio 时保留普通播放 */ }
}
['click', 'touchend', 'keydown'].forEach(type => {
  document.addEventListener(type, unlockAudio, { capture: true, passive: true });
});
document.addEventListener('visibilitychange', () => {
  // 切后台不是解码故障：保留媒体元素、EQ 与采样时钟，避免声音中断和增益跳变。
  player.updateMediaSession();
  if (!document.hidden) {
    wave.resume();
    if (player.wantPlaying && audio.paused && !audio.ended) {
      resumeTries = 0;
      scheduleResume();
    }
  }
});
window.addEventListener('pageshow', () => {
  if (player.wantPlaying && audio.paused && !audio.ended) { resumeTries = 0; scheduleResume(); }
});

// 音频图看门狗：**接了图之后声音只从图输出**——上下文一旦不在 running
// （后台挂起、系统回收、自动播放策略），用户就会"歌在放但没声音"。
// 持续巡检：能恢复就恢复，恢复不了就拆图换元素回到直出——宁可没可视化，不能没声音。
let watchTimer = 0, watchStrikes = 0;
function watchGraph() {
  if (watchTimer || !graphEl) return;
  watchStrikes = 0;
  watchTimer = setInterval(() => {
    if (!graphEl) { clearInterval(watchTimer); watchTimer = 0; return; }
    if (audio.paused) { watchStrikes = 0; return; }        // 暂停时上下文挂起属正常
    if (actx && actx.state === 'running') { watchStrikes = 0; return; }
    watchStrikes++;
    resumeContext();
    if (watchStrikes >= 2) {                                // 约 4s 仍未恢复 → 回退直出
      clearInterval(watchTimer); watchTimer = 0;
      fallbackNoViz();
    }
  }, 2000);
}

/** 丢弃一个音频元素：停播 + 清源。监听器都有 el!==audio 守卫，不会误触发换歌。 */
function disposeAudio(old) {
  songTraffic.detach(old);
  if (old instanceof AndroidAtmosAudio || isSpatialAudio(old)) { old.dispose(); return; }
  try { old.pause(); } catch (e) { /* 忽略 */ }
  try { old.removeAttribute('src'); old.src = ''; old.load(); } catch (e) { /* 忽略 */ }
  old.remove();
}

function teardownSideTap() {
  for (const node of [sideInput, sideSplitter, sideGainL, sideGainR, sideAnalyser, sideSink]) {
    try { if (node) node.disconnect(); } catch (e) { /* 忽略 */ }
  }
  sideAnalyser = sideInput = sideSplitter = sideGainL = sideGainR = sideSink = null;
}

function teardownGraph({ keepContext = false } = {}) {
  if (watchTimer) { clearInterval(watchTimer); watchTimer = 0; }
  try { if (srcNode) srcNode.disconnect(); } catch (e) { /* 忽略 */ }
  removeEqChain();                            // 均衡器链随图一起拆
  teardownSideTap();
  try { if (analyser) analyser.disconnect(); } catch (e) { /* 忽略 */ }
  try { if (!keepContext && actx && actx.close) actx.close().catch(() => {}); } catch (e) { /* 忽略 */ }
  if (!keepContext) actx = null;
  analyser = srcNode = null;
  graphEl = null;
}

/** 建图：**只在确认音源 CORS 干净之后**调用（否则会把声音吞掉）。 */
function buildGraph(el) {
  if (nativeIOSAudio || analyser || vizUnsupported || vizDegraded) return false;
  el = el || audio;
  if (!(el instanceof HTMLMediaElement)) return false;
  const AC = window.AudioContext || window.webkitAudioContext;
  if (!AC) { vizUnsupported = true; return false; }
  try {
    if (!actx || actx.state === 'closed') actx = new AC();
    const existing = mediaSourceMap.get(el);
    if (existing) {
      if (existing.ctx !== actx) return false; // 同一媒体元素不可跨 AudioContext 重新绑定
      srcNode = existing.node;
    } else {
      srcNode = actx.createMediaElementSource(el);
      mediaSourceMap.set(el, { ctx: actx, node: srcNode });
    }
    // 先创建立体声 Side (L-R)/2 分析支路再创建主 analyser，保证测试钩子 ctx.testAnalyser 指向主分析器。
    try {
      sideAnalyser = actx.createAnalyser();
      sideAnalyser.fftSize = 2048;
      sideAnalyser.minDecibels = MIN_DB;
      sideAnalyser.maxDecibels = MAX_DB;
      sideAnalyser.smoothingTimeConstant = 0.35;
      sideAnalyser.channelCount = 1;
      sideAnalyser.channelCountMode = 'explicit';
      sideInput = actx.createGain();
      sideInput.channelCount = 2;
      sideInput.channelCountMode = 'explicit';
      sideInput.channelInterpretation = 'speakers';
      sideSplitter = actx.createChannelSplitter(2);
      sideGainL = actx.createGain();
      sideGainL.gain.value = 0.5;
      sideGainR = actx.createGain();
      sideGainR.gain.value = -0.5;
      sideSink = actx.createGain();
      sideSink.gain.value = 0;
      sideInput.connect(sideSplitter);
      sideSplitter.connect(sideGainL, 0);
      sideSplitter.connect(sideGainR, 1);
      sideGainL.connect(sideAnalyser);
      sideGainR.connect(sideAnalyser);
      sideAnalyser.connect(sideSink);
      sideSink.connect(actx.destination);
    } catch (e) {
      teardownSideTap();
    }
    analyser = actx.createAnalyser();
    //  · fftSize 2048 → 频率分辨率更高，柱与柱之间过渡自然
    //  · smoothing 0.72 → FFT 层面的平滑（柱高另有一套快攻击/慢释放包络）
    analyser.fftSize = 2048;
    // 档位：**-110 ~ -10（100dB）**。原先 -85/-25 会把高频段（常见 -90dB 以下）
    // 直接截断成 0，右侧永远是平的、也没法用"频谱倾斜"抬起来。
    analyser.minDecibels = MIN_DB;
    analyser.maxDecibels = MAX_DB;
    analyser.smoothingTimeConstant = 0.35;
    // 均衡器链（src → [EQ] → analyser → destination）：图存在 EQ 才生效；
    // 增益由 eq.js 管理（预设/滑块实时改 .gain，不动图结构）
    const eqChain = buildEqChain(actx);
    let upstream;
    if (eqChain) {
      srcNode.connect(eqChain.input);
      upstream = eqChain.output;
    } else {
      upstream = srcNode;
    }
    upstream.connect(analyser);
    if (sideInput) {
      try { upstream.connect(sideInput); } catch (e) { teardownSideTap(); }
    }
    analyser.connect(actx.destination);      // 必须接回目的地，否则没声音
    graphEl = el;
    notifyWaveReady();
  } catch (e) {
    teardownGraph({ keepContext: true });
    vizDegraded = true;
    return false;
  }
  // 上下文若因自动播放策略停在 suspended，图会静音 → 尝试恢复，失败则立刻拆图回退
  if (actx.state !== 'running') {
    resumeContext();
    const ctx = actx;
    setTimeout(() => {
      if (actx === ctx && ctx.state !== 'running' && !el.paused) fallbackNoViz();
    }, 1200);
  }
  return true;
}

/** 可视化不可用时的兜底：拆图重建元素，保住声音（位置与播放态尽量保留）。 */
function fallbackNoViz() {
  if (vizDegraded && !graphEl) return;
  vizDegraded = true;
  const pos = audio.currentTime || 0;
  const wasPlaying = player.wantPlaying && !audio.ended;
  const url = audio.src;
  const cors = audio.crossOrigin;
  const old = audio;
  const volume = old.volume, muted = old.muted, rate = old.playbackRate;
  teardownGraph({ keepContext: true });
  const fresh = makeAudio();
  audio = fresh;
  // 先切换当前元素，再清理旧元素，避免旧 pause/error 事件干扰新播放态。
  disposeAudio(old);
  fresh.volume = volume; fresh.muted = muted;
  fresh.defaultPlaybackRate = rate; fresh.playbackRate = rate;
  fresh.crossOrigin = cors;                 // 下次真实手势仍可恢复安全音源的频谱
  if (url) {
    songTraffic.attach(fresh, player.urlInfo, url, trafficPlatformHint(player.meta, player.urlInfo));
    fresh.src = url;                       // 新元素直出，不再经过图
    try { if (pos > 0) fresh.currentTime = pos; } catch (e) { /* 元数据未就绪时忽略 */ }
    // 新元素上不会触发 pause，scheduleResume 不会自己跑 → 显式兜底重试
    if (wasPlaying) fresh.play().catch(() => scheduleResume());
  }
  emit('state');      // 通知 UI 重绘（元素换了、可视化已降级）
}

/** 取 URL 的域名（按域名记 CORS 失败）。 */
function hostOf(url) {
  try { return new URL(url, location.href).host; } catch (e) { return ''; }
}

/** 装载音源：带 crossOrigin 尝试（可视化前提），失败由 error 处理器回退。 */
let corsPending = null;         // 待回退重试的 { url, pos, host }（带 CORS 加载失败时用）
let disposeDashAudio;
function clearDashAudio() {
  const dispose = disposeDashAudio;
  disposeDashAudio = null;
  dispose?.();
}

function probeDolbyAudio(info) {
  return testAudio(info.url, info.format === 'dash'
    ? (el, onError) => attachBilibiliDashAudio(el, info.url, 0, onError)
    : undefined);
}

function loadUrl(url, pos, preparedAudio) {
  clearDashAudio();
  corsPending = null;
  const info = player.urlInfo;
  if (info) info._loadPos = pos || 0;
  const isDash = info?.provider === 'bilibili' && info.format === 'dash';
  if (preparedAudio || info?.nativeAtmos || audio instanceof AndroidAtmosAudio || isSpatialAudio(audio)) {
    const previous = audio;
    if (graphEl) teardownGraph({ keepContext: true });
    audio = preparedAudio || (info?.nativeAtmos ? new AndroidAtmosAudio(url) : makeAudio());
    audio.volume = previous.volume;
    audio.muted = previous.muted;
    audio.defaultPlaybackRate = previous.defaultPlaybackRate;
    audio.playbackRate = previous.playbackRate;
    disposeAudio(previous);
    if (preparedAudio || info?.nativeAtmos) {
      bindAudio(audio);
      bufPct = 0;
      if (info.binaural || info.av3a) audio.align(pos || 0);
      else if (pos > 0) audio.currentTime = pos;
      // A prepared stream already loaded its metadata during preflight.
      if (audio.readyState > 0) audio.notify('loadedmetadata');
      if (isSpatialAudio(audio)) notifyWaveReady();
      return;
    }
  }
  if (vizDegraded && actx && actx.state === 'running') vizDegraded = false;
  const host = hostOf(url);
  // 杜比交给系统直接输出，避免 Web Audio 图对声道重新混音。
  const direct = isDash || nativeIOSAudio || info?.level === 'dolby' || isCorsFailedHost(host);
  // 【危险路径防御】已知不支持 CORS 的域名 + 当前元素已挂音频图 → 必须**先换新元素**
  // 再普通加载。否则跨域污染的音源会让音频图输出静音，且**不会触发 error 事件**
  // （context.state 仍是 running，看门狗也发现不了）→ 表现为"歌在放但没声音"，
  // 是最难排查的一类故障。
  if (direct && graphEl) {
    const old = audio;
    teardownGraph({ keepContext: true });
    audio = makeAudio();
    audio.volume = old.volume;
    audio.muted = old.muted;
    audio.defaultPlaybackRate = old.defaultPlaybackRate;
    audio.playbackRate = old.playbackRate;
    disposeAudio(old);
  }
  if (!vizUnsupported && !vizDegraded && !direct) {
    audio.crossOrigin = 'anonymous';       // CDN 实测带 access-control-allow-origin: *
    corsPending = { url: url, pos: pos || 0, host: host };
  } else {
    audio.crossOrigin = null;              // 普通播放（该源无可视化）
  }
  songTraffic.attach(audio, info, url, trafficPlatformHint(player.meta, info));
  bufPct = 0;
  if (isDash) {
    const target = audio;
    const onError = () => {
      if (audio === target && player.urlInfo === info) target.dispatchEvent(new Event('error'));
    };
    try { disposeDashAudio = attachBilibiliDashAudio(target, url, pos, onError); }
    catch { queueMicrotask(onError); }
    return;
  }
  audio.src = url;
  if (pos > 0) { try { audio.currentTime = pos; } catch (e) { /* 忽略 */ } }
}

function makeAudio() {
  const a = new Audio();
  a.preload = 'auto';
  a.setAttribute('playsinline', '');
  a.setAttribute('aria-hidden', 'true');
  a.style.display = 'none';
  const attach = () => { if (!a.isConnected) document.body.appendChild(a); };
  if (document.body) attach();
  else document.addEventListener('DOMContentLoaded', attach, { once: true });
  bindAudio(a);
  return a;
}

// ---------- 自适应缓冲（v1.28.26 重写） ----------
// v1.28.25 的教训：固定「起播缓冲 20%」对快线是无谓等待、对慢线是攒不够的
// 死等；「缓冲完整才预取」让中等线路的下一首永远冷启动。本版改为一切由
// **实测速率**驱动：
//
//   dlRate = 缓冲增长速度（媒体秒 / 墙秒），每秒采样、EMA 平滑、跨曲记忆。
//   dlRate ≥ 1 线路养得起当前码率，< 1 迟早追尾——攒缓冲救不了它，降档才能。
//
// 由此推导的四条行为：
//   1. 起播只等 6~20s 余量（按 dlRate 取值，硬上限 8s 墙钟）——快线近乎秒开；
//   2. 播放中 dlRate 持续 < 0.95 → **断流之前**主动无缝降档（不再等两次卡顿）；
//   3. dlRate 长期 > 2.2 → 自动回升一档（此前降过的）；
//   4. 预取下一首的触发与配额按 dlRate 定：快线歌中段就绪、慢线自动让路。
const bufMon = {
  ema: 0, warm: false, samples: 0,     // warm=样本够多，ema 可信
  _ahead: -1, _t: 0,
  /** 每秒喂一次「播放头前方余量（秒）」；仅在余量增长时取样（=纯下载进度）。 */
  note(ahead) {
    const now = Date.now();
    if (this._ahead >= 0 && ahead > this._ahead) {
      const dt = (now - this._t) / 1000;
      if (dt > 0.3 && dt < 5) {
        const r = (ahead - this._ahead) / dt;      // 媒体秒/墙秒
        this.ema = this.warm ? this.ema * 0.7 + r * 0.3 : r;
        if (++this.samples >= 3) this.warm = true;
      }
    }
    this._ahead = ahead; this._t = now;
  },
  /** 换线/换档/换歌后重置**本曲**状态；ema 与 warm 保留（跨曲记忆线路质量）。 */
  reset() { this._ahead = -1; },
  rate() { return this.warm ? this.ema : 0; },     // 0 = 还没把握，按乐观处理
};

/** 等到播放头前方攒够 targetS 秒（或超过 maxWaitS 墙钟，带着已有余量开播）。 */
function waitAhead(targetS, maxWaitS) {
  return new Promise(resolve => {
    const t0 = Date.now();
    const iv = setInterval(() => {
      let ahead = 0;
      try {
        const b = audio.buffered;
        if (b && b.length) ahead = Math.max(0, b.end(b.length - 1) - (audio.currentTime || 0));
      } catch (e) { /* 忽略 */ }
      if (ahead >= targetS || Date.now() - t0 >= maxWaitS * 1000) { clearInterval(iv); resolve(); }
    }, 200);
  });
}

/** 起播目标余量：没历史 6s（快速出声优先）；快线 6s；中速 12s；慢线 20s。 */
function startTarget() {
  const r = bufMon.rate();
  if (!bufMon.warm || r >= 2) return 6;
  if (r >= 1.2) return 12;
  return 20;
}

// 每秒一次：喂速率监测器。dlRate 只用于**起播余量与预取配额**的 sizing
// （v1.28.28 起自动降级机制已移除：音质档位完全由用户设置决定，线路养
// 不起时依靠换线自愈 + 预缓冲兜底，不再悄悄改档）。
setInterval(() => {
  if (clock() || !audio.currentSrc) return;
  try {
    const b = audio.buffered;
    if (b && b.length) bufMon.note(Math.max(0, b.end(b.length - 1) - (audio.currentTime || 0)));
  } catch (e) { /* 忽略 */ }
}, 1000);

// ---------- 线路优选（v1.28.29）：进站即测、整会话锁定 ----------
// 设计：不再「卡了才换线」。本会话第一次播放（以及第一次遇到另一个边缘族）时，
// 从**用户侧**并行实测各条已验证 CDN 边缘的速度（各拉 256KB，总计约 1MB 出头，
// 每族每会话只测一次），锁定最快的一条；此后会话内所有取流（正播/预取/换档/
// 卡顿重连）都走这条线，刷新页面/重开 App 才重测。
// 为什么在客户端测：服务端只做「哪些入口可换」的字节级验证（alts），**快不快只有
// 用户自己测得准**——服务器在洛杉矶，它的体感与用户无关。
// 为什么按族记忆：两族边缘（m7/m8/m9 与 m701~m804）互不相通，锁定的最优线只对
// 同族对象有效；swapLine 会在「不在已验证候选里」时放弃换线，绝不硬换。
// ---------- 未登录播放拦截（v1.28.34） ----------
// 音源自 v1.28.33 起仅对注册用户开放。游客点播放时**不能**再走「解析失败 → toast →
// 自动跳下一首」那条烂路径（会连续报错并跳歌），改为弹一次登录提示、原地停住。
// 同一时间只允许一个弹窗（用户可能会连点多个歌曲）。
let loginPromptOpen = false;
export function promptLogin(reason) {
  if (loginPromptOpen) return null;
  loginPromptOpen = true;
  return mdui.dialog({
    headline: '需要登录才能播放',
    body: `<div class="cm-login-req">
        <span class="material-icons-outlined">lock_person</span>
        <div>${reason || '音源仅对注册用户开放。登录后即可播放歌曲，歌单与听歌记录也会自动同步。'}</div>
      </div>`,
    actions: [
      { text: '以后再说' },
      { text: '去登录', onClick: () => { location.hash = '#/user'; } },
    ],
    onClose: () => { loginPromptOpen = false; },
  });
}

// 调试/测试入口（未挂 DOM 的 audio 实例经此可达）
const listeners = {};
export function on(evt, fn) { (listeners[evt] = listeners[evt] || []).push(fn); }
function emit(evt, data) { (listeners[evt] || []).forEach(fn => fn(data)); }
/** 供外部触发一次时间刷新（投屏时本机没有 timeupdate，由投屏侧按帧驱动）。 */
// 页面被隐藏/切走（切后台、锁屏、关闭标签）时立即结账：不依赖 timeupdate 继续触发
document.addEventListener('visibilitychange', () => {
  sleepTimer.check();
  if (document.hidden) {
    flushListen();
    player.persist();
  }
});
window.addEventListener('pagehide', event => {
  flushListen(!event.persisted);
  if (!event.persisted) clearListeningPresence();
  player.persist();
});

export function tick() {
  sleepTimer.check();
  accumulateCast();              // 投屏：本机 audio 不前进，按设备播放态用墙钟累计
  maybeFlushListen();
  emit('time');
}
/** 供外部触发一次状态刷新（投屏时设备端播放态变化，需重绘播放键图标）。 */
export function notifyState() { emit('state'); }

// 播放时钟外部接管（DLNA 投屏）：投屏时本机音频暂停，audio.currentTime 不前进，
// 若不接管，进度条与歌词都会停在原地（用户反馈的「歌词不跟随滚动」）。
let clockSource = null;
export function setClockSource(fn) { clockSource = fn; }
const clock = () => (typeof clockSource === 'function' ? clockSource() : null);

export const sleepTimer = createSleepTimer({
  isPlaying: () => player.isPlaying(),
  pause: () => player.pause(),
});
let checkpointScope = auth.scope;
let checkpointAt = 0;

// 高解析度档位提示：192kHz/24bit 母带、96kHz、多声道全景声对**设备解码与重采样**
// 要求高，部分机型会出现杂音（用户反馈的"爆音"多为此类）。每个会话提示一次，
// 不反复打扰；规格来自服务端解析的文件头（sr/bits/ch），拿不到就不提示。
let hiresWarned = false;
function warnHiRes(info) {
  if (hiresWarned || !info) return;
  const sr = info.sr || 0, ch = info.ch || 0;
  if (sr <= 48000 && ch <= 2) return;            // 常规档位：不打扰
  hiresWarned = true;
  const spec = [
    sr ? (sr % 1000 === 0 ? (sr / 1000) + 'kHz' : (sr / 1000).toFixed(1) + 'kHz') : '',
    info.bits ? info.bits + 'bit' : '',
    ch > 2 ? ch + '声道' : '',
  ].filter(Boolean).join('/');
  const name = tierLabel(info.level) || '该音质';
  setTimeout(() => {
    toast(`${name}${spec ? '（' + spec + '）' : ''}对设备要求较高，若出现杂音可在音质中切到「无损 FLAC」`);
  }, 1500);
}

export const player = {
  queue: [],
  index: -1,
  meta: null,
  urlInfo: null,
  get playlist() { return this.meta?.queuePlaylist || ''; },
  pendingPosition: 0,
  // 播放模式四合一：list 列表循环 | one 单曲循环 | order 顺序播放 | shuffle 随机
  playMode: (() => {
    const m = localStorage.getItem('cm.playMode');
    if (m) return m;
    // 旧版 loop/shuffle 迁移
    if (localStorage.getItem('cm.shuffle') === '1') return 'shuffle';
    return localStorage.getItem('cm.loop') === 'one' ? 'one'
      : localStorage.getItem('cm.loop') === 'none' ? 'order' : 'list';
  })(),
  loading: false,
  starting: false,
  fallbackNotice: '',
  get playPending() { return this.loading || this.starting; },

  // ---------- 心动模式（/playmode/intelligence/list）----------
  // 与上面「播放模式四合一」正交：那四个管**队列怎么轮**，这个管**队列怎么续**。
  // 开启后，队列快见底时自动以当前曲目为种子取一批续播追加到队尾，实现持续智能播放。
  // 下一首预取：提前解析地址并按网络情况预拉（见 _prefetchNext）
  _prefetch: null,
  _prefetchBusy: false,

  /** 已缓冲到的百分比（进度条据此画出缓冲区间）。 */
  bufferPct() { return bufPct; },
  /** 是否正在卡顿（UI 显示"缓冲中"）。 */
  get stalling() { return stallNotified; },

  /**
   * 提前解析下一首的播放地址，并按网络情况用隐藏 audio 预拉**有限的一段**。
   * 省流模式与 2G/3G 下直接跳过——宁可慢一点，也不偷跑用户流量。
   * 无论是否预拉成功，"地址已解析"本身就省掉了切歌时的一次往返。
   *
   * 两条硬约束（v1.28.24 起，"节点选对了还卡"的教训）：
   * 1) 预取限量按实测速率定（v1.28.26）：快线约 90s 音频/45s 墙钟，其余 45s/25s
   *    ——即便不抢带宽也绝不允许无上限下载（母带近 200MB）；
   * 2) 取消即停：换目标 / 切歌消费时必须显式 dispose 旧元素——丢引用
   *    **不会**停止后台下载，孤儿下载与正播抢带宽正是卡顿元凶之一。
   */
  async _prefetchNext() {
    if (!this.queue.length || this._prefetchBusy) return;
    const nx = this.queue[this.index + 1] || this.queue[0];
    if (!nx || !nx.ncm_id || isExternalSong(nx)) return;
    if (this._prefetch && String(this._prefetch.id) === String(nx.ncm_id)) return;
    try {
      const c = navigator.connection || navigator.mozConnection || {};
      if (c.saveData) return;
      if (c.effectiveType && /(^|-)2g$|(^|-)3g$/.test(c.effectiveType)) return;
    } catch { /* 忽略 */ }
    this._prefetchBusy = true;
    try {
      const identity = sourceIdentity();
      const _pl = effectiveLevel();
      let info;
      try {
        info = await resolveSongUrl(nx, _pl.level, _pl.immerse, _pl.level !== settings.quality ? { noFallback: true } : undefined);
      } catch (e) {
        if (_pl.level !== settings.quality) {
          toast('该音效当前不可用，已回退普通音质');
          info = await resolveSongUrl(nx, settings.quality);
        } else throw e;
      }
      // 期间可能已切歌或又预取了别的：过期结果直接丢弃
      const still = this.queue[this.index + 1] || this.queue[0];
      if (identity !== sourceIdentity()) return;
      if (!still || String(still.ncm_id) !== String(nx.ncm_id)) return;
      this._discardPrefetch();               // 换目标：旧元素的下载立即停
      const swapPf = swapLine(info);
      if (swapPf) info.url = swapPf;
      if (isSpatialDecoderInfo(info)) {
        this._prefetch = { identity, id: nx.ncm_id, info, el: null };
        return;
      }
      const el = new Audio();
      el.preload = 'auto';
      el.muted = true;                       // 不发声（也不接 Web Audio 图）
      songTraffic.attach(el, info, info.url, trafficPlatformHint(nx, info));
      try { el.src = info.url; el.load(); } catch { /* 忽略 */ }
      // 限量按实测速率：快线（dlRate≥2.5）给 90s/45s，其余 45s/25s。
      // 已缓冲的字节留在浏览器媒体缓存里，主元素播同一 URL 仍可复用。
      const fast = bufMon.warm && bufMon.rate() >= 2.5;
      const capAudio = fast ? 90 : 45, capWall = fast ? 45 : 25;
      const stop = () => {
        clearInterval(iv); clearTimeout(hardStop);
        disposeAudio(el);
        if (player._prefetch && player._prefetch.el === el) player._prefetch.el = null;
      };
      const iv = setInterval(() => {
        try {
          if (el.buffered && el.buffered.length && el.buffered.end(el.buffered.length - 1) >= capAudio) stop();
        } catch (e) { /* 忽略 */ }
      }, 2000);
      const hardStop = setTimeout(stop, capWall * 1000);
      this._prefetch = { identity, id: nx.ncm_id, info, el };
    } catch { /* 预取失败不影响正常播放 */ }
    finally { this._prefetchBusy = false; }
  },

  /** 终止预取元素的后台下载（保留已解析的地址与已缓冲字节，只停网络抓取）。 */
  _discardPrefetch() {
    const pf = this._prefetch;
    if (pf && pf.el) { disposeAudio(pf.el); pf.el = null; }
  },

  heartMode: localStorage.getItem('cm.heart') === '1',
  _heartBusy: false,
  _heartMiss: 0,          // 连续取不到新曲目的次数（上游异常时不无脑续）
  _heartErr: '',

  heartEligible(song = this.meta) { return heartEligible(song); },

  setHeartMode(on) {
    this.heartMode = !!on;
    try { localStorage.setItem('cm.heart', this.heartMode ? '1' : '0'); } catch { /* 忽略 */ }
    if (this.heartMode) {
      this._heartMiss = 0; this._heartErr = '';
      this.playMode = 'order';
      try { localStorage.setItem('cm.playMode', 'order'); } catch { /* 忽略 */ }
    }
    emit('state');
    return this.heartMode;
  },
  toggleHeartMode() { return this.setHeartMode(!this.heartMode); },

  /** App 同款顺序：顺序→列表→单曲→随机→顺序并开启心动；心动开启时再点退出到顺序。 */
  cyclePlayMode() {
    if (this.heartMode) {
      this.setHeartMode(false);
      this.setPlayMode('order');
      toast('顺序播放');
      return 'order';
    }
    if (this.playMode === 'order') { this.setPlayMode('list'); toast('列表循环'); return 'list'; }
    if (this.playMode === 'list') { this.setPlayMode('one'); toast('单曲循环'); return 'one'; }
    if (this.playMode === 'one') { this.setPlayMode('shuffle'); toast('随机播放'); return 'shuffle'; }
    this.setPlayMode('order');
    if (heartEligible(this.meta)) {
      this.setHeartMode(true);
      toast('心动模式已开启');
      this.heartExtend(this.meta).then(n => { if (!n) toast(this._heartErr || '暂时没取到续播推荐'); });
    } else toast('顺序播放');
    return 'order';
  },

  /** 直接选择播放顺序时结束心动；顺序、随机、单曲视图里再选同一项也保持单状态。 */
  choosePlayMode(mode) {
    if (this.heartMode) this.setHeartMode(false);
    this.setPlayMode(mode);
  },

  /** 长按 / 菜单入口：开关心动，开启时立即切到顺序并补一批（不再等队列见底）。 */
  async toggleHeart() {
    if (!this.heartMode && !heartEligible(this.meta)) { toast('当前来源不支持心动模式'); return false; }
    const on = this.setHeartMode(!this.heartMode);
    if (!on) { toast('心动模式已关闭'); return false; }
    toast('心动模式已开启');
    const n = await this.heartExtend(this.meta);
    if (!n) toast(this._heartErr || '暂时没取到续播推荐');
    return true;
  },

  _heartPidCache: null,

  /**
   * 心动模式要的「上游歌单 id」：**只支持「我喜欢的音乐」（specialType=5）**。
   * 实测：pid 留空 → 400 参数错误；传普通自建歌单 → 400 不支持该歌单类型；
   * 传我喜欢 → 200 并返回一个 150 首的池子（其中约一半 recommended=true）。
   * 故这里先解析出本人「我喜欢的音乐」的歌单 id 并缓存。
   */
  async _heartPid() {
    if (this._heartPidCache) return this._heartPidCache;
    const token = auth.token;
    const st = await api.bindStatus();                 // 项目专用入口（T3 那条不泛化转发）
    if (token !== auth.token) throw new Error('账号已切换');
    const uid = ((st || {}).profile || {}).uid;
    if (!uid) throw new Error('需要先绑定网易云账号');
    let offset = 0, liked = null;
    do {
      const d = await api.ncm('/user/playlist', { uid, limit: 200, offset });
      if (token !== auth.token) throw new Error('账号已切换');
      const rows = d.playlist || [];
      liked = rows.find(x => x && !x.subscribed && Number(x.specialType) === 5) || null;
      offset += rows.length;
      if (liked || !rows.length || !d.more) break;
    } while (offset < 5000);
    if (!liked) throw new Error('没找到「我喜欢的音乐」（心动模式只支持这个歌单类型）');
    this._heartPidCache = liked.id;
    return liked.id;
  },

  /**
   * 取一批心动推荐（已剔除队内已有曲目）。公开：播客页要展示同一份列表，
   * 复用这里才能避免「pid 解析」与「songInfo 解包」两处各错一遍。
   */
  async heartList(seedId, count = HEART_BATCH) {
    if (String(seedId).startsWith('kg:')) {
      const excludeIds = this.queue.filter(isKugouSong).slice(-100).map(track => track.kugou_id);
      const result = await kugouRequest('roaming.songs', { seedId: seedId.slice(3), excludeIds, limit: count });
      return kugouSongs(result.items);
    }
    if (String(seedId).startsWith('qq:')) {
      const excludeIds = this.queue.filter(isQqSong).slice(-100).map(track => track.qq_mid);
      const result = await qqV1Request('roaming.songs', { excludeIds, limit: count });
      return qqSongs(result.items);
    }
    const token = auth.token;
    const pid = await this._heartPid();
    if (token !== auth.token) return [];
    const d = await api.ncm('/playmode/intelligence/list', { id: seedId, sid: seedId, pid, count });
    if (token !== auth.token) return [];
    // 上游返回的是 { alg, id, recommended, songInfo } 包装：歌曲本体在 songInfo 里，
    // 直接对 data 调 ncmSongs 会全部映射成空（原实现取不到数据的第二个原因）。
    const raw = (d.data || []).map(x => (x && x.songInfo) ? x.songInfo : x);
    const have = new Set(this.queue.map(x => x && String(x.ncm_id)));
    const seen = new Set();
    return ncmSongs(raw).filter(x => {
      const id = x && String(x.ncm_id || '');
      if (!id || have.has(id) || seen.has(id)) return false;
      seen.add(id); return true;
    }).slice(0, count);
  },

  /** 心动模式：以 seed（默认当前曲目）为种子续一批到队尾，返回新增条数。 */
  async heartExtend(seed) {
    if (this._heartBusy) return 0;
    const song = seed || this.meta;
    if (!heartEligible(song)) return 0;
    const id = song.ncm_id;
    if (!id) return 0;
    const queue = this.queue, token = auth.token;
    this._heartBusy = true;
    try {
      const fresh = await this.heartList(id, HEART_BATCH);
      if (queue !== this.queue || token !== auth.token) return 0;
      if (!fresh.length) { this._heartMiss++; this._heartErr = '上游没有返回新的续播推荐'; return 0; }
      this.queue.push(...fresh);
      this._heartMiss = 0; this._heartErr = '';
      this.persist();
      emit('song');                      // 播放列表与角标刷新
      toast(`心动模式：续上 ${fresh.length} 首`);
      return fresh.length;
    } catch (e) {
      if (queue !== this.queue || token !== auth.token) return 0;
      this._heartMiss++;
      this._heartErr = (e && e.message) || '取续播推荐失败';
      return 0;
    } finally { this._heartBusy = false; }
  },

  /** 队列快见底就提前续（异步补齐，不阻塞切歌）。 */
  _heartEnsure() {
    if (!this.heartMode || this._heartBusy || !heartEligible(this.meta)) return;
    if (this._heartMiss >= 3) return;                 // 连续失败：停手，不给上游刷请求
    if (this.queue.length - this.index > 3) return;   // 还够听
    this.heartExtend(this.meta);
  },

  /** 以某首歌为种子开播心动模式（歌曲详情页 / 发现页 / 私人 FM 都走这里）。 */
  async startHeart(seed) {
    if (!seed || !seed.ncm_id) { toast('这首没有可用的曲目 ID'); return false; }
    if (!heartEligible(seed)) { toast('当前来源不支持心动模式'); return false; }
    this.setHeartMode(true);
    this._heartMiss = 0; this._heartErr = '';
    const token = auth.token;
    let fresh = [];
    try {
      fresh = await this.heartList(seed.ncm_id, HEART_BATCH);
    } catch (e) {
      if (token !== auth.token) return false;
      toast((e && e.message) || '心动模式取歌失败');
      this.playList([seed], 0);
      return false;
    }
    if (token !== auth.token) return false;
    const rest = fresh.filter(x => String(x.ncm_id) !== String(seed.ncm_id));
    this.playList([seed, ...rest], 0);
    toast(rest.length ? `心动模式：已开播 ${rest.length + 1} 首，播完自动续` : '心动模式：暂时没取到续播，先播这首');
    return true;
  },

  playList(songs, startIndex = 0, { shuffleStart = true, playlist = '' } = {}) {
    const queue = songs.filter(Boolean);
    if (this.playPending && queue[startIndex] && String(queue[startIndex].ncm_id) === String(this.meta?.ncm_id)) return;
    if (shuffleStart && this.playMode === 'shuffle' && startIndex === 0) startIndex = Math.floor(Math.random() * queue.length);
    if (!queue[startIndex] || (this.playPending && queue[startIndex] === this.meta)) return;
    this.queue = playlist ? queue.map(song => ({ ...song, queuePlaylist: playlist })) : queue;
    this.playAt(startIndex);
    this.persist();
  },

  playSong(song) {
    if (!song) return;
    if (!auth.token) { promptLogin(); return; }
    if (String(song.ncm_id) === String(this.meta?.ncm_id)) {
      if (!this.playPending) this.playAt(this.index);
      return;
    }
    const at = this.index + 1;
    this.queue.splice(at, 0, song);
    this.playAt(at);
  },

  enqueue(song, playlist = '') {
    if (!song) return;
    if (!auth.token) { promptLogin(); return; }
    const entry = playlist ? { ...song, queuePlaylist: playlist } : song;
    this.queue.push(entry);
    if (this.index === -1) {
      this.index = 0;
      this.meta = entry;
      emit('song');
    }
    this.queueChanged();
    toast('已加入播放队列');
  },

  moveQueueItem(from, to) {
    if (!Number.isInteger(from) || !Number.isInteger(to) || from === to ||
        !this.queue[from] || !this.queue[to]) return;
    this.queue.splice(to, 0, this.queue.splice(from, 1)[0]);
    if (from === this.index) this.index = to;
    else if (from < this.index && to >= this.index) this.index--;
    else if (from > this.index && to <= this.index) this.index++;
    this.queueChanged();
  },

  removeQueueItem(i) {
    if (!Number.isInteger(i) || !this.queue[i]) return;
    if (i !== this.index) {
      this.queue.splice(i, 1);
      if (i < this.index) this.index--;
      this.queueChanged();
      return;
    }
    const active = this.isPlaying() || this.playPending;
    this.resetCurrent();
    this.queue.splice(i, 1);
    this.index = Math.min(i, this.queue.length - 1);
    this.meta = this.queue[this.index] || null;
    if (active && this.meta) this.playAt(this.index);
    else emit('song');
    this.queueChanged();
  },

  clearQueue() {
    this.resetCurrent();
    this.queue = [];
    this.index = -1;
    this.meta = null;
    emit('song');
    this.queueChanged();
  },

  resetCurrent() {
    this.pause();
    stopPlayback();
    this.urlInfo = null;
    this.pendingPosition = 0;
    clearDashAudio();
    corsPending = null;
    if (audio instanceof AndroidAtmosAudio || isSpatialAudio(audio)) {
      const previous = audio;
      audio = makeAudio();
      audio.volume = previous.volume;
      audio.muted = previous.muted;
      audio.defaultPlaybackRate = previous.defaultPlaybackRate;
      audio.playbackRate = previous.playbackRate;
      disposeAudio(previous);
    }
    if (audio.hasAttribute('src')) {
      audio.removeAttribute('src');
      audio.load();
    }
  },

  queueChanged() {
    this._discardPrefetch();
    this.persist();
    emit('state');
  },

  async playAt(i, { fallbackFrom = '', pos = 0 } = {}) {
    if (i < 0 || i >= this.queue.length || (!fallbackFrom && this.playPending && this.queue[i] === this.meta)) return;
    if (!auth.token) {                     // 游客：弹登录提示，不解析音源
      this.loading = false;
      this.wantPlaying = false;
      emit('state');
      promptLogin();
      return;
    }
    unlockSpatialAudio();
    discardQualityProbe();
    prewarmFallbackCapabilities();
    this._playRequest?.abortController?.abort();
    flushListen(true);             // 结算上一首，包括尚未上报的尾段
    const qualityOptions = fallbackFrom === 'qqmusic' ? { skipQqmusic: true }
      : fallbackFrom === 'kugou' ? { skipQqmusic: true, skipKugou: true }
      : fallbackFrom === 'ytmusic' ? { skipQqmusic: true, skipKugou: true, skipYtmusic: true }
      : fallbackFrom ? { supportsDolby: false, supportsVivid: fallbackFrom !== 'vivid' } : {};
    const abortController = typeof AbortController !== 'undefined' ? new AbortController() : null;
    const request = this._playRequest = { qualityOptions, abortController };
    this.index = i;
    const meta = this.meta = this.queue[i];
    this.urlInfo = null;
    this.pendingPosition = pos * 1000;
    this.starting = false;
    this.fallbackNotice = '';
    const FALLBACK_NOTICES = {
      qqmusic: '当前源不可用，正在回退至 QQ 音乐…',
      kugou: '当前源不可用，正在回退至酷狗概念版…',
      ytmusic: '当前源不可用，正在回退至 YouTube Music…',
      match: '当前源不可用，正在回退其它源，请耐心等待…',
    };
    let toastedFallback = false;
    const onFallback = stage => {
      if (this._playRequest !== request) return;
      const notice = FALLBACK_NOTICES[stage] || FALLBACK_NOTICES.match;
      if (this.fallbackNotice === notice) return;
      this.fallbackNotice = notice;
      if (!toastedFallback) {
        toastedFallback = true;
        toast(notice);
      }
      emit('state');
    };
    // 切到别的歌：预取元素的下载立即停（若预取目标恰好是本首，留着给消费处复用）
    if (this._prefetch && String(this._prefetch.id) !== String(this.meta.ncm_id)) this._discardPrefetch();
    this.loading = true;
    clearStallWatch();
    emit('song');
    emit('state');
    if (clock()) {
      // 投屏中：声音由设备输出。这里只更新队列/元数据与界面，
      // 既不取本机播放地址也不本地播放（否则手机会与电视同时出声）。
      this.loading = false;
      this.report();
      this.persist();
      this.updateMediaSession();
      this._heartEnsure();          // 投屏中同样要续队列
      emit('state');
      return;
    }
    let info;
    try {
      const pf = this._prefetch;
      if (!fallbackFrom && pf && pf.identity === sourceIdentity() && String(pf.id) === String(this.meta.ncm_id)) {
        info = pf.info;
        // 用完即弃：已缓冲字节留在媒体缓存供主元素复用，下载立即终止
        this._discardPrefetch();
        this._prefetch = null;
      } else {
        let _pl2 = isBilibiliSong(meta) ? { level: bilibiliQuality() } : isKugouSong(meta) ? { level: kugouQuality() } : isQqSong(meta) ? { level: qqQuality() } : effectiveLevel();
        if ((fallbackFrom === 'vivid' || fallbackFrom === 'dolby') && !isExternalSong(meta) && _pl2.level === fallbackFrom) {
          _pl2 = { level: 'auto', immerse: undefined };
        }
        const tryFallbackQuality = !isExternalSong(meta) && _pl2.level !== settings.quality;
        const reqOpts = { ...qualityOptions, signal: abortController?.signal, onFallback };
        try {
          info = await resolveSongUrl(meta, _pl2.level, _pl2.immerse, tryFallbackQuality ? { ...reqOpts, noFallback: true } : reqOpts);
        } catch (e) {
          if (tryFallbackQuality && this._playRequest === request && !abortController?.signal?.aborted) {
            toast('该音效当前不可用，已回退普通音质');
            info = await resolveSongUrl(meta, settings.quality, undefined, reqOpts);
          } else throw e;
        }
      }
      if (this._playRequest === request) this.fallbackNotice = '';
    } catch (e) {
      if (this._playRequest !== request) return;
      this.fallbackNotice = '';
      this.loading = false;
      if (e && e.status === 401 && !(isQqSong(meta) && hasQqSession())) { // 站内会话失效
        this.wantPlaying = false;
        emit('song');
        emit('state');
        // token 已被统一登出流程清掉时，失效弹窗由主入口负责，这里不重复弹
        if (auth.token) promptLogin('登录已失效，请重新登录后再播放。');
        return;
      }
      toast(`「${this.meta.name}」${e.message || '播放失败'}`);
      emit('song');
      emit('state');
      // 解析失败与 audio error 是两条失败路径，都要计入熔断
      // （否则整队解析失败时仍会「失败→换下一首→再失败」无限循环）
      errStreak++;
      const cap = Math.min(3, Math.max(1, this.queue.length));
      if (errStreak >= cap) {
        errStreak = 0;
        this.wantPlaying = false;
        return;
      }
      if (e.noAutoNext) { this.wantPlaying = false; emit('state'); return; }
      // 自动跳下一首（避免队列卡死）
      if (this.queue.length > 1) setTimeout(() => {
        if (this._playRequest === request) this.next(true);
      }, 800);
      return;
    }
    if (this._playRequest !== request || this.queue[this.index] !== meta) return; // 已切歌
    // 线路优选先于软解：保证预解与正式播放使用同一条 CDN 边缘。
    if (info.host) probeLines(info);
    const better = swapLine(info);
    if (better) info.url = better;
    let preparedAudio = null;
    if (isSpatialDecoderInfo(info)) {
      preparedAudio = createSpatialAudio(info);
      const ready = await preparedAudio.prepare(info.url, pos || 0);
      if (this._playRequest !== request || this.queue[this.index] !== meta) {
        preparedAudio.dispose();
        return;
      }
      if (!ready) {
        preparedAudio.dispose();
        preparedAudio = null;
        this.loading = false;
        const fb = info.autoSpatial || (info.level === 'dolby' || info.level === 'vivid' ? info.level : '');
        if (fb && fb !== fallbackFrom && (!isExternalSong(meta) || isBilibiliSong(meta) || isKugouSong(meta))) {
          this.playAt(i, { fallbackFrom: fb, pos });
          return;
        }
        toast(`「${meta.name}」空间音频软件解码失败`);
        emit('song');
        emit('state');
        return;
      }
    }
    this.urlInfo = info;
    this.loading = false;
    this.starting = true;
    warnHiRes(info);               // 192kHz/多声道档位：提示设备兼容性
    loadUrl(info.url, pos, preparedAudio);
    this.wantPlaying = true;
    // 匹配取址/软解流已完成前序准备或校验，可立即进入起播阶段。
    const startImmediately = !!preparedAudio || info.nativeAtmos || (nativeIOSAudio && info.format !== 'dash') || info.level === 'matched' || info.level === 'unblock' || (info.provider === 'kugou' && info.fallback) || info.provider === 'ytmusic';
    emit('stalling', true);
    const isCurrent = () => this._playRequest === request && this.urlInfo === info && this.starting;
    const startPlayback = async () => {
      if (!startImmediately) {
        await waitAhead(startTarget(), 8);
        if (!isCurrent()) return;
        const swap2 = swapLine(info);       // 预缓冲期间探测完成：起播前就换到最优线
        if (swap2) {
          info.url = swap2;
          loadUrl(swap2, pos);
          await waitAhead(startTarget(), 8);
        }
      }
      if (!isCurrent()) return;
      emit('stalling', false);
      if (this.wantPlaying) {
        const currentAudio = audio;
        currentAudio.play().catch(() => {
          if (this._playRequest !== request || audio !== currentAudio || !this.starting) return;
          if (currentAudio.error) return; // 音频错误由 error 处理器接管，包括 CORS 回退。
          this.starting = false;
          this.wantPlaying = false;
          emit('state');
          toast('点击播放键开始播放');
        });
      }
    };
    startPlayback();
    emit('song');
    emit('state');
    this.report();
    this.persist();
    this.updateMediaSession();
    this._heartEnsure();            // 队列快见底就提前续（心动模式）
  },

  report() {
    if (!auth.token || !this.meta) return;
    reportListeningPresence(true);
    if (!isKugouSong(this.meta) && !isQqSong(this.meta) && isExternalSong(this.meta)) return;
    lastTickT = -1;
    lastCastAt = 0;
    lastFlushAt = 0;
    const duration = Number(this.meta.duration);
    const firstSyncAt = duration > 0 ? Math.min(30000, Math.max(1000, Math.floor(duration / 2))) : 30000;
    const kugouId = isKugouSong(this.meta) ? this.meta.kugou_id : null;
    const qqMid = isQqSong(this.meta) ? this.meta.qq_mid : null;
    const start = kugouId ? kugouWrite('history.record', { id: kugouId })
      : qqMid ? qqV1Write('history.record', { id: qqMid })
      : api.recordPlay(this.meta);
    listenSession = {
      id: this.meta.ncm_id, kugouId, qqMid, base: settings.base, token: auth.token, totalMs: 0, sentMs: 0, firstSyncAt, relaySent: false,
      start: start.catch(() => null),
    };
  },

  /** 网易云「一起听」播放状态，与结束时的时长同步独立。 */
  async reportNcmState() {
    const session = listenSession;
    const threshold = Math.min(30000, this.durMs() / 2 || 30000);
    if (!session || session.kugouId || session.qqMid || session.token !== auth.token || session.relaySent || session.totalMs < threshold) return;
    session.relaySent = true;
    try {
      if (!this._relaySession) {
        this._relaySession = Array.from({ length: 12 },
          () => 'ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789'[Math.floor(Math.random() * 36)]).join('');
      }
      await api.ncm('/relay/play/state/submit', {
        id: session.id, sessionId: this._relaySession, progress: Math.floor(this.posMs() / 1000),
        playMode: 'list_loop', type: 'song', confirm: 1,
      });
    } catch { /* 忽略 */ }
  },

  // wantPlaying：我们「期望」的播放状态。系统打断（音频焦点被抢、锁屏瞬断、车机接管）
  // 会触发 pause，若不自动恢复就表现为「锁屏播放突然暂停」。
  wantPlaying: false,

  play() {
    if (this.playPending) return;
    if (!auth.token && !this.urlInfo) { promptLogin(); return; }
    if (!this.urlInfo) {
      // urlInfo 不持久化：重启后 restore() 只恢复了队列与元数据。
      // 此时按播放应当对**当前曲目**重新解析——原先只在 index === -1 时
      // 才 playAt(0)，index 有效时直接 return，表现为
      // 「退出软件重进后点迷你条/播放键没有任何反应」。
      if (this.index >= 0 && this.meta) this.playAt(this.index, { pos: this.pendingPosition / 1000 });
      else if (this.index === -1 && this.queue.length) this.playAt(0);
      return;
    }
    this.wantPlaying = true;
    reportListeningPresence(true);
    audio.play().catch(() => { /* 交由 paused 兜底重试 */ });
  },

  pause() {
    this.wantPlaying = false;
    clearListeningPresence();
    if (this.playPending) {
      this._playRequest?.abortController?.abort();
      this._playRequest = null;
      this.loading = false;
      this.starting = false;
      this.fallbackNotice = '';
      emit('stalling', false);
      emit('state');
    }
    audio.pause();
  },

  toggle() {
    if (this.playPending) return;
    if (this.audio.paused) this.play(); else this.pause();
  },

  next(auto = false) {
    if (auto && sleepTimer.check(true)) return;
    if (!this.queue.length) return;
    if (this.playMode === 'one' && auto) {
      if (clock()) { this.playAt(this.index); return; }   // 投屏中：重投同一首（不本地播放）
      flushListen(true);
      this.report();
      audio.currentTime = 0; audio.play(); return;
    }
    let i = this.index;
    if (this.playMode === 'shuffle') i = Math.floor(Math.random() * this.queue.length);
    else if (i + 1 >= this.queue.length) {
      if (this.playMode === 'order' && auto) { this.pause(); stopPlayback(); return; }
      i = 0;
    } else i++;
    this.playAt(i);
  },

  prev() {
    if (!this.queue.length) return;
    if (audio.currentTime > 4) { audio.currentTime = 0; return; }
    const i = this.playMode === 'shuffle'
      ? Math.floor(Math.random() * this.queue.length)
      : (this.index > 0 ? this.index - 1 : this.queue.length - 1);
    this.playAt(i);
  },

  seek(sec) { if (this.urlInfo && isFinite(sec)) audio.currentTime = sec; },

  /** 当前播放位置（毫秒）：投屏时取设备上报值，否则取本机音频。 */
  posMs() {
    const c = clock();
    if (c) return c.posMs;
    return this.urlInfo ? (this.audio.currentTime || 0) * 1000 : this.pendingPosition;
  },

  /** 当前曲目总长（毫秒）。 */
  durMs() {
    const c = clock();
    if (c && c.durMs > 0) return c.durMs;
    return (this.urlInfo && isFinite(this.audio.duration) && this.audio.duration > 0)
      ? this.audio.duration * 1000 : (this.meta && this.meta.duration) || 0;
  },

  /** 是否正在播放（投屏时以设备状态为准，否则看本机音频）。 */
  isPlaying() {
    const c = clock();
    return c ? c.playing : !this.audio.paused;
  },

  setPlayMode(mode) {
    this.playMode = mode;
    localStorage.setItem('cm.playMode', mode);
    emit('state');
  },

  async changeQuality(level, { clearEffect = false } = {}) {
    if (this.playPending) { toast('歌曲正在准备，请稍后切换音质'); return; }
    unlockSpatialAudio();
    const track = this.meta;
    if (!track) return;
    const prevQuality = settings.quality;
    const prevEffect = settings.effect;
    if (isQqSong(track)) qqQuality(level);
    const bili = isBilibiliSong(track);
    const selected = ++qualityRequest;
    discardQualityProbe();
    const request = this._playRequest;
    const isCurrent = () => this._playRequest === request && this.meta === track && qualityRequest === selected;
    if (bili && level === 'dolby' && !supportsBilibiliDolby()) {
      toast(hasAndroidAtmos() ? '当前设备未提供 Android 全景声解码器' : '当前浏览器不支持播放杜比全景声音轨');
      return;
    }
    const binaural = bili && level === BILI_BINAURAL.key;
    const immerse = !clearEffect && !isExternalSong(track) && prevEffect && prevEffect !== 'off' ? playLevel().immerse : undefined;
    let at = audio.currentTime;
    let wasPlaying = !audio.paused;
    let preparedAudio;
    try {
      if (binaural) {
        if (!supportsBinauralAudio()) throw new Error('当前浏览器无法使用软件双耳渲染');
        preparedAudio = qualityProbe = new BinauralAudio();
        toast('正在准备软件双耳音频');
      }
      let info = await resolveSongUrl(track, level, immerse);
      if (!isCurrent()) return;
      const betterQ = swapLine(info);        // 换档也落在锁定的最优线上
      if (betterQ) info.url = betterQ;
      if (isSpatialDecoderInfo(info)) {
        if (!preparedAudio) preparedAudio = qualityProbe = createSpatialAudio(info);
        const ready = await preparedAudio.prepare(info.url, audio.currentTime || 0);
        if (!isCurrent()) return;
        if (!ready) {
          discardQualityProbe();
          preparedAudio = null;
          if (bili) {
            if (level === 'dolby' || level === BILI_BINAURAL.key) throw new Error('软件双耳渲染启动失败，已保留原音质');
            info = await resolveSongUrl(track, 'standard');
          } else if (info.autoSpatial || level !== prevQuality) {
            const fbLevel = info.autoSpatial ? level : prevQuality;
            const fbOpts = info.autoSpatial ? { supportsDolby: false, supportsVivid: info.autoSpatial !== 'vivid' } : undefined;
            info = await resolveSongUrl(track, fbLevel, undefined, fbOpts);
          } else {
            throw new Error('空间音频软解启动失败，已保留原音质');
          }
          if (!isCurrent()) return;
        }
      } else if (bili) {
        if (info.level === 'dolby' && (!nativeIOSAudio || info.format === 'dash')) {
          let ready;
          if (info.nativeAtmos) {
            preparedAudio = qualityProbe = new AndroidAtmosAudio(info.url);
            ready = await preparedAudio.prepared;
          } else {
            ready = await probeDolbyAudio(info);
          }
          if (!isCurrent()) return;
          if (!ready && !info.nativeAtmos && info.format !== 'dash' && supportsDashDolby()) {
            info = await resolveSongUrl(track, 'dolby', undefined, { preferDash: true });
            if (!isCurrent()) return;
            ready = await probeDolbyAudio(info);
          }
          if (!isCurrent()) return;
          if (!ready) {
            if (level === 'dolby') throw new Error('杜比音轨无法播放，已保留原音质');
            info = await resolveSongUrl(track, 'standard');
          }
        }
      }
      if (!isCurrent()) return;
      at = audio.currentTime;
      wasPlaying = !audio.paused;
      if (bili && !binaural) bilibiliQuality(level);
      if (isKugouSong(track)) kugouQuality(level);
      if (!isQqSong(track) && !isKugouSong(track) && !bili) {
        if (clearEffect) settings.effect = 'off';
        if (clearEffect || settings.effect === 'off') settings.quality = level;
      }
      this.urlInfo = info;
      loadUrl(info.url, at, preparedAudio); // 换档保留播放位置
      if (preparedAudio) preparedAudio = qualityProbe = null;
      if (wasPlaying) {            // 换档同样先攒少量余量再续播
        emit('stalling', true);
        const cur = info;
        (info.nativeAtmos || info.binaural || info.av3a ? Promise.resolve() : waitAhead(8, 6)).then(() => {
          if (this.urlInfo !== cur) return;
          emit('stalling', false);
          audio.play().catch(() => {});
        });
      }
      emit('song');
      const label = info.binaural ? (isBilibiliSong(track) ? BILI_BINAURAL.label : '杜比全景声 · OpenJOC')
        : info.av3a ? '臻音全景声 · AV3A'
        : info.provider === 'bilibili' && info.level === 'standard' ? 'AAC'
        : isKugouSong(track) ? info.type.toUpperCase() + (info.br ? ` · ${Math.round(info.br / 1000)} kbps` : '')
        : tierLabel(info.level);
      toast(`音质：${label}`);
    } catch (e) { if (isCurrent()) toast(e.message); }
    finally { if (preparedAudio && qualityProbe === preparedAudio) discardQualityProbe(); }
  },

  persist() {
    if (queueRestoreEnabled()) {
      saveCheckpoint(checkpointScope, this.queue, this.index, this.posMs());
    }
    checkpointAt = Date.now();
  },
  restore() {
    if (!queueRestoreEnabled()) return;
    const saved = readCheckpoint(checkpointScope, auth.accounts().length === 1);
    if (!saved) return;
    this.queue = saved.queue;
    this.index = saved.index;
    this.meta = saved.queue[saved.index];
    this.pendingPosition = saved.posMs;
  },
  clearCheckpoint() {
    saveCheckpoint(checkpointScope, [], -1, 0);
  },

  updateMediaSession() {
    if (!this.meta) return;
    const b = window.NativeApi;
    // App 内：走原生 MediaSession（通知栏常驻媒体信息 + 蓝牙 AVRCP 曲目/进度）
    if (b && b.mediaMeta) {
      try {
        // 时长单位是毫秒：meta.duration 来自 NCM 的 dt（本就为 ms），不可再乘 1000
        // （曾错乘一次 → 蓝牙/车机把 9 分 36 秒的歌显示成 160 小时）；
        // 优先用 <audio> 实测时长（更准，且能纠正元数据缺失/偏差）
        const durMs = Math.round(isFinite(audio.duration) && audio.duration > 0
          ? audio.duration * 1000
          : (this.meta.duration || 0));
        b.mediaMeta(this.meta.name || '', this.meta.artists || '', this.meta.album || '',
          durMs, this.meta.pic || '');
        b.mediaState(!audio.paused, Math.round(audio.currentTime * 1000));
        return;
      } catch { /* 桥异常时回退浏览器 MediaSession */ }
    }
    updateBrowserMediaSession(this);
  },

  /** 原生 MediaSession 播放态同步（通知按钮态/蓝牙进度）。App 外静默。 */
  pushMediaState() {
    const b = window.NativeApi;
    if (b && b.mediaState) {
      try { b.mediaState(!audio.paused, Math.round(audio.currentTime * 1000)); } catch { /* 忽略 */ }
    }
    updateBrowserMediaState(this);
  },

  get audio() { return audio; },
  syncSpatialRenderMode() {
    return audio instanceof Av3aAudio ? audio.syncRenderMode() : false;
  },
};

function queueRestoreEnabled() {
  try { return localStorage.getItem('cm.restoreQueue') !== '0'; } catch { return false; }
}

function switchPlaybackAccount() {
  const next = auth.scope;
  if (next === checkpointScope) return;
  player.persist();
  checkpointScope = '';
  sleepTimer.cancel();
  player.clearQueue();
  player._heartPidCache = null;
  player._relaySession = '';
  checkpointScope = next;
  player.restore();
  emit('song');
  emit('state');
}
window.addEventListener('cm-authchange', switchPlaybackAccount);
window.addEventListener('pageshow', switchPlaybackAccount);
window.addEventListener('storage', event => {
  if (!event.key || ['cm.token', 'cm.user', 'cm.authRealm', 'cm.base', 'cm.secure'].includes(event.key)) switchPlaybackAccount();
});

// ---------- 实际收听时长（给「听歌时长」统计用）----------
// 旧口径是"开始播放就把整首时长记进去"：跳歌按整首计（虚高），同一首重播只留最后一条
// 记录（虚低），跟真实收听无关。现在只统计**真的在播**的时间：
//   · timeupdate 按 currentTime 的前进量累加；暂停、拖动、后台挂起都不计
//   · 达到首次收听门槛后上报，之后每新增约 30s 上报；暂停、切歌、结束和页面隐藏时补报
//   · 投屏时本机 audio 不前进，改由 tick()（投屏侧驱动）按设备播放态用墙钟累计
let listenSession = null;    // 每次播放独立累计，切歌后的响应只修改原播放
let lastTickT = -1;          // 上次 timeupdate 的 currentTime（秒）
let lastFlushAt = 0;
let lastCastAt = 0;
let listeningHeartbeatAt = 0;

function listeningPayload(meta, urlInfo) {
  let platform = 'netease';
  if (isQqSong(meta)) platform = 'qqmusic';
  else if (isKugouSong(meta)) platform = 'kugou';
  else if (isBilibiliSong(meta)) platform = 'bilibili';
  else if (urlInfo?.provider === 'ytmusic') platform = 'ytmusic';
  const trackId = String(meta.qq_mid || meta.kugou_id || meta.bili_bvid || meta.ncm_id || '');
  return {
    platform,
    client: 'web',
    trackId,
    name: String(meta.name || ''),
    artists: String(meta.artists || ''),
    album: String(meta.album || ''),
    pic: String(meta.pic || ''),
    duration: Math.max(0, Math.round(Number(meta.duration) || 0)),
  };
}

function reportListeningPresence(force = false) {
  if (!auth.token || !player.meta) return;
  const now = Date.now();
  if (!force && listeningHeartbeatAt && now - listeningHeartbeatAt < 120000) return;
  listeningHeartbeatAt = now;
  api.reportListeningStatus(listeningPayload(player.meta, player.urlInfo)).catch(() => {});
}

function clearListeningPresence() {
  if (!auth.token) return;
  listeningHeartbeatAt = 0;
  api.clearListeningStatus().catch(() => {});
}

function accumulateLocal(el) {
  if ((el.paused && !el.ended) || el.seeking) { lastTickT = el.currentTime; return; }
  const t = el.currentTime;
  if (listenSession && lastTickT >= 0 && t > lastTickT) {
    const d = (t - lastTickT) * 1000;
    // 单次跳变过大（后台被挂起后恢复、时钟抖动）不计，否则会凭空多出时长
    if (d <= 3000) listenSession.totalMs += d;
  }
  lastTickT = t;
}

function accumulateCast() {
  const c = clock();
  const now = Date.now();
  if (listenSession && c && c.playing) {
    const d = now - lastCastAt;
    if (lastCastAt && d > 0 && d <= 5000) listenSession.totalMs += d;
  }
  lastCastAt = now;
}

/** 发送本次播放的累计毫秒数。结束请求带上全量，即使上一笔进度还在路上也能结算。 */
async function flushListen(finished = false) {
  const session = listenSession;
  if (finished) listenSession = null;
  if (!session || session.token !== auth.token || session.base !== settings.base) return;
  const totalMs = Math.round(session.totalMs);
  const previousMs = session.sentMs;
  if (finished ? !totalMs : totalMs - previousMs < 1000) return;
  session.sentMs = totalMs;
  const started = await session.start;
  if (!started || session.token !== auth.token || session.base !== settings.base) return;
  const playId = started.playId;
  const body = playId ? { playId, totalMs, finished } : { ms: totalMs - previousMs };
  if (!playId && body.ms <= 0) return;
  try {
    if (session.kugouId) await kugouWrite('history.record', { id: session.kugouId, playId, elapsedMs: totalMs });
    else if (session.qqMid) await qqV1Write('history.record', { id: session.qqMid, playId, elapsedMs: totalMs });
    else await api.reportListen(session.id, body);
  }
  catch { if (session.sentMs === totalMs) session.sentMs = previousMs; }
}

/** 按实际累计量上报，避免缓冲或事件延迟让首次同步多等一轮。 */
function maybeFlushListen() {
  const session = listenSession;
  if (!audio.paused && auth.token && player.meta) reportListeningPresence(false);
  if (!session || session.token !== auth.token) return;
  const target = session.sentMs < session.firstSyncAt
    ? Math.max(session.firstSyncAt, session.sentMs + 1000)
    : session.sentMs + 30000;
  const now = Date.now();
  if (session.totalMs < target || (lastFlushAt && now - lastFlushAt < 5000)) return;
  lastFlushAt = now;
  flushListen();
}

// ---------- 播放抗卡顿（缓冲可视化 / 卡顿自愈 / 下一首预取）----------
// 网络抖动是移动端最主要的"听着听着顿一下"来源。这里做三件事：
//   ① 把浏览器真实缓冲到的位置暴露给 UI（进度条上画出已缓冲区间）；
//   ② 卡住不动超过 6s 就**用新地址在原位置续播**（签名地址失效/连接半死都能救回来），
//      而不是直接跳下一首；
//   ③ 提前解析下一首的播放地址并按网络情况悄悄预拉，切歌时省掉一次往返。
let bufPct = 0;              // 已缓冲到的百分比（相对总时长）
let stallTimer = 0;
let lastPos = 0;
let recovering = false;
let stallNotified = false;

// ---------- 实际请求档位 ----------
// v1.28.28：自动降级机制已按站长要求移除（旧设计见 git 历史：同一首歌第二次
// 卡顿起逐级降档 + 断流前主动降档 + 好转回升）。现在档位完全由用户设置决定，
// 弱线时依靠换线自愈 + 预缓冲兜底，绝不悄悄改用户的音质。
/** 实际请求档位 = 用户设置的档位（自动/手动皆原样）。 */
function effectiveLevel() {
  return playLevel();
}

function updateBufPct() {
  try {
    const d = audio.duration;
    if (!d || !isFinite(d) || !audio.buffered || !audio.buffered.length) { bufPct = 0; return; }
    const t = audio.currentTime;
    let end = 0;
    // 优先取「包含当前播放位置」的那段缓冲的末端：多段 Range 时这才是用户理解的"缓存到哪"
    for (let i = 0; i < audio.buffered.length; i++) {
      if (audio.buffered.start(i) <= t + .25 && t <= audio.buffered.end(i) + .25) end = audio.buffered.end(i);
    }
    if (!end) end = audio.buffered.end(audio.buffered.length - 1);
    bufPct = Math.max(0, Math.min(100, (end / d) * 100));
  } catch { bufPct = 0; }
}

/** 卡顿看门狗：只在"想播却在等待"时武装，位置一前进就解除。 */
function armStallWatch() {
  clearTimeout(stallTimer);
  lastPos = audio.currentTime || 0;
  stallTimer = setTimeout(() => {
    stallTimer = 0;
    if (!player.wantPlaying || audio.paused) return;
    if (Math.abs((audio.currentTime || 0) - lastPos) < .3) recoverStalled();
  }, isSpatialAudio(audio) ? 15000 : 6000);
}
function clearStallWatch() {
  if (stallTimer) { clearTimeout(stallTimer); stallTimer = 0; }
  if (stallNotified) { stallNotified = false; emit('stalling', false); }
}

/** 卡顿自愈：重新解析地址并在**原位置**续播（比"卡住就跳下一首"体面得多）。 */
async function recoverStalled() {
  if (recovering || player.loading || !player.meta || !player.urlInfo) return;
  if (isSpatialAudio(audio)) { audio.fail(); return; }
  const request = player._playRequest;
  recovering = true;
  if (!stallNotified) { stallNotified = true; emit('stalling', true); }
  // 先把「这条 CDN 线卡了」报给服务端：它据此在换线时避开这条线
  // （fire-and-forget，失败也绝不影响自愈本身）。
  const stalledHost = (player.urlInfo && player.urlInfo.host) || '';
  if (stalledHost && !isQqSong(player.meta) && player.urlInfo?.provider !== 'qqmusic') {
    try {
      api.songFeedback({
        id: player.meta.ncm_id, host: stalledHost, event: 'stall',
        level: (player.urlInfo && player.urlInfo.level) || '', playedMs: Math.round((audio.currentTime || 0) * 1000),
      }).catch(() => {});
    } catch { /* 忽略 */ }
  }
  try {
    const at = audio.currentTime || 0;
    const _pl3 = isBilibiliSong(player.meta) ? { level: bilibiliQuality() } : isQqSong(player.meta) ? { level: qqQuality() } : isKugouSong(player.meta) ? { level: kugouQuality() } : playLevel();
    // refresh:1 = 让服务端**换一条 CDN 线**（毫秒级；旧行为是返回缓存里同一条坏地址，
    // 于是每 6 秒重试一次同一条线，用户看到的就是"一直卡"）。档位保持用户所选不变。
    // refresh 重拿地址：已锁定线路时带 host 在**同一条最优线**上重连（新签名/新连接，
    // 不让服务端轮换到别的线）；未锁定（刚进站还没测完）时由服务端换线兜底
    const pin = network.cdn === 'auto' ? (lineBest.byFam[famOf(((player.urlInfo || {}).host) || '')] || '') : '';
    const info = await resolveSongUrl(player.meta, _pl3.level, _pl3.immerse, {
      refresh: true, host: pin, ...request?.qualityOptions,
    });
    if (player._playRequest !== request) return;
    const betterR = swapLine(info);
    if (betterR) info.url = betterR;
    player.urlInfo = info;
    loadUrl(info.url, at);
    if (player.wantPlaying) {
      // 续播前攒少量余量（刚追尾卡过，但别再让用户等半分钟）
      // （recover 持有 stallNotified，等待期间 UI 一直显示「缓冲中」）
      await waitAhead(8, 6);
      if (player.wantPlaying && player.urlInfo === info) audio.play().catch(() => {});
    }
    if (player._playRequest === request) toast('网络波动，已切换线路并在原位置续播');
  } catch { /* 自愈失败：交给上层失败计数与跳曲逻辑 */ }
  finally {
    recovering = false;
    if (player._playRequest === request && stallNotified) clearStallWatch();
  }
}

// ---------- 音频元素事件（集中绑定；元素被 CORS 回退重建时重新绑定）----------
let lastMediaPushSec = -1;
let resumeTimer = 0, resumeTries = 0;
let errStreak = 0;

function bindAudio(el) {
  if (el instanceof AndroidAtmosAudio) el.addEventListener('focuslost', () => {
    if (el === audio) player.wantPlaying = false;
  });
  el.addEventListener('ended', () => {
  if (el !== audio) return;      // 已丢弃的旧元素：事件一律忽略
  accumulateLocal(el);
  flushListen(true);
  player.next(true);
});
  el.addEventListener('timeupdate', () => {
  if (el !== audio) return;      // 已丢弃的旧元素：事件一律忽略
    sleepTimer.check();
    if (player.urlInfo && Date.now() - checkpointAt >= 10000) player.persist();
    updateBufPct();
    emit('time');
    accumulateLocal(el);
    maybeFlushListen();
    if (stallNotified) { stallNotified = false; emit('stalling', false); }   // 位置前进了 = 卡顿结束
    if (stallTimer) clearStallWatch();
    // 余量充足才预取下一首（v1.28.26）：要求前方余量 ≥ min(45s, 剩余时长 30%)。
    // 快线歌中段就绪、慢线（余量攒不起来）自动让路——不抢带宽从阈值自然导出。
    if (el.buffered && el.buffered.length && el.duration && isFinite(el.duration)) {
      const ahead = el.buffered.end(el.buffered.length - 1) - el.currentTime;
      const remain = el.duration - el.currentTime;
      if (el.currentTime > 10 && ahead >= Math.min(45, remain * 0.3)) player._prefetchNext();
    }
    // 蓝牙/通知进度：每 5s 同步一次（AVRCP 由系统按 playbackState 自推进度，无需逐帧）
    const sec = Math.floor(el.currentTime);
    if (!el.seeking && sec !== lastMediaPushSec && sec % 5 === 0) {
      lastMediaPushSec = sec;
      player.pushMediaState();
      player.reportNcmState();
    }
  });
  el.addEventListener('waiting', () => {
    if (el !== audio) return;
    // 缓冲等待：先让 UI 说话（"缓冲中"），6s 还没动静才自愈
    if (!stallNotified) { stallNotified = true; emit('stalling', true); }
    armStallWatch();
  });
  el.addEventListener('stalled', () => {
    if (el !== audio) return;
    armStallWatch();                   // 上游断流：同样交给看门狗
  });
  el.addEventListener('canplay', () => {
    if (el !== audio) return;
    clearStallWatch();
  });
  el.addEventListener('progress', () => {
    if (el !== audio) return;
    updateBufPct();
    emit('buffer');                    // 让进度条重画已缓冲区间
  });
  el.addEventListener('play', () => {
  if (el !== audio) return;      // 已丢弃的旧元素：事件一律忽略
    if (!listenSession && player.urlInfo && !player.loading) player.report();
    lastTickT = el.currentTime;
    wave.resume();                     // 用户手势后恢复音频上下文
    watchGraph();                      // 后台/系统挂起上下文时兜底（否则会没声音）
    player.wantPlaying = true;
    clearTimeout(resumeTimer); resumeTries = 0;
    errStreak = 0;                     // 真正开始播放了：连续失败计数清零
    emit('state'); keepAlive(true); player.updateMediaSession(); player.pushMediaState();
  });
  el.addEventListener('playing', () => {
    if (el !== audio) return;
    wave.resume();
    if (el.crossOrigin && !graphEl && !vizUnsupported && !vizDegraded) {
      buildGraph(el);
    } else if (isSpatialAudio(el)) {
      notifyWaveReady();
    }
    if (!player.starting) return;
    player.starting = false;
    emit('state');
  });
  el.addEventListener('pause', () => {
  if (el !== audio) return;      // 已丢弃的旧元素：事件一律忽略
    flushListen();                     // 暂停即结账：暂停期间的时间本来就不该计入
    if (player.urlInfo) player.persist();
    emit('state'); player.pushMediaState();
    // 注意：暂停不改保活状态——锁屏/系统音频焦点抖动会触发 pause，
    // 此时若释放唤醒锁+停前台服务，进程可能在息屏下被冻结，出现「突然暂停且不再恢复」。
    if (player.wantPlaying && !player.audio.ended) scheduleResume();
  });
  el.addEventListener('seeked', () => {
  if (el !== audio) return;      // 已丢弃的旧元素：事件一律忽略
  emit('seeked');
  player.pushMediaState();
  if (player.urlInfo) player.persist();
});
  el.addEventListener('ratechange', () => { if (el === audio) player.pushMediaState(); });
  el.addEventListener('loadedmetadata', () => {
    if (el !== audio) return;      // 已丢弃的旧元素：事件一律忽略
    if (el instanceof AndroidAtmosAudio) emit('song');
    if (el._corsProbeHost) {
      // 无 CORS 重试成功走到 loadedmetadata，才确认该域名确实缺 CORS 头（5 分钟后允许重试）
      const failedHost = el._corsProbeHost;
      el._corsProbeHost = '';
      if (failedHost && failedHost !== hostOf(settings.base)) {
        corsFailHosts[failedHost] = Date.now() + CORS_FAIL_TTL_MS;
      }
    }
    // 带 crossOrigin 能走到 loadedmetadata = 该音源 CORS 干净；必须无条件清除 corsPending，
    // 否则同一元素切下一首时因 graphEl === el 导致 corsPending 残留、后续任意报错都会误拉黑域名！
    if (el.crossOrigin) {
      corsPending = null;
      if (graphEl !== el && !vizUnsupported && !vizDegraded) {
        if (buildGraph(el)) wave.resume();
      }
    }
    if (isFinite(el.duration) && el.duration > 0) player.updateMediaSession();
  });
  el.addEventListener('error', () => {
    if (el !== audio) return;      // 已丢弃的旧元素：事件一律忽略
    // ① CORS 回退：带 crossOrigin 加载失败 → 去掉 crossOrigin 重试一次，**保证有声音**；
    //    只有无 CORS 重试真能加载成功时才记入 corsFailHosts（防止 403/断网误拉黑 CDN）。
    if (corsPending && el === audio) {
      const pend = corsPending; corsPending = null;
      const volume = el.volume, muted = el.muted, rate = el.playbackRate;
      teardownGraph({ keepContext: true });
      disposeAudio(el);
      const fresh = makeAudio();
      audio = fresh;
      fresh.volume = volume; fresh.muted = muted;
      fresh.defaultPlaybackRate = rate; fresh.playbackRate = rate;
      fresh.crossOrigin = null;
      fresh._corsProbeHost = pend.host;
      songTraffic.attach(fresh, player.urlInfo, pend.url, trafficPlatformHint(player.meta, player.urlInfo));
      fresh.src = pend.url;
      if (pend.pos > 0) { try { fresh.currentTime = pend.pos; } catch (e) { /* 忽略 */ } }
      if (player.wantPlaying) fresh.play().catch(() => scheduleResume());
      return;                       // 不计入连续失败熔断
    }
    if (!player.urlInfo) return;
    if (isSpatialAudio(el)) {
      const fb = player.urlInfo.autoSpatial || player.urlInfo.level;
      if (isBilibiliSong(player.meta)) {
        toast('软件双耳播放中断，正在切回 AAC');
        player.changeQuality('standard');
      } else if (fb === 'dolby' || fb === 'vivid') {
        toast(`${fb === 'dolby' ? '杜比全景声' : '臻音全景声'}软解中断，正在切换音质`);
        player.playAt(player.index, { fallbackFrom: fb, pos: el.currentTime || 0 });
      } else {
        player.next(true);
      }
      return;
    }
    if (player.urlInfo.proxyUrl && !player.urlInfo._proxyFallbackUsed) {
      const fallbackPos = el.currentTime > 0 ? el.currentTime : (player.urlInfo._loadPos || 0);
      player.urlInfo._proxyFallbackUsed = true;
      player.urlInfo.url = player.urlInfo.proxyUrl;
      player.urlInfo.delivery = 'proxy';
      player.urlInfo.host = '';
      el._corsProbeHost = '';
      loadUrl(player.urlInfo.url, fallbackPos);
      if (player.wantPlaying) audio.play().catch(() => scheduleResume());
      return;
    }
    if (player.starting) {
      player.starting = false;
      emit('stalling', false);
      emit('state');
    }
    if (player.urlInfo.provider === 'qqmusic' && player.urlInfo.fallback) {
      toast('QQ 音乐回退源不可用，正在回退至酷狗概念版…');
      player.playAt(player.index, { fallbackFrom: 'qqmusic', pos: el.currentTime || 0 });
      return;
    }
    if (player.urlInfo.provider === 'kugou' && player.urlInfo.fallback) {
      toast('酷狗概念版回退源不可用，正在回退至 YouTube Music…');
      player.playAt(player.index, { fallbackFrom: 'kugou', pos: el.currentTime || 0 });
      return;
    }
    if (player.urlInfo.provider === 'ytmusic' && player.urlInfo.fallback) {
      toast('当前源不可用，正在回退其它源，请耐心等待…');
      player.playAt(player.index, { fallbackFrom: 'ytmusic', pos: el.currentTime || 0 });
      return;
    }
    if (player.urlInfo.autoSpatial) {
      if (isBilibiliSong(player.meta) && player.urlInfo.level === 'dolby') {
        toast('杜比音轨无法播放，正在切回 AAC');
      }
      player.playAt(player.index, { fallbackFrom: player.urlInfo.autoSpatial, pos: el.currentTime || 0 });
      return;
    }
    errStreak++;
    const cap = Math.min(3, Math.max(1, player.queue.length));
    if (errStreak >= cap) {
      errStreak = 0;
      player.wantPlaying = false;
      toast('连续播放失败，已停止（请检查网络后重试）');
      return;
    }
    toast('播放出错，尝试下一首');
    player.next(true);
  });
  el.addEventListener('spatialrendermode', event => {
    if (el !== audio || !event.detail?.auto) return;
    const modeLabel = event.detail.mode === 'stereo'
      ? '已自动切换为外放模式（立体声缩混）'
      : '已自动切换为耳机模式（双耳 HRTF）';
    const rawDev = String(event.detail.label || '').trim();
    const devSuffix = rawDev ? ` · ${rawDev.length > 20 ? rawDev.slice(0, 19) + '…' : rawDev}` : '';
    toast(modeLabel + devSuffix);
  });
}

// 时长此时才实测可得：重推一次元数据，蓝牙/车机拿到准确曲长（避免用估计值或被旧值卡住）

// 意外暂停自动恢复：系统抢焦点/锁屏瞬断后重新起播（最多 3 次，间隔递增）
function scheduleResume() {
  if (resumeTries >= 3) return;
  resumeTries++;
  clearTimeout(resumeTimer);
  resumeTimer = setTimeout(() => {
    if (player.wantPlaying && player.audio.paused && player.urlInfo) {
      player.audio.play().catch(() => scheduleResume());
    }
  }, 600 * resumeTries);
}

// 后台保活：有正在播放的曲目就保持前台服务（含暂停态——便于锁屏随时恢复），
// 仅在队列播完/清空/主动停止时释放
function keepAlive(on) {
  try { window.NativeApi && window.NativeApi.keepAlive && window.NativeApi.keepAlive(on); } catch { /* 非 App 环境 */ }
}

/** 真正停止播放（队列播完且不循环 / 清空队列）：释放前台服务与唤醒锁。 */
export function stopPlayback() {
  flushListen(true);
  discardQualityProbe();
  player._playRequest?.abortController?.abort();
  player._playRequest = null;
  player.loading = player.starting = false;
  player.fallbackNotice = '';
  player.wantPlaying = false;
  clearTimeout(resumeTimer);
  clearStallWatch();
  keepAlive(false);
  updateBrowserMediaState(player, 'none');
  emit('state');
}
// 连续播放失败熔断：error 会 next() 换下一首，但若整队都解析失败
// （上游风控/断网）会无限循环「解析→失败→换下一首」刷爆接口与提示。
// 超过 3 次（或绕完整个队列）即停下并说明原因。

// 调试/测试入口
window.__cmPlayer = { get audio() { return audio; }, player, wave };

// 支持 Audio Session 的浏览器显式声明持续媒体播放，而非可被后台挂起的环境音。
try { if (navigator.audioSession) navigator.audioSession.type = 'playback'; } catch { /* 不支持时使用媒体元素 */ }

// MDUI 主色（品牌紫）
if (mdui.setColorScheme) mdui.setColorScheme('#6750A4');
