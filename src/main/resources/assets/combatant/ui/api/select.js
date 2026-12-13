/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui, guardComponentRoot } from './ui.js';
import { control, captureOwnedChildren, validateOwnedShell, revalidateOwnedComponent } from './control.js';
import { choice } from './choice.js';
import { collection } from './collection.js';
import { textField } from './text-field.js';

const FIELDS = new Set(['presentTrigger', 'presentOption', 'triggerMotions', 'optionMotions', 'virtualId']);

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

function defineFamily(id, definition, combo) {
  if (typeof id !== 'string' || !id.trim() || !definition || typeof definition !== 'object' || Array.isArray(definition)) {
    throw new TypeError('Select requires a nonblank ID and a definition.');
  }
  for (const field of Object.keys(definition)) {
    if (!FIELDS.has(field) && !(combo && (field === 'presentQuery' || field === 'queryMotions'))) {
      throw new TypeError('Unknown select definition field: ' + field);
    }
  }
  const { presentTrigger, presentOption, triggerMotions, optionMotions, virtualId, presentQuery, queryMotions } = definition;
  if (typeof presentTrigger !== 'function' || typeof presentOption !== 'function' ||
      (combo && typeof presentQuery !== 'function')) throw new TypeError('Missing select presentation.');
  const virtual = virtualId !== undefined;
  const Options = (virtual ? choice.virtual : choice.define)(virtual ? virtualId : '@select:options:' + id,
    'single', { motions: optionMotions, present: presentOption });
  const Trigger = control.defineButton('@select:trigger:' + id, 'toggle', {
    motions: triggerMotions, present: (props, scope) => presentTrigger(props.snapshot, scope),
  });
  const Query = combo ? textField.define('@select:query:' + id, {
    motions: queryMotions, present: (props, scope) => presentQuery(props.snapshot, scope),
  }) : null;

  return ui.component(id, { disabled: false, readOnly: false, reducedMotion: false }, (props, scope) => {
    if (!scope.localKey.trim()) throw new TypeError('Select requires a stable nonblank key.');
    if (scope.children.length || Object.keys(scope.slots).length) throw new TypeError('Select owns its content.');
    if (props.selected !== null && !collection.isKey(props.selected)) throw new TypeError('Select requires a selected key or null.');
    const open = flag(props.open, 'open');
    const disabled = flag(props.disabled, 'disabled');
    const readOnly = flag(props.readOnly, 'readOnly');
    const blocked = disabled || readOnly;
    const reducedMotion = flag(props.reducedMotion, 'reducedMotion');
    // ui.component owns this shallow props object; both kit callbacks borrow it read-only.
    Object.freeze(props);
    const trigger = Trigger({ key: 'trigger', snapshot: props, selected: open, onClick: props.onToggle,
      disabled: blocked, reducedMotion });
    let header = trigger;
    if (combo) {
      const query = Query({ key: 'query', snapshot: props, value: props.selectedText, text: props.query,
        onFocus: props.onFocus, disabled: blocked, reducedMotion });
      header = ui.row({ key: 'header', interactive: false, pointerEvents: 'none', children: [query, trigger] });
    }
    const children = [header];
    if (open) children.push(Options({ key: 'options', items: props.items, selected: props.selected,
      disabled, readOnly, reducedMotion, style: props.optionsStyle }));
    const root = ui.column({ key: scope.key, class: props.class, style: props.style,
      interactive: false, pointerEvents: 'none', children });
    return guardComponentRoot(root, guardSelectShell, { children: captureOwnedChildren(children),
      header: combo ? captureOwnedChildren(header.children) : null });
  });
}

/** In-flow controlled selection; anchoring, dismissal and focus ownership remain native host policy. */
export const select = Object.freeze({ define: (id, definition) => defineFamily(id, definition, false) });
/** The query is an independent host draft, not a local filter or selection store. */
export const comboBox = Object.freeze({ define: (id, definition) => defineFamily(id, definition, true) });
