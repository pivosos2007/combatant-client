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
const { theme } = await import(new URL('theme.js', api));
const { ui } = await import(new URL('ui.js', api));
const { styleSlots } = await import(new URL('style-slots.js', api));
const { color } = await import(new URL('paint.js', api));
const roles = keys => Object.fromEntries(keys.split(' ').map(key => [key, '#ff102030']));
const density = height => ({ controlHeight: height, rowHeight: height, controlPaddingX: 4, controlGap: 3 });
const input = {
  colors: roles('background surface raised field border muted text accent accentHover accentPress onAccent danger disabled control controlMuted disabledSurface selected focus'),
  spacing: { xs: 2, sm: 4, md: 8, lg: 12, xl: 16 },
  radii: { sm: 2, md: 4, lg: 8, xl: 12 },
  typography: Object.fromEntries('display heading body action label identity numeric technical'.split(' ').map(role => [role, { fontSize: 12, lineHeight: 16 }])),
  densities: { compact: density(20), regular: density(28), comfortable: density(36) },
  interaction: { hoverAlpha: .2, pressAlpha: .3, disabledOpacity: .5, focusRingWidth: 1 },
};
const aliases = { padding: theme.ref('spacing', 'md'), accent: theme.ref('colors', 'accent'),
  height: theme.ref('metrics', 'controlHeight'), radius: theme.ref('radii', 'md'),
  fontSize: theme.ref('typography', 'body', 'fontSize'), opacity: theme.ref('interaction', 'disabledOpacity'),
  durationMs: 180, animate: true };
const root = theme.define({ ...input, variables: aliases });
assert.deepEqual({ ...root.variables }, { padding: 8, accent: color.normalize('#ff102030'), height: 28,
  radius: 4, fontSize: 12, opacity: .5, durationMs: 180, animate: true });
assert.ok(Object.isFrozen(root.variables));
assert.equal(Object.getPrototypeOf(root.variables), null);
assert.equal(theme.derive(root), root);
assert.equal(theme.derive(root, { variables: { padding: undefined } }), root);
const child = theme.derive(root, { colors: { accent: '#ff445566' }, spacing: { md: 10 },
  typography: { body: { fontSize: 14 } }, variables: { durationMs: 240 } }, 'compact');
assert.deepEqual({ ...child.variables }, { ...root.variables, padding: 10, accent: color.normalize('#ff445566'),
  height: 20, fontSize: 14, durationMs: 240 });
assert.equal(child.radii, root.radii);
assert.equal(root.variables.padding, 8);
const unrelated = theme.derive(root, { colors: { danger: '#ff445566' } });
assert.equal(unrelated.variables, root.variables);
// Equal resolved values can have different inheritance semantics.
const pinned = theme.derive(root, { variables: { padding: 8 } });
assert.notEqual(pinned, root);
assert.equal(pinned.variables, root.variables);
assert.equal(theme.derive(pinned, { spacing: { md: 24 } }).variables.padding, 8);
assert.equal(theme.derive(root, { spacing: { md: 24 } }).variables.padding, 24);
const rebound = theme.derive(pinned, { variables: { padding: theme.ref('spacing', 'sm') } });
assert.equal(theme.derive(rebound, { spacing: { sm: 6 } }).variables.padding, 6);
aliases.padding = 99;
assert.equal(theme.derive(root, { spacing: { md: 16 } }).variables.padding, 16);
const modifier = theme.modifier(child, scope => ({ padding: scope.variables.padding, fontSize: scope.variables.fontSize }));
const node = ui.panel({ key: 'sample' });
const styled = ui.modify(node, modifier);
assert.equal(styled.key, node.key);
assert.equal(styled.style.paddingLeft, 10);
assert.equal(styled.style.fontSize, 14);
const recipe = theme.recipe(child, scope => ({ base: { padding: scope.variables.padding },
  variants: { density: { compact: { paddingX: 2 }, regular: {} } } }));
assert.equal(recipe({ density: 'compact' }).paddingLeft, 2);
assert.equal(recipe({ density: 'compact' }).paddingTop, 10);
const slots = styleSlots.define({ slots: ['root', 'label'], base: {
  root: { padding: child.variables.padding }, label: { fontSize: child.variables.fontSize } } });
assert.equal(slots().root.paddingLeft, 10);
assert.equal(slots().label.fontSize, 14);
for (const value of [null, {}, [], NaN, Infinity, 1e100, 'red', { group: 'spacing', key: 'md' }]) {
  assert.throws(() => theme.define({ ...input, variables: { bad: value } }));
}
assert.throws(() => theme.ref('spacing', 'unknown'), TypeError);
assert.throws(() => theme.ref('variables', 'padding'), TypeError);
assert.throws(() => theme.ref('typography', 'body', 'fontFamily'), TypeError);
assert.throws(() => theme.ref('colors', 'accent', 'fontSize'), TypeError);
assert.throws(() => theme.derive(root, { variables: { padding: theme.ref('colors', 'accent') } }), TypeError);
assert.throws(() => theme.derive(root, { variables: { animate: 1 } }), TypeError);
assert.throws(() => theme.derive(root, { variables: { unknown: 1 } }), TypeError);
assert.throws(() => theme.define({ ...input, variables: { get bad() { throw Error('getter invoked'); } } }), TypeError);
assert.throws(() => theme.define({ ...input, variables: { [Symbol('bad')]: 1 } }), TypeError);
assert.throws(() => theme.define({ ...input, variables: Object.fromEntries(Array.from({ length: 257 }, (_, i) => [`v${i}`, i])) }), RangeError);
const hostileName = theme.define({ ...input, variables: { ['__proto__']: 1, constructor: true } });
assert.equal(hostileName.variables.__proto__, 1);
assert.equal(hostileName.variables.constructor, true);
assert.equal(theme.define(input).variables.padding, undefined);
console.log('theme variable fixtures passed');
