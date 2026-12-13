/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
const api = new URL("../../src/main/resources/assets/combatant/ui/api/", import.meta.url);
const contract = JSON.parse(readFileSync(new URL("ui.contract.json", api), "utf8"));
const schema = JSON.parse(readFileSync(new URL("ui.schema.json", import.meta.url), "utf8"));
assert.deepEqual(contract.portalOpening, schema.portalOpening);
globalThis.__combatant_ui_contract = contract;
globalThis.__combatant_ui_validation = process.argv.includes("--strict");
const { portal } = await import(new URL("portal.js", api));

const defaults = {mode:"non-modal", side:"bottom", alignment:"start", width:120, height:48,
  gap:0, viewportInset:0, flip:true, minAnchorWidth:false, minWidth:1, minHeight:1,
  escape:true, outsidePrimary:true};
const authored = {width:120, height:48};
const declaration = portal.opening(authored);
assert.deepEqual(declaration, defaults);
assert.equal(Object.keys(declaration).length, 13);
assert.equal(Object.isFrozen(declaration), true);
assert.notEqual(declaration, portal.opening(authored));
assert.deepEqual(authored, {width:120, height:48});
assert.deepEqual(portal.opening(Object.assign(Object.create(null), authored)), defaults);
assert.deepEqual(portal.opening({...defaults, mode:"modal", side:"left", alignment:"end", gap:0.1,
  viewportInset:3, flip:false, minAnchorWidth:true, minWidth:130, minHeight:50, escape:false,
  outsidePrimary:false}), {...defaults, mode:"modal", side:"left", alignment:"end", gap:Math.fround(0.1),
  viewportInset:3, flip:false, minAnchorWidth:true, minWidth:130, minHeight:50, escape:false, outsidePrimary:false});
for (const side of ["top", "bottom", "left", "right"]) assert.equal(portal.opening({...authored,side}).side,side);
for (const alignment of ["start", "center", "end"]) assert.equal(portal.opening({...authored,alignment}).alignment,alignment);
assert.equal(portal.opening({...authored, width:2**-149}).width, 2**-149);
assert.equal(portal.opening({...authored, gap:Number.MIN_VALUE}).gap, 0);
assert.equal(portal.opening({...authored, gap:-0}).gap, 0);
const bad = options => assert.throws(() => portal.opening(options), TypeError);
for (const options of [undefined,null,[],new Date(),Object.create({width:10,height:20}),{}, {width:10},
  {...authored, extra:true}, {...authored, [Symbol("field")]:0}, {...authored, mode:"modal "},
  {...authored, side:"auto"}, {...authored, alignment:"stretch"}, {...authored, mode:undefined},
  {...authored, escape:null}, {...authored, flip:1}, {...authored, width:1n}, {...authored, width:"120"},
  {...authored, gap:-Number.MIN_VALUE}, {...authored, viewportInset:-1}]) bad(options);
for (const field of ["width","height","minWidth","minHeight"]) {
  for (const value of [0,-1,Number.MIN_VALUE,Number.MAX_VALUE,NaN,Infinity,-Infinity,null,undefined]) {
    bad({...authored,[field]:value});
  }
}
for (const field of ["gap","viewportInset"]) {
  for (const value of [-1,Number.MAX_VALUE,NaN,Infinity,null,undefined]) bad({...authored,[field]:value});
}
for (const field of ["flip","minAnchorWidth","escape","outsidePrimary"]) {
  for (const value of [0,"false",null,undefined]) bad({...authored,[field]:value});
}
let reads = 0;
bad(Object.defineProperty({...authored}, "width", {enumerable:true,get(){ reads++; return 120; }}));
assert.equal(reads,0);
bad(Object.defineProperty({...authored}, "gap", {value:1}));
assert.throws(() => { declaration.width = 2; }, TypeError);
console.log("portal opening authoring: PASS");
