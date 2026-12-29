/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui } from '../../api/ui.js';
import { animate } from '../../api/animate.js';
import { mixColor, withOpacity } from '../../api/theme-effects.js';
import {
  button, fieldLayers, fill, glyph, haloGlow, motion, passive, rejectGlyphPlan, row, surface, text,
  toggleBurstPlan,
} from "./controls.js";
import { colorRow, colorRowHeight } from "./color.js";

const noPad = { paddingLeft: 0, paddingRight: 0, gap: 0 };

function wrapRow(setting, c, width, fullHeight, node) {
  const s = c.scale;
  const anim = Math.max(0, Math.min(1, setting.rowAnim ?? 1));
  const gap = 1 - anim;
  const offset = gap <= 0 ? 0 : -fullHeight * gap * 0.5;
  return ui.spacer({ key: setting.key + ':slot', ...passive, rowAnim: anim,
    disabled: setting.leaving === true, intrinsicHeight: fullHeight * anim,
    style: { position: 'relative', width, flexShrink: 0, clip: true, overflow: 'hidden' },
    children: [ui.stack({ key: setting.key + ':clip', ...passive, paintTranslateY: offset,
      style: ui.absolute(0, 0, width, fullHeight),
      children: [node] })] });
}

function label(key, value, color, size, style, weight = 400, props = {}) {
  return text(key, value, { size, weight, color, runtimeMarquee: true, stateSource: 'parent', ...props, style });
}

function fieldTextStyle(size, color, weight = 500, extra = {}) {
  return { fontFamily: 'Onest', fontSize: size, fontWeight: weight, lineHeight: size * 1.25, color,
    whiteSpace: 'nowrap', maxLines: 1, ...extra };
}

function rejectGlyph(key, setting, c, s, size, style) {
  const rejectId = setting.rejectId ?? 0;
  if (!setting.editing || rejectId <= 0 || !setting.rejectChar) return null;
  return text(key, setting.rejectChar, {
    size, weight: 600, color: mixColor(c.danger, '#FFFFFFFF', 0.38),
    animation: rejectGlyphPlan('field-glyph:' + key + ':' + rejectId, s, setting.rejectDir ?? 1, 340),
    style,
  });
}


function toggle(setting, c, width) {
  const { key, selected } = setting, s = c.scale;
  const off = mixColor(c.settingSurface, c.settingHover, 0.45);
  const thumb = withOpacity(mixColor(c.text, c.muted, 0.18), 1);
  const pulseId = setting.pulseId ?? 0;
  const fresh = pulseId > 0 && setting.pulseFresh === true;
  const canvas = ui.inset({ left: 2 * s, right: 2 * s, top: 2 * s, bottom: 2 * s });
  const layers = [
    haloGlow(key + ':glow', c, {
      radius: 5 * s, variant: 'card', style: canvas,
      terms: { hover: 1 }, opacity: { hover: selected ? 1 : 0.55 },
    }),
  ];
  if (fresh) {
    layers.push(ui.shape({ key: key + ':burstGlow', ...passive, shape: 'halo-glow', radius: 5 * s,
      variant: 'card', phase: 0.32, translucent: true, effectPalette: c.effects.halo,
      effectParams: [4, 3, 3, 0],
      animation: toggleBurstPlan('toggle-burst:' + key + ':' + pulseId, 430), style: canvas }));
  }
  layers.push(surface(key + ':card', c, canvas, 5 * s, 0.42, true, {
    strokeWidth: 0.42 * s,
    strokeReactive: { base: selected ? c.controlStart : c.faint, alphaBase: selected ? 1 : 0,
      alphaTerms: { hover: 0.46 } },
  }));
  if (fresh) {
    layers.push(ui.shape({ key: key + ':burstStroke', ...passive, shape: 'rounded', radius: 5 * s,
      fill: '#00000000', stroke: mixColor(c.accentSoft, '#FFFFFFFF', 0.35), strokeWidth: 0.6 * s,
      animation: toggleBurstPlan('toggle-stroke:' + key + ':' + pulseId, 430), style: canvas }));
  }
  layers.push(row({ key: key + ':content', gap: 6 * s,
    style: { width, minHeight: 24 * s, paddingTop: 4 * s, paddingBottom: 4 * s,
      paddingLeft: 7 * s, paddingRight: 5 * s } }, [
    ui.stack({ key: key + ':track', ...passive, stateValues: { selected }, stateMotions: motion,
      style: { position: 'relative', width: 16 * s, height: 8 * s, flexShrink: 0 },
      children: [
        ui.shape({ key: key + ':base', ...passive, shape: 'rounded-gradient', radius: 4 * s,
          startColor: selected ? c.controlStart : off,
          endColor: selected ? c.controlEnd : mixColor(off, '#FF000000', 0.3), angle: c.controlAngle,
          stroke: withOpacity(c.faint, 50 / 255), strokeWidth: 0.42 * s, style: fill }),
        ui.stack({ key: key + ':knob', ...passive, stateSource: 'parent', translateXTo: 8 * s,
          style: ui.absolute(1.2 * s, 1.2 * s, 5.6 * s, 5.6 * s, {
            backgroundColor: selected ? mixColor(thumb, mixColor(c.text, c.accent, 0.1), 0.55) : thumb,
            borderRadius: 2.8 * s }) }),
      ] }),
    text(key + ':name', setting.label, { size: 6.8 * s, weight: 500,
      color: mixColor(c.muted, c.text, selected ? 0.9 : 0.72),
      style: { width: width - 34 * s, whiteSpace: 'normal', overflowWrap: 'break-word', maxLines: 2 } }),
  ]));
  const fullHeight = (setting.labelLines === 2 ? 25 : 24) * s;
  return wrapRow(setting, c, width, fullHeight,
    button(key, setting.action, c, layers,
      { ...noPad, width, minHeight: 24 * s, height: 'auto' },
      { stateValues: { selected }, ...(setting.leaving === true ? { disabled: true } : {}) }));
}

