/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { collection, type UiVirtualTable, type UiVirtualTableBodyProps,
  type UiVirtualTableHeaderProps } from '../../src/main/resources/assets/combatant/ui/api/collection.js';
import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
type Row = Readonly<{id: string; label: string; detail: string; expanded: boolean}>;
type Context = string | null;
const table: UiVirtualTable<Row, Context> = collection.virtualTable<Row,string,Context>('mounted-table-scroll',row=>row.id,[
  {id:'name',width:120,header:()=>ui.text('Name'),cell:(row,key,selected)=>ui.text(key===selected?'selected '+row.label:row.label)},
  {id:'detail',width:100,header:()=>ui.text('Detail'),cell:row=>ui.text(row.detail)},
  {id:'state',width:88,header:()=>ui.text('State'),cell:row=>ui.text(String(row.expanded))},
],{columnGap:4});
declare const rows: readonly Row[];
const widths = [120,100,88] as const;
const context: Context = 'off-window';
const common = {widths,context};
const width = Math.max(180,table.contentWidthFor(widths));
const header: UiVirtualTableHeaderProps<Context> = {key:'header',...common};
const body: UiVirtualTableBodyProps<Row,Context> = {key:'body',items:rows,...common,
  style:{width,height:72,flexShrink:0,flexGrow:0},scrollbar:false,smoothScroll:false};
ui.scroll({key:'table-horizontal',style:{overflow:'scroll-x',clip:true,width:180,height:96},children:
  ui.column({key:'table-content',style:{width,height:96,flexShrink:0},children:[table.Header?.(header),table.Body(body)]})});
// @ts-expect-error vertical native owner controls overflow
const invalidAxis: UiVirtualTableBodyProps<Row,Context> = {...body,style:{overflow:'scroll-x'}};
// @ts-expect-error width plans are ordered numbers, not CSS strings
const invalidWidths: UiVirtualTableHeaderProps<Context> = {...header,widths:['120px',100,88]};
// @ts-expect-error header cannot accept indexed rows
const invalidHeader: UiVirtualTableHeaderProps<Context> = {...header,items:rows};
// @ts-expect-error render-window props do not own scroll position
const invalidOffset: UiVirtualTableBodyProps<Row,Context> = {...body,scrollX:10};
void invalidAxis; void invalidWidths; void invalidHeader; void invalidOffset;
