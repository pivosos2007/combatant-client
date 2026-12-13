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
const { layout } = await import(new URL('layout.js', api));

const node = ui.panel({ key: 'basis', style: { flexBasis: 27, gap: 6 } });
const apply = modifier => modifier(node).style.flexBasis;
const invalid = [-1, -Number.MIN_VALUE, NaN, Infinity, -Infinity, Number.MAX_VALUE, true, {}, [],
  '', 'AUTO', ' auto', 'auto ', '12', '50 %', ' 50%', '50% ', '50%\n', '+50%', '-0%',
  '1e2%', '0x10%', '1.%', '.5%', '5.0.0%', '50%%', '%', '12px', 'NaN%', 'Infinity%', '５０%',
  '9'.repeat(400) + '%', '40000000000000000000000000000000000000000%'];
assert.ok(ui.contract.styleKeys.includes('flexBasis'));
for (const value of ['auto', 0, -0, 12.5, '0%', '50%', '150%', '012.50%',
  '10000000000000000000000000000000000000000%']) {
  const expected = Object.is(value, -0) ? 0 : value;
  assert.equal(ui.panel({ style: { flexBasis: value } }).style.flexBasis, expected);
  const promoted = ui.panel({ flexBasis: value });
  assert.equal(promoted.style.flexBasis, expected);
  assert.equal(Object.hasOwn(promoted.props, 'flexBasis'), false);
  assert.equal(ui.h('panel', { flexBasis: value }).style.flexBasis, expected);
  assert.equal(apply(layout.frame({ flexBasis: value })), expected);
  assert.equal(apply(ui.styleModifier({ flexBasis: value })), expected);
}
for (const value of invalid) {
  assert.throws(() => ui.panel({ style: { flexBasis: value } }), TypeError);
  assert.throws(() => ui.panel({ flexBasis: value }), TypeError);
  assert.throws(() => layout.frame({ flexBasis: value }), TypeError);
  assert.throws(() => ui.styleModifier({ flexBasis: value }), TypeError);
  assert.throws(() => ui.styleRecipe({ base: { flexBasis: value } }), TypeError);
  assert.throws(() => layout.profile({ frame: { flexBasis: value } }), TypeError);
  assert.throws(() => layout.responsive({}, [{ minWidth: 10, layout: { frame: { flexBasis: value } } }]), TypeError);
  assert.throws(() => layout.adaptive({}, [{ minWidth: 10, layout: { frame: { flexBasis: value } } }]), TypeError);
}
for (const value of [null, undefined]) {
  assert.equal(apply(layout.frame({ flexBasis: value })), 27);
  assert.equal(apply(ui.styleModifier({ flexBasis: value })), 27);
  assert.equal(ui.style({ flexBasis: 27 }, { flexBasis: value }).flexBasis, 27);
  assert.equal(ui.panel({ flexBasis: 27, style: { gap: 6 } }).style.flexBasis, 27);
  assert.equal(ui.styleRecipe({ base: { flexBasis: 27 }, variants: {
    size: { inherit: { flexBasis: value } },
  }, defaults: { size: 'inherit' } })().flexBasis, 27);
}
assert.equal(ui.panel({ style: { 'flex-basis': '50%' } }).style.flexBasis, '50%');
assert.equal(ui.styleRecipe({ base: { flexBasis: 27 } })({}, { override: { flexBasis: 'auto' } }).flexBasis, 'auto');
const responsive = layout.responsive({ frame: { flexBasis: '50%' } }, [
  { minWidth: 100, layout: { frame: { flexBasis: null } } },
  { minWidth: 200, layout: { frame: { flexBasis: 'auto' } } },
  { minWidth: 300, layout: { frame: { flexBasis: 0 } } },
]);
assert.equal(apply(responsive(0)), '50%');
assert.equal(apply(responsive(100)), '50%');
assert.equal(apply(responsive(200)), 'auto');
assert.equal(apply(responsive(300)), 0);
const adaptive = layout.adaptive({ frame: { flexBasis: '150%' } }, [
  { maxWidth: 100, layout: { frame: { flexBasis: null } } },
  { minWidth: 100, maxWidth: 200, layout: { frame: { flexBasis: '0%' } } },
  { minWidth: 200, layout: { frame: { flexBasis: 'auto' } } },
]);
assert.equal(apply(adaptive(99, 50)), '150%');
assert.equal(apply(adaptive(100, 50)), '0%');
assert.equal(apply(adaptive(200, 50)), 'auto');
assert.equal(apply(layout.profile({ frame: { flexBasis: '150%' } })), '150%');
assert.equal(node.style.flexBasis, 27);
assert.equal(node.style.gap, 6);
assert.equal(layout.frame({ flexBasis: '50%' })(node).key, 'basis');
if (globalThis.__combatant_ui_validation) {
  assert.throws(() => ui.panel({ flexBasis: 27, style: { flexBasis: 0 } }), TypeError);
} else {
  assert.equal(ui.panel({ flexBasis: 27, style: { flexBasis: null } }).style.flexBasis, 27);
  assert.equal(ui.panel({ flexBasis: 27, style: { flexBasis: 0 } }).style.flexBasis, 0);
}
console.log('flexBasis authoring: ' + (globalThis.__combatant_ui_validation ? 'strict' : 'release') + ' OK');
