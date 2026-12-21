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

// A theme owns immutable timing values, not the node's state or native playback.
// A child with an equal normalized replacement must not invalidate scope-based recipes.
const { interaction } = await import(new URL('interaction.js', api));
const authoredMotions = { quick: 120, settle: { durationMs: 260, easing: 'ease-out-back' }, instant: -0 };
const motionScope = theme.define({ ...input, variables: aliases, motions: authoredMotions });
assert.deepEqual({ ...motionScope.motions }, {
  quick: { durationMs: 120, easing: 'ease-out-cubic' },
  settle: { durationMs: 260, easing: 'ease-out-back' },
  instant: { durationMs: 0, easing: 'ease-out-cubic' },
});
assert.ok(Object.isFrozen(motionScope.motions));
assert.equal(Object.getPrototypeOf(motionScope.motions), null);
assert.ok(Object.values(motionScope.motions).every(Object.isFrozen));
assert.equal(theme.derive(motionScope), motionScope);
assert.equal(theme.derive(motionScope, { motions: { quick: { durationMs: 120 }, instant: 0, settle: undefined } }), motionScope);
assert.equal(theme.derive(motionScope, {}, 'compact').motions, motionScope.motions);
const faster = theme.derive(motionScope, { motions: { quick: { durationMs: 75, easing: 'linear' } } });
assert.notEqual(faster, motionScope);
assert.equal(faster.motions.settle, motionScope.motions.settle);
assert.equal(faster.variables, motionScope.variables);
assert.deepEqual(faster.motions.quick, { durationMs: 75, easing: 'linear' });
assert.equal(motionScope.motions.quick.durationMs, 120);
assert.equal(theme.derive(faster, { motions: { quick: 75 } }).motions.quick.easing, 'ease-out-cubic');
authoredMotions.quick = 1;
authoredMotions.settle.durationMs = 1;
assert.equal(motionScope.motions.quick.durationMs, 120);
assert.equal(motionScope.motions.settle.durationMs, 260);

// Token values feed the existing retained interaction compiler; reduced-motion
// policy still zeroes native and custom channels without changing the theme.
const timing = interaction.motionProfile({ motions: { hover: faster.motions.quick, selected: faster.motions.settle },
  signals: ['disabled', 'selected'] });
const state = Object.freeze({ disabled: false, selected: true });
const motionNode = ui.button({ key: 'timed', onClick: 'activate', disabled: false, stateValues: state });
const normal = ui.modify(motionNode, timing());
assert.deepEqual(normal.props.stateMotions.hover, faster.motions.quick);
assert.deepEqual(normal.props.stateMotions.selected, faster.motions.settle);
assert.equal(normal.props.stateValues, motionNode.props.stateValues);
assert.equal(normal.events.click, 'activate');
assert.equal(normal.key, motionNode.key);
const reduced = ui.modify(motionNode, timing(true));
for (const name of ['hover', 'press', 'focus', 'focusVisible', 'selected', 'disabled']) {
  assert.equal(reduced.props.stateMotions[name].durationMs, 0);
}
assert.equal(faster.motions.quick.durationMs, 75);
assert.equal(timing(), timing(false));
assert.equal(timing(true), timing(true));
assert.equal(ui.modify(normal, timing()), normal);
assert.throws(() => ui.modify(normal, timing(true)), TypeError);

