/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiInt64, UiNodeType } from './ui.js';

/** Exact authored child key (including component segments) and canonical native kind.
 * An empty key is valid only if it resolves unambiguously in the committed row. */
export type UiVirtualFocusSegment = Readonly<{ key: string; type: UiNodeType }>;
export type UiVirtualFocusTarget = Readonly<{ path: readonly UiVirtualFocusSegment[] }>;
/** Static presentation-to-host handoff, not an instruction to mount or focus a node. */
export type UiVirtualNavigationDeclaration = Readonly<{
  axis: 'x' | 'y';
  focusTarget: UiVirtualFocusTarget;
}>;
/** Display-only projection of an owner-local selection. key is a full indexed row-root key,
 * not the original typed data key. The native receipt must remain on its owner thread. */
export type UiVirtualSelectionView = Readonly<{
  generation: UiInt64;
  revision: UiInt64;
  key: string | null;
}>;
export type UiVirtualSelectionResult = 'APPLIED' | 'UNCHANGED' | 'STALE' | 'UNKNOWN_KEY' | 'DISABLED';
export declare const virtualNavigation: Readonly<{
  /** Copies an exact row-relative path, bounded to 32 direct segments. Empty path means the row root. */
  focusTarget(path?: readonly UiVirtualFocusSegment[]): UiVirtualFocusTarget;
  /** Validates and copies an explicitly projected host value; does not create selection authority. */
  selectionView(value: UiVirtualSelectionView): UiVirtualSelectionView;
}>;
