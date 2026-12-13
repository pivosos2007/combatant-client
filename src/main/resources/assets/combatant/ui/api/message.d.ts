/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiChildInput, UiInlineStyle, UiNode } from './ui.js';
import type { UiPanelRegion, UiRegionStyles } from './presentation.js';

export type UiMessageOptions = Readonly<{
  key: string;
  width: number;
  height: number;
  direction?: 'row' | 'column';
  flowStyle?: UiInlineStyle;
  contentStyle?: UiInlineStyle;
  mediaStyle?: UiInlineStyle;
  regionStyles?: UiRegionStyles<Exclude<UiPanelRegion, 'root'>>;
  /** All descendants must be passive. */
  background?: UiChildInput;
  media?: UiChildInput;
  heading?: UiChildInput;
  body?: UiChildInput;
  /** Independent native controls; no action dispatch occurs while rendering. */
  actions?: UiChildInput;
}>;

export declare const message: Readonly<{
  /** Composes a fixed outer frame with native flow and retained panel regions. */
  surface(options: UiMessageOptions): UiNode;
}>;
