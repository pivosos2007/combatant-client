/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui } from '../../api/ui.js';
import { color, paint } from '../../api/paint.js';
import { mixColor, withOpacity } from '../../api/theme-effects.js';
import {
  column, fieldLayers, fill, glyph, motion, passive, rejectGlyphPlan, surface, text,
} from "./controls.js";

const hues = ['#FFFF0000', '#FFFFFF00', '#FF00FF00', '#FF00FFFF', '#FF0000FF', '#FFFF00FF', '#FFFF0000'];

function control(key, action, style, children, extra = {}) {
  return ui.button({ key, interactive: !!action, disabled: !action, stateMotions: motion,
    ...(action ? { onClick: action } : {}), ...extra, children,
    style: { cursor: action ? 'pointer' : 'default', flexShrink: 0, ...style } });
}

function rounded(key, radius, value, style, props = {}) {
  return ui.shape({ key, ...passive, shape: 'rounded', radius, fill: value, style, props });
}

function gradient(key, radius, start, end, angle, style = fill, props = {}) {
  return ui.shape({ key, ...passive, shape: 'rounded-gradient', radius,
    style, props: { ...paint.linear(start, end, angle), ...props } });
}

function conic(key, radius, start, mid, end, angle, style = fill, props = {}) {
  return ui.shape({ key, ...passive, shape: 'rounded-conic-gradient', radius, style,
    startColor: start, midColor: mid, endColor: end, angle, ...props });
}

function clipped(key, width, height, radius, children) {
  return ui.stack({ key, ...passive, children, style: ui.absolute(0, 0, width, height,
    { clip: true, overflow: 'hidden', layer: true, layerClip: 'rounded', borderRadius: radius }) });
}

function checker(key, width, height, cell, radius) {
  const tiles = [rounded(key + ':light', 0, '#FFE7E7E7', fill)];
  for (let row = 0; row < Math.ceil(height / cell); row++) {
    for (let col = 1 - row % 2; col < Math.ceil(width / cell); col += 2) {
      const x = col * cell, y = row * cell;
      tiles.push(rounded(key + ':dark:' + row + ':' + col, 0, '#FF777777',
        ui.absolute(x, y, Math.min(cell, width - x), Math.min(cell, height - y))));
    }
  }
  return clipped(key + ':checkers', width, height, radius, tiles);
}

function sample(key, value, size, c, framed) {
  const radius = 2 * c.scale;
  const swatch = framed
    ? ui.shape({ key: key + ':ink', ...passive, shape: 'rounded', radius, fill: value,
        stroke: c.faint, strokeWidth: 0.45 * c.scale, style: fill })
    : rounded(key + ':ink', radius, value, fill);
  if (color.alphaByte(value) === 255) return [swatch];
  return [checker(key, size, size, 2 * c.scale, radius), swatch];
}

function marker(key, x, y, s) {
  return ui.shape({ key: key + ':knob', ...passive, shape: 'circle', fill: '#FFFFFFFF',
    stroke: '#FF000000', strokeWidth: s, style: ui.absolute(x - 4 * s, y - 4 * s, 8 * s, 8 * s) });
}

function track(setting, channel, style, children) {
  const action = setting.rainbow ? '' : 'workspace:track:' + channel + ':' + setting.key;
  return control(setting.key + ':' + channel, action, style, children);
}

function plane(setting, c, square, height) {
  const { key, hue, saturation, brightness, alphaAllowed, alpha, hueColor, value } = setting;
  const s = c.scale, bar = 4 * s, radius = bar / 2, step = height / 6;
  const border = { strokeWidth: 0.45 * s, ...paint.stroke(paint.solid('#3AFFFFFF')) };
  const spectrum = hues.slice(1).map((next, i) => gradient(key + ':band:' + i, 0, hues[i], next, 90,
    ui.absolute(0, i * step, bar, step + 0.2)));
  const items = [
    track(setting, 'sv', ui.absolute(0, 0, square, height), [
      gradient(key + ':white', 6 * s, '#FFFFFFFF', hueColor, 0),
      gradient(key + ':black', 6 * s, '#00FFFFFF', '#FF000000', 90, fill, border),
      marker(key + ':sv', (setting.rainbow ? 1 : saturation) * square, setting.rainbow ? 0 : (1 - brightness) * height, s),
    ]),
    track(setting, 'hue', ui.absolute(square + 5 * s, 0, bar, height), [
      clipped(key + ':hues', bar, height, radius, spectrum),
      rounded(key + ':hue-edge', radius, '#00000000', fill, border),
      marker(key + ':hue', radius, setting.rainbow ? 0 : hue * (height - 1), s),
    ]),
  ];
  if (alphaAllowed) items.push(track(setting, 'alpha', ui.absolute(square + 14 * s, 0, bar, height), [
    checker(key + ':alpha', bar, height, 3 * s, radius),
    gradient(key + ':alpha-rail', radius, withOpacity(value, 1), withOpacity(value, 0), 90, fill, border),
    marker(key + ':alpha', radius, (1 - alpha) * (height - 1), s),
  ]));
  return items;
}

