/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui } from '../../api/ui.js';
import { paint } from '../../api/paint.js';
import { animate } from '../../api/animate.js';
import { mixColor, withOpacity } from '../../api/theme-effects.js';
import { button, caption, column, fill, glass, glyph, haloGlow, motion, passive, row, text } from "./controls.js";
import { settingRow } from "./module_settings.js";

const surfaces = {
  combat: [0, '#FF89170D', '#FFED681A', '#FFFFF0C7'],
  movement: [1, '#FF174D70', '#FF68C5EB', '#FFE2F8FF'],
  visuals: [2, '#FF3D2378', '#FF815AD1', '#FFE9E0FF'],
  misc: [3, '#FF073D66', '#FF168CC4', '#FFDDF6FF'],
  player: [4, '#FF0B5848', '#FF37B596', '#FFDFFFF5'],
};

function tabs(panel, c, width) {
  const key = 'groups:' + panel.id, s = c.scale;
  const h = 9.4 * s, radius = h / 2, gap = 2 * s;
  const viewport = width - 11 * s;
  const widths = panel.groups.map(group => Math.max(26, group.labelWidth + 16) * s);
  const preferred = widths.reduce((a, b) => a + b, 0) + gap * (widths.length - 1);
  const extra = Math.max(0, (viewport - preferred) / widths.length);
  const theme = mixColor(c.start, c.end, 0.5);
  const neutral = mixColor(c.veil, theme, 0.72);
  const slots = panel.groups.map((group, i) => ({
    id: key + ':' + group.id, group, active: group.id === panel.filter,
    x: widths.slice(0, i).reduce((sum, w) => sum + w, 0) + (gap + extra) * i,
    y: 0, width: widths[i] + extra, height: h,
  }));
  const current = slots.find(slot => slot.active);
  const selected = current ? { x: current.x, y: 0, width: current.width, height: h } : undefined;
  const conicStart = c.controlStart;
  const conicMid = mixColor(c.controlEnd, '#FFFFFFFF', 0.28);
  const backgrounds = slots.map(slot => {
    const { id, group, active, x, width: w } = slot;
    return ui.button({
      key: id, interactive: true, onClick: 'workspace:filter:' + panel.id + ':' + group.id,
      ariaLabel: group.label, stateValues: { selected: active }, stateMotions: motion,
      style: ui.absolute(x, 0, w, h, { borderRadius: radius, cursor: 'pointer' }),
      children: [
        ui.shape({ key: id + ':base', ...passive, shape: 'rounded', radius, stateSource: 'parent',
          fill: neutral, fillReactive: { base: neutral, mix: theme, mixBase: 0.26, mixTerms: { hover: 0.24 },
            alphaBase: 104 / 255, alphaTerms: { hover: 16 / 255 } },
          props: paint.stroke(paint.linear(withOpacity(c.start, 17 / 255), withOpacity(c.end, 14 / 255), c.angle)),
          strokeWidth: 0.22 * s, style: fill }),
        ui.shape({ key: id + ':conic', ...passive, shape: 'rounded-conic-gradient', radius,
          startColor: conicStart, midColor: conicMid, endColor: conicStart,
          angle: c.angle, phase: 0, rotationSeconds: 6, stateSource: 'parent',
          opacityReactive: { base: 0.24, terms: { hover: 0.16, selected: 0.36 } },
          style: fill }),
        ui.shape({ key: id + ':tint', ...passive, shape: 'rounded-gradient', radius, angle: c.angle,
          startColor: withOpacity(c.start, 6 / 255), endColor: withOpacity(c.end, 4 / 255), style: fill }),
      ],
    });
  });
  const labels = slots.map(slot => text(slot.id + ':label', slot.group.label, {
    size: 5.2 * s, weight: 500, color: slot.active ? c.text : mixColor(c.muted, c.text, 0.52),
    style: ui.absolute(slot.x, -0.1 * s, slot.width, h, { textAlign: 'center' }),
  }));
  const compound = { ...passive, shape: 'smooth-box-union', first: selected, second: selected,
    smoothing: 2.15 * s, radius, style: fill };
  return ui.scroll({
    key, wheelStep: 20 * s, smoothScroll: true, smoothScrollRate: 0.014, interactive: true,
    style: ui.absolute(3.1 * s, 22.4 * s, viewport + 4.8 * s, h + 4.4 * s, {
      paddingLeft: 2.4 * s, paddingRight: 2.4 * s, overflow: 'scroll-x', clip: true,
      display: 'flex', flexDirection: 'row', alignItems: 'center' }),
    children: [ui.stack({ key: key + ':strip', ...passive,
      style: { position: 'relative', width: Math.max(viewport, preferred), height: h, flexShrink: 0 },
      children: [...backgrounds,
        ui.shape({ key: key + ':indicator', ...compound, fill: withOpacity(mixColor(c.veil, theme, 0.82), 72 / 255) }),
        ui.shape({ key: key + ':tint', ...compound, strokeWidth: 0.3 * s,
          props: { ...paint.linear(withOpacity(c.start, 20 / 255), withOpacity(c.end, 15 / 255), c.angle),
            ...paint.stroke(paint.linear(withOpacity(c.start, 48 / 255), withOpacity(c.end, 40 / 255), c.angle)) } }),
        ...labels],
    })],
  });
}

