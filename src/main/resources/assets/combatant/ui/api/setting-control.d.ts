/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import type { UiInt64, UiNode, UiSemanticOptions, UiSemanticScope } from './ui.js';
import type { UiSettingView, UiSettingUnavailable, UiSettingScalarKind, UiCompositeCatalogState, UiCatalogColorChannelProps, UiCollectionSettingKind } from './settings.js';
import type { UiColorChannel } from './color-control.js';
import type { UiVirtualCollectionProps } from './collection.js';

export type UiSettingPointerPhase = 'pointerClick' | 'dragBegin' | 'dragUpdate' | 'dragEnd';
/** Each phase is a distinct union member, including when extracted by phase. */
export type UiSettingPointerEvent<K extends UiSettingPointerPhase = UiSettingPointerPhase> = {
  [P in K]: Readonly<{
    type: P; action: string; button: number; x: number; y: number; localX: number; localY: number;
    width: number; height: number;
  }>
}[K];
/** Detached owner input delivered to the module's settingEdit(ctx) callback. */
export type UiSettingControlEvent = UiSettingPointerEvent | Readonly<{
  /** Combatant physical key ID and layout-dependent shortcut key. */
  type: 'keyDown'; action: string; physicalKey: number; shortcutKey: number;
  modifiers: number; repeat: boolean; width: number; height: number;
}> | Readonly<{
  /** Single native keyboard activation; no pointer coordinates, button or repeat. */
  type: 'activate'; action: string; physicalKey: number; shortcutKey: number;
  modifiers: number; width: number; height: number;
}> | Readonly<{
  /** Committed Unicode text. Physical key presses and transient IME preedit are not text. */
  type: 'textInput'; action: string; text: string;
}>;

/** Exact i64 values decode as numbers within the safe integer range, otherwise as bigint. */
export type UiSettingEditId = UiInt64;
/** Complete proposal; every authorized option exactly once, in any input order. */
export type UiBooleanGroupProposal = readonly (readonly [key: string, enabled: boolean])[];
/** Scalar kinds accepted by the current native edit codec. The host chooses the binding kind. */
export type UiSettingWireScalarMap = Readonly<{
  boolean: boolean; i32: number; i64: UiSettingEditId; f32: number; f64: number; text: string;
}>;
export type UiSettingWireScalarKind = keyof UiSettingWireScalarMap;
export type UiSettingScalarApply<K extends UiSettingWireScalarKind = UiSettingWireScalarKind> = {
  [P in UiSettingWireScalarKind]: readonly ['apply', UiSettingEditId, UiSettingEditId, UiSettingEditId, P, UiSettingWireScalarMap[P]]
}[K];
/** Null is an explicit invalid preview that clears the native draft, not a no-command result. */
export type UiSettingScalarPreview<K extends UiSettingWireScalarKind = UiSettingWireScalarKind> = {
  [P in UiSettingWireScalarKind]: readonly ['preview', UiSettingEditId, UiSettingEditId, UiSettingEditId, P, UiSettingWireScalarMap[P] | null]
}[K];
/** Straight signed Java ARGB fallback bits, independent of the animated rainbow sample. */
export type UiColorSettingProposal = Readonly<{ argb: number; rainbow: boolean }>;
export type UiColorSettingSnapshot = UiColorSettingProposal & Readonly<{ supportsAlpha: boolean }>;
/** Null override inherits the native fallback; the fallback itself is not part of this proposal. */
export type UiColorListEntry = Readonly<{ id: string; override: UiColorSettingProposal | null }>;
export type UiColorListSnapshot = Readonly<{
  entries: readonly UiColorListEntry[]; fallback: UiColorSettingProposal; supportsAlpha: boolean;
  listRevision: UiSettingEditId; fallbackRevision: UiSettingEditId;
}>;
export type UiCooldownRule = Readonly<{
  id: string; enabled: boolean; seconds: number; uses: number; windowSeconds: number;
  scope: 'always' | 'pvp_only' | 'pvp_grace';
  trigger: 'interact_accept' | 'consume_finish' | 'totem_pop';
  blockMode: 'none' | 'cooldown' | 'window' | 'any';
}>;
export type UiGradientStop = UiColorSettingProposal & Readonly<{ id: string; position: number }>;
/** Ordered stops with stable unique IDs, endpoints at 0 and 1 and angle in degrees [0,360]. */
export type UiGradientSettingProposal = Readonly<{
  enabled: boolean; angleDegrees: number; stops: readonly UiGradientStop[];
}>;
export type UiGradientSettingSnapshot = UiGradientSettingProposal & Readonly<{
  maxStops: number; supportsAlpha: boolean; supportsRainbow: boolean;
}>;
export type UiSettingCompositeSnapshotMap = Readonly<{
  color: UiColorSettingSnapshot; 'string-list': readonly string[];
  'color-list': UiColorListSnapshot; 'cooldown-rules': readonly UiCooldownRule[];
  gradient: UiGradientSettingSnapshot;
}>;
export type UiSettingCompositeProposalMap = Readonly<{
  color: UiColorSettingProposal; 'string-list': readonly string[];
  'color-list': readonly UiColorListEntry[]; 'cooldown-rules': readonly UiCooldownRule[];
  gradient: UiGradientSettingProposal;
}>;
type UiColorWire = readonly [argb: number, rainbow: boolean];
export type UiSettingCompositeWireMap = Readonly<{
  color: UiColorWire; 'string-list': readonly string[];
  'color-list': readonly (readonly [id: string, override: UiColorWire | null])[];
  'cooldown-rules': readonly (readonly [id: string, enabled: boolean, seconds: number, uses: number,
    windowSeconds: number, scope: UiCooldownRule['scope'], trigger: UiCooldownRule['trigger'],
    blockMode: UiCooldownRule['blockMode']])[];
  gradient: readonly [enabled: boolean, angleDegrees: number,
    stops: readonly (readonly [id: string, position: number, argb: number, rainbow: boolean])[]];
}>;
export type UiSettingCompositeKind = keyof UiSettingCompositeSnapshotMap;
export type UiSettingCompositeApply<K extends UiSettingCompositeKind = UiSettingCompositeKind> = {
  [P in UiSettingCompositeKind]: readonly ['apply', UiSettingEditId, UiSettingEditId, UiSettingEditId, P, UiSettingCompositeWireMap[P]]
}[K];
export type UiSettingCompositePreview<K extends UiSettingCompositeKind = UiSettingCompositeKind> = {
  [P in UiSettingCompositeKind]: readonly ['preview', UiSettingEditId, UiSettingEditId, UiSettingEditId, P, UiSettingCompositeWireMap[P] | null]
}[K];
export type UiSettingBegin = readonly ['begin', UiSettingEditId, UiSettingEditId, UiSettingEditId];
export type UiSettingFinish<O extends 'commit' | 'cancel'> = {
  [P in O]: readonly [P, UiSettingEditId, UiSettingEditId, UiSettingEditId]
}[O];
export type UiBooleanGroupApply = readonly ['apply', UiSettingEditId, UiSettingEditId, UiSettingEditId,
  'boolean-group', UiBooleanGroupProposal];
