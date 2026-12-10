// Audio output device detection & classification for auto switching between headphone (binaural HRTF) and speaker (stereo ITU 2.0).
import { settings } from './api.js';

const OS_PREFIX_RE = /^(?:default|communications|默认|通讯)\s*[-:：]\s*/i;

const STEREO_SPEAKER_RE = new RegExp(
  [
    'bluetooth\\s+speakers?',
    '\\bspeakers?\\b',
    '\\bsoundbar\\b',
    '\\bhomepod\\b',
    '\\becho\\s*dot\\b',
    '\\bsonos\\b',
    '\\bmarshall\\b',
    '\\bjbl\\s+(?:flip|charge|pulse|go|boombox|xtreme|clip|partybox)\\b',
    '\\bbose\\s+soundlink\\b',
    'built-in\\s+output',
    'internal\\s+speakers?',
    '(?:macbook|imac|laptop).*speaker',
    '\\bmonitor\\b',
    'display\\s+audio',
    '\\bdisplayport\\b',
    '\\bhdmi\\b',
    '\\btv\\s+audio\\b',
    '蓝牙音箱',
    '蓝牙音响',
    '内置扬声器',
    '扬声器',
    '外放',
    '音箱',
    '音响',
    '功放',
    '电视',
    '显示器',
  ].join('|'),
  'i',
);

const BINAURAL_HEADPHONE_RE = new RegExp(
  [
    '\\bheadphones?\\b',
    '\\bheadsets?\\b',
    '\\bearphones?\\b',
    '\\bearbuds?\\b',
    '\\bearpieces?\\b',
    '\\bairpods?\\b',
    '\\bpods\\b',
    '\\bbuds\\b',
    '\\bfreebuds\\b',
    '\\bfreeclip\\b',
    '\\benco\\b',
    '\\bwf-1000',
    '\\bwh-1000',
    '\\bwh-ch',
    '\\bxm[3-6]\\b',
    '\\bquietcomfort\\b',
    '\\bqc\\d+\\b',
    '\\bsoundcore\\b',
    '\\bbeats\\b',
    '\\bjabra\\b',
    '\\bshokz\\b',
    '\\baftershokz\\b',
    '\\bsennheiser\\b',
    '\\bhd\\s?\\d{3}\\b',
    '\\bbeyer',
    '\\bdt\\s?\\d{3}\\b',
    '\\bath-m',
    '\\bkoss\\b',
    '\\bmoondrop\\b',
    '\\bfiio\\b',
    '\\btruthear\\b',
    '\\biem\\b',
    '\\bin-ear\\b',
    '\\bover-ear\\b',
    '\\bon-ear\\b',
    '\\btws\\b',
    '\\ba2dp\\b',
    '\\bhands-free\\b',
    '头戴式?耳机',
    '半?入耳式?耳机',
    '骨传导耳机',
    '真无线',
    '耳机',
    '头戴',
    '入耳',
    '半入耳',
    '耳麦',
    '耳塞',
    '听筒',
    '骨传导',
    '挂耳',
    '颈挂',
  ].join('|'),
  'i',
);

const GENERIC_BT_RE = /\bbluetooth\b|\bbt\s+audio\b|\bwireless\s+audio\b|蓝牙/i;
const GENERIC_BUILTIN_RE = /\bbuilt-in\b|\binternal\b|\bline\s*out\b|内置/i;

const INITIAL_STATE = {
  mode: 'binaural',
  detected: 'unknown',
  label: '',
  labelsAvailable: false,
  permissionDenied: false,
};

let currentState = { ...INITIAL_STATE };
const listeners = new Set();
let boundMediaDevices = null;
let deviceChangeTimer = 0;

export function stripOutputPrefix(label) {
  return String(label || '').replace(OS_PREFIX_RE, '').trim();
}

export function classifyAudioOutputLabel(label) {
  const clean = stripOutputPrefix(label);
  if (!clean) return null;
  if (STEREO_SPEAKER_RE.test(clean)) return 'stereo';
  if (BINAURAL_HEADPHONE_RE.test(clean)) return 'binaural';
  if (GENERIC_BT_RE.test(clean)) return 'binaural';
  if (GENERIC_BUILTIN_RE.test(clean)) return 'stereo';
  return null;
}

