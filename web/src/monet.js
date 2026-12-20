import {
  DislikeAnalyzer,
  Hct,
  MaterialDynamicColors,
  QuantizerCelebi,
  SchemeTonalSpot,
  Score,
  argbFromHex,
  blueFromArgb,
  greenFromArgb,
  hexFromArgb,
  redFromArgb,
} from '@material/material-color-utilities';

export const DEFAULT_MONET_SEED = '#6750A4';

const DYNAMIC_COLOR_ROLES = Object.entries(MaterialDynamicColors).filter(
  ([, role]) => role && typeof role.getArgb === 'function',
);

export function normalizeHex(hex, fallback = DEFAULT_MONET_SEED) {
  if (typeof hex !== 'string') return fallback;
  const s = hex.trim().replace(/^#/, '');
  if (/^[0-9a-fA-F]{3}$/.test(s)) {
    return `#${s[0]}${s[0]}${s[1]}${s[1]}${s[2]}${s[2]}`;
  }
  if (/^[0-9a-fA-F]{6}$/.test(s)) return `#${s}`;
  return fallback;
}

/**
 * Extract Material You Monet seed color candidates from RGBA pixels via QuantizerCelebi + Score.
 * Returns `{ seed, candidates }` or `null` when no opaque pixels exist.
 */
export function extractMonetSeedFromRgba(rgba, fallbackHex = DEFAULT_MONET_SEED) {
  if (!rgba || rgba.length < 4) return null;
  const pixels = [];
  for (let i = 0; i + 3 < rgba.length; i += 4) {
    if (rgba[i + 3] < 128) continue;
    const argb = ((255 << 24) | (rgba[i] << 16) | (rgba[i + 1] << 8) | rgba[i + 2]) >>> 0;
    pixels.push(argb);
  }
  if (!pixels.length) return null;
  const counts = QuantizerCelebi.quantize(pixels, 128);
  if (!counts.size) return null;
  const fallbackColorARGB = argbFromHex(normalizeHex(fallbackHex, DEFAULT_MONET_SEED));
  const scored = Score.score(counts, { desired: 4, fallbackColorARGB, filter: true });
  if (!scored.length) return null;
  return {
    seed: hexFromArgb(scored[0]),
    candidates: scored.map(hexFromArgb),
  };
}

/**
 * Derive a coherent Material You Monet palette from a seed color for the player UI,
 * gradient flow backdrop, and dual-ring glow.
 */
export function monetCoverPalette(seedHex) {
  const seed = normalizeHex(seedHex, DEFAULT_MONET_SEED);
  const source = Hct.fromInt(argbFromHex(seed));
  const darkScheme = new SchemeTonalSpot(source, true, 0);
  const lightScheme = new SchemeTonalSpot(source, false, 0);
  const tertiaryChroma = Math.max(36, darkScheme.tertiaryPalette.chroma);
  const accentHct = DislikeAnalyzer.fixIfDisliked(
    Hct.from(darkScheme.tertiaryPalette.hue, tertiaryChroma, 74),
  );
  return {
    seed,
    primary: hexFromArgb(MaterialDynamicColors.primary.getArgb(darkScheme)),
    primaryLight: hexFromArgb(MaterialDynamicColors.primary.getArgb(lightScheme)),
    deep: hexFromArgb(darkScheme.primaryPalette.tone(42)),
    dark: hexFromArgb(darkScheme.primaryPalette.tone(18)),
    secondary: hexFromArgb(MaterialDynamicColors.secondary.getArgb(darkScheme)),
    tertiary: hexFromArgb(MaterialDynamicColors.tertiary.getArgb(darkScheme)),
    accent: hexFromArgb(accentHct.toInt()),
    accentDeep: hexFromArgb(darkScheme.tertiaryPalette.tone(36)),
  };
}

/**
 * Generate full Material 3 Monet RGB triplet CSS custom properties (`--cm-m3-*-light/dark`)
 * from a single seed color via `SchemeTonalSpot` and `MaterialDynamicColors`.
 */
export function monetColorRoleTriplets(seedHex) {
  const seed = normalizeHex(seedHex, DEFAULT_MONET_SEED);
  const source = Hct.fromInt(argbFromHex(seed));
  const schemes = [
    ['light', new SchemeTonalSpot(source, false, 0)],
    ['dark', new SchemeTonalSpot(source, true, 0)],
  ];
  const out = {};
  for (const [mode, scheme] of schemes) {
    for (const [name, role] of DYNAMIC_COLOR_ROLES) {
      const argb = role.getArgb(scheme);
      const kebab = name.replace(/[A-Z]/g, c => '-' + c.toLowerCase());
      out[`--cm-m3-${kebab}-${mode}`] = `${redFromArgb(argb)}, ${greenFromArgb(argb)}, ${blueFromArgb(argb)}`;
    }
    out[`--cm-m3-surface-tint-color-${mode}`] = out[`--cm-m3-surface-tint-${mode}`];
  }
  return out;
}