function slider(setting, c, width) {
  const { key, min, max, numericValue, editable } = setting, s = c.scale;
  const t = Math.max(0, Math.min(1, (numericValue - min) / (max - min || 1)));
  const w = width - 10 * s;
  const valueW = Math.min(0.48 * width, Math.max(20, (setting.valueWidth ?? 0) + 8) * s);
  const innerW = Math.max(4 * s, valueW - 8 * s);
  const textLeft = 4 * s, textRight = textLeft + innerW;
  const x = width - 5 * s - valueW;
  const editing = !!setting.editing;
  const dragging = setting.dragging === true;
  const activityId = setting.activityId ?? 0;
  const rejectId = setting.rejectId ?? 0;
  const scroll = (setting.scrollOffset ?? 0) * s;
  const selStart = (setting.selectionStart ?? 0) * s - scroll;
  const selEnd = (setting.selectionEnd ?? 0) * s - scroll;
  const selA = Math.max(0, Math.min(innerW, Math.min(selStart, selEnd)));
  const selB = Math.max(0, Math.min(innerW, Math.max(selStart, selEnd)));
  const selLeft = textLeft + Math.min(selA, selB);
  const selWidth = Math.max(0, selB - selA);
  const caretW = Math.max(0.7, 0.52 * s);
  const caretRaw = (setting.caret ?? 0) * s - scroll;
  const caretLeft = textLeft + Math.max(0, Math.min(Math.max(0, innerW - caretW), caretRaw));
  const fieldItems = [
    ...fieldLayers(key + ':field', c, s, valueW, 11 * s, 3.5 * s, {
      fieldId: key, editing, activityId, rejectId, rejectChar: setting.rejectChar ?? '',
    }),
  ];
  if (editing) {
    if (selWidth > 0.01) {
      fieldItems.push(ui.shape({ key: key + ':field:selection', shape: 'rect', ...passive,
        fill: withOpacity(c.accent, 0.46),
        style: ui.absolute(selLeft, 1.5 * s, selWidth, 8 * s) }));
    }
    fieldItems.push(ui.text({ key: key + ':field:text', text: setting.inputValue ?? '',
      ...passive, verticalAlign: 'center', color: c.text,
      textOffsetX: (setting.inputAlign ?? 0) * s - scroll,
      style: fieldTextStyle(6.8 * s, c.text, 400, ui.absolute(textLeft, 0, innerW, 11 * s, {
        textAlign: 'left', textOverflow: 'clip', clip: true })) }));
    fieldItems.push(ui.shape({ key: key + ':field:caret', shape: 'rect', ...passive, fill: '#FFFFFFFF',
      style: ui.absolute(caretLeft, 1.9 * s, caretW, 7.2 * s) }));
    const ghost = rejectGlyph(key + ':field:reject', setting, c, s, 6.8 * s,
      ui.absolute(textLeft + (setting.rejectX ?? 0) * s - scroll, 0.8 * s, 16 * s, 10 * s));
    if (ghost) fieldItems.push(ghost);
  } else {
    fieldItems.push(ui.text({ key: key + ':field:text', text: String(setting.value ?? ''),
      ...passive, verticalAlign: 'center', color: c.text,
      style: fieldTextStyle(6.8 * s, c.text, 400, ui.absolute(textLeft, 0, innerW, 11 * s, {
        textAlign: 'right', textOverflow: 'ellipsis', clip: true })) }));
  }
  const field = button(key + ':field', editable ? 'workspace:numeric:' + key : '', c, fieldItems,
    ui.absolute(x, 0.4 * s, valueW, 11 * s, { paddingLeft: 0, paddingRight: 0, gap: 0,
      borderRadius: 3.5 * s, cursor: editable ? 'text' : 'default' }),
    { stateValues: { editing, selected: false }, stateMotions: motion });
  const trackLayers = [
    ui.shape({ key: key + ':rail', ...passive, shape: 'rounded', radius: 0.6 * s,
      fill: mixColor(c.settingSurface, c.settingHover, 0.55), style: ui.absolute(0, 3 * s, w, 1.2 * s) }),
    ui.shape({ key: key + ':progress', ...passive, shape: 'rounded-gradient', radius: 0, angle: 0,
      startColor: c.controlStart, endColor: c.controlEnd, renderWidth: w * t,
      style: ui.absolute(0, 3 * s, w, 1.2 * s) }),
    ui.shape({ key: key + ':knob', ...passive, shape: 'rounded', radius: 0.6 * s, stateSource: 'parent',
      fillReactive: { base: withOpacity(mixColor(c.text, c.muted, 0.20), 1), mix: c.controlStart,
        mixBase: 0.25, mixTerms: { hover: 0.20, dragging: 0.16 } },
      style: ui.absolute(w * t - 0.6 * s, 1.5 * s, 1.2 * s, 4.2 * s) }),
  ];
  return wrapRow(setting, c, width, 24 * s,
    ui.stack({ key, ...passive, disabled: setting.leaving === true,
      style: { position: 'relative', width, height: 24 * s, flexShrink: 0 }, children: [
        label(key + ':name', setting.label, c.text, 6.8 * s, ui.absolute(5 * s, 0, Math.max(4 * s, x - 10 * s), 12 * s)),
        field,
        button(key + ':number', editable ? 'workspace:track:number:' + key : '', c, trackLayers,
          ui.absolute(5 * s, 12 * s, w, 8 * s, { ...noPad, cursor: 'ew-resize' }),
          { stateValues: { selected: false, dragging, editing }, stateMotions: motion }),
      ] }));
}

