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
const { renderTracked } = await import(new URL('dependency_tracking.js', api));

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

// Nearest-parent and any-ancestor constraints are independent; specificity is
// additive and both paths use the same matcher in prepared and direct selection.
const structural = styleCascade.define([
  { when: {}, style: { padding: 1 } },
  { when: { ancestor: { classes: ['toolbar'] } }, style: { padding: 2 } },
  { when: { parent: { classes: ['toolbar'] } }, style: { padding: 3 } },
  { when: { parent: { classes: ['toolbar'] }, ancestor: { scope: 'dark' } }, style: { padding: 4 } },
  { when: { parent: { classes: ['toolbar'] }, ancestor: { scope: 'dark' }, states: { hovered: true } }, style: { padding: 5 } },
]);
const near = { classes: ['toolbar'], scopes: ['light'] };
const far = { classes: ['shell'], scopes: ['dark'] };
const nearOnly = { ancestors: [near] };
const nested = { ancestors: [near, far] };
const reversed = { ancestors: [far, near] };
const expectedPadding = (context, padding) => {
  assert.equal(structural(context)(node).style.paddingLeft, padding);
  const { states, ...fixedContext } = context;
  assert.equal(structural.prepare(fixedContext)(states)(node).style.paddingLeft, padding);
};
expectedPadding({}, 1);
expectedPadding(nearOnly, 3);
expectedPadding(nested, 4);
expectedPadding(reversed, 2);
expectedPadding({ ...nested, states: { hovered: true } }, 5);
expectedPadding({ ancestors: [{ classes: ['toolbar'], scopes: ['dark'] }] }, 4);
reject({ parent: { parent: {} } });
reject({ parent: { ancestor: {} } });
reject({ parent: null });

// Track values of token/ancestor slots, not merely the array length or outer
// reference. Use ordinary mutable input records as produced by the V8 decoder.
const trackedCascade = styleCascade.define([
  { when: { classes: ['action'], scope: 'dense', parent: { classes: ['toolbar'], states: { open: true } },
      ancestor: { scope: 'dark' } }, style: { padding: 15 } },
]);
const snapshot = { classes: ['action'], scopes: ['dense'], ancestors: [
  { classes: ['toolbar'], states: { open: true } }, { scopes: ['dark'] },
] };
const evaluate = context => renderTracked(ctx => trackedCascade(ctx.props.cascade)(node), { props: { cascade: context } });
const result = evaluate(snapshot);
assert.equal(result.tree.style.paddingLeft, 15);
for (const path of ['classes.0', 'scopes.0', 'ancestors.0', 'ancestors.0.classes.0', 'ancestors.0.states.open', 'ancestors.1.scopes.0']) {
  assert.ok(result.dependencies.some(([kind, segments]) => kind === 'value' && segments.join('.') === `props.cascade.${path}`), path);
}
snapshot.ancestors[0].classes[0] = 'other';
assert.equal(evaluate(snapshot).tree.style.paddingLeft, 100);
const preparedTracked = renderTracked(ctx => trackedCascade.prepare(ctx.props.cascade)()(node), { props: { cascade: snapshot } });
assert.ok(preparedTracked.dependencies.some(([kind, path]) => kind === 'value' && path.join('.') === 'props.cascade.ancestors.0.classes.0'));
let invoked = 0;
const getter = Object.defineProperty([], '0', { enumerable: true, get() { invoked++; return 'action'; } });
assert.throws(() => trackedCascade({ classes: getter }), TypeError);
assert.equal(invoked, 0);
const inconsistent = new Proxy(['action'], { get(target, key) { return key === '0' ? 'other' : Reflect.get(target, key); } });
assert.throws(() => trackedCascade({ classes: inconsistent }), TypeError);

