/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiPortalOpening, UiPortalOptions } from "./ui";
export type { UiPortalOpening, UiPortalOptions } from "./ui";

export declare const portal: Readonly<{
  /**
   * Resolves the generated defaults to the complete 13-field native opening record.
   * Dimensions use logical units and native finite float precision. Preferred and minimum
   * dimensions must remain positive after narrowing; gap and viewport inset are nonnegative.
   * Explicit undefined, null, unknown fields, accessors and coercions are rejected.
   * Admission and dismissal belong to the native owner; this function acquires no portal.
   */
  opening(options: UiPortalOptions): UiPortalOpening;
}>;
