/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import type { UiNode, UiSemanticOptions, UiSemanticScope } from './ui.js';
import type { UiSettingView, UiSettingUnavailable } from './settings.js';

/** Detached owner input delivered to the module's settingEdit(ctx) callback. */
export type UiSettingControlEvent = Readonly<{
  type: 'pointerClick' | 'dragBegin' | 'dragUpdate' | 'dragEnd';
  action: string; button: number; x: number; y: number; localX: number; localY: number;
  width: number; height: number;
}> | Readonly<{
  /** Combatant physical key ID and layout-dependent shortcut key, not GLFW codes. */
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
export type UiSettingEditId = bigint | number;
/** Complete proposal; every authorized option exactly once, in any input order. */
export type UiBooleanGroupProposal = readonly (readonly [key: string, enabled: boolean])[];
/** Scalar kinds accepted by the current native edit codec. The host chooses the binding kind. */
export type UiSettingWireScalarMap = Readonly<{
  boolean: boolean; i32: number; i64: UiSettingEditId; f32: number; f64: number; text: string;
}>;
export type UiSettingWireScalarKind = keyof UiSettingWireScalarMap;
export type UiSettingScalarApply<K extends UiSettingWireScalarKind = UiSettingWireScalarKind> = {
  [P in K]: readonly ['apply', UiSettingEditId, UiSettingEditId, UiSettingEditId, P, UiSettingWireScalarMap[P]]
}[K];
/** Null is an explicit invalid preview that clears the native draft, not a no-command result. */
export type UiSettingScalarPreview<K extends UiSettingWireScalarKind = UiSettingWireScalarKind> = {
  [P in K]: readonly ['preview', UiSettingEditId, UiSettingEditId, UiSettingEditId, P, UiSettingWireScalarMap[P] | null]
}[K];
export type UiSettingBegin = readonly ['begin', UiSettingEditId, UiSettingEditId, UiSettingEditId];
export type UiSettingFinish<O extends 'commit' | 'cancel'> = readonly [O, UiSettingEditId, UiSettingEditId, UiSettingEditId];
/** Begin/apply operand is expected model revision; preview/commit/cancel operand is edit ID.
 * Apply requires an idle binding and is not admitted for drag events. */
export type UiSettingEditCommand = UiSettingBegin | UiSettingFinish<'commit' | 'cancel'> |
  UiSettingScalarApply | UiSettingScalarPreview |
  readonly ['preview' | 'apply', UiSettingEditId, UiSettingEditId, UiSettingEditId, 'boolean-group', UiBooleanGroupProposal];

/** Fresh detached input for settingEdit(ctx), independent of the last visual publication.
 * The correlation fields and values are sampled from the same authoritative binding read.
 * Use revision for apply/begin and editId for a multi-phase operation. */
export type UiSettingCallbackProps<T = boolean | number | bigint | string | Readonly<Record<string, boolean>>> = Readonly<{
  controlKey: string; componentId: UiSettingEditId; event: UiSettingControlEvent;
  bindingId: UiSettingEditId; sequence: UiSettingEditId; revision: UiSettingEditId; editId: UiSettingEditId;
  committed: T; display: T; editing: boolean; writable: true;
  previousReceipt?: Readonly<{ status: string; bindingId?: UiSettingEditId; sequence?: UiSettingEditId;
    acceptedThrough?: UiSettingEditId; result?: string; editId?: UiSettingEditId }>;
}>;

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
  receiptSequence?: UiSettingEditId; receiptResult?: string; receiptEditId?: UiSettingEditId;
}> | Readonly<{ available: false; writable: false; editing: false }> | null;

/** Scalar catalog projection; null is the unmounted bootstrap/retirement state. */
export type UiBooleanSettingState = (UiSettingView<'boolean'> & Readonly<{ available: true }>) | UiSettingUnavailable | null;
export type UiCatalogTogglePresentation = Readonly<{ selected: boolean; disabled: boolean; onClick: string }>;

/** Shared slider uses a finite binary64 display; exact i64 is not admitted. */
export type UiCatalogSliderKind = 'int' | 'float' | 'double';
export type UiCatalogSliderState<K extends UiCatalogSliderKind> =
  (UiSettingView<K> & Readonly<{ available: true }>) | UiSettingUnavailable | null;
export type UiCatalogSliderProps<K extends UiCatalogSliderKind> = Readonly<{
  state: UiCatalogSliderState<K>; min: number; max: number;
}>;
export type UiCatalogSliderPresentation = Readonly<{
  value: number; min: number; max: number; readOnly: boolean; disabled: boolean;
  editing: boolean; onClick: string;
}>;

export type UiCatalogTextState = (UiSettingView<'string'> & Readonly<{ available: true }>) | UiSettingUnavailable | null;
export type UiCatalogTextPresentation = Readonly<{
  /** Committed model value, not the current draft. */
  value: string; text: string; editing: boolean; readOnly: boolean; disabled: boolean; onFocus: string;
}>;
type UiCatalogTextReserved = { [K in 'state' | keyof UiCatalogTextPresentation | 'onClick' |
  'onSecondaryClick' | 'onAuxiliaryClick']?: never };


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
    defaults: Partial<P> & { state?: never; min?: never; max?: never },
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
  /** Derives a whole-group Apply from the exact admitted option action and fresh callback. */
  toggleGroupOption(props: UiSettingCallbackProps<Readonly<Record<string, boolean>>>): UiSettingEditCommand | null;
  /** Click/key/text atomic replacement. No drag Apply, coercion of i64, or model-side normalization. */
  applyScalar<K extends UiSettingWireScalarKind>(props: UiSettingCallbackProps<NoInfer<UiSettingWireScalarMap[K]>>,
    kind: K, value: NoInfer<UiSettingWireScalarMap[K]>): UiSettingScalarApply<K> | null;
  /** Uses the authoritative revision and a zero editId. For drag, only dragBegin is accepted. */
  beginEdit(props: UiSettingCallbackProps): UiSettingBegin | null;
  /** Uses the current positive editId. Null/invalid values clear the native draft; no command is emitted
   * for an invalid context or phase. For drag, only dragUpdate is accepted. */
  previewScalar<K extends UiSettingWireScalarKind>(props: UiSettingCallbackProps<NoInfer<UiSettingWireScalarMap[K]>>,
    kind: K, value: NoInfer<UiSettingWireScalarMap[K]> | null): UiSettingScalarPreview<K> | null;
  /** Native ownership, last-preview validation and write admission remain authoritative. */
  commitEdit(props: UiSettingCallbackProps): UiSettingFinish<'commit'> | null;
  cancelEdit(props: UiSettingCallbackProps): UiSettingFinish<'cancel'> | null;
  /** Derives one Boolean Apply from a fresh defineToggle callback; never from rendered state. */
  toggleBoolean(props: UiSettingCallbackProps<boolean>): UiSettingEditCommand | null;
  /** Derives one whole-group Apply from authoritative callback values; Java rechecks permissions. */
  toggleOption(props: UiSettingCallbackProps<Readonly<Record<string, boolean>>>, key: string): UiSettingEditCommand | null;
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
