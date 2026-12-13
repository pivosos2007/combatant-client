/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiActionGroupItem, UiActionGroupEntry } from './action-group.js';
import type { UiCollectionKey } from './collection.js';

export type UiNavigationRouteItem<P extends object = Record<never, never>> = UiActionGroupItem & Readonly<P> & Readonly<{
  type?: string;
  expanded?: boolean;
  children?: readonly UiNavigationRouteItem<P>[];
}>;
export type UiNavigationRouteEntry<T extends UiActionGroupItem> = UiActionGroupEntry<T> & Readonly<{
  heading: boolean; depth: number; expandable: boolean; open: boolean; visible: boolean;
}>;
export type UiNavigationRouteOptions = Readonly<{
  selected?: UiCollectionKey | null; disabled?: boolean; readOnly?: boolean;
}>;
export type UiBreadcrumbRoute<T extends UiActionGroupItem> = Readonly<{
  kind: 'route'; index: number; entry: UiActionGroupEntry<T>; current: boolean; preferredWidth: number;
}>;
export type UiBreadcrumbOverflow = Readonly<{ kind: 'overflow'; preferredWidth: number }>;
export type UiBreadcrumbCell<T extends UiActionGroupItem> = (UiBreadcrumbRoute<T> | UiBreadcrumbOverflow) & Readonly<{ width: number }>;
export type UiBreadcrumbProjection<T extends UiActionGroupItem> = Readonly<{
  visible: readonly UiBreadcrumbCell<T>[]; hidden: readonly UiBreadcrumbRoute<T>[]; separatorWidth: number;
}>;
export declare const navigationRoute: Readonly<{
  /** Full supplied snapshot, including closed branches marked visible=false. No route history or owner writes. */
  hierarchy<T extends UiActionGroupItem & Readonly<{ type?: string; expanded?: boolean; children?: readonly T[] }>>(
    items: readonly T[], options?: UiNavigationRouteOptions): readonly UiNavigationRouteEntry<T>[];
  /** Caller supplies preferred widths; native row places the resulting cells. */
  path<T extends UiActionGroupItem>(items: readonly T[], options: Readonly<{
    width: number; measure: (item: T) => number; forceCollapse?: boolean; allowCollapse?: boolean;
    disabled?: boolean; readOnly?: boolean;
  }>): UiBreadcrumbProjection<T>;
}>;
