/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiChildInput, UiInlineStyle, UiModifier, UiNode } from "./ui";

/** Stable data identity. Number keys must be safe integers; key kinds are distinct.
 * BigInt keys use the native 4096-bit signed BigInteger.bitLength() limit. */
export type UiCollectionKey = string | number | bigint;
type ContextArgs<C> = [C] extends [undefined] ? [context?: C] : [context: C];

export type UiKeyedCollection<T, C = undefined> = (
  items: Iterable<T>, ...args: ContextArgs<C>
) => UiNode[];

export type UiConditionalBranch<B extends string, C = undefined> = (
  slotKey: UiCollectionKey, selected: B | null, ...args: ContextArgs<C>
) => UiNode | null;

/** A fixed-width track in logical UI units, shared by every row and optional header. */
export type UiTableColumn<T, K extends UiCollectionKey, C = undefined> = Readonly<{
  id: UiCollectionKey;
  width: number;
  cell: (item: T, key: K, context: C) => UiChildInput;
  header?: (context: C) => UiChildInput;
}>;
export type UiTableOptions = Readonly<{ columnGap?: number; rowGap?: number }>;
type UiCollectionProps<T, C> = {
  items: Iterable<T>;
  key?: string;
  style?: UiInlineStyle;
  class?: string;
  modifiers?: readonly UiModifier[];
  children?: never;
  slots?: never;
} & ([C] extends [undefined] ? { context?: C } : { context: C });
export type UiTableProps<T, C = undefined> = UiCollectionProps<T, C>;
export type UiTable<T, C = undefined> = (props: UiTableProps<T, C>) => UiNode;

/** Controlled row presentation state; depth is zero-based, expanded is false for leaves. */
export type UiTreeItemState = Readonly<{ depth: number; expandable: boolean; expanded: boolean }>;
/** Controlled presentation projection. Selection is not a native focus or write capability. */
export type UiTreeRowState = UiTreeItemState & Readonly<{ selected: boolean }>;
export type UiTreeDefinition<T, K extends UiCollectionKey, C = undefined> = Readonly<{
  hasChildren: (item: T, key: K, context: C) => boolean;
  /** Invoked only for visible, expandable rows whose key is expanded. */
  childrenOf: (item: T, key: K, context: C) => Iterable<T>;
  render: (item: T, key: K, state: UiTreeRowState, context: C) => UiNode;
}>;
export type UiTreeProps<T, K extends UiCollectionKey, C = undefined> = UiCollectionProps<T, C> & {
  expanded: readonly K[];
  /** Host selection, including collapsed keys. Defaults to no selected rows. */
  selectedKeys?: readonly K[];
};
export type UiTree<T, K extends UiCollectionKey, C = undefined> = (props: UiTreeProps<T, K, C>) => UiNode;

/** A stable single-axis viewport whose items are already projected by the native source. */
export type UiVirtualCollectionProps<T, C = undefined> = Readonly<{
  /** Stable nonblank owner key; all ancestors must also have stable keys. */
  key: string;
  /** Only the ordered window; an empty array bootstraps the owner. */
  items: readonly T[];
  class?: string;
  /** Structural fields (overflow, clip, gap, display, direction) are owned by the helper. */
  style?: Omit<UiInlineStyle, "overflow" | "clip" | "gap" | "display" | "flexDirection">;
  scrollbar?: boolean;
  wheelStep?: number;
  smoothScroll?: boolean;
  children?: never;
  slots?: never;
  modifiers?: never;
} & ([C] extends [undefined] ? { context?: C } : { context: C })>;
export type UiVirtualCollection<T, C = undefined> = (props: UiVirtualCollectionProps<T, C>) => UiNode;

/** Row state comes from the same authoritative visible-preorder snapshot as the native index. */
export type UiVirtualTreeDefinition<T, K extends UiCollectionKey, C = undefined> = Readonly<{
  /** Depth is an integer in [0, 255]; expanded is false for leaves. */
  stateOf: (item: T, key: K, context: C) => UiTreeItemState;
  render: (item: T, key: K, state: UiTreeRowState, context: C) => UiChildInput;
}>;
export type UiVirtualTreeProps<T, C = undefined, K extends UiCollectionKey = UiCollectionKey> =
  UiVirtualCollectionProps<T, C> & Readonly<{
    /** Authoritative selected keys; may be absent from the current window. */
    selectedKeys?: readonly K[];
  }>;
export type UiVirtualTree<T, C = undefined, K extends UiCollectionKey = UiCollectionKey> =
  (props: UiVirtualTreeProps<T, C, K>) => UiNode;