function options(setting, c, width) {
  const { key } = setting, s = c.scale, group = setting.kind === 'option_group';
  const limit = width - 10 * s, start = (group ? 8 : 6) * s;
  const widths = setting.options.map(option =>
    Math.min(limit - (group ? 3 : 1) * s, (option.labelWidth + (group ? 9 : 2)) * s));
  const slots = widths.map((w, index) => {
    const position = widths.slice(0, index + 1).reduce((last, size) => {
      const wrap = last.end > 0 && last.end + size >= limit;
      return { end: wrap ? size : last.end + size, y: last.y + (wrap ? 8 * s : 0) };
    }, { end: 0, y: 0 });
    return { option: setting.options[index], x: position.end - w, y: position.y, w };
  });
  const y = slots.length ? slots[slots.length - 1].y : 0;
  const choices = slots.map(slot => {
    const { option, w } = slot;
    const id = key + ':option:' + option.id;
    const offset = group ? 6.5 * s : 0;
    const selectedColor = option.selected ? c.accent : c.muted;
    const items = [];
    if (group) {
      items.push(ui.shape({ key: id + ':box', ...passive, shape: 'rounded', radius: s,
        fill: withOpacity(c.faint, 0.20), stateSource: 'parent',
        fillReactive: { base: withOpacity(c.faint, 0.20), mix: c.accent, mixBase: 0, mixTerms: { selected: 1 },
          alphaBase: 52 / 255, alphaTerms: { hover: 0.10, selected: 0.66 } },
        style: ui.absolute(0, 1.35 * s, 4.5 * s, 4.5 * s) }));
      items.push(ui.svg({ key: id + ':check', asset: 'check', tint: c.text, ...passive,
        stateSource: 'parent', opacityReactive: { base: 0, terms: { selected: 1 } },
        scaleTo: 1, scaleSignal: 'selected',
        style: { position: 'absolute', left: 0.3 * s, top: 1.65 * s, width: 3.9 * s, height: 3.9 * s,
          scale: 0.72 } }));
    }
    const labelStyle = ui.absolute(offset, 0, w - offset, 8 * s);
    if (!group) {
      items.push(text(id + ':label', option.label, { size: 6.5 * s, weight: 500,
        color: selectedColor, stateSource: 'parent', runtimeMarquee: true,
        props: { textGradient: true, gradientStartColor: selectedColor, gradientEndColor: selectedColor,
          gradientAngle: 0, selectGradient: true, optionAccent: c.accent, optionMuted: c.muted },
        style: labelStyle }));
    } else {
      items.push(text(id + ':label', option.label, { size: 6.5 * s, weight: 500,
        color: selectedColor, stateSource: 'parent', runtimeMarquee: true,
        props: { colorReactive: { base: c.muted, mix: c.accent, mixBase: 0,
          mixTerms: { selected: 1, hover: 0.36 } } },
        style: labelStyle }));
    }
    return button(id, option.action, c, items, ui.absolute(start + slot.x, slot.y + 10.7 * s, w, 8 * s,
      { ...noPad, opacity: option.problemCode ? 0.55 : 1 }),
      { stateValues: { selected: option.selected }, stateMotions: motion });
  });
  return wrapRow(setting, c, width, 22 * s + y,
    ui.stack({ key, ...passive, disabled: setting.leaving === true,
      style: { position: 'relative', width, height: 22 * s + y, flexShrink: 0 },
      children: [
        label(key + ':name', setting.label, c.text, 6.5 * s, ui.absolute(5 * s, 1.3 * s, limit, 8 * s), 500),
        ...choices,
      ] }));
}