/** The native codec also admits a null group Preview to clear the active draft. */
export type UiBooleanGroupPreview = readonly ['preview', UiSettingEditId, UiSettingEditId, UiSettingEditId,
  'boolean-group', UiBooleanGroupProposal | null];
/** Begin/apply operand is expected model revision; preview/commit/cancel operand is edit ID.
 * Apply requires an idle binding and is not admitted for drag events. */
export type UiSettingEditCommand = UiSettingBegin | UiSettingFinish<'commit' | 'cancel'> |
  UiSettingScalarApply | UiSettingScalarPreview | UiSettingCompositeApply | UiSettingCompositePreview |
  UiBooleanGroupApply | UiBooleanGroupPreview;

/** Semantic result from UiSettingBinding.Result, not the callback delivery status. */
export type UiSettingEditResult = 'PREVIEWED' | 'COMMITTED' | 'CANCELLED' | 'STALE' | 'UNAVAILABLE' |
  'READ_ONLY' | 'INVALID' | 'NO_PREVIEW' | 'FAILED' | 'BEGUN' | 'OUT_OF_ORDER' | 'BUSY';
/** Terminal CachedUiScriptRuntime.SettingEditStatus. PENDING is never projected to a callback. */
export type UiSettingEditStatus = 'DELIVERED' | 'NO_COMMAND' | 'BUSY' | 'BACKPRESSURE' | 'STALE' |
  'UNAVAILABLE' | 'FAILED' | 'RETIRED';
/** A delivered command has a complete native reply, including failures at model admission.
 * reply.editId is nonzero only for a successful Begin, not for successful Preview. */
export type UiSettingEditReceipt = Readonly<{
  status: 'DELIVERED'; bindingId: UiSettingEditId; sequence: UiSettingEditId;
  acceptedThrough: UiSettingEditId; result: UiSettingEditResult; editId: UiSettingEditId;
}> | Readonly<{
  status: Exclude<UiSettingEditStatus, 'DELIVERED'>;
  bindingId?: never; sequence?: never; acceptedThrough?: never; result?: never; editId?: never;
}>;
/** The catalog publishes or removes the three receipt fields together. Rejected replay/busy
 * commands do not replace the last admitted receipt. Unavailable views expose no receipt. */
