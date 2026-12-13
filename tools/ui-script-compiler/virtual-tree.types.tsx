/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { ui, type UiRenderContext, type UiNode } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
import { collection, type UiTreeItemState, type UiVirtualTreeDefinition } from '../../src/main/resources/assets/combatant/ui/api/collection.js';

type Row = Readonly<{ id: bigint; title: string }> & UiTreeItemState;
type Context = Readonly<{ prefix: string }>;
const definition: UiVirtualTreeDefinition<Row,bigint,Context> = {
  stateOf: row=>row,
  render: (row,key,state,context)=>ui.text({text:context.prefix+state.depth+String(state.selected)+row.title+key.toString()}),
};
const Tree = collection.virtualTree<Row,bigint,Context>('tree',row=>row.id,definition);
export function render(ctx: UiRenderContext<{rows: readonly Row[]; prefix:string}>): UiNode {
  return ui.panel({key:'root',children:<Tree key="tree" items={ctx.props.rows} context={{prefix:ctx.props.prefix}} style={{width:100,height:40}}/>});
}
const row: Row = {id:1n,title:'leaf',depth:3,expandable:false,expanded:false};
Tree({key:'tree',items:[row],context:{prefix:''}});
// @ts-expect-error a native window is an array
Tree({key:'tree',items:new Set([row]),context:{prefix:''}});
// @ts-expect-error controlled expansion arrives in rows, not root props
Tree({key:'tree',items:[row],context:{prefix:''},expanded:[1n]});
// @ts-expect-error required stateOf must produce the whole controlled state
const invalid: UiVirtualTreeDefinition<Row,bigint> = {stateOf: r=>({depth:r.depth,expanded:r.expanded}),render:r=>ui.text({text:r.title})};
// @ts-expect-error context is required
Tree({key:'tree',items:[]});
// @ts-expect-error native index owns row gaps
Tree({key:'tree',items:[],context:{prefix:''},style:{gap:10}});
// @ts-expect-error no recursive traversal callback in the projected-window contract
collection.virtualTree('invalid',(r:Row)=>r.id,{stateOf:r=>r,render:r=>ui.text({text:r.title}),childrenOf:()=>[]});

Tree({key:'tree',items:[],context:{prefix:''},selectedKeys:[9007199254740993n]});
// @ts-expect-error exact bigint selection keys are required
Tree({key:'tree',items:[],context:{prefix:''},selectedKeys:[1]});
// @ts-expect-error selection is a readonly array, not a local mutable selection store
Tree({key:'tree',items:[],context:{prefix:''},selectedKeys:new Set([1n])});
const Eager = collection.tree<Row,bigint>('eager',r=>r.id,{
  hasChildren:r=>r.expandable, childrenOf:()=>[], render:(_r,k,s)=>ui.text({text:String(k)+s.selected}),
});
Eager({key:'eager',items:[row],expanded:[],selectedKeys:[row.id]});
// @ts-expect-error selection must use the exact key kind
Eager({key:'eager',items:[row],expanded:[],selectedKeys:['1']});