/** Row gap belongs to the native index, not the table presentation. */
export type UiVirtualTableOptions = Readonly<{ columnGap?: number; rowGap?: never }>;
/** Optional ordered host-owned widths, in declared column order. Use the same snapshot for header and body. */
export type UiVirtualTableWidths = Readonly<{ widths?: readonly number[] }>;
export type UiVirtualTableBodyProps<T, C = undefined> = UiVirtualCollectionProps<T, C> & UiVirtualTableWidths;
export type UiVirtualTableHeaderProps<C = undefined> = UiVirtualTableWidths & Readonly<{
  key: string;
  /** Optional fixed logical header height; clips overflow without changing track identity. */
  height?: number;
  children?: never;
  slots?: never;
  modifiers?: never;
} & ([C] extends [undefined] ? { context?: C } : { context: C })>;
export type UiVirtualTable<T, C = undefined> = Readonly<{
  /** A non-indexed sibling of Body, or null when no column supplies a header. */
  Header: ((props: UiVirtualTableHeaderProps<C>) => UiNode) | null;
  /** The vertically scrolling native-window owner. */
  Body: (props: UiVirtualTableBodyProps<T, C>) => UiNode;
  /** Sum of default tracks and column gaps in logical units (native float precision). */
  contentWidth: number;
  /** Pure measurement of supplied widths; rejects wrong count, holes, nonpositive or nonfinite tracks. */
  contentWidthFor(widths: readonly number[]): number;
}>;

export declare const collection: Readonly<{
  isKey(value: unknown): value is UiCollectionKey;
  /**
   * Filters and orders a coherent host snapshot by exact typed data keys.
   * Source and requested keys must each be unique; unknown requested keys are rejected.
   * Returns original item references in a new array; does not write host state.
   */
  project<T, K extends UiCollectionKey>(
    items: Iterable<T>, keyOf: (item: T) => K, orderedKeys: readonly NoInfer<K>[]
  ): T[];
  /**
   * IDs identify template types, not instances. Use one stable data key per sibling.
   * The normalized root is keyed by the collection and item identity. Renderers must be pure.
   */
  keyed<T, K extends UiCollectionKey, C = undefined>(
    id: string, keyOf: (item: T) => K, render: (item: T, key: K, context: C) => UiNode
  ): UiKeyedCollection<T, C>;
  /** Exact native direct-row key. Same UTF-16 and typed key grammar as Java UiVirtualCollectionKeys. */
  virtualKey(id: string, key: UiCollectionKey): string;
  /**
   * Materializes only the array delivered by the native virtual source. Host owns index, gap,
   * viewport extent and scroll; give the owner definite allocated width and height.
   * The returned SCROLL owner can bootstrap with an empty array. No offscreen state retention.
   */
  virtual<T, K extends UiCollectionKey, C = undefined>(
    id: string, axis: "x" | "y", keyOf: (item: T) => K,
    render: (item: T, key: K, context: C) => UiChildInput
  ): UiVirtualCollection<T, C>;
  /**
   * Fixed tracks; native flow performs measurement and assignment. Each row is keyed by data identity.
   * Cells clip overflow and keep interactive descendants independent. Not a virtualized grid.
   */
  table<T, K extends UiCollectionKey, C = undefined>(
    id: string, keyOf: (item: T) => K, columns: readonly UiTableColumn<T, K, C>[], options?: UiTableOptions
  ): UiTable<T, C>;
  /**
   * Shares declared columns and optional host width snapshots between Header and Body.
   * Allocate both at the same content origin and at least contentWidth (or contentWidthFor(widths)) usable width.
   * Mount Header outside Body; native index owns row gap, measurement, scroll and item projection.
   * Width updates preserve keys; host must supply the same snapshot to both, and coordinate measurement invalidation.
   */
  virtualTable<T, K extends UiCollectionKey, C = undefined>(
    id: string, keyOf: (item: T) => K, columns: readonly UiTableColumn<T, K, C>[], options?: UiVirtualTableOptions
  ): UiVirtualTable<T, C>;
  /** Visible preorder; data keys must be globally unique (visible duplicates are checked). Expansion is host-owned. */
  tree<T, K extends UiCollectionKey, C = undefined>(
    id: string, keyOf: (item: T) => K, definition: UiTreeDefinition<T, K, C>
  ): UiTree<T, K, C>;
  /**
   * Renders only the native window of an authoritative flattened visible preorder.
   * Use virtualKey(id, key) for the native index. No parent or offscreen rows are required.
   * Expansion is published by the host; row actions do not mutate a JS expansion store.
   */
  virtualTree<T, K extends UiCollectionKey, C = undefined>(
    id: string, keyOf: (item: T) => K, definition: UiVirtualTreeDefinition<T, K, C>
  ): UiVirtualTree<T, C, K>;
  /**
   * Branch changes replace the selected subtree; null removes it. Reordering active slots
   * preserves their authored identity. No branch state is stored in this authoring API.
   */
  branch<C = undefined, B extends string = string>(
    id: string, branches: Readonly<Record<B, (context: C) => UiNode>>
  ): UiConditionalBranch<B, C>;
}>;

/** @internal Read-only membership set returned by readKeySet. */
export type UiKeySet = Readonly<{ has(key: UiCollectionKey): boolean }>;
/** @internal Transient read-side membership shared by choice and tree presentations.
 * Rejects non-arrays, invalid keys and duplicates; an empty array returns a shared empty set. */
export declare function readKeySet(value: readonly UiCollectionKey[], label: string): UiKeySet;