function bind(setting, c, width) {
  const { key } = setting, s = c.scale;
  const capturing = setting.binding === true;
  const raw = setting.value || 'NONE';
  const display = capturing && (raw === ':' || raw === '') ? '...' : raw;
  const none = raw.toUpperCase() === 'NONE' || raw === ':';
  const chip = Math.min(width - 57 * s, Math.max(34, (setting.valueWidth ?? 0) + 14) * s);
  const x = width - 7 * s - chip;
  const canvas = ui.inset({ left: 2 * s, right: 2 * s, top: 2 * s, bottom: 2 * s });
  const activityId = setting.activityId ?? 0;
  const baseFill = withOpacity(c.settingSoft, 0.30);
  const idleInk = mixColor(c.muted, c.text, 0.72);
  const summaryInk = none ? mixColor(c.muted, c.text, 0.48) : c.text;
  const layers = [
    haloGlow(key + ':glow', c, {
      radius: 5 * s, variant: 'card', style: canvas,
      terms: { hover: 1, editing: 1 }, opacity: { hover: 0.75, editing: 1 },
    }),
  ];
  if (capturing && activityId > 0) {
    layers.push(ui.shape({ key: key + ':bindPulse', ...passive, shape: 'halo-glow', radius: 5 * s,
      variant: 'card', phase: 0.32, translucent: true, effectPalette: c.effects.halo,
      effectParams: [4, 3, 3, 0], style: canvas,
      animation: animate.plan({ id: 'bind-pulse:' + key + ':' + activityId, mount: [
        animate.tween('runtimeOpacity', 0.8, 0, { durationMs: 420, easing: 'OUT_CUBIC' }),
      ] }) }));
  }
  layers.push(surface(key + ':card', c, canvas, 5 * s, 0.38, true, {
    strokeWidth: 0.42 * s,
    strokeReactive: { base: c.faint, mix: c.accent, mixBase: 0,
      mixTerms: { hover: 0.55, editing: 1 },
      alphaBase: 0, alphaTerms: { hover: 0.32, editing: 0.78 } },
  }));
  layers.push(label(key + ':label', setting.label, idleInk, 6.8 * s,
    ui.absolute(7 * s, 0, x - 12 * s, 22 * s), 400, {
      marqueeFadeWidth: 6 * s,
      colorReactive: { base: idleInk, mix: c.text, mixBase: 0,
        mixTerms: { hover: 0.36, editing: 0.62 } },
    }));
  layers.push(ui.shape({ key: key + ':chip', ...passive, shape: 'rounded', radius: 3.55 * s,
    fill: baseFill, stroke: withOpacity(none ? c.faint : c.accent, none ? 0.24 : 0.42),
    strokeWidth: 0.42 * s, stateSource: 'parent',
    fillReactive: { base: baseFill, mix: withOpacity(c.settingHover, 0.55), mixBase: 0,
      mixTerms: { hover: 0.7, editing: 0.2 } },
    strokeReactive: { base: withOpacity(none ? c.faint : c.accent, none ? 0.24 : 0.42),
      mix: c.accent, mixBase: 0, mixTerms: { hover: 0.72, editing: 1 },
      alphaBase: none ? 0.24 : 0.42, alphaTerms: { hover: 0.30, editing: 0.40 } },
    style: ui.absolute(x + 0.45 * s, 4.7 * s, chip - 0.9 * s, 12.6 * s) }));
  layers.push(ui.shape({ key: key + ':chipActive', ...passive, shape: 'rounded-gradient', radius: 3.55 * s,
    startColor: withOpacity(c.controlStart, 0.50), endColor: withOpacity(c.controlEnd, 0.42),
    angle: c.controlAngle, style: ui.absolute(x + 0.45 * s, 4.7 * s, chip - 0.9 * s, 12.6 * s),
    stroke: withOpacity(c.accent, 0.78), strokeWidth: 0.42 * s, stateSource: 'parent',
    opacityReactive: { base: 0, terms: { editing: 1 } } }));
  layers.push(label(key + ':summary', display, summaryInk, 6.8 * s,
    ui.absolute(x, 0, chip, 22 * s, { textAlign: 'center' }), 400, {
      marqueeFadeWidth: 6 * s,
      colorReactive: { base: summaryInk, mix: c.text, mixBase: 0,
        mixTerms: { hover: 0.3, editing: 0.45 } },
    }));
  return wrapRow(setting, c, width, 22 * s,
    button(key, setting.editable ? 'workspace:bind:' + key : '', c, layers,
      { ...noPad, width, height: 22 * s },
      { stateValues: { selected: false, editing: capturing }, ...(setting.leaving === true ? { disabled: true } : {}) }));
}

