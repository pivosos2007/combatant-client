/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui } from '../../api/ui.js';
import { animate } from '../../api/animate.js';
import { mixColor, themeEffects, withOpacity } from '../../api/theme-effects.js';

export const passive = { interactive: false, pointerEvents: 'none' };
export const fill = ui.inset({ left: 0, top: 0, right: 0, bottom: 0 });
export const cycle = animate.plan({ loop: [animate.loop('phase', 0, 60, 360000)] });
export const motion = {
  selected: { durationMs: 155, easing: 'ease-out-cubic' },
  hover: { durationMs: 120, easing: 'ease-out-cubic' },
  press: { durationMs: 80, easing: 'ease-out-cubic' },
  focusVisible: { durationMs: 110, easing: 'ease-out-cubic' },
  editing: { durationMs: 180, easing: 'ease-out-cubic' },
  dragging: { durationMs: 120, easing: 'ease-out-cubic' },
  presets: { durationMs: 180, easing: 'ease-out-cubic' },
};

export function palette(p, scale) {
  const accent = withOpacity(p.accent, 1);
  const accentSoft = withOpacity(p.accentSoft ?? p.accent, 1);
  const text = withOpacity(p.text, 1);
  const shade = (a, b, t, alpha, legacy) =>
    mixColor(withOpacity(mixColor(a, b, t), alpha / 255), legacy, p.legacyWeight ?? 0);
  const background = p.background ?? p.surface, hover = p.surfaceHover ?? p.raised;
  return { scale, accent, accentSoft, text, effects: themeEffects(p),
    surface: p.surface, raised: p.raised, danger: p.danger,
    surfaceStart: p.surfaceStart, surfaceEnd: p.surfaceEnd, surfaceAngle: p.surfaceAngle,
    cardStart: p.cardStart, cardAngle: p.cardAngle,
    scroll: {
      scrollbarTrackStart: shade(p.surface, background, 0.35, 75, '#4B232323'),
      scrollbarTrackEnd: shade(hover, background, 0.35, 95, '#5F2D2D2D'),
      scrollbarThumbStart: shade(p.border, hover, 0.20, 75, '#4B2C2C2C'),
      scrollbarThumbEnd: shade(accentSoft, p.border, 0.45, 95, '#5F656565'),
    },
    muted: withOpacity(p.muted, 210 / 255), faint: withOpacity(p.muted, 135 / 255),
    veil: mixColor(p.surface, '#FF193B57', 0.45),
    split: withOpacity(mixColor(p.border, accent, 0.12), 22 / 255),
    settingSurface: withOpacity(mixColor(p.surface, accent, 0.055), 82 / 255),
    settingHover: withOpacity(mixColor(hover, accent, 0.095), 104 / 255),
    settingSoft: withOpacity(mixColor(p.surface, accent, 0.04), 56 / 255),
    controlStart: p.cardStart ?? accent, controlEnd: p.cardEnd ?? accentSoft,
    controlAngle: p.cardAngle ?? 45,
    card: withOpacity(mixColor(p.surface, accent, 0.075), 86 / 255),
    edge: withOpacity(mixColor(p.border, accent, 0.16), 118 / 255),
    hover: withOpacity(mixColor(p.surfaceHover ?? p.raised, accent, 0.125), 34 / 255),
    start: p.selectionStart ?? accent, end: p.selectionEnd ?? accentSoft,
    angle: p.selectionAngle ?? 45 };
}

export function glass(key, optics, c, radius, search = false) {
  return [
    ui.shape({ key: key + ':shadow', ...passive, shape: 'rounded-soft-shadow', radius,
      blur: (search ? 12 : 18) * c.scale, innerAlpha: 0.018, color: '#48000000', style: fill }),
    ui.shape({ key: key + ':glass', ...passive, props: optics, shape: 'rounded', radius,
      fill: withOpacity(c.veil, (116 / 255) * (search ? 0.72 : 0.30)), style: fill }),
  ];
}

export function haloGlow(key, c, options) {
  const terms = options.terms ?? { hover: 1 };
  const opacity = options.opacity ?? terms;
  const emphasis = {
    hover: terms.hover === undefined ? 0 : 1,
    editing: terms.editing === undefined ? 0 : 1,
    focusVisible: terms.focusVisible === undefined ? 0 : 1,
    selected: terms.selected === undefined ? 0 : 1,
    dragging: terms.dragging === undefined ? 0 : 1,
    presets: terms.presets === undefined ? 0 : 1,
  };
  return ui.shape({ key, ...passive, shape: 'halo-glow', radius: options.radius,
    variant: options.variant ?? 'button', phase: options.phase ?? 0, translucent: true,
    emphasized: false, effectPalette: options.palette ?? c.effects.halo,
    effectParams: options.params ?? [4, 3, 3, 0], stateSource: 'parent',
    opacityReactive: { base: options.base ?? 0, terms: opacity },
    emphasizedReactive: { base: 0, terms: emphasis },
    animation: options.animation ?? cycle, style: options.style ?? fill });
}