// Type specificity is subordinate to class/state/scope terms even when all
// three structural contexts contribute types. Equal ranks retain source order.
const typed = styleCascade.define([
  { when: { classes: ['action'] }, style: { padding: 9 } },
  { when: { type: 'panel', parent: { type: 'row' }, ancestor: { type: 'column' } }, style: { padding: 4 } },
  { when: { type: 'panel' }, style: { padding: 2 } },
  { when: {}, style: { padding: 1 } },
  { when: { type: 'panel' }, style: { padding: 3 } },
]);
const typeContext = { type: 'panel', ancestors: [{ type: 'row' }, { type: 'column' }] };
const typedPadding = (ctx, padding, target = node) => {
  assert.equal(typed(ctx)(target).style.paddingLeft, padding);
  assert.equal(typed.prepare(ctx)()(target).style.paddingLeft, padding);
};
typedPadding({}, 1);
typedPadding({ type: 'panel' }, 3);
typedPadding(typeContext, 4);
typedPadding({ ...typeContext, classes: ['action'] }, 9);
typedPadding({ ...typeContext, ancestors: [{ type: 'column' }, { type: 'row' }] }, 3);
typedPadding({ ...typeContext, type: 'text' }, 1, ui.text('label'));
const typePrepared = typed.prepare(typeContext);
typeContext.ancestors[0].type = 'text';
assert.equal(typePrepared()(node).style.paddingLeft, 4);
assert.equal(typed(typeContext)(node).style.paddingLeft, 3);
for (const type of ['unknown', 'PANEL', null, 1]) {
  reject({ type }); reject({ parent: { type } }); reject({ ancestor: { type } });
  assert.throws(() => typed({ type }), TypeError);
  assert.throws(() => typed.prepare({ ancestors: [{ type }] }), TypeError);
}
const typeTracked = renderTracked(ctx => typed(ctx.props.cascade)(node), { props: { cascade: typeContext } });
for (const path of ['type', 'ancestors.0.type', 'ancestors.1.type']) {
  assert.ok(typeTracked.dependencies.some(([kind, segments]) => kind === 'value' && segments.join('.') === `props.cascade.${path}`), path);
}
const fixedTypeTracked = renderTracked(ctx => typed.prepare(ctx.props.cascade)()(node), { props: { cascade: typeContext } });
assert.ok(fixedTypeTracked.dependencies.some(([kind, segments]) => kind === 'value' && segments.join('.') === 'props.cascade.type'));

/* Size predicates share layout.adaptive's half-open binary32 intervals. */
const sizeRules = styleCascade.define([
  { when: {}, style: { padding: 1 } },
  { when: { size: { minWidth: 100, maxWidth: 200 } }, style: { padding: 2 } },
  { when: { parent: { size: { minWidth: 300 } } }, style: { padding: 3 } },
  { when: { ancestor: { scope: 'dark', size: { minHeight: 50 } } }, style: { padding: 4 } },
  { when: { classes: ['action'] }, style: { padding: 5 } },
]);
const size = (width, height = 0) => ({ width, height });
const pad = (ctx) => sizeRules(ctx)(node).style.paddingLeft;
assert.equal(pad({}), 1);
assert.equal(pad({ size: size(99) }), 1);
assert.equal(pad({ size: size(100) }), 2);
assert.equal(pad({ size: size(100 - 1e-8) }), 2);
assert.equal(pad({ size: size(200 - 1e-8) }), 1);
assert.equal(pad({ size: size(200) }), 1);
assert.equal(pad({ size: size(120), ancestors: [{ size: size(300) }] }), 3);
assert.equal(pad({ ancestors: [{}, { size: size(300) }] }), 1);
assert.equal(pad({ ancestors: [{ scopes: ['dark'] }, { size: size(300, 50) }] }), 1);
assert.equal(pad({ ancestors: [{ scopes: ['dark'], size: size(0, 50) }] }), 4);
assert.equal(pad({ size: size(120), classes: ['action'] }), 5);
const sizePrepared = sizeRules.prepare();
const selectedSize = sizePrepared({}, size(120));
assert.equal(sizePrepared({}, size(150)), selectedSize);
assert.throws(() => sizePrepared({}, size(NaN)), TypeError);
assert.equal(sizePrepared({}, size(150)), selectedSize);
assert.equal(sizePrepared()(node).style.paddingLeft, 1);
assert.equal(selectedSize(node).style.paddingLeft, 2);
assert.throws(() => sizeRules.prepare({ size: size(100) }), TypeError);
for (const bounds of [{}, { minWidth: 100, maxWidth: 100 + 1e-8 }, { minWidth: -1 }, { maxWidth: Infinity }, { minHeight: '5' }])
  reject({ size: bounds });
for (const observation of [{}, { width: 100 }, size(-Number.MIN_VALUE), size(0, Infinity), { width: 1, height: 2, extra: 3 }])
  assert.throws(() => sizeRules({ size: observation }), TypeError);
