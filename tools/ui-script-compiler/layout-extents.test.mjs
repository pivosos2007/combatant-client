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
console.log('layout extent authoring: '+(globalThis.__combatant_ui_validation?'strict':'release')+' OK');