function channels(setting, c, square, top) {
  const s = c.scale, height = 7 * s, width = square - 26 * s;
  const rgba = color.toRgba(setting.value);
  const names = ['red', 'green', 'blue', 'opacity'];
  return names.slice(0, setting.alphaAllowed ? 4 : 3).map((name, i) => {
    const key = setting.key + ':' + name;
    const stop = byte => color.fromRgb(i === 0 ? byte : rgba[0], i === 1 ? byte : rgba[1],
      i === 2 ? byte : rgba[2], i === 3 ? byte : rgba[3]);
    const layers = [];
    if (i === 3) layers.push(checker(key, width, height, 3 * s, 2.5 * s));
    layers.push(gradient(key + ':rail', 0, stop(0), stop(255), 0),
      rounded(key + ':knob', s, c.text, ui.absolute((setting.rainbow && i < 3 ? 0 : width * rgba[i] / 255) - s, -s, 2 * s, height + 2 * s)));
    return ui.stack({ key: key + ':row', ...passive, style: ui.absolute(0, top + i * 12 * s, square, height),
      children: [
        text(key + ':label', 'RGBA'[i], { size: 5.5 * s, weight: 300, color: c.muted,
          style: ui.absolute(0, -0.3 * s, 8 * s, height) }),
        track(setting, name, ui.absolute(8 * s, 0, width, height), layers),
        text(key + ':value', rgba[i], { size: 5.2 * s, weight: 300, color: c.muted,
          style: ui.absolute(square - 15 * s, -0.15 * s, 15 * s, height) }),
      ] });
  });
}

function preset(setting, c, value, x, y, list = false) {
  const id = setting.key + (list ? ':list:' : ':preset:') + value.slice(1);
  const payload = value.slice(1) + ':' + setting.key;
  const size = 8 * c.scale;
  return control(id, 'workspace:preset:' + payload, ui.absolute(x, y, size, size),
    sample(id, setting.alphaAllowed ? value : withOpacity(value, 1), size, c, true),
    { onSecondaryClick: 'workspace:remove:' + payload });
}

