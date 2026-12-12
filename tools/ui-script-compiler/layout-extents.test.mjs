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
const { ui } = await import(new URL('ui.js', api));
const { layout } = await import(new URL('layout.js', api));

const node = ui.panel({key:'x',style:{width:'50%',height:20,minWidth:'10%',maxWidth:100,aspectRatio:2,flexBasis:27}});
const fields = ['width','height','minWidth','minHeight','maxWidth','maxHeight','aspectRatio'];
const invalid = [-1,-Number.MIN_VALUE,NaN,Infinity,-Infinity,Number.MAX_VALUE,true,{},'',
  ' 50%','50%\n','-0%','1e2%','12','1px','FILL','9'.repeat(400)+'%'];
for (const key of fields) {
  const values = key === 'aspectRatio' ? [0,-0,2.5] : ['width','height'].includes(key)
    ? [0,-0,20,'0%','150%','auto','fill','fit'] : [0,-0,20,'0%','150%'];
  for (const value of values) {
    const expected = Object.is(value,-0) ? 0 : value;
    assert.equal(ui.panel({style:{[key]:value}}).style[key],expected);
    assert.equal(ui.panel({[key]:value}).style[key],expected);
    assert.equal(layout.frame({[key]:value})(ui.panel()).style[key],expected);
    assert.equal(ui.styleModifier({[key]:value})(ui.panel()).style[key],expected);
  }
  for (const value of invalid) {
    for (const render of [() => ui.panel({style:{[key]:value}}),() => ui.panel({[key]:value}),
      () => layout.frame({[key]:value}),() => ui.styleModifier({[key]:value}),
      () => ui.styleRecipe({base:{[key]:value}})]) assert.throws(render, TypeError);
  }
}
for (const value of ['auto','fill','fit']) assert.throws(() => layout.frame({minWidth:value}), TypeError);
assert.throws(() => layout.frame({aspectRatio:Number.MIN_VALUE}), TypeError);
assert.throws(() => layout.frame({minWidth:'80%',maxWidth:'50%'}), RangeError);
assert.throws(() => layout.frame({minWidth:80,maxWidth:50}), RangeError);
assert.equal(layout.frame({minWidth:80,maxWidth:'50%'})(ui.panel()).style.minWidth,80);
// Bound ordering uses the same binary32 conversion as the native extent parser.
const nativeUpper = Math.fround(0.7);
assert.ok(nativeUpper < 0.7);
for (const [min, max] of [[0.7,nativeUpper], ['70.00000001%','70%']]) {
  const limits = {minWidth:min,maxWidth:max};
  assert.equal(layout.frame(limits)(ui.panel()).style.minWidth,min);
  assert.equal(ui.modify(ui.panel({style:{maxWidth:max}}),
    layout.frame({minWidth:min})).style.minWidth,min);
  assert.equal(layout.profile({frame:limits})(ui.panel()).style.maxWidth,max);
  const cumulative = layout.responsive({frame:{maxWidth:max}},
    [{minWidth:10,layout:{frame:{minWidth:min}}}]);
  assert.equal(cumulative(10)(ui.panel()).style.minWidth,min);
  const independent = layout.adaptive({frame:{maxWidth:max}},
    [{minWidth:10,layout:{frame:{minWidth:min}}}]);
  assert.equal(independent(10,20)(ui.panel()).style.minWidth,min);
}
assert.throws(()=>layout.frame({minHeight:Math.fround(0.7+2**-23),maxHeight:nativeUpper}),RangeError);
assert.throws(()=>layout.frame({minWidth:'70.1%',maxWidth:'70%'}),RangeError);
assert.equal(ui.style({width:'50%',aspectRatio:2},{width:null,aspectRatio:undefined}).width,'50%');
assert.equal(ui.style({width:'50%',aspectRatio:2},{width:null,aspectRatio:undefined}).aspectRatio,2);
assert.equal(layout.frame({width:null,height:null,aspectRatio:null})(node).style.width,'50%');
assert.equal(layout.frame({width:0,aspectRatio:0})(node).style.aspectRatio,0);
const responsive = layout.responsive({frame:{width:'50%',aspectRatio:2}},[
  {minWidth:100,layout:{frame:{width:null,aspectRatio:null}}},
  {minWidth:200,layout:{frame:{width:'fill',aspectRatio:0}}}]);