function moduleRow(m, c, category, width, index = 0) {
  const s = c.scale, key = 'module:' + m.id, h = 20 * s;
  const [effectMode, dark, light, highlight] = surfaces[category];
  const entry = 'workspace:list:' + m.id;
  const action = m.listEdit ? entry : m.available ? 'workspace:module:toggle:' + m.id : '';
  const label = m.binding || m.label;
  const nameX = (m.enabled ? 12 : 10) * s;
  const listSpace = m.listEdit ? 25 * s : 0;
  const nameWidth = width - nameX - 18 * s - listSpace;
  const aliasWidth = m.alias && !m.binding ? Math.min(38 * s, nameWidth * 0.46) : 0;
  const color = !m.available ? '#FFFF7777' : m.enabled ? c.text : mixColor(c.muted, c.text, 0.25);
  const items = [
    ui.shape({ key: key + ':surface', shape: 'category-surface', ...passive, effectMode,
      effectClipKey: 'category:' + category, effectClipRadius: 10 * s, effectSeedKey: m.id,
      stateSource: 'parent', radius: 5 * s, effectPalette: [
        withOpacity(mixColor(dark, c.accent, 0.18), 0.94),
        withOpacity(mixColor(light, c.accentSoft, 0.12), 0.96),
        mixColor(highlight, c.accentSoft, 0.08)],
      style: ui.absolute(3 * s, 2 * s, width - 6 * s, 16 * s) }),
    ui.shape({ key: key + ':line', shape: 'rect', ...passive, fill: withOpacity(c.text, 0.02),
      style: ui.absolute(3 * s, h - 0.5 * s, width - 6 * s, 0.5 * s) }),
    text(key + ':name', label, { color, size: 8 * s, stateSource: 'parent',
      props: m.available ? { colorReactive: { base: c.muted, mix: c.text, mixBase: 0.25,
        mixTerms: { selected: 0.75, hover: 0.20 }, alphaBase: 0.868, alphaTerms: { selected: 0.132 } } } : {},
      runtimeMarquee: true, marqueeSpeed: 17 * s,
      style: ui.absolute(nameX, -0.5 * s, nameWidth - aliasWidth, h) }),
  ];
  if (aliasWidth) {
    items.push(text(key + ':alias', '(aka ' + m.alias + ')', { size: 6.15 * s, weight: 500,
      color: mixColor(c.faint, c.muted, 0.28), runtimeMarquee: true, stateSource: 'parent',
      style: ui.absolute(nameX + nameWidth - aliasWidth + 2 * s, 0, aliasWidth - 2 * s, h) }));
  }
  if (m.listEdit) {
    items.push(text(key + ':listed', m.listed ? '[ON]' : '[OFF]', { size: 7.2 * s, weight: 700,
      color: m.listed ? '#FF5DE878' : '#FFFF5E66',
      style: ui.absolute(nameX + nameWidth, -0.5 * s, listSpace, h, { textAlign: 'right' }) }));
  }
  const icon = (m.available ? 6 : 9) * s;
  items.push(ui.svg({ key: key + ':check', assetType: 'svg', asset: m.available ? 'check' : 'triangle-alert',
    ...passive, stateSource: 'parent', tint: m.available ? c.text : c.danger,
    props: m.available ? { opacityReactive: { base: 0, terms: { selected: 1 } } } : {},
    style: ui.absolute(width - 17 * s, (m.available ? 7 : 5) * s, icon, icon) }));
  return ui.button({ key, interactive: true, stateValues: { selected: m.enabled }, stateMotions: motion,
    ...(action ? { onClick: action } : {}),
    onSecondaryClick: m.listEdit ? entry : 'workspace:module:select:' + m.id,
    onAuxiliaryClick: 'workspace:bind:module:' + m.id + '/bind',
    animation: animate.plan({ id: 'module-enter:' + m.id, mount: [
      animate.tween('runtimeOpacity', 0, 1, { durationMs: 170, delayMs: Math.min(120, index * 12),
        easing: 'OUT_CUBIC' }),
      animate.tween('paintTranslateY', -3 * s, 0, { durationMs: 200, delayMs: Math.min(120, index * 12),
        easing: 'OUT_CUBIC' }),
    ] }),
    style: { position: 'relative', cursor: 'pointer', width, height: h, flexShrink: 0 },
    children: items });
}

