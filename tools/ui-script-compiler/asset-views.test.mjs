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
console.log(`asset views: ${count} assertions`);
