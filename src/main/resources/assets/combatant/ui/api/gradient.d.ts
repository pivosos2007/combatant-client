/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import type { UiResolvedColor } from './paint.js';
import type { UiModifier } from './ui.js';

/** Domain fraction, not a percent integer. Omitted/null positions use native stop placement. */
export type UiGradientFractionStop = Readonly<{color: UiResolvedColor; at?: number | null}>;
/** Native calc-like position: fraction + logical pixels / gradient basis in logical units.
 * Both fields may be signed. Supported by non-repeating linear and radial domains only. */
export type UiGradientLengthPosition = Readonly<{fraction: number; px: number}>;
export type UiGradientStop = Readonly<{color: UiResolvedColor; at?: number | UiGradientLengthPosition | null}>;
export type UiGradientSpread = 'pad' | 'repeat';
export type UiGradientInterpolation = 'straight-srgb' | 'premultiplied-srgb' | 'premultiplied-linear-srgb';
type Sampling = Readonly<{spread?: UiGradientSpread; interpolation?: UiGradientInterpolation}>;
type Linear = Readonly<{angle: number; offset: number}>;
type Radial = Readonly<{centerX: number; centerY: number; radiusX: number; radiusY: number}>;
type Conic = Readonly<{centerX: number; centerY: number; angle: number}>;
type Descriptor<K extends string, D, P = number | null, S extends UiGradientSpread = UiGradientSpread> = Readonly<
  D & Omit<Required<Sampling>, 'spread'> & {spread: S; kind: K;
    stops: readonly Readonly<{color: UiResolvedColor; at: P}>[]}>;
type LengthDescriptor<K extends string, D> = Descriptor<K, D, number | UiGradientLengthPosition | null, 'pad'>;
type PadSampling = Omit<Sampling, 'spread'> & {readonly spread?: 'pad'};
export type UiGradientDescriptor = Descriptor<'linear', Linear> | LengthDescriptor<'linear', Linear> |
  Descriptor<'radial', Radial> | LengthDescriptor<'radial', Radial> | Descriptor<'conic', Conic>;

/** Detached paint declarations for explicitly admitted native box and shape paint slots.
 * Stops are authored in order (1–256); equal positions make hard stops. Repeat requires
 * a positive resolved period. Positions may be outside [0,1]. Non-repeating linear/radial
 * stops may use {fraction, px}; the actual geometry resolves mixed positions, including
 * size-dependent rejection. Nonzero values that underflow binary32 are rejected.
 * No resource handles or arbitrary shader references are exposed. */
export declare const gradient: Readonly<{
  /** 0° points right, 90° down; offset is in logical UI units. */
  linear(stops: readonly UiGradientFractionStop[], options?: Partial<Linear> & Sampling): Descriptor<'linear', Linear>;
  linear(stops: readonly UiGradientStop[], options?: Partial<Linear> & PadSampling): LengthDescriptor<'linear', Linear>;
  /** Center and positive radii are fractions of reference width/height. */
  radial(stops: readonly UiGradientFractionStop[], options?: Partial<Radial> & Sampling): Descriptor<'radial', Radial>;
  radial(stops: readonly UiGradientStop[], options?: Partial<Radial> & PadSampling): LengthDescriptor<'radial', Radial>;
  /** 0° points up; angles increase clockwise. Center uses reference fractions. */
  conic(stops: readonly UiGradientFractionStop[], options?: Partial<Conic> & Sampling): Descriptor<'conic', Conic>;
  /** Replaces box background color in the admitted native slot. Incompatible with
   * material background overrides in either modifier order. Apply through ui.modify. */
  background(value: UiGradientDescriptor): UiModifier;
  /** Replaces box stroke color; native style.strokeWidth supplies inside border thickness. */
  border(value: UiGradientDescriptor): UiModifier;
  /** Replaces a shape fill in the keyed owner-admitted surface tree. Native admission
   * supports flexible boxes, primitives and compound SDFs, not arbitrary named shapes.
   * Do not mix with explicit fill, inline fill gradients/reactions, or material
   * overrides/modes. An independently admitted stroke remains separate. */
  fill(value: UiGradientDescriptor): UiModifier;
  /** Independent shape stroke; native strokeWidth supplies thickness. Requires its own
   * owner grant and the same supported geometry, without explicit/legacy stroke paint. */
  stroke(value: UiGradientDescriptor): UiModifier;
}>;
