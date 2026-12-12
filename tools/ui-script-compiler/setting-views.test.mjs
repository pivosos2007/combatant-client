/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import { settings } from '../../src/main/resources/assets/combatant/ui/api/settings.js';
import { renderTracked } from '../../src/main/resources/assets/combatant/ui/api/dependency_tracking.js';

let count = 0;
function eq(a, b) { assert.deepEqual(a, b); count++; }
function bad(fn) { assert.throws(fn, TypeError); count++; }
function view(value, revision = 0, writable = true) {
  return Object.freeze({ revision, committed: value, display: value, editing: false, writable });
}
const values = {
  boolean: [true, false], string: ['', '😀', 'text\n'], int: [-2147483648, 0, 2147483647],
  long: [Number.MIN_SAFE_INTEGER, Number.MAX_SAFE_INTEGER, -(1n << 63n), (1n << 63n) - 1n],
  float: [-0, Math.fround(0.1), Math.fround(3.4028234663852886e38), Math.fround(2 ** -149)],
  double: [-0, 0.1, Number.MAX_VALUE, Number.MIN_VALUE],
};
for (const [kind, samples] of Object.entries(values)) {
  eq(settings.read(kind, null), null);
  for (const value of samples) {
    const v = view(value);
    eq(settings.read(kind, v) === v, true);
    eq(settings.read(kind, v).display, value);
  }
  for (const v of [undefined, [], false, {}, { ...view(samples[0]), writable: 1 },
    { ...view(samples[0]), editing: true, writable: false }]) bad(() => settings.read(kind, v));
}
for (const rev of [-1, -1n, 2 ** 53, 1n << 63n, NaN, Infinity, '0', 0.5]) {
  bad(() => settings.read('boolean', view(false, rev)));
}
for (const [kind, invalid] of Object.entries({ boolean:[0,'false'], string:[1,null],
  int:[1.1,2147483648,-2147483649,NaN], long:[2**53,1n<<63n,0.2],
  float:[0.1,Infinity,Number.MIN_VALUE,Number.MAX_VALUE], double:[NaN,Infinity,1n] })) {
  for (const value of invalid) bad(() => settings.read(kind, view(value)));
}
bad(() => settings.read('constructor', null));
bad(() => settings.read('int', {...view(1),display:2}));
eq(settings.read('int', {...view(1),display:2,editing:true}).display, 2);
eq(settings.toggle(null, 'toggle'), null);
eq(settings.toggle(view(false), 'toggle'), {selected:false,disabled:false,onClick:'@mounted.toggle:0'});
eq(settings.toggle(view(true,9007199254740993n), 'toggle',1),
  {selected:true,disabled:false,onClick:'@mounted.1.toggle:9007199254740993'});
eq(settings.toggle(view(true, (1n<<63n)-1n, false), 'toggle'),
  {selected:true,disabled:true,onClick:'@mounted.toggle:9223372036854775807'});
eq(settings.toggle({...view(false),display:true,editing:true}, 'toggle').disabled,true);
bad(() => settings.toggle(view(1), 'toggle'));
bad(() => settings.toggle(view(false), 'a.b'));
const input = { props:{setting:view(true),unrelated:10} };
const result = renderTracked(ctx=>settings.toggle(ctx.props.setting,'toggle'), input);
eq(result.tree.selected,true);
eq(result.dependencies.filter(d=>d[1].join('.')==='props.unrelated'),[]);
eq(result.dependencies.filter(d=>d[0]==='keys'),[]);
eq(result.dependencies.some(d=>d[1].join('.')==='props.setting.revision'),true);
const skipped=renderTracked(ctx=>ctx.props.enabled?settings.toggle(ctx.props.setting,'toggle'):null,
  {props:{enabled:false,setting:view(true)}});
eq(skipped.tree,null); eq(skipped.dependencies,[['value',['props','enabled']]]);
console.log(`setting views: ${count} assertions`);
