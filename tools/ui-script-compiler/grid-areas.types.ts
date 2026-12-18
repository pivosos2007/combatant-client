/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
import { gridAreas } from '../../src/main/resources/assets/combatant/ui/api/grid-areas.js';

const wide = gridAreas.define([['header', 'header'], ['side', 'main'], ['.', 'main']], {
  columns: [120, '1fr'], rows: [20, 'auto', '1fr'], gap: 6,
});
const narrow = gridAreas.define([['header'], ['main'], ['side']]);
const selected = gridAreas.adaptive(narrow, [{ minWidth: 480, plan: wide }])(480, 200);
const name: 'header' | 'main' | 'side' = selected.names[0]!;
const content = ui.modify(ui.panel({ key: 'content' }), selected.item(name));
ui.modify(ui.panel({ key: 'root', children: [content] }), selected.container);
// @ts-expect-error a named area must come from the matrix
selected.item('other');
// @ts-expect-error dot is not a named area
wide.item('.');
// @ts-expect-error at least one size bound is required
gridAreas.adaptive(narrow, [{ plan: wide }]);
// @ts-expect-error foreign area name
gridAreas.adaptive(narrow, [{ minWidth: 480, plan: gridAreas.define([['elsewhere']]) }]);
// @ts-expect-error an area template cannot inherit null
gridAreas.define([['main']], { columns: null });
// @ts-expect-error a matrix cell must be a string
gridAreas.define([[1]]);
// @ts-expect-error private plan identity is required
gridAreas.adaptive({ names: [], rowCount: 1, columnCount: 1, item: wide.item, container: wide.container }, []);