function paletteRow(setting, c, width) {
  const { key, presets = [], presetsOpen } = setting, s = c.scale;
  const actions = [['presets', 'folder-closed'], ['save', 'heart-plus'], ['delete', 'minus']];
  const start = width - 42 * s, height = 12 * s;
  const count = Math.max(1, Math.floor((start - 14 * s) / (11 * s)));
  const children = [
    glyph(key + ':palette', 'palette', withOpacity(c.muted, 190 / 255), 8 * s, ui.absolute(0, 2 * s, 8 * s, 8 * s)),
    ...presets.slice(0, count).map((value, i) => preset(setting, c, value, (1 + i) * 11 * s, 2 * s)),
    gradient(key + ':group', 4 * s,
      presetsOpen ? withOpacity(c.controlStart, 0.32) : withOpacity(c.settingSoft, 0.13),
      presetsOpen ? withOpacity(c.controlEnd, 0.32) : withOpacity(c.settingSoft, 0.13),
      c.controlAngle, ui.absolute(start, 0, 42 * s, height),
      { strokeWidth: 0.45 * s, ...paint.stroke(presetsOpen
        ? paint.linear(withOpacity(c.controlStart, 0.78), withOpacity(c.controlEnd, 0.78), c.controlAngle)
        : paint.solid(withOpacity(c.faint, 62 / 255))) }),
  ];
  const baseTint = mixColor(c.muted, c.text, 0.55);
  actions.forEach(([action, asset], i) => {
    const id = key + ':' + action, x = start + i * 14 * s;
    if (i) children.push(rounded(id + ':divider', 0, withOpacity(c.faint, 55 / 255),
      ui.absolute(x, 2 * s, 0.45 * s, 8 * s)));
    const ref = action === 'delete' && !presets.length ? '' : 'workspace:' + action + ':' + key;
    const iconStyle = { position: 'absolute', left: 3.5 * s, top: 2.5 * s, width: 7 * s, height: 7 * s };
    const items = [];
    if (action === 'presets') {
      items.push(
        ui.svg({ key: id + ':icon', asset: 'folder-closed', tint: baseTint, ...passive,
          stateSource: 'parent', scaleTo: 0.84, scaleSignal: 'presets',
          tintReactive: { base: baseTint, mix: c.accent, mixBase: 0, mixTerms: { hover: 0.5, presets: 1 },
            alphaBase: 0.78, alphaTerms: { hover: 0.22 } },
          opacityReactive: { base: 1, terms: { presets: -1 } },
          style: { ...iconStyle, scale: 1 } }),
        ui.svg({ key: id + ':icon:open', asset: 'folder-open', tint: c.accent, ...passive,
          stateSource: 'parent', scaleTo: 1, scaleSignal: 'presets',
          opacityReactive: { base: 0, terms: { presets: 1 } },
          style: { ...iconStyle, scale: 0.84 } }),
      );
    } else {
      items.push(ui.svg({ key: id + ':icon', asset, tint: baseTint, ...passive,
        stateSource: 'parent', scaleTo: 1.16, scaleSignal: 'hover',
        tintReactive: { base: baseTint, mix: c.text, mixBase: 0, mixTerms: { hover: 1 },
          alphaBase: 0.72, alphaTerms: { hover: 0.28 } },
        style: { ...iconStyle, scale: 1 } }));
    }
    children.push(control(id, ref, ui.absolute(x, 0, 14 * s, height), items, {
      ...(action === 'presets' ? { stateValues: { presets: presetsOpen }, stateMotions: motion } : {}),
    }));
  });
  return ui.stack({ key: key + ':palette-row', ...passive,
    stateValues: { presets: presetsOpen }, stateMotions: motion,
    style: { width, height, marginTop: 3 * s, flexShrink: 0 }, children });
}

function presetList(setting, c, width, y) {
  const { key, presets = [] } = setting, s = c.scale;
  const step = 11 * s, cols = Math.max(1, Math.floor((width - 13 * s) / step));
  const height = Math.max(0, Math.ceil(presets.length / cols) * step - 3 * s);
  return ui.stack({ key: key + ':list-box', ...passive, style: ui.absolute(0, y, width, 31 * s, {
    backgroundColor: withOpacity(c.settingSoft, 0.15), borderRadius: 4 * s,
    borderWidth: 0.42 * s, borderColor: withOpacity(c.faint, 58 / 255) }), children: [
    ui.scroll({ key: key + ':presets-list', interactive: true, wheelStep: step, smoothScroll: true,
      scrollbar: height > 23 * s, scrollbarWidth: 1.7 * s, scrollbarMinThumb: 8 * s,
      scrollbarRadius: 0.85 * s, ...c.scroll,
      style: ui.absolute(4 * s, 4 * s, width - 8 * s, 23 * s, { overflow: 'scroll-y', clip: true }),
      children: [ui.stack({ key: key + ':grid', ...passive,
        style: { position: 'relative', width: width - 13 * s, height, flexShrink: 0 },
        children: presets.map((value, i) => preset(setting, c, value, i % cols * step, Math.floor(i / cols) * step, true)) })] }),
  ] });
}

