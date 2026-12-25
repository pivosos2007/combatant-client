/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { SpectrumFoundation } from '../../api/kits/adobe/spectrum2/foundation.js';
import { SpectrumActionButton } from '../../api/kits/adobe/spectrum2/action-button.js';
import { SpectrumSearchField } from '../../api/kits/adobe/spectrum2/search-field.js';
import { SpectrumSwitch } from '../../api/kits/adobe/spectrum2/switch.js';
import { SpectrumToast } from '../../api/kits/adobe/spectrum2/toast.js';
import { SpectrumAvatar } from '../../api/kits/adobe/spectrum2/avatar.js';

const F=SpectrumFoundation;
const TABS=[['friends','Friends'],['enemies','Enemies'],['staff','Staff']];
const TAB_IDS=['friends','enemies','staff'];
const n=(v,d=0)=>Number.isFinite(+v)?+v:d;
const list=v=>Array.isArray(v)?v:[];
const action=id=>`relations:${id}`;
const abs=(node,x,y,w,h)=>({...node,style:ui.absolute(x,y,Math.max(1,w),Math.max(1,h))});
const rect=(key,x,y,w,h,fill,stroke=null,r=0)=>F.rect(key,x,y,Math.max(1,w),Math.max(1,h),r,fill,stroke,stroke?1:0);
const label=(key,s,x,y,w,h,color,size=17,strong=false,align='left')=>
  F.text(key,s??'',x,y,Math.max(1,w),Math.max(1,h),{color,size,strong,align});
