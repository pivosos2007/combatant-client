/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

/* Shared native field presentation helpers for editable kit inputs and searches. */
import { ui } from '../../ui.js';

/** Normalizes controlled field props shared by all editable kit fields. */
export function fieldTextModel(props = {}) {
  const raw = props.value;
  const value = typeof raw === 'string' ? raw : raw === undefined || raw === null ? '' : String(raw);
  const disabled = props.disabled === true;
  const readOnly = props.readOnly === true;
  const blocked = disabled || readOnly;
  const focused = props.focused === true && !blocked;
  const scrollOffset = Math.max(0, ui.num(props.scrollOffset, 0));
  const caretOffset = Math.max(0, ui.num(props.caretOffset, 0));
  const first = Math.max(0, ui.num(props.selectionStart, caretOffset));
  const second = Math.max(0, ui.num(props.selectionEnd, caretOffset));
  const selectionStart = Math.min(first, second);
  const selectionEnd = Math.max(first, second);
  const hasSelection = focused && selectionEnd > selectionStart;
  const compositionStart = Math.max(0, ui.num(props.compositionStart, 0));
  const compositionWidth = Math.max(0, ui.num(props.compositionWidth, 0));
  const compositionText = typeof props.compositionText === 'string' ? props.compositionText : '';
  return Object.freeze({ value, disabled, readOnly, blocked, focused, scrollOffset, caretOffset,
    selectionStart, selectionEnd, hasSelection, compositionStart, compositionWidth, compositionText });
}

/** Accepts either the unified onFocus or the legacy onClick action reference. */
export function fieldFocusAction(props = {}) {
  for (const name of ['onFocus', 'onClick']) {
    const value = props[name];
    if (typeof value === 'string' && value.trim().length > 0) return value;
  }
  return undefined;
}

export function fieldClearAction(props = {}) {
  const value = props.onClear;
  return typeof value === 'string' && value.trim().length > 0 ? value : undefined;
}

/** Clipped selection/caret decorations shared by kit fields; coordinates are field-local. */
export function fieldDecoration(key, field, options = {}) {
  if (!field.focused) return [];
  const textX = ui.num(options.x, 0);
  const textY = ui.num(options.y, 0);
  const lineHeight = ui.num(options.lineHeight, 24);
  const limit = options.maxWidth === undefined ? null : Math.max(0, ui.num(options.maxWidth, 0));
  const nodes = [];
  if (field.hasSelection) {
    const start = field.selectionStart - field.scrollOffset;
    const end = field.selectionEnd - field.scrollOffset;
    const left = Math.max(0, limit === null ? start : Math.min(limit, start));
    const right = Math.max(0, limit === null ? end : Math.min(limit, end));
    if (right > left) {
      nodes.push(ui.shape({
        key: `${key}:selection`, shape: 'rounded', radius: ui.num(options.selectionRadius, 2),
        fill: options.selectionColor ?? '#4D8A8A8A', interactive: false, pointerEvents: 'none',
        style: ui.absolute(textX + left, textY, right - left, lineHeight),
      }));
    }
    nodes.push(ui.shape({
      key: `${key}:caret`, shape: 'rect', fill: options.caretColor ?? '#FFEDEDED',
      interactive: false, pointerEvents: 'none',
      style: ui.absolute(textX + Math.max(0, (limit === null ? end : Math.min(limit, end)) - 1.5),
        textY, 1.5, lineHeight),
    }));
    return nodes;
  }
  const maxCaret = limit === null ? Number.POSITIVE_INFINITY : Math.max(0, limit - 1.5);
  const caret = Math.min(maxCaret, Math.max(0, field.caretOffset - field.scrollOffset));
  nodes.push(ui.shape({
    key: `${key}:caret`, shape: 'rect', fill: options.caretColor ?? '#FFEDEDED',
    interactive: false, pointerEvents: 'none',
    style: ui.absolute(textX + caret, textY, 1.5, lineHeight),
  }));
  return nodes;
}