function hexInput(setting, c, width) {
  const { key, editing, value, alphaAllowed, hexLabelWidth = 11 } = setting, s = c.scale;
  const code = editing ? (setting.inputValue ?? '') : value.slice(alphaAllowed ? 1 : 3);
  const x = (16 + hexLabelWidth) * s, w = width - x - 17 * s, h = 12 * s;
  const ink = setting.hexError ? mixColor(c.danger, '#FFFFFFFF', 0.28) : c.text;
  const activityId = setting.activityId ?? 0;
  const rejectId = setting.rejectId ?? 0;
  const chars = [];
  if (editing && setting.selectionEnd > setting.selectionStart) {
    chars.push(ui.shape({ key: key + ':hex-selection', shape: 'rect', ...passive,
      fill: withOpacity(c.accent, 0.48),
      style: ui.absolute(setting.selectionStart * s, 2 * s,
        (setting.selectionEnd - setting.selectionStart) * s, 8 * s) }));
  }
  chars.push(text(key + ':code', '#' + code, { size: 5.4 * s, weight: 500, color: ink, style: fill }));
  if (editing) {
    chars.push(ui.shape({ key: key + ':hex-caret', shape: 'rect', ...passive, fill: '#FFFFFFFF',
      style: ui.absolute(setting.caret * s, 2.4 * s, Math.max(0.55, 0.45 * s), 7.2 * s) }));
  }
  const children = [
    ...fieldLayers(key + ':hex', c, s, width, h, 3 * s, {
      fieldId: key, editing: !!editing, idleSurface: true, invalid: !!setting.hexError,
      activityId, rejectId, rejectChar: setting.rejectChar ?? '',
    }),
  ];
  children.push(
    glyph(key + ':brush', 'brush', withOpacity(c.muted, 185 / 255), 6 * s, ui.absolute(3 * s, 3 * s, 6 * s, 6 * s)),
    text(key + ':hex-label', 'HEX', { size: 5.4 * s, weight: 500, color: withOpacity(c.muted, 175 / 255),
      style: ui.absolute(12 * s, 0, (hexLabelWidth + 1) * s, h) }),
    ui.stack({ key: key + ':hex-text', ...passive, children: chars,
      style: ui.absolute(x, 0, w, h, { overflow: 'hidden', clip: true }) }),
  );
  if (editing && rejectId > 0 && setting.rejectChar) {
    children.push(text(key + ':hex-reject', setting.rejectChar, {
      size: 5.4 * s, weight: 600, color: mixColor(c.danger, '#FFFFFFFF', 0.38),
      animation: rejectGlyphPlan('hex-glyph:' + key + ':' + rejectId, s, setting.rejectDir ?? 1, 340),
      style: ui.absolute(x + (setting.rejectX ?? 0) * s, 1.2 * s, 14 * s, 10 * s) }));
  }
  children.push(
    ui.stack({ key: key + ':hex-preview', ...passive, style: ui.absolute(width - 11 * s, 1.5 * s, 9 * s, 9 * s),
      children: sample(key + ':preview', value, 9 * s, c, false) }),
  );
  return control(key + ':hex', 'workspace:hex:' + key,
    { position: 'relative', width, height: h, marginTop: 3 * s, cursor: 'text', borderRadius: 3 * s },
    children,
    { stateValues: { editing: !!editing, selected: false }, stateMotions: motion });
}

function actions(setting, c, width) {
  const { key, rainbow, rgb } = setting, s = c.scale;
  const w = (width - 4 * s) / 2, h = 10.5 * s, radius = 4 * s;
  const strokeWidth = 0.45 * s;
  const name = (id, label, active) => text(key + ':' + id, label, {
    color: active ? label === 'RGB' ? c.accent : c.text : c.muted, stateSource: 'parent',
    props: !active ? { colorReactive: { base: c.muted, mix: c.text,
      mixBase: label === 'RGB' ? 0.68 : 0, mixTerms: { hover: label === 'RGB' ? 0.32 : 0.62 } } } : {},
    size: 6 * s, weight: 500, style: ui.absolute(0, -0.2 * s, w, h, { textAlign: 'center' }),
  });
  const rgbFace = rgb
    ? gradient(key + ':rgb-face', radius, withOpacity(c.controlStart, 0.26), withOpacity(c.controlEnd, 0.26),
      c.controlAngle, fill, { strokeWidth, ...paint.stroke(paint.solid(withOpacity(c.faint, 0.52))) })
    : rounded(key + ':rgb-face', radius, c.settingSoft, fill, { stateSource: 'parent', strokeWidth,
      fillReactive: { base: c.settingSoft, mix: c.settingHover, mixTerms: { hover: 0.72 } },
      strokeReactive: { base: c.faint, alphaBase: 58 / 255, alphaTerms: { hover: 65 / 255 } } });
  const rnbFace = conic(key + ':rnb-face', radius,
    rainbow ? '#CDFF3333' : '#00000000',
    rainbow ? '#CD33C6FF' : '#00000000',
    rainbow ? '#CDFF3333' : '#00000000',
    25, fill, { strokeWidth, stroke: '#FFFFFFFF', stateSource: 'parent',
      ...(!rainbow ? { opacityReactive: { base: 0, terms: { hover: 1 } } } : {}) });
  const rnbBase = rounded(key + ':rnb-base', radius, withOpacity(c.settingSoft, 70 / 255), fill, {
    stateSource: 'parent', strokeWidth, stroke: withOpacity(c.faint, 72 / 255),
    fillReactive: { base: c.settingSoft, mix: c.settingHover, mixTerms: { hover: 0.75 },
      alphaBase: 70 / 255, alphaTerms: { hover: 42 / 255 } },
  });
  return ui.stack({ key: key + ':tools', ...passive, style: { width, height: h + 8 * s, marginTop: 3 * s, flexShrink: 0 }, children: [
    control(key + ':rgb', 'workspace:rgb:' + key, ui.absolute(0, 0, w, h), [rgbFace, name('format', 'RGB', rgb)]),
    control(key + ':rnb', 'workspace:rainbow:' + key, ui.absolute(w + 4 * s, 0, w, h),
      [...(rainbow ? [] : [rnbBase]), rnbFace, name('rnb-label', 'RNB', rainbow)]),
  ] });
}

