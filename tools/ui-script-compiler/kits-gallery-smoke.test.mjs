/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import { stageUiOverlay } from './stage-ui-overlay.mjs';

const stage = stageUiOverlay('combatant-gallery-');
globalThis.__combatant_ui_contract = stage.contract;
globalThis.__combatant_ui_validation = process.argv.includes('--strict');
let checks = 0;
const ok = (condition, message) => { assert.ok(condition, message); checks++; };
const eq = (actual, expected, message) => { assert.equal(actual, expected, message); checks++; };

try {
  const { ui } = await import(new URL('ui.js', stage.api));
  globalThis.ui = ui;
  const { buildTemplate } = await import(new URL('../modules/dev/component_gallery.js', stage.api));
  const { renderGoogleMaterial3Overlay } = await import(new URL('kits/google/material3/overlays.js', stage.api));
  const { renderAdobeSpectrum2Overlay } = await import(new URL('kits/adobe/spectrum2/overlays.js', stage.api));

  const pages = {
    google: ['buttons', 'selection', 'inputs', 'navigation', 'surfaces', 'overlays', 'states'],
    adobe: ['buttons', 'action-bar', 'button-group', 'action-buttons', 'action-group', 'toggle-button',
      'toggle-button-group', 'links', 'link-button', 'checkbox', 'checkbox-group', 'select-box-group',
      'segmented-control', 'switch', 'radio', 'radio-group', 'text-field', 'search-field', 'picker',
      'combo-box', 'number-field', 'date-picker', 'calendar', 'slider', 'range-slider', 'color-area',
      'color-slider', 'color-wheel', 'color-field', 'color-swatch-picker', 'tabs', 'side-navigation',
      'breadcrumbs', 'tree-view', 'accordion', 'disclosure', 'inline-alert', 'contextual-help',
      'skeleton', 'table', 'list-view', 'card-view', 'labeled-value', 'color-swatch',
      'illustrated-message', 'badges', 'avatars', 'avatar-group', 'tags', 'tag-group', 'cards',
      'status-light', 'progress-bar', 'progress-circle', 'meter', 'dividers', 'menu', 'popover',
      'standard-dialog', 'alert-dialog', 'toast', 'tooltip', 'states'],
    cult: ['actions', 'controls', 'effects', 'forms', 'color-picker', 'search', 'dropzone', 'selection', 'display', 'overlays', 'navigation'],
  };
  const baseData = {
    width: 1440, height: 900, enabled: true, checked: true, radio: 1, chip: 'all', segment: 'week',
    value: 'Ada', slider: 40, tab: 'overview', rail: 'home', list: 'profile', selectValue: 'system',
    overlay: '', search: '', snackbar: false, tooltip: false, focused: false, fieldEditing: false,
    local: true, rows: [], columns: [], items: [], actions: [], selectedIds: [],
    adobeActionBarSelected: 3, adobeColorPreset: '0', adobeSwatchSelected: '0',
    calendarYear: 2026, calendarMonth: 11, dateMode: 'single', state: 'default',
  };
  function fieldEnd(key, start, type) {
    let cursor = start, length = 0;
    while (cursor < key.length) {
      const digit = key.charCodeAt(cursor) - 48;
      if (digit < 0 || digit > 9) break;
      length = length * 10 + digit;
      cursor++;
    }
    if (cursor === start || cursor >= key.length || key[cursor] !== ':'
        || (cursor - start > 1 && key[start] === '0')
        || (type && length === 0) || length >= key.length - cursor - 1) return -1;
    const delimiter = cursor + 1 + length;
    if (key[delimiter] !== ':') return -1;
    if (type) {
      let i = cursor + 1;
      while (i < delimiter && /\s/.test(key[i])) i++;
      if (i === delimiter) return -1;
    }
    return delimiter + 1;
  }
  function validSemanticKey(key) {
    let offset = 0;
    while (offset < key.length) {
      if (!key.startsWith('@component:', offset)) return false;
      const typeEnd = fieldEnd(key, offset + 11, true);
      if (typeEnd < 0) return false;
      const end = fieldEnd(key, typeEnd, false);
      if (end < 0) return false;
      offset = end;
    }
    return true;
  }
  function validateTree(root, label) {
    const walk = node => {
      ok(node && typeof node === 'object', `${label}: node`);
      ok(typeof node.key === 'string' && node.key.length > 0, `${label}: key`);
      ok(!node.key.startsWith('@') || validSemanticKey(node.key) || node.key.startsWith('@collection:'),
        `${label}: semantic key grammar ${node.key}`);
      eq(String(node.class ?? ''), '', `${label}: no legacy class ${node.key}`);
      const siblings = new Set();
      for (const child of node.children) {
        ok(typeof child.key === 'string' && child.key.length > 0, `${label}: child key`);
        ok(!siblings.has(child.key), `${label}: sibling key ${child.key}`);
        siblings.add(child.key);
        walk(child);
      }
    };
    walk(root);
  }
  let pageCount = 0;
  for (const kit of ['google', 'adobe', 'cult']) {
    for (const page of pages[kit]) {
      const root = buildTemplate({ props: { ...baseData, kit, page } });
      validateTree(root, `${kit}:${page}`);
      pageCount++;
    }
  }
  eq(pageCount, 81, 'all catalog pages rendered');

  // Field/open overlays and inline feedback states are covered by both kits.
  const viewport = { vw: 1280, vh: 720, px: 100, py: 50, pw: 1000, ph: 700, cw: 700, rightX: 280 };
  const adobeModes = [
    ['adobe-popover', { adobePopoverPlacement: 'bottom', anchorX: 100, anchorY: 100, anchorWidth: 120, anchorHeight: 40 }],
    ['adobe-standard-dialog', { adobeStandardDialogSize: 'M' }],
    ['adobe-context-help-help', { anchorX: 100, anchorY: 100, anchorHeight: 26 }],
    ['adobe-context-help-info', { anchorX: 100, anchorY: 100, anchorHeight: 26 }],
    ['adobe-combo', { anchorX: 100, anchorY: 100, anchorWidth: 340, anchorHeight: 75,
      adobeComboMatches: ['photoshop', 'illustrator'] }],
    ['adobe-date-single', { anchorX: 100, anchorY: 100, anchorHeight: 75 }],
    ['adobe-date-range', { anchorX: 100, anchorY: 100, anchorHeight: 75 }],
    ['adobe-menu', { anchorX: 100, anchorY: 100, anchorWidth: 135, anchorHeight: 36, overlayIndex: 1 }],
    ['adobe-breadcrumbs', { anchorX: 100, anchorY: 100, anchorHeight: 36, overlayIndex: 0 }],
    ['adobe-dialog', { variant: 'destructive', progress: 1, overlayIndex: 1 }],
    ['adobe-picker', { anchorX: 100, anchorY: 100, anchorHeight: 80, overlayIndex: 1 }],
  ];
  let overlayCount = 0;
  for (const [overlay, extra] of adobeModes) {
    const node = renderAdobeSpectrum2Overlay({ overlay, ...extra, adobeDialogOpen: true }, viewport);
    validateTree(node, `adobe-overlay:${overlay}`);
    overlayCount++;
  }
  const toastOverlay = renderAdobeSpectrum2Overlay({ adobeToasts: [{ id: 1, progress: 1, variant: 'positive' }] },
    viewport);
  validateTree(toastOverlay, 'adobe-overlay:toast');
  overlayCount++;
  const tooltipOverlay = renderAdobeSpectrum2Overlay({ adobeTooltipProgress: 1,
    adobeTooltipVariant: 'neutral', adobeTooltipX: 120, adobeTooltipY: 120 }, viewport);
  validateTree(tooltipOverlay, 'adobe-overlay:tooltip');
  overlayCount++;
  for (const overlay of ['dialog', 'select', 'menu']) {
    const node = renderGoogleMaterial3Overlay({ overlay, overlayIndex: 0, anchorX: 100, anchorY: 100,
      anchorWidth: 140, anchorHeight: 40, selectValue: 'dark',
      menuItems: [{ id: 'a', label: 'A', onClick: 'lab:a' }, { kind: 'divider' },
        { id: 'b', label: 'B', submenu: true }],
      menuSubItems: [{ id: 'c', label: 'C' }], submenu: 'b' }, viewport);
    validateTree(node, `m3-overlay:${overlay}`);
    overlayCount++;
  }
  for (const [name, extra] of [['tooltip', { tooltip: 'Tip', tooltipX: 50, tooltipY: 50 }],
    ['snackbar', { snackbar: true, snackMessage: 'Saved' }]]) {
    validateTree(renderGoogleMaterial3Overlay(extra, viewport), `m3-overlay:${name}`);
    overlayCount++;
  }
  eq(overlayCount, 18, 'all overlay modes rendered');

  // Null overlay is an explicit absent overlay, not an empty root.
  eq(renderGoogleMaterial3Overlay({}, viewport), null);
  eq(renderAdobeSpectrum2Overlay({}, viewport), null);

  console.log(`Kit gallery smoke: ${checks} checks (${globalThis.__combatant_ui_validation ? 'strict' : 'release'})`);
} finally {
  stage.dispose();
}
