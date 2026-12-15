/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui, guardComponentRoot } from './ui.js';
import { control, captureOwnedChildren, validateOwnedShell, revalidateOwnedComponent } from './control.js';
import { choice } from './choice.js';
import { collection, readKeySet } from './collection.js';
import { textField } from './text-field.js';
import { menu } from './menu.js';

const FIELDS = new Set(['presentTrigger', 'presentOption', 'triggerMotions', 'optionMotions', 'virtualId', 'mode']);

function flag(value, name) {
  if (typeof value !== 'boolean') throw new TypeError(name + ' must be boolean.');
  return value;
}

function guardSelectShell(node, expected) {
  validateOwnedShell(node, expected.children);
  const header = node.children[0];
  if (expected.header !== null) {
    validateOwnedShell(header, expected.header);
    for (const child of header.children) revalidateOwnedComponent(child);
  } else revalidateOwnedComponent(header);
  // Eager Choice has its own guard; the native virtual window still owns
  // its viewport/row admission. Do not walk application content here.
  if (node.children.length === 2) revalidateOwnedComponent(node.children[1]);
}

/** Detached anchor state. An open snapshot is not an opening edge, and a
 * blocked control never changes the owner's committed selection or open flag. */
function anchorState({ selected, open, disabled = false, readOnly = false, reducedMotion = false }, mode = 'single') {
  if (mode === 'multiple') {
    if (!Array.isArray(selected)) throw new TypeError('Multiple select requires an array of selected keys.');
    // Presentation callbacks cannot mutate the owner's selection or change the option snapshot.
    selected = [...selected];
    readKeySet(selected, 'selected choice keys');
    Object.freeze(selected);
  } else if (mode !== 'single') throw new TypeError('Unknown select mode.');
  else if (selected !== null && !collection.isKey(selected)) throw new TypeError('Select requires a selected key or null.');
  flag(open, 'open'); flag(disabled, 'disabled'); flag(readOnly, 'readOnly'); flag(reducedMotion, 'reducedMotion');
  return Object.freeze({ selected, open, disabled, readOnly, blocked: disabled || readOnly, reducedMotion });
}

function defineFamily(id, definition, combo, anchored = false) {
  if (typeof id !== 'string' || !id.trim() || !definition || typeof definition !== 'object' || Array.isArray(definition)) {
    throw new TypeError('Select requires a nonblank ID and a definition.');
  }
  for (const field of Object.keys(definition)) {
    if (!FIELDS.has(field) && !(combo && (field === 'presentQuery' || field === 'queryMotions'))) {
      throw new TypeError('Unknown select definition field: ' + field);
    }
  }
  const { presentTrigger, presentOption, triggerMotions, optionMotions, virtualId, presentQuery, queryMotions, mode = 'single' } = definition;
  if (mode !== 'single' && mode !== 'multiple') throw new TypeError('Unknown select mode.');
  if (typeof presentTrigger !== 'function' || typeof presentOption !== 'function' ||
      (combo && typeof presentQuery !== 'function')) throw new TypeError('Missing select presentation.');
  const virtual = virtualId !== undefined;
  const Options = (virtual ? choice.virtual : choice.define)(virtual ? virtualId : '@select:options:' + id,
    mode, { motions: optionMotions, present: presentOption });
  const Trigger = control.defineButton('@select:trigger:' + id, 'toggle', {
    motions: triggerMotions, present: (props, scope) => presentTrigger(props.snapshot, scope),
  });
  const Query = combo ? textField.define('@select:query:' + id, {
    motions: queryMotions, present: (props, scope) => presentQuery(props.snapshot, scope),
  }) : null;

  const Anchor = ui.component(id, { disabled: false, readOnly: false, reducedMotion: false }, (props, scope) => {
    if (!scope.localKey.trim()) throw new TypeError('Select requires a stable nonblank key.');
    if (scope.children.length || Object.keys(scope.slots).length) throw new TypeError('Select owns its content.');
    const { selected, open, disabled, readOnly, blocked, reducedMotion } = anchorState(props, mode);
    // ui.component owns this shallow props object; both kit callbacks borrow it read-only.
    const snapshot = Object.freeze(mode === 'multiple' ? { ...props, selected } : props);
    const trigger = Trigger({ key: 'trigger', snapshot, selected: open, onClick: props.onToggle,
      disabled: blocked, reducedMotion });
    let header = trigger;
    if (combo) {
      const query = Query({ key: 'query', snapshot, value: props.selectedText, text: props.query,
        onFocus: props.onFocus, disabled: blocked, reducedMotion });
      header = ui.row({ key: 'header', interactive: false, pointerEvents: 'none', children: [query, trigger] });
    }
    const children = [header];
    if (!anchored && open) children.push(Options({ key: 'options', items: props.items, selected,
      disabled, readOnly, reducedMotion, style: props.optionsStyle }));
    const root = ui.column({ key: scope.key, class: props.class, style: props.style,
      interactive: false, pointerEvents: 'none', children });
    return guardComponentRoot(root, guardSelectShell, { children: captureOwnedChildren(children),
      header: combo ? captureOwnedChildren(header.children) : null });
  });
  if (!anchored) return Anchor;
  // The host may prepare a detached surface before accepting the opening edge.
  // Do not infer publication from open, perform a second mount, or retain items.
  function Surface(props) {
    if (!props || typeof props !== 'object' ||
        (Object.getPrototypeOf(props) !== Object.prototype && Object.getPrototypeOf(props) !== null)) {
      throw new TypeError('Select surface requires a plain record.');
    }
    for (const field of Reflect.ownKeys(props)) {
      if (!['key', 'items', 'selected', 'disabled', 'readOnly', 'reducedMotion', 'optionsStyle'].includes(field)) {
        throw new TypeError('Unknown select surface field.');
      }
    }
    const { key, items, selected, disabled = false, readOnly = false, reducedMotion = false, optionsStyle } = props;
    if (typeof key !== 'string' || !key.trim()) throw new TypeError('Select surface requires a stable key.');
    const state = anchorState({ selected, open: false, disabled, readOnly, reducedMotion }, mode);
    return Options({ key, items, selected: state.selected, disabled: state.disabled,
      readOnly: state.readOnly, reducedMotion: state.reducedMotion, style: optionsStyle });
  }
  return Object.freeze({ Anchor, Surface, ...(virtual ? { navigation: Options.navigation } : {}) });
}

/** In-flow and detached anchored presentations share the same controls. The
 * native owner admits and retires Portal surfaces; authoring never opens one. */
export const select = Object.freeze({
  define: (id, definition) => defineFamily(id, definition, false),
  defineAnchored: (id, definition) => defineFamily(id, definition, false, true),
  anchorState, opening: menu.opening,
});
/** The query is an independent host draft, not a local filter or selection store. */
export const comboBox = Object.freeze({
  define: (id, definition) => defineFamily(id, definition, true),
  defineAnchored: (id, definition) => defineFamily(id, definition, true, true),
  anchorState, opening: menu.opening,
});
