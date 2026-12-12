/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { ui, type UiRenderContext, type UiNode } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
import { collection } from '../../src/main/resources/assets/combatant/ui/api/collection.js';

type Row = Readonly<{ id: bigint; title: string }>;
type Context = Readonly<{ prefix: string }>;
const Window = collection.virtual<Row,bigint,Context>('rows','y',row=>row.id,
  (row,key,context)=>ui.text({text:context.prefix+row.title+key.toString()}));
const bootstrap: UiNode = Window({key:'list',items:[],context:{prefix:''},style:{width:100,height:40}});
export function render(ctx: UiRenderContext<{rows: readonly Row[]; label:string}>): UiNode {
  return ui.panel({children:<Window key="list" items={ctx.props.rows} context={{prefix:ctx.props.label}} style={{width:100,height:40}} />});
}
const Plain = collection.virtual('ints','x',(n:number)=>n,n=>ui.text({text:String(n)}));
Plain({key:'plain',items:[1,2],scrollbar:true});
collection.virtualKey('rows',1n);
// @ts-expect-error native source supplies an array, not an arbitrary iterable
Plain({key:'plain',items:new Set([1])});
// @ts-expect-error owner identity is required
Plain({items:[]});
// @ts-expect-error context is required for this definition
Window({key:'list',items:[]});
// @ts-expect-error type of item is fixed by the definition
Plain({key:'plain',items:['1']});
// @ts-expect-error index owns spacing, not the presentation
Plain({key:'plain',items:[],style:{gap:10}});
// @ts-expect-error cannot override the viewport axis
Plain({key:'plain',items:[],style:{overflow:'scroll'}});
// @ts-expect-error no arbitrary replacement of indexed roots
Plain({key:'plain',items:[],children:[bootstrap]});
// @ts-expect-error no free-form root modifiers
Plain({key:'plain',items:[],modifiers:[]});
// @ts-expect-error axis is single and fixed
collection.virtual('bad','both',(n:number)=>n,n=>ui.text({text:String(n)}));
// @ts-expect-error object identity cannot be a data key
collection.virtualKey('rows',{id:1});
