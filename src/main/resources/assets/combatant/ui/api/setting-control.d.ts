/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import type { UiNode, UiSemanticOptions, UiSemanticScope } from './ui.js';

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
  /** Committed Unicode text. Physical key presses and transient IME preedit are not text. */
  type: 'textInput'; action: string; text: string;
}>;

/** Exact i64 values decode as numbers within the safe integer range, otherwise as bigint. */
export type UiSettingEditId = bigint | number;
/** Complete proposal; every authorized option exactly once, in any input order. */
export type UiBooleanGroupProposal = readonly (readonly [key: string, enabled: boolean])[];
/** Begin/apply operand is expected model revision; preview/commit/cancel operand is edit ID.
 * Apply requires an idle binding and is not admitted for drag events. */
export type UiSettingEditCommand =
  | readonly ['begin', UiSettingEditId, UiSettingEditId, UiSettingEditId]
  | readonly ['commit' | 'cancel', UiSettingEditId, UiSettingEditId, UiSettingEditId]
  | readonly ['preview' | 'apply', UiSettingEditId, UiSettingEditId, UiSettingEditId, 'boolean', boolean]
  | readonly ['preview' | 'apply', UiSettingEditId, UiSettingEditId, UiSettingEditId, 'i32' | 'f32' | 'f64', number]
  | readonly ['preview' | 'apply', UiSettingEditId, UiSettingEditId, UiSettingEditId, 'i64', UiSettingEditId]
  | readonly ['preview' | 'apply', UiSettingEditId, UiSettingEditId, UiSettingEditId, 'text', string]
  | readonly ['preview' | 'apply', UiSettingEditId, UiSettingEditId, UiSettingEditId, 'boolean-group', UiBooleanGroupProposal];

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