export type UiSettingCatalogReceipt = Readonly<{
  receiptSequence: UiSettingEditId;
  receiptResult: Exclude<UiSettingEditResult, 'OUT_OF_ORDER' | 'BUSY'>;
  receiptEditId: UiSettingEditId;
}> | Readonly<{ receiptSequence?: never; receiptResult?: never; receiptEditId?: never }>;

/** Fresh detached input for settingEdit(ctx), independent of the last visual publication.
 * The correlation fields and values are sampled from the same authoritative binding read.
 * Use revision for apply/begin and editId for a multi-phase operation. An active command
 * requires sequence > editId, including across the safe integer transport boundary. */
export type UiSettingCallbackProps<T = boolean | number | bigint | string | Readonly<Record<string, boolean>> |
  UiSettingCompositeSnapshotMap[UiSettingCompositeKind]> = Readonly<{
  controlKey: string; componentId: UiSettingEditId; event: UiSettingControlEvent;
  bindingId: UiSettingEditId; sequence: UiSettingEditId; revision: UiSettingEditId; editId: UiSettingEditId;
  committed: T; display: T; editing: boolean; writable: true;
  previousReceipt?: UiSettingEditReceipt;
}>;

/** Only an admitted primary drag update reaches a proposal callback. */
export type UiSettingDragUpdateProps<T> = Omit<UiSettingCallbackProps<T>, 'event' | 'editing'> & Readonly<{
  event: UiSettingPointerEvent<'dragUpdate'> & Readonly<{button: 0}>;
  editing: true;
}>;
export type UiSettingDragCommand<P extends UiSettingScalarPreview | UiSettingCompositePreview> =
  UiSettingBegin | P | UiSettingFinish<'commit' | 'cancel'>;

/** Focused native input; no raw GLFW mapping, synthetic focus event or IME preedit. */
export type UiSettingFocusedInputProps<T> = Omit<UiSettingCallbackProps<T>, 'event'> & Readonly<{
  event: Extract<UiSettingControlEvent, {type: 'keyDown' | 'textInput'}>;
}>;
/** Apply is idle-only, Preview is active-only. Begin/Commit/Cancel require a non-repeated
 * keyDown; textInput carries committed text and can only apply or preview a complete value. */
export type UiSettingFocusedDecision<T> = Readonly<{type: 'apply'; value: T}> |
  Readonly<{type: 'preview'; value: T | null}> | Readonly<{type: 'begin' | 'commit' | 'cancel'}>;
export type UiSettingFocusedCommand<A extends UiSettingScalarApply | UiSettingCompositeApply,
  P extends UiSettingScalarPreview | UiSettingCompositePreview> = A | UiSettingDragCommand<P>;

/** Stable reason codes, suitable for translation by the presentation kit. UNAVAILABLE is
 * returned by the helper for missing/retired/unknown projections, never an exposed option. */
export type UiSettingOptionAccess = 'WRITABLE' | 'MODEL_READ_ONLY' | 'HOST_READ_ONLY' | 'GROUP_READ_ONLY';

/** Read-only whole-group model state, available only for an explicitly authorized mounted group. */
export type UiBooleanGroupState = Readonly<{
  available: true; writable: boolean; editing: boolean;
  bindingId: UiSettingEditId; revision: UiSettingEditId; acceptedThrough: UiSettingEditId; editId: UiSettingEditId;
  committed: Readonly<Record<string, boolean>>; display: Readonly<Record<string, boolean>>;
  /** One decision per authorized group member; can change independently of model revision. */
  optionAccess: Readonly<Record<string, UiSettingOptionAccess>>;
}> & UiSettingCatalogReceipt | UiSettingUnavailable | null;

/** Scalar catalog presentation facet. Correlation is not needed to render; the native
 * producer publishes the three receipt fields together when an admitted reply exists.
 * Bootstrap and redaction expose no receipt. */
export type UiScalarCatalogState<K extends UiSettingScalarKind> =
  (UiSettingView<K> & Readonly<{ available: true }> & UiSettingCatalogReceipt) |
  (UiSettingUnavailable & Readonly<{receiptSequence?: never; receiptResult?: never; receiptEditId?: never}>) | null;
export type UiBooleanSettingState = UiScalarCatalogState<'boolean'>;
export type UiCatalogTogglePresentation = Readonly<{ selected: boolean; disabled: boolean; onClick: string }>;

