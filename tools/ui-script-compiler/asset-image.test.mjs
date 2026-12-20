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
const { paint } = await import(new URL('paint.js', api));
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
  assert.equal(Object.hasOwn(node.props,'filterMode'), false);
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

test('versioned default defers sampling to the current native provider', () => {
  for (const kind of ['texture','media-artwork']) {
    for (const [generation, revision] of [[2n,0],[0,2n],[2,3],[2n,3n]]) {
      for (const sampling of ['default','nearest','linear']) {
        const metadata = {...view,kind,generation,revision,sampling};
        for (const options of [{}, {sampling:'default'}, {sampling:'default',alphaMask:true},
          {alphaMask:true,gradient:paint.linear('#ffffff','#000000')}]) {
          const node = assetImage.present(request,metadata,options);
          assert.equal(node.type,'image');
          assert.equal(Object.hasOwn(node.props,'filterMode'),false);
          assert.equal(node.props.asset,'original');
        }
        if (sampling !== 'default') {
          assert.equal(assetImage.present(request,metadata,{sampling}).props.filterMode,sampling);
          const other = sampling === 'linear' ? 'nearest' : 'linear';
          assert.throws(()=>assetImage.present(request,metadata,{sampling:other}),/conflicts/);
        }
      }
    }
  }
  const legacy = {...view,generation:0n,revision:0,sampling:'linear'};
  assert.equal(assetImage.present(request,legacy).props.filterMode,'linear');
  assert.equal(assetImage.present(request,legacy,{sampling:'default'}).props.filterMode,'linear');
  assert.throws(()=>assetImage.present(request,legacy,{alphaMask:true}),/unsupported/);
  assert.throws(()=>assetImage.present(request,{...legacy,sampling:'nearest'}),/unsupported/);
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


test('shared linear paint lowers only to native alpha-mask gradient props', () => {
  const gradient = paint.linear('#00123456', '#abcdef', 37.2);
  const options = {key:'art', alphaMask:true, gradient};
  for (const metadata of [view, {...view,kind:'media-artwork'},
    {...view,generation:0,revision:0n,sampling:'default'}]) {
    const node = assetImage.present(request,metadata,options);
    assert.equal(node.type,'image');
    assert.equal(node.props.asset,'original');
    assert.equal(node.props.alphaMask,true);
    assert.equal(node.props.gradientEnabled,true);
    assert.equal(node.props.gradientStartColor,'#00123456');
    assert.equal(node.props.gradientEndColor,'#FFABCDEF');
    assert.equal(node.props.gradientAngle,Math.fround(37.2));
    assert.equal(Object.hasOwn(node.props,'tint'),false);
    assert.equal(Object.hasOwn(node.props,'gradient'),false);
    assert.equal(Object.hasOwn(node.props,'gradientOffset'),false);
  }
  const pending = assetImage.present(request,{...view,availability:'pending'},options);
  assert.equal(pending.type,'spacer');
  assert.equal(pending.key,'art');
  assert.equal(pending.style.width,24);
  assert.equal(Object.hasOwn(pending.props ?? {},'gradientEnabled'),false);
  const solid = assetImage.present(request,view,{alphaMask:true,tint:'#fffabc'});
  assert.equal(Object.hasOwn(solid.props,'gradientEnabled'),false);
});

test('unversioned SVG, GUI-sprite and player-head metadata lower to their native image branches', () => {
  const base = {...view, generation:0, revision:0n, sampling:'default', colorEncoding:'unspecified'};
  for (const kind of ['svg', 'gui-sprite', 'player-head']) {
    const metadata = {...base, kind, intrinsicWidth:Math.fround(24), intrinsicHeight:Math.fround(32)};
    for (const options of [{}, {key:'asset'}, {style:{radius:4}}, {tint:'#70123456'}]) {
      let calls = 0;
      const node = assetImage.present(request, metadata, options, () => { calls++; return 'unavailable'; });
      assert.equal(calls, 0);
      assert.equal(node.type, 'image');
      assert.equal(node.key, options.key ?? '');
      assert.equal(node.props.asset, 'original');
      assert.equal(node.props.assetType, 'custom-media');
      assert.equal(node.props.intrinsicWidth, 20);
      assert.equal(node.props.intrinsicHeight, 30);
      assert.equal(node.props.interactive, false);
      assert.equal(node.props.pointerEvents, 'none');
      for (const field of ['filterMode', 'id', 'generation', 'revision', 'colorEncoding']) {
        assert.equal(Object.hasOwn(node.props, field), false);
      }
      if (options.tint === undefined) assert.equal(Object.hasOwn(node.props, 'tint'), false);
      else assert.equal(node.props.tint, '#70123456');
      if (options.style !== undefined) assert.equal(node.style.borderRadius, 4);
    }
  }
});

test('SVG gradient paint uses native linear tint props; unsupported kind options reject', () => {
  const base = {...view, generation:0, revision:0n, sampling:'default', colorEncoding:'unspecified'};
  const svg = {...base, kind:'svg'};
  const gradient = paint.linear('#00123456', '#abcdef', 37.2);
  const node = assetImage.present(request, svg, {key:'icon', alphaMask:true, gradient});
  assert.equal(node.type, 'image');
  assert.equal(node.props.alphaMask, true);
  assert.equal(node.props.gradientEnabled, true);
  assert.equal(node.props.gradientStartColor, '#00123456');
  assert.equal(node.props.gradientEndColor, '#FFABCDEF');
  assert.equal(node.props.gradientAngle, Math.fround(37.2));
  assert.equal(Object.hasOwn(node.props, 'tint'), false);
  assert.equal(node.props.asset, 'original');
  const tinted = assetImage.present(request, svg, {tint:'#70123456'});
  assert.equal(tinted.props.tint, '#70123456');
  assert.equal(Object.hasOwn(tinted.props, 'gradientEnabled'), false);

  const unsupported = [
    ['svg', {alphaMask:true}],
    ['svg', {sampling:'linear'}],
    ['svg', {sampling:'nearest'}],
    ['gui-sprite', {sampling:'linear'}],
    ['gui-sprite', {sampling:'nearest'}],
    ['gui-sprite', {alphaMask:true}],
    ['gui-sprite', {alphaMask:true, gradient}],
    ['gui-sprite', {gradient}],
    ['player-head', {sampling:'nearest'}],
    ['player-head', {alphaMask:true}],
    ['player-head', {alphaMask:true, gradient}],
    ['player-head', {gradient}],
  ];
  for (const [kind, options] of unsupported) {
    assert.throws(() => assetImage.present(request, {...base, kind}, options), TypeError,
      `${kind} ${JSON.stringify(Object.keys(options))}`);
  }
  for (const kind of ['svg', 'gui-sprite', 'player-head']) {
    for (const [generation, revision] of [[2n,0n], [0n,2n], [2,3]]) {
      assert.throws(() => assetImage.present(request, {...base, kind, generation, revision}),
        /Unsupported versioned image asset kind/);
    }
    for (const sampling of ['nearest', 'linear']) {
      assert.throws(() => assetImage.present(request, {...base, kind, sampling}),
        /sampling is unsupported/);
    }
  }
  assert.throws(() => assetImage.present(request, {...base, kind:'item'}), /Unsupported image asset kind/);

  const head = {...base, kind:'player-head'};
  assert.equal(Object.hasOwn(assetImage.present(request, head, {}).props, 'secondLayer'), false);
  assert.equal(assetImage.present(request, head, {secondLayer:false}).props.secondLayer, false);
  assert.equal(assetImage.present(request, head, {secondLayer:true}).props.secondLayer, true);
  for (const kind of ['svg', 'gui-sprite', 'texture']) {
    assert.throws(() => assetImage.present(request, {...base, kind}, {secondLayer:false}), /player-head/);
  }
  for (const secondLayer of [0, 'true', null, {}]) {
    assert.throws(() => assetImage.present(request, head, {secondLayer}), TypeError);
  }
});

test('gradient rejects unsupported or ambiguous paint even before asset readiness', () => {
  const gradient = paint.linear('#ffffff','#000000');
  for (const options of [{gradient}, {alphaMask:false,gradient},
    {alphaMask:true,gradient,tint:'#ffffff'},
    {alphaMask:true,gradient:paint.linear('#ffffff','#000000',90,1)},
    {alphaMask:true,gradient:paint.solid('#ffffff')},
    {alphaMask:true,gradient:{...gradient,angle:NaN}},
    {alphaMask:true,gradient:{...gradient,angle:undefined}},
    {alphaMask:true,gradient:{...gradient,offset:'0'}},
    {alphaMask:true,gradient:{...gradient,extra:true}}]) {
    assert.throws(()=>assetImage.present(request,null,options));
    assert.throws(()=>assetImage.present(request,view,options));
  }
  let calls = 0;
  const accessor = {...gradient};
  Object.defineProperty(accessor,'angle',{enumerable:true,get(){calls++;return 90;}});
  assert.throws(()=>assetImage.present(request,view,{alphaMask:true,gradient:accessor}),TypeError);
  assert.equal(calls,0);
  assert.throws(()=>assetImage.present(request,{...view,generation:0,revision:0n},
    {alphaMask:true,gradient,sampling:'linear'}),TypeError);
});
