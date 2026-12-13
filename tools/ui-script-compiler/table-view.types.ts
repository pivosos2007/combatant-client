/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { tableView } from '../../src/main/resources/assets/combatant/ui/api/table-view.js';
import type { UiVirtualTable } from '../../src/main/resources/assets/combatant/ui/api/collection.js';
const columns = [{id:'name',sortable:true,onSort:'sort:name'},{id:'size',weight:2}] as const;
const plan = tableView.columns(columns,{width:480,sort:{column:'name',direction:'asc'}});
const key: 'name'|'size'=plan.tracks[0].key;
// @ts-expect-error unknown column
tableView.columns(columns,{width:480,sort:{column:'missing',direction:'asc'}});
// @ts-expect-error invalid sort direction
tableView.columns(columns,{width:480,sort:{column:'name',direction:'ascending'}});
const rows = [{id:1n,onClick:'row:1'},{id:2n,onClick:'row:2'}] as const;
const projected = tableView.rows(rows,{selectionMode:'multiple',selectedKeys:[1n],scope:'complete',onSelectAll:'all'});
const selected:1n|2n=projected.entries[0].key;
// @ts-expect-error wrong key kind
tableView.rows(rows,{selectionMode:'multiple',selectedKeys:[1]});
// @ts-expect-error immutable widths
plan.widths.push(3);
declare const table: UiVirtualTable<{id:bigint},string>;
tableView.virtualFrame(table,{key:'h',viewportWidth:140,viewportHeight:100,headerHeight:24,items:rows,context:'selected'});
// @ts-expect-error required context
tableView.virtualFrame(table,{key:'h',viewportWidth:140,viewportHeight:100,items:rows});
void key;void selected;
