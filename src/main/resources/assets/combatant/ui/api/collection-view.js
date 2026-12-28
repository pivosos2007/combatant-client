/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui, guardComponentRoot } from './ui.js';
import { control, captureOwnedChildren, validateOwnedShell, revalidateOwnedComponent, validateOwnedDecoration } from './control.js';
import { readKeySet } from './collection.js';
import { actionGroup } from './action-group.js';
import { navigationRoute } from './navigation-route.js';

const TREE_OPTION_FIELDS = new Set(['expandedKeys', 'selected', 'disabled', 'readOnly', 'selectAction', 'toggleAction']);

function hasAnyOwnKey(value) {
  for (const key in value) {
    if (Object.prototype.hasOwnProperty.call(value, key)) return true;
  }
  return false;
}

/** Read-side projection of a complete eager tree. Reuse hierarchy validation,
 * then apply the explicit expanded-key snapshot rather than item.expanded.
 * Selection and disclosure own different action references. No retained index,
 * key loop, action dispatch, or viewport/window ownership in this projection. */
function tree(items, options = {}) {
  if (!options || typeof options !== 'object' ||
      (Object.getPrototypeOf(options) !== Object.prototype && Object.getPrototypeOf(options) !== null)) {
    throw new TypeError('Tree view options must be a plain object.');
  }
  for (const key of Reflect.ownKeys(options)) {
    if (!TREE_OPTION_FIELDS.has(key)) {
      throw new TypeError('Unknown tree view option.');
    }
  }
  const { expandedKeys = [], selected = null, disabled = false, readOnly = false,
    selectAction = item => item.onClick, toggleAction = item => item.onToggle } = options;
  if (typeof selectAction !== 'function' || typeof toggleAction !== 'function') {
    throw new TypeError('Tree view action providers must be functions.');
  }
  const expanded = readKeySet(expandedKeys, 'expanded tree view keys');
  const hierarchy = navigationRoute.hierarchy(items, { selected, disabled, readOnly });
  // Tree rows are selectable data, not passive navigation section headings.
  for (let i = 0; i < hierarchy.length; i++) {
    if (hierarchy[i].heading) throw new TypeError('Tree view does not admit section headings.');
  }
  const selectItems = new Array(hierarchy.length);
  for (let i = 0; i < hierarchy.length; i++) {
    const row = hierarchy[i];
    const item = row.item;
    selectItems[i] = { id: row.key, disabled: item.disabled,
      readOnly: item.readOnly, onClick: selectAction(item, row.key) };
  }
  const toggleItems = [];
  for (let i = 0; i < hierarchy.length; i++) {
    const row = hierarchy[i];
    if (!row.expandable) continue;
    const item = row.item;
    toggleItems.push({ id: row.key,
      disabled: item.disabled, readOnly: item.readOnly, onClick: toggleAction(item, row.key) });
  }
  const selection = actionGroup.project(selectItems, { selectionMode: 'single',
    selectedKeys: selected === null ? [] : [selected], disabled, readOnly });
  const toggles = actionGroup.project(toggleItems, { disabled, readOnly });
  const childVisibility = [];
  let toggleIndex = 0;
  const result = new Array(hierarchy.length);
  for (let i = 0; i < hierarchy.length; i++) {
    const row = hierarchy[i];
    const item = row.item, key = row.key, depth = row.depth, expandable = row.expandable;
    const open = expandable && expanded.has(key);
    const visible = depth === 0 || childVisibility[depth - 1];
    childVisibility[depth] = visible && open;
    childVisibility.length = depth + 1;
    const sel = selection[i];
    const toggle = expandable ? toggles[toggleIndex++] : null;
    result[i] = Object.freeze({ item, key, depth, expandable, open, visible,
      selected: sel.selected, selectBlocked: sel.blocked, selectAction: sel.action,
      toggleBlocked: toggle === null || toggle.blocked, toggleAction: toggle === null ? null : toggle.action });
  }
  return Object.freeze(result);
}

const STATUS_KEY = '@collection:status';
const FRAME_STYLE = Object.freeze({ display: 'flex', flexDirection: 'column' });
const STATUS_STYLE = Object.freeze({ position: 'absolute', left: 0, top: 0, right: 0, bottom: 0,
  display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center' });

// A virtual window can be empty before or between native publications even when its source is not.
function sourceStatus(source) {
  if (!source || typeof source !== 'object' ||
      (Object.getPrototypeOf(source) !== Object.prototype && Object.getPrototypeOf(source) !== null)) {
    throw new TypeError('Collection source state must be a plain record.');
  }
  if (!Object.hasOwn(source, 'phase')) throw new TypeError('Missing collection source phase.');
  const { phase, totalCount } = source;
  const ready = phase === 'ready';
  for (const key of Reflect.ownKeys(source)) {
    if (key !== 'phase' && !(ready && key === 'totalCount')) throw new TypeError('Unknown collection source field.');
  }
  if (ready) {
    if (!Object.hasOwn(source, 'totalCount') || !Number.isSafeInteger(totalCount) || totalCount < 0) throw new TypeError('Ready collection requires a nonnegative exact source count.');
    return totalCount === 0 ? 'empty' : null;
  }
  if (phase === 'loading' || phase === 'failed' || phase === 'unavailable') return phase;
  throw new TypeError('Unknown collection source phase.');
}

function guardFrame(node, expected) {
  validateOwnedShell(node, expected);
  revalidateOwnedComponent(node.children[0]);
  if (node.children.length === 2) {
    const status = node.children[1];
    if (status.style.position !== 'absolute' || status.style.left !== 0 || status.style.top !== 0 ||
        status.style.right !== 0 || status.style.bottom !== 0) {
      throw new TypeError('Collection status must remain an out-of-flow overlay.');
    }
    validateOwnedDecoration(status);
  }
}

/** A stable content owner with an optional, passive, out-of-flow status sibling.
 * Source state is authoritative; neither the window length nor a selection implies emptiness. */
function defineFrame(id, definition) {
  if (!definition || typeof definition !== 'object' ||
      (Object.getPrototypeOf(definition) !== Object.prototype && Object.getPrototypeOf(definition) !== null) ||
      Reflect.ownKeys(definition).some(key => key !== 'presentStatus') ||
      typeof definition.presentStatus !== 'function') {
    throw new TypeError('Collection frame requires a status presentation.');
  }
  const { presentStatus } = definition;
  return ui.component(id, {}, (props, scope) => {
    if (!scope.localKey.trim()) throw new TypeError('Collection frame requires a stable key.');
    if (scope.children.length !== 1 || hasAnyOwnKey(scope.slots)) {
      throw new TypeError('Collection frame requires exactly one content root, without slots.');
    }
    const content = scope.children[0];
    if (!content.key.trim() || content.key === STATUS_KEY) throw new TypeError('Collection content requires a distinct stable key.');
    const status = sourceStatus(props.source);
    const children = [content];
    if (status !== null) {
      children.push(control.decoration(ui.panel({ key: STATUS_KEY, style: STATUS_STYLE,
        interactive: false, pointerEvents: 'none', children: presentStatus(status) })));
    }
    const root = ui.panel({ key: scope.key, class: props.class, style: ui.style(FRAME_STYLE, props.style),
      interactive: false, pointerEvents: 'none', children });
    return guardComponentRoot(root, guardFrame, captureOwnedChildren(root.children));
  });
}

export const collectionView = Object.freeze({ tree, defineFrame });
