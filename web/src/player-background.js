import { GLOW_DEFAULTS, GLOW_FIELDS, readGlow, saveGlow } from './glow-preferences.js';
import { renderGlowPreview } from './player-glow.js';
import { mdui } from './md.js';
import { blobToBase64, shrinkImage } from './api.js';
import { coverColors, toast } from './ui.js';

const MODE_KEY = 'cm.playerBgMode';
const IMAGE_KEY = 'cm.playerBgImage';
const BLUR_KEY = 'cm.playerBgBlur';
const SPEED_KEY = 'cm.bgSpeed';
const MODES = [
  ['frosted', '封面毛玻璃'],
  ['flow', '流动背景'],
  ['custom', '自定义图片'],
  ['solid', '纯色'],
];
const SPEED_MIN = 0.5, SPEED_MAX = 2;
const savedSpeed = Number(localStorage.getItem(SPEED_KEY));
let speed = savedSpeed >= SPEED_MIN && savedSpeed <= SPEED_MAX ? savedSpeed : 1;
// Switch existing profiles once, including old flow/zero-blur defaults.
// Keep uploaded images and honour all later user choices, including zero blur.
const migration = 'cm.playerBg.frosted.v1';
if (!localStorage.getItem(migration)) {
  try {
    localStorage.setItem(MODE_KEY, 'frosted');
    if (!(Number(localStorage.getItem(BLUR_KEY)) > 0)) localStorage.setItem(BLUR_KEY, '35');
    localStorage.setItem(migration, '1');
  } catch { /* A full storage quota must not block startup. */ }
}
let blur = Math.max(0, Math.min(100, Number(localStorage.getItem(BLUR_KEY) ?? 35) || 0));
let image = localStorage.getItem(IMAGE_KEY) || '';
const savedMode = localStorage.getItem(MODE_KEY);
let mode = savedMode === 'custom' && image ? 'custom'
  : savedMode === 'flow' || savedMode === 'solid' ? savedMode
  : 'frosted';
let preview;
const requestedCover = new WeakMap();

export const backgroundSpeed = () => speed;
export const backgroundLabel = () => MODES.find(([key]) => key === mode)[1];

function renderBackground(el, cover) {
  if (!el) return;
  el.classList.toggle('grad', mode === 'flow');
  el.dataset.background = mode;
  el.style.setProperty('--pl-bg-blur', `${blur * 0.65}px`);
  if (mode !== 'flow') {
    const src = mode === 'solid' ? '' : mode === 'custom' ? image : cover;
    el.style.setProperty('--pl-cover-image', src ? `url(${JSON.stringify(src)})` : 'none');
    requestedCover.delete(el);
    return;
  }
  el.style.setProperty('--pl-bg-speed', String(speed));
  if (requestedCover.get(el) === cover) return;
  requestedCover.set(el, cover);
  coverColors(cover, { fallback: false }).then(colors => {
    if (!el.isConnected || requestedCover.get(el) !== cover) return;
    el.style.setProperty('--pl-bg-base', colors?.dark || '');
    el.style.setProperty('--pl-bg-main', colors?.primary || '');
    el.style.setProperty('--pl-bg-accent', colors?.accent || '');
  });
}

export function applyPlayerBackground(cover) {
  renderBackground(document.getElementById('plBg'), cover);
  renderBackground(preview, cover);
}

function changeSpeed(value) {
  const previous = speed;
  speed = value;
  localStorage.setItem(SPEED_KEY, String(speed));
  for (const el of [document.getElementById('plBg'), preview]) {
    if (!el) continue;
    // 保留色团的动画相位，调速时从当前位置继续。
    const drifts = (el.getAnimations?.({ subtree: true }) || []).filter(a => a.animationName === 'plAmbientDrift');
    const times = drifts.map(a => a.currentTime);
    el.style.setProperty('--pl-bg-speed', String(speed));
    drifts.forEach((animation, i) => {
      if (typeof times[i] === 'number') animation.currentTime = times[i] * previous / speed;
    });
  }
}

