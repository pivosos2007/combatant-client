/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import path from 'node:path';
import fs from 'node:fs';
import { fileURLToPath } from 'node:url';
import { stageUiOverlay } from './stage-ui-overlay.mjs';

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../..');
const stage = stageUiOverlay('combatant-m3-');
globalThis.__combatant_ui_contract = stage.contract;
globalThis.__combatant_ui_validation = process.argv.includes('--strict');
let checks = 0;
const ok = (condition, message) => { assert.ok(condition, message); checks++; };
const eq = (actual, expected, message) => { assert.equal(actual, expected, message); checks++; };
const bad = (fn, message) => { assert.throws(fn, TypeError, message); checks++; };

const all = node => [node, ...node.children.flatMap(all)];
function uniqueKeys(root, label) {
  const seen = new Set();
  for (const node of all(root)) {
    ok(typeof node.key === 'string' && node.key.length > 0, `${label}: normalized key`);
    ok(!seen.has(node.key), `${label}: duplicate key ${node.key}`);
    seen.add(node.key);
    ok(!/\b(?:font|text-align|line-height|cursor-pointer|absolute)\b/.test(String(node.class ?? '')),
      `${label}: legacy utility class on ${node.key}: ${node.class}`);
  }
}
function passive(root, label) {
  for (const node of all(root)) {
    if (node === root) continue;
    eq(node.props.interactive, false, `${label}: passive interactive ${node.key}`);
    eq(node.props.pointerEvents, 'none', `${label}: passive pointerEvents ${node.key}`);
    eq(Object.keys(node.events).length, 0, `${label}: passive events ${node.key}`);
  }
}
const find = (root, key) => all(root).find(node => node.key === key);

