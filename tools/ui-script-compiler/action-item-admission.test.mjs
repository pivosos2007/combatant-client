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
const { presentation } = await import(new URL('presentation.js', api));

const button = { present: (_, scope) => ({ children: scope.children }) };
const Secondary = control.defineButton('fixture:secondary', 'action', button);
let count = 0;
function test(fn) { fn(); count++; }
const reject = (node, modifier) => assert.throws(() => ui.modify(node, modifier), TypeError);

for (const direction of ['row', 'column']) {
  const Item = presentation.defineActionItem('fixture:item:' + direction, 'toggle', { direction, button });
  const Wrapper = ui.component('fixture:wrapper:' + direction, {}, props => Item(props));
  for (const Component of [Item, Wrapper]) for (const disabled of [false, true]) {
    for (const withActions of [false, true]) {
      const create = (extra = {}) => Component({ key: 'item', disabled, selected: true,
        onClick: 'primary', children: [ui.text({ key: 'label', text: 'Item' })],
        slots: withActions ? { actions: Secondary({ key: 'secondary', onClick: 'secondary' }) } : {},
        ...extra });
      test(() => {
        const node = create(), primary = node.children[0];
        assert.equal(node.props.interactive, false);
        assert.equal(primary.props.disabled, disabled);
        assert.equal(primary.events.click, 'primary');
        assert.equal(primary.props.stateValues.selected, true);
        assert.equal(node.children.length, withActions ? 2 : 1);
        if (withActions) {
          assert.equal(node.children[1].props.pointerEvents, 'none');
          assert.equal(node.children[1].children[0].events.click, 'secondary');
          assert.equal(node.children[1].children[0].props.disabled, false);
        }
        const modified = ui.modify(node, ui.styleModifier({ opacity: .5 }), n => ({ ...n, class: 'fixture' }));
        assert.equal(modified.style.opacity, .5);
        assert.equal(modified.key, node.key);
        assert.equal(modified.children[0], primary);
      });
      test(() => reject(create(), n => ({ ...n, props: { ...n.props, interactive: true } })));
      test(() => reject(create(), n => ({ ...n, events: { click: 'wrong' } })));
      test(() => reject(create(), n => ({ ...n, children: n.children.slice(1) })));
      test(() => reject(create(), n => ({ ...n, children: [{ ...n.children[0] }, ...n.children.slice(1)] })));
      test(() => reject(create(), n => { n.children[0].events.click = 'wrong'; return n; }));
      test(() => reject(create(), n => { n.children[0].props.disabled = !disabled; return n; }));
      test(() => reject(create(), n => { n.children[0].props.stateValues = { selected: false }; return n; }));
      test(() => reject(create(), n => { n.children[0].key = 'wrong'; return n; }));
      test(() => assert.throws(() => create({ modifiers: [n => ({ ...n, events: { click: 'wrong' } })] }), TypeError));
      if (withActions) {
        test(() => reject(create(), n => { n.children[1].props.interactive = true; return n; }));
        test(() => reject(create(), n => { n.children[1].events.click = 'wrong'; return n; }));
        test(() => reject(create(), n => { n.children[1].children = []; return n; }));
        test(() => reject(create(), n => { n.children[1].children[0].key = 'wrong'; return n; }));
      }
    }
  }
}
console.log(`Action item admission: ${count} scenarios`);
