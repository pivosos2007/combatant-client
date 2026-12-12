/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';

const api = new URL('../../src/main/resources/assets/combatant/ui/api/', import.meta.url);
globalThis.__combatant_ui_contract = JSON.parse(await readFile(new URL('ui.contract.json', api), 'utf8'));
globalThis.__combatant_ui_validation = process.argv.includes('--strict');
const { assets } = await import(new URL('assets.js', api));
const { ui } = await import(new URL('ui.js', api));
const { renderTracked } = await import(new URL('dependency_tracking.js', api));
let count = 0;
function eq(a, b) { assert.deepEqual(a, b); count++; }
function bad(fn) { assert.throws(fn, TypeError); count++; }
const request = assets.request('CUSTOM-media', 'combatant:requested', 20, 30);
eq(Object.isFrozen(request), true);
eq(request, {assetType:'CUSTOM-media', asset:'combatant:requested', intrinsicWidth:20, intrinsicHeight:30});
eq(assets.request('svg','icon'), {assetType:'svg',asset:'icon',intrinsicWidth:16,intrinsicHeight:16});
eq(assets.request('texture','x',-0), {assetType:'texture',asset:'x',intrinsicWidth:0,intrinsicHeight:0});
for (const args of [['','x'],['texture',' '],['texture','x',-1],['texture','x',Infinity],['texture','x',Number.MAX_VALUE],['texture','x',12,null]]) bad(()=>assets.request(...args));
const metadata = Object.freeze({kind:'texture',id:'combatant:resolved',availability:'ready',generation:1,
  revision:9007199254740993n,intrinsicWidth:24,intrinsicHeight:32,sampling:'linear',colorEncoding:'srgb'});
eq(assets.read(metadata) === metadata,true);
eq(assets.read(null),null);
let ready = 0, unavailable = 0;
const draw = (req, meta) => { ready++; eq(req === request,true); eq(meta.id,'combatant:resolved'); return ui.image(req); };
const placeholder = (meta,w,h) => { unavailable++; return ui.spacer({style:{width:w,height:h}}); };
const readyNode = assets.present(request,metadata,draw,placeholder);
eq(readyNode.props.asset,'combatant:requested'); eq(readyNode.props.assetType,'CUSTOM-media');
for (const status of ['pending','absent','failed']) {
  const view = {...metadata,availability:status};
  const node=assets.present(request,view,draw,placeholder);
  eq(node.type,'spacer');eq(node.style.width,24);eq(node.style.height,32);
  const fallback=assets.present(request,view,draw);
  eq(fallback.props.interactive,false);eq(fallback.props.pointerEvents,'none');eq(fallback.style.height,32);
}
eq(ready,1);eq(unavailable,3);
const Missing = ui.component('Missing',{},()=>assets.present(request,null,draw));
const missing=Missing({key:'slot'});
eq(missing.type,'spacer');eq(missing.style.width,20);eq(missing.style.height,30);
eq(missing.key.startsWith('@component:'),true);
for (const kind of ['texture','gui-sprite','svg','player-head','media-artwork','item']) eq(assets.read({...metadata,kind}).kind,kind);
for (const version of [0,Number.MAX_SAFE_INTEGER,9007199254740993n,(1n<<63n)-1n]) eq(assets.read({...metadata,revision:version}).revision,version);
for (const version of [-1,-1n,NaN,Infinity,2**53,1n<<63n,'1',0.5]) bad(()=>assets.read({...metadata,revision:version}));
for (const patch of [{kind:'unknown'},{id:''},{availability:'loaded'},{intrinsicWidth:-1},{intrinsicHeight:Infinity},{generation:-1},{sampling:'cubic'},{colorEncoding:'gamma'}]) bad(()=>assets.read({...metadata,...patch}));
for (const invalid of [undefined,[],true,{},'asset']) bad(()=>assets.read(invalid));
bad(()=>assets.present(null,metadata,draw));bad(()=>assets.present(request,metadata,null));bad(()=>assets.present(request,null,draw,{}));
const tracked=renderTracked(ctx=>ctx.props.visible?assets.present(request,ctx.props.asset,draw):null,
  {props:{visible:false,asset:metadata,unrelated:1}});