/** Shared slider uses a finite binary64 display; exact i64 is not admitted. */
export type UiCatalogSliderKind = 'int' | 'float' | 'double';
export type UiCatalogSliderState<K extends UiCatalogSliderKind> = UiScalarCatalogState<K>;
export type UiCatalogSliderProps<K extends UiCatalogSliderKind> = Readonly<{
  state: UiCatalogSliderState<K>;
  /** Ordered native bounds: signed i32, exact finite f32, or finite f64 for the declared kind. */
  min: number; max: number;
}>;
export type UiCatalogSliderPresentation = Readonly<{
  value: number; min: number; max: number; readOnly: boolean; disabled: boolean;
  editing: boolean; onClick: string;
}>;
type UiCatalogSliderReserved = { [K in 'state' | keyof UiCatalogSliderPresentation |
  'onSecondaryClick' | 'onAuxiliaryClick']?: never };

export type UiCatalogTextState = UiScalarCatalogState<'string'>;
export type UiCatalogTextPresentation = Readonly<{
  /** Committed model value, not the current draft. */
  value: string; text: string; editing: boolean; readOnly: boolean; disabled: boolean; onFocus: string;
}>;
type UiCatalogTextReserved = { [K in 'state' | keyof UiCatalogTextPresentation | 'onClick' |
  'onSecondaryClick' | 'onAuxiliaryClick']?: never };


export type UiCatalogCompositePresentation<K extends UiSettingCompositeKind> = Readonly<{
  committed: UiSettingCompositeSnapshotMap[K]; value: UiSettingCompositeSnapshotMap[K];
  editing: boolean; readOnly: boolean; disabled: boolean; onClick: string;
}>;
type UiCompositeReserved = { [K in 'state' | keyof UiCatalogCompositePresentation<UiSettingCompositeKind> |
  'onSecondaryClick' | 'onAuxiliaryClick']?: never };
export type UiCatalogColorPresentation<C extends UiColorChannel> =
  Omit<UiCatalogColorChannelProps, 'channel'> & Readonly<{channel: C}>;
type UiCatalogColorReserved = UiCompositeReserved & { [K in keyof UiCatalogColorChannelProps]?: never };
export type UiCatalogGradientStopPosition = UiCatalogSliderPresentation & Readonly<{
  stopId: string; min: 0; max: 1; argb: number; rainbow: boolean;
}>;
type UiCatalogGradientStopReserved = UiCompositeReserved & UiCatalogSliderReserved &
  { [K in keyof UiCatalogGradientStopPosition]?: never };
export type UiCatalogGradientStopColorPresentation<C extends UiColorChannel> =
  UiCatalogColorPresentation<C> & Readonly<{stopId: string}>;
type UiCatalogGradientStopColorReserved = UiCatalogColorReserved & {stopId?: never};
export type UiCatalogColorListEntryPresentation<C extends UiColorChannel> =
  UiCatalogColorPresentation<C> & Readonly<{entryId: string; inherited: boolean}>;
type UiCatalogColorListEntryReserved = UiCatalogColorReserved & {entryId?: never; inherited?: never};

/** Explicit ordered presentation intents, not model permissions. Member keys and intents are unique. */
export type UiCompositeActionMember = Readonly<{
  key: string; intent: string; disabled: boolean; selected?: boolean;
}>;
export type UiCatalogCompositeActionsProps<K extends UiSettingCompositeKind> = Readonly<{
  state: UiCompositeCatalogState<K>; members: readonly UiCompositeActionMember[];
}>;
export type UiCatalogCompositeActionPresentation<K extends UiSettingCompositeKind> =
  UiCatalogCompositePresentation<K> & Readonly<{key: string; intent: string; selected?: boolean}>;
type UiCompositeActionsReserved = UiCompositeReserved & {members?: never; intent?: never; selected?: never};
/** Row keys are stable within the owner; member keys are local to each row. Intents remain unique across rows. */
export type UiCompositeActionRow<R = unknown> = Readonly<{
  key: string; data: R; members: readonly UiCompositeActionMember[];
}>;
export type UiCatalogCompositeRowsProps<K extends UiSettingCompositeKind, R> = Readonly<{
  state: UiCompositeCatalogState<K>; rows: readonly UiCompositeActionRow<R>[];
}>;

/** Window-local presentation only; native owns access and the complete collection. */
export type UiVirtualCompositeAccess = (Readonly<{available: true; writable: boolean; editing: boolean}> |
  UiSettingUnavailable) & Readonly<{committed?: never; display?: never}> | null;
