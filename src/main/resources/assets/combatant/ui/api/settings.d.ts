/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import type { UiInt64 } from './ui.js';
import type { UiMountedActionRef } from './actions.js';
import type { UiBooleanGroupState, UiSettingOptionAccess, UiSettingCompositeKind,
  UiSettingCompositeSnapshotMap, UiSettingCompositeProposalMap, UiGradientSettingSnapshot,
  UiGradientSettingProposal, UiGradientStop, UiColorSettingProposal, UiSettingCatalogReceipt } from './setting-control.js';
import type { UiColorChannel } from './color-control.js';

export type UiSettingScalarMap = Readonly<{
  boolean: boolean;
  string: string;
  int: number;
  long: UiInt64;
  float: number;
  double: number;
}>;
export type UiSettingScalarKind = keyof UiSettingScalarMap;
/** The native view is null when unavailable; display may be an unnormalized draft while editing. */
export type UiSettingView<K extends UiSettingScalarKind> = Readonly<{
  revision: UiInt64;
  committed: UiSettingScalarMap[K];
  display: UiSettingScalarMap[K];
  editing: boolean;
  writable: boolean;
}>;
export type UiSettingUnavailable = Readonly<{ available: false; writable: false; editing: false }>;
/** Native catalog state: the kind is fixed by the host declaration, not embedded in the snapshot. */
export type UiCompositeCatalogView<K extends UiSettingCompositeKind> = Readonly<{
  available: true; writable: boolean; editing: boolean;
  bindingId: UiInt64; revision: UiInt64; acceptedThrough: UiInt64; editId: UiInt64;
  committed: UiSettingCompositeSnapshotMap[K]; display: UiSettingCompositeSnapshotMap[K];
}> & UiSettingCatalogReceipt;
export type UiCompositeCatalogState<K extends UiSettingCompositeKind> =
  UiCompositeCatalogView<K> | UiSettingUnavailable | null;
export type UiCollectionSettingKind = 'string-list' | 'color-list' | 'cooldown-rules';
/** Explicit full-source presentation policy; flags do not authorize a native write. */
export type UiCollectionRowPolicy = Readonly<{
  canRemove: boolean; canMoveEarlier: boolean; canMoveLater: boolean;
}>;
export type UiCollectionIntentOperation = Readonly<
  {type: 'remove'; id: string} | {type: 'step'; id: string; direction: 'earlier' | 'later'}
>;
/** Descriptor consumed by defineCompositeActions. */
export type UiCollectionRowAction = Readonly<{key: string; intent: string; disabled: boolean}>;
/** All IDs refer to the full source; null beforeId denotes append. Record replacement preserves ID. */
export type UiCollectionProposalOperation<T> = Readonly<
  { type: 'insert'; item: T; beforeId: string | null } |
  { type: 'remove'; id: string } |
  { type: 'replace'; id: string; item: T } |
  { type: 'move'; id: string; beforeId: string | null } |
  { type: 'step'; id: string; direction: 'earlier' | 'later' }
>;
/** Optional beforeId orders a hard edge at the same native float position.
 * Null appends to that run; omitted move anchor preserves the order when position is unchanged. */
export type UiGradientProposalOperation = Readonly<
  { type: 'set-enabled'; enabled: boolean } |
  { type: 'set-angle'; angleDegrees: number } |
  { type: 'insert'; stop: UiGradientStop; beforeId?: string | null } |
  { type: 'remove'; id: string } |
  { type: 'move'; id: string; position: number; beforeId?: string | null } |
  { type: 'recolor'; id: string; color: UiColorSettingProposal }
