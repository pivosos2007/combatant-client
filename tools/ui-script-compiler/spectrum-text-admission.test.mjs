/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const api = new URL('../../src/main/resources/assets/combatant/ui/api/', import.meta.url);
globalThis.__combatant_ui_contract = JSON.parse(readFileSync(new URL('ui.contract.json', api), 'utf8'));
globalThis.__combatant_ui_validation = process.argv.includes('--strict');
globalThis.ui = (await import(new URL('ui.js', api))).ui;
const {SpectrumTextField: T} = await import(new URL('kits/adobe/spectrum2/text-field.js', api));
const {SpectrumSearchField: S} = await import(new URL('kits/adobe/spectrum2/search-field.js', api));
const find = (node,key) => node.key === key ? node : node.children.map(c=>find(c,key)).find(Boolean);
let checks = 0;
const eq = (actual,expected) => { assert.equal(actual,expected); checks++; };
const onClick = 'host:focus', onClear = 'host:clear';
for (const disabled of [false,true]) for (const readOnly of [false,true])
for (const focused of [false,true]) for (const hasFocus of [false,true]) for (const value of ['', 'abc']) {
    const props = {key:'field',value,disabled,readOnly,focused,onClick:hasFocus ? onClick : undefined};
    const node = T.render(props), blocked = disabled || readOnly || !hasFocus, active = focused && !blocked;
    eq(node.key,'field');
    eq(node.props.disabled,blocked);
    eq(node.props.stateValues.disabled,blocked);
    eq(node.events.click,hasFocus ? onClick : undefined);
    eq(node.props.stateValues.focusVisual,active);
    eq(!!find(node,'field:caret'),active);
    eq(find(node,'field:viewport').props.pointerEvents,'none');
    for (const hasClear of [false,true]) {
        const search = S.render({...props,onClear:hasClear ? onClear : undefined});
        const clear = !!(value && !disabled && !readOnly && hasClear);
        eq(search.key,'field');
        eq(search.events.click,hasFocus ? onClick : undefined);
        eq(search.props.stateValues.disabled,disabled || readOnly || (!hasFocus && !(value && hasClear)));
        eq(search.props.stateValues.focusVisual,active);
        eq(!!find(search,'field:caret'),active);
        eq(find(search,'field:value-viewport').props.pointerEvents,'none');
        eq(!!find(search,'field:clear'),clear);
        if (clear) eq(find(search,'field:clear').events.click,onClear);
    }
}
console.log(`Spectrum text admission: ${checks} assertions passed.`);
