/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui } from '../../ui.js';
import { theme } from '../../theme.js';
import { color } from '../../paint.js';

const HEX = /^#[\da-f]{6}(?:[\da-f]{2})?$/i;

/**
 * Shared token scope for Combatant UI kits. Kit palettes remain explicit caller-owned overrides,
 * while spacing, radii, density, typography roles, interaction and motion come from one native
 * theme contract. No kit owns a second solver, cache or runtime state.
 */
export const kitTheme = theme.define({
  colors: {
    background: '#FF1D1D1D', surface: '#FF292929', raised: '#FF333333', field: '#FF242424',
    border: '#FF737373', muted: '#FFB9B9B9', text: '#FFF4F4F4', accent: '#FF4069FD',
    accentHover: '#FF5681FF', accentPress: '#FF6995FE', onAccent: '#FFFFFFFF',
    danger: '#FFF8796E', disabled: '#FF818181', control: '#FFD4D4D4',
    controlMuted: '#FFB0B0B0', disabledSurface: '#FF505050', selected: '#FF394A79',
    focus: '#FF8BAEFF',
  },
  spacing: { xs: 4, sm: 8, md: 12, lg: 16, xl: 24 },
  radii: { sm: 4, md: 8, lg: 12, xl: 16 },
  typography: {
    display: { fontSize: 28, lineHeight: 36, fontFamily: 'SourceSans3', fontWeight: 600 },
    heading: { fontSize: 20, lineHeight: 28, fontFamily: 'SourceSans3', fontWeight: 600 },
    body: { fontSize: 16, lineHeight: 22, fontFamily: 'SourceSans3', fontWeight: 400 },
    action: { fontSize: 16, lineHeight: 22, fontFamily: 'SourceSans3', fontWeight: 600 },
    label: { fontSize: 14, lineHeight: 20, fontFamily: 'SourceSans3', fontWeight: 600 },
    identity: { fontSize: 15, lineHeight: 21, fontFamily: 'SourceSans3', fontWeight: 600 },
    numeric: { fontSize: 16, lineHeight: 22, fontFamily: 'SourceSans3', fontWeight: 600 },
    technical: { fontSize: 12, lineHeight: 16, fontFamily: 'SourceSans3', fontWeight: 400 },
  },
  densities: {
    compact: { controlHeight: 24, rowHeight: 24, controlPaddingX: 8, controlGap: 4 },
    regular: { controlHeight: 32, rowHeight: 32, controlPaddingX: 12, controlGap: 8 },
    comfortable: { controlHeight: 40, rowHeight: 40, controlPaddingX: 16, controlGap: 12 },
  },
  interaction: { hoverAlpha: 0.08, pressAlpha: 0.12, disabledOpacity: 0.45, focusRingWidth: 2 },
});

const TOKEN_GROUPS = ['colors', 'spacing', 'radii', 'typography', 'densities', 'interaction'];

function plainRecord(value, label) {
  if (value === null || typeof value !== 'object' || Array.isArray(value)) {
    throw new TypeError(`${label} must be a plain object.`);
  }
  const prototype = Object.getPrototypeOf(value);
  if (prototype !== Object.prototype && prototype !== null) {
    throw new TypeError(`${label} must be a plain object.`);
  }
  return value;
}

function normalizedColor(value, label) {
  if (typeof value !== 'string' || !HEX.test(value)) {
    throw new TypeError(`${label} must be a #RRGGBB or #AARRGGBB color.`);
  }
  return color.normalize(value, label);
}

/** Validates a palette override map without copying mutable state into tokens. */
export function kitPalette(defaults, overrides, label = 'colors') {
  const base = plainRecord(defaults, `${label} defaults`);
  const out = {};
  for (const key of Object.keys(base)) out[key] = normalizedColor(base[key], `${label}.${key}`);
  if (overrides !== undefined) {
    for (const [key, value] of Object.entries(plainRecord(overrides, label))) {
      if (value === undefined) continue;
      out[key] = normalizedColor(value, `${label}.${key}`);
    }
  }
  return Object.freeze(out);
}

/** Derives a kit theme scope from the shared base and keeps spacing/radius tokens consistent. */
export function kitScope(scope, overrides, density = 'regular') {
  if (scope === undefined) return kitTheme;
  return theme.derive(scope, overrides, density);
}