async function readBackground(file) {
  if (file.size > 20 * 1024 * 1024) throw new Error('请选择 20 MB 以内的图片');
  const blob = await shrinkImage(file, 1600, 0.82);
  return 'data:image/jpeg;base64,' + await blobToBase64(blob);
}

function bindGlowControls(diag, onUpdate) {
  const toggle = diag.querySelector('#glowEnabled');
  const vocalRingToggle = diag.querySelector('#glowVocalRing');
  const fields = diag.querySelector('#glowFields');
  const sliders = fields.querySelectorAll('[data-glow]');
  function refresh() {
    const options = readGlow();
    toggle.checked = options.enabled;
    vocalRingToggle.checked = options.vocalRing !== false;
    fields.hidden = !options.enabled;
    for (const slider of sliders) {
      const value = options[slider.dataset.glow];
      const percent = Math.round((value ?? .5) * 100);
      const label = value == null ? '自动居中' : percent + '%';
      slider.valueAsNumber = percent;
      slider.setAttribute('aria-valuetext', label);
      slider.parentElement.querySelector('output').textContent = label;
    }
    onUpdate?.(options);
  }
  function apply(changes) {
    saveGlow(changes);
    refresh();
  }
  toggle.onchange = () => apply({ enabled: toggle.checked });
  vocalRingToggle.onchange = () => apply({ vocalRing: vocalRingToggle.checked });
  for (const slider of sliders) {
    slider.oninput = () => apply({ [slider.dataset.glow]: slider.valueAsNumber / 100 });
  }
  fields.querySelector('#glowCenter').onclick = () => apply({ x: null, y: .5 });
  fields.querySelector('#glowReset').onclick = () => apply(GLOW_DEFAULTS);
  refresh();
}

