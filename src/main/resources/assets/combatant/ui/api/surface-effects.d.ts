/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import type { UiNode, UiSemanticOptions, UiSemanticScope } from './ui.js';

/** Source operations use display RGB; alpha and coverage remain independent. */
export type UiSourceEffectRole = 'BACKGROUND' | 'CONTENT' | 'BORDER' | 'DECORATION';
export type UiSourceRgb = number | `#${string}`;
export type UiSourceResponse = Readonly<
  | { kind: 'mix'; rgb: number; strength: number }
  | { kind: 'opacity'; multiplier: number }
  | { kind: 'saturation' | 'brightness' | 'contrast'; factor: number }
  | { kind: 'invert'; strength: number }
  | { kind: 'duotone'; shadowRgb: number; highlightRgb: number; strength: number }
  | { kind: 'solarize'; threshold: number; softness: number; strength: number }
  | { kind: 'mask'; inverted: boolean }
>;
/** Coordinates are interpreted in the host-selected target, root-pixel or root-normalized space. */
export type UiSourceLinearField = Readonly<{ x0: number; y0: number; x1: number; y1: number;
  from: number; to: number; curve: 'LINEAR' | 'SMOOTH' }>;
export type UiSourceEffectRoles = Readonly<Partial<Record<UiSourceEffectRole, readonly UiSourceResponse[]>>>;
/** Detached policy description. It conveys no native permission or resource ownership. */
export type UiSourceEffectScope = Readonly<{ roles: UiSourceEffectRoles; field: UiSourceLinearField | null }>;

/** Selects an optional owner-authorized effect declaration by explicit stable semantic key.
 * Distinct nested effect scopes must lower to distinct native roots; same-root
 * composition is rejected before native publication. */
export declare const surfaceEffects: Readonly<{
  /** Source-only policy values compiled by the host using UiScriptSourceEffects. No GPU operation
   * is scheduled merely by constructing a value. The host supplies exact role/operation grants,
   * inheritance and coordinate space, then installs the existing semantic effect resolver. */
  source: Readonly<{
    /** RGB is #RRGGBB or 0..0xFFFFFF, strength is in [0,1]. */
    mix(rgb: UiSourceRgb, strength?: number): UiSourceResponse;
    opacity(multiplier: number): UiSourceResponse;
    /** Factors in [0,2]; one is identity. Saturation zero is display-space gray. */
    saturation(factor: number): UiSourceResponse;
    brightness(factor: number): UiSourceResponse;
    contrast(factor: number): UiSourceResponse;
    /** Inverts source RGB, not the framebuffer destination. */
    invert(strength?: number): UiSourceResponse;
    duotone(shadow: UiSourceRgb, highlight: UiSourceRgb, strength?: number): UiSourceResponse;
    /** Threshold, softness (half-width) and strength are in [0,1]. */
    solarize(threshold: number, softness?: number, strength?: number): UiSourceResponse;
    mask(inverted?: boolean): UiSourceResponse;
    /** Shared scalar ramp. Endpoints must remain distinct after native float conversion. */
    linear(x0: number, y0: number, x1: number, y1: number, from?: number, to?: number,
      curve?: UiSourceLinearField['curve']): UiSourceLinearField;
    /** At least one role, at most 64 total response steps. Empty role list is explicit NONE.
     * Null/omitted field is full coverage. Chains preserve authored order. */
    scope(roles: UiSourceEffectRoles, field?: UiSourceLinearField | null): UiSourceEffectScope;
  }>;
  define<P extends object, S extends string = string>(defaults: Partial<P> & { key?: never },
    present: (props: Readonly<P & UiSemanticOptions<S> & { key: string }>, scope: UiSemanticScope<S>) => UiNode
  ): (props: P & UiSemanticOptions<S> & { key: string }) => UiNode;
}>;
