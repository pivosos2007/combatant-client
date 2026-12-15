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

// BEGIN GENERATED MOUNTED SCALAR CONTRACT
// Generated from tools/ui-script-compiler/ui.schema.json; run generateUiApiContract to update.
export type UiScalarUnit = "scalar" | "px" | "rad" | "s";
export type UiScalarDestinationUnits = Readonly<{
  runtimeOpacity: "scalar";
  intrinsicWidth: "px";
  intrinsicHeight: "px";
}>;
export type UiScalarDestination = keyof UiScalarDestinationUnits;
export type UiScalarDestinationUnit<D extends UiScalarDestination> = UiScalarDestinationUnits[D];
export type UiScalarOpcode = 0 | 1 | 2 | 3 | 4 | 5 | 6 | 7 | 8 | 9 | 10 | 11 | 12;
export type UiScalarBindings =
  | readonly [UiNamedScalarBinding]
  | readonly [UiNamedScalarBinding, UiNamedScalarBinding]
  | readonly [UiNamedScalarBinding, UiNamedScalarBinding, UiNamedScalarBinding];
// END GENERATED MOUNTED SCALAR CONTRACT
declare const scalarExpressionBrand: unique symbol;
/** Immutable, cold native expression reference; carries no snapshot, value or owner capability. */
export type UiScalarExpression<U extends UiScalarUnit = UiScalarUnit> = Readonly<{
  unit: U;
  [scalarExpressionBrand]: true;
}>;
export type UiScalarSourceSchema = Readonly<Record<string, Readonly<{field: number; unit: UiScalarUnit}>>>;
export type UiScalarSources<S extends UiScalarSourceSchema> = Readonly<{
  [K in keyof S]: UiScalarExpression<S[K]['unit']>;
}>;
export type UiScalarDescriptor<D extends UiScalarDestination = UiScalarDestination> = Readonly<{
  destination: D;
  inputs: readonly (readonly [field: number, unit: UiScalarUnit])[];
  instructions: readonly (readonly [opcode: UiScalarOpcode, a: number, b: number, c: number, value: number, unit: UiScalarUnit])[];
}>;
/** Detached component metadata. Keep the corresponding finite fallback prop. */
export type UiScalarMetadata<D extends UiScalarDestination = UiScalarDestination> = Readonly<{
  nativeScalar: UiScalarDescriptor<D>;
  nativeScalars?: never;
}>;
export type UiNamedScalarBinding = {
  [D in UiScalarDestination]: Readonly<{id: string; destination: D; expression: UiScalarExpression<UiScalarDestinationUnit<D>>}>;
}[UiScalarDestination];
export type UiScalarSetMetadata = Readonly<{
  nativeScalar?: never;
  nativeScalars: readonly Readonly<{id: string; declaration: UiScalarDescriptor}>[];
}>;
type Scalar = UiScalarExpression<'scalar'>;
export interface UiMountedScalarAuthoring {
  /** Define once against explicit host double-field indices and units. */
  sources<const S extends UiScalarSourceSchema>(fields: S): UiScalarSources<S>;
  literal(value: number): Scalar;
  literal<U extends UiScalarUnit>(value: number, unit: U): UiScalarExpression<U>;
  negate<U extends UiScalarUnit>(a: UiScalarExpression<U>): UiScalarExpression<U>;
  abs<U extends UiScalarUnit>(a: UiScalarExpression<U>): UiScalarExpression<U>;
  add<U extends UiScalarUnit>(a: UiScalarExpression<U>, b: UiScalarExpression<NoInfer<U>>): UiScalarExpression<U>;
  subtract<U extends UiScalarUnit>(a: UiScalarExpression<U>, b: UiScalarExpression<NoInfer<U>>): UiScalarExpression<U>;
  multiply<U extends UiScalarUnit>(a: UiScalarExpression<U>, b: Scalar): UiScalarExpression<U>;
  multiply<U extends UiScalarUnit>(a: Scalar, b: UiScalarExpression<U>): UiScalarExpression<U>;
  divide<U extends UiScalarUnit>(a: UiScalarExpression<U>, b: Scalar): UiScalarExpression<U>;
  divide<U extends UiScalarUnit>(a: UiScalarExpression<U>, b: UiScalarExpression<NoInfer<U>>): Scalar;
  min<U extends UiScalarUnit>(a: UiScalarExpression<U>, b: UiScalarExpression<NoInfer<U>>): UiScalarExpression<U>;
  max<U extends UiScalarUnit>(a: UiScalarExpression<U>, b: UiScalarExpression<NoInfer<U>>): UiScalarExpression<U>;
  clamp<U extends UiScalarUnit>(value: UiScalarExpression<U>, lower: UiScalarExpression<NoInfer<U>>, upper: UiScalarExpression<NoInfer<U>>): UiScalarExpression<U>;
  lerp<U extends UiScalarUnit>(from: UiScalarExpression<U>, to: UiScalarExpression<NoInfer<U>>, fraction: Scalar): UiScalarExpression<U>;
  smoothstep<U extends UiScalarUnit>(lower: UiScalarExpression<U>, upper: UiScalarExpression<NoInfer<U>>, value: UiScalarExpression<NoInfer<U>>): Scalar;
  /** Compile once for the admitted source. Keep a finite fallback prop and omit metadata
   * during bootstrap or retirement. The singleton's local identity is `nativeScalar`. */
  bind<D extends UiScalarDestination>(destination: D, expression: UiScalarExpression<UiScalarDestinationUnit<NoInfer<D>>>): UiScalarMetadata<D>;
  /** Compile one nonempty declaration set for a single source. IDs and destinations must be unique.
   * Keep each finite fallback prop. Omit metadata to remove all writers; do not merge with bind().
   * A new ID cannot take a live destination before acknowledged removal. */
  bindAll(bindings: UiScalarBindings): UiScalarSetMetadata;
}

