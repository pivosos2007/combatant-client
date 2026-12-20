/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import {
  render,
  type UiConfigAssignmentRow,
  type UiConfigAssignmentsContext,
  type UiConfigAssignmentsProps,
} from '../../src/main/resources/assets/combatant/ui/modules/clickgui/config_assignments.js';
import type { UiNode } from '../../src/main/resources/assets/combatant/ui/api/ui.js';

const rows: readonly UiConfigAssignmentRow[] = [
  { context: 'local:My World', label: 'My World', description: 'Singleplayer world' },
  { context: 'play.example.com:25565', label: 'play.example.com:25565', description: 'Server' },
];
const labels: Readonly<Record<string, string>> = {
  back: 'Back', title: 'Configuration bindings', save: 'Save', remove: 'Remove',
};
const oldHostProps: UiConfigAssignmentsProps = {
  labels, colors: {}, rows,
  profileName: 'Profile 0', context: 'local:My World', value: 'My World',
  fieldEditing: false, fieldDisabled: false, local: true, currentAvailable: true,
  currentLabel: 'This world', editingExisting: false, pendingRemoval: false,
  assignedSummary: 'No changes', saveLabel: 'Save',
  canSave: false, canCancel: false, canRemove: true,
};
const context: UiConfigAssignmentsContext = { props: oldHostProps, width: 716, height: 422 };
const node: UiNode = render(context);
render({ props: {} });
render({ width: 360, height: 422, props: { ...oldHostProps, context: 'play.example.com:25565', local: false } });

// @ts-expect-error row contexts are strings, not numbers
const badRow: UiConfigAssignmentRow = { context: 1, label: 'x', description: '' };
// @ts-expect-error immutable host snapshot rows cannot be mutated
rows[0].label = 'Other';
// @ts-expect-error boolean availability flags must be booleans
const badFlags: UiConfigAssignmentsProps = { canSave: 'true', canCancel: 1 };
// @ts-expect-error localized labels must be strings
const badLabels: UiConfigAssignmentsProps = { labels: { title: 42 } };
// @ts-expect-error render requires a context object
render();
void [node, badRow, badFlags, badLabels];
