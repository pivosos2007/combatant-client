/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiMaterialMetadata, UiMaterialParameterMetadata, UiModifier } from './ui.js';

/** Authored value accepted for one metadata parameter kind. ARGB accepts a #RRGGBB/#AARRGGBB
 * string or packed integer; int accepts a signed 32-bit integer without fractional parts;
 * vector kinds require the exact readonly tuple length. Runtime validation enforces ranges. */
export type UiMaterialValue<P extends UiMaterialParameterMetadata> = P extends { kind: 'bool' } ? boolean
  : P extends { kind: 'argb' } ? number | `#${string}`
  : P extends { kind: 'vec2' } ? readonly [number, number]
  : P extends { kind: 'vec3' } ? readonly [number, number, number]
  : P extends { kind: 'vec4' } ? readonly [number, number, number, number]
  : number;
/** Names and value kinds come from the supplied native metadata, not a JS family table. */
export type UiMaterialOverrides<M extends UiMaterialMetadata> = Readonly<{
  [P in M['parameters'][number] as P['name']]?: UiMaterialValue<P>;
}>;
/** Detached normalized value: boolean remains boolean, ARGB/int are signed numbers (ARGB
 * was normalized from an optional string), floats are binary32 numbers, and vectors are
 * frozen exact-length readonly tuples of binary32 components. */
export type UiMaterialResolvedValue<P extends UiMaterialParameterMetadata> = P extends { kind: 'bool' } ? boolean
  : P extends { kind: 'vec2' } ? readonly [number, number]
  : P extends { kind: 'vec3' } ? readonly [number, number, number]
  : P extends { kind: 'vec4' } ? readonly [number, number, number, number]
  : number;
/** Sparse native values: float/int/ARGB parameters are numbers, boolean remains boolean,
 * and vectors are immutable exact-length tuples whose components satisfy the declared range. */
export type UiMaterialResolvedOverrides<M extends UiMaterialMetadata> = Readonly<{
  [P in M['parameters'][number] as P['name']]?: UiMaterialResolvedValue<P>;
}>;
export type UiMaterialAuthoring<M extends UiMaterialMetadata> = Readonly<{
  metadata: UiMaterialMetadata;
  /** Sparse detached overrides; absent parameters use current native defaults. Colors are signed ARGB and floats are binary32. */
  overrides(values?: UiMaterialOverrides<M>): UiMaterialResolvedOverrides<M>;
  /**
   * Captures sparse values on an owner-bound panel, row, column or stack.
   * Apply through ui.modify or component modifiers. Leaves the authored paint,
   * key, events, children and unrelated metadata unchanged. Does not select a
   * native family, bind resources or authorize publication; the owner must admit it.
   * An omitted record explicitly selects native defaults. Independent gradient border
   * paint is allowed; variable-stop background paint is not admitted.
   * @throws TypeError for invalid values or conflicting root declarations.
   * @throws RangeError for values outside the native float domain or parameter range.
   */
  background(values?: UiMaterialOverrides<M>): UiModifier;
  /**
   * Captures sparse overrides on a SHAPE node for the keyed owner projection.
   * The exact node path must admit a current native material definition. The
   * shape's existing solid or inline paint remains its fill; an independently
   * admitted gradient stroke can coexist. Variable-stop fill is not supported
   * with this material route, regardless of modifier order. This does not select a native family or grant access.
   * @throws TypeError for an incompatible node kind or invalid declaration.
   * @throws RangeError for invalid parameter values.
   */
  shape(values?: UiMaterialOverrides<M>): UiModifier;
}>;
export declare const materials: Readonly<{
  /** Compile up to 256 editable parameters from detached metadata. Parameter and
   * range lists must be dense arrays containing only indexed data fields.
   * Recompile on metadata replacement. The returned object is not a native
   * definition, resource lease, input permission or mounted capability. */
  define<const M extends UiMaterialMetadata>(metadata: M): UiMaterialAuthoring<M>;
}>;