type UiMountedDependency<S extends UiMountedSchema> = Extract<keyof S, string>;
type UiMountedDependencies<S extends UiMountedSchema> = readonly [UiMountedDependency<S>, ...UiMountedDependency<S>[]];
type UiMountedDependencyValues<S extends UiMountedSchema, K extends UiMountedDependencies<S>> = {
  -readonly [I in keyof K]: K[I] extends keyof S ? UiMountedFieldValues[S[K[I]]] : never;
};
/** A pure render-time selector; undefined when the host projection is not published. */
export type UiMountedSelector<R, Row extends boolean = false> = Row extends true
  ? (props: Readonly<Record<string, unknown>>, completeRowKey: string) => R | undefined
  : (props: Readonly<Record<string, unknown>>) => R | undefined;

/** A host-declared projection. Read returns the original snapshot, or null until it is published.
 * Only the record envelope is checked by read; each field reader validates its own value on access. */
export type UiMountedProjection<S extends UiMountedSchema, Row extends boolean = false> = Readonly<{
  readers: UiMountedReaders<S>;
  read: Row extends true
    ? (props: Readonly<Record<string, unknown>>, completeRowKey: string) => UiMountedProps<UiMountedReaders<S>> | null
    : (props: Readonly<Record<string, unknown>>) => UiMountedProps<UiMountedReaders<S>> | null;
  /** Declare once. Read only the chosen fields in order from the current host snapshot.
   * Compute runs only when invoked during JS evaluation with a present source; no memo,
   * subscription, native execution or effect lifecycle. Return undefined for an absent source. */
  select<const K extends UiMountedDependencies<S>, R>(fields: K,
    compute: (...values: UiMountedDependencyValues<S, NoInfer<K>>) => R): UiMountedSelector<R, Row>;
}>;

