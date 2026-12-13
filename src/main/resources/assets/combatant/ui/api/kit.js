/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { theme } from './theme.js';
import { control } from './control.js';
import { choice } from './choice.js';
import { stepper } from './stepper.js';
import { navigation } from './navigation.js';
import { presentation } from './presentation.js';

const BUTTON_ROLES = Object.freeze({ action: 'actionButton', icon: 'iconButton',
  toggle: 'toggleButton', checkbox: 'checkbox', radio: 'radio' });
const CHOICE_ROLES = Object.freeze({ single: 'singleChoice', multiple: 'multipleChoice' });
const PANEL_ROLES = new Set(['panel', 'section', 'card']);
const ROW_ROLES = new Set(['settingRow', 'detailRow']);
const ROLES = Object.freeze([...Object.values(BUTTON_ROLES), ...Object.values(CHOICE_ROLES),
  'numberStepper', 'disclosure', 'tabs', ...PANEL_ROLES, ...ROW_ROLES]);
const own = (value, key) => Object.prototype.hasOwnProperty.call(value, key);

function compile(prefix, scope, author) {
  const roles = Object.create(null);
  let active = true;
  function register(role, factory, ...args) {
    if (!active) throw new TypeError('Kit role compilation has ended.');
    if (own(roles, role)) throw new TypeError(`Duplicate kit role: ${role}`);
    // Reserve the role during compilation, including reentrant getters.
    roles[role] = null;
    try {
      const component = factory(prefix + role, ...args);
      roles[role] = component;
      return component;
    } catch (error) {
      delete roles[role];
      throw error;
    }
  }
  const builder = Object.freeze({
    button(kind, definition) {
      if (typeof kind !== 'string' || !own(BUTTON_ROLES, kind)) throw new TypeError('Unknown kit button kind.');
      return register(BUTTON_ROLES[kind], control.defineButton, kind, definition);
    },
    choice(mode, definition) {
      if (typeof mode !== 'string' || !own(CHOICE_ROLES, mode)) throw new TypeError('Unknown kit choice mode.');
      return register(CHOICE_ROLES[mode], choice.define, mode, definition);
    },
    numberStepper(definition) { return register('numberStepper', stepper.define, definition); },
    disclosure(definition) { return register('disclosure', navigation.defineDisclosure, definition); },
    tabs(definition) { return register('tabs', navigation.defineTabs, definition); },
    panel(role, definition) {
      if (!PANEL_ROLES.has(role)) throw new TypeError('Unknown kit panel role.');
      return register(role, presentation.definePanel, definition);
    },
    row(role, definition) {
      if (!ROW_ROLES.has(role)) throw new TypeError('Unknown kit row role.');
      return register(role, presentation.defineRow, definition);
    },
  });
  let result;
  try { result = author(scope, builder); }
  finally { active = false; }
  if (!result || typeof result !== 'object' || Array.isArray(result)) {
    throw new TypeError('Kit author must return a role map.');
  }
  for (const role of Reflect.ownKeys(result)) {
    if (typeof role !== 'string' || !ROLES.includes(role)) throw new TypeError(`Unknown kit role: ${String(role)}`);
  }
  for (const role of ROLES) {
    if (!own(result, role) || !own(roles, role) || roles[role] !== result[role]) {
      throw new TypeError(`Kit role must be compiled and returned: ${role}`);
    }
  }
  return Object.freeze(roles);
}

/**
 * Compiles the supported role set once per explicit immutable theme scope.
 * The kit ID is an author-owned component namespace, stable across scope changes.
 * A failed compilation is not cached; no mounted state is stored here.
 */
function define(id, author) {
  if (typeof id !== 'string' || !id.trim() || typeof author !== 'function') {
    throw new TypeError('kit.define expects a nonblank ID and an author function.');
  }
  const prefix = '@kit:' + id.length + ':' + id + ':';
  const cache = new WeakMap();
  const compiling = new WeakSet();
  return function resolve(scope) {
    const existing = cache.get(scope);
    if (existing !== undefined) return existing;
    // Authenticates new scopes without changing them or establishing a global theme.
    theme.derive(scope);
    if (compiling.has(scope)) throw new TypeError('Recursive kit compilation for the same scope.');
    compiling.add(scope);
    try {
      const result = compile(prefix, scope, author);
      cache.set(scope, result);
      return result;
    } finally { compiling.delete(scope); }
  };
}

export const kit = Object.freeze({ define });
