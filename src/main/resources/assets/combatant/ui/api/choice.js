/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui } from './ui.js';
import { control } from './control.js';
import { collection } from './collection.js';
import { layout } from './layout.js';

const ROW = layout.flow({ direction: 'row' });
const COLUMN = layout.flow({ direction: 'column' });
const EMPTY_SELECTION = new Set();

function flag(value, name) {
  if (typeof value !== 'boolean') throw new TypeError(`${name} must be boolean.`);
  return value;
}

function selection(value, multiple) {
  if (!multiple) {
    if (value !== null && !collection.isKey(value)) throw new TypeError('Single choice requires a key or null.');
    return value;
  }
  if (!Array.isArray(value)) throw new TypeError('Multiple choice requires an array of keys.');
  if (!value.length) return EMPTY_SELECTION;
  const keys = new Set();
  for (const key of value) {
    if (!collection.isKey(key)) throw new TypeError('Invalid selected key.');
    if (keys.has(key)) throw new TypeError('Duplicate selected key.');
    keys.add(key);
  }
  return keys;
}

/**
 * Defines a controlled, eager choice group. Each option has its own registered native
 * activation action; the caller owns selection, including keys outside the visible items.
 */
function compileOptions(id, mode, definition) {
  if (typeof id !== 'string' || !id.trim()) throw new TypeError('Choice ID must be nonblank.');
  if (mode !== 'single' && mode !== 'multiple') throw new TypeError('Unknown choice mode.');
  if (!definition || typeof definition !== 'object' || Array.isArray(definition)) {
    throw new TypeError('Choice definition must be an object.');
  }
  for (const key of Object.keys(definition)) {
    if (key !== 'present' && key !== 'motions') throw new TypeError(`Unknown choice definition field: ${key}`);
  }
  const multiple = mode === 'multiple';
  const Option = control.defineButton('@choice:option:' + id, multiple ? 'toggle' : 'radio', {
    present: definition.present, motions: definition.motions,
  });
  function keyOf(item) {
    if (!item || typeof item !== 'object' || Array.isArray(item)) throw new TypeError('Invalid choice item.');
    return item.id;
  }
  function render(item, key, context) {
    const optionDisabled = item.disabled;
    const disabled = optionDisabled === undefined ? false : flag(optionDisabled, 'Option disabled');
    return Option({ item, onClick: item.onClick, onSecondaryClick: item.onSecondaryClick,
      onAuxiliaryClick: item.onAuxiliaryClick, disabled: context.disabled || disabled,
      selected: multiple ? context.selected.has(key) : context.selected === key,
      reducedMotion: context.reducedMotion });
  }
  return { multiple, keyOf, render };
}

function define(id, mode, definition) {
  const { multiple, keyOf, render } = compileOptions(id, mode, definition);
  const options = collection.keyed('@choice:items:' + id, keyOf, render);
  return ui.component(id, { disabled: false, reducedMotion: false, direction: 'column' }, (props, scope) => {
    if (!Array.isArray(props.items)) throw new TypeError('Choice items must be an array.');
    if (scope.children.length || Object.keys(scope.slots).length) throw new TypeError('Choice children come from items.');
    const disabled = flag(props.disabled, 'Choice disabled');
    const reducedMotion = flag(props.reducedMotion, 'Choice reducedMotion');
    const selected = selection(props.selected, multiple);
    const flow = props.direction === 'row' ? ROW : props.direction === 'column' ? COLUMN : null;
    if (flow === null) throw new TypeError('Choice direction must be row or column.');
    const children = options(props.items, { disabled, reducedMotion, selected });
    return ui.modify(ui.column({ key: scope.key, class: props.class, style: props.style,
      interactive: false, pointerEvents: 'none', children }), flow);
  });
}

/** The ID is the native index ID, not a local key or action capability. */
function defineVirtual(id, mode, definition) {
  const { multiple, keyOf, render } = compileOptions(id, mode, definition);
  const Window = collection.virtual(id, 'y', keyOf, render);
  return function virtualChoice(props) {
    if (!props || typeof props !== 'object' || Array.isArray(props)) throw new TypeError('Invalid virtual choice props.');
    if (Object.hasOwn(props, 'context')) throw new TypeError('Virtual choice owns its context.');
    const { selected, disabled = false, reducedMotion = false, ...window } = props;
    return Window({ ...window, context: {
      disabled: flag(disabled, 'Choice disabled'), reducedMotion: flag(reducedMotion, 'Choice reducedMotion'),
      selected: selection(selected, multiple),
    } });
  };
}

export const choice = Object.freeze({ define, virtual: defineVirtual });
