/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { collectionActions } from '../../src/main/resources/assets/combatant/ui/api/collection-actions.js';
import type { UiCollectionActionItem } from '../../src/main/resources/assets/combatant/ui/api/collection-actions.js';

type Item = UiCollectionActionItem & { id: number | bigint; label: string };
const items: readonly Item[] = [{ id: 1n, label: 'a', onSelect: 'select', removable: true, onRemove: 'remove' }];
const rows = collectionActions.project(items, { selectionMode: 'single', selectedKeys: [1n], readOnly: true });
const exact: number | bigint = rows[0].key;
const label: string = rows[0].item.label;
const action: string | null = rows[0].removalAction;
collectionActions.project(items, { selectionMode: 'multiple', selectedKeys: [1, 1n] });
collectionActions.project(items, { selectionMode: 'none' });
// @ts-expect-error selection keys must retain the exact item key type
collectionActions.project(items, { selectionMode: 'multiple', selectedKeys: ['1'] });
// @ts-expect-error single selection accepts at most one key
collectionActions.project(items, { selectionMode: 'single', selectedKeys: [1, 1n] });
// @ts-expect-error no selection means no selected keys
collectionActions.project(items, { selectionMode: 'none', selectedKeys: [1] });
// @ts-expect-error flags are not coercible
collectionActions.project(items, { readOnly: 'true' });
// @ts-expect-error projection is read-only
rows[0].selected = false;
// @ts-expect-error projection cannot be reordered or mutated
rows.push(rows[0]);
