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
const examples = [
  [{paddingLeft:2},{padding:8},{paddingLeft:8,paddingRight:8,paddingTop:8,paddingBottom:8}],
  [{padding:2},{paddingX:8},{paddingLeft:8,paddingRight:8,paddingTop:2,paddingBottom:2}],
  [{paddingX:8,paddingLeft:1},{padding:3,paddingRight:4},{paddingLeft:3,paddingRight:4,paddingTop:3,paddingBottom:3}],
  [{marginLeft:-8},{margin:0},{marginLeft:0,marginRight:0,marginTop:0,marginBottom:0}],
  [{fontSize:18},{fontScale:1.5},{fontSize:undefined,fontScale:1.5}],
  [{fontScale:1.5},{fontSize:20},{fontSize:20,fontScale:undefined}],
  [{fontSize:18},{textScale:1.5},{fontSize:undefined,fontScale:1.5}],
  [{textOverflow:'ellipsis'},{ellipsis:false},{textOverflow:undefined,ellipsis:false}],
  [{ellipsis:true},{textOverflow:'clip'},{textOverflow:'clip',ellipsis:undefined}],
  [{absolute:true},{position:'relative'},{absolute:undefined,position:'relative'}],
  [{position:'absolute'},{absolute:false},{absolute:undefined,position:'relative'}],
  [{gridTemplateColumns:'20',gridTemplateRows:'10'},{gridTemplateColumns:'none'},
    {gridTemplateColumns:'none',gridTemplateRows:'none'}],
  [{width:12,flexGrow:2},{width:null,flexGrow:null},{width:12,flexGrow:2}],
];
let count = 0;
for (const [a,b,expected] of examples) {
  Object.freeze(a); Object.freeze(b);
  const paths = [
    () => ui.style(a,b),
    () => ui.panel({style:ui.style(a,b)}).style,
    () => ui.h('panel',{style:ui.style(a,b)}).style,
    () => ui.modify(ui.panel(),ui.styleModifier(a),ui.styleModifier(b)).style,
    () => ui.styleRecipe({base:a})({},{override:b}),
  ];
  for (const resolve of paths) {
    const actual = resolve();
    for (const key of Object.keys(expected)) assert.equal(actual[key],expected[key],key);
    count++;
  }
}
console.log(`style layer precedence: ${count} scenarios`);

// Default resolution must validate each grid layer against base/theme, exactly
// as explicit selection does. The final flattened style alone can be valid.
const gridCases = [
  { initial: { gridRow: 65535, rowSpan: 1 },
    first: { rowSpan: 2 }, last: { gridRow: 0 },
    validFirst: { gridRow: 0 }, validLast: { rowSpan: 2 } },
  { initial: { gridColumn: 65535, columnSpan: 1 },
    first: { columnSpan: 2 }, last: { gridColumn: 0 },
    validFirst: { gridColumn: 0 }, validLast: { columnSpan: 2 } },
  { initial: { gridTemplateColumns: 'none' },
    first: { gridTemplateRows: '10' }, last: { gridTemplateColumns: '20' },
    validFirst: { gridTemplateColumns: '20' }, validLast: { gridTemplateRows: '10' } },
];
for (const { initial, first, last, validFirst, validLast } of gridCases) {
  for (const asTheme of [false, true]) {
    const layers = asTheme ? { theme: initial } : undefined;
    const make = (a, b) => ui.styleRecipe({
      base: asTheme ? undefined : initial,
      variants: { first: { yes: a }, last: { yes: b } },
      defaults: { first: 'yes', last: 'yes' },
    });
    const invalid = make(first, last);
    // The later layer restores a valid final style but cannot excuse the
    // invalid intermediate merge; this applies even to default selection.
    assert.throws(() => invalid(undefined, layers), TypeError);
    assert.throws(() => invalid({}, layers), TypeError);
    assert.throws(() => invalid({ first: 'yes', last: 'yes' }, layers), TypeError);
    assert.throws(() => ui.modify(ui.panel(), invalid.modifier(undefined, layers)), TypeError);
    const valid = make(validFirst, validLast);
    const expected = ui.style(initial, validFirst, validLast);
    assert.deepEqual(valid(undefined, layers), expected);
    assert.deepEqual(valid({}, layers), expected);
    assert.deepEqual(ui.modify(ui.panel(), valid.modifier(undefined, layers)).style, expected);
  }
  // Compound layers are evaluated after selected variants, even if the
  // compound would repair the invalid combination in the preceding layer.
  const compound = ui.styleRecipe({ base: initial,
    variants: { state: { on: first } }, defaults: { state: 'on' },
    compound: [{ when: { state: 'on' }, style: last }],
  });
  assert.throws(() => compound(), TypeError);
  assert.throws(() => compound({}), TypeError);
}
