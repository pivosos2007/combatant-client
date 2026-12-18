/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiChildInput } from './ui.js';
import type { UiCollectionKey, UiVirtualCollection } from './collection.js';

/** One owner-projected row, including ordinary content, headings or footers.
 * Key is globally unique across the full native index, not section-local or an
 * ordinal. Section is descriptive; kind selects a presentation. Data is borrowed
 * read-only during evaluation. No row implies a selection or navigation grant. */
export type UiVirtualSectionRow<K extends string = string, D = unknown> = Readonly<{
  key: UiCollectionKey;
  section: UiCollectionKey;
  kind: K;
  data: D;
}>;

/** One pure presentation per discriminant in the declared row union.
 * No additional semantic or native row wrapper is introduced by this dispatch. */
export type UiVirtualSectionRenderers<R extends UiVirtualSectionRow, C = undefined> = Readonly<{
  [K in R['kind']]: (row: R & Readonly<{ kind: K }>, context: C) => UiChildInput;
}>;

export declare const virtualSections: Readonly<{
  /** Compiles 1..64 row presentations over collection.virtual. Supply only the
   * complete current native window (0..8192 rows) in index order; use the same
   * id and row.key with collection.virtualKey on the native source. All metadata
   * is checked before invoking any presentation. A kind change with incompatible
   * identity requires a new owner key. No native index, measurement, selection,
   * sticky headers, scroll anchoring or cross-window state is added here. The
   * owner must publish navigation eligibility and the matching generation/window.
   * Throws TypeError for malformed declarations or envelopes and RangeError for
   * budget violations; inherits the collection.virtual viewport constraints. */
  define<R extends UiVirtualSectionRow, C = undefined>(id: string, axis: 'x' | 'y',
    renderers: UiVirtualSectionRenderers<R, C>): UiVirtualCollection<R, C>;
}>;
