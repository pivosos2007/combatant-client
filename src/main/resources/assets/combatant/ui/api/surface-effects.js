/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { ui } from './ui.js';

const KEY = /^[A-Za-z0-9_.-]{1,128}(?![\s\S])/;

/** A semantic boundary for a host-authorized A3 effect policy. No new layout primitive,
 * effect chain, shader transport, or GPU allocation is authored in JS. */
function define(defaults, present) {
  if (typeof present !== 'function') throw new TypeError('Surface effect presentation must be a function.');
  return ui.component('SurfaceEffect', defaults, (props, scope) => {
    if (typeof props.key !== 'string' || !KEY.test(props.key)) throw new TypeError('Invalid surface effect key.');
    return present(props, scope);
  });
}

export const surfaceEffects = Object.freeze({ define });
