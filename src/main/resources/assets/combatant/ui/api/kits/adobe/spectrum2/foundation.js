/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractKit } from '../../common/abstract.js';

import { ui } from '../../../ui.js';
import { kitPalette, kitTheme, textStyle, withOpacity as alphaColor } from '../../common/base.js';

const HEX8_PATTERN = /^#[0-9a-fA-F]{8}$/;

/**
 * Spectrum 2 inspired design tokens. Values are normalised by the shared kit palette contract;
 * layout and typography primitives resolve through the common native style pipeline.
 */
export class SpectrumFoundation extends AbstractKit {
  static kitLabel = 'Spectrum 2';
  static font = 'SourceSans3';
  static CURSOR_UNSUPPORTED = 'not-allowed';
  static cursor(disabled, enabled = 'pointer') {
    const value = typeof enabled === 'string' && enabled.startsWith('cursor-')
      ? enabled.slice('cursor-'.length) : enabled;
    return disabled ? SpectrumFoundation.CURSOR_UNSUPPORTED : value;
  }
  static dark = Object.freeze({
    background: '#FF1D1D1D', surface: '#FF292929', raised: '#FF333333',
    field: '#FF242424', border: '#FF737373', muted: '#FFB9B9B9', text: '#FFF4F4F4',
    accent: '#FF4069FD', accentHover: '#FF5681FF', accentPress: '#FF6995FE',
    onAccent: '#FFFFFFFF', danger: '#FFF8796E', disabled: '#FF818181',
    control: '#FFD4D4D4', controlMuted: '#FFB0B0B0', disabledSurface: '#FF505050',
    selected: '#FF394A79', focus: '#FF8BAEFF',
  });
  static theme = kitTheme;
  static colors(overrides = undefined) {
    return overrides === undefined
      ? DEFAULT_COLORS : kitPalette(SpectrumFoundation.dark, overrides, 'Spectrum colors');
  }
  static withOpacity(hex, opacity) {
    if (typeof hex !== 'string' || !HEX8_PATTERN.test(hex)) return hex;
    return alphaColor(hex, opacity);
  }
  static size = Object.freeze({ small: 32, medium: 40, large: 48, extraLarge: 56 });

  /** Positioned geometry is retained only for overlay/graphics anchors and gallery placement. */
  static rect(key, x, y, w, h, radius, fill, stroke, strokeWidth = 0, extra = undefined) {
    const base = {
      key, style: ui.absolute(x, y, w, h), radius: Math.max(0, ui.num(radius, 0)), fill, stroke,
      strokeWidth: Math.max(0, ui.num(strokeWidth, 0)), interactive: false, pointerEvents: 'none',
    };
    return ui.roundedRect(extra === undefined ? base : { ...base, ...extra });
  }

  static text(key, value, x, y, w, h, opts = {}) {
    const size = ui.num(opts.size, 16);
    const style = ui.absolute(x, y, w, h, textStyle({
      size, lineHeight: ui.num(opts.lineHeight, size + 6), color: opts.color || SpectrumFoundation.dark.text,
      align: ui.str(opts.align, 'left'), strong: opts.strong === true, wrap: opts.wrap === true,
      maxLines: opts.maxLines, ellipsis: opts.ellipsis === true,
      ...(opts.fontFamily !== undefined ? { fontFamily: opts.fontFamily } : {}),
      ...(opts.weight !== undefined ? { weight: opts.weight } : {}),
      ...(opts.style ?? {}),
    }));
    return ui.text({
      key, text: String(value ?? ''), color: opts.color || SpectrumFoundation.dark.text,
      verticalAlign: opts.wrap ? 'top' : 'center', interactive: false, pointerEvents: 'none',
      ...(opts.colorReactive ? { colorReactive: opts.colorReactive, stateSource: 'parent' } : {}),
      style,
    });
  }

  static surface(key, w, h, children) {
    return ui.stack({
      key, style: ui.absolute(0, 0, w, h), interactive: false, pointerEvents: 'none', children,
    });
  }

  /** Flow-native text used by rewritten components; returns a passive text node without coordinates. */
  static label(key, value, opts = {}) {
    const size = ui.num(opts.size, 15);
    return ui.text({
      key, text: String(value ?? ''), interactive: false, pointerEvents: 'none',
      color: opts.color,
      ...(opts.colorReactive ? { colorReactive: opts.colorReactive, stateSource: 'parent' } : {}),
      verticalAlign: opts.verticalAlign || 'center',
      style: textStyle({
        size, color: opts.color, align: ui.str(opts.align, 'left'), strong: opts.strong === true,
        wrap: opts.wrap === true, maxLines: opts.maxLines, ellipsis: opts.ellipsis !== false,
        ...(opts.style ?? {}),
      }),
    });
  }

  /** Surface style tokens instead of local hardcoded paint helpers. */
  static surfaceStyle(fill, border, radius = 0, strokeWidth = 0) {
    return {
      ...(fill !== undefined ? { backgroundColor: fill } : {}),
      ...(border !== undefined ? { borderColor: border, borderWidth: Math.max(0, ui.num(strokeWidth, 0)) } : {}),
      ...(radius !== undefined ? { borderRadius: Math.max(0, ui.num(radius, 0)) } : {}),
    };
  }
}

const DEFAULT_COLORS = kitPalette(SpectrumFoundation.dark, undefined, 'Spectrum colors');
