/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { navigation, type UiExpansionEntry } from '../../src/main/resources/assets/combatant/ui/api/navigation.js';

const items = [{ id: 'a' as const, expanded: true, progress: .5, title: 'Details', onClick: 'expand:a' }];
const result = navigation.projectExpansion(items, { mode: 'single', readOnly: true });
const entry: UiExpansionEntry<(typeof items)[number]> = result[0];
const key: 'a' = entry.key;
const title: string = entry.item.title;
const open: boolean = entry.open;
const progress: number = entry.progress;
void [key, title, open, progress];
// @ts-expect-error projected entries are readonly
entry.open = false;
// @ts-expect-error only explicit single/multiple expansion policies
navigation.projectExpansion(items, { mode: 'none' });
// @ts-expect-error committed expansion is boolean
navigation.projectExpansion([{ id: 'a', expanded: 1 }]);
// @ts-expect-error transition progress is numeric
navigation.projectExpansion([{ id: 'a', progress: '0.5' }]);
// @ts-expect-error object identity is not a native collection key
navigation.projectExpansion([{ id: {} }]);
