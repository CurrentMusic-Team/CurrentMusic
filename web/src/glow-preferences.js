// Same normalized values as OpenCT PlayerAppearance. Automatic X follows
// the lyric panel in split view and the whole player in single-column view.
export const GLOW_FIELDS = [
  { key: 'amplitude', label: '律动幅度', min: 10, max: 100, initial: 50 },
  { key: 'sensitivity', label: '律动敏感度', min: 10, max: 100, initial: 75 },
  { key: 'vocalBoost', label: '人声突出', min: 0, max: 100, initial: 70 },
  { key: 'opacity', label: '律动透明度', min: 10, max: 100, initial: 45 },
  { key: 'y', label: '律动垂直位置', min: 25, max: 75, initial: 50 },
  { key: 'x', label: '律动水平位置', min: 5, max: 95, initial: 50 },
];

const KEY = 'cm.playerGlow';
export const GLOW_DEFAULTS = { enabled: true, vocalRing: true };
for (const field of GLOW_FIELDS) GLOW_DEFAULTS[field.key] = field.initial / 100;
GLOW_DEFAULTS.x = null;
Object.freeze(GLOW_DEFAULTS);

export function readGlow() {
  const options = {
    ...GLOW_DEFAULTS,
    enabled: localStorage.getItem(KEY) !== '0',
    vocalRing: localStorage.getItem(KEY + '.vocalRing') !== '0',
  };
  for (const { key, min, max } of GLOW_FIELDS) {
    const raw = localStorage.getItem(KEY + '.' + key);
    if (raw && Number.isFinite(Number(raw))) {
      options[key] = Math.min(max, Math.max(min, Number(raw))) / 100;
    }
  }
  return options;
}

export function saveGlow(changes) {
  for (const key of Object.keys(changes)) {
    const value = changes[key];
    if (key === 'enabled') localStorage.setItem(KEY, value ? '1' : '0');
    else if (key === 'vocalRing') localStorage.setItem(KEY + '.vocalRing', value ? '1' : '0');
    else if (value == null) localStorage.removeItem(KEY + '.' + key);
    else localStorage.setItem(KEY + '.' + key, String(Math.round(value * 100)));
  }
  document.dispatchEvent(new Event('cm-player-glow'));
}
