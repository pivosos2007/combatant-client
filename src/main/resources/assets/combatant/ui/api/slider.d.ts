/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiButtonDefinition, UiButtonPresentation, UiButtonSlot, UiValueControlProps } from './control.js';
import type { UiRangeProjection } from './range.js';
import type { UiActionRef, UiSemanticComponent, UiSemanticOptions, UiSemanticScope } from './ui.js';

export type UiSliderProps = UiValueControlProps<number> & {
  min: number;
  max: number;
  /** Primary native activation request; not a change callback. */
  onClick: UiActionRef;
  onSecondaryClick?: never;
  onAuxiliaryClick?: never;
};
export type UiSliderDefinition<P extends object> = {
  motions?: UiButtonDefinition<'action', Record<never, never>>['motions'];
  /** disabled includes read-only and equal bounds. value remains the raw host display value. */
  present(props: Readonly<P & UiSliderProps & UiSemanticOptions<UiButtonSlot>>,
    projection: UiRangeProjection, scope: UiSemanticScope<UiButtonSlot>): UiButtonPresentation;
};
export declare const slider: Readonly<{
  /** One native click owner, one semantic identity, and passive presentation descendants. */
  define<P extends object = Record<never, never>>(id: string, definition: UiSliderDefinition<P>):
    UiSemanticComponent<P & UiSliderProps, UiButtonSlot>;
}>;