function content(panel, c, layout, searching) {
  const key = 'category:' + panel.id, s = c.scale, detail = !!panel.moduleId;
  const header = (detail || searching ? 24 : 39) * s;
  const width = layout.width, left = detail ? 6 * s : 0;
  const listWidth = width - (detail ? 19 : 7) * s;
  const top = header + (detail ? 28 : 4) * s;
  const listKey = key + ':list:' + (panel.moduleId || (searching ? 'search' : panel.filter) || 'all');
  const parts = [];
  if (detail) {
    const back = 'workspace:back:' + panel.id;
    parts.push(button(key + ':back', back, c, [
      ui.shape({ key: key + ':back:surface', shape: 'rounded', radius: 5 * s, ...passive,
        fill: c.hover, stateSource: 'parent', opacityReactive: { base: 0, terms: { hover: 1 } },
        style: ui.absolute(3 * s, s, width - 6 * s, 18 * s) }),
      text(key + ':module', panel.title, { color: c.text, size: 8 * s, stateSource: 'parent',
        runtimeMarquee: true, style: ui.absolute(10 * s, s, width - 18 * s, 20 * s) }),
    ], ui.absolute(0, 28 * s, width, 20 * s, { paddingLeft: 0, paddingRight: 0 }), { onSecondaryClick: back }));
  } else if (!searching && panel.groups.length) parts.push(tabs(panel, c, width));

  const tune = preview => {
    const action = preview.action;
    return button(action, action, c,
      [haloGlow(action + ':glow', c, {
          radius: 6 * s, variant: 'card', style: fill,
          terms: { hover: 1 }, opacity: { hover: 0.85 },
        }),
        ui.shape({ key: action + ':card', ...passive, shape: 'rounded', radius: 6 * s,
          fill: c.card, stroke: c.edge, strokeWidth: 0.45 * s, style: fill }),
        row({ key: action + ':content', gap: 4 * s,
          style: { width: 'fill', height: 20 * s, paddingLeft: 8 * s, paddingRight: 9 * s } }, [
          glyph(action + ':icon', 'eye', c.text, 7 * s),
          caption(action + ':name', preview.label, c.text, 7.2 * s, 500),
        ])],
      { height: 20 * s, width: listWidth, gap: 0, paddingLeft: 0, paddingRight: 0,
        marginBottom: 5 * s, borderRadius: 6 * s });
  };

  const items = detail ? [
    ...panel.previews.map(tune),
    ...panel.settings.map(setting => settingRow(setting, c, listWidth)),
  ] : panel.modules.map((m, i) => moduleRow(m, c, panel.id, listWidth, i));

  parts.push(ui.scroll({
    key: listKey, interactive: true, wheelStep: 20 * s, smoothScroll: true, smoothScrollRate: 0.015,
    scrollbar: true, scrollbarWidth: 2.5 * s, scrollbarOffset: -5 * s, scrollbarMinThumb: 18 * s,
    scrollbarLeadingInset: 5 * s, scrollbarTrailingInset: 5 * s, scrollbarRadius: 1.25 * s,
    scrollbarPersistent: true, ...c.scroll,
    style: ui.absolute(0, top, width, layout.height - top - (detail ? 5.5 : 0.5) * s,
      { overflow: 'scroll-y', clip: true, display: 'flex', flexDirection: 'column', alignItems: 'start',
        paddingLeft: left }),
    children: [column({ key: listKey + ':rows', align: 'stretch',
      style: { width: listWidth, translateY: detail ? 0 : -s },
      props: !detail && !searching ? { animation: animate.plan({ mount: [
        animate.tween('runtimeOpacity', 0, 1, { durationMs: 150, easing: 'OUT_CUBIC' }),
        animate.tween('paintTranslateX', (panel.direction ?? 1) * 4 * s, 0,
          { durationMs: 150, easing: 'OUT_QUART' }),
      ] }) } : {} }, items)],
  }));
  return parts;
}

