/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import { stageUiOverlay } from './stage-ui-overlay.mjs';

const stage = stageUiOverlay('combatant-fields-');
globalThis.__combatant_ui_contract = stage.contract;
globalThis.__combatant_ui_validation = process.argv.includes('--strict');
let checks = 0;
const ok = (condition, message) => { assert.ok(condition, message); checks++; };
const eq = (actual, expected, message) => { assert.equal(actual, expected, message); checks++; };
const bad = (fn, ErrorType, message) => {
  assert.throws(fn, error => error instanceof ErrorType, message);
  checks++;
};

function find(node, key, out = []) {
  if (!node || typeof node !== 'object') return out;
  if (node.key === key) out.push(node);
  for (const child of node.children ?? []) find(child, key, out);
  return out;
}
function child(node, key) {
  const matches = find(node, key);
  eq(matches.length, 1, `unique child ${key}`);
  return matches[0];
}

try {
  const { ui } = await import(new URL('ui.js', stage.api));
  globalThis.ui = ui;
  const fieldApi = await import(new URL('kits/common/field.js', stage.api));
  const galleryFieldApi = await import(new URL('kits/common/field-gallery.js', stage.api));
  const { renderCultGallery } = await import(new URL('kits/cult/gallery.js', stage.api));
  const { renderGoogleMaterial3Gallery } = await import(
    new URL('kits/google/material3/gallery.js', stage.api));
  const { renderAdobeSpectrum2Gallery } = await import(
    new URL('kits/adobe/spectrum2/gallery.js', stage.api));
  const { buildTemplate } = await import(new URL('../modules/dev/component_gallery.js', stage.api));

  // Shared field state normalization.
  const selected = fieldApi.fieldTextModel({
    value: 'hello', focused: true, caretOffset: 12, selectionStart: 19, selectionEnd: 4,
    scrollOffset: 3, compositionStart: 5, compositionWidth: 8, compositionText: 'ab',
  });
  eq(selected.value, 'hello', 'field model value');
  eq(selected.focused, true, 'field model focused');
  eq(selected.selectionStart, 4, 'field model selection order start');
  eq(selected.selectionEnd, 19, 'field model selection order end');
  eq(selected.hasSelection, true, 'field model selection flag');
  eq(selected.scrollOffset, 3, 'field model scroll');
  const blocked = fieldApi.fieldTextModel({ value: 'x', focused: true, disabled: true });
  eq(blocked.disabled, true, 'disabled field');
  eq(blocked.focused, false, 'disabled field cannot focus');
  eq(fieldApi.fieldTextModel({ disabled: true, readOnly: true }).blocked, true, 'blocked field');
  eq(fieldApi.fieldTextModel({ value: 42 }).value, '42', 'field model coerces value');
  eq(fieldApi.fieldTextModel({ value: null }).value, '', 'field model null value');
  eq(fieldApi.fieldFocusAction({ onFocus: 'focus-action', onClick: 'click-action' }), 'focus-action',
    'field focus prefers onFocus');
  eq(fieldApi.fieldFocusAction({ onClick: 'click-action' }), 'click-action',
    'field focus accepts onClick');
  eq(fieldApi.fieldFocusAction({ onFocus: '   ', onClick: '' }), undefined, 'blank focus actions ignored');
  eq(fieldApi.fieldClearAction({ onClear: 'clear-action' }), 'clear-action', 'field clear action');
  eq(fieldApi.fieldClearAction({ onClear: ' ' }), undefined, 'blank clear action ignored');

  const decoration = fieldApi.fieldDecoration('sel', selected, {
    x: 38, y: 12, lineHeight: 24, maxWidth: 100,
    selectionColor: '#33FF0000', caretColor: '#FFFFFFFF',
  });
  eq(decoration.length, 2, 'selection decoration includes selection and caret');
  eq(decoration[0].key, 'sel:selection', 'selection decoration key');
  eq(decoration[0].style.left, 38 + 1, 'selection decoration clamps to viewport origin');
  eq(decoration[0].style.width, 15, 'selection decoration clipped width');
  eq(decoration[0].style.top, 12, 'selection decoration y');
  eq(decoration[0].style.height, 24, 'selection decoration height');
  eq(decoration[1].key, 'sel:caret', 'selection end caret key');
  eq(decoration[1].style.left, 38 + 14.5, 'selection end caret position');
  const noSelection = fieldApi.fieldTextModel({
    value: 'hello', focused: true, caretOffset: 30, scrollOffset: 4,
  });
  const caretOnly = fieldApi.fieldDecoration('car', noSelection, {
    x: 14, y: 10, lineHeight: 24, maxWidth: 80, caretColor: '#FF112233',
  });
  eq(caretOnly.length, 1, 'no selection only caret');
  eq(caretOnly[0].key, 'car:caret', 'caret decoration key');
  eq(caretOnly[0].style.left, 14 + 26, 'caret decoration scroll offset');
  eq(caretOnly[0].style.top, 10, 'caret decoration y');
  eq(caretOnly[0].props.fill, '#FF112233', 'caret decoration color');
  eq(fieldApi.fieldDecoration('off', blocked, {}).length, 0, 'blocked field has no decoration');
  eq(fieldApi.fieldTextModel({ disabled: 'yes' }).disabled, false, 'field flags are strict booleans');

  // Gallery binding contract shared by all kits.
  const demoState = {
    value: 'committed', display: 'display-value', focused: true, caretOffset: 22,
    selectionStart: 4, selectionEnd: 18, scrollOffset: 2,
    compositionStart: 5, compositionWidth: 8,
  };
  const binding = galleryFieldApi.galleryField({ fields: { demo: demoState } }, 'demo', { key: 'field' });
  eq(binding.value, 'display-value', 'gallery binding paints display text');
  eq(binding.focused, true, 'gallery binding focus');
  eq(binding.caretOffset, 22, 'gallery binding caret');
  eq(binding.selectionStart, 4, 'gallery binding selection start');
  eq(binding.selectionEnd, 18, 'gallery binding selection end');
  eq(binding.scrollOffset, 2, 'gallery binding scroll');
  eq(binding.onClick, 'lab:input:focus:demo', 'gallery binding focus action');
  eq(binding.onFocus, 'lab:input:focus:demo', 'gallery binding focus alias');
  eq(binding.onClear, 'lab:input:clear:demo', 'gallery binding clear action');
  eq(binding.key, 'field', 'gallery binding extra props');
  eq(galleryFieldApi.galleryField({}, 'demo').value, '', 'gallery binding missing state');
  eq(galleryFieldApi.galleryField({ fields: { demo: { value: 7 } } }, 'demo').value, '',
    'gallery binding nonstring state');
  eq(galleryFieldApi.galleryFieldState(null, 'demo').value, undefined, 'gallery state null data');

  // Cult forms and search pages use the shared field binding.
  const cultFields = {
    'cult-name': { value: 'Ada Lovelace', display: 'Ada Lovelace', focused: true, caretOffset: 64,
      selectionStart: 4, selectionEnd: 36, scrollOffset: 2 },
    'cult-filter': { value: 'Button', focused: false },
    'cult-invalid': { value: 'still bad', focused: false },
    'cult-notes': { value: 'Line one', focused: false },
    'cult-email': { value: 'ada@', focused: false },
    'cult-search': { value: 'Frosted', display: 'Frosted', focused: true, caretOffset: 45,
      scrollOffset: 1 },
  };
  const forms = renderCultGallery({ fields: cultFields }, 1440, 'forms')[0];
  const nameInput = child(forms, 'cultg:input:value');
  eq(nameInput.events.click, 'lab:input:focus:cult-name', 'cult name input focus action');
  eq(child(nameInput, 'cultg:input:value:value').props.text, 'Ada Lovelace', 'cult name input value');
  eq(child(nameInput, 'cultg:input:value:value').props.textOffsetX, -2, 'cult name input scrolls');
  eq(child(nameInput, 'cultg:input:value:value').style.textOffsetX, undefined, 'scroll stays in prop');
  ok(child(nameInput, 'cultg:input:value:selection'), 'cult name input selection');
  ok(child(nameInput, 'cultg:input:value:caret'), 'cult name input caret');
  eq(child(nameInput, 'cultg:input:value:caret').style.left, 38 + 34 - 1.5,
    'cult name input caret after selection');
  const filterInput = child(forms, 'cultg:input:empty');
  eq(filterInput.events.click, 'lab:input:focus:cult-filter', 'cult filter input focus action');
  eq(child(filterInput, 'cultg:input:empty:value').props.text, 'Button', 'cult filter input value');
  eq(find(filterInput, 'cultg:input:empty:caret').length, 0, 'unfocused filter has no caret');
  const invalidInput = child(forms, 'cultg:input:invalid');
  eq(invalidInput.events.click, 'lab:input:focus:cult-invalid', 'cult invalid input focus action');
  eq(child(invalidInput, 'cultg:input:invalid:value').props.text, 'still bad',
    'cult invalid input value');
  eq(child(forms, 'cultg:input:disabled').events.click, undefined, 'disabled input stays static');
  const notes = child(forms, 'cultg:textarea:value');
  eq(notes.events.click, 'lab:input:focus:cult-notes', 'cult textarea focus action');
  eq(child(notes, 'cultg:textarea:value:value').props.text, 'Line one', 'cult textarea value');
  const email = child(forms, 'cultg:field:input');
  eq(email.events.click, 'lab:input:focus:cult-email', 'cult field input focus action');
  eq(child(email, 'cultg:field:input:value').props.text, 'ada@', 'cult field input value');
  const searchPage = renderCultGallery({ fields: cultFields }, 1440, 'search')[0];
  const haloSearch = child(searchPage, 'cultg:search:field');
  eq(child(haloSearch, 'cultg:search:field:hit').events.click, 'lab:input:focus:cult-search',
    'cult search focus action');
  eq(child(haloSearch, 'cultg:search:field:value').props.text, 'Frosted', 'cult search value');
  eq(child(haloSearch, 'cultg:search:field:value').props.textOffsetX, -1, 'cult search scrolls');
  eq(child(haloSearch, 'cultg:search:field:clear').events.click, 'lab:input:clear:cult-search',
    'cult search clear action');
  eq(child(haloSearch, 'cultg:search:field:caret').style.left, 62 + 44, 'cult search caret');
  eq(child(searchPage, 'cultg:btn:search-clear').events.click, 'lab:input:clear:cult-search',
    'cult search page clear uses common action');
  const emptySearch = renderCultGallery({ fields: {}, cultSearchLoading: true }, 1440, 'search')[0];
  eq(find(child(emptySearch, 'cultg:search:field'), 'cultg:search:field:caret').length, 0,
    'loading search hides caret');
  eq(child(emptySearch, 'cultg:btn:search-clear').events.click, 'lab:input:clear:cult-search',
    'loading clear cancels search');

  // Material 3 text fields and search bar share the binding.
  const m3Data = { fields: {
    filled: { value: 'Filled', display: 'Filled', focused: true, caretOffset: 50,
      selectionStart: 12, selectionEnd: 38 },
    outlined: { value: 'Outlined', display: 'Outlined', focused: false },
    search: { value: 'acc', display: 'acc', focused: true, caretOffset: 18 },
  } };
  const m3Inputs = renderGoogleMaterial3Gallery(m3Data, 860, 'inputs');
  const m3Wrap = ui.stack({ key: 'wrap', children: m3Inputs });
  const filled = child(m3Wrap, 'lab:field:filled');
  eq(filled.events.click, 'lab:input:focus:filled', 'm3 filled field focus action');
  eq(filled.props.stateValues.focusVisual, true, 'm3 filled focused state');
  eq(find(filled, 'lab:field:filled:value')[0].props.text, 'Filled', 'm3 filled value');
  ok(find(filled, 'lab:field:filled:selection')[0], 'm3 filled selection');
  const outlined = child(m3Wrap, 'lab:field:outlined');
  eq(outlined.events.click, 'lab:input:focus:outlined', 'm3 outlined field focus action');
  eq(find(outlined, 'lab:field:outlined:value')[0].props.text, 'Outlined', 'm3 outlined value');
  eq(outlined.props.stateValues.focusVisual, false, 'm3 outlined unfocused');
  const m3Overlays = renderGoogleMaterial3Gallery(m3Data, 860, 'overlays');
  const m3OverlayRoot = ui.stack({ key: 'wrap-s', children: m3Overlays });
  const searchBar = child(m3OverlayRoot, 'lab:search:field');
  eq(searchBar.events.click, 'lab:input:focus:search', 'm3 search focus action');
  eq(find(searchBar, 'lab:search:field:value')[0].props.text, 'acc', 'm3 search value');
  eq(find(searchBar, 'lab:search:field:cursor').length, 1, 'm3 search caret');
  eq(find(m3OverlayRoot, 'lab:result:account').length, 1, 'm3 search filtered result');

  // Spectrum text field, search field, number, combo and color fields share the binding.
  const adobeFields = {
    'adobe-field': { value: 'Project', display: 'Project', focused: true, caretOffset: 22,
      selectionStart: 10, selectionEnd: 35 },
    'adobe-search': { value: 'docs', display: 'docs', focused: true, caretOffset: 18,
      scrollOffset: 2 },
    'adobe-number': { value: '75', display: '75', focused: true, caretOffset: 10 },
    'adobe-combo': { value: 'photo', display: 'photo', focused: true, caretOffset: 15 },
    'adobe-color': { value: '#12AB34', display: '#12AB34', focused: true, caretOffset: 12 },
  };
  const adobeData = { fields: adobeFields, adobeNumberValue: 75, overlay: '' };
  const adobeText = renderAdobeSpectrum2Gallery(adobeData, 900, 'text-field');
  const textField = child(ui.stack({ key: 'wrap-a', children: adobeText }), 's2:field');
  eq(textField.events.click, 'lab:input:focus:adobe-field', 'adobe text field focus action');
  eq(find(textField, 's2:field:value')[0].props.text, 'Project', 'adobe text field value');
  ok(find(textField, 's2:field:selection')[0], 'adobe text field selection');
  const adobeSearch = renderAdobeSpectrum2Gallery(adobeData, 900, 'search-field');
  const searchField = child(ui.stack({ key: 'wrap-as', children: adobeSearch }), 's2:search');
  eq(searchField.events.click, 'lab:input:focus:adobe-search', 'adobe search focus action');
  eq(find(searchField, 's2:search:text')[0].props.text, 'docs', 'adobe search value');
  eq(find(searchField, 's2:search:clear')[0].events.click, 'lab:input:clear:adobe-search',
    'adobe search clear action');
  eq(find(searchField, 's2:search:text')[0].style.left, -2, 'adobe search scroll offset');
  const adobeNumber = renderAdobeSpectrum2Gallery(adobeData, 900, 'number-field');
  const numberRoot = child(ui.stack({ key: 'wrap-an', children: adobeNumber }), 's2:number:quantity:root');
  eq(child(numberRoot, 's2:number:quantity').events.click, 'lab:input:focus:adobe-number',
    'adobe number focus action');
  eq(find(numberRoot, 's2:number:quantity:value')[0].props.text, '75', 'adobe number value');
  const adobeCombo = renderAdobeSpectrum2Gallery({ ...adobeData, overlay: 'adobe-combo' }, 900, 'combo-box');
  const comboField = child(ui.stack({ key: 'wrap-ac', children: adobeCombo }), 's2:combo:input');
  eq(find(comboField, 's2:combo:input:text')[0].props.text, 'photo', 'adobe combo query text');
  ok(find(comboField, 's2:combo:input:caret')[0], 'adobe combo caret');
  const adobeColor = renderAdobeSpectrum2Gallery(adobeData, 900, 'color-field');
  const colorField = child(ui.stack({ key: 'wrap-acol', children: adobeColor }), 's2:color:field');
  eq(colorField.events.click, 'lab:input:focus:adobe-color', 'adobe color focus action');
  eq(find(colorField, 's2:color:field:value')[0].props.text, '#12AB34', 'adobe color value');
  ok(find(colorField, 's2:color:field:caret')[0], 'adobe color caret');

  // Catalog search through the shared component gallery template.
  const catalogData = {
    width: 1440, height: 900, kit: 'cult', page: 'forms',
    fields: {
      'catalog-search': {
        value: 'inputs', display: 'inp\u0301uts', focused: true, caretOffset: 22,
        selectionStart: 4, selectionEnd: 18, scrollOffset: 2,
        compositionStart: 16, compositionWidth: 8, textWidth: 31, hasSelection: true,
      },
      ...cultFields,
    },
  };
  const template = buildTemplate({ props: catalogData });
  eq(find(template, 'catalog:search:surface')[0].props.stroke, '#9795FF', 'catalog focused border');
  eq(find(template, 'catalog:search:text')[0].props.text, 'inp\u0301uts', 'catalog painted composition');
  eq(find(template, 'catalog:search:text')[0].style.left, -2, 'catalog scrolls painted text');
  ok(find(template, 'catalog:search:selection')[0], 'catalog selection decoration');
  ok(find(template, 'catalog:search:composition-underline')[0], 'catalog composition underline');
  eq(find(template, 'catalog:search')[0].events.click, 'lab:input:focus:catalog-search',
    'catalog focus action');
  eq(find(template, 'catalog:search:clear')[0].events.click, 'lab:input:clear:catalog-search',
    'catalog clear action');
  eq(find(template, 'catalog:page:forms:title')[0].props.text, 'Inputs & Fields', 'catalog filter matches');

  console.log(`Common field API: ${checks} checks (${globalThis.__combatant_ui_validation ? 'strict' : 'release'})`);
} finally {
  stage.dispose();
}
