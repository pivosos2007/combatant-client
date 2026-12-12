/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiButtonDefinition, UiButtonPresentation, UiButtonSlot, UiValueControlProps } from './control.js';
import type { UiHsva, UiResolvedColor } from './paint.js';
import type { UiPointerAxis, UiPointerGeometry } from './range.js';
import type { UiColorSettingSnapshot, UiColorSettingProposal } from './setting-control.js';
import type { UiActionRef, UiSemanticComponent, UiSemanticOptions, UiSemanticScope } from './ui.js';

export type UiColorChannel = 'hue' | 'alpha' | 'area';
export type UiColorProjection = Readonly<UiHsva & {
  hex: UiResolvedColor;
  alphaByte: number;
  opaque: UiResolvedColor;
  transparent: UiResolvedColor;
  hueColor: UiResolvedColor;
  hueFraction: number;
  alphaFraction: number;
  /** SV coordinates in [0,1], with brightness increasing upwards. */
  areaX: number;
  areaY: number;
}>;
export type UiColorControlProps = UiValueControlProps<number> & {
  /** value is the resolved signed Java ARGB int, not a writable color setting. */
  channel: UiColorChannel;
  /** Finite host hint in degrees for achromatic RGB. */
  hueHint: number;
  supportsAlpha: boolean;
  onClick: UiActionRef;
  onSecondaryClick?: never;
  onAuxiliaryClick?: never;
};
export type UiColorControlDefinition<P extends object> = {
  motions?: UiButtonDefinition<'action', Record<never, never>>['motions'];
  present(props: Readonly<P & UiColorControlProps & UiSemanticOptions<UiButtonSlot>>,
    projection: UiColorProjection, scope: UiSemanticScope<UiButtonSlot>): UiButtonPresentation;
};
export declare const colorControl: Readonly<{
  /** Stateless straight ARGB projection. Hue and alpha use the shared paint color math. */
  project(value: number, hueHint: number): UiColorProjection;
  /** Pure hue/alpha proposal; preserves the stored rainbow flag and unaffected bytes. */
  pointerProposal(snapshot: UiColorSettingSnapshot, channel: 'hue' | 'alpha', hueHint: number,
    geometry: UiPointerGeometry, axis?: UiPointerAxis, reverse?: boolean): UiColorSettingProposal | null;
  /** Default orientation for any channel; SV increases saturation rightward and brightness upward. */
  pointerProposal(snapshot: UiColorSettingSnapshot, channel: UiColorChannel, hueHint: number,
    geometry: UiPointerGeometry): UiColorSettingProposal | null;
  /** Host controls the channel, action and all editing. Use a stable key per channel. */
  define<P extends object = Record<never, never>>(id: string, definition: UiColorControlDefinition<P>):
    UiSemanticComponent<P & UiColorControlProps, UiButtonSlot>;
}>;
