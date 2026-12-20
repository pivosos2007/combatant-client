/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiNode } from '../../api/ui.js';

/** One assignment row addressed by its stable binding context. */
export type UiConfigAssignmentRow = Readonly<{
  context: string;
  label: string;
  description: string;
}>;

/** Localized labels supplied by the config host. Missing keys render empty. */
export type UiConfigAssignmentsLabels = Readonly<Record<string, string>>;

/** Theme palette overrides supplied by the config host. */
export type UiConfigAssignmentsColors = Readonly<Record<string, string>>;

/** Existing host props remain optional so old hosts keep working before a rebuild. */
export type UiConfigAssignmentsProps = Readonly<{
  labels?: UiConfigAssignmentsLabels;
  colors?: UiConfigAssignmentsColors;
  rows?: readonly UiConfigAssignmentRow[];
  profileName?: string;
  context?: string;
  value?: string;
  fieldEditing?: boolean;
  fieldDisabled?: boolean;
  local?: boolean;
  currentAvailable?: boolean;
  currentLabel?: string;
  editingExisting?: boolean;
  pendingRemoval?: boolean;
  assignedSummary?: string;
  saveLabel?: string;
  canSave?: boolean;
  canCancel?: boolean;
  canRemove?: boolean;
}>;

/** Render context used by the retained clickgui host. */
export type UiConfigAssignmentsContext = Readonly<{
  props?: UiConfigAssignmentsProps;
  width?: number;
  height?: number;
}>;

/** Render the profile-scoped bindings editor; rows remain keyed by context. */
export function render(ctx: UiConfigAssignmentsContext): UiNode;