export function openPlayerBackground(getCover) {
  const diag = mdui.dialog({
    headline: '播放背景',
    body: `<div class="cm-player-bg-settings">
      <div class="cm-player-bg-preview pl-background" aria-hidden="true"><div class="pl-ambient"></div><canvas class="pl-glow pl-glow-preview" id="glowPreview"></canvas></div>
      <div class="cm-more-chips" role="group" aria-label="背景方案">
        ${MODES.map(([key, label]) => `<button type="button" data-mode="${key}" aria-pressed="false">${label}</button>`).join('')}
      </div>
      <div class="cm-more-chips" id="plBgImageActions">
        <input type="file" id="plBgFile" accept="image/*" hidden>
        <button type="button" id="plBgPick">更换图片</button>
        <button type="button" id="plBgClear">移除图片</button>
        <span class="cm-more-s">图片仅保存在此浏览器</span>
      </div>
      <div class="cm-more-field cm-bg-speed" id="plBgSpeedField">
        <label class="cm-more-t" for="mBgSpeed">背景速度</label>
        <output for="mBgSpeed" id="mBgSpeedValue"></output>
        <input type="range" id="mBgSpeed" min="${SPEED_MIN}" max="${SPEED_MAX}" step="0.1" value="${speed}">
      </div>
      <div class="cm-more-field cm-bg-speed" id="plBgBlurField">
        <label class="cm-more-t" for="mBgBlur">模糊度</label>
        <output for="mBgBlur"></output>
        <input type="range" id="mBgBlur" min="0" max="100" step="1" value="${blur}">
      </div>
      <div class="cm-more-row">
        <div class="cm-more-t">辉光律动</div>
        <mdui-switch id="glowEnabled" aria-label="辉光律动"></mdui-switch>
      </div>
      <div id="glowFields" hidden>
        <div class="cm-more-row">
          <div>
            <div class="cm-more-t">独立人声内圈</div>
            <div class="cm-more-s">基于立体声与频谱人声分离，内圈独立跟随人声律动</div>
          </div>
          <mdui-switch id="glowVocalRing" aria-label="独立人声内圈"></mdui-switch>
        </div>
        <div class="cm-more-s">自动居中时双栏跟随右侧歌词区、单栏以整个播放页为准；手动调节水平位置可覆盖全屏。人声突出调至 0% 可隐藏内圈并关闭人声增强。</div>
        ${GLOW_FIELDS.map(({ key, label, min, max }) => `<div class="cm-more-field cm-bg-speed">
          <label class="cm-more-t" for="glow-${key}">${label}</label>
          <output for="glow-${key}"></output>
          <input type="range" id="glow-${key}" data-glow="${key}" min="${min}" max="${max}" step="1">
        </div>`).join('')}
        <div class="cm-more-chips">
          <button type="button" id="glowCenter">恢复居中</button>
          <button type="button" id="glowReset">恢复默认律动</button>
        </div>
      </div>
    </div>`,
    actions: [{ text: '完成' }],
  });
  diag.classList.add('cm-glass-dialog');
  setTimeout(() => {
    if (!diag.open) return;
    const surface = diag.querySelector('.cm-player-bg-preview');
    const glowPreview = diag.querySelector('#glowPreview');
    preview = surface;
    let previewColors = null;
    let previewCover = '';
    const paintPreviewGlow = (options = readGlow()) => renderGlowPreview(glowPreview, options, previewColors);
    bindGlowControls(diag, paintPreviewGlow);
    const buttons = [...diag.querySelectorAll('[data-mode]')];
    const speedField = diag.querySelector('#plBgSpeedField'), speedInput = speedField.querySelector('input');
    const blurField = diag.querySelector('#plBgBlurField'), blurInput = blurField.querySelector('input');
    const fileInput = diag.querySelector('#plBgFile');
    const imageActions = diag.querySelector('#plBgImageActions');
    const choose = diag.querySelector('#plBgPick'), clear = diag.querySelector('#plBgClear');
    function refresh() {
      for (const button of buttons) button.setAttribute('aria-pressed', String(button.dataset.mode === mode));
      speedField.hidden = mode !== 'flow';
      blurField.hidden = mode === 'flow' || mode === 'solid';
      imageActions.hidden = mode !== 'custom';
      speedField.querySelector('output').textContent = `${speed.toFixed(1)}×`;
      speedInput.setAttribute('aria-valuetext', `${speed.toFixed(1)} 倍`);
      blurField.querySelector('output').textContent = `${blur}%`;
      const cover = getCover();
      applyPlayerBackground(cover);
      if (cover !== previewCover) {
        previewCover = cover;
        if (!cover) {
          previewColors = null;
          paintPreviewGlow();
        } else {
          coverColors(cover, { fallback: false }).then(colors => {
            if (!diag.open || previewCover !== cover) return;
            previewColors = colors;
            paintPreviewGlow();
          });
        }
      } else {
        paintPreviewGlow();
      }
    }
    function setMode(value) {
      localStorage.setItem(MODE_KEY, value);
      mode = value;
      refresh();
    }
    for (const button of buttons) {
      button.onclick = () => {
        if (button.dataset.mode === 'custom' && !image) fileInput.click();
        else setMode(button.dataset.mode);
      };
    }
    choose.onclick = () => fileInput.click();
    clear.onclick = () => {
      setMode('frosted');
      localStorage.removeItem(IMAGE_KEY);
      image = '';
    };
    fileInput.onchange = async () => {
      const file = fileInput.files[0];
      if (!file) return;
      fileInput.value = '';
      buttons.forEach(button => { button.disabled = true; });
      choose.disabled = clear.disabled = true;
      try {
        const data = await readBackground(file);
        if (!diag.open) return;
        localStorage.setItem(IMAGE_KEY, data);
        image = data;
        setMode('custom');
      } catch (error) {
        if (diag.open) toast(error.name === 'QuotaExceededError' ? '本地存储空间不足，无法保存背景' : error.message);
      } finally {
        buttons.forEach(button => { button.disabled = false; });
        choose.disabled = clear.disabled = false;
      }
    };
    speedInput.oninput = () => { changeSpeed(speedInput.valueAsNumber); refresh(); };
    blurInput.oninput = () => {
      blur = blurInput.valueAsNumber;
      localStorage.setItem(BLUR_KEY, String(blur));
      refresh();
    };
    diag.addEventListener('closed', () => { if (preview === surface) preview = null; }, { once: true });
    refresh();
  }, 0);
}