export function token(scope, group, key) {
  if (!TOKEN_GROUPS.includes(group)) throw new TypeError(`Unknown kit token group: ${group}`);
  const value = (scope ?? kitTheme)[group]?.[key];
  if (value === undefined) throw new TypeError(`Unknown kit token: ${group}.${key}`);
  return value;
}

/** Alpha-first color from an existing #RRGGBB/#AARRGGBB value and a 0..1 opacity. */
export function withOpacity(value, opacity = 1) {
  const normalized = normalizedColor(value, 'color');
  const alpha = Math.max(0, Math.min(1, Number.isFinite(opacity) ? opacity : 0));
  return color.withAlphaByte(normalized, Math.round(alpha * 255));
}

export function opacityAlpha(value) {
  return color.alphaByte(normalizedColor(value, 'color')) / 255;
}

/** Shared native text style; replaces legacy font-size/font-weight utility classes. */
export function textStyle(options = {}) {
  const size = Math.max(1, ui.num(options.size, 15));
  const lineHeight = Math.max(size, ui.num(options.lineHeight, size + 6));
  const fontFamily = ui.str(options.fontFamily, ui.str(options.font, 'SourceSans3'));
  const strong = options.strong === true;
  const weight = options.weight !== undefined ? options.weight : strong ? 600 : 400;
  const align = ui.str(options.align, 'left');
  const wrap = options.wrap === true;
  const style = {
    fontFamily, fontSize: size, lineHeight, fontWeight: weight,
    ...(options.color !== undefined ? { color: options.color } : {}),
    textAlign: align,
    ...(wrap
      ? { whiteSpace: 'normal', overflowWrap: 'break-word', maxLines: Math.max(1, ui.num(options.maxLines, 2)) }
      : { whiteSpace: 'nowrap', textOverflow: options.ellipsis === false ? 'clip' : 'ellipsis', maxLines: 1 }),
  };
  if (options.width !== undefined) style.width = options.width;
  if (options.height !== undefined) style.height = options.height;
  if (options.opacity !== undefined) style.opacity = options.opacity;
  return style;
}

export function text(key, value, options = {}) {
  const { colorReactive, color: textColor, style: extraStyle, verticalAlign, ...rest } = options;
  const style = ui.style(textStyle({
    ...rest,
    ...(textColor !== undefined ? { color: textColor } : {}),
  }), extraStyle);
  return ui.text({
    key, text: String(value ?? ''), interactive: false, pointerEvents: 'none',
    ...(textColor !== undefined ? { color: textColor } : {}),
    ...(verticalAlign !== undefined ? { verticalAlign } : {}),
    ...(colorReactive !== undefined ? { colorReactive, stateSource: 'parent' } : {}),
    style,
  });
}

/** Native svg icon with shared sizing and passive ownership. */
export function icon(key, asset, options = {}) {
  if (typeof asset !== 'string' || !asset.trim()) throw new TypeError('Kit icon asset must be nonblank.');
  const style = { ...(options.style ?? {}) };
  if (options.width !== undefined) style.width = Math.max(0, ui.num(options.width, 0));
  if (options.height !== undefined) style.height = Math.max(0, ui.num(options.height, 0));
  return ui.svg({
    key, asset, tint: options.tint, interactive: false, pointerEvents: 'none',
    ...(Object.keys(style).length ? { style } : {}),
  });
}

/** Native box surface; callers supply layout dimensions or frame constraints. */
export function box(key, options = {}) {
  const { radius = 0, fill, stroke, strokeWidth = 0, corners, active = false, ...rest } = options;
  return ui.shape({
    key, shape: 'box', style: { ...(rest.style ?? {}), ...(rest.width !== undefined ? { width: rest.width } : {}),
      ...(rest.height !== undefined ? { height: rest.height } : {}) },
    interactive: false,
    ...(corners !== undefined ? { corners } : { borderRadius: Math.max(0, ui.num(radius, 0)) }),
    ...(fill !== undefined ? { fill } : {}),
    ...(stroke !== undefined ? { stroke } : {}),
    ...(strokeWidth ? { strokeWidth } : {}),
    ...(active ? { active: true } : {}),
  });
}

export function placeOverlay(node, x, y, w, h, extra = {}) {
  return overlayStyle(node, ui.absolute(x, y, w, h, extra));
}

/** Applies presentation overrides without discarding authored root flow, alignment or state style. */
export function overlayStyle(node, style) {
  return ui.modify(node, ui.styleModifier(style));
}