for (const invalid of [-1, 0.5, 2 ** 24 + 1, NaN, Infinity, null, undefined,
  { easing: 'linear' }, { durationMs: 12, easing: 'spring' }, { durationMs: 12, extra: true },
  { durationMs: 12, [Symbol('extra')]: true }, Object.defineProperty({ durationMs: 12 }, 'easing', { value: 'linear' })]) {
  assert.throws(() => theme.define({ ...input, motions: { quick: invalid } }), TypeError);
}
assert.equal(theme.define({ ...input, motions: { last: 2 ** 24 } }).motions.last.durationMs, 2 ** 24);
assert.throws(() => theme.derive(motionScope, { motions: { unknown: 12 } }), TypeError);
assert.throws(() => theme.derive(theme.define(input), { motions: { quick: 12 } }), TypeError);
assert.throws(() => theme.derive(motionScope, { motions: { quick: null } }), TypeError);
assert.throws(() => theme.define({ ...input, motions: Object.fromEntries(Array.from({ length: 257 }, (_, i) => [`m${i}`, 0])) }), RangeError);
let reads = 0;
const motionAccessor = { get durationMs() { reads++; return 20; } };
assert.throws(() => theme.define({ ...input, motions: { quick: motionAccessor } }), TypeError);
assert.throws(() => interaction.motionProfile({ motions: { hover: motionAccessor } }), TypeError);
assert.throws(() => theme.define({ ...input, motions: { get quick() { reads++; return 20; } } }), TypeError);
assert.equal(reads, 0);
const specialMotions = theme.define({ ...input, motions: { ['__proto__']: 0, constructor: 12 } });
assert.equal(specialMotions.motions.__proto__.durationMs, 0);
assert.equal(specialMotions.motions.constructor.durationMs, 12);
assert.equal(Object.getPrototypeOf(specialMotions.motions), null);
assert.equal(Object.keys(theme.define(input).motions).length, 0);

// Built-in references resolve recursively into frozen style/descriptor values
// without mutating the authored layers or consulting a native resource.
const resolved = theme.resolve(child, {
  padding: theme.ref('spacing', 'md'), color: theme.ref('colors', 'accent'),
  fontSize: theme.ref('typography', 'body', 'fontSize'), height: theme.ref('metrics', 'controlHeight'),
  radius: theme.ref('radii', 'md'), opacity: theme.ref('interaction', 'disabledOpacity'),
  shadow: { color: theme.ref('colors', 'border'), blur: 4 },
  nested: [theme.ref('spacing', 'sm'), { value: theme.ref('colors', 'text') }],
  literal: [1, true, null, 'plain', undefined],
});
assert.deepEqual(resolved, {
  padding: 10, color: color.normalize('#ff445566'), fontSize: 14, height: 20,
  radius: 4, opacity: .5, shadow: { color: color.normalize('#ff102030'), blur: 4 },
  nested: [4, { value: color.normalize('#ff102030') }], literal: [1, true, null, 'plain', undefined],
});
assert.ok(Object.isFrozen(resolved) && Object.isFrozen(resolved.shadow) &&
  Object.isFrozen(resolved.nested) && Object.isFrozen(resolved.nested[1]));
assert.equal(resolved.literal[1], true);
assert.throws(() => { resolved.nested[1].value = '#000000'; });
assert.throws(() => theme.ref('colors', 'missing'), TypeError);
const authoredPadding = theme.ref('spacing', 'md');
const authoredResolve = { padding: authoredPadding, nested: { color: theme.ref('colors', 'accent') } };
assert.equal(theme.resolve(child, authoredResolve).padding, 10);
assert.equal(authoredResolve.padding, authoredPadding);
assert.equal(theme.resolve(child, null), null);
assert.equal(theme.resolve(child, undefined), undefined);
assert.equal(theme.resolve(child, 5), 5);
assert.equal(theme.resolve(child, 'text'), 'text');
assert.throws(() => theme.resolve({}, {}), TypeError);
assert.throws(() => theme.resolve(child, new Date()), TypeError);
assert.throws(() => theme.resolve(child, () => 1), TypeError);
let resolveGetterReads = 0;
assert.throws(() => theme.resolve(child, { get value() { resolveGetterReads++; return 1; } }), TypeError);
assert.equal(resolveGetterReads, 0);
const sparseResolve = new Array(1);
assert.throws(() => theme.resolve(child, sparseResolve), TypeError);
const cyclicResolve = { value: 1 };
cyclicResolve.self = cyclicResolve;
assert.throws(() => theme.resolve(child, cyclicResolve), TypeError);
let deepResolve = { pad: theme.ref('spacing', 'md') };
for (let i = 0; i < 64; i++) deepResolve = { next: deepResolve };
assert.throws(() => theme.resolve(child, deepResolve), RangeError);
const protoResolve = theme.resolve(child, { ['__proto__']: theme.ref('colors', 'accent') });
assert.equal(Object.getPrototypeOf(protoResolve), Object.prototype);
assert.equal(Object.getOwnPropertyDescriptor(protoResolve, '__proto__').value, color.normalize('#ff445566'));
console.log('theme resolve fixtures passed');