function section(key, width, height, open, content) {
  return ui.spacer({ key, ...passive, disabled: !open, intrinsicHeight: height,
    style: { position: 'relative', width, flexShrink: 0, clip: true, overflow: 'hidden' },
    children: [ui.stack({ key: key + ':content', ...passive, style: ui.absolute(0, 0, width, height),
      children: content })] });
}

function pickerMetrics(setting, c, width) {
  const s = c.scale, bars = (setting.alphaAllowed ? 18 : 9) * s;
  const square = Math.min(72 * s, Math.max(0, width - 14 * s - bars));
  const rgbHeight = setting.rgb || setting.rgbClosing ? (setting.alphaAllowed ? 50 : 38) * s : 0;
  const presetsHeight = setting.presetsOpen || setting.presetsClosing ? 34 * s : 0;
  return { s, bars, square, inner: square + bars, planeHeight: 60 * s, rgbHeight, presetsHeight,
    height: 117.5 * s + rgbHeight + presetsHeight };
}

export function colorRowHeight(setting, c, width) {
  const s = c.scale, progress = setting.editable && (setting.progress ?? 0) > 0 ? setting.progress : 0;
  return 18 * s + (progress > 0 ? pickerMetrics(setting, c, width).height * progress : 0);
}

function picker(setting, c, width) {
  const { key, alphaAllowed, expanded, progress } = setting, s = c.scale;
  const metrics = pickerMetrics(setting, c, width);
  const { bars, square, inner, planeHeight, rgbHeight, presetsHeight, height } = metrics;
  const rows = [ui.stack({ key: key + ':plane', ...passive,
    style: { width: inner, height: planeHeight + s, flexShrink: 0 },
    children: plane(setting, c, square, planeHeight) })];
  if (rgbHeight) rows.push(section(key + ':channels', inner, rgbHeight, setting.rgb,
    channels(setting, c, square, 6 * s)));
  rows.push(paletteRow(setting, c, inner));
  if (presetsHeight) rows.push(section(key + ':presets-box', inner, presetsHeight, setting.presetsOpen,
    [presetList(setting, c, inner, 3 * s)]));
  rows.push(hexInput(setting, c, inner), actions(setting, c, inner));
  return ui.spacer({ key: key + ':reveal', ...passive, disabled: !expanded,
    intrinsicHeight: height * progress, runtimeOpacity: progress,
    style: { position: 'relative', width, flexShrink: 0, clip: true, overflow: 'hidden' },
    children: [
      surface(key + ':surface', c, ui.inset({ left: 0, top: 0, right: width - inner - 10 * s, bottom: 0 }), 6 * s, 0.9),
      column({ key: key + ':body', align: 'start',
        style: ui.absolute(0, 0, inner + 10 * s, height, { paddingLeft: 5 * s, paddingTop: 5 * s }) }, rows),
    ] });
}

export function colorRow(setting, c, width, disabled = false) {
  const { key, editable, label, value, progress } = setting, s = c.scale;
  const header = control(key + ':trigger', editable ? 'workspace:fold:' + key : '',
    { position: 'relative', width, height: 18 * s }, [
      text(key + ':value', label, { size: 7 * s, weight: 500, color: c.text,
        runtimeMarquee: true, stateSource: 'parent', style: ui.absolute(7 * s, 0, width - 37 * s, 18 * s) }),
      rounded(key + ':swatch', 3 * s, value, ui.absolute(width - 25 * s, 4 * s, 20 * s, 10 * s)),
    ]);
  return column({ key, align: 'start', style: { width }, disabled },
    [header, ...(editable && progress > 0 ? [picker(setting, c, width)] : [])]);
}
