/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { collectionView, type UiTreeViewItem } from '../../src/main/resources/assets/combatant/ui/api/collection-view.js';

type Item = UiTreeViewItem<{ readonly id: string; readonly name: string }>;
const items: readonly Item[] = [{ id: 'root', name: 'Root', onToggle: 'toggle', children: [{ id: 'leaf', name: 'Leaf' }] }];
const entries = collectionView.tree(items, { expandedKeys: ['root'], selected: 'leaf',
  selectAction: (item, key) => item.name + key, toggleAction: item => item.onToggle });
const name: string = entries[0].item.name;
const key: string = entries[0].key;
const action: string | null = entries[0].selectAction;
const visible: boolean = entries[0].visible;
// @ts-expect-error Snapshot cannot be mutated.
entries[0].open = true;
// @ts-expect-error Wrong key type for this typed source.
collectionView.tree(items, { selected: 1 });
// @ts-expect-error Action refs are strings, not callbacks returned to native.
collectionView.tree(items, { toggleAction: () => () => {} });
// @ts-expect-error No state mutation API.
collectionView.toggle('root');
void name; void key; void action; void visible;
