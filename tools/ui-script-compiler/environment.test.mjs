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
const { environment: env } = await import(new URL('environment.js', api));
const { theme } = await import(new URL('theme.js', api));
const { ui } = await import(new URL('ui.js', api));
const { choice } = await import(new URL('choice.js', api));
const { renderTracked } = await import(new URL('dependency_tracking.js', api));
const k = env.keys;

assert.equal(env.read(env.root, k.locale), undefined);
assert.equal(env.read(env.root, k.safeArea), undefined);
assert.equal(env.read(env.root, k.theme), undefined);
assert.equal(env.read(env.root, k.direction), 'ltr');
assert.equal(env.read(env.root, k.contentScale), 1);
assert.equal(env.derive(env.root), env.root);
assert.equal(env.derive(env.root, env.bind(k.direction, 'ltr')), env.root);
let decodes = 0;
const decode = value => {
  decodes++;
  if (typeof value !== 'number' || !Number.isFinite(value)) throw new TypeError('Expected finite number.');
  return value;
};
const spacing = env.key('spacing', 8, decode), other = env.key('spacing', 2, decode);
const binding = env.bind(spacing, 12);
const parent = env.derive(env.root, binding, env.bind(k.locale, 'lv'), env.bind(k.disabled, true));
assert.equal(decodes, 3);
assert.equal(env.read(parent, spacing), 12);
assert.equal(env.read(parent, other), 2);
assert.equal(env.read(env.root, spacing), 8);
assert.equal(decodes, 3);
const child = env.derive(parent, env.reset(spacing), env.bind(k.direction, 'rtl'), env.bind(k.disabled, false));
assert.equal(env.read(child, spacing), 8);
assert.equal(env.read(child, k.locale), 'lv');
assert.equal(env.read(child, k.direction), 'rtl');
assert.equal(env.read(child, k.disabled), true);
assert.equal(env.derive(child, env.reset(k.disabled)), child);
assert.equal(env.read(parent, spacing), 12);
assert.equal(env.read(parent, k.direction), 'ltr');
const readonly = env.derive(child, env.bind(k.readOnly, true), env.bind(k.reducedMotion, true));
assert.deepEqual(env.control(readonly, { disabled: false, readOnly: false, reducedMotion: false }),
  { disabled: true, readOnly: true, reducedMotion: true });
assert.deepEqual(env.control(env.root, { readOnly: true }), { disabled: false, readOnly: true, reducedMotion: false });
assert.throws(() => env.control(child, { disabled: 'yes' }), TypeError);
assert.throws(() => env.control(child, { blocked: true }), TypeError);
assert.throws(() => env.derive(parent, binding, env.reset(spacing)), TypeError);
assert.throws(() => env.read({}, spacing), TypeError);
assert.throws(() => env.read(parent, {}), TypeError);
assert.throws(() => env.derive(parent, {}), TypeError);
assert.throws(() => env.bind(k.direction, 'auto'), TypeError);
for (const n of [0, -1, NaN, Infinity, Number.MIN_VALUE, 1e40]) assert.throws(() => env.bind(k.contentScale, n), TypeError);
assert.equal(env.read(env.derive(parent, env.bind(k.contentScale, 1.2)), k.contentScale), Math.fround(1.2));
assert.throws(() => env.bind(k.theme, {}), TypeError);
const insets = { left: 1, top: 2, right: 3, bottom: 4 };
const safe = env.derive(parent, env.bind(k.safeArea, insets));
insets.left = 9;
assert.equal(env.read(safe, k.safeArea).left, 1);
assert(Object.isFrozen(env.read(safe, k.safeArea)));
assert.equal(env.read(env.derive(safe, env.reset(k.safeArea)), k.safeArea), undefined);
let getterCalls = 0;
assert.throws(() => env.bind(k.safeArea, { get left() { getterCalls++; return 0; }, top: 0, right: 0, bottom: 0 }), TypeError);
assert.equal(getterCalls, 0);
assert.throws(() => env.bind(k.safeArea, { ...insets, top: -Number.MIN_VALUE }), TypeError);
assert.throws(() => env.provide(parent, new Array(1), () => null), TypeError);
assert.throws(() => env.provide(parent, [env.reset(spacing)], () => { throw Error('composition failure'); }), /composition failure/);
assert.equal(env.read(parent, spacing), 12);
assert.equal(env.provide(parent, [env.reset(spacing)], scoped => env.provide(scoped, [binding], nested => env.read(nested, spacing))), 12);
assert.equal(env.read(parent, spacing), 12);
const makeKeys = count => Array.from({ length: count }, (_, i) => env.key('k' + i, 0, decode));
const many = makeKeys(257).map(key => env.bind(key, 1));
assert.throws(() => env.derive(env.root, ...many.slice(0, 129)), RangeError);
const full = env.derive(env.derive(env.root, ...many.slice(0, 128)), ...many.slice(128, 256));
assert.throws(() => env.derive(full, many[256]), RangeError);

const map = (names, value) => Object.fromEntries(names.split(' ').map(name => [name, value]));
const palette = theme.define({
  colors: map('background surface raised field border muted text accent accentHover accentPress onAccent danger disabled control controlMuted disabledSurface selected focus', '#ff123456'),
  spacing: map('xs sm md lg xl', 4), radii: map('sm md lg xl', 4),
  typography: map('display heading body action label identity numeric technical', { fontSize: 12, lineHeight: 16 }),
  densities: map('compact regular comfortable', { controlHeight: 20, rowHeight: 24, controlPaddingX: 4, controlGap: 4 }),
  interaction: { hoverAlpha: .2, pressAlpha: .3, disabledOpacity: .5, focusRingWidth: 1 },
});
const themed = env.derive(env.root, env.bind(k.theme, palette));
assert.equal(env.read(themed, k.theme), palette);
const compact = theme.derive(palette, {}, 'compact');
assert.equal(env.read(env.derive(themed, env.bind(k.theme, compact)), k.theme), compact);
assert.equal(env.read(themed, k.theme).density, 'regular');
const Choice = choice.define('environment:choice', 'single', { present: props => ({ children: ui.text(props.item.id) }) });
const items = [{ id: 'a', onClick: 'choose-a' }];
const make = scope => Choice({ key: 'settings', items, selected: 'a', ...env.control(scope) });
const active = make(env.root), blocked = make(readonly);
assert.equal(active.key, blocked.key);
assert.equal(active.children[0].key, blocked.children[0].key);
assert.equal(blocked.children[0].props.disabled, true);
assert.equal(blocked.children[0].props.stateValues.selected, true);
assert.equal(blocked.children[0].events.click, active.children[0].events.click);
const tracked = renderTracked(ctx => env.provide(env.root, [env.bind(k.safeArea, ctx.props.insets)], scope =>
  ui.panel({ key: 'hud', style: { paddingLeft: env.read(scope, k.safeArea).left } })),
  { props: { insets: { left: 6, top: 0, right: 0, bottom: 0 } } });
assert.equal(tracked.tree.style.paddingLeft, 6);
for (const edge of ['left', 'top', 'right', 'bottom']) {
  assert.ok(tracked.dependencies.some(([kind, path]) => kind === 'value' && path.join('.') === 'props.insets.' + edge));
}
