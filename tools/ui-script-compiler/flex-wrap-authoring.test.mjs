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

let checks = 0;
const eq = (actual, expected, message) => { assert.equal(actual, expected, message); checks++; };
const bad = (fn, expected = TypeError) => { assert.throws(fn, expected); checks++; };
const strict = globalThis.__combatant_ui_validation;

// Canonical keys, values and aliases are generated from the schema.
for (const key of ['flexWrap', 'lineGap', 'alignSelf', 'alignContent'])
  eq(ui.contract.styleKeys.includes(key), true, key);
const wrapping = ui.panel({ key: 'wrap', flexWrap: 'wrap', gap: 5, lineGap: 7,
  alignSelf: 'center', alignContent: 'space-around', style: { padding: 2 } });
eq(wrapping.style.flexWrap, 'wrap');
eq(wrapping.style.gap, 5);
eq(wrapping.style.lineGap, 7);
eq(wrapping.style.alignSelf, 'center');
eq(wrapping.style.alignContent, 'around');
eq(wrapping.style.paddingLeft, 2);
for (const key of ['flexWrap', 'lineGap', 'alignSelf', 'alignContent'])
  eq(Object.hasOwn(wrapping.props, key), false, `promoted ${key} leaked into props`);
const inline = ui.panel({ key: 'inline', style: { flexWrap: 'wrap', gap: 5, lineGap: 7,
  alignSelf: 'center', alignContent: 'space-around' } });
eq(inline.style.flexWrap, 'wrap');
eq(inline.style.lineGap, 7);
eq(inline.style.alignSelf, 'center');
eq(inline.style.alignContent, 'around');
eq(ui.h('panel', { flexWrap: 'wrap', lineGap: 2, alignSelf: 'stretch' }).style.flexWrap, 'wrap');
eq(ui.h('panel', { alignContent: 'space-evenly' }).style.alignContent, 'evenly');

// Explicit and omitted fields stay sparse and replace independently across layers.
const sparse = ui.style({ flexWrap: 'wrap', gap: 4, lineGap: 8, alignSelf: 'end', alignContent: 'between' },
  { lineGap: null, alignSelf: undefined, alignContent: null });
eq(sparse.flexWrap, 'wrap');
eq(sparse.gap, 4);
eq(sparse.lineGap, 8);
eq(sparse.alignSelf, 'end');
eq(sparse.alignContent, 'between');
eq(ui.panel({ style: { flexWrap: 'wrap' } }).style.lineGap, undefined);
eq(ui.panel({ style: { flexWrap: 'wrap' } }).style.alignSelf, undefined);
eq(ui.panel({ style: { flexWrap: 'wrap' } }).style.alignContent, undefined);
const recipe = ui.styleRecipe({ base: { flexWrap: 'wrap', lineGap: 6, alignContent: 'between' },
  variants: { compact: { wrap: { lineGap: 2, alignContent: 'space-evenly' } } }, defaults: { compact: 'wrap' } });
eq(recipe().flexWrap, 'wrap');
eq(recipe().lineGap, 2);
eq(recipe().alignContent, 'evenly');
eq(recipe().alignSelf, undefined);
eq(recipe({}, { override: { flexWrap: 'nowrap', lineGap: null } }).flexWrap, 'nowrap');
eq(recipe({}, { override: { flexWrap: 'nowrap', lineGap: null } }).lineGap, 2);
const modifierNode = ui.panel({ key: 'modifier', style: { lineGap: 3 } });
const modified = ui.modify(modifierNode, ui.styleModifier({ flexWrap: 'wrap', alignSelf: 'stretch' }));
eq(modified.style.flexWrap, 'wrap');
eq(modified.style.alignSelf, 'stretch');
eq(modified.style.lineGap, 3);
eq(modifierNode.style.flexWrap, undefined);