eq(tracked.tree,null);eq(tracked.dependencies,[['value',['props','visible']]]);
const observed=renderTracked(ctx=>assets.present(request,ctx.props.asset,draw),{props:{asset:metadata,unrelated:1}});
eq(observed.tree.props.asset,'combatant:requested');
eq(observed.dependencies.some(d=>d[1].join('.')==='props.asset.revision'),true);
eq(observed.dependencies.some(d=>d[1].join('.')==='props.unrelated'||d[0]==='keys'),false);
// Match Java String.isBlank, including the code points where JS trim differs.
for (const blank of ['\u001c', '\u001d\u001e\u001f', '\u1680\u2003\u2028', '\u205f\u3000', '\t ']) {
  bad(()=>assets.request('texture',blank));
  bad(()=>assets.request(blank,'id'));
  bad(()=>assets.read({...metadata,id:blank}));
}
for (const id of ['\u00a0','\u2007','\u202f','\ufeff',' a ', '界😀']) {
  eq(assets.request('texture',id).asset,id);
  eq(assets.read({...metadata,id}).id,id);
}
const detached = Object.assign(Object.create(null),metadata);
eq(assets.read(detached)===detached,true);
class NonDetached { constructor(value) { Object.assign(this,value); } }
bad(()=>assets.read(new NonDetached(metadata)));
bad(()=>assets.present(new NonDetached(request),null,draw));
bad(()=>assets.present(Object.assign([],request),null,draw));
for (const value of [Math.fround(0.1),2**-149,Math.fround(3.4028234663852886e38),-0,0]) {
  const exact = {...metadata,intrinsicWidth:value,intrinsicHeight:value};
  eq(assets.read(exact)===exact,true);
  eq(assets.read(exact).intrinsicWidth,value);
}
for (const value of [0.1,Number.MIN_VALUE,1+2**-25,3.40282347e38]) {
  bad(()=>assets.read({...metadata,intrinsicWidth:value}));
  bad(()=>assets.read({...metadata,intrinsicHeight:value}));
}
const fractional = assets.request('texture','fraction',0.1,0.2);
eq(fractional.intrinsicWidth,Math.fround(0.1));
eq(fractional.intrinsicHeight,Math.fround(0.2));
const authored = {...request,intrinsicWidth:0.1,intrinsicHeight:0.2};
const absent = assets.present(authored,null,()=>{throw Error('ready called');}, (meta,w,h)=>[meta,w,h]);
eq(absent,[null,Math.fround(0.1),Math.fround(0.2)]);
const reserved = assets.present(authored,null,()=>{throw Error('ready called');});
eq(reserved.style.width,Math.fround(0.1));eq(reserved.style.height,Math.fround(0.2));
eq(authored.intrinsicWidth,0.1);
// Reuse a single presentation across resource generations; no cached ready state.
let branchCalls = 0;
const transitions = [null,...['pending','ready','failed','absent','ready'].map((availability,i)=>
  ({...metadata,availability,generation:i<4?1:2,intrinsicWidth:Math.fround(0.1)}))];
for (const view of transitions) {
  const observed = renderTracked(ctx=>assets.present(request,ctx.props.asset,
    (req,meta)=>{branchCalls++;return {status:meta.availability,id:req.asset};},
    (meta,width,height)=>{branchCalls++;return {status:meta?.availability??'missing',width,height};}),
    {props:{asset:view,get unrelated(){throw Error('unrelated read');}}});
  eq(observed.tree.status,view?.availability??'missing');
  eq(observed.dependencies.some(d=>d[1].join('.')==='props.unrelated'||d[0]==='keys'),false);
  if(view!==null) eq(observed.dependencies.some(d=>d[1].join('.')==='props.asset.generation'),true);
}
eq(branchCalls,transitions.length);
console.log(`asset views: ${count} assertions`);