/** Replaces outer placement with grid-cell allocation while preserving non-placement style. */
export function cellNode(node, layer) {
  const next = { ...node.style };
  for (const key of ['position', 'left', 'top', 'right', 'bottom',
    'width', 'height', 'minWidth', 'minHeight', 'maxWidth', 'maxHeight']) delete next[key];
  Object.assign(next, ui.style({ width: 'fill', height: 'fill', ...layer }));
  return { ...node, style: next };
}

export function surfaceStyle(options = {}) {
  const style = {};
  if (options.fill !== undefined) style.backgroundColor = options.fill;
  if (options.border !== undefined) style.borderColor = options.border;
  if (options.borderWidth !== undefined) style.borderWidth = Math.max(0, ui.num(options.borderWidth, 0));
  if (options.radius !== undefined) style.borderRadius = Math.max(0, ui.num(options.radius, 0));
  if (options.opacity !== undefined) style.opacity = options.opacity;
  return style;
}

/** Native flow helpers: layout is authored with flex/grid style, not absolute coordinates. */
export function row(options = {}, children = []) { return flow('row', options, children); }
export function column(options = {}, children = []) { return flow('column', options, children); }

function layoutGap(value, label) {
  if (value === undefined) return 0;
  if (typeof value !== 'number' || !Number.isFinite(value) || value < 0) {
    throw new TypeError(`${label} must be a nonnegative finite number.`);
  }
  return value;
}

function flow(type, options, children) {
  const { key, gap = 0, lineGap, align = 'center', justify = 'start', wrap = 'nowrap',
    style, children: optionChildren, ...rest } = options;
  const content = children && children.length ? children : optionChildren ?? [];
  const gapValue = layoutGap(gap, 'Flow gap');
  const lineGapValue = lineGap === undefined ? undefined : layoutGap(lineGap, 'Flow lineGap');
  return ui[type]({
    key, interactive: false, pointerEvents: 'none', ...rest,
    style: {
      display: 'flex', flexDirection: type === 'row' ? 'row' : 'column',
      gap: gapValue,
      ...(lineGapValue !== undefined ? { lineGap: lineGapValue } : {}),
      alignItems: align, justifyContent: justify,
      flexWrap: wrap === 'wrap' ? 'wrap' : 'nowrap',
      ...(style ?? {}),
    },
    children: content,
  });
}

export function stack(options = {}, children = []) {
  const { key, style, children: optionChildren, ...rest } = options;
  return ui.stack({ key, interactive: false, pointerEvents: 'none', ...rest,
    style: { position: 'relative', ...(style ?? {}) },
    children: children && children.length ? children : optionChildren ?? [] });
}

export function panel(options = {}, children = []) {
  const { key, style, children: optionChildren, ...rest } = options;
  return ui.panel({ key, interactive: false, pointerEvents: 'none', ...rest, style: style ?? {},
    children: children && children.length ? children : optionChildren ?? [] });
}

/** Layout constraint helper for the existing native modifier pipeline. */
export function frame(width, height) {
  const constraints = {};
  if (width !== undefined) constraints.width = width;
  if (height !== undefined) constraints.height = height;
  return constraints;
}

/** Shared native motion declarations for interactive controls. */
export const kitMotions = Object.freeze({
  hover: Object.freeze({ durationMs: 130, easing: 'ease-out-cubic' }),
  press: Object.freeze({ durationMs: 90, easing: 'ease-out-cubic' }),
  focus: Object.freeze({ durationMs: 150, easing: 'ease-out-cubic' }),
  selected: Object.freeze({ durationMs: 160, easing: 'ease-out-cubic' }),
});

/** Maps a legacy visual size to a numeric metric while rejecting non-finite values. */
export function metric(value, fallback, minimum = 0) {
  const n = typeof value === 'number' && Number.isFinite(value) ? value : fallback;
  return Math.max(minimum, n);
}

export function isPassive(node) {
  return node?.props?.interactive === false && node?.props?.pointerEvents === 'none';
}

export const kitCommon = Object.freeze({
  theme: kitTheme, palette: kitPalette, scope: kitScope, token,
  withOpacity, opacityAlpha, textStyle, text, icon, box, surfaceStyle, overlayStyle, placeOverlay, cellNode,
  row, column, stack, panel, frame, motions: kitMotions, metric, isPassive,
});