function flow(direction, { gap = 0, align = 'center', justify = 'start', style, ...node }) {
  return { ...node, ...passive,
    style: { display: 'flex', flexDirection: direction, gap, alignItems: align, justifyContent: justify,
      flexShrink: 0, ...style } };
}

export function row(options, children) { return ui.row({ ...flow('row', options), children }); }
export function column(options, children) { return ui.column({ ...flow('column', options), children }); }

export function text(key, value, { size, weight = 400, color, style, ...props }) {
  const marquee = props.runtimeMarquee === true;
  const marqueeDefaults = marquee && props.marqueeFadeWidth === undefined
    ? { marqueeFadeWidth: size * 0.7 } : {};
  return ui.text({ key, text: String(value ?? ''), color, verticalAlign: 'center', ...passive,
    ...marqueeDefaults, ...props,
    style: { fontFamily: 'Onest', fontSize: size, fontWeight: weight, lineHeight: size * 1.25, color,
      whiteSpace: 'nowrap', textOverflow: marquee ? 'ellipsis' : 'clip', maxLines: 1, minWidth: 0,
      ...(marquee ? { clip: true } : {}), ...style } });
}

export function glyph(key, asset, tint, size, style = {}) {
  return ui.svg({ key, asset, tint, ...passive, style: { width: size, height: size, flexShrink: 0, ...style } });
}

export function caption(key, value, color, size, weight = 400) {
  return text(key, value, { size, weight, color, runtimeMarquee: true, stateSource: 'parent',
    style: { flexGrow: 1, flexShrink: 1 } });
}

export function surface(key, c, style, radius, opacity, card = false, stroke = {}) {
  const gradient = card ? c.cardStart : c.surfaceStart;
  const colors = card
    ? [withOpacity(c.controlStart, 86 / 255), withOpacity(c.controlEnd, 118 / 255)]
    : [withOpacity(mixColor(c.surfaceStart ?? c.surface, c.accent, 0.045), 62 / 255),
      withOpacity(mixColor(c.surfaceEnd ?? c.surface, c.accent, 0.075), 98 / 255)];
  return ui.shape({ key, ...passive, radius, stateSource: 'parent',
    props: gradient ? { shape: 'rounded-gradient', startColor: colors[0], endColor: colors[1],
      angle: card ? c.cardAngle : c.surfaceAngle } : { shape: 'rounded', fill: c.settingSoft },
    opacityReactive: { base: opacity, terms: card ? { hover: 0.24 } : {} }, ...stroke, style });
}

export function button(key, action, c, children, style = {}, events = {}) {
  const active = !!action || !!events.onSecondaryClick;
  const radius = style.borderRadius ?? 5 * c.scale;
  return ui.button({
    key, interactive: active, disabled: !active, ...(action ? { onClick: action } : {}), ...events,
    stateMotions: motion,
    style: { position: 'relative', width: 'fill', height: 20 * c.scale, flexShrink: 0,
      display: 'flex', flexDirection: 'row', alignItems: 'center', gap: 3 * c.scale,
      paddingLeft: 5 * c.scale, paddingRight: 5 * c.scale, borderRadius: radius,
      cursor: active ? 'pointer' : 'default', opacity: active ? 1 : 0.55, ...style },
    children,
  });
}

export function typingPulse(id, durationMs = 560, from = 1, to = 0) {
  return animate.plan({ id, mount: [
    animate.tween('runtimeOpacity', from, to, { durationMs, easing: 'OUT_CUBIC' }),
  ] });
}

export function toggleBurstPlan(id, durationMs = 430) {
  return animate.plan({ id, mount: [
    animate.tween('runtimeOpacity', 0.95, 0, { durationMs, easing: 'OUT_CUBIC' }),
  ] });
}

export function rejectHaloPlan(id, durationMs = 580) {
  return animate.plan({ id, mount: [
    animate.tween('runtimeOpacity', 0.95, 0, { durationMs, easing: 'OUT_CUBIC' }),
  ] });
}

export function rejectRingPlan(id, durationMs = 460) {
  return animate.plan({ id, mount: [
    animate.tween('runtimeOpacity', 0.95, 0, { durationMs, easing: 'OUT_CUBIC' }),
    animate.tween('paintScale', 1, 1.16, { durationMs, easing: 'OUT_CUBIC' }),
  ] });
}

export function rejectFlashPlan(id, durationMs = 480) {
  return animate.plan({ id, mount: [
    animate.tween('runtimeOpacity', 0.92, 0, { durationMs, easing: 'OUT_CUBIC' }),
  ] });
}

