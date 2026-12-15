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
const { styleCascade } = await import(new URL('style-cascade.js', api));

const high = { paddingLeft: 9, fontSize: 18 };
const base = { padding: 2, fontSize: 10 };
const cls = { paddingX: 4, fontScale: 1.5 };
const tie = { paddingRight: 7 };
const inactive = { paddingTop: 1 };
const rules = [
  { when: { classes: ['action'], states: { hovered: true }, ancestor: { classes: ['toolbar'], scope: 'dark' } }, style: high },
  { when: {}, style: base },
  { when: { classes: ['action'] }, style: cls },
  { when: { scope: 'dense' }, style: tie },
  { when: { states: { hovered: false } }, style: inactive },
];
const resolve = styleCascade.define(rules);
const node = ui.panel({ key: 'root', style: { margin: 3, paddingLeft: 100 }, children: [ui.text({ key: 'label', text: 'Example' })] });
const full = { classes: ['action'], scopes: ['dense'], states: { hovered: true }, ancestors: [{ classes: ['toolbar'], scopes: ['dark'] }] };
const apply = (ctx, layers) => {
  const actual = ui.modify(node, resolve(ctx));
  const expected = ui.modify(node, ...layers.map(layer => ui.styleModifier(layer)));
  assert.deepEqual(actual, expected);
  assert.equal(actual.key, node.key);
  assert.equal(actual.type, node.type);
  assert.equal(actual.children, node.children);
  assert.equal(actual.props, node.props);
  assert.equal(actual.events, node.events);
  assert.equal(actual.meta, node.meta);
};
apply(undefined, [base]);
apply(full, [base, cls, tie, high]);
apply({ ...full, states: { hovered: false } }, [base, cls, tie, inactive]);
apply({ ...full, states: {} }, [base, cls, tie]);
apply({ ...full, ancestors: [{ classes: ['toolbar'] }, { scopes: ['dark'] }] }, [base, cls, tie]);
apply({ ...full, ancestors: [{ classes: ['toolbar'], scopes: ['dark'] }, {}] }, [base, cls, tie, high]);
apply({ ...full, ancestors: [], scopes: [] }, [base, cls]);
assert.equal(node.style.paddingLeft, 100);
const jsx = ui.h('panel', { key: 'root', style: { margin: 3 } });
assert.deepEqual(resolve(full)(jsx).style, resolve(full)(ui.panel({ key: 'root', style: { margin: 3 } })).style);
const override = ui.modify(node, resolve(full), ui.styleModifier({ padding: 11 }));
assert.equal(override.style.paddingLeft, 11);
assert.equal(override.style.paddingRight, 11);

// A clear followed by a partial shadow must not resurrect the earlier fields.
const shadow = ui.panel({ style: { boxShadow: { color: '#ff112233', blur: 5, innerAlpha: .5 } } });
const clear = { boxShadow: false }, partial = { shadowBlur: 9 };
const reset = styleCascade.define([{ when: {}, style: clear }, { when: {}, style: partial }]);
assert.deepEqual(reset()(shadow).style, ui.modify(shadow, ui.styleModifier(clear), ui.styleModifier(partial)).style);
const captured = resolve(full);
full.states.hovered = false;
full.ancestors[0].scopes.length = 0;
const expected = ui.modify(node, ...[base, cls, tie, high].map(layer => ui.styleModifier(layer)));
high.paddingLeft = 100;
rules[0].when.classes[0] = 'other';
rules.length = 0;
assert.deepEqual(captured(node), expected);
assert.deepEqual(resolve({ classes: ['action'], scopes: ['dense'], states: { hovered: true }, ancestors: [{ classes: ['toolbar'], scopes: ['dark'] }] })(node), expected);
const noMatch = styleCascade.define([{ when: { classes: ['other'] }, style: { padding: 5 } }]);
assert.equal(noMatch()(node), node);
assert.equal(styleCascade.define([])()(node), node);

const reject = (when, style = {}) => assert.throws(() => styleCascade.define([{ when, style }]));
for (const when of [null, { state: {} }, { classes: ['a', 'a'] }, { classes: ['a b'] }, { classes: Array(33).fill('a') },
  { states: { hovered: 1 } }, { scope: '' }, { ancestor: { ancestor: {} } }, { classes: Array(1) }, { get scope() { throw Error('accessor'); } }]) reject(when);
reject({}, { unknownField: 1 });
assert.throws(() => styleCascade.define(Array(257).fill({ when: {}, style: {} })), RangeError);
assert.throws(() => resolve({ ancestors: Array(65).fill({}) }), RangeError);
assert.throws(() => resolve({ ancestors: [{ ancestors: [] }] }), TypeError);
assert.throws(() => resolve({ states: { hovered: null } }), TypeError);
assert.throws(() => resolve({ scopes: ['dark', 'dark'] }), TypeError);
assert.throws(() => resolve({ scope: 'dark' }), TypeError);
const special = styleCascade.define([{ when: { states: { ['__proto__']: false } }, style: { padding: 12 } }]);
assert.equal(special({ states: { ['__proto__']: false } })(node).style.paddingLeft, 12);
assert.equal(special()(node), node);

// Prepared selection preserves exact ordered lowering while state changes independently.
const preparedRules = styleCascade.define([
  { when: {}, style: { padding: 2 } },
  { when: { classes: ['action'], states: { hovered: true }, ancestor: { states: { open: true } } }, style: { paddingX: 9 } },
  { when: { states: { hovered: false } }, style: { paddingTop: 1 } },
  { when: { scope: 'dense' }, style: { paddingRight: 7 } },
]);
const fixed = { classes: ['action'], scopes: ['dense'], ancestors: [{ states: { open: true } }] };
const prepared = preparedRules.prepare(fixed);
const other = preparedRules.prepare({ classes: ['action'], ancestors: [{ states: { open: false } }] });
const absent = prepared();
const active = prepared({ hovered: true });
assert.deepEqual(active(node), preparedRules({ ...fixed, states: { hovered: true } })(node));
assert.equal(prepared({ hovered: true, irrelevant: false }), active);
assert.equal(prepared({ hovered: true }), active);
assert.throws(() => prepared({ hovered: false, irrelevant: null }), TypeError);
assert.equal(prepared({ hovered: true }), active);
const inactivePrepared = prepared({ hovered: false });
assert.deepEqual(inactivePrepared(node), preparedRules({ ...fixed, states: { hovered: false } })(node));
assert.deepEqual(prepared()(node), absent(node));
assert.deepEqual(active(node), preparedRules({ ...fixed, states: { hovered: true } })(node));
assert.deepEqual(other({ hovered: true })(node), preparedRules({ classes: ['action'], ancestors: [{ states: { open: false } }], states: { hovered: true } })(node));
fixed.classes.length = 0;
fixed.scopes.length = 0;
fixed.ancestors[0].states.open = false;
assert.deepEqual(prepared({ hovered: true })(node), active(node));
assert.equal(noMatch.prepare()({ hovered: true })(node), node);
assert.throws(() => preparedRules.prepare({ states: { hovered: true } }), TypeError);
assert.throws(() => preparedRules.prepare({ ancestors: Array(65).fill({}) }), RangeError);
assert.throws(() => prepared({ get hovered() { throw Error('accessor must not execute'); } }), /data fields/);
const preparedReset = reset.prepare();
assert.deepEqual(preparedReset()(shadow).style, reset()(shadow).style);
assert.equal(preparedReset(), preparedReset({ unrelated: true }));
