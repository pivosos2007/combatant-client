/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiInt64 } from './ui.js';

/** Value kinds projected by a native UiMountedState.Definition. */
export type UiMountedFieldValues = Readonly<{
  /** Signed i64; the native transport uses number for safe integers and bigint otherwise. */
  long: UiInt64;
  /** Binary64, including nonfinite values and signed zero. */
  double: number;
  boolean: boolean;
  /** Effective palette profile ID; empty string means no named profile. */
  theme: string;
  /** Effective locale language tag. */
  locale: string;
  density: string;
  typography: string;
  reducedMotion: boolean;
  preview: boolean;
}>;
export type UiMountedFieldKind = keyof UiMountedFieldValues;
export type UiMountedSchema = Readonly<Record<string, UiMountedFieldKind>>;
export type UiMountedReaders<S extends UiMountedSchema> = Readonly<{
  [K in keyof S]: (props: Readonly<Record<K, UiMountedFieldValues[S[K]]>>) => UiMountedFieldValues[S[K]];
}>;
/** Flat snapshot props inferred from the readers, with no writable state capability. */
export type UiMountedProps<R extends Readonly<Record<string, (props: never) => unknown>>> = Readonly<{
  [K in keyof R]: ReturnType<R[K]>;
}>;

export declare const mounted: Readonly<{
  /**
   * Names and kinds must correspond to the host's projected fields. Define at module
   * scope and read from the current ctx.props. The result holds no native state or
   * subscriptions; existing tracked reads and owner publication checks remain in force.
   * Supply explicit bootstrap props before the native binding is mounted.
   */
  define<const S extends UiMountedSchema>(fields: S): UiMountedReaders<S>;
}>;
