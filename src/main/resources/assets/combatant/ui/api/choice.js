/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui, guardComponentRoot, componentBaseKey } from './ui.js';
import { control, captureOwnedChildren, validateOwnedShell, revalidateOwnedComponent } from './control.js';
import { collection, readKeySet } from './collection.js';
import { layout } from './layout.js';
import { virtualNavigation } from './virtual-navigation.js';

const ROW = layout.flow({ direction: 'row' });
const COLUMN = layout.flow({ direction: 'column' });

function flag(value, name) {
  if (typeof value !== 'boolean') throw new TypeError(`${name} must be boolean.`);
  return value;
}

// Group and item read-only policies never remove selection, rows or action
// references. The existing native button disabled state blocks activation.
function guardChoiceShell(node, expected) {
  validateOwnedShell(node, expected);
  for (const option of node.children) revalidateOwnedComponent(option);
}

function selection(value, multiple) {
  if (!multiple) {
    if (value !== null && !collection.isKey(value)) throw new TypeError('Single choice requires a key or null.');
    return value;
  }
  return readKeySet(value, 'selected choice keys');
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
    const optionReadOnly = item.readOnly;
    const itemReadOnly = optionReadOnly === undefined ? false : flag(optionReadOnly, 'Option readOnly');
    const readOnly = context.readOnly || itemReadOnly;
    const selected = multiple ? context.selected.has(key)
      : context.selectedRoot === undefined ? context.selected === key
      : context.selectedRoot !== null && context.selectedRoot === collection.virtualKey(id, key);
    return Option({ item, onClick: item.onClick, onSecondaryClick: item.onSecondaryClick,
      onAuxiliaryClick: item.onAuxiliaryClick, readOnly,
      disabled: context.disabled || readOnly || disabled,
      selected,
      reducedMotion: context.reducedMotion });
  }
  return { multiple, keyOf, render, Option };
}

function define(id, mode, definition) {
  const { multiple, keyOf, render } = compileOptions(id, mode, definition);
  const options = collection.keyed('@choice:items:' + id, keyOf, render);
  return ui.component(id, { disabled: false, readOnly: false, reducedMotion: false, direction: 'column' }, (props, scope) => {
    if (!Array.isArray(props.items)) throw new TypeError('Choice items must be an array.');
    if (scope.children.length || Object.keys(scope.slots).length) throw new TypeError('Choice children come from items.');
    const disabled = flag(props.disabled, 'Choice disabled');
    const readOnly = flag(props.readOnly, 'Choice readOnly');
    const reducedMotion = flag(props.reducedMotion, 'Choice reducedMotion');
    const selected = selection(props.selected, multiple);
    const flow = props.direction === 'row' ? ROW : props.direction === 'column' ? COLUMN : null;
    if (flow === null) throw new TypeError('Choice direction must be row or column.');
    const children = options(props.items, { disabled, readOnly, reducedMotion, selected });
    const root = ui.modify(ui.column({ key: scope.key, class: props.class, style: props.style,
      interactive: false, pointerEvents: 'none', children }), flow);
    return guardComponentRoot(root, guardChoiceShell, captureOwnedChildren(children));
  });
}

/** The ID is the native index ID, not a local key or action capability. */
function defineVirtual(id, mode, definition) {
  const { multiple, keyOf, render, Option } = compileOptions(id, mode, definition);
  const Window = collection.virtual(id, 'y', keyOf, render);
  function virtualChoice(props) {
    if (!props || typeof props !== 'object' || Array.isArray(props)) throw new TypeError('Invalid virtual choice props.');
    if (Object.hasOwn(props, 'context')) throw new TypeError('Virtual choice owns its context.');
    const { selected, selectionView, disabled = false, readOnly = false, reducedMotion = false, ...window } = props;
    // The full indexed key is a read-side projection, not a native Selection receipt.
    // Null represents bootstrap/absence; never infer or persist selection from visible rows.
    const projected = selectionView !== undefined;
    if (projected && (multiple || selected !== undefined)) {
      throw new TypeError('Virtual selection view requires single choice without selected keys.');
    }
    const selectedRoot = projected ? (selectionView === null ? null : virtualNavigation.selectionView(selectionView).key) : undefined;
    return Window({ ...window, context: {
      disabled: flag(disabled, 'Choice disabled'), readOnly: flag(readOnly, 'Choice readOnly'),
      reducedMotion: flag(reducedMotion, 'Choice reducedMotion'),
      selected: projected ? null : selection(selected, multiple), selectedRoot,
    } });
  }
  // The indexed row wrapper is passive; its one direct native button is the target.
  const navigation = Object.freeze({ axis: 'y', focusTarget: virtualNavigation.focusTarget([
    { key: componentBaseKey(Option), type: 'button' },
  ]) });
  Object.defineProperty(virtualChoice, 'navigation', { value: navigation, enumerable: true });
  return virtualChoice;
}

export const choice = Object.freeze({ define, virtual: defineVirtual });