/** Native window row data only. Project action members in the declaration, not in the host transport. */
export type UiVirtualCompositeRow<R = unknown> = Readonly<{key: string; data: R; members?: never}>;
export type UiCatalogVirtualCompositeRowsProps<R> = Readonly<{
  access: UiVirtualCompositeAccess; rows: readonly UiVirtualCompositeRow<R>[];
  viewportStyle?: UiVirtualCollectionProps<UiVirtualCompositeRow<R>>['style'];
  viewportClass?: string; scrollbar?: boolean; wheelStep?: number; smoothScroll?: boolean;
  state?: never; children?: never; slots?: never;
}>;
export type UiCatalogVirtualCompositeActionPresentation = Omit<
  UiCatalogCompositeActionPresentation<UiCollectionSettingKind>, 'committed' | 'value'>;

export type UiSettingReadOnlyAccess = Exclude<UiSettingOptionAccess, 'WRITABLE'>;
/** Localized host presentation strings; no model or permission authority. */
export type UiSettingReadOnlyReasons = Readonly<Record<UiSettingReadOnlyAccess, string>>;
export type UiCatalogGroupProps = Readonly<{
  state: UiBooleanGroupState;
  options: readonly string[];
  reasons: UiSettingReadOnlyReasons;
}>;
export type UiCatalogGroupMember = UiCatalogTogglePresentation & Readonly<{
  key: string;
}> & (Readonly<{access: 'WRITABLE'; readOnly: false; reason: null}> |
      Readonly<{access: UiSettingReadOnlyAccess; readOnly: true; reason: string}>);