assert.equal(responsive(100)(node).style.width,'50%');
assert.equal(responsive(200)(node).style.width,'fill');
assert.equal(responsive(200)(node).style.aspectRatio,0);
const adaptive = layout.adaptive({frame:{width:'50%'}},[{minWidth:100,layout:{frame:{width:'fit'}}}]);
assert.equal(adaptive(90,1)(node).style.width,'50%');
assert.equal(adaptive(100,1)(node).style.width,'fit');
// Host UiScriptRenderContext dimensions are Java floats, not binary64.
// A threshold must select the same profile at its authored and transported values.
const minPositiveFloat = 2 ** -149;
const maxFiniteFloat = Math.fround(3.4028234663852886e38);
for (const axis of ['width','height']) {
  const field = axis === 'width' ? 'minWidth' : 'minHeight';
  const decimal = 0.7; // rounds down, unlike 0.1
  const rounded = Math.fround(decimal);
  const previous = Math.fround(decimal - 2 ** -23);
  const selectors = [
    layout.responsiveFlow({direction:'row'}, [{[field]:decimal,flow:{direction:'column'}}], axis),
    layout.responsive({flow:{direction:'row'}}, [{[field]:decimal,layout:{flow:{direction:'column'}}}], axis),
  ];
  for (const select of selectors) {
    assert.equal(select(previous)(ui.panel()).style.flexDirection,'row');
    assert.equal(select(decimal)(ui.panel()).style.flexDirection,'column');
    assert.strictEqual(select(decimal),select(rounded));
    assert.strictEqual(select(rounded),select(maxFiniteFloat));
    assert.equal(select(Number.MIN_VALUE)(ui.panel()).style.flexDirection,'row');
    assert.strictEqual(select(-0),select(0));
    for (const bad of [-Number.MIN_VALUE,NaN,Infinity,Number.MAX_VALUE,'0.7']) {
      assert.throws(()=>select(bad),TypeError);
    }
  }
  for (const factory of [
    values=>layout.responsiveFlow({direction:'row'}, values.map(v=>({[field]:v,flow:{direction:'column'}})), axis),
    values=>layout.responsive({flow:{direction:'row'}}, values.map(v=>({[field]:v,layout:{flow:{direction:'column'}}})), axis),
  ]) {
    assert.throws(()=>factory([Number.MIN_VALUE]),RangeError);
    assert.throws(()=>factory([decimal,decimal+1e-10]),RangeError);
    assert.throws(()=>factory([decimal,rounded]),RangeError);
    assert.throws(()=>factory([2,1]),RangeError);
    const select=factory([minPositiveFloat,maxFiniteFloat]);
    assert.notStrictEqual(select(0),select(minPositiveFloat));
    assert.notStrictEqual(select(minPositiveFloat),select(maxFiniteFloat));
    assert.strictEqual(select(minPositiveFloat),select(Math.fround(minPositiveFloat)));
  }
}
const fractional = layout.adaptive({frame:{width:10}}, [
  {minWidth:0.1,maxWidth:0.7,minHeight:0.7,maxHeight:1.1,layout:{frame:{width:20}}},
  {minWidth:0.7,layout:{frame:{width:30}}},
  {minHeight:0.7,layout:{frame:{width:40}}},
]);
const chosen = (w,h) => fractional(w,h)(ui.panel()).style.width;
assert.equal(chosen(Math.fround(0.1),Math.fround(0.7)),20);
assert.equal(chosen(0.1,0.7),20);
assert.equal(chosen(Math.fround(0.7),Math.fround(0.7)),30);
assert.equal(chosen(0.7,0.7),30);
assert.equal(chosen(0.1,Math.fround(1.1)),40);
assert.equal(chosen(0.1,Math.fround(0.7-2**-23)),10);
assert.strictEqual(fractional(0.1,0.7),fractional(Math.fround(0.1),Math.fround(0.7)));
for (const rule of [{maxWidth:Number.MIN_VALUE},{minWidth:0.7,maxWidth:0.7000000001},
  {minHeight:0.1,maxHeight:0.10000000001}]) {
  assert.throws(()=>layout.adaptive({},[{...rule,layout:{}}]),RangeError);
}
for (const bad of [-Number.MIN_VALUE,NaN,Infinity,Number.MAX_VALUE]) {
  assert.throws(()=>fractional(bad,0),TypeError);
  assert.throws(()=>fractional(0,bad),TypeError);
}
const unbounded=layout.adaptive({frame:{height:1}},[{minWidth:maxFiniteFloat,layout:{frame:{height:2}}}]);
assert.equal(unbounded(maxFiniteFloat,maxFiniteFloat)(ui.panel()).style.height,2);
assert.equal(unbounded(0,0)(ui.panel()).style.height,1);
console.log('layout extent authoring: '+(globalThis.__combatant_ui_validation?'strict':'release')+' OK');
