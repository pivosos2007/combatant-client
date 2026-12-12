/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';

const api = new URL('../../src/main/resources/assets/combatant/ui/api/', import.meta.url);
globalThis.__combatant_ui_contract = JSON.parse(await readFile(new URL('ui.contract.json', api), 'utf8'));
globalThis.__combatant_ui_validation = process.argv.includes('--strict');
const { ui } = await import(new URL('ui.js', api));
const { control } = await import(new URL('control.js', api));
const { interaction } = await import(new URL('interaction.js', api));
const eq = assert.equal;
const bad = fn => assert.throws(fn, error => error instanceof TypeError || error instanceof RangeError);

for (const kind of ['action', 'icon', 'toggle', 'checkbox', 'radio']) {
  const Button = control.defineButton('test:' + kind, kind, {
    motions: { hover: 60 }, present: () => ({ style: { width: 50 }, children: ui.text('label') }),
  });
  const input = {
    key: 'a', onClick: 'act', onSecondaryClick: 'sec', onAuxiliaryClick: 'aux', disabled: true,
    ...(['toggle', 'checkbox', 'radio'].includes(kind) ? { selected: true } : {}),
    ...(kind === 'checkbox' ? { indeterminate: true } : {}),
  };
  const node = Button(input);
  eq(node.events.click, 'act');
  eq(node.props.disabled, true);
  eq(node.children[0].props.pointerEvents, 'none');
  eq(node.children[0].props.interactive, false);
  const invalid = [
    n => ({ ...n, events: { ...n.events, click: 'other' } }),
    n => ({ ...n, events: { ...n.events, change: 'other' } }),
    n => ({ ...n, events: { ...n.events, secondaryClick: undefined } }),
    n => ({ ...n, props: { ...n.props, disabled: false } }),
    n => ({ ...n, props: { ...n.props, stateValues: { ...n.props.stateValues } } }),
    n => ({ ...n, props: { ...n.props, interactive: false } }),
    n => ({ ...n, props: { ...n.props, pointerEvents: 'none' } }),
    n => ({ ...n, props: { ...n.props, stateSource: 'parent' } }),
    n => ({ ...n, props: { ...n.props, stateMotions: {} } }),
    n => ({ ...n, onClick: 'other' }),
    n => ({ ...n, children: [ui.button({ onClick: 'other' })] }),
    n => ({ ...n, children: [ui.text('not passive')] }),
    n => ({ ...n, children: [{ ...n.children[0], onClick: 'other' }] }),
  ];
  const Outer = ui.component('outer', {}, () => Button(input));
  for (const modifier of invalid) {
    bad(() => Button({ ...input, modifiers: [modifier] }));
    bad(() => ui.modify(Button(input), modifier));
    bad(() => ui.modify(ui.styleModifier({ height: 30 })(Button(input)), modifier));
    bad(() => Outer({ key: 'b', modifiers: [modifier] }));
  }
  const styled = ui.modify(node, ui.styleModifier({ width: 100 }), ui.styleModifier({ height: 20 }));
  eq(styled.style.width, 100);
  eq(styled.style.height, 20);
  eq(styled.events, node.events);
  eq(styled.children, node.children);
  eq(styled.key, node.key);
  const visual = ui.modify(node, interaction.visual({ shadowColor: { base: '#FF000000', alphaTerms: { hover: 1 } } }));
  eq(visual.props.stateSource, 'self');
  eq(visual.props.stateValues, node.props.stateValues);
  const extra = ui.modify(node, n => ({ ...n, children: [...n.children, control.decoration(ui.text('extra'))] }));
  eq(extra.children.length, 2);
  const jsx = ui.h(Button, { ...input, modifiers: [ui.styleModifier({ width: 90 })] });
  eq(jsx.style.width, 90);
  eq(jsx.events.click, 'act');
  const clone = ui.modify(node, n => ({ ...n, props: { ...n.props }, events: { ...n.events } }));
  eq(clone.events.click, 'act');
  bad(() => ui.modify(clone, invalid[0]));
  bad(() => ui.modify(Button(input), n => { n.events.click = 'other'; return n; }));
}
const Plain = ui.component('plain', {}, () => ui.panel());
eq(Plain({ modifiers: [n => ({ ...n, props: { ...n.props, anything: 1 } })] }).props.anything, 1);
const NoOpt = control.defineButton('noopt', 'action', { present: () => ({ children: ui.text('ok') }) });
eq(NoOpt({ onClick: 'act', modifiers: [n => ({ ...n, props: { ...n.props, extra: 1 } })] }).props.extra, 1);
bad(() => control.defineButton('bad', 'action', {
  present: () => ({ children: { ...ui.text('bad'), onClick: 'act' } }),
})({ onClick: 'act' }));
console.log('Control modifier contract passed (' + (globalThis.__combatant_ui_validation ? 'strict' : 'release') + ').');