// Values and aliases match the native enum parsers and A1-008 vocabulary.
const wrapValues = [['nowrap', 'nowrap'], ['wrap', 'wrap']];
for (const [value, canonical] of wrapValues) {
  eq(ui.panel({ style: { flexWrap: value } }).style.flexWrap, canonical);
  eq(ui.panel({ flexWrap: value }).style.flexWrap, canonical);
  eq(layout.flow({ direction: 'row', wrap: value })(ui.panel()).style.flexWrap, canonical);
  eq(ui.styleModifier({ flexWrap: value })(ui.panel()).style.flexWrap, canonical);
}
const justifyValues = [['around', 'around'], ['space-around', 'around'], ['evenly', 'evenly'], ['space-evenly', 'evenly'], ['between', 'between'], ['space-between', 'between']];
for (const [value, canonical] of justifyValues) {
  eq(ui.panel({ style: { justifyContent: value } }).style.justifyContent, canonical);
  eq(ui.panel({ justifyContent: value }).style.justifyContent, canonical);
  eq(ui.panel({ style: { justify: value } }).style.justifyContent, canonical);
  eq(layout.flow({ direction: 'row', justify: value })(ui.panel()).style.justifyContent, canonical);
  eq(layout.grid({ columns: [10], justify: value })(ui.panel()).style.justifyContent, canonical);
  eq(layout.profile({ flow: { direction: 'row', justify: value } })(ui.panel()).style.justifyContent, canonical);
  eq(layout.responsiveFlow({ direction: 'row' }, [{ minWidth: 10, flow: { justify: value } }])(10)(ui.panel()).style.justifyContent, canonical);
  eq(layout.responsive({}, [{ minWidth: 10, layout: { flow: { direction: 'row', justify: value } } }])(10)(ui.panel()).style.justifyContent, canonical);
  eq(layout.adaptive({}, [{ minHeight: 10, layout: { flow: { direction: 'row', justify: value } } }])(10, 10)(ui.panel()).style.justifyContent, canonical);
}
const alignContentValues = [['start', 'start'], ['left', 'start'], ['center', 'center'], ['middle', 'center'],
  ['end', 'end'], ['right', 'end'], ['stretch', 'stretch'], ['fill', 'stretch'],
  ['between', 'between'], ['space-between', 'between'], ['around', 'around'], ['space-around', 'around'],
  ['evenly', 'evenly'], ['space-evenly', 'evenly']];
for (const [value, canonical] of alignContentValues) {
  eq(ui.panel({ style: { alignContent: value } }).style.alignContent, canonical);
  eq(ui.panel({ alignContent: value }).style.alignContent, canonical);
  eq(layout.flow({ direction: 'row', wrap: 'wrap', alignContent: value })(ui.panel()).style.alignContent, canonical);
  eq(layout.responsiveFlow({ direction: 'row' }, [{ minWidth: 10, flow: { alignContent: value } }])(10)(ui.panel()).style.alignContent, canonical);
}
const alignSelfValues = [['start', 'start'], ['top', 'start'], ['center', 'center'], ['middle', 'center'],
  ['end', 'end'], ['bottom', 'end'], ['stretch', 'stretch'], ['fill', 'stretch']];
for (const [value, canonical] of alignSelfValues) {
  eq(ui.panel({ style: { alignSelf: value } }).style.alignSelf, canonical);
  eq(ui.panel({ alignSelf: value }).style.alignSelf, canonical);
  eq(layout.profile({ alignSelf: value })(ui.panel()).style.alignSelf, canonical);
  eq(layout.responsive({}, [{ minWidth: 10, layout: { alignSelf: value } }])(10)(ui.panel()).style.alignSelf, canonical);
  eq(layout.adaptive({}, [{ minHeight: 10, layout: { alignSelf: value } }])(10, 10)(ui.panel()).style.alignSelf, canonical);
}

// Negative gap and lineGap share one nonnegative native-float contract across all authoring paths.
const gaps = [0, -0, 0.25, 2, 2 ** -149, Number.MIN_VALUE, Math.fround(3.4028234663852886e38)];
for (const value of gaps) {
  const expected = value === 0 ? 0 : value;
  for (const key of ['gap', 'lineGap']) {
    eq(ui.panel({ style: { [key]: value } }).style[key], expected);
    eq(ui.panel({ [key]: value }).style[key], expected);
    eq(ui.styleModifier({ [key]: value })(ui.panel()).style[key], expected);
    eq(ui.styleRecipe({ base: { [key]: value } })()[key], expected);
  }
  eq(layout.flow({ direction: 'row', gap: value })(ui.panel()).style.gap, expected);
  eq(layout.flow({ direction: 'row', lineGap: value })(ui.panel()).style.lineGap, expected);
  eq(layout.grid({ columns: [10], gap: value })(ui.panel()).style.gap, expected);
  eq(layout.profile({ flow: { direction: 'row', lineGap: value } })(ui.panel()).style.lineGap, expected);
  eq(layout.responsive({}, [{ minWidth: 10, layout: { flow: { direction: 'row', lineGap: value } } }])(10)(ui.panel()).style.lineGap, expected);
  eq(layout.adaptive({}, [{ minHeight: 10, layout: { flow: { direction: 'row', lineGap: value } } }])(10, 20)(ui.panel()).style.lineGap, expected);
}
const invalidGaps = [-1, -Number.MIN_VALUE, -1e-30, NaN, Infinity, -Infinity, Number.MAX_VALUE, true, {}, [], '', '2', '0%', 'auto'];
for (const value of invalidGaps) {
  for (const key of ['gap', 'lineGap']) {
    bad(() => ui.panel({ style: { [key]: value } }), TypeError);
    bad(() => ui.panel({ [key]: value }), TypeError);
    bad(() => ui.styleModifier({ [key]: value }), TypeError);
    bad(() => ui.styleRecipe({ base: { [key]: value } }), TypeError);
    bad(() => ui.style({ [key]: value }), TypeError);
  }
  bad(() => layout.flow({ direction: 'row', gap: value }), TypeError);
  bad(() => layout.flow({ direction: 'row', lineGap: value }), TypeError);
  bad(() => layout.grid({ columns: [10], gap: value }), TypeError);
  bad(() => layout.profile({ flow: { direction: 'row', gap: value } }), TypeError);
  bad(() => layout.responsiveFlow({ direction: 'row' }, [{ minWidth: 10, flow: { lineGap: value } }]), TypeError);
  bad(() => layout.responsive({}, [{ minWidth: 120, layout: { flow: { direction: 'row', gap: value } } }]), TypeError);
  bad(() => layout.adaptive({}, [{ minHeight: 20, layout: { flow: { direction: 'row', lineGap: value } } }]), TypeError);
}