let sizeGetter = 0;
assert.throws(() => sizeRules({ size: { get width() { sizeGetter++; return 100; }, height: 0 } }), TypeError);
assert.equal(sizeGetter, 0);
const preparedParent = { ancestors: [{ size: size(300) }] };
const parentCaptured = sizeRules.prepare(preparedParent);
preparedParent.ancestors[0].size.width = 10;
assert.equal(parentCaptured()(node).style.paddingLeft, 3);
assert.equal(pad(preparedParent), 1);
const sizeTracked = renderTracked(ctx => sizeRules(ctx.props.cascade)(node), { props: { cascade: { size: size(100) } } });
for (const field of ['width', 'height'])
  assert.ok(sizeTracked.dependencies.some(([kind, segments]) => kind === 'value' && segments.join('.') === 'props.cascade.size.' + field));

// Theme-scoped rules resolve built-in references once at compilation while
// preserving the same specificity, prepared selection and canonical lowering.
const { theme } = await import(new URL('theme.js', api));
const roles = keys => Object.fromEntries(keys.split(' ').map(key => [key, '#ff102030']));
const density = height => ({ controlHeight: height, rowHeight: height, controlPaddingX: 4, controlGap: 3 });
const themeInput = {
  colors: roles('background surface raised field border muted text accent accentHover accentPress onAccent danger disabled control controlMuted disabledSurface selected focus'),
  spacing: { xs: 2, sm: 4, md: 8, lg: 12, xl: 16 }, radii: { sm: 2, md: 4, lg: 8, xl: 12 },
  typography: Object.fromEntries('display heading body action label identity numeric technical'.split(' ').map(role => [role, { fontSize: 12, lineHeight: 16 }])),
  densities: { compact: density(20), regular: density(28), comfortable: density(36) },
  interaction: { hoverAlpha: .2, pressAlpha: .3, disabledOpacity: .5, focusRingWidth: 1 },
};
const themeRoot = theme.define(themeInput);
const themeChild = theme.derive(themeRoot, { colors: { accent: '#ff445566' }, spacing: { md: 10, sm: 5 } });
const paddingRef = theme.ref('spacing', 'md'), accentRef = theme.ref('colors', 'accent');
const borderRef = theme.ref('colors', 'border'), gapRef = theme.ref('spacing', 'sm');
const themedRule = {
  when: { classes: ['action'], states: { selected: true } },
  style: { padding: paddingRef, backgroundColor: accentRef,
    boxShadow: { color: borderRef, blur: gapRef }, borderWidth: 1 },
};
const themed = styleCascade.define([
  { when: {}, style: { padding: 2, backgroundColor: theme.ref('colors', 'background') } },
  themedRule,
], { theme: themeChild });
const themedActive = themed({ classes: ['action'], states: { selected: true } })(node);
assert.equal(themedActive.style.paddingLeft, 10);
assert.equal(themedActive.style.backgroundColor, '#FF445566');
assert.equal(themedActive.style.boxShadow.blur, 5);
assert.equal(themedActive.style.boxShadow.color, '#FF102030');
assert.equal(themedActive.style.borderWidth, 1);
const themedBase = themed({ classes: ['action'], states: { selected: false } })(node);
assert.equal(themedBase.style.paddingLeft, 2);
assert.equal(themedBase.style.backgroundColor, '#FF102030');
const themedPrepared = themed.prepare({ classes: ['action'] });
assert.equal(themedPrepared({ selected: true })(node).style.paddingLeft, 10);
assert.equal(themedPrepared({ selected: false })(node).style.paddingLeft, 2);
const themedRoot = styleCascade.define([themedRule], { theme: themeRoot })({ classes: ['action'], states: { selected: true } })(node);
assert.equal(themedRoot.style.paddingLeft, 8);
assert.equal(themedRoot.style.boxShadow.blur, 4);
assert.equal(themedRule.style.padding, paddingRef);
assert.equal(themedRule.style.backgroundColor, accentRef);
assert.equal(themedRule.style.boxShadow.color, borderRef);
assert.equal(themedRule.style.boxShadow.blur, gapRef);
assert.throws(() => styleCascade.define([themedRule], { theme: {} }), TypeError);
assert.throws(() => styleCascade.define([themedRule], { theme: themeChild, extra: true }), TypeError);
assert.throws(() => styleCascade.define([themedRule], null), TypeError);
assert.throws(() => styleCascade.define([{ when: {}, style: themeChild }], { theme: themeChild }), TypeError);
let themedGetters = 0;
assert.throws(() => styleCascade.define([{ when: {}, style: { get padding() { themedGetters++; return 1; } } }], { theme: themeChild }), TypeError);
assert.equal(themedGetters, 0);
console.log('style cascade theme fixtures');
