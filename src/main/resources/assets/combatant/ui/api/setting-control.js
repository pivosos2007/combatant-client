/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { ui, guardComponentRoot } from './ui.js';
import { actions } from './actions.js';
import { optionAccess } from './settings.js';

// Fixed protocol reference; no additional action namespace, transport or model access.
const ACTION = '@mounted.settingEdit';
const KEY = /^[A-Za-z0-9_.-]{1,128}(?![\s\S])/;

function validateRoot(node) {
  if (node.events?.click !== ACTION || node.props?.interactive === false ||
      node.props?.pointerEvents === 'none') {
    throw new TypeError('Setting control must preserve its native root and mounted action.');
  }
}

/** Defines presentation only. The native document catalog authorizes the keyed model and input mode. */
function define(defaults, present) {
  if (typeof present !== 'function') throw new TypeError('Setting control presentation must be a function.');
  return ui.component('SettingControl', defaults, (props, scope) => {
    if (typeof props.key !== 'string' || !KEY.test(props.key)) throw new TypeError('Invalid setting control key.');
    const node = present(props, scope, ACTION);
    // Require one primitive activation root; another semantic root would change the lexical owner.
    if (node === null || typeof node !== 'object' || node.key !== scope.key) {
      throw new TypeError('Expected a native setting control root.');
    }
    validateRoot(node);
    return guardComponentRoot(node, validateRoot, undefined);
  });
}

/** Wrap an existing semantic kit root without replacing its library-owned root guard.
 * Hops count the kit identities below the new SettingControl, not native nodes.
 * The native catalog independently verifies the exact lexical depth before registration. */
function defineKit(hops, defaults, present) {
  if (!Number.isInteger(hops) || hops < 1 || hops > 255) throw new RangeError('Invalid setting kit depth.');
  if (typeof present !== 'function') throw new TypeError('Setting control presentation must be a function.');
  const action = `@mounted.${hops}.settingEdit`;
  return ui.component('SettingControl', defaults, (props, scope) => {
    if (typeof props.key !== 'string' || !KEY.test(props.key)) throw new TypeError('Invalid setting control key.');
    const node = present(props, scope, action);
    if (!node || typeof node.key !== 'string' || !node.key.startsWith('@component:') || node.key === scope.key ||
        node.events?.click !== action || node.props?.interactive === false || node.props?.pointerEvents === 'none') {
      throw new TypeError('Expected a semantic kit root with the mounted setting action.');
    }
    // ui.component retains the inner kit's guard when prefixing its semantic key.
    return node;
  });
}

/** One passive semantic owner with several descendant primary activations (stepper/group).
 * Hops count the exact identities below the owner, including a kit's own wrapper. */
function action(hops, argument) {
  if (typeof argument !== 'string' || !argument.length || argument.length > 512 ||
      /[\u0000-\u001f\u007f-\u009f]/u.test(argument) || argument.charCodeAt(argument.length - 1) <= 32) {
    throw new TypeError('Invalid setting activation argument.');
  }
  return actions.mounted('settingEdit', { hops, argument });
}

function guardActionsRoot(node) {
  if (node.props?.interactive !== false || node.props?.pointerEvents !== 'none' ||
      Object.keys(node.events ?? {}).length) throw new TypeError('Setting activation shell must be passive.');
}

function defineActions(defaults, present) {
  if (typeof present !== 'function') throw new TypeError('Setting actions presentation must be a function.');
  return ui.component('SettingControlActions', defaults, (props, scope) => {
    if (typeof props.key !== 'string' || !KEY.test(props.key)) throw new TypeError('Invalid setting control key.');
    const node = present(props, scope, action);
    if (!node || typeof node.key !== 'string') throw new TypeError('Expected setting activation shell.');
    guardActionsRoot(node);
    // Do not replace an inner semantic kit's own root guard.
    return node.key === scope.key ? guardComponentRoot(node, guardActionsRoot, undefined) : node;
  });
}

/** Builds a complete group proposal from the freshly admitted callback, never a render view. */
function toggleOption(props, key) {
  if (props?.writable !== true || props.editing !== false || props.event?.type !== 'pointerClick' ||
      props.event.button !== 0 || typeof key !== 'string' || !props.committed ||
      !Object.hasOwn(props.committed, key) || typeof props.committed[key] !== 'boolean') return null;
  const raw = props.event.action;
  if (typeof raw !== 'string' || raw.indexOf(':') < 0 || raw.slice(raw.indexOf(':') + 1) !== key) return null;
  const pairs = Object.entries(props.committed);
  if (pairs.length > 256 || pairs.some(([name, value]) => !name.trim() || name.length > 256 || typeof value !== 'boolean')) return null;
  for (const pair of pairs) if (pair[0] === key) pair[1] = !pair[1];
  return ['apply', props.bindingId, props.sequence, props.revision, 'boolean-group', pairs];
}

export const settingControl = Object.freeze({ define, defineKit, defineActions, action, optionAccess, toggleOption });
