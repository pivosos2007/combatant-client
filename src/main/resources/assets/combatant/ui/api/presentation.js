/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui, guardComponentRoot } from './ui.js';
import { control, captureOwnedChildren, validateOwnedShell, validateOwnedDecoration,
  revalidateOwnedComponent } from './control.js';

const PANEL_SLOTS = new Set(['heading', 'actions', 'media', 'footer']);
const ROW_SLOTS = new Set(['leading', 'label', 'description']);
const LABEL_SLOTS = new Set(['leading', 'trailing']);
const LABEL_REGIONS = ['root', 'leading', 'content', 'trailing'];
const LABEL_OVERRIDES = LABEL_REGIONS.slice(1);
const LABEL_FLOW = Object.freeze({ display: 'flex', flexDirection: 'row', alignItems: 'center' });
const ACTION_ITEM_SLOTS = new Set(['leading', 'label', 'trailing', 'actions']);
const ACTION_ITEM_REGIONS = ['root', 'actions'];
const ACTION_ITEM_OVERRIDES = ['actions'];
const PANEL_REGIONS = ['root', 'header', 'heading', 'actions', 'media', 'body', 'footer'];
const ROW_REGIONS = ['root', 'leading', 'labels', 'label', 'description', 'body'];
const PANEL_OVERRIDES = PANEL_REGIONS.slice(1);
const ROW_OVERRIDES = ROW_REGIONS.slice(1);
const EMPTY = Object.freeze({});
const own = (value, key) => Object.prototype.hasOwnProperty.call(value, key);

function record(value, label) {
  if (!value || typeof value !== 'object' || Array.isArray(value)) {
    throw new TypeError(`${label} must be an object.`);
  }
  return value;
}

function validateFields(value, names, label) {
  for (const key of Object.keys(record(value, label))) {
    if (!names.includes(key)) throw new TypeError(`Unknown ${label} field: ${key}`);
  }
}

function compileRegions(definition, names) {
  validateFields(definition, ['styles'], 'presentation definition');
  const styles = definition.styles === undefined ? EMPTY : definition.styles;
  validateFields(styles, names, 'presentation styles');
  const result = Object.create(null);
  for (const name of names) {
    const recipe = ui.styleRecipe({ base: own(styles, name) ? styles[name] : undefined });
    const base = Object.freeze(recipe());
    result[name] = override => override === undefined ? base : recipe(undefined, { override });
  }
  return result;
}

function validateScope(props, scope, slots, regions) {
  for (const name in scope.slots) {
    if (!slots.has(name)) throw new TypeError(`Unknown presentation slot: ${name}`);
  }
  const overrides = props.regionStyles === undefined ? EMPTY : props.regionStyles;
  validateFields(overrides, regions, 'region styles');
  return overrides;
}

function region(type, key, style, children, decorative = false, className) {
  const node = ui.node(type, { key, class: className, style, interactive: false, pointerEvents: 'none', children });
  return decorative ? control.decoration(node) : node;
}

function appendRegion(out, type, name, styles, overrides, content, decorative = false) {
  if (!content?.length) return;
  out.push(region(type, name, styles[name](own(overrides, name) ? overrides[name] : undefined), content, decorative));
}

/**
 * Fixed region identities isolate header, media, body and footer reconciliation.
 * Heading and media are decorative; actions, body and footer can own input.
 */
function definePanel(id, definition = EMPTY) {
  const styles = compileRegions(definition, PANEL_REGIONS);
  return ui.component(id, {}, (props, scope) => {
    const overrides = validateScope(props, scope, PANEL_SLOTS, PANEL_OVERRIDES);
    const children = [];
    if (scope.slots.heading?.length || scope.slots.actions?.length) {
      const header = [];
      appendRegion(header, 'column', 'heading', styles, overrides, scope.slots.heading, true);
      appendRegion(header, 'row', 'actions', styles, overrides, scope.slots.actions);
      appendRegion(children, 'row', 'header', styles, overrides, header);
    }
    appendRegion(children, 'column', 'media', styles, overrides, scope.slots.media, true);
    appendRegion(children, 'column', 'body', styles, overrides, scope.children);
    appendRegion(children, 'row', 'footer', styles, overrides, scope.slots.footer);
    return region('column', scope.key, styles.root(props.style), children, false, props.class);
  });
}