try {
  const { ui } = await import(new URL('ui.js', stage.api));
  globalThis.ui = ui;
  const base = await import(new URL('kits/common/base.js', stage.api));
  const { GoogleMaterial3: M } = await import(new URL('kits/google/material3/components.js', stage.api));
  const { renderGoogleMaterial3Gallery } = await import(new URL('kits/google/material3/gallery.js', stage.api));
  const { renderGoogleMaterial3Overlay } = await import(new URL('kits/google/material3/overlays.js', stage.api));

  // Dev-only placement and shared base reuse.
  ok(!fs.existsSync(path.join(ROOT, 'src/main/resources/assets/combatant/ui/api/kits/google/material3')),
    'Material 3 remains dev-only');
  eq(M.theme, base.kitTheme, 'Material 3 uses the shared theme contract');
  eq(M.dark.surface, '#FF141218', 'M3 dark surface token');
  eq(M.dark.primary, '#FFD0BCFF', 'M3 dark primary token');
  eq(M.dark.onPrimary, '#FF381E72', 'M3 dark onPrimary token');
  eq(M.dark.error, '#FFF2B8B5', 'M3 dark error token');
  eq(M.colors({}).primary, '#FFD0BCFF', 'default palette');
  eq(M.colors({ primary: '#FF112233' }).primary, '#FF112233', 'palette override');
  bad(() => M.colors({ primary: 'purple' }), 'invalid palette color rejected');
  ok(Object.isFrozen(M.colors({})), 'palette frozen');

  // Buttons and state layering.
  for (const variant of ['filled', 'tonal', 'elevated', 'outlined', 'text']) {
    for (const disabled of [false, true]) {
      const b = M.button({ key: 'b', variant, label: 'Save', width: 120, disabled, onClick: 'lab:save' });
      uniqueKeys(b, `button:${variant}:${disabled}`);
      eq(b.type, 'button'); eq(b.style.display, 'flex'); eq(b.style.height, 40);
      eq(b.props.stateValues.disabled, disabled);
      eq(b.events.click, disabled ? undefined : 'lab:save');
      eq(b.props.materialRipple, !disabled);
      ok(!!find(b, 'b:container') && !!find(b, 'b:state') && !!find(b, 'b:ripple'));
      eq(find(b, 'b:text').props.text, 'Save');
      eq(find(b, 'b:text').style.fontFamily, 'Montserrat');
      passive(b, `button:${variant}:${disabled}`);
    }
  }
  const reduced = M.button({ key: 'r', label: 'Reduced', reducedMotion: true, onClick: 'lab:r' });
  ok(Object.values(reduced.props.stateMotions).every(motion => motion.durationMs === 0), 'reduced motion zeroed');
  const focused = M.iconButton({ key: 'f', icon: 'check', focusVisible: true, onClick: 'lab:f' });
  ok(!!find(focused, 'f:focus-ring'), 'focus ring retained');
  uniqueKeys(focused, 'icon-button');
  bad(() => M.button({ key: 'x', reducedMotion: 'yes' }), 'invalid reducedMotion rejected');

  // Selection controls preserve state values and reactive geometry keys.
  const sw = M.switch({ key: 's', selected: true, icons: true, onClick: 'lab:s' });
  uniqueKeys(sw, 'switch');
  eq(sw.props.stateValues.selected, true);
  eq(find(sw, 's:handle').props.fillReactive.mixTerms.selected, 1);
  ok(!!find(sw, 's:check'));
  const cb = M.checkbox({ key: 'c', indeterminate: true, onClick: 'lab:c' });
  uniqueKeys(cb, 'checkbox'); eq(cb.props.stateValues.selected, false);
  eq(cb.props.stateValues.indeterminate, true); ok(!!find(cb, 'c:mark'));
  eq(find(cb, 'c:mark').props.asset, 'minus');
  const rd = M.radio({ key: 'r', selected: true, onClick: 'lab:r' });
  uniqueKeys(rd, 'radio'); eq(rd.props.stateValues.selected, true);
  const chip = M.chip({ key: 'chip', label: 'Design', selected: true, onClick: 'lab:chip' });
  uniqueKeys(chip, 'chip'); eq(chip.props.stateValues.selected, true); ok(!!find(chip, 'chip:icon'));
  eq(find(chip, 'chip:label').props.text, 'Design');
  const fab = M.fab({ key: 'fab', label: 'Create', icon: 'user-plus', width: 150, onClick: 'lab:fab' });
  uniqueKeys(fab, 'fab'); eq(fab.style.width, 150); ok(!!find(fab, 'fab:label'));

  // Tabs and segmented geometry keys used by the dev host animation.
  const tabs = M.tabs({ key: 'lab:tabs', width: 570, selected: 'activity',
    items: [{ id: 'overview', label: 'Overview', onClick: 'lab:tab:overview' },
      { id: 'activity', label: 'Activity', onClick: 'lab:tab:activity' },
      { id: 'settings', label: 'Settings', onClick: 'lab:tab:settings' }] });
  uniqueKeys(tabs, 'tabs'); eq(tabs.key, 'lab:tabs'); eq(tabs.style.width, 570); eq(tabs.style.height, 48);
  const indicator = find(tabs, 'lab:tabs:indicator');
  ok(!!indicator); eq(indicator.style.left, 570 / 3 + 12); eq(indicator.style.top, 45);
  eq(find(tabs, 'lab:tabs:tab:activity').props.stateValues.selected, true);
  eq(find(tabs, 'lab:tabs:tab:overview').events.click, 'lab:tab:overview');
  const segmented = M.segmented({ key: 'seg', width: 420, selected: 'b',
    items: [{ id: 'a', label: 'A', onClick: 'lab:a' }, { id: 'b', label: 'B', onClick: 'lab:b' }, { id: 'c', label: 'C' }] });
  uniqueKeys(segmented, 'segmented'); eq(find(segmented, 'seg:b').props.stateValues.selected, true);
  ok(!!find(segmented, 'seg:outline') && !!find(segmented, 'seg:divider:1') && !!find(segmented, 'seg:divider:2'));
  const connected = M.connectedButtonGroup({ key: 'cg', width: 302, selected: 'b',
    items: [{ id: 'a', label: 'A', onClick: 'lab:a' }, { id: 'b', label: 'B', onClick: 'lab:b' },
      { id: 'c', label: 'C', onClick: 'lab:c', disabled: true }] });
  uniqueKeys(connected, 'connected');
  eq(find(connected, 'cg:b').props.stateValues.selected, true);
  eq(find(connected, 'cg:c').props.disabled, true);
  eq(find(connected, 'cg:b:container').props.cornerMorphTo, 20);
  eq(find(connected, 'cg:a').style.marginLeft, 0);
  eq(find(connected, 'cg:b').style.marginLeft, 2);

  // Inputs and other surfaces.
  const filled = M.textField({ key: 'tf', variant: 'filled', label: 'Nickname', value: 'Ada', focused: true, width: 380 });
  uniqueKeys(filled, 'textfield-filled'); eq(filled.style.height, 56);
  eq(filled.props.stateValues.floatingLabel, true); eq(filled.props.stateValues.focusVisual, true);
  ok(!!find(filled, 'tf:line') && !!find(filled, 'tf:active-line') && !!find(filled, 'tf:value'));
  eq(find(filled, 'tf:label').props.textMorphSignal, 'floatingLabel');
  const outlined = M.textField({ key: 'to', variant: 'outlined', label: 'Name' });
  uniqueKeys(outlined, 'textfield-outlined');
  eq(outlined.props.stateValues.floatingLabel, false); ok(!!find(outlined, 'to:notch'));
  eq(M.slider({ key: 'sl', width: 280, value: 50 }).style.width, 280);
  const card = M.card({ key: 'ca', title: 'Title', body: 'Body', variant: 'elevated', width: 280, height: 150 });
  uniqueKeys(card, 'card'); ok(!!find(card, 'ca:elevation') && !!find(card, 'ca:title') && !!find(card, 'ca:body'));
  const clickableCard = M.card({ key: 'cc', title: 'T', body: 'B', onClick: 'lab:card' });
  uniqueKeys(clickableCard, 'card-clickable'); eq(clickableCard.type, 'button');
  const item = M.listItem({ key: 'li', title: 'Profile', supporting: 'Account', icon: 'user', selected: true });
  uniqueKeys(item, 'list-item'); eq(item.style.height, 72); eq(item.props.stateValues.selected, true);
  eq(find(item, 'li:title').props.text, 'Profile'); eq(find(item, 'li:support').props.text, 'Account');
  const progress = M.progress({ key: 'pr', width: 300, value: .25 });
  uniqueKeys(progress, 'progress'); eq(find(progress, 'pr:active').style.width, 75);
  const select = M.select({ key: 'se', label: 'Appearance', value: 'Dark', variant: 'outlined', onClick: 'lab:o' });
  uniqueKeys(select, 'select'); ok(!!find(select, 'se:arrow') && !!find(select, 'se:label'));
  const search = M.searchBar({ key: 'sb', value: 'query', focused: true, onClick: 'lab:search' });
  uniqueKeys(search, 'search'); ok(!!find(search, 'sb:leading') && !!find(search, 'sb:cursor'));
  const rail = M.navigationRail({ key: 'nr', selected: 'home', items: [
    { id: 'home', label: 'Home', icon: 'material3/home', onClick: 'lab:home' },
    { id: 'settings', label: 'Settings', icon: 'material3/settings', onClick: 'lab:settings' }] });
  uniqueKeys(rail, 'rail'); eq(rail.style.width, 96);
  eq(find(rail, 'nr:home').props.stateValues.selected, true);
  const badge = M.badge({ key: 'ba', label: '3' });
  uniqueKeys(badge, 'badge'); eq(badge.style.width, 22);

  // Menus, dialogs, snackbar, tooltip and runtime overlay placement.
  const menuItems = [
    { id: 'profile', label: 'Profile', icon: 'user', onClick: 'lab:profile' },
    { kind: 'divider' }, { kind: 'header', label: 'Actions' },
    { id: 'rename', label: 'Rename', shortcut: 'F2', onClick: 'lab:rename' },
    { id: 'share', label: 'Share', submenu: true, selection: 'radio', checked: true },
    { id: 'delete', label: 'Delete', disabled: true },
  ];
  const metrics = M.menuMetrics(menuItems);
  eq(metrics.height, 8 + 48 + 16 + 36 + 48 + 48 + 48 + 8);
  eq(metrics.rows[0].y, 8); eq(metrics.rows[1].height, 16);
  const menu = M.menu({ key: 'm3:popup', width: 304, items: menuItems, keyboardIndex: 2, onBackgroundClick: 'lab:bg' });
  uniqueKeys(menu, 'menu'); eq(menu.style.height, metrics.height);
  eq(find(menu, 'm3:popup:profile').events.click, 'lab:profile');
  eq(find(menu, 'm3:popup:delete').props.disabled, true);
  eq(find(menu, 'm3:popup:share').props.stateValues.selected, true);
  eq(find(menu, 'm3:popup:profile').style.width, 296);
  const tooltip = M.tooltip({ key: 'tt', label: 'Tooltip text' });
  uniqueKeys(tooltip, 'tooltip'); eq(tooltip.style.height, 28);
  const snackbar = M.snackbar({ key: 'sn', message: 'Saved', actionLabel: 'Undo', onAction: 'lab:undo', onDismiss: 'lab:close' });
  uniqueKeys(snackbar, 'snackbar'); ok(!!find(snackbar, 'sn:action') && !!find(snackbar, 'sn:close'));
  eq(find(snackbar, 'sn:action').events.click, 'lab:undo');
  const dialog = M.dialog({ key: 'm3:dialog', width: 440, height: 238, title: 'Delete?', body: 'Body',
    onBackgroundClick: 'lab:consume', actions: [
      { label: 'Cancel', variant: 'text', width: 96, onClick: 'lab:cancel', focusVisible: true },
      { label: 'Delete', variant: 'filled', width: 102, onClick: 'lab:delete' }] });
  uniqueKeys(dialog, 'dialog');
  eq(find(dialog, 'm3:dialog:action:0').events.click, 'lab:cancel');
  eq(find(dialog, 'm3:dialog:action:0').style.width, 96);
  ok(!!find(dialog, 'm3:dialog:action:0:focus-ring'));
  eq(find(dialog, 'm3:dialog:hit').events.click, 'lab:consume');

  // Overlay layout flips/clamps inside the viewport and keeps host-owned keys.
  const viewport = { vw: 640, vh: 420 };
  const dialogOverlay = renderGoogleMaterial3Overlay({ overlay: 'dialog', overlayIndex: 1 }, viewport);
  uniqueKeys(dialogOverlay, 'overlay-dialog');
  eq(dialogOverlay.key, 'm3:overlay:root'); eq(dialogOverlay.style.width, 640);
  eq(dialogOverlay.children[1].events.click, 'lab:overlay:close');
  const dialogNode = find(dialogOverlay, 'm3:dialog');
  const dx = dialogNode.style.left, dy = dialogNode.style.top;
  ok(dx >= 12 && dx + dialogNode.style.width <= 628 && dy >= 12 && dy + dialogNode.style.height <= 408,
    'dialog centered within viewport');
  const selectOverlay = renderGoogleMaterial3Overlay({ overlay: 'select', anchorX: 600, anchorY: 360,
    anchorWidth: 120, anchorHeight: 40, selectValue: 'dark', overlayIndex: 1 }, viewport);
  uniqueKeys(selectOverlay, 'overlay-select');
  const popup = find(selectOverlay, 'm3:popup');
  ok(popup.style.left + popup.style.width <= 640 - 12 && popup.style.top + popup.style.height <= 420 - 12,
    'select popup flips and clamps');
  const menuOverlay = renderGoogleMaterial3Overlay({ overlay: 'menu', anchorX: 80, anchorY: 60,
    anchorWidth: 140, anchorHeight: 40, menuItems, menuSubItems: [{ id: 'copy', label: 'Copy', onClick: 'lab:x' }],
    submenu: 'share', overlayIndex: 1, submenuIndex: 0 }, viewport);
  uniqueKeys(menuOverlay, 'overlay-menu');
  ok(!!find(menuOverlay, 'm3:submenu') && !!find(menuOverlay, 'm3:submenu:copy'));
  const tipOnly = renderGoogleMaterial3Overlay({ tooltip: 'Tip', tooltipX: 630, tooltipY: 5 }, viewport);
  uniqueKeys(tipOnly, 'overlay-tooltip');
  ok(find(tipOnly, 'm3:tooltip').style.left + find(tipOnly, 'm3:tooltip').style.width <= 640 - 12);
  const snackOnly = renderGoogleMaterial3Overlay({ snackbar: true, snackMessage: 'Saved' }, viewport);
  uniqueKeys(snackOnly, 'overlay-snackbar');
  ok(!!find(snackOnly, 'm3:snackbar:action') && !!find(snackOnly, 'm3:snackbar:close'));
  eq(renderGoogleMaterial3Overlay({}, viewport), null);

  // Gallery pages render every component family through the shared base.
  const pages = ['buttons', 'selection', 'inputs', 'navigation', 'surfaces', 'overlays', 'states'];
  const data = { enabled: true, checked: true, radio: 1, chip: 'design', segment: 'week', value: 'Ada',
    slider: 40, tab: 'activity', rail: 'home', list: 'notifications', selectValue: 'dark',
    overlay: 'menu', search: 'acc', focus: 'search', overlayIndex: 0, tooltip: 'Tip', snackbar: true };
  for (const page of pages) {
    const detail = renderGoogleMaterial3Gallery(data, 760, page);
    ok(Array.isArray(detail) && detail.length > 0, `gallery page ${page}`);
    for (const node of detail) uniqueKeys(node, `gallery:${page}`);
  }
  const navDetail = renderGoogleMaterial3Gallery({ ...data, tab: 'activity' }, 760, 'navigation');
  ok(navDetail.some(node => node.key === 'lab:tabs'), 'gallery tabs key retained');
  const selectionDetail = renderGoogleMaterial3Gallery(data, 760, 'selection');
  ok(selectionDetail.some(node => node.key === 'lab:switch'), 'gallery switch key retained');

  // Shared base family wiring is validated separately; every component above uses it.
  console.log(`Material 3 kit: ${checks} checks (${globalThis.__combatant_ui_validation ? 'strict' : 'release'})`);
} finally {
  stage.dispose();
}
