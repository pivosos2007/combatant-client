/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import { stageUiOverlay } from './stage-ui-overlay.mjs';

const stage = stageUiOverlay('combatant-depth-stack-');
globalThis.__combatant_ui_contract = stage.contract;
globalThis.__combatant_ui_validation = process.argv.includes('--strict');
let checks = 0;
const ok = (condition, message) => { assert.ok(condition, message); checks++; };
const eq = (actual, expected, message) => { assert.equal(actual, expected, message); checks++; };
const near = (actual, expected, message) => {
  assert.ok(Math.abs(actual - expected) < 1e-6, `${message}: ${actual} != ${expected}`);
  checks++;
};
const bad = (fn, ErrorType, message) => {
  assert.throws(fn, error => error instanceof ErrorType, message);
  checks++;
};
function find(node, key, out = []) {
  if (!node || typeof node !== 'object') return out;
  if (node.key === key) out.push(node);
  for (const child of node.children ?? []) find(child, key, out);
  return out;
}
function child(node, key) {
  const matches = find(node, key);
  eq(matches.length, 1, `unique child ${key}`);
  return matches[0];
}

try {
  const { ui } = await import(new URL('ui.js', stage.api));
  globalThis.ui = ui;
  const { depthStack } = await import(new URL('depth-stack.js', stage.api));

  eq(depthStack.itemKey('toasts', 'card'), 'toasts:item:card', 'wrapper key grammar');
  bad(() => depthStack.itemKey(' ', 'card'), TypeError, 'blank stack key rejected');
  bad(() => depthStack.itemKey('toasts', ''), TypeError, 'blank child key rejected');

  const first = ui.panel({ key: 'a', style: { height: 80 }, children: [] });
  const second = ui.panel({ key: 'b', style: { height: 96 }, children: [] });
  const stack = depthStack.create({
    key: 'toaster', style: { position: 'absolute', right: 24, bottom: 24, width: 320 },
    gap: 12, peek: 12, children: [first, { node: second, progress: 0 }],
  });
  eq(stack.type, 'stack', 'native stack node');
  eq(stack.props.depthStack, true, 'depth layout marker');
  eq(stack.props.depthGap, 12, 'gap prop');
  eq(stack.props.depthPeek, 12, 'peek prop');
  eq(stack.props.depthCornerRadius, 0, 'default corner radius guard');
  eq(stack.props.depthDurationMs, 400, 'default duration');
  eq(stack.props.depthEasing, 'ease-in-out-cubic', 'default easing');
  eq(stack.props.stateValues.depthExpanded, 0, 'collapsed default target');
  eq(stack.props.stateMotions.depthExpanded.durationMs, 400, 'expansion retained motion');
  eq(stack.props.pointerEvents, 'none', 'passive container');
  eq(stack.props.interactive, false, 'container does not capture input');
  eq(stack.style.position, 'absolute', 'style preserved');
  eq(stack.children.length, 2, 'wrapped children');
  const wrapA = child(stack, 'toaster:item:a');
  const wrapB = child(stack, 'toaster:item:b');
  eq(wrapA.type, 'panel', 'item wrapper panel');
  eq(wrapA.style.clip, undefined, 'item wrapper never clips');
  eq(wrapA.style.layerClip, undefined, 'item wrapper never layer-clips');
  eq(wrapA.style.overflow, undefined, 'item wrapper overflow visible');
  eq(wrapA.style.position, 'relative', 'item wrapper positioned');
  eq(wrapA.style.width, 'fill', 'item wrapper stretches');
  eq(wrapA.style.layer, true, 'item wrapper is a retained layer');
  eq(wrapA.style.zIndex, 0, 'back layer z-order');
  eq(wrapA.style.scale, 0.5, 'layer scale floor');
  eq(wrapA.style.transformOriginX, 'center', 'layer scale origin x');
  eq(wrapA.style.transformOriginY, 'top', 'layer scale origin y');
  eq(wrapA.props.scaleTo, 1, 'expanded layer scale target');
  eq(wrapA.props.scaleSignal, 'depthScale', 'layer scale signal');
  eq(wrapA.props.interactive, false, 'wrapper passive');
  eq(wrapA.props.pointerEvents, 'none', 'wrapper pointer events none');
  eq(wrapA.props.disabled, true, 'collapsed back layer blocks hidden child input');
  eq(wrapB.props.disabled, false, 'front layer stays interactive');
  eq(wrapB.style.layer, true, 'front item wrapper is a retained layer');
  eq(wrapB.style.zIndex, 1, 'front layer z-order');
  eq(wrapB.style.scale, 0.5, 'front layer uses same transform floor');
  eq(wrapA.props.stateValues.depthProgress, 1, 'default item progress');
  near(wrapA.props.stateValues.depthScale, 0.92, 'back layer collapsed depth signal');
  near(wrapB.props.stateValues.depthScale, 1, 'front layer full depth signal');
  eq(wrapA.props.stateMotions.depthProgress.durationMs, 400, 'item retained motion');
  eq(wrapA.props.stateMotions.depthScale.durationMs, 400, 'item depth scale motion');
  eq(wrapA.props.opacityReactive.base, 0, 'wrapper opacity base');
  eq(wrapA.props.opacityReactive.terms.depthProgress, 1, 'wrapper opacity term');
  eq(wrapA.children.length, 1, 'wrapper keeps one direct card child');
  eq(wrapA.children[0].key, 'a', 'child preserved');
  eq(wrapB.props.stateValues.depthProgress, 0, 'descriptor progress preserved');
  eq(child(wrapB, 'b').style.height, 96, 'nested content preserved');

  const three = depthStack.create({
    key: 'triple', gap: 12, peek: 44, cornerRadius: 16,
    children: [first, second, ui.panel({ key: 'c', style: { height: 72 }, children: [] })],
  });
  const tripleBack = child(three, 'triple:item:a');
  const tripleMiddle = child(three, 'triple:item:b');
  const tripleFront = child(three, 'triple:item:c');
  eq(tripleBack.style.zIndex, 0, 'triple back z-order');
  eq(tripleMiddle.style.zIndex, 1, 'triple middle z-order');
  eq(tripleFront.style.zIndex, 2, 'triple front z-order');
  near(tripleBack.props.stateValues.depthScale, 0.84, 'triple back depth signal');
  near(tripleMiddle.props.stateValues.depthScale, 0.92, 'triple middle depth signal');
  near(tripleFront.props.stateValues.depthScale, 1, 'triple front depth signal');
  eq(tripleFront.props.disabled, false, 'triple front interactive');

  const expanded = depthStack.create({
    key: 'toaster', gap: 8, peek: 4, cornerRadius: 16, expanded: true, durationMs: 220, easing: 'linear',
    children: [{ node: first, progress: 0.5 }],
  });
  eq(expanded.props.depthGap, 8, 'custom gap');
  eq(expanded.props.depthPeek, 4, 'custom peek');
  eq(expanded.props.depthCornerRadius, 16, 'custom corner radius guard');
  eq(expanded.props.depthDurationMs, 220, 'custom duration');
  eq(expanded.props.depthEasing, 'linear', 'custom easing');
  eq(expanded.props.stateValues.depthExpanded, 1, 'expanded boolean normalized');
  eq(expanded.props.stateMotions.depthExpanded.easing, 'linear', 'expanded motion easing');
  eq(child(expanded, 'toaster:item:a').props.stateValues.depthProgress, 0.5, 'fractional progress');
  near(child(expanded, 'toaster:item:a').props.stateValues.depthScale, 1, 'expanded depth scale target');
  eq(child(expanded, 'toaster:item:a').props.disabled, false, 'expanded back layer accepts input');
  const expandedPair = depthStack.create({
    key: 'pair', expanded: true,
    children: [first, second],
  });
  near(child(expandedPair, 'pair:item:a').props.stateValues.depthScale, 1,
    'expanded back layer reaches full depth scale signal');
  const partial = depthStack.create({ key: 'partial', expanded: 0.5, children: [first, second] });
  near(child(partial, 'partial:item:a').props.stateValues.depthScale, 0.96,
    'fractional expansion blends depth scale target');
  eq(child(expanded, 'toaster:item:a').children[0].key, 'a', 'expanded child preserved');
  const fractional = depthStack.create({ key: 'stack', expanded: 0.25, children: [] });
  eq(fractional.props.stateValues.depthExpanded, 0.25, 'fractional expanded target');
  const empty = depthStack.create({ key: 'empty' });
  eq(empty.children.length, 0, 'empty stack allowed');
  eq(empty.props.depthGap, 12, 'default gap');

  bad(() => depthStack.create(null), TypeError, 'props record required');
  bad(() => depthStack.create({ key: ' ' }), TypeError, 'key required');
  bad(() => depthStack.create({ key: 'x', gap: -1 }), TypeError, 'negative gap rejected');
  bad(() => depthStack.create({ key: 'x', gap: NaN }), TypeError, 'nonfinite gap rejected');
  bad(() => depthStack.create({ key: 'x', peek: Infinity }), TypeError, 'nonfinite peek rejected');
  bad(() => depthStack.create({ key: 'x', cornerRadius: -1 }), TypeError, 'negative corner radius rejected');
  bad(() => depthStack.create({ key: 'x', expanded: 'yes' }), TypeError, 'expanded boolean/number required');
  bad(() => depthStack.create({ key: 'x', expanded: 1.1 }), TypeError, 'expanded out of range');
  bad(() => depthStack.create({ key: 'x', durationMs: 1.5 }), TypeError, 'integral duration required');
  bad(() => depthStack.create({ key: 'x', easing: 'bogus' }), TypeError, 'unknown easing rejected');
  bad(() => depthStack.create({ key: 'x', children: [first, first] }), TypeError, 'duplicate item keys rejected');
  bad(() => depthStack.create({ key: 'x', children: [{ node: { type: 'panel' }, progress: 1 }] }),
      TypeError, 'normalized node with key required');
  bad(() => depthStack.create({ key: 'x', children: [{ node: first, progress: 2 }] }),
      TypeError, 'progress out of range rejected');
  bad(() => depthStack.create({ key: 'x', children: [{ node: first, extra: true }] }),
      TypeError, 'unknown descriptor field rejected');
  bad(() => depthStack.create({ key: 'x', bogus: 1 }), TypeError, 'unknown container field rejected');
  const many = Array.from({ length: 65 }, (_, i) => ui.panel({ key: `p${i}`, children: [] }));
  bad(() => depthStack.create({ key: 'x', children: many }), RangeError, 'bounded item list');
  const source = await (await import('node:fs/promises')).readFile(
    new URL('depth-stack.js', stage.api), 'utf8');
  ok(!/\bsetTimeout\b|\bsetInterval\b|requestAnimationFrame/.test(source), 'no script timers');
} finally {
  stage.dispose();
}
console.log(`Depth stack API: ${checks} checks (${process.argv.includes('--strict') ? 'strict' : 'release'})`);