// Invalid enum values are rejected by strict JS validation and unconditionally by layout profile helpers.
for (const [key, value] of [['flexWrap', 'wrap-reverse'], ['alignContent', 'baseline'], ['alignSelf', 'space-between']]) {
  if (strict) {
    bad(() => ui.panel({ style: { [key]: value } }), TypeError);
    bad(() => ui.panel({ [key]: value }), TypeError);
    bad(() => ui.styleModifier({ [key]: value }), TypeError);
  }
}
// styleChoice canonicalization rejects unsupported names even in release mode.
for (const profile of [
  () => layout.flow({ direction: 'row', wrap: 'wrap-reverse' }),
  () => layout.flow({ direction: 'row', alignContent: 'baseline' }),
  () => layout.flow({ direction: 'row', justify: 'baseline' }),
  () => layout.grid({ columns: [10], justify: 'baseline' }),
  () => layout.profile({ alignSelf: 'space-between' }),
]) bad(profile, TypeError);
bad(() => layout.flow({ direction: 'row', surprise: 1 }), TypeError);

// Cumulative responsive/adaptive profiles preserve omitted wrapped-flow fields and replace supplied ones.
const responsive = layout.responsive({ flow: { direction: 'row', wrap: 'wrap', gap: 4, lineGap: 6,
  alignContent: 'between', justify: 'around' } }, [
  { minWidth: 100, layout: { flow: { direction: 'column' } } },
  { minWidth: 200, layout: { flow: { lineGap: 2, alignContent: 'space-evenly', justify: 'space-evenly' } } },
]);
const wide = responsive(0)(ui.panel());
eq(wide.style.flexWrap, 'wrap');
eq(wide.style.flexDirection, 'row');
eq(wide.style.gap, 4);
eq(wide.style.lineGap, 6);
eq(wide.style.alignContent, 'between');
eq(wide.style.justifyContent, 'around');
const medium = responsive(100)(ui.panel());
eq(medium.style.flexDirection, 'column');
eq(medium.style.flexWrap, 'wrap');
eq(medium.style.lineGap, 6);
eq(medium.style.alignContent, 'between');
eq(medium.style.justifyContent, 'around');
const narrow = responsive(200)(ui.panel());
eq(narrow.style.lineGap, 2);
eq(narrow.style.alignContent, 'evenly');
eq(narrow.style.justifyContent, 'evenly');
eq(narrow.style.flexWrap, 'wrap');
const adaptive = layout.adaptive({ flow: { direction: 'row', wrap: 'nowrap' } }, [
  { maxWidth: 100, layout: { flow: { wrap: 'wrap', lineGap: 5, alignContent: 'around' }, alignSelf: 'center' } },
  { minWidth: 200, layout: { alignSelf: 'end' } },
]);
eq(adaptive(50, 10)(ui.panel()).style.flexWrap, 'wrap');
eq(adaptive(50, 10)(ui.panel()).style.alignSelf, 'center');
eq(adaptive(300, 10)(ui.panel()).style.flexWrap, 'nowrap');
eq(adaptive(300, 10)(ui.panel()).style.alignSelf, 'end');
eq(adaptive(300, 10)(ui.panel()).style.lineGap, undefined);

console.log(`flex wrap authoring: ${checks} assertions (${strict ? 'strict' : 'release'})`);