function textField(setting, c, width) {
  const { key } = setting, s = c.scale;
  const fieldW = width - 10 * s, fieldH = 13 * s, innerW = fieldW - 8 * s;
  const editing = !!setting.editing;
  const activityId = setting.activityId ?? 0;
  const rejectId = setting.rejectId ?? 0;
  const textLeft = 4 * s;
  const scroll = (setting.scrollOffset ?? 0) * s;
  const selStart = (setting.selectionStart ?? 0) * s - scroll;
  const selEnd = (setting.selectionEnd ?? 0) * s - scroll;
  const selA = Math.max(0, Math.min(innerW, Math.min(selStart, selEnd)));
  const selB = Math.max(0, Math.min(innerW, Math.max(selStart, selEnd)));
  const selLeft = textLeft + Math.min(selA, selB);
  const selWidth = Math.max(0, selB - selA);
  const caretW = Math.max(0.7, 0.5 * s);
  const caretRaw = (setting.caret ?? 0) * s - scroll;
  const caretLeft = textLeft + Math.max(0, Math.min(Math.max(0, innerW - caretW), caretRaw));
  const items = [
    ...fieldLayers(key + ':field', c, s, fieldW, fieldH, 3.5 * s, {
      fieldId: key, editing, idleSurface: true, activityId, rejectId,
      rejectChar: setting.rejectChar ?? '',
    }),
  ];
  if (editing) {
    if (selWidth > 0.01) {
      items.push(ui.shape({ key: key + ':field:selection', shape: 'rect', ...passive,
        fill: withOpacity(c.accent, 0.46),
        style: ui.absolute(selLeft, 1.6 * s, selWidth, 9.8 * s) }));
    }
    items.push(ui.text({ key: key + ':field:text', text: setting.inputValue ?? '',
      ...passive, verticalAlign: 'center', color: c.text, textOffsetX: -scroll,
      style: fieldTextStyle(6.1 * s, c.text, 500, ui.absolute(textLeft, 0, innerW, fieldH, {
        textAlign: 'left', textOverflow: 'clip', clip: true })) }));
    items.push(ui.shape({ key: key + ':field:caret', shape: 'rect', ...passive, fill: '#FFFFFFFF',
      style: ui.absolute(caretLeft, 2.1 * s, caretW, 8.8 * s) }));
    const ghost = rejectGlyph(key + ':field:reject', setting, c, s, 6.1 * s,
      ui.absolute(textLeft + (setting.rejectX ?? 0) * s - scroll, 1.2 * s, 16 * s, 11 * s));
    if (ghost) items.push(ghost);
  } else {
    items.push(text(key + ':field:text', setting.value, {
      size: 6.1 * s, weight: 500, color: c.text,
      runtimeMarquee: true, marqueeSpeed: 15 * s, marqueeHoldMs: 420,
      marqueeFadeWidth: 7 * s, stateSource: 'parent',
      style: ui.absolute(4 * s, 0, innerW, fieldH) }));
  }
  const field = button(key + ':field', setting.editable ? 'workspace:text:' + key : '', c, items,
    ui.absolute(5 * s, 10.5 * s, fieldW, fieldH, { paddingLeft: 0, paddingRight: 0, gap: 0,
      borderRadius: 3.5 * s, cursor: setting.editable ? 'text' : 'default', height: fieldH }),
    { stateValues: { editing, selected: false }, stateMotions: motion });
  return wrapRow(setting, c, width, 27 * s,
    ui.stack({ key, ...passive, disabled: setting.leaving === true,
      style: { position: 'relative', width, height: 27 * s, flexShrink: 0 }, children: [
        text(key + ':label', setting.label, { size: 6.3 * s, weight: 500, color: c.text,
          runtimeMarquee: true, stateSource: 'parent',
          style: ui.absolute(5 * s, 1.8 * s, width - 10 * s, 8 * s) }),
        field,
      ] }));
}

export function settingRow(setting, c, width) {
  const kind = setting.kind;
  if (kind === 'boolean') return toggle(setting, c, width);
  if (kind === 'number') return slider(setting, c, width);
  if (kind === 'option_group' || kind === 'choice') return options(setting, c, width);
  if (kind === 'color') {
    const node = colorRow(setting, c, width, setting.leaving === true);
    if (setting.leaving !== true && (setting.rowAnim ?? 1) >= 0.999) return node;
    return wrapRow(setting, c, width, colorRowHeight(setting, c, width), node);
  }
  if (kind === 'bind') return bind(setting, c, width);
  if (kind === 'text') return textField(setting, c, width);
  const s = c.scale, key = setting.key;
  return wrapRow(setting, c, width, 21 * s,
    button(key, '', c, [
      label(key + ':label', setting.label, c.text, 6.8 * s, { width: width * 0.55 }),
      label(key + ':summary', setting.value, c.muted, 6.1 * s,
        { width: width * 0.45 - 13 * s, textAlign: 'right' }, 500),
    ], { width, height: 21 * s }, { ...(setting.leaving === true ? { disabled: true } : {}) }));
}
