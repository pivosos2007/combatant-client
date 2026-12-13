/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { ui, type UiRenderContext, type UiNode } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
import { collection, type UiVirtualTableHeaderProps } from '../../src/main/resources/assets/combatant/ui/api/collection.js';

type Row = Readonly<{ id: bigint; title: string }>;
type Context = Readonly<{ label: string }>;
const table = collection.virtualTable<Row, bigint, Context>('rows', row=>row.id, [
  {id:'title',width:70,header:context=>ui.text({text:context.label}),
    cell:(row,key,context)=>ui.text({text:context.label+row.title+key.toString()})},
  {id:'id',width:50,cell:(_row,key)=>ui.text({text:key.toString()})},
], {columnGap:4});
const { Body, Header, contentWidth } = table;
export function render(ctx: UiRenderContext<{rows: readonly Row[]; label:string; widths?: readonly number[]}>): UiNode {
  const context = {label:ctx.props.label};
  const { widths } = ctx.props;
  const width = widths === undefined ? contentWidth : table.contentWidthFor(widths);
  return ui.column({key:'root',children:[
    Header ? <Header key="header" context={context} widths={widths}/> : null,
    <Body key="body" items={ctx.props.rows} context={context} widths={widths} style={{width,height:120}}/>,
  ]});
}
const Plain = collection.virtualTable('integers',(n:number)=>n,[{id:'value',width:10,cell:n=>ui.text({text:String(n)})}]);
Plain.Body({key:'body',items:[1,2]});
// @ts-expect-error body has to be a projected array
Plain.Body({key:'body',items:new Set([1])});
// @ts-expect-error native index owns row gap
collection.virtualTable('invalid',(n:number)=>n,[{id:'value',width:10,cell:n=>ui.text({text:String(n)})}],{rowGap:4});
// @ts-expect-error context is required
Body({key:'body',items:[]});
// @ts-expect-error fixed row type
Body({key:'body',items:[1],context:{label:''}});
// @ts-expect-error header is separate and cannot accept indexed rows
const invalidHeader: UiVirtualTableHeaderProps<Context> = {key:'header',context:{label:''},items:[]};
// @ts-expect-error header identity is required
const missingHeaderKey: UiVirtualTableHeaderProps<Context> = {context:{label:''}};
// @ts-expect-error structural viewport styles cannot be overridden
Plain.Body({key:'body',items:[],style:{overflow:'scroll-x'}});

const widths = [30, 40] as const;
const measured: number = table.contentWidthFor(widths);
Body({key:'body',items:[],context:{label:''},widths,style:{width:measured}});
// @ts-expect-error width snapshot is numeric, not CSS string lengths
Body({key:'body',items:[],context:{label:''},widths:['50%']});
// @ts-expect-error width measurement takes an array
table.contentWidthFor(50);
// @ts-expect-error null is not a width snapshot
Plain.Body({key:'body',items:[],widths:null});
