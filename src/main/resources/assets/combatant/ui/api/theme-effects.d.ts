/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiResolvedColor } from './paint.js';

export function withOpacity(value: UiResolvedColor, opacity: number): UiResolvedColor;
export function mixColor(from: UiResolvedColor, to: UiResolvedColor, amount: number): UiResolvedColor;
export function themeEffects(colors: {
  accent: UiResolvedColor;
  surface: UiResolvedColor;
  accentSoft?: UiResolvedColor;
  selected?: UiResolvedColor;
  danger?: UiResolvedColor;
}): {
  halo: UiResolvedColor[];
  dangerHalo: UiResolvedColor[];
  metal: UiResolvedColor[];
  dangerBright: UiResolvedColor;
  dangerDark: UiResolvedColor;
};
