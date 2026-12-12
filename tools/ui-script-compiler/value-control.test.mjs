/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const api = new URL('../../src/main/resources/assets/combatant/ui/api/', import.meta.url);
globalThis.__combatant_ui_contract = JSON.parse(readFileSync(new URL('ui.contract.json', api), 'utf8'));
globalThis.__combatant_ui_validation = process.argv.includes('--strict');
const { ui } = await import(new URL('ui.js', api));
const { stepper } = await import(new URL('stepper.js', api));

let checks = 0;
function eq(actual, expected) { assert.equal(actual, expected); checks++; }
function passive(node) {
  eq(node.props.interactive, false);
  eq(node.props.pointerEvents, 'none');
  eq(Object.keys(node.events).length, 0);
  for (const child of node.children) passive(child);
}

// Exhaust the finite flag space against the same node contract as UiStepper.render.
for (const arrangement of ['inline', 'stacked']) {
  const Stepper = stepper.define('Numeric', {
    arrangement,
    presentValue: props => ui.text({text: props.prefix + String(props.value)}),
    presentStep: props => ({children: ui.text({text: props.direction})}),
  });
  for (const value of [null, 7.5]) {
    for (let bits = 0; bits < 32; bits++) {
      const disabled = !!(bits & 1), readOnly = !!(bits & 2), reducedMotion = !!(bits & 4);
      const canIncrement = !!(bits & 8), canDecrement = !!(bits & 16);
      const root = Stepper({key: '界😀', value, disabled, readOnly, reducedMotion, canIncrement, canDecrement,
        onIncrement: '@mounted.1.inc:7', onDecrement: '@mounted.1.dec:7', prefix: 'v='});
      eq(root.type, 'row');
      eq(root.key, '@component:7:Numeric:3:界😀:');
      eq(root.props.interactive, false);
      eq(root.props.pointerEvents, 'none');
      eq(Object.keys(root.events).length, 0);
      let inc, dec, display;
      if (arrangement === 'inline') {
        eq(root.children.length, 3);
        [dec, display, inc] = root.children;
      } else {
        eq(root.children.length, 2);
        display = root.children[0];
        const group = root.children[1];
        eq(group.type, 'column');
        eq(group.key, 'steps');
        eq(group.props.interactive, false);
        eq(group.props.pointerEvents, 'none');
        eq(Object.keys(group.events).length, 0);
        eq(group.children.length, 2);
        [inc, dec] = group.children;
      }
      eq(display.props.text, 'v=' + String(value));
      passive(display);
      for (const [button, key, action, blocked] of [
        [inc, 'increment', '@mounted.1.inc:7', disabled || readOnly || !canIncrement],
        [dec, 'decrement', '@mounted.1.dec:7', disabled || readOnly || !canDecrement],
      ]) {
        eq(button.type, 'button');
        eq(button.key, '@component:21:@stepper:step:Numeric:9:' + key + ':');
        eq(button.events.click, action);
        eq(Object.keys(button.events).filter(k => button.events[k] != null).length, 1);
        eq(button.props.interactive, true);
        eq(button.props.disabled, blocked);
        eq(button.props.stateValues.disabled, blocked);
        eq(Object.keys(button.props.stateValues).length, 1);
        for (const child of button.children) passive(child);
        if (reducedMotion) {
          for (const signal of ['hover', 'press', 'focus', 'focusVisible', 'disabled']) {
            eq(button.props.stateMotions[signal].durationMs, 0);
          }
        }
      }
    }
  }
}
console.log(`Value control contract: ${checks} assertions`);
