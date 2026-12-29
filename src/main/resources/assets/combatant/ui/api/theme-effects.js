/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { color } from './paint.js';

export function withOpacity(value, opacity) {
  return color.withAlphaByte(value, Math.round(255 * Math.max(0, Math.min(1, opacity))));
}

export function mixColor(from, to, amount) {
  const a = color.toRgba(from), b = color.toRgba(to);
  const channel = i => a[i] + (b[i] - a[i]) * amount;
  return color.fromRgb(channel(0), channel(1), channel(2), channel(3));
}

function haloRamp(accent, soft, surface) {
  const bright = mixColor(accent, '#FFFFFFFF', 0.60);
  const dark = mixColor(accent, withOpacity(surface, 1), 0.64);
  return [dark, accent, bright, soft, accent, soft, bright, accent, dark, accent, dark, soft,
    dark, accent, bright, soft];
}

export function themeEffects(colors) {
  const accent = withOpacity(colors.accent, 1);
  const soft = withOpacity(colors.accentSoft ?? colors.selected ?? colors.accent, 1);
  const danger = withOpacity(colors.danger ?? '#FFF8796E', 1);
  const dangerSoft = mixColor(danger, '#FFFFFFFF', 0.28);
  const dangerBright = mixColor(danger, '#FFFFFFFF', 0.60);
  const dangerDark = mixColor(danger, withOpacity(colors.surface, 1), 0.64);
  return {
    halo: haloRamp(accent, soft, colors.surface),
    dangerHalo: haloRamp(danger, dangerSoft, colors.surface),
    metal: [mixColor(accent, withOpacity(colors.surface, 1), 0.64), soft, '#FFFFFFFF',
      mixColor(accent, '#FFFFFFFF', 0.60), accent],
    dangerBright, dangerDark,
  };
}