/**
 * A setting or detail row with passive leading/label/description slots and an
 * independent interactive body. Regions never change parent when siblings are absent.
 */
function defineRow(id, definition = EMPTY) {
  const styles = compileRegions(definition, ROW_REGIONS);
  return ui.component(id, {}, (props, scope) => {
    const overrides = validateScope(props, scope, ROW_SLOTS, ROW_OVERRIDES);
    const children = [];
    appendRegion(children, 'column', 'leading', styles, overrides, scope.slots.leading, true);
    if (scope.slots.label?.length || scope.slots.description?.length) {
      const labels = [];
      appendRegion(labels, 'column', 'label', styles, overrides, scope.slots.label, true);
      appendRegion(labels, 'column', 'description', styles, overrides, scope.slots.description, true);
      appendRegion(children, 'column', 'labels', styles, overrides, labels);
    }
    appendRegion(children, 'row', 'body', styles, overrides, scope.children);
    return region('row', scope.key, styles.root(props.style), children, false, props.class);
  });
}

function validateActionItem(node, expected) {
  validateOwnedShell(node, expected.shell);
  revalidateOwnedComponent(node.children[0]);
  if (expected.actions !== undefined) validateOwnedShell(node.children[1], expected.actions);
}

/**
 * A card or collection item with a single primary activation owner and independent
 * sibling controls. Disabled affects the primary action, not the action region.
 * The kit must keep the regions nonoverlapping. Modifiers must preserve the
 * primary activation owner and the passive shells of both action regions.
 */
function defineActionItem(id, kind, definition) {
  validateFields(definition, ['direction', 'styles', 'button'], 'action item definition');
  const { direction = 'row', styles: regionStyles, button } = definition;
  if (direction !== 'row' && direction !== 'column') throw new TypeError('Unknown action item direction.');
  if (typeof id !== 'string' || !id.trim()) throw new TypeError('Action item ID must be nonblank.');
  for (const name of ['style', 'class', 'regionStyles']) {
    if (button?.defaults && own(button.defaults, name)) throw new TypeError(`Action item default cannot own ${name}.`);
  }
  const styles = compileRegions({ styles: regionStyles }, ACTION_ITEM_REGIONS);
  const Activation = control.defineButton('@presentation:activation:' + id, kind, button);
  return ui.component(id, {}, (props, scope) => {
    const overrides = validateScope(props, scope, ACTION_ITEM_SLOTS, ACTION_ITEM_OVERRIDES);
    const { key, style, class: className, regionStyles, modifiers, children: authoredChildren,
      slots: authoredSlots, ...activationProps } = props;
    // Forward only the primary slots; secondary actions are never children of the button.
    const slots = {};
    for (const name in scope.slots) {
      if (name !== 'actions') slots[name] = scope.slots[name];
    }
    const children = [Activation({ ...activationProps, key: 'activation', slots, children: scope.children })];
    appendRegion(children, 'row', 'actions', styles, overrides, scope.slots.actions);
    const node = region(direction, scope.key, styles.root(style), children, false, className);
    return guardComponentRoot(node, validateActionItem, {
      shell: captureOwnedChildren(node.children),
      actions: node.children.length > 1 ? captureOwnedChildren(node.children[1].children) : undefined,
    });
  });
}

function guardLabel(node, expected) {
  validateOwnedShell(node, expected);
  validateOwnedDecoration(node);
}

/** A passive label surface with independent leading, content and trailing regions.
 * Native flow measures the regions; all slots and descendants must remain decorative. */
function defineLabel(id, definition = EMPTY) {
  const styles = compileRegions(definition, LABEL_REGIONS);
  return ui.component(id, {}, (props, scope) => {
    const overrides = validateScope(props, scope, LABEL_SLOTS, LABEL_OVERRIDES);
    const children = [];
    appendRegion(children, 'column', 'leading', styles, overrides, scope.slots.leading);
    appendRegion(children, 'column', 'content', styles, overrides, scope.children);
    appendRegion(children, 'column', 'trailing', styles, overrides, scope.slots.trailing);
    const node = region('panel', scope.key, ui.style(LABEL_FLOW, styles.root(props.style)),
      children, true, props.class);
    return guardComponentRoot(node, guardLabel, captureOwnedChildren(node.children));
  });
}

export const presentation = Object.freeze({ definePanel, defineRow, defineActionItem, defineLabel });
