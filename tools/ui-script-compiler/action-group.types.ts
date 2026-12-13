/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { actionGroup } from '../../src/main/resources/assets/combatant/ui/api/action-group.js';
import type { UiActionGroupEntry, UiActionGroupRows } from '../../src/main/resources/assets/combatant/ui/api/action-group.js';
import type { UiActionRef } from '../../src/main/resources/assets/combatant/ui/api/ui.js';

const items = [{ id: 'a' as const, width: 96, onClick: 'action:a' },
  { id: 'b' as const, width: 120, readOnly: true }] as const;
const entries = actionGroup.project(items, { selectionMode: 'single', selectedKeys: ['a'] });
const entry: UiActionGroupEntry<typeof items[number]> = entries[0];
const key: 'a' | 'b' = entry.key;
const action: UiActionRef | null = entry.action;
const layout: UiActionGroupRows<typeof items[number]> = actionGroup.fixedRows(entries,
  { width: 230, height: 40, minWidth: 80, gap: 8, justified: true }, item => item.width);
void [key, action, layout];
// @ts-expect-error single selection cannot contain two keys
void actionGroup.project(items, { selectionMode: 'single', selectedKeys: ['a', 'b'] });
// @ts-expect-error no selection keys in none mode
void actionGroup.project(items, { selectionMode: 'none', selectedKeys: ['a'] });
// @ts-expect-error invalid item key type
void actionGroup.project([{ id: true }]);
// @ts-expect-error width callback must return a number
void actionGroup.fixedRows(entries, { width: 200, height: 40, minWidth: 80 }, () => 'auto');
// @ts-expect-error immutable projection
entry.selected = false;
