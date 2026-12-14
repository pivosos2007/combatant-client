/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { test } from 'node:test';

const api = new URL('../../src/main/resources/assets/combatant/ui/api/', import.meta.url);
globalThis.__combatant_ui_contract = JSON.parse(await readFile(new URL('ui.contract.json', api), 'utf8'));
globalThis.__combatant_ui_validation = process.argv.includes('--strict');
const { assets } = await import(new URL('assets.js', api));
const { assetImage } = await import(new URL('asset-image.js', api));
const request = assets.request('custom-media', 'original', 20, 30);
const view = Object.freeze({kind:'texture', id:'resolved', availability:'ready', generation:2n,
  revision:9007199254740993n, intrinsicWidth:24, intrinsicHeight:32, sampling:'linear', colorEncoding:'unspecified'});

test('original request and admitted native props, never resolved id or lease', () => {
  const node = assetImage.present(request, view, {key:'art', tint:'#70123456', alphaMask:true, style:{radius:4}});
  assert.equal(node.type, 'image');
  assert.equal(node.key, 'art');
  assert.equal(node.props.asset, 'original');
  assert.equal(node.props.assetType, 'custom-media');
  assert.equal(node.props.intrinsicWidth, 20);
  assert.equal(node.props.filterMode, 'linear');
  assert.equal(node.props.tint, '#70123456');
  assert.equal(node.props.alphaMask, true);
  assert.equal(node.props.interactive, false);
  assert.equal(node.props.pointerEvents, 'none');
  assert.equal(node.style.borderRadius, 4);
  for (const field of ['id','generation','revision','colorEncoding']) assert.equal(Object.hasOwn(node.props,field),false);
});

test('readiness and fallback preserve dimensions and explicit key', () => {
  for (const metadata of [null, ...['pending','absent','failed'].map(availability=>({...view,availability}))]) {
    const node = assetImage.present(request,metadata,{key:'art',style:{width:40}});
    assert.equal(node.type,'spacer');
    assert.equal(node.key,'art');
    assert.equal(node.style.width,40);
    assert.equal(node.style.height,metadata===null?30:32);
    let calls=0;
    assert.equal(assetImage.present(request,metadata,{},(snapshot,w,h)=>{
      calls++;
      if(snapshot!==null) assert.ok(Object.isFrozen(snapshot));
      assert.equal(w,metadata===null?20:24);
      assert.equal(h,metadata===null?30:32);
      return 'placeholder';
    }),'placeholder');
    assert.equal(calls,1);
  }
});

test('sampling restrictions match actual native branches', () => {
  const unversioned = {...view,generation:0,revision:0n,sampling:'default'};
  assert.throws(()=>assetImage.present(request,view,{sampling:'nearest'}),TypeError);
  assert.throws(()=>assetImage.present(request,unversioned,{sampling:'nearest'}),TypeError);
  assert.throws(()=>assetImage.present(request,unversioned,{sampling:'linear',alphaMask:true}),TypeError);
  assert.equal(assetImage.present(request,unversioned,{sampling:'linear'}).props.filterMode,'linear');
  assert.equal(assetImage.present(request,{...view,sampling:'default'},{sampling:'nearest'}).props.filterMode,'nearest');
  assert.equal(assetImage.present(request,{...view,kind:'media-artwork'}).type,'image');
  assert.throws(()=>assetImage.present(request,{...unversioned,kind:'media-artwork'}),TypeError);
  assert.throws(()=>assetImage.present(request,{...view,kind:'svg'}),TypeError);
  assert.throws(()=>assetImage.present(request,{...view,colorEncoding:'srgb'}),TypeError);
});

test('invalid options and malformed snapshots are rejected without reading accessors', () => {
  for (const options of [{sampling:'magic'},{alphaMask:1},{tint:'invalid'},{asset:'foreign'},{key:3}]) {
    assert.throws(()=>assetImage.present(request,view,options));
  }
  let calls=0;
  const options = Object.defineProperty({},'sampling',{enumerable:true,get(){calls++;return 'linear';}});
  assert.throws(()=>assetImage.present(request,view,options),TypeError);
  assert.equal(calls,0);
  const metadata = {...view};
  Object.defineProperty(metadata,'revision',{enumerable:true,get(){calls++;return 1;}});
  assert.throws(()=>assetImage.present(request,metadata),TypeError);
  assert.equal(calls,0);
});