export function rejectGlyphPlan(id, scale, direction = 1, durationMs = 340) {
  return animate.plan({ id, mount: [
    animate.tween('runtimeOpacity', 1, 0, { durationMs, easing: 'OUT_CUBIC' }),
    animate.tween('paintTranslateX', 0, direction * 5.5 * scale, { durationMs, easing: 'OUT_CUBIC' }),
    animate.tween('paintTranslateY', 0, -11 * scale, { durationMs, easing: 'OUT_CUBIC' }),
    animate.tween('paintScale', 1.05, 0.55, { durationMs, easing: 'OUT_CUBIC' }),
  ] });
}

/** Field chrome in Cult layer order: under-glow, single fill, single border, then rejection pulse. */
export function fieldLayers(key, c, s, width, height, radius, options = {}) {
  const fieldId = options.fieldId ?? key;
  const editing = options.editing === true;
  const idleSurface = options.idleSurface === true;
  const invalid = options.invalid === true;
  const activityId = ui.num(options.activityId, 0);
  const rejectId = ui.num(options.rejectId, 0);
  const rejectChar = options.rejectChar ?? '';
  const rejected = editing && rejectId > 0 && rejectChar !== '';
  const showError = rejected || (editing && invalid);
  const errorId = rejected ? rejectId : (invalid ? 1 : 0);
  const unit = Math.max(0.35, 0.45 * s);
  const layers = [
    haloGlow(key + ':glow', c, {
      radius, variant: 'input', style: fill,
      terms: { hover: 1, editing: 1, focusVisible: 1 },
      opacity: { hover: 0.9, editing: 1, focusVisible: 0.9 },
    }),
  ];
  const typeHalo = { ...passive, shape: 'halo-glow', radius, variant: 'input', phase: 0.32,
    translucent: true, effectPalette: c.effects.halo, effectParams: [4, 3, 3, 0], style: fill };
  layers.push(activityId > 0
    ? ui.shape({ ...typeHalo, key: key + ':typeGlow',
      animation: typingPulse('field-halo:' + fieldId + ':' + activityId, 580, 0.85, 0) })
    : ui.shape({ ...typeHalo, key: key + ':typeGlow', runtimeOpacity: 0 }));
  if (showError) {
    const errorHalo = { ...passive, shape: 'halo-glow', radius, variant: 'input', phase: 0.22,
      translucent: true, effectPalette: c.effects.dangerHalo, effectParams: [5, 4, 3, 0], style: fill };
    layers.push(ui.shape({ ...errorHalo, key: key + ':errorHalo',
      animation: rejectHaloPlan('field-reject-halo:' + fieldId + ':' + errorId, 580) }));
  }
  if (idleSurface) {
    layers.push(ui.shape({ key: key + ':fill', ...passive, shape: 'rounded', radius,
      fill: c.settingSoft, stateSource: 'parent',
      fillReactive: { base: c.settingSoft, mix: c.settingHover, mixBase: 0,
        mixTerms: { hover: 0.65, editing: 1 },
        alphaBase: 56 / 255, alphaTerms: { hover: 19 / 255, editing: 35 / 255 } },
      style: fill }));
  } else {
    layers.push(ui.shape({ key: key + ':fill', ...passive, shape: 'rounded', radius,
      fill: c.settingHover, stateSource: 'parent',
      opacityReactive: { base: 0, terms: { hover: 0.62, editing: 1, focusVisible: 0.45 } },
      style: fill }));
  }
  if (showError) {
    layers.push(ui.shape({ key: key + ':errorFlash', ...passive, shape: 'rounded', radius,
      fill: withOpacity(c.danger, 0.26),
      animation: rejectFlashPlan('field-reject-flash:' + fieldId + ':' + errorId, 480),
      style: fill }));
  }
  if (showError) {
    layers.push(ui.shape({ key: key + ':border', ...passive, shape: 'rounded', radius,
      fill: '#00000000', stroke: withOpacity(c.danger, 0.85), strokeWidth: 1.1 * unit, style: fill }));
  } else {
    layers.push(ui.shape({ key: key + ':border', ...passive, shape: 'rounded', radius,
      fill: '#00000000', stroke: c.faint, strokeWidth: unit, stateSource: 'parent',
      strokeReactive: { base: c.faint, mix: c.accent, mixBase: 0,
        mixTerms: { hover: 0.55, editing: 1, focusVisible: 1 },
        alphaBase: idleSurface ? 58 / 255 : 0,
        alphaTerms: idleSurface
          ? { hover: 12 / 255, editing: 90 / 255, focusVisible: 50 / 255 }
          : { hover: 40 / 255, editing: 130 / 255, focusVisible: 70 / 255 } },
      style: fill }));
  }
  if (showError) {
    layers.push(ui.shape({ key: key + ':errorRing', ...passive, shape: 'rounded', radius,
      fill: '#00000000', stroke: mixColor(c.danger, '#FFFFFFFF', 0.18), strokeWidth: 1.4 * unit,
      animation: rejectRingPlan('field-reject-ring:' + fieldId + ':' + errorId, 460), style: fill }));
  }
  return layers;
}
