/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

/* Shared binding for every editable gallery input and search field. The host supplies
 * one fields map and handles the common lab:input:focus/clear action contract. */
function numberOr(value, fallback) {
  return typeof value === 'number' && Number.isFinite(value) ? value : fallback;
}

export function galleryFieldState(data, id) {
  const fields = data && typeof data === 'object' ? data.fields : null;
  const state = fields && typeof fields === 'object' ? fields[id] : null;
  return state && typeof state === 'object' ? state : {};
}

export function galleryField(data, id, extra = {}) {
  const state = galleryFieldState(data, id);
  const focus = `lab:input:focus:${id}`;
  return {
    value: typeof state.display === 'string' ? state.display
      : typeof state.value === 'string' ? state.value : '',
    focused: state.focused === true,
    caretOffset: numberOr(state.caretOffset, 0),
    selectionStart: numberOr(state.selectionStart, 0),
    selectionEnd: numberOr(state.selectionEnd, 0),
    scrollOffset: numberOr(state.scrollOffset, 0),
    compositionStart: numberOr(state.compositionStart, 0),
    compositionWidth: numberOr(state.compositionWidth, 0),
    onClick: focus,
    onFocus: focus,
    onClear: `lab:input:clear:${id}`,
    ...extra,
  };
}
