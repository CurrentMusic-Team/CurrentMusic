import {
  DislikeAnalyzer,
  Hct,
  SchemeTonalSpot,
  argbFromHex,
  blueFromArgb,
  differenceDegrees,
  greenFromArgb,
  redFromArgb,
  sanitizeDegreesDouble,
} from '@material/material-color-utilities';
import { DEFAULT_MONET_SEED, normalizeHex } from './monet.js';

export { DEFAULT_MONET_SEED, normalizeHex };

const clamp = (v, lo, hi) => Math.max(lo, Math.min(hi, v));
const argbToRgb = argb => [redFromArgb(argb), greenFromArgb(argb), blueFromArgb(argb)];

/**
 * Derive distinct outer accompaniment ring (Primary + Secondary) and inner vocal
 * ring (Tertiary) palettes following Material You Monet (HCT TonalSpot).
 */
export function monetGlowPalette(colors, lightSurface = false) {
  const seed = normalizeHex(
    typeof colors === 'string' ? colors : (colors?.seed || colors?.primary),
    DEFAULT_MONET_SEED,
  );
  const source = Hct.fromInt(argbFromHex(seed));
  const scheme = new SchemeTonalSpot(source, !lightSurface, 0);
  const pPal = scheme.primaryPalette;
  const sPal = scheme.secondaryPalette;
  const tPal = scheme.tertiaryPalette;

  const outerChroma = lightSurface
    ? clamp(Math.max(38, pPal.chroma), 38, 68)
    : clamp(Math.max(40, pPal.chroma), 40, 74);
  const outerPrimaryHct = Hct.from(pPal.hue, outerChroma, lightSurface ? 50 : 74);
  const outerSecondaryHct = Hct.from(sPal.hue, clamp(Math.max(26, outerChroma * .62), 26, 50), lightSurface ? 42 : 60);
  const outerHighlightHct = Hct.from(pPal.hue, clamp(outerChroma * .78, 28, 60), lightSurface ? 68 : 88);

  let innerHue = tPal.hue;
  if (differenceDegrees(outerPrimaryHct.hue, innerHue) < 55) {
    innerHue = sanitizeDegreesDouble(outerPrimaryHct.hue + 60);
  }
  const innerChroma = lightSurface
    ? clamp(Math.max(42, tPal.chroma, outerChroma * .90), 42, 72)
    : clamp(Math.max(44, tPal.chroma, outerChroma * .92), 44, 78);
  const buildInner = hue => [
    DislikeAnalyzer.fixIfDisliked(Hct.from(hue, innerChroma, lightSurface ? 54 : 80)),
    DislikeAnalyzer.fixIfDisliked(Hct.from(hue, clamp(innerChroma * .82, 34, 66), lightSurface ? 44 : 68)),
    Hct.from(hue, clamp(innerChroma * .55, 22, 46), lightSurface ? 72 : 93),
  ];
  let [innerPrimaryHct, innerSecondaryHct, innerHighlightHct] = buildInner(innerHue);
  if (differenceDegrees(outerPrimaryHct.hue, innerPrimaryHct.hue) < 50) {
    innerHue = sanitizeDegreesDouble(outerPrimaryHct.hue + 60);
    [innerPrimaryHct, innerSecondaryHct, innerHighlightHct] = buildInner(innerHue);
  }

  return {
    seed,
    outerHue: outerPrimaryHct.hue,
    innerHue: innerPrimaryHct.hue,
    hueSeparation: differenceDegrees(outerPrimaryHct.hue, innerPrimaryHct.hue),
    outerPrimary: argbToRgb(outerPrimaryHct.toInt()),
    outerSecondary: argbToRgb(outerSecondaryHct.toInt()),
    outerHighlight: argbToRgb(outerHighlightHct.toInt()),
    innerPrimary: argbToRgb(innerPrimaryHct.toInt()),
    innerSecondary: argbToRgb(innerSecondaryHct.toInt()),
    innerHighlight: argbToRgb(innerHighlightHct.toInt()),
  };
}
