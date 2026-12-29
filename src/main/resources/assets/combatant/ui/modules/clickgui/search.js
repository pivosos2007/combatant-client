/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui } from '../../api/ui.js';
import { animate } from '../../api/animate.js';
import { mixColor, withOpacity } from '../../api/theme-effects.js';
import { button, cycle, fill, glass, glyph, haloGlow, motion, passive, text, typingPulse } from "./controls.js";

export function searchField(props, c, placeholder, viewportWidth, top) {
  const key = 'workspace:search';
  const focused = !!props.searchFocused, value = props.search ?? '';
  const width = props.searchWidth ?? 336, height = 58, radius = height / 2;
  const activityId = props.searchActivity ?? 0;
  const offset = props.scrollOffset ?? 0;
  const left = props.searchInset ?? 54;
  const contentWidth = props.searchContentWidth ?? width - left - (value ? 50 : 16);
  const x = position => Math.max(0, Math.min(contentWidth - 2, (position ?? 0) - offset));
  const start = x(props.selectionStart), end = x(props.selectionEnd);
  const layers = [];
  if (focused && end > start) {
    layers.push(ui.shape({ key: key + ':selection', shape: 'rect', ...passive,
      fill: withOpacity(c.accent, 0.55), style: ui.absolute(start, 2, end - start, 28) }));
  }
  layers.push(text(key + ':value', value || placeholder, { textOffsetX: -offset, size: 22,
    color: value ? c.text : c.faint, style: ui.absolute(0, 0, contentWidth, 32) }));
  if (focused) {
    layers.push(ui.shape({ key: key + ':caret', shape: 'rect', fill: '#FFFFFFFF', ...passive,
      style: ui.absolute(x(props.caretOffset), 3, 2, 26) }));
  }
  const typeGlow = { ...passive, shape: 'halo-glow', radius, variant: 'button', phase: 0.32,
    translucent: true, effectPalette: c.effects.halo, effectParams: [4, 3, 3, 0], style: fill };
  const glow = [
    haloGlow(key + ':glow', c, {
      radius, variant: 'button', style: fill,
      terms: { hover: 1, editing: 1 },
      opacity: { hover: 0.9, editing: 1 },
    }),
    activityId > 0
      ? ui.shape({ ...typeGlow, key: key + ':typeGlow',
        animation: typingPulse('search-type:' + activityId, 620, 0.85, 0) })
      : ui.shape({ ...typeGlow, key: key + ':typeGlow', runtimeOpacity: 0 }),
  ];
  return ui.stack({ key, ...passive, stateValues: { editing: focused }, stateMotions: motion,
    style: ui.absolute((viewportWidth - width) / 2, top, width, height),
    animation: animate.plan({ mount: [
      animate.tween('runtimeOpacity', 0, 1, { durationMs: 145 }),
      animate.tween('paintTranslateY', 12, 0, { durationMs: 180, easing: 'OUT_CUBIC' }),
    ] }),
    children: [
      ...glass(key, props.glass, c, radius, true),
      ui.button({ key: key + ':hit', interactive: true, onClick: 'workspace:search:focus',
        ariaLabel: placeholder, stateValues: { editing: focused }, stateMotions: motion,
        style: { ...fill, cursor: 'text', borderRadius: radius }, children: glow }),
      ui.shape({ key: key + ':avatar:blob', ...passive, shape: 'halo-glow', radius: 15, variant: 'blob',
        fill: '#FFFFFFFF', effectPalette: c.effects.halo, effectParams: [4, 4, 0, 0], translucent: true,
        phase: 0, animation: cycle, style: ui.absolute(13, 14, 30, 30) }),
      ui.stack({ key: key + ':input', ...passive,
        style: ui.absolute(left, 13, contentWidth, 32, { overflow: 'hidden', clip: true }), children: layers }),
      ...(value ? [button(key + ':clear', 'workspace:search:clear', c, [
        ui.shape({ key: key + ':clear:bg', ...passive, shape: 'rounded', radius: 16,
          fill: withOpacity(c.raised, 0.7), stroke: withOpacity(c.edge, 0.5), strokeWidth: 0.45,
          stateSource: 'parent',
          fillReactive: { base: withOpacity(c.raised, 0.7), mix: c.accent, mixBase: 0, mixTerms: { hover: 0.32 },
            alphaBase: 0.7, alphaTerms: { hover: 0.14 } },
          strokeReactive: { base: withOpacity(c.edge, 0.5), mix: c.accent, mixBase: 0,
            mixTerms: { hover: 0.75 }, alphaBase: 0.5, alphaTerms: { hover: 0.3 } },
          style: fill }),
        ui.shape({ key: key + ':clear:glow', ...passive, shape: 'halo-glow', radius: 16,
          variant: 'blob', phase: 0, translucent: true, effectPalette: c.effects.halo,
          effectParams: [4, 4, 0, 0], stateSource: 'parent',
          opacityReactive: { base: 0, terms: { hover: 0.75 } },
          emphasizedReactive: { base: 0, terms: { hover: 1, editing: 0, focusVisible: 0 } },
          animation: cycle, style: fill }),
        ui.svg({ key: key + ':clear:icon', asset: 'x', tint: c.text, ...passive,
          stateSource: 'parent', scaleTo: 1.14, scaleSignal: 'hover',
          tintReactive: { base: c.text, mix: c.text, mixBase: 0, alphaBase: 0.84, alphaTerms: { hover: 0.16 } },
          style: { width: 17, height: 17, flexShrink: 0 } }),
      ], ui.absolute(width - 44, 13, 32, 32, {
        borderRadius: 16, paddingLeft: 0, paddingRight: 0, justifyContent: 'center' }),
      { scaleTo: 1.08, scaleSignal: 'hover' })] : []),
    ] });
}