/** Host-projected fields: an indexed double is also a native scalar expression source. */
export type UiMountedProgramSchema = Readonly<Record<string, UiMountedFieldKind | Readonly<{field: number; unit: UiScalarUnit}>>>;
export type UiMountedProgramKinds<S extends UiMountedProgramSchema> = {
  readonly [K in keyof S]: S[K] extends UiMountedFieldKind ? S[K] : 'double';
};
export type UiMountedProgramInputs<S extends UiMountedProgramSchema> = {
  readonly [K in keyof S as S[K] extends {unit: UiScalarUnit} ? K : never]:
    S[K] extends {unit: infer U extends UiScalarUnit} ? UiScalarExpression<U> : never;
};
export type UiMountedProgramBinding = {
  [D in UiScalarDestination]: Readonly<{
    destination: D;
    expression: UiScalarExpression<UiScalarDestinationUnit<D>>;
    /** Finite native float fallback, retained even while the source is absent. */
    fallback: number;
  }>;
}[UiScalarDestination];
export type UiMountedProgramAttributes = Readonly<{
  props: Readonly<Partial<Record<UiScalarDestination, number>>>;
  meta: UiScalarSetMetadata | Readonly<{nativeScalar?: never; nativeScalars?: never}>;
}>;
/** Ordinary node init. The program alone authors its claimed fallback slots and scalar metadata. */
export type UiMountedProgramInit = Readonly<{
  props?: Readonly<Record<string, unknown>> | null;
  meta?: (Readonly<Record<string, unknown>> & {nativeScalar?: never; nativeScalars?: never}) | null;
}>;
type UiMountedInitBag<I, K extends PropertyKey> = K extends keyof I ? NonNullable<I[K]> : {};
export type UiMountedAppliedInit<I> = Readonly<Omit<I, 'props' | 'meta'> & {
  props: Readonly<UiMountedInitBag<I, 'props'> & UiMountedProgramAttributes['props']>;
  meta: Readonly<UiMountedInitBag<I, 'meta'> & UiMountedProgramAttributes['meta']>;
}>;
export type UiMountedPreparedInit<I, Row extends boolean> = Row extends true
  ? (props: Readonly<Record<string, unknown>>, completeRowKey: string) => UiMountedAppliedInit<I>
  : (props: Readonly<Record<string, unknown>>) => UiMountedAppliedInit<I>;
export type UiMountedProgram<S extends UiMountedProgramSchema, Row extends boolean = false> =
  UiMountedProjection<UiMountedProgramKinds<S>, Row> & Readonly<{
    /** Reuse one of two immutable attribute snapshots based on the exact source's presence.
     * Spread into a stable keyed native node; preserve its fallback props on retirement. */
    attributes: Row extends true
      ? (props: Readonly<Record<string, unknown>>, completeRowKey: string) => UiMountedProgramAttributes
      : (props: Readonly<Record<string, unknown>>) => UiMountedProgramAttributes;
    /** Compose current node init with the program. Preserve unrelated props, meta, style,
     * events and children; reject competing writers even during bootstrap. No mutation. */
    apply: Row extends true
      ? <I extends object>(props: Readonly<Record<string, unknown>>, init: I & UiMountedProgramInit, completeRowKey: string) => UiMountedAppliedInit<I>
      : <I extends object>(props: Readonly<Record<string, unknown>>, init: I & UiMountedProgramInit) => UiMountedAppliedInit<I>;
    /** Prepare invariant node init once; the reader reuses two shallow immutable results.
     * Do not pass frame-local values or mutable nested data that must be snapshotted. */
    prepare<I extends object>(init: I & UiMountedProgramInit): UiMountedPreparedInit<I, Row>;
  }>;

export declare const mounted: Readonly<{
  /**
   * Names and kinds must correspond to the host's projected fields. Define at module
   * scope and read from the current ctx.props. The result holds no native state or
   * subscriptions; existing tracked reads and owner publication checks remain in force.
   * Supply explicit bootstrap props before the native binding is mounted.
   */
  define<const S extends UiMountedSchema>(fields: S): UiMountedReaders<S>;
  /** Exact prop name supplied by the owner SourceDefinition. Missing means bootstrap or retirement. */
  project<const S extends UiMountedSchema>(address: Readonly<{name: string; prefix?: never}>, fields: S): UiMountedProjection<S>;
  /** Prefix supplied by the owner VirtualRowSource. Read with the complete native row key,
   * e.g. collection.virtualKey(id, itemKey). No discovery, source capability or local state. */
  project<const S extends UiMountedSchema>(address: Readonly<{prefix: string; name?: never}>, fields: S): UiMountedProjection<S, true>;
  /** Compile once at module scope against one host-declared fixed source. Declaration keys are local writer IDs. */
  program<const S extends UiMountedProgramSchema>(address: Readonly<{name: string; prefix?: never}>, fields: S,
    build: (inputs: UiMountedProgramInputs<NoInfer<S>>) => Readonly<Record<string, UiMountedProgramBinding>>): UiMountedProgram<S>;
  /** One reusable program for virtual rows; each row needs its own native-granted complete key. */
  program<const S extends UiMountedProgramSchema>(address: Readonly<{prefix: string; name?: never}>, fields: S,
    build: (inputs: UiMountedProgramInputs<NoInfer<S>>) => Readonly<Record<string, UiMountedProgramBinding>>): UiMountedProgram<S, true>;
  readonly scalar: Readonly<UiMountedScalarAuthoring>;
}>;
