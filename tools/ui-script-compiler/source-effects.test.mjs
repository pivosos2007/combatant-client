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
const { surfaceEffects } = await import(new URL('surface-effects.js', api));
const fx = surfaceEffects.source;
const steps = [fx.brightness(.5), fx.invert(), fx.duotone('#001122', 0xabcdef, .4), fx.solarize(.6, .1)];
const field = fx.linear(0, 0, 1, 0, 0, 1, 'SMOOTH');
const description = fx.scope({ CONTENT: steps, BORDER: [fx.mask()], DECORATION: [] }, field);
steps.length = 0;
assert.deepEqual(description.roles.CONTENT.map(x => x.kind), ['brightness', 'invert', 'duotone', 'solarize']);
assert.deepEqual(description.roles.CONTENT[2], {kind:'duotone',shadowRgb:0x001122,highlightRgb:0xabcdef,strength:Math.fround(.4)});
assert.ok(Object.isFrozen(description) && Object.isFrozen(description.roles) && Object.isFrozen(description.field));
assert.ok(Object.isFrozen(description.roles.CONTENT) && description.roles.CONTENT.every(Object.isFrozen));
assert.deepEqual(fx.scope({CONTENT:[]}), {roles:{CONTENT:[]},field:null});
assert.deepEqual(fx.scope({CONTENT:[fx.mix('#ABCDEF'),fx.opacity(.25),fx.saturation(0),fx.contrast(2)]}).roles.CONTENT,
  [{kind:'mix',rgb:0xabcdef,strength:1},{kind:'opacity',multiplier:.25},{kind:'saturation',factor:0},{kind:'contrast',factor:2}]);
for (const value of [NaN, Infinity, -1, 1.00000001, 1e-100, '1']) assert.throws(()=>fx.invert(value),RangeError);
for (const value of ['#FF123456', '#123456\n', 0xff000000, 1.5]) assert.throws(()=>fx.mix(value),RangeError);
assert.throws(()=>fx.linear(0,0,1e-100,0),RangeError);
assert.throws(()=>fx.linear(1,0,1.00000001,0),RangeError);
assert.throws(()=>fx.scope({BACKDROP:[fx.invert()]}),TypeError);
assert.throws(()=>fx.scope({CONTENT:[{kind:'invert',strength:undefined}]}),RangeError);
assert.throws(()=>fx.scope({CONTENT:[{kind:'mask',inverted:undefined}]}),TypeError);
assert.throws(()=>fx.scope({CONTENT:[{kind:'invert',strength:1,extra:true}]}),TypeError);
assert.throws(()=>fx.scope({CONTENT:new Array(1)}),TypeError);
assert.throws(()=>fx.scope({CONTENT:Array(33).fill(fx.invert()),BORDER:Array(32).fill(fx.invert())}),TypeError);
let reads=0;
assert.throws(()=>fx.scope({CONTENT:[{kind:'invert',get strength(){reads++;return 1;}}]}),TypeError);
assert.equal(reads,0);
const Card = surfaceEffects.define({}, (_props, scope) => ui.panel({key:scope.key,meta:{policy:description}}));
const card = Card({key:'card'});
assert.deepEqual(card.meta.policy,description);
assert.equal(card.props.policy,undefined);
console.log('source effect authoring fixtures');
