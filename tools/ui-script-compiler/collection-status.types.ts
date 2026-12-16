/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
import { collection } from '../../src/main/resources/assets/combatant/ui/api/collection.js';
import { collectionView, type UiCollectionSourceState, type UiCollectionStatus } from '../../src/main/resources/assets/combatant/ui/api/collection-view.js';

const List = collection.virtual('status', 'y', (item: { id: string }) => item.id, item => ui.text(item.id));
const Frame = collectionView.defineFrame('Status', {
  presentStatus(status) { const state: UiCollectionStatus = status; return ui.text(state); },
});
const content = List({ key: 'list', items: [] });
const state: UiCollectionSourceState = { phase: 'ready', totalCount: 24 };
Frame({ key: 'frame', source: state, children: content });
Frame({ key: 'frame', source: { phase: 'loading' }, children: content });
// @ts-expect-error ready source requires a complete count
Frame({ key: 'frame', source: { phase: 'ready' }, children: content });
// @ts-expect-error no count on an unavailable source
Frame({ key: 'frame', source: { phase: 'unavailable', totalCount: 0 }, children: content });
// @ts-expect-error the viewport must be retained, not omitted
Frame({ key: 'frame', source: state });
// @ts-expect-error no alternative children collection
Frame({ key: 'frame', source: state, children: [content] });
// @ts-expect-error slots cannot replace the retained viewport
Frame({ key: 'frame', source: state, children: content, slots: { content } });
