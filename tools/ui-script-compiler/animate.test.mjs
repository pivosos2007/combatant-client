/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import { animate } from '../../src/main/resources/assets/combatant/ui/api/animate.js';

const eq = (a, b, m) => assert.equal(a, b, m);
const bad = (fn, T, m) => assert.throws(fn, T, m);

assert.ok(Object.isFrozen(animate));
assert.ok(Object.isFrozen(animate.properties));
for (const name of ['runtimeOpacity', 'paintTranslateX', 'paintTranslateY', 'paintScale', 'phase']) {
  assert.ok(animate.properties.includes(name), name);
}

const tween = animate.tween('runtimeOpacity', 0, 1, { durationMs: 200, delayMs: 50, easing: [0.23, 1, 0.32, 1] });
assert.ok(Object.isFrozen(tween));
eq(tween.kind, 'tween');
eq(tween.property, 'runtimeOpacity');
eq(tween.from, 0);
eq(tween.to, 1);
eq(tween.durationMs, 200);
eq(tween.delayMs, 50);
eq(tween.easing.kind, 'bezier');
eq(tween.easing.x1, 0.23);
eq(tween.iterations, 1);
eq(tween.direction, 'normal');
eq(tween.fill, 'both');

const loop = animate.loop('phase', 0, 1, 6000);
eq(loop.iterations, 'infinite');
eq(loop.easing, 'LINEAR');
eq(loop.durationMs, 6000);
bad(() => animate.loop('phase', 0, 1, 0), RangeError, 'zero loop duration');

const spring = animate.spring('paintTranslateY', 12, 0, { stiffness: 100, damping: 12 });
eq(spring.kind, 'spring');
eq(spring.stiffness, 100);
const sampledSpring = animate.spring('paintTranslateY', 12, 0, { durationMs: 480, bounce: 0.14 });
assert.ok(sampledSpring.stiffness > 0 && sampledSpring.damping > 0 && sampledSpring.mass === 1);

const keys = animate.keyframes('paintScale', [
  { atMs: 0, value: 0, easing: 'ease-out' },
  { atMs: 300, value: 1.1 },
], { delayMs: 20 });
eq(keys.kind, 'keyframes');
eq(keys.durationMs, 300);
eq(keys.delayMs, 20);
eq(keys.easing, 'LINEAR');
eq(keys.keys[0].easing, 'OUT_CUBIC');

const plan = animate.plan({ id: 'label:Hi', mount: [tween, spring], loop: [loop] });
assert.ok(Object.isFrozen(plan));
assert.ok(Object.isFrozen(plan.mount));
assert.ok(Object.isFrozen(plan.loop));
eq(plan.id, 'label:Hi');
bad(() => animate.plan({}), TypeError, 'empty plan');
bad(() => animate.plan({ mount: [loop] }), RangeError, 'loop declared as mount');
bad(() => animate.plan({ loop: [tween] }), RangeError, 'finite tween declared as loop');
bad(() => animate.plan({ mount: [{ kind: 'tween' }] }), TypeError, 'raw track rejected');
bad(() => animate.tween('unknown', 0, 1, { durationMs: 1 }), RangeError, 'unknown property');
bad(() => animate.tween('runtimeOpacity', 0, NaN, { durationMs: 1 }), TypeError, 'nonfinite endpoint');
bad(() => animate.tween('runtimeOpacity', 0, 1, { durationMs: -1 }), RangeError, 'negative duration');
bad(() => animate.tween('runtimeOpacity', 0, 1, { durationMs: 1, easing: [0, 0, 2, 1] }), RangeError, 'bezier range');
bad(() => animate.tween('runtimeOpacity', 0, 1, { durationMs: 1, extra: 1 }), TypeError, 'unknown option');
bad(() => animate.keyframes('paintScale', [{ atMs: 1, value: 0 }, { atMs: 2, value: 1 }]), RangeError, 'keys start at zero');
bad(() => animate.keyframes('paintScale', [{ atMs: 0, value: 0 }, { atMs: 0, value: 1 }]), RangeError, 'keys increase');
bad(() => animate.spring('paintScale', 0, 1, { stiffness: 0 }), RangeError, 'positive stiffness');
bad(() => animate.spring('paintScale', 0, 1, { bounce: 2 }), RangeError, 'bounce range');
bad(() => animate.spring('paintScale', 0, 1, { stiffness: 1, durationMs: 100 }), TypeError, 'mixed spring params');

assert.deepEqual(animate.glyphs('A😀').map(item => item.char), ['A', '😀']);
assert.ok(Object.isFrozen(animate.glyphs('A')));
bad(() => animate.glyphs(3), TypeError, 'glyphs string required');

console.log('Animate API: ok');
