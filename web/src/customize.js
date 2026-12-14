// 个性化：自定义背景图 + 玻璃效果值（模糊 / 浓度）。
//
// 设计要点：
//   · 全部存 localStorage，不改后端、不改皮肤代码；
//   · 通过把 CSS 变量写到 <html> 的**内联 style** 上生效——内联优先级高于
//     app.css 里皮肤块的默认值，因此无需 !important，也不污染皮肤变量表；
//   · 未设置时**移除**内联变量，回落到皮肤默认值（默认 UI 零变化）；
//   · 玻璃浓度对亮/暗两种模式同时生效（暗色的默认略低，见 app.css 注释）。
//
// 相关 CSS 变量：
//   --cm-bg-image    背景图（url(...) 字符串），body 上消费
//   --frs-lens-blur  折射透镜模糊（数字，glass.js 读走拼 blur(Npx)）
//   --frs-alpha      玻璃本体不透明度 0~1（frost 的全部玻璃浮层都用它）
//
// 注：v1.28.16 有一次**一次性强制重置**（见 index.html 行内脚本）：升级后第一次
// 打开会清掉 cm.glassBlur / cm.glassTint，让所有用户回落到皮肤默认值，也就是
// 上游 hyalite 的推荐值（透镜霜化 1px、玻璃着色 13%）。之后用户再调即照常保留。


const COVER_KEY = 'cm.coverShape';
export function coverShape() {
  return localStorage.getItem(COVER_KEY) === 'circle' ? 'circle' : 'rounded';
}
export function setCoverShape(shape) {
  localStorage.setItem(COVER_KEY, shape === 'circle' ? 'circle' : 'rounded');
  applyCustomize();
}

const BG_KEY = 'cm.bgImage';
const BLUR_KEY = 'cm.glassBlur';
const TINT_KEY = 'cm.glassTint';

// 默认值 = 上游实现（github.com/VII-Cae/hyalite--liquid-glass v0.5.0）写明的推荐值：
//   · 透镜中心霜化 blur = 1（`DEFAULTS.blur`）
//   · 玻璃本体不透明度 = .13（README「colour the glass *above* the refraction」示例）
// 滑杆范围只是"可调区间"，与上游默认值无关；TINT_MIN 必须留到默认值以下，
// 否则默认浓度在滑杆上根本表达不出来。
const BLUR_MIN = 0, BLUR_MAX = 12, BLUR_DEF = 1;
const TINT_MIN = 0, TINT_MAX = 0.95;

const clamp = (v, lo, hi) => Math.min(hi, Math.max(lo, v));

/** 自定义背景图（URL 或 dataURL；空串表示未设置）。 */
export function bgImage() {
  return localStorage.getItem(BG_KEY) || '';
}

/** 折射透镜模糊值（数字；未设置时为皮肤默认，= 上游 DEFAULTS.blur = 1）。 */
export function glassBlur() {
  const v = parseFloat(localStorage.getItem(BLUR_KEY));
  return Number.isFinite(v) ? clamp(v, BLUR_MIN, BLUR_MAX) : BLUR_DEF;
}

/** 玻璃浓度 0~1（null 表示未自定义，用皮肤默认 .13，取自上游 hyalite README 的玻璃着色值）。 */
export function glassTint() {
  const raw = localStorage.getItem(TINT_KEY);
  if (raw == null || raw === '') return null;
  const v = parseFloat(raw);
  return Number.isFinite(v) ? clamp(v, TINT_MIN, TINT_MAX) : null;
}

export const glassRange = { BLUR_MIN, BLUR_MAX, BLUR_DEF, TINT_MIN, TINT_MAX };

function setOrRemove(el, prop, value) {
  if (value == null || value === '') el.style.removeProperty(prop);
  else el.style.setProperty(prop, value);
}

/**
 * 把当前个性化设置写到 <html> 上。
 * @param opts.rebuild 为真时派发 cm-uipreset，让折射引擎（glass.js）按新的
 *   模糊值重建透镜。拖动滑杆时不要带 rebuild（每次重建都要重新生成位移图，
 *   会卡），只在对话框关闭 / 点确定时带一次。
 */
export function applyCustomize({ rebuild = false } = {}) {
  const el = document.documentElement;
  el.style.setProperty('--pl-cover-radius', coverShape() === 'circle' ? '50%' : '20px');
  const bg = bgImage();
  // url("...") 里可能出现引号/括号，用 CSS 转义包一层，避免拼进 url() 后被截断
  setOrRemove(el, '--cm-bg-image', bg ? `url("${bg.replace(/["\\]/g, '\\$&')}")` : null);
  setOrRemove(el, '--frs-lens-blur', String(glassBlur()));
  const t = glassTint();
  setOrRemove(el, '--frs-alpha', t == null ? null : String(t));
  if (rebuild) {
    try { document.dispatchEvent(new Event('cm-uipreset')); } catch (e) { /* 忽略 */ }
  }
}

export function setBgImage(v) {
  if (v) localStorage.setItem(BG_KEY, v);
  else localStorage.removeItem(BG_KEY);
  applyCustomize();
}

export function setGlass({ blur, tint }) {
  if (blur != null) localStorage.setItem(BLUR_KEY, String(clamp(blur, BLUR_MIN, BLUR_MAX)));
  if (tint != null) localStorage.setItem(TINT_KEY, String(clamp(tint, TINT_MIN, TINT_MAX)));
  applyCustomize();
}

export function resetGlass() {
  localStorage.removeItem(BLUR_KEY);
  localStorage.removeItem(TINT_KEY);
  applyCustomize({ rebuild: true });
}
