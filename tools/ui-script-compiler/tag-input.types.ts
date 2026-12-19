/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
import { tagGroup, tagInput, type UiTagItem } from '../../src/main/resources/assets/combatant/ui/api/tag-input.js';

type Tag = UiTagItem & { id: 'one' | 'two'; label: string };
const group = tagGroup.define<Tag>('fixture:typed-tag-group', {
  presentTag: row => ({ children: ui.text(row.item.label) }),
  presentRemove: row => ({ children: ui.text(String(row.key)) }),
  itemStyle: row => ({ gap: row.selected ? 2 : 1 }),
});
group({ key: 'tags', items: [{ id:'one', label:'One', onSelect:'select' }],
  selectionMode:'single', selectedKeys:['one'] });
// @ts-expect-error Selected keys must match the declared item key type.
group({ items: [], selectionMode:'multiple', selectedKeys:['other'] });
// @ts-expect-error Single selection cannot have two keys.
group({ items: [], selectionMode:'single', selectedKeys:['one','two'] });
// @ts-expect-error Native intrinsic wrapping is not exposed as a flow direction.
group({ items: [], direction:'wrap' });
// @ts-expect-error The group owns its children.
group({ items: [], children:ui.text('Invalid') });

const input = tagInput.defineNative<Tag>('fixture:typed-tag-input', {
  presentTag: row => ({ children: ui.text(row.item.label) }),
  presentRemove: () => ({ children: ui.text('Remove') }),
  presentEditor: props => ({ children:ui.text(props.editor?.editing ? 'Editing' : 'Tag') }),
  presentAdd: props => ({ children:ui.text(props.canAdd ? 'Add' : 'Unavailable') }),
});
const editor = { available:false, editing:false } as const;
input({ key:'token-field', items:[], editor, onFocus:'focus', onAdd:'add', canAdd:false });
// @ts-expect-error Editor drafts are native-only, not host JS text props.
input({ items:[], editor, onFocus:'focus', onAdd:'add', canAdd:true, text:'secret' });
// @ts-expect-error Add eligibility is independent and required.
input({ items:[], editor, onFocus:'focus', onAdd:'add' });
// @ts-expect-error Explicit registered focus action is required.
input({ items:[], editor, onAdd:'add', canAdd:true });