function page(panel, c, layout, searching, outgoing) {
  const { width } = layout;
  const detail = !!panel.moduleId;
  const key = 'category:' + panel.id + (detail ? ':detail' : ':catalog') + (outgoing ? ':outgoing' : '');
  const direction = detail ? 1 : -1;
  const timing = { durationMs: 260, easing: 'OUT_CUBIC' };
  const slide = outgoing || panel.outgoing;
  return ui.stack({ key, ...passive, disabled: outgoing,
    props: slide ? { animation: animate.plan({ id: outgoing ? 'leave' : 'enter', mount: [
      animate.tween('paintTranslateX', outgoing ? 0 : direction * width, outgoing ? direction * width : 0, timing),
      animate.tween('runtimeOpacity', outgoing ? 1 : 0, outgoing ? 0 : 1, timing),
    ] }) } : {},
    style: { ...fill }, children: content(panel, c, layout, searching) });
}

export function category(panel, index, c, layout, optics, searching, closing) {
  const key = 'category:' + panel.id, s = c.scale;
  const { width, height } = layout;
  const dividerY = (panel.moduleId || searching ? 24 : 39) * s;
  const timing = { durationMs: closing ? 165 : 320, delayMs: closing ? 0 : index * 22,
    easing: closing ? 'IN_CUBIC' : 'OUT_CUBIC', fill: 'both' };
  const track = (property, start, end) => animate.tween(property, closing ? end : start, closing ? start : end, timing);
  return ui.stack({ key, ...passive, style: { position: 'relative', width, height, flexShrink: 0 },
    animation: animate.plan({ id: closing ? 'close' : 'open', mount: [
      track('paintTranslateY', -(38 + 3.5 * index) * s, 0), track('runtimeOpacity', 0, 1),
      track('paintScale', 0.94, 1),
    ] }),
    children: [
      ...glass(key, optics, c, 10 * s),
      text(key + ':title', panel.label, { size: 9 * s, weight: 700, color: c.text,
        style: ui.absolute(10 * s, 0.5 * s, width - 30 * s, 24 * s) }),
      glyph(key + ':icon', panel.icon, c.muted, 8 * s, ui.absolute(width - 18 * s, 8.5 * s, 8 * s, 8 * s)),
      ui.stack({ key: key + ':pages', ...passive,
        style: { ...fill, layer: true, layerClip: 'rounded', borderRadius: 10 * s, overflow: 'hidden', clip: true },
        children: [...(panel.outgoing ? [page(panel.outgoing, c, layout, searching, true)] : []),
          page(panel, c, layout, searching, false)] }),
      ui.shape({ key: key + ':divider', shape: 'rect', ...passive, fill: c.split,
        style: ui.absolute(8 * s, dividerY, width - 16 * s, 0.5 * s) }),
    ] });
}
