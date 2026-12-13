/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { ui } from '../api/ui.js';
import { collection } from '../api/collection.js';

const INDEX_ID = 'mounted-table-scroll';
const VIEW_WIDTH = 180, VIEW_HEIGHT = 96, HEADER_HEIGHT = 24;
const DEFAULT_WIDTHS = Object.freeze([120, 100, 88]);
const label = (text, height) => ui.text({text, interactive:false, style:{height}});
const heightOf = item => item.expanded ? 48 : 24;
const Table = collection.virtualTable(INDEX_ID, item => item.id, [
  {id:'name',width:DEFAULT_WIDTHS[0],header:()=>label('Name',HEADER_HEIGHT),
    cell:(item,key,selectedId)=>label((key === selectedId ? '[selected] ' : '') + item.label,heightOf(item))},
  {id:'detail',width:DEFAULT_WIDTHS[1],header:()=>label('Detail',HEADER_HEIGHT),
    cell:item=>label(item.detail,heightOf(item))},
  {id:'state',width:DEFAULT_WIDTHS[2],header:()=>label('State',HEADER_HEIGHT),
    cell:item=>label(item.expanded ? 'expanded' : 'collapsed',heightOf(item))},
], {columnGap:4});

export function render(ctx) {
  // One detached native source sample. The Header is a sibling of the virtual Body,
  // not a row in its index. Neither the source nor the script stores scroll offsets.
  const {rows = [], widths = DEFAULT_WIDTHS, selectedId = null} = ctx.props;
  const contentWidth = Math.max(VIEW_WIDTH, Table.contentWidthFor(widths));
  const header = Table.Header({key:'header',widths,context:selectedId});
  const body = Table.Body({key:'body',items:rows,widths,context:selectedId,
    style:{width:contentWidth,height:VIEW_HEIGHT-HEADER_HEIGHT,flexGrow:0,flexShrink:0},
    scrollbar:false,smoothScroll:false});
  // Horizontal input and clipping belong to a single native ancestor. The inner
  // vertical owner uses the same content origin and is independently virtualized.
  return ui.scroll({key:'table-horizontal',interactive:true,pointerEvents:'auto',
    scrollbar:false,smoothScroll:false,
    style:{width:VIEW_WIDTH,height:VIEW_HEIGHT,display:'flex',flexDirection:'row',
      alignItems:'start',justifyContent:'start',overflow:'scroll-x',clip:true,gap:0},
    children:ui.column({key:'table-content',interactive:false,pointerEvents:'none',
      style:{width:contentWidth,height:VIEW_HEIGHT,display:'flex',flexDirection:'column',
        alignItems:'stretch',justifyContent:'start',flexGrow:0,flexShrink:0,gap:0},
      children:[header,body]})});
}
