/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { reorder, type UiSelectableReorderItem } from '../../src/main/resources/assets/combatant/ui/api/reorder.js';
import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';

const items: readonly UiSelectableReorderItem[] = [{ id: 9007199254740993n, canMoveEarlier: false,
  canMoveLater: true, onSelect: 'select', onMoveEarlier: 'earlier', onMoveLater: 'later' }];
const Single = reorder.define('single', { selectionMode: 'single',
  presentItem: (item, _, state) => ({ children: ui.text(`${item.id}:${state.selected}`) }),
  presentMove: props => ({ children: ui.text(props.direction) }) });
Single({ key: 'root', items, selectedKeys: [9007199254740993n] });
// @ts-expect-error Single mode accepts at most one key.
Single({ key: 'root', items, selectedKeys: [1, 2] });
// @ts-expect-error A selectable declaration requires an authoritative selection.
Single({ key: 'root', items });
// @ts-expect-error Selection action reference is required on each item.
Single({ key: 'root', items: [{ id: 1, canMoveEarlier: false, canMoveLater: true, onMoveEarlier: 'a', onMoveLater: 'b' }], selectedKeys: [] });
const Virtual = reorder.virtual('multiple', { selectionMode: 'multiple',
  presentItem: (_, __, state) => ({ children: ui.text(String(state.selected)) }), presentMove: () => ({}) });
Virtual({ key: 'root', items, selectedKeys: [1, 9007199254740993n] });
const Legacy = reorder.define('legacy', { presentItem: item => ui.text(String(item.id)), presentMove: () => ({}) });
Legacy({ key: 'root', items });
// @ts-expect-error Legacy passive rows have no selection owner.
Legacy({ key: 'root', items, selectedKeys: [] });