const rule=(key,x,y,w,p)=>rect(key,x,y,w,1,p.border);
const clip=(key,x,y,w,h,children)=>ui.stack({key,style:ui.absolute(x,y,Math.max(1,w),Math.max(1,h),{overflow:'hidden'}),children});
const group=(key,x,y,w,h,children)=>ui.stack({key,style:ui.absolute(x,y,w,h),children});
const icon=(key,asset,x,y,w,h,tint)=>ui.svg({key,asset,tint,interactive:false,class:ui.abs(x,y,w,h)});
function button(key,icon,x,y,width,p,handler=key,selected=false){
  return abs(SpectrumActionButton.render({key,icon,width,size:'S',quiet:true,selected,colors:p,onClick:action(handler)}),
    x,y,width,32);
}
function scroll(key,x,y,w,h,content,p){
  return ui.scroll({key,style:ui.absolute(x,y,Math.max(1,w),Math.max(1,h),{overflow:'hidden'}),
    wheelStep:48,smoothScroll:true,scrollSmoothingRate:.021,scrollbar:true,
    scrollbarWidth:5,scrollbarRadius:3,scrollbarColor:p.muted,scrollbarOffset:-5,
    children:[content]});
}
function searchField(data,x,y,width,p){
  return abs(SpectrumSearchField.render({key:'relations:search',labelHidden:true,width,
    placeholder:'Find player',value:String(data?.value||''),focused:!!data?.focused,
    caretOffset:n(data?.caret),scrollOffset:n(data?.scroll),
    selectionStart:n(data?.selectionStart),selectionEnd:n(data?.selectionEnd),
    colors:p,onClick:action('focus:search'),onClear:action('clear-search')}),x,y,width,44);
}
// A single outlined text control with an integrated trailing action. Text, caret,
// selection and clipboard operations are still owned by SingleLineTextInput in Java.
function compoundField(key,placeholder,data,x,y,width,p,focus,icon,onAction){
  const fieldW=Math.max(56,width-42),value=String(data?.value||''),scroll=n(data?.scroll),
    left=n(data?.selectionStart)-scroll,right=n(data?.selectionEnd)-scroll;
  const shownWidth=Math.max(1,fieldW-22);
  return group(`${key}:compound`,x,y,width,40,[
    rect(`${key}:outline`,0,0,width,40,p.field,focus?p.focus:p.border,7),
    rect(`${key}:divider`,fieldW,5,1,30,p.border),
    ui.button({key,class:ui.abs(1,1,fieldW-1,38,'cursor-text'),onClick:action(`focus:${key.split(':').at(-1)}`),
      stateValues:{focusVisual:!!focus},stateMotions:{hover:{durationMs:125,easing:'out-cubic'}},children:[
        ui.shape({key:`${key}:hover`,shape:'rect',interactive:false,style:ui.absolute(0,0,fieldW-1,38),
          fill:'#00000000',stateSource:'parent',fillReactive:{base:p.text,alphaBase:0,alphaTerms:{hover:.035}}}),
        clip(`${key}:viewport`,12,0,shownWidth,38,[
          ...(focus && right>left?[rect(`${key}:selection`,Math.max(0,left),7,
            Math.max(0,Math.min(shownWidth,right)-Math.max(0,left)),25,F.withOpacity(p.accent,.30),null,2)]:[]),
          label(`${key}:value`,value||placeholder,-scroll,0,shownWidth+scroll,38,
            value?p.text:p.muted,17),
          ...(focus && right<=left?[rect(`${key}:caret`,Math.max(0,Math.min(shownWidth-1,n(data?.caret)-scroll)),9,
            1.5,21,p.text)]:[])
        ])
      ]}),
    abs(SpectrumActionButton.render({key:`${key}:action`,icon,width:40,size:'M',quiet:true,
      colors:p,onClick:action(onAction)}),fieldW,2,40,36)
  ]);
}
function tabs(data,p,x,y,width){
  const h=38,inner=4,segment=(width-inner*2)/3;
  const selected=Math.max(0,TAB_IDS.indexOf(data.tab));
  const elements=[rect('relations:tabs:track',0,0,width,h,p.field,p.border,12),
    rect('relations:tabs:indicator',inner+selected*segment,inner,segment-3,h-8,p.selected,p.accent,9),
    rect('relations:tabs:indicator:glow',inner+selected*segment+3,inner+1,Math.max(1,segment-9),2,p.accent,null,1)];
  for(let i=0;i<TABS.length;i++){
    const id=TABS[i][0],title=TABS[i][1],active=id===data.tab;
    elements.push(ui.button({key:'relations:tabs:item:'+id,
      class:ui.abs(inner+i*segment,inner,segment-2,h-8,'cursor-pointer'),
      onClick:action('tab:'+id),stateValues:{selected:active},
      stateMotions:{hover:{durationMs:115,easing:'out-cubic'},press:{durationMs:75,easing:'out-cubic'}},
      children:[
        ui.shape({key:'relations:tabs:hover:'+id,shape:'box',interactive:false,
          style:ui.absolute(0,0,segment-2,h-8),corners:ui.corner.all(ui.corner.rounded(9)),
          fill:'#00000000',stateSource:'parent',fillReactive:{base:p.accent,alphaBase:0,
            alphaTerms:{hover:.10,press:.14}}}),
        label('relations:tabs:text:'+id,title,2,0,Math.max(1,segment-6),h-8,
          active?p.text:p.muted,17,active,'center')
      ]}));
  }
  return group('relations:tabs',x,y,width,h,elements);
}
function roster(data,p,x,y,w,h){
  const entries=list(data.entries),rowH=54;
  const query=String(data.fields?.search?.value||'');
  const caption=data.onlineView?(entries.length+' online · click to assign'):
    (entries.length+' '+(entries.length===1?'player':'players')+' · sorted A–Z');
  const nodes=[label('roster:caption',caption,15,3,Math.max(85,w-(data.selected?183:26)),32,p.muted,16),
    rule('roster:line',0,37,w,p)];
  if(data.selected&&data.tab!=='staff'&&w>=350){
    nodes.push(rect('roster:selected:bg',w-183,4,171,29,p.field,p.border,7));
    nodes.push(label('roster:selected',data.selected,w-174,4,84,29,p.text,16,true));
    if(data.onlineView){
      nodes.push(button('roster:selected:assign',data.selectedAssigned?'user-minus':'user-plus',w-52,2,36,p,'assign-online'));
    }else{
      nodes.push(button('roster:selected:copy','clipboard',w-89,2,34,p,'copy'));
      nodes.push(button('roster:selected:remove','trash-2',w-51,2,34,p,'remove'));
    }
  }
  if(!entries.length){
    const areaH=Math.max(1,h-39);
    const centerY=39+Math.max(32,areaH*0.46);
    const emptyTitle=data.onlineView
      ?(query.length?'No matching players online':'No players online')
      :(query.length?'No matching players':'No saved players');
    const emptyHint=data.onlineView
      ?'Join a server or switch views to assign saved players.'
      :(query.length?'Try another name or clear the search.':'Add a player nickname to save a relation.');
    nodes.push(rect('roster:empty:panel',8,Math.max(46,centerY-52),Math.max(1,w-22),
      Math.max(108,Math.min(190,areaH-10)),p.surface,p.border,10));
    nodes.push(icon('roster:empty:icon',data.onlineView?'users-round':'user',w/2-19,
      Math.max(56,centerY-36),38,38,p.muted));
    nodes.push(label('roster:empty',emptyTitle,16,Math.max(104,centerY+8),Math.max(1,w-32),26,p.text,17,true,'center'));
    nodes.push(label('roster:empty:hint',emptyHint,24,Math.max(132,centerY+34),Math.max(1,w-48),38,p.muted,14,false,'center'));
  } else {
    const children=[];
    for(let i=0;i<entries.length;i++){
      const entry=entries[i],selected=!!entry.selected,name=String(entry.name||'');
      const meta=data.onlineView?((entry.relation||'Unassigned')+' · '+(entry.latency??0)+' ms'):'';
      const row=[
        rect('roster:row:'+i+':bg',0,0,w-6,rowH-1,selected?p.selected:'#00000000',null,7),
        ui.shape({key:'roster:row:'+i+':hover',shape:'box',interactive:false,
          style:ui.absolute(0,0,w-6,rowH-1),corners:ui.corner.all(ui.corner.rounded(7)),
          fill:'#00000000',stateSource:'parent',
          fillReactive:{base:p.accent,alphaBase:0,alphaTerms:{hover:.07,press:.12}}}),
        ...(selected?[rect('roster:row:'+i+':accent',4,9,3,rowH-19,p.accent,null,2)]:[]),
        abs(SpectrumAvatar.render({key:'roster:row:'+i+':avatar',name,size:34,tone:i,colors:p}),12,10,34,34),
        ui.text({key:'roster:row:'+i+':name',text:name,color:p.text,interactive:false,
          stateSource:'parent',runtimeMarquee:true,marqueeSpeed:32,verticalAlign:'center',
          class:ui.abs(56,3,Math.max(36,w-80),data.onlineView?26:rowH-7,
            'font-SourceSans3-semibold font-size-19 clip')}),
        ...(meta?[label('roster:row:'+i+':meta',meta,56,30,w-80,20,p.muted,14)]:[]),
        rect('roster:row:'+i+':line',15,rowH-1,w-34,1,p.border)
      ];
      children.push(ui.button({key:'roster:row:'+i,class:ui.abs(0,i*rowH,w-6,rowH,'cursor-pointer'),
        onClick:action('select:'+i),stateValues:{selected},
        stateMotions:{hover:{durationMs:130,easing:'out-cubic'},press:{durationMs:85,easing:'out-cubic'}},
        children:row}));
    }
    nodes.push(scroll('roster:scroll',0,39,w,Math.max(28,h-39),ui.stack({key:'roster:rows',
      style:ui.style({width:w-6,height:Math.max(h-38,entries.length*rowH+1)}),children}),p));
  }
  return group('relations:roster',x,y,w,h,nodes);
}
function ruleChip(id,index,value,x,y,width,p){
  const h=34;
  return group(`rule:${id}:${index}:chip`,x,y,width,h,[
    rect(`rule:${id}:${index}:bg`,0,0,width,h,p.field,p.border,6),
    clip(`rule:${id}:${index}:clip`,12,1,width-51,h-2,[
      ui.text({key:`rule:${id}:${index}:text`,text:value,color:p.text,interactive:false,
        runtimeMarquee:true,marqueeSpeed:28,verticalAlign:'center',
        class:ui.abs(0,0,width-50,h-2,'font-SourceSans3 font-size-17 clip')})
    ]),
    rect(`rule:${id}:${index}:sep`,width-38,5,1,h-10,p.border),
    button(`rule:${id}:${index}:remove`,'x',width-36,1,34,p,`rule-remove:${id}:${index}`)
  ]);
}
function inspector(data,p,x,y,w,h){
  const selected=String(data.selected||''),staff=data.tab==='staff',online=!!data.onlineView;
  const nodes=[rect('detail:surface',0,0,w,h,p.surface),rect('detail:border',0,0,1,h,p.border)];
  const content=[];
  let cy=10;
  if(selected){
    content.push(abs(SpectrumAvatar.render({key:'detail:avatar',name:selected,size:36,colors:p}),14,cy,36,36));
    content.push(ui.text({key:'detail:name',text:selected,color:p.text,interactive:false,
      runtimeMarquee:true,verticalAlign:'center',class:ui.abs(61,cy,Math.max(28,w-156),35,
        'font-SourceSans3-semibold font-size-20 clip')}));
    if(online){
      content.push(button('detail:assign',data.selectedAssigned?'user-minus':'user-plus',w-46,cy+2,34,p,'assign-online'));
    }else{
      content.push(button('detail:copy','clipboard',w-84,cy+2,34,p,'copy'));
      content.push(button('detail:remove','trash-2',w-47,cy+2,34,p,'remove'));
    }
    cy+=46;
  } else if(!staff){
    content.push(icon('detail:empty:icon','user',w/2-19,12,38,38,p.muted));
    content.push(label('detail:empty','Select a player',14,58,Math.max(1,w-28),26,p.text,17,true,'center'));
    content.push(label('detail:empty:hint','Choose a player from the list to inspect relations and assignments.',20,86,Math.max(40,w-40),42,p.muted,14,false,'center'));
    cy+=138;
  }
  if(staff){
    content.push(rule('staff:rule',12,cy,w-24,p));cy+=10;
    content.push(label('staff:title','Staff recognition',14,cy,w-85,33,p.text,20,true));
    content.push(abs(SpectrumSwitch.render({key:'staff:enabled',selected:!!data.heuristicsEnabled,
      width:52,emphasized:true,colors:p,onClick:action('toggle-heuristics')}),
      w-69,cy+2,52,32));
    cy+=45;
    for(const row of list(data.rules)){
      const id=String(row.id),values=list(row.values);
      content.push(label('rule:'+id+':heading',row.title,14,cy,w-28,29,p.text,18,true));cy+=30;
      content.push(compoundField('rule:'+id,'Add '+row.title.toLowerCase(),
        data.fields?.[id],14,cy,w-28,p,data.focused===id,'plus','rule-add:'+id));cy+=48;
      if(values.length===0){
        content.push(rect('rule:'+id+':empty:bg',14,cy,w-28,32,p.field,p.border,7));
        content.push(label('rule:'+id+':empty','No rules yet — add one above',18,cy+2,w-36,28,p.muted,15));
        cy+=40;
      } else for(let i=0;i<values.length;i++){
        content.push(ruleChip(id,i,String(values[i]),14,cy,w-28,p));cy+=39;
      }
      cy+=12;
    }
  }
  nodes.push(scroll('detail:scroll',0,0,w,h,ui.stack({key:'detail:content',
    style:ui.style({width:w,height:Math.max(h+1,cy+14)}),children:content}),p));
  return group('relations:inspector',x,y,w,h,nodes);
}
export function buildTemplate(ctx){
  const d=ctx.props||{},w=Math.max(1,n(d.width,716)),h=Math.max(1,n(d.height,422));
  const p=F.colors(d.colors||{}),compact=w<600;
  const tabWidth=Math.min(318,Math.max(207,w*.36));
  const tabX=w<320?12:compact?(w<460?112:126):154;
  const tabRealW=Math.max(w<320?100:140,Math.min(tabWidth,w-tabX-64));
  const split=(w<540)?w:Math.min(370,Math.max(262,w*.32));
  const gap=12,sideWidth=(d.tab==='staff'&&w>=540)?split:0;
  const leftWidth=Math.max(150,w-sideWidth-(sideWidth?gap+16:17));
  const sideX=leftWidth+gap+8;
  const addWidth=Math.min(300,Math.max(185,w*.33));
  const addX=sideWidth?sideX+10:w-addWidth-13;
  const searchWidth=d.onlineView?Math.max(145,leftWidth-13):
    sideWidth?Math.max(145,leftWidth-13):Math.max(145,addX-25);
  const contentY=112,contentH=Math.max(25,h-contentY-5);
  const nodes=[
    rect('relations:background',0,0,w,h,p.background),
    ...(w>=320?[label('relations:title','Relations',15,8,132,40,p.text,24,true)]:[]),
    tabs(d,p,tabX,10,tabRealW),
    button('relations:online',d.onlineView?'user-check':'users-round',w-47,13,36,p,'toggle-online',!!d.onlineView),
    ...(w>=540?[label('relations:online-label',d.onlineView?'Online':'Saved',w-123,14,73,32,p.muted,16,false,'right')]:[]),
    rule('relations:header:line',0,57,w,p),
    searchField(d.fields?.search,13,63,searchWidth,p),
    roster(d,p,9,contentY,leftWidth,contentH)
  ];
  if(!d.onlineView){
    nodes.push(compoundField('relations:add','Player nickname',d.fields?.add,
      addX,65,sideWidth?Math.max(160,sideWidth-20):addWidth,p,
      d.focused==='add','user-plus','add'));
  }
  if(sideWidth){
    nodes.push(inspector(d,p,sideX,contentY,sideWidth,contentH));
  }else if(d.tab==='staff'){
    nodes.push(rect('relations:small:cover',5,contentY,w-10,contentH,p.background));
    nodes.push(inspector(d,p,10,contentY,w-20,contentH));
  }
  if(d.status){
    const toastWidth=Math.min(362,Math.max(180,w-32));
    nodes.push(abs(SpectrumToast.render({key:'relations:toast',message:d.status,
      variant:'informative',width:toastWidth,colors:p,onClose:action('dismiss-status')}),
      w-toastWidth-14,h-79,toastWidth,64));
  }
  return ui.stack({key:'relations:workspace',style:ui.absolute(0,0,w,h,{overflow:'hidden'}),children:nodes});
}