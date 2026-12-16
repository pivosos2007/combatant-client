/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
// TODO: Use native virtualTree windows for large sources; the Java owner still
// handles selection, expansion, keyboard routing and actual input admission.
import { ui } from '../../../ui.js';
import { control } from '../../../control.js';
import { collectionView } from '../../../collection-view.js';
import { SpectrumFoundation } from './foundation.js';
import { flatQuad, navigationButton } from './navigation-presentation.js';
import { requireViewKeys, viewColumn, viewSurface } from './collection-view-presentation.js';

function expandedArray(expanded) { return expanded instanceof Set ? [...expanded] : expanded; }

function actionProvider(prefix, field) {
  if (prefix !== undefined && (typeof prefix !== 'string' || !prefix.trim())) {
    throw new TypeError('Tree action prefix must be a nonblank string.');
  }
  return (item, id) => {
    const action = item[field];
    return action === undefined && prefix !== undefined ? prefix + id : action;
  };
}

export class SpectrumTreeView {
  // Preserve the gallery helper's existing return shape and optional accumulation.
  static visibleRows(items,expanded=[],level=0,rows=[]) {
    const entries=requireViewKeys(collectionView.tree(items===undefined?[]:items,{expandedKeys:expandedArray(expanded)}));
    for(const entry of entries)if(entry.visible)rows.push({item:entry.item,level:level+entry.depth});
    return rows;
  }
  static render(props={}) {
    const key=ui.str(props.key,'s2:tree'),p=SpectrumFoundation.colors(props.colors);
    const width=Math.max(180,ui.num(props.width,450)),rowH=Math.max(34,ui.num(props.rowHeight,40));
    const reducedMotion=props.reducedMotion??false;
    const rows=requireViewKeys(collectionView.tree(props.items===undefined?[]:props.items,{
      expandedKeys:expandedArray(props.expanded??[]),selected:props.selected??null,
      disabled:!!props.disabled,readOnly:!!props.readOnly,
      selectAction:actionProvider(props.selectAction,'onClick'),
      toggleAction:actionProvider(props.toggleAction,'onToggle'),
    }));
    const children=[],actions=[],decorations=[];
    for(const entry of rows){
      if(!entry.visible)continue;
      const {item,key:id,depth,expandable,open,selected}=entry,k=`${key}:item:${id}`;
      const indent=Math.min(width-105,depth*24);
      // Independent, non-overlapping native action bounds. The row selection
      // background spans the full row but is decorative; it cannot intercept input.
      const primaryX=expandable?indent+25:indent;
      const primaryWidth=width-primaryX,icon=item.icon||(expandable?(open?'folder-open':'folder'):null);
      const iconX=expandable?1:26,textX=icon?iconX+21:iconX+1;
      const disabled=entry.selectBlocked;
      const background=control.decoration(flatQuad(`${k}:selection`,0,0,width,rowH,selected?p.selected:'#00000000'));
      decorations.push(background);
      const primary=navigationButton({key:k,entry:{selected,blocked:disabled,action:entry.selectAction},reducedMotion,
        style:ui.absolute(primaryX,0,primaryWidth,rowH,{clip:true,overflow:'hidden'}),children:[
          flatQuad(`${k}:hover`,0,0,primaryWidth,rowH,'#00000000',{
            stateSource:'parent',fillReactive:{base:p.text,alphaBase:0,
              alphaTerms:disabled?{}:{hover:.055,press:.10}}}),
          ui.shape({key:`${k}:focus`,shape:'rect',interactive:false,
            style:ui.absolute(1,1,primaryWidth-2,rowH-2),fill:'#00000000',stroke:p.focus,strokeWidth:2,
            stateSource:'parent',strokeReactive:{base:p.focus,alphaBase:0,alphaTerms:disabled?{}:{focusVisible:1}}}),
          ...(icon?[ui.svg({key:`${k}:icon`,asset:icon,tint:disabled?p.disabled:p.muted,interactive:false,
            style:ui.absolute(iconX,(rowH-17)/2,17,17)})]:[]),
          SpectrumFoundation.text(`${k}:label`,item.label||'',textX,0,Math.max(1,primaryWidth-textX-12),rowH,
            {size:17,color:disabled?p.disabled:p.text,strong:selected}),
        ]});
      actions.push(primary);
      const rowChildren=[background,primary];
      if(expandable){
        const toggle=navigationButton({key:`${k}:toggle`,entry:{selected:open,open,blocked:entry.toggleBlocked,
          action:entry.toggleAction},expanded:true,reducedMotion,style:ui.absolute(indent,0,25,rowH),children:[
            ui.svg({key:`${k}:chevron`,asset:open?'chevron-down':'chevron-right',
              tint:entry.toggleBlocked?p.disabled:p.muted,interactive:false,style:ui.absolute(4,(rowH-17)/2,17,17)}),
            ui.shape({key:`${k}:toggle:focus`,shape:'rect',interactive:false,style:ui.absolute(1,1,23,rowH-2),
              fill:'#00000000',stroke:p.focus,strokeWidth:2,stateSource:'parent',
              strokeReactive:{base:p.focus,alphaBase:0,alphaTerms:entry.toggleBlocked?{}:{focusVisible:1}}}),
          ]});
        actions.push(toggle);rowChildren.push(toggle);
      }
      children.push(ui.stack({key:`${key}#row:${id}`,style:{width,height:rowH,flexShrink:0},
        interactive:false,pointerEvents:'none',children:rowChildren}));
    }
    const height=children.length*rowH,column=viewColumn({key:`${key}:rows`,width,height,children});
    return viewSurface({key,width,height,children:[column],actions,decorations,shells:[column,...children]});
  }
}