export function detectActiveOutputDevice(devices) {
  const outputs = Array.isArray(devices)
    ? devices.filter(d => d && d.kind === 'audiooutput')
    : [];
  const labelsAvailable = outputs.some(d => String(d.label || '').trim().length > 0);
  const def = outputs.find(d => d.deviceId === 'default');
  let candidates;
  if (def) {
    candidates = [def];
    if (def.groupId) {
      candidates.push(
        ...outputs.filter(d => d.groupId === def.groupId && d.deviceId !== 'default' && d.deviceId !== 'communications'),
      );
    }
  } else {
    candidates = outputs.filter(d => d.deviceId !== 'communications');
  }

  let matchedLabel = '';
  let matchedMode = null;
  let fallbackLabel = '';
  for (const item of candidates) {
    const clean = stripOutputPrefix(item.label);
    if (!clean) continue;
    if (!fallbackLabel) fallbackLabel = clean;
    const mode = classifyAudioOutputLabel(clean);
    if (mode) {
      matchedLabel = clean;
      matchedMode = mode;
      break;
    }
  }

  return {
    mode: matchedMode || 'binaural',
    detected: matchedMode || 'unknown',
    label: matchedLabel || fallbackLabel,
    labelsAvailable,
  };
}

export function getSpatialOutputState() {
  return { ...currentState };
}

function setSpatialOutputState(next) {
  const changed = next.mode !== currentState.mode ||
    next.detected !== currentState.detected ||
    next.label !== currentState.label ||
    next.labelsAvailable !== currentState.labelsAvailable ||
    next.permissionDenied !== currentState.permissionDenied;
  currentState = next;
  if (changed) {
    const snapshot = getSpatialOutputState();
    for (const fn of Array.from(listeners)) {
      try { fn(snapshot); } catch { /* Listener errors must not break device watching. */ }
    }
  }
  return getSpatialOutputState();
}

export async function probeSpatialOutput({ requestPermission = false } = {}) {
  const mediaDevices = typeof navigator !== 'undefined' ? navigator.mediaDevices : null;
  if (!mediaDevices?.enumerateDevices) {
    return getSpatialOutputState();
  }

  let permissionDenied = currentState.permissionDenied;
  let detected = detectActiveOutputDevice(await mediaDevices.enumerateDevices().catch(() => []));

  if (requestPermission && !detected.labelsAvailable && typeof mediaDevices.getUserMedia === 'function') {
    let stream = null;
    try {
      stream = await mediaDevices.getUserMedia({ audio: true });
      permissionDenied = false;
      detected = detectActiveOutputDevice(await mediaDevices.enumerateDevices().catch(() => []));
    } catch {
      permissionDenied = true;
    } finally {
      try {
        stream?.getTracks?.().forEach(track => track.stop());
      } catch { /* Ignore track stop errors. */ }
    }
  } else if (detected.labelsAvailable) {
    permissionDenied = false;
  }

  return setSpatialOutputState({
    ...detected,
    permissionDenied,
  });
}

function onDeviceChange() {
  clearTimeout(deviceChangeTimer);
  deviceChangeTimer = setTimeout(() => {
    probeSpatialOutput().catch(() => {});
  }, 250);
}

function ensureDeviceWatch() {
  const mediaDevices = typeof navigator !== 'undefined' ? navigator.mediaDevices : null;
  if (!mediaDevices?.addEventListener) return;
  if (boundMediaDevices === mediaDevices) return;
  if (boundMediaDevices?.removeEventListener) {
    boundMediaDevices.removeEventListener('devicechange', onDeviceChange);
  }
  mediaDevices.addEventListener('devicechange', onDeviceChange);
  boundMediaDevices = mediaDevices;
}

export function watchSpatialOutput(listener) {
  if (typeof listener !== 'function') return () => {};
  listeners.add(listener);
  ensureDeviceWatch();
  return () => {
    listeners.delete(listener);
    if (!listeners.size) {
      clearTimeout(deviceChangeTimer);
      deviceChangeTimer = 0;
      if (boundMediaDevices?.removeEventListener) {
        boundMediaDevices.removeEventListener('devicechange', onDeviceChange);
      }
      boundMediaDevices = null;
    }
  };
}

export function resolveEffectiveRenderMode(pref = settings.spatialRender) {
  if (pref === 'stereo' || pref === 'binaural') return pref;
  return currentState.mode === 'stereo' ? 'stereo' : 'binaural';
}

export function spatialRenderSummary(pref = settings.spatialRender, state = currentState) {
  if (pref === 'binaural') return '耳机（双耳 HRTF）';
  if (pref === 'stereo') return '外放（立体声缩混）';
  if (state.detected === 'stereo') return '自动 · 外放（立体声缩混）';
  if (state.detected === 'binaural') return '自动 · 耳机（双耳 HRTF）';
  if (!state.labelsAvailable) return '自动（点击授权识别）';
  return '自动（默认耳机）';
}
