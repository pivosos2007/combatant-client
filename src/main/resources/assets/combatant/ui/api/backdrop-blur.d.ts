/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiModifier } from './ui.js';

/** Full-domain linear alpha ramp in box-local coordinates; endpoints are fractions in [0, 1]. */
export type UiBackdropBlurMask = Readonly<{ from: number; to: number; angle?: number }>;
export type UiBackdropBlurOptions = Readonly<{
  /** Nonnegative filtered RGB multiplier; defaults to 1. */
  brightness?: number;
  /** Composite coverage in [0, 1]; defaults to 1. */
  opacity?: number;
  /** Independent alpha mask; absent means full coverage. Angle defaults to 90 degrees. */
  mask?: UiBackdropBlurMask;
}>;

export declare const backdropBlur: Readonly<{
  /**
   * Compile a root-preserving modifier for an owner-bound box background. Radius is
   * finite and nonnegative in logical UI pixels; zero disables the filter. The
   * current-target source is the only supported source on this route. Apply via
   * ui.modify or component modifiers on a panel, row, column or stack.
   * Does not authorize capture, create a GPU resource or set legacy blur quality.
   * The native owner must project the declaration before publishing the root.
   * @throws TypeError for malformed/conflicting declarations.
   * @throws RangeError for values outside the native float domain or parameter range.
   */
  modifier(radius: number, options?: UiBackdropBlurOptions): UiModifier;
}>;
