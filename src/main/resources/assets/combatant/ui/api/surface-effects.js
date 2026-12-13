/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { ui, hasNestedComponentType } from './ui.js';

const KEY = /^[A-Za-z0-9_.-]{1,128}(?![\s\S])/;

/** A semantic boundary for a host-authorized A3 effect policy. No new layout primitive,
 * effect chain, shader transport, or GPU allocation is authored in JS. */
function define(defaults, present) {
  if (typeof present !== 'function') throw new TypeError('Surface effect presentation must be a function.');
  if (defaults != null && Object.hasOwn(defaults, 'key')) {
    throw new TypeError('Surface effect key must be supplied by the caller.');
  }
  return ui.component('SurfaceEffect', defaults, (props, scope) => {
    if (!KEY.test(scope.localKey)) throw new TypeError('Invalid surface effect key.');
    const node = present(props, scope);
    if (hasNestedComponentType(node, scope.key, 'SurfaceEffect')) {
      throw new TypeError('Nested surface scopes require distinct native roots.');
    }
    return node;
  });
}

export const surfaceEffects = Object.freeze({ define });
