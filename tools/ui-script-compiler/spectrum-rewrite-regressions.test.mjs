/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { stageUiOverlay } from './stage-ui-overlay.mjs';

const stage = stageUiOverlay('combatant-s2-regress-');
globalThis.__combatant_ui_contract = stage.contract;
globalThis.__combatant_ui_validation = process.argv.includes('--strict');
let checks = 0;
const ok = (condition, message) => { assert.ok(condition, message); checks++; };
const eq = (actual, expected, message) => { assert.equal(actual, expected, message); checks++; };
const bad = (fn, type = TypeError, message) => { assert.throws(fn, type, message); checks++; };
const all = n => [n, ...n.children.flatMap(all)];
const find = (n, key) => all(n).find(node => node.key === key);
function passive(node) {
  for (const child of node.children.flatMap(all)) {
    eq(child.props.interactive, false, `passive interactive ${child.key}`);
    eq(child.props.pointerEvents, 'none', `passive pointerEvents ${child.key}`);
    eq(Object.keys(child.events).length, 0, `passive events ${child.key}`);
  }
}

try {
  const { ui } = await import(new URL('ui.js', stage.api));
  globalThis.ui = ui;
  const { SpectrumFoundation } = await import(new URL('kits/adobe/spectrum2/foundation.js', stage.api));
  const { SpectrumButton, SpectrumSemanticButton } = await import(new URL('kits/adobe/spectrum2/button.js', stage.api));
  const { SpectrumActionMenu } = await import(new URL('kits/adobe/spectrum2/action-menu.js', stage.api));
  const { SpectrumActionBar } = await import(new URL('kits/adobe/spectrum2/action-bar.js', stage.api));
  const { SpectrumDialog } = await import(new URL('kits/adobe/spectrum2/dialog.js', stage.api));
  const { SpectrumToast } = await import(new URL('kits/adobe/spectrum2/toast.js', stage.api));
  const { SpectrumCard } = await import(new URL('kits/adobe/spectrum2/card.js', stage.api));
  const { SpectrumPopover } = await import(new URL('kits/adobe/spectrum2/popover.js', stage.api));
  const { SpectrumStandardDialog } = await import(new URL('kits/adobe/spectrum2/standard-dialog.js', stage.api));
  const { SpectrumDivider } = await import(new URL('kits/adobe/spectrum2/divider.js', stage.api));
  const { SpectrumColorSwatchGroup } = await import(new URL('kits/adobe/spectrum2/color-swatch-group.js', stage.api));
  const { SpectrumColorSwatchPicker } = await import(new URL('kits/adobe/spectrum2/color-swatch-picker.js', stage.api));
  const { SpectrumSlider, SpectrumSliderControl } = await import(new URL('kits/adobe/spectrum2/slider.js', stage.api));
  const { SpectrumLink } = await import(new URL('kits/adobe/spectrum2/link.js', stage.api));
  const { SpectrumLinkButton } = await import(new URL('kits/adobe/spectrum2/link-button.js', stage.api));
  const { SpectrumContextualHelp } = await import(new URL('kits/adobe/spectrum2/contextual-help.js', stage.api));

  // Cursor tokens are native inline values, not utility classes.
  eq(SpectrumFoundation.cursor(false), 'pointer');
  eq(SpectrumFoundation.cursor(true), 'not-allowed');
  eq(SpectrumFoundation.cursor(false, 'text'), 'text');
  eq(SpectrumFoundation.cursor(false, 'cursor-crosshair'), 'crosshair');
  eq(SpectrumFoundation.cursor(false, 'cursor-default'), 'default');
  const button = SpectrumButton.render({ key: 'b', label: 'Save', onClick: 'lab:s', width: 120 });
  eq(button.style.cursor, 'pointer'); eq(button.class, '');
  eq('class' in button && button.class.includes('cursor-'), false);
  eq(SpectrumButton.render({ key: 'b', label: 'Save', disabled: true }).style.cursor, 'not-allowed');
  eq(SpectrumButton.render({ key: 'b', label: 'Save', disabled: true }).events.click, undefined);
  eq(SpectrumSemanticButton({ key: 'sem', label: 'Sem', onClick: 'lab:sem' }).style.cursor, 'pointer');
  eq(SpectrumLink.render({ key: 'l', label: 'Link', onClick: 'lab:l' }).style.cursor, 'pointer');
  eq(SpectrumLinkButton.render({ key: 'lb', label: 'Go', onClick: 'lab:lb' }).style.cursor, 'pointer');
  eq(SpectrumLinkButton.render({ key: 'lb', label: 'Go', disabled: true }).style.cursor, 'not-allowed');
  eq(SpectrumContextualHelp.render({ key: 'h', onClick: 'lab:h' }).style.cursor, 'pointer');
  eq(SpectrumActionMenu.render({ key: 'am', open: true, onClick: 'lab:am' }).style.cursor, 'pointer');
  eq(find(SpectrumActionMenu.render({ key: 'am', disabled: true, onClick: 'lab:am' }), 'am:content').type, 'row');

  // Action menu content fills a canvas placement override without relying on root flex styles.
  const placedMenu = { ...SpectrumActionMenu.render({ key: 'am', label: 'Actions', onClick: 'lab:am' }),
    style: ui.absolute(24, 18, 168, 36) };
  eq(placedMenu.children[0].key, 'am:surface');
  const menuContent = find(placedMenu, 'am:content');
  eq(menuContent.type, 'row'); eq(menuContent.style.width, 'fill'); eq(menuContent.style.height, 'fill');
  eq(menuContent.children.length, 2); eq(menuContent.children[0].props.text, 'Actions');
  passive(placedMenu);

  // Action bar uses native row/column flow and keeps raw action keys.
  const items = [{ id: 'edit', label: 'Edit', onClick: 'lab:edit' },
    { id: 'copy', label: 'Copy', onClick: 'lab:copy' }, { id: 'gone', label: 'Gone', disabled: true }];
  const wideBar = SpectrumActionBar.render({ key: 'bar', width: 560, selectedItemCount: 2,
    onClear: 'lab:clear', items });
  eq(wideBar.type, 'stack'); eq(wideBar.style.width, 560); eq(wideBar.style.height, 60);
  eq(find(wideBar, 'bar:actions').type, 'row');
  eq(find(wideBar, 'bar:action:edit').events.click, 'lab:edit');
  eq(find(wideBar, 'bar:action:gone').props.disabled, true);
  eq(find(wideBar, 'bar:action:gone').events.click, undefined);
  const narrowBar = SpectrumActionBar.render({ key: 'bar', width: 320, selectedItemCount: 2,
    onClear: 'lab:clear', items });
  eq(narrowBar.style.height, 112);
  eq(find(narrowBar, 'bar:actions').type, 'row');
  eq(find(narrowBar, 'bar:content').type, 'column');
  const emptyBar = SpectrumActionBar.render({ key: 'bar', selectedItemCount: 0 });
  eq(emptyBar.style.height, 0); eq(emptyBar.children.length, 0);

  // Dialog stacks action rows when the row would overflow the available width.
  const threeActions = { key: 's2:dialog', variant: 'confirmation', width: 440,
    title: 'Confirm', description: 'Description', secondaryActionLabel: 'Later',
    onCancel: 'lab:cancel', onSecondary: 'lab:secondary', onConfirm: 'lab:confirm' };
  // The shared palette validates all required roles; use the canonical Spectrum palette here.
  const d440 = SpectrumDialog.render({ ...threeActions, colors: SpectrumFoundation.dark });
  eq(d440.style.height, 358);
  eq(find(d440, 's2:dialog:actions').type, 'column');
  eq(find(d440, 's2:dialog:actions').children.map(n => n.key).join(','),
    's2:dialog:cancel,s2:dialog:secondary,s2:dialog:confirm');
  for (const id of ['cancel', 'secondary', 'confirm']) {
    eq(find(d440, `s2:dialog:${id}`).style.width, 376);
    ok(!!find(d440, `s2:dialog:${id}:label`));
  }
  const d500 = SpectrumDialog.render({ ...threeActions, width: 500, colors: SpectrumFoundation.dark });
  eq(d500.style.height, 252);
  eq(find(d500, 's2:dialog:actions').type, 'row');
  eq(find(d500, 's2:dialog:actions').children.map(n => n.key).join(','),
    's2:dialog:cancel,s2:dialog:secondary,s2:dialog:confirm');
  const d400two = SpectrumDialog.render({ ...threeActions, secondaryActionLabel: '', width: 400,
    colors: SpectrumFoundation.dark });
  eq(d400two.style.height, 252);
  eq(find(d400two, 's2:dialog:actions').type, 'row');
  const d360two = SpectrumDialog.render({ ...threeActions, secondaryActionLabel: '', width: 360,
    colors: SpectrumFoundation.dark });
  eq(d360two.style.height, 316);
  eq(find(d360two, 's2:dialog:actions').type, 'column');
  const fading = SpectrumDialog.render({ ...threeActions, width: 500, progress: 0.5,
    colors: SpectrumFoundation.dark });
  eq(find(fading, 's2:dialog:surface').props.fill, '#80333333');
  for (const key of ['s2:dialog:surface', 's2:dialog:body', 's2:dialog:header', 's2:dialog:title',
    's2:dialog:content', 's2:dialog:actions']) {
    const node = find(d440, key);
    eq(node.props.interactive, false, `dialog passive ${key}`);
    eq(node.props.pointerEvents, 'none', `dialog passive pointer ${key}`);
  }

  // Toast/Card/Popover/StandardDialog internal flow survives root placement overrides.
  const toast = SpectrumToast.render({ key: 'toast', width: 420, variant: 'positive',
    message: 'Saved', actionLabel: 'Undo', onAction: 'lab:undo', onClose: 'lab:close' });
  eq(toast.style.width, 420); eq(toast.style.height, 64);
  eq(find(toast, 'toast:content').type, 'row');
  eq(find(toast, 'toast:action').events.click, 'lab:undo');
  eq(find(toast, 'toast:close').events.click, 'lab:close');
  eq(find(toast, 'toast:action:label').props.text, 'Undo');
  ok(!!find(toast, 'toast:icon') && !!find(toast, 'toast:close:divider'));
  const narrowToast = SpectrumToast.render({ key: 'toast', width: 300, message: 'Failed',
    variant: 'negative', actionLabel: 'Retry', onAction: 'lab:retry' });
  eq(narrowToast.style.height, 112);
  eq(find(narrowToast, 'toast:content').type, 'column');
  eq(find(narrowToast, 'toast:action').events.click, 'lab:retry');
  const infoToast = SpectrumToast.render({ key: 'toast', width: 360, variant: 'informative',
    message: 'Info' });
  ok(!!find(infoToast, 'toast:info:ring') && find(infoToast, 'toast:info:mark').props.text === 'i');
  eq(infoToast.style.height, 64);
  const plainToast = SpectrumToast.render({ key: 'toast', width: 420, variant: 'neutral', message: 'M' });
  eq(plainToast.style.height, 64);

  const card = SpectrumCard.render({ key: 'card', title: 'Design', description: 'Details',
    status: 'warning', selected: true, onClick: 'lab:card' });
  eq(card.type, 'button'); eq(card.props.stateValues.selected, true);
  eq(find(card, 'card:content').type, 'column');
  eq(find(card, 'card:content').style.width, 'fill');
  eq(find(card, 'card:surface').props.strokeReactive.mixTerms.selected, 1);
  eq(find(card, 'card:status-dot').props.fill, '#FFF6B44D');
  eq(find(card, 'card:status').props.text, 'Needs review');
  passive(card);

  const popover = SpectrumPopover.render({ key: 'pop', width: 320, title: 'Title', description: 'Body' });
  eq(popover.type, 'panel'); eq(popover.style.width, 320);
  eq(find(popover, 'pop:body').type, 'column');
  eq(find(popover, 'pop:heading').props.text, 'Title'); passive(popover);
  const std = SpectrumStandardDialog.render({ key: 'std', width: 480, title: 'Project',
    description: 'Desc', contentTitle: 'Sync', content: 'Details', onCancel: 'lab:c', onConfirm: 'lab:o' });
  eq(std.type, 'panel'); eq(std.style.width, 480);
  eq(find(std, 'std:actions').type, 'row');
  eq(find(std, 'std:actions').children.map(n => n.key).join(','), 'std:cancel,std:confirm');
  eq(find(std, 'std:rule').type, 'shape');
  for (const key of ['std:surface', 'std:body', 'std:heading', 'std:description', 'std:content-title',
    'std:content', 'std:rule', 'std:actions']) {
    const node = find(std, key);
    eq(node.props.interactive, false, `standard dialog passive ${key}`);
    eq(node.props.pointerEvents, 'none', `standard dialog passive pointer ${key}`);
  }

  // Divider flow geometry.
  const horizontal = SpectrumDivider.render({ key: 'div', width: 240, size: 'M' });
  eq(horizontal.type, 'panel'); eq(horizontal.style.width, 240); eq(horizontal.style.height, 2);
  eq(find(horizontal, 'div:line').style.width, 'fill'); eq(find(horizontal, 'div:line').style.height, 'fill');
  const vertical = SpectrumDivider.render({ key: 'div', orientation: 'vertical', height: 90, size: 'L' });
  eq(vertical.style.width, 4); eq(vertical.style.height, 90);
  passive(horizontal);

  // Swatch group/picker use native grid allocation, including empty states.
  const swatches = [{ id: 'a', color: '#FF112233' }, { id: 'b', color: '#FF445566', selected: true, onClick: 'lab:b' },
    { id: 'c', color: '#FF778899', disabled: true }];
  const group = SpectrumColorSwatchGroup.render({ key: 'sg', width: 300, density: 'regular', items: swatches });
  eq(group.type, 'panel'); eq(group.style.height, 40);
  ok(group.style.gridTemplateColumns.length > 0 && group.style.gridTemplateRows.length > 0);
  eq(find(group, 'sg:a').style.width, 'fill'); eq(find(group, 'sg:b').props.stateValues.selected, true);
  eq(find(group, 'sg:c').props.interactive, false); ok(!!find(group, 'sg:c:disabled-icon'));
  eq(find(group, 'sg:a').style.gridColumn, 0);
  const emptyGroup = SpectrumColorSwatchGroup.render({ key: 'sg', items: [] });
  eq(emptyGroup.style.height, 0); eq(emptyGroup.children.length, 0);
  const picker = SpectrumColorSwatchPicker.render({ key: 'sp', width: 300, density: 'compact',
    size: 'M', items: swatches, selectedId: 'b', label: 'Presets' });
  eq(picker.type, 'column'); eq(find(picker, 'sp:label').props.text, 'Presets');
  eq(find(picker, 'sp:items').type, 'panel');
  ok(find(picker, 'sp:items').style.gridTemplateColumns.length > 0);
  const emptyPicker = SpectrumColorSwatchPicker.render({ key: 'sp', items: [] });
  eq(emptyPicker.style.height, 32); eq(find(emptyPicker, 'sp:items').children.length, 0);

  // Slider semantic control over the shared slider contract and raw render parity.
  const rawSlider = SpectrumSlider.render({ key: 's', width: 200, min: 0, max: 100, value: 50, onClick: 'lab:s' });
  eq(rawSlider.key, 's'); eq(rawSlider.events.click, 'lab:s');
  eq(find(rawSlider, 's:fill').style.width, 88);
  const semantic = SpectrumSliderControl({ key: 's', width: 200, min: 0, max: 100, value: 50, onClick: 'lab:s' });
  eq(semantic.type, 'button'); eq(semantic.events.click, 'lab:s');
  eq(semantic.style.width, 200); eq(semantic.style.height, 68);
  eq(semantic.props.stateValues.disabled, false);
  ok(semantic.key.endsWith(':s:'));
  ok(all(semantic).some(node => node.key.endsWith(':fill') && node.style.width === 88));
  bad(() => SpectrumSliderControl({ key: 's', width: 200, value: 50, onClick: 'lab:s' }), TypeError,
    'semantic slider requires explicit bounds');

  // Link/help surfaces keep passive decoration.
  passive(SpectrumLink.render({ key: 'l', label: 'Link', onClick: 'lab:l' }));
  passive(SpectrumLinkButton.render({ key: 'lb', label: 'Go', onClick: 'lab:lb' }));
  passive(SpectrumContextualHelp.render({ key: 'h', onClick: 'lab:h' }));
  passive(SpectrumContextualHelp.popover({ key: 'hp', title: 'Help', content: 'Body', footer: 'More' }));

  // Material 3 forbidden React/Tailwind remnants aren't present in production resources.
  let mainMaterial = null;
  try { mainMaterial = await readFile(new URL('../../src/main/resources/assets/combatant/ui/api/kits/google/material3/components.js', import.meta.url), 'utf8'); } catch {}
  eq(mainMaterial, null);

  console.log(`Spectrum rewrite regressions: ${checks} checks (${globalThis.__combatant_ui_validation ? 'strict' : 'release'})`);
} finally {
  stage.dispose();
}