>;
/** Compatible with colorControl; value is the stored fallback ARGB, not an animated rainbow sample. */
export type UiCatalogColorChannelProps = Readonly<{
  value: number; rainbow: boolean; supportsAlpha: boolean; channel: UiColorChannel;
  hueHint: number; editing: boolean; readOnly: boolean; disabled: boolean; onClick: string;
}>;
export type UiSettingToggleProps<N extends string = string> = Readonly<{
  selected: boolean;
  disabled: boolean;
  onClick: UiMountedActionRef<N>;
}>;
/** Current shared stepper presents binary64 numbers, not arbitrary i64 values. */
export type UiSettingStepperKind = 'int' | 'float' | 'double';
export type UiSettingStepperView<K extends UiSettingStepperKind> = UiSettingView<K> & Readonly<{
  canIncrement: boolean;
  canDecrement: boolean;
}>;
export type UiSettingStepperProps<I extends string = string, D extends string = string> = Readonly<{
  value: number;
  disabled: boolean;
  readOnly: boolean;
  canIncrement: boolean;
  canDecrement: boolean;
  onIncrement: UiMountedActionRef<I>;
  onDecrement: UiMountedActionRef<D>;
}>;
/** Shared read-side policy projection; not a write capability. */
export declare function optionAccess(state: UiBooleanGroupState | undefined, key: string): UiSettingOptionAccess | 'UNAVAILABLE';
/** @internal Validates only the presentation facet, preserving the original snapshot reference. */
export declare function readCompositePresentation<K extends UiSettingCompositeKind>(kind: K,
  view: UiCompositeCatalogState<NoInfer<K>>): Pick<UiCompositeCatalogView<K>,
    'available' | 'writable' | 'editing' | 'committed' | 'display'> | null;
export declare const settings: Readonly<{
  /** Checks the scalar kind and snapshot invariants. Returns the original view, or null. */
  read<K extends UiSettingScalarKind>(kind: K, view: UiSettingView<NoInfer<K>> | UiSettingUnavailable | null): UiSettingView<K> | null;
  /** Checks the catalog envelope and shallow native payload shape. Returns the original view;
   * does not iterate collection entries or sample receipt fields. Full edit validation is separate. */
  readComposite<K extends UiSettingCompositeKind>(kind: K,
    view: UiCompositeCatalogState<NoInfer<K>>): UiCompositeCatalogView<K> | null;
  /** Constant-size projection of a single eager or virtual row; policy describes the full source.
   * IDs that cannot be represented in native action arguments omit their actions. */
  collectionRowActions<K extends UiCollectionSettingKind>(kind: K,
    row: UiSettingCompositeProposalMap[NoInfer<K>][number], policy: UiCollectionRowPolicy): readonly UiCollectionRowAction[];
  /** Parses a supported discrete intent for this declared kind; not an authorization token. */
  collectionIntentOperation(kind: UiCollectionSettingKind, intent: string): UiCollectionIntentOperation | null;
  /** Builds a complete ordered replacement from a full native payload, preferably callback.committed.
   * Null denotes invalid intent or no change; do not emit a command in that case.
   * Retained entries are borrowed readonly data; applyComposite validates and detaches the proposal. */
  collectionProposal<K extends UiCollectionSettingKind>(kind: K, snapshot: UiSettingCompositeSnapshotMap[NoInfer<K>],
    operation: UiCollectionProposalOperation<UiSettingCompositeProposalMap[NoInfer<K>][number]>):
    UiSettingCompositeProposalMap[K] | null;
  /** Builds a complete gradient proposal from a full native snapshot; no capability fields encoded.
   * Null means invalid intent. A valid no-op still returns a proposal for drag preview. */
  gradientProposal(snapshot: UiGradientSettingSnapshot, operation: UiGradientProposalOperation):
    UiGradientSettingProposal | null;
  /** Single channel presentation; reads display and access flags only, not committed or correlation fields.
   * Host controls activation, draft and capture. */
  catalogColorChannel(view: UiCompositeCatalogState<'color'>, channel: UiColorChannel,
    hueHint: number, action: string): UiCatalogColorChannelProps | null;
  catalogToggle(view: UiSettingView<'boolean'> | UiSettingUnavailable | null, action: string):
    Readonly<{selected: boolean; disabled: boolean; onClick: string}> | null;
  groupOption(state: UiBooleanGroupState | undefined, key: string, action: string):
    Readonly<{selected: boolean; disabled: boolean; onClick: string; access: UiSettingOptionAccess}> | null;
  /** Requires a native boolean toggle registration; omit the control when the result is null. */
  toggle<N extends string>(view: UiSettingView<'boolean'> | null, name: N, hops?: number): UiSettingToggleProps<N> | null;
  /** Requires two native step registrations. The native policy determines the proposed value. */
  stepper<K extends UiSettingStepperKind, I extends string, D extends string>(
    kind: K, view: UiSettingStepperView<NoInfer<K>> | null, incrementName: I, decrementName: D, hops?: number
  ): UiSettingStepperProps<I, D> | null;
}>;
