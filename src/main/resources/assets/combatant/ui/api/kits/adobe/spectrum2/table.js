/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractCollectionComponent } from '../../common/abstract.js';
import { ui } from '../../../ui.js';
import { control } from '../../../control.js';
import { tableView } from '../../../table-view.js';
import { SpectrumFoundation } from './foundation.js';
import { navigationButton, navigationShell, flatQuad } from './navigation-presentation.js';

const fixed = (width, height) => ({ width, height, flexShrink: 0 });
const passive = (key, width, height, children) => ui.stack({ key, style: { ...fixed(width,height), clip:true, overflow:'hidden' },
  interactive:false, pointerEvents:'none', children: children.map(control.decoration) });
const flow = (key, width, height, children) => ui.row({key,style:fixed(width,height),interactive:false,pointerEvents:'none',children});
function ref(explicit, prefix, id) {
  if (explicit !== undefined) return explicit;
  if (prefix === undefined || prefix === '') return undefined;
  if (typeof prefix !== 'string' || !prefix.trim()) throw new TypeError('Invalid table action prefix.');
  return prefix + id;
}
function stringItem(item) {
  if (!item || typeof item.id !== 'string' || !item.id.trim()) throw new TypeError('Spectrum table requires stable string IDs.');
  return item;
}
function checkMark(key, state, p, height, disabled) {
  const y=(height-18)/2;
  return [SpectrumFoundation.rect(key+':box',14,y,18,18,4,state==='all'?p.accent:p.field,
    disabled?p.disabled:p.border,1), ...(state==='all'?[ui.svg({key:key+':check',asset:'check',tint:p.onAccent,
      interactive:false,style:ui.absolute(15,y+1,16,16)})]:state==='mixed'?[flatQuad(key+':mixed',18,y+8,10,2,p.text)]:[])];
}

export class SpectrumTable extends AbstractCollectionComponent {
  static rowHeight(density='regular',size='M') {
    const scale=size==='S'?-4:size==='L'?6:0;
    return (density==='compact'?36:density==='spacious'?56:44)+scale;
  }
  static height(props={}) {
    const rows=props.rows??[];
    if(!Array.isArray(rows))throw new TypeError('Table rows must be an array.');
    return (props.hideHeader?0:44)+SpectrumTable.rowHeight(props.density,props.size)*rows.length+2;
  }
  static render(props={}) {
    const key=ui.str(props.key,'s2:table'),p=SpectrumFoundation.colors(props.colors);
    const width=Math.max(260,ui.num(props.width,600)),selection=props.selectionMode??'none';
    const check=selection!=='none'&&props.selectionStyle!=='highlight',selectW=check?42:0;
    const disabled=!!props.disabled,readOnly=!!props.readOnly,reducedMotion=props.reducedMotion??false;
    const rows=props.rows??[],columns=props.columns??[];
    if(!Array.isArray(rows)||!Array.isArray(columns))throw new TypeError('Table requires array rows and columns.');
    const adapted=Array.from(rows,row=>({...stringItem(row),onClick:selection==='none'?undefined:ref(row.onClick,props.rowAction,row.id)}));
    const declarations=Array.from(columns,c=>({...stringItem(c),onSort:c.sortable===true?ref(c.onSort,props.sortAction,c.id):undefined}));
    const sort=props.sortColumn==null||props.sortColumn===''?null:{column:props.sortColumn,direction:props.sortDirection??'asc'};
    const plan=tableView.columns(declarations,{width,leadingWidth:selectW,sort,disabled,readOnly});
    const {entries,summary}=tableView.rows(adapted,{selectionMode:selection,selectedKeys:selection==='none'?[]:props.selectedIds,
      disabled,readOnly,scope:'complete',onSelectAll:props.onSelectAll});
    const rowH=SpectrumTable.rowHeight(props.density,props.size),headerH=props.hideHeader?0:44,H=SpectrumTable.height(props);
    const children=[],headers=[],decorations=[],shells=[],body=[];
    const decorate=node=>{const passiveNode=control.decoration(node);decorations.push(passiveNode);return passiveNode;};
    const activation=(key,style,entry,children)=>{const node=navigationButton({key,style,entry,children,reducedMotion});headers.push(node);return node;};
    if(!props.quiet)children.push(decorate(SpectrumFoundation.rect(`${key}:surface`,0,0,width,H,8,p.surface,p.border,1)));
    if(!props.hideHeader){
      const cells=[];
      if(check){
        const k=`${key}:select-all`,blocked=summary.action===null;
        cells.push(activation(k,fixed(selectW,headerH),{selected:summary.state==='all',blocked,action:summary.action},
          checkMark(k,summary.state,p,headerH,blocked)));
      }
      for(const track of plan.tracks){
        const c=track.item,k=`${key}:header:${c.id}`,w=track.width,blocked=track.action===null;
        const pad=Math.min(12,w/4),showSort=track.sortable&&w>=36;
        const caption=SpectrumFoundation.text(`${k}:text`,ui.str(c.label,c.id),pad,0,
          Math.max(.001,w-2*pad-(showSort?20:0)),headerH,{size:15,strong:true,color:p.text,align:c.align==='end'?'right':'left'});
        const paint=[caption,...(showSort?[ui.svg({key:`${k}:sort`,asset:track.direction==='desc'?'chevron-down':'chevron-up',
          tint:track.direction?p.text:p.muted,interactive:false,style:ui.absolute(w-19,14,15,15)})]:[]),
          flatQuad(`${k}:hover`,0,0,w,headerH,'#00000000',{stateSource:'parent',fillReactive:{base:p.text,
            alphaBase:0,alphaTerms:blocked?{}:{hover:.06,press:.10}}})];
        cells.push(activation(k,{...fixed(w,headerH),clip:true,overflow:'hidden'},
          {selected:track.direction!==null,blocked,action:track.action},paint));
      }
      const strip=flow(`${key}:header:cells`,width,headerH,cells);shells.push(strip);
      const header=ui.stack({key:`${key}:header`,style:fixed(width,headerH),interactive:false,pointerEvents:'none',children:[
        decorate(flatQuad(`${key}:header:fill`,1,1,width-2,headerH-1,p.raised)),strip,
        decorate(flatQuad(`${key}:header:divider`,0,headerH-1,width,1,p.border))]});
      shells.push(header);body.push(header);
    }
    for(const entry of entries){
      const k=`${key}:row:${entry.key}`,selected=entry.selected,blocked=entry.blocked;
      const muted=entry.disabled||selection!=='none'&&blocked;
      const cells=[];
      if(check)cells.push(passive(`${k}:selection-cell`,selectW,rowH,checkMark(k,selected?'all':'none',p,rowH,muted)));
      for(const track of plan.tracks){
        const c=track.item,w=track.width,pad=Math.min(12,w/4),value=entry.item[c.id];
        cells.push(passive(`${k}:track:${c.id}`,w,rowH,[SpectrumFoundation.text(`${k}:cell:${c.id}`,
          value==null?'–':String(value),pad,0,w-2*pad,rowH,{size:16,strong:!!c.rowHeader,
            color:muted?p.disabled:p.text,align:c.align==='end'?'right':'left'})]));
      }
      const paint=[flatQuad(`${k}:selected`,0,0,width,rowH,selected?p.selected:'#00000000'),
        flatQuad(`${k}:hover`,0,0,width,rowH,'#00000000',{stateSource:'parent',fillReactive:{base:p.text,
          alphaBase:0,alphaTerms:blocked?{}:{hover:.055,press:.10}}}),
        ui.shape({key:`${k}:focus`,shape:'rect',interactive:false,style:ui.absolute(1,1,width-2,rowH-2),
          fill:'#00000000',stroke:p.focus,strokeWidth:2,stateSource:'parent',
          strokeReactive:{base:p.focus,alphaBase:0,alphaTerms:blocked?{}:{focusVisible:1}}}),
        flow(`${k}:cells`,width,rowH,cells),flatQuad(`${k}:divider`,0,rowH-1,width,1,p.border)];
      // The row is the only activation owner. Cells are passive; arbitrary
      // independent interactive cells belong to collection.table/virtualTable.
      body.push(activation(k,fixed(width,rowH),{...entry,blocked:selection==='none'||blocked,
        action:selection==='none'?null:entry.action},paint));
    }
    const content=ui.column({key:`${key}:content`,style:fixed(width,H),interactive:false,pointerEvents:'none',children:body});
    shells.push(content);children.push(content);
    const root=ui.stack({key,style:{width,height:H},interactive:false,pointerEvents:'none',children});
    return navigationShell(root,headers,decorations,shells);
  }
}
