/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
import { collection } from '../../src/main/resources/assets/combatant/ui/api/collection.js';
import { virtualSections, type UiVirtualSectionRow } from '../../src/main/resources/assets/combatant/ui/api/virtual-sections.js';

type Row = UiVirtualSectionRow<'heading', Readonly<{ title: string }>> |
  UiVirtualSectionRow<'item', Readonly<{ label: string; selected: boolean }>> |
  UiVirtualSectionRow<'footer', Readonly<{ count: number }>>;
type Context = Readonly<{ prefix: string }>;
const Window = virtualSections.define<Row, Context>('sections', 'y', {
  heading: (row, ctx) => ui.text(ctx.prefix + row.data.title),
  item: (row, ctx) => {
    const selected: boolean = row.data.selected;
    // @ts-expect-error data follows the row discriminant
    void row.data.title;
    return ui.text(ctx.prefix + row.data.label + Number(selected));
  },
  footer: row => ui.text(String(row.data.count)),
});
const item: Row = { key: 1n, section: 'graphics', kind: 'item', data: { label: 'Bloom', selected: false } };
Window({ key: 'owner', items: [item], context: { prefix: '' }, style: { width: 100, height: 80 } });
collection.virtualKey('sections', item.key);
// @ts-expect-error required owner context
Window({ key: 'owner', items: [item] });
// @ts-expect-error row data must match its kind
Window({ key: 'owner', context: { prefix: '' }, items: [{ key: 'a', section: 's', kind: 'heading', data: { count: 1 } }] });
// @ts-expect-error unknown kind
Window({ key: 'owner', context: { prefix: '' }, items: [{ key: 'a', section: 's', kind: 'static', data: {} }] });
// @ts-expect-error native structural gap is owned by collection.virtual
Window({ key: 'owner', context: { prefix: '' }, items: [], style: { gap: 2 } });
// @ts-expect-error every kind needs a presentation
virtualSections.define<Row, Context>('incomplete', 'y', { item: () => ui.text('item') });