/** Presentation declaration only; the native host supplies the model and permissions. */
export declare const settingControl: Readonly<{
  /** Builds an opaque activation intent on the same native setting slot. */
  action(hops: number, argument: string): string;
  /** One binding for a passive semantic shell, even with multiple descendant controls.
   * Native catalog must authorize CLICK mode; actual hops are checked by lexical dispatch. */
  defineActions<P extends object, S extends string = string>(defaults: Partial<P>,
    present: (props: Readonly<P & UiSemanticOptions<S> & { key: string }>, scope: UiSemanticScope<S>,
              action: (hops: number, argument: string) => string) => UiNode
  ): (props: P & UiSemanticOptions<S> & { key: string }) => UiNode;
  /** A stable passive CLICK owner; the kit is omitted until the authorized state is available.
   * The returned kit root must preserve the supplied controlled state and action. */
  defineToggle<P extends object, S extends string = string>(hops: number, defaults: Partial<P> & { state?: never },
    present: (props: Readonly<P & UiSemanticOptions<S> & { key: string; state: UiBooleanSettingState }>,
              scope: UiSemanticScope<S>, controlled: UiCatalogTogglePresentation) => UiNode
  ): (props: P & UiSemanticOptions<S> & { key: string; state: UiBooleanSettingState }) => UiNode;
  /** A stable passive CLICK owner for an ordered subset of the authorized group.
   * The returned kit root uses controlled.key as its outer semantic key. Unknown options are omitted.
   * Localized reasons are required for visible read-only members; editing disables writable members separately. */
  defineGroup<P extends object, S extends string = string>(hops: number,
    defaults: Partial<P> & { state?: never; options?: never; reasons?: never },
    present: (props: Readonly<P & UiSemanticOptions<S> & { key: string } & UiCatalogGroupProps>,
              scope: UiSemanticScope<S>, controlled: UiCatalogGroupMember) => UiNode
  ): (props: P & UiSemanticOptions<S> & { key: string } & UiCatalogGroupProps) => UiNode;
  /** Single SettingControl owner for a shared slider kit. The host supplies ordered bounds and
   * declares its input mode. Unavailable state mounts an inert root without calling the kit.
   * Active editing preserves activation; native capture and model normalization remain authoritative. */
  defineSlider<K extends UiCatalogSliderKind, P extends object, S extends string = string>(kind: K, hops: number,
    defaults: Partial<P> & UiCatalogSliderReserved,
    present: (props: Readonly<P & UiSemanticOptions<S> & { key: string } & UiCatalogSliderProps<K>>,
              scope: UiSemanticScope<S>, controlled: UiCatalogSliderPresentation) => UiNode
  ): (props: P & UiSemanticOptions<S> & { key: string } & UiCatalogSliderProps<K>) => UiNode;
  /** Single SettingControl owner for the shared text field. The host declares TEXT mode and
   * claims the platform text-input area. A writable draft preserves the focus owner.
   * Unavailable state mounts an inert root without invoking the kit. */
  defineTextField<P extends object, S extends string = string>(hops: number,
    defaults: Partial<P> & UiCatalogTextReserved,
    present: (props: Readonly<P & UiSemanticOptions<S> & { key: string; state: UiCatalogTextState }>,
              scope: UiSemanticScope<S>, controlled: UiCatalogTextPresentation) => UiNode
  ): (props: P & UiSemanticOptions<S> & { key: string; state: UiCatalogTextState }) => UiNode;
  /** One native primary route for a complete composite view. The kit must preserve the controlled
   * action and disabled state, with passive decoration; native owns capture and writes. */
  defineComposite<K extends UiSettingCompositeKind, P extends object, S extends string = string>(
    kind: K, hops: number, defaults: Partial<P> & UiCompositeReserved,
    present: (props: Readonly<P & UiSemanticOptions<S> & {key: string; state: UiCompositeCatalogState<K>}>,
      scope: UiSemanticScope<S>, controlled: UiCatalogCompositePresentation<K>) => UiNode
  ): (props: P & UiSemanticOptions<S> & {key: string; state: UiCompositeCatalogState<K>}) => UiNode;
  /** Fixed channel and one native primary owner. Hue hint is supplied by the host. */
  defineColorChannel<C extends UiColorChannel, P extends object, S extends string = string>(
    channel: C, hops: number, defaults: Partial<P> & UiCatalogColorReserved,
    present: (props: Readonly<P & UiSemanticOptions<S> & {key: string; state: UiCompositeCatalogState<'color'>; hueHint: number}>,
      scope: UiSemanticScope<S>, controlled: UiCatalogColorPresentation<C>) => UiNode
  ): (props: P & UiSemanticOptions<S> & {key: string; state: UiCompositeCatalogState<'color'>; hueHint: number}) => UiNode;
  /** Fixed stop ID for one native GradientDeclaration / DRAG owner. Missing ID is inert;
   * changing the edited stop requires replacing the owner. Use dragComposite and
   * settings.gradientProposal with the same declared ID on fresh callback state. */
  defineGradientStopPosition<P extends object, S extends string = string>(
    stopId: string, hops: number, defaults: Partial<P> & UiCatalogGradientStopReserved,
    present: (props: Readonly<P & UiSemanticOptions<S> & {key: string; state: UiCompositeCatalogState<'gradient'>}>,
      scope: UiSemanticScope<S>, controlled: UiCatalogGradientStopPosition) => UiNode
  ): (props: P & UiSemanticOptions<S> & {key: string; state: UiCompositeCatalogState<'gradient'>}) => UiNode;
  /** Fixed stop and channel for one native GradientDeclaration / DRAG owner.
   * Hue hint is host data. Changing target/channel requires retiring the old owner.
   * Use colorControl.pointerProposal and settings.gradientProposal on fresh callback state. */
  defineGradientStopColorChannel<C extends UiColorChannel, P extends object, S extends string = string>(
    stopId: string, channel: C, hops: number, defaults: Partial<P> & UiCatalogGradientStopColorReserved,
    present: (props: Readonly<P & UiSemanticOptions<S> & {key: string; state: UiCompositeCatalogState<'gradient'>; hueHint: number}>,
      scope: UiSemanticScope<S>, controlled: UiCatalogGradientStopColorPresentation<C>) => UiNode
  ): (props: P & UiSemanticOptions<S> & {key: string; state: UiCompositeCatalogState<'gradient'>; hueHint: number}) => UiNode;
  /** Fixed entry and channel for one native ColorListDeclaration / DRAG owner.
   * Inherited rows show the current fallback without creating an override. The
   * callback builds a complete replacement from fresh committed state. */
  defineColorListEntryChannel<C extends UiColorChannel, P extends object, S extends string = string>(
    entryId: string, channel: C, hops: number, defaults: Partial<P> & UiCatalogColorListEntryReserved,
    present: (props: Readonly<P & UiSemanticOptions<S> & {key: string; state: UiCompositeCatalogState<'color-list'>; hueHint: number}>,
      scope: UiSemanticScope<S>, controlled: UiCatalogColorListEntryPresentation<C>) => UiNode
  ): (props: P & UiSemanticOptions<S> & {key: string; state: UiCompositeCatalogState<'color-list'>; hueHint: number}) => UiNode;
  /** Passive CLICK-only catalog owner for direct semantic button kits in supplied order.
   * Omit all members on bootstrap/redaction; disable them while read-only or editing.
   * The returned kit uses controlled.key as its outer key and preserves its action and selection. */
  defineCompositeActions<K extends UiSettingCompositeKind, P extends object, S extends string = string>(
    kind: K, hops: number, defaults: Partial<P> & UiCompositeActionsReserved,
    present: (props: Readonly<P & UiSemanticOptions<S> & {key: string} & UiCatalogCompositeActionsProps<K>>,
      scope: UiSemanticScope<S>, controlled: UiCatalogCompositeActionPresentation<K>) => UiNode
  ): (props: P & UiSemanticOptions<S> & {key: string} & UiCatalogCompositeActionsProps<K>) => UiNode;
  /** Eager passive primitive rows under the same CLICK owner. Row decoration owns no input;
   * row wrappers add no semantic hop. Keys are stable and intents unique across the owner. */
  defineCompositeRows<K extends UiSettingCompositeKind, R, P extends object, S extends string = string>(
    kind: K, hops: number, defaults: Partial<P> & UiCompositeActionsReserved & {rows?: never},
    presentRow: (props: Readonly<P & UiSemanticOptions<S> & {key: string} & UiCatalogCompositeRowsProps<K, R>>,
      scope: UiSemanticScope<S>, row: UiCompositeActionRow<R>) => UiNode | null,
    presentMember: (props: Readonly<P & UiSemanticOptions<S> & {key: string} & UiCatalogCompositeRowsProps<K, R>>,
      scope: UiSemanticScope<S>, row: UiCompositeActionRow<R>, controlled: UiCatalogCompositeActionPresentation<K>) => UiNode
  ): (props: P & UiSemanticOptions<S> & {key: string} & UiCatalogCompositeRowsProps<K, R>) => UiNode;
  /** Native projected window inside one CLICK catalog owner. The viewport adds one semantic hop.
   * Supply only visible rows and access flags from the same source revision; unavailable requires
   * an empty window. Project members once per visible row from its host data/policy; no
   * precomputed action descriptors or complete committed/display collection are transported. */
  defineCompositeVirtualRows<R, P extends object, S extends string = string>(
    kind: UiCollectionSettingKind, id: string, hops: number,
    defaults: Partial<P> & UiCompositeActionsReserved & {rows?: never; access?: never},
    projectMembers: (row: UiVirtualCompositeRow<R>) => readonly UiCompositeActionMember[],
    presentRow: (props: Readonly<P & UiSemanticOptions<S> & {key: string} & UiCatalogVirtualCompositeRowsProps<R>>,
      scope: UiSemanticScope<S>, row: UiVirtualCompositeRow<R>) => UiNode | null,
    presentMember: (props: Readonly<P & UiSemanticOptions<S> & {key: string} & UiCatalogVirtualCompositeRowsProps<R>>,
      scope: UiSemanticScope<S>, row: UiVirtualCompositeRow<R>, controlled: UiCatalogVirtualCompositeActionPresentation) => UiNode
  ): (props: P & UiSemanticOptions<S> & {key: string} & UiCatalogVirtualCompositeRowsProps<R>) => UiNode;
  /** Reads the opaque argument from an idle primary callback. Null for other phases or no intent.
   * The author resolves the intent against committed data; native admission remains authoritative. */
  primaryIntent(props: UiSettingCallbackProps): string | null;
  /** Resolve remove/step from a fresh idle primary activation and the full committed source.
   * Missing targets, wrong kinds and no-op/boundary moves emit no command. Native policy owns admission. */
  applyCollectionIntent<K extends UiCollectionSettingKind>(props: UiSettingCallbackProps<NoInfer<UiSettingCompositeSnapshotMap[K]>>,
    kind: K): UiSettingCompositeApply<K> | null;
  /** Derives a whole-group Apply from the exact admitted option action and fresh callback. */
  toggleGroupOption(props: UiSettingCallbackProps<Readonly<Record<string, boolean>>>): UiBooleanGroupApply | null;
  /** Click/key/text atomic replacement. No drag Apply, coercion of i64, or model-side normalization. */
  applyScalar<K extends UiSettingWireScalarKind>(props: UiSettingCallbackProps<NoInfer<UiSettingWireScalarMap[K]>>,
    kind: K, value: NoInfer<UiSettingWireScalarMap[K]>): UiSettingScalarApply<K> | null;
  /** Uses the authoritative revision and a zero editId. For drag, only dragBegin is accepted. */
  beginEdit(props: UiSettingCallbackProps): UiSettingBegin | null;
  /** Uses the current positive editId. Null/invalid values clear the native draft; no command is emitted
   * for an invalid context or phase. For drag, only dragUpdate is accepted. */
  previewScalar<K extends UiSettingWireScalarKind>(props: UiSettingCallbackProps<NoInfer<UiSettingWireScalarMap[K]>>,
    kind: K, value: NoInfer<UiSettingWireScalarMap[K]> | null): UiSettingScalarPreview<K> | null;
  /** Complete semantic replacement; read-only capability and fallback metadata are never encoded. */
  applyComposite<K extends UiSettingCompositeKind>(props: UiSettingCallbackProps<NoInfer<UiSettingCompositeSnapshotMap[K]>>,
    kind: K, value: NoInfer<UiSettingCompositeProposalMap[K]>): UiSettingCompositeApply<K> | null;
  /** Invalid/null proposal clears an admitted draft; invalid callback or phase emits no command. */
  previewComposite<K extends UiSettingCompositeKind>(props: UiSettingCallbackProps<NoInfer<UiSettingCompositeSnapshotMap[K]>>,
    kind: K, value: NoInfer<UiSettingCompositeProposalMap[K]> | null): UiSettingCompositePreview<K> | null;
  /** Single-owner captured drag; proposal runs only on a valid UPDATE. END commits only after a
   * matching delivered PREVIEWED receipt, otherwise cancels. Native still verifies final geometry. */
  dragScalar<K extends UiSettingWireScalarKind>(props: UiSettingCallbackProps<NoInfer<UiSettingWireScalarMap[K]>>,
    kind: K, propose: (props: UiSettingDragUpdateProps<NoInfer<UiSettingWireScalarMap[K]>>) =>
      NoInfer<UiSettingWireScalarMap[K]> | null): UiSettingDragCommand<UiSettingScalarPreview<K>> | null;
  /** Same phase router for complete semantic composite proposals; null clears the native draft. */
  dragComposite<K extends UiSettingCompositeKind>(props: UiSettingCallbackProps<NoInfer<UiSettingCompositeSnapshotMap[K]>>,
    kind: K, propose: (props: UiSettingDragUpdateProps<NoInfer<UiSettingCompositeSnapshotMap[K]>>) =>
      NoInfer<UiSettingCompositeProposalMap[K]> | null): UiSettingDragCommand<UiSettingCompositePreview<K>> | null;
  /** Focused scalar keyboard/TEXT router. The editor decides one complete semantic operation
   * or null. Native owns focus, draft admission, cancellation and writes. */
  focusedScalar<K extends UiSettingWireScalarKind>(props: UiSettingCallbackProps<NoInfer<UiSettingWireScalarMap[K]>>,
    kind: K, decide: (props: UiSettingFocusedInputProps<NoInfer<UiSettingWireScalarMap[K]>>) =>
      UiSettingFocusedDecision<NoInfer<UiSettingWireScalarMap[K]>> | null):
    UiSettingFocusedCommand<UiSettingScalarApply<K>, UiSettingScalarPreview<K>> | null;
  /** Same router for complete semantic composite proposals. No local edit session is retained. */
  focusedComposite<K extends UiSettingCompositeKind>(props: UiSettingCallbackProps<NoInfer<UiSettingCompositeSnapshotMap[K]>>,
    kind: K, decide: (props: UiSettingFocusedInputProps<NoInfer<UiSettingCompositeSnapshotMap[K]>>) =>
      UiSettingFocusedDecision<NoInfer<UiSettingCompositeProposalMap[K]>> | null):
    UiSettingFocusedCommand<UiSettingCompositeApply<K>, UiSettingCompositePreview<K>> | null;
  /** Native ownership, last-preview validation and write admission remain authoritative. */
  commitEdit(props: UiSettingCallbackProps): UiSettingFinish<'commit'> | null;
  cancelEdit(props: UiSettingCallbackProps): UiSettingFinish<'cancel'> | null;
  /** Derives one Boolean Apply from a fresh defineToggle callback; never from rendered state. */
  toggleBoolean(props: UiSettingCallbackProps<boolean>): UiSettingScalarApply<'boolean'> | null;
  /** Derives one whole-group Apply from authoritative callback values; Java rechecks permissions. */
  toggleOption(props: UiSettingCallbackProps<Readonly<Record<string, boolean>>>, key: string): UiBooleanGroupApply | null;
  /** Fail-closed presentation helper for an A2 choice/kit's disabled state and reason. */
  optionAccess(state: UiBooleanGroupState | undefined, key: string): UiSettingOptionAccess | 'UNAVAILABLE';
  define<P extends object, S extends string = string>(
    defaults: Partial<P>,
    present: (props: Readonly<P & UiSemanticOptions<S> & { key: string }>,
              scope: UiSemanticScope<S>, action: '@mounted.settingEdit') => UiNode
  ): (props: P & UiSemanticOptions<S> & { key: string }) => UiNode;
  /** Wrap a semantic kit root. H is the number of collapsed kit identities (1–255).
   * Native admission rejects any mismatch between H and the committed lexical chain. */
  defineKit<H extends number, P extends object, S extends string = string>(
    hops: H, defaults: Partial<P>,
    present: (props: Readonly<P & UiSemanticOptions<S> & { key: string }>,
              scope: UiSemanticScope<S>, action: `@mounted.${H}.settingEdit`) => UiNode
  ): (props: P & UiSemanticOptions<S> & { key: string }) => UiNode;
}>;
