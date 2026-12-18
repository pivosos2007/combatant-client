/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { mounted, type UiScalarExpression, type UiScalarMetadata, type UiScalarSetMetadata, type UiScalarOpcode, type UiScalarDestinationUnit } from '../../src/main/resources/assets/combatant/ui/api/mounted.js';

const s = mounted.scalar;
const { width, opacity } = s.sources({width: {field: 1, unit: 'px'}, opacity: {field: 0, unit: 'scalar'}});
const px: UiScalarExpression<'px'> = s.multiply(s.literal(2), width);
const ratio: UiScalarExpression<'scalar'> = s.divide(px, width);
const meta: UiScalarMetadata<'intrinsicWidth'> = s.bind('intrinsicWidth', s.lerp(width, px, ratio));
s.bind('runtimeOpacity', s.clamp(opacity, s.literal(0), s.literal(1)));
// @ts-expect-error Addition requires matching units.
s.add(width, opacity);
// @ts-expect-error Compound product units are not supported.
s.multiply(width, width);
// @ts-expect-error Inverse length units are not supported.
s.divide(opacity, width);
// @ts-expect-error The native opacity destination requires a unitless expression.
s.bind('runtimeOpacity', width);
// @ts-expect-error A length is not an interpolation fraction.
s.lerp(width, px, width);
// @ts-expect-error The authoring API accepts branded expressions, not shape-compatible literals.
s.bind('intrinsicWidth', {unit: 'px'});
// @ts-expect-error Native metadata is immutable.
meta.nativeScalar.inputs[0][0] = 2;

const fixed = mounted.project({name: 'left'}, {opacity:'double', revision:'long'});
const virtual = mounted.project({prefix:'detail:'}, {opacity:'double'});
function projected(props: Readonly<Record<string, unknown>>, rowKey: string) {
  const state = fixed.read(props);
  const row = virtual.read(props, rowKey);
  if (state !== null) {
    const value: number = fixed.readers.opacity(state);
    const revision: number | bigint = fixed.readers.revision(state);
    void value; void revision;
  }
  if (row !== null) virtual.readers.opacity(row);
  // @ts-expect-error Virtual projections require a complete row key.
  virtual.read(props);
  // @ts-expect-error Fixed projections do not accept a row key.
  fixed.read(props, rowKey);
  // @ts-expect-error Presence must be checked before accessing source fields.
  fixed.readers.opacity(state);
  return state === null ? {} : s.bind('runtimeOpacity', opacity);
}
// @ts-expect-error The address is either a fixed name or a virtual prefix.
mounted.project({name:'a',prefix:'b'}, {opacity:'double'});
void projected;

const multi: UiScalarSetMetadata = s.bindAll([
  {id:'fade',destination:'runtimeOpacity',expression:opacity},
  {id:'width',destination:'intrinsicWidth',expression:width},
]);
s.bindAll([{id:'nativeScalar',destination:'intrinsicWidth',expression:px}]);
// @ts-expect-error Unit mismatch inside a named declaration.
s.bindAll([{id:'bad',destination:'runtimeOpacity',expression:width}]);
// @ts-expect-error A declaration set cannot be empty.
s.bindAll([]);
// @ts-expect-error A node has at most three scalar destinations.
s.bindAll([{id:'a',destination:'runtimeOpacity',expression:opacity},{id:'b',destination:'runtimeOpacity',expression:opacity},{id:'c',destination:'runtimeOpacity',expression:opacity},{id:'d',destination:'runtimeOpacity',expression:opacity}]);
// @ts-expect-error A named binding cannot contain a native capability.
s.bindAll([{id:'bad',destination:'runtimeOpacity',expression:opacity,handle:1}]);
// @ts-expect-error Singleton and set metadata are mutually exclusive.
const mixed: UiScalarSetMetadata = {...multi, ...meta};
// @ts-expect-error Detached metadata is immutable.
multi.nativeScalars[0].declaration.inputs[0][0] = 2;
void mixed;

const program = mounted.program({name:'panel'}, {
  opacity:{field:0,unit:'scalar'}, width:{field:1,unit:'px'}, revision:'long',
}, refs => {
  // @ts-expect-error Non-indexed fields are not native scalar inputs.
  void refs.revision;
  return {
    fade:{destination:'runtimeOpacity',expression:refs.opacity,fallback:1},
    size:{destination:'intrinsicWidth',expression:s.multiply(refs.width,s.literal(2)),fallback:30},
  };
});
function programProjection(props: Readonly<Record<string,unknown>>) {
  const snapshot = program.read(props);
  if (snapshot !== null) {
    const revision: number | bigint = program.readers.revision(snapshot);
    const value: number = program.readers.width(snapshot);
    void revision; void value;
  }
  const attributes = program.attributes(props);
  // @ts-expect-error Fallback props are immutable.
  attributes.props.runtimeOpacity = 0;
  // @ts-expect-error Fixed programs do not accept a row key.
  program.attributes(props,'row');
  return attributes;
}
const rowProgram = mounted.program({prefix:'detail:'},{width:{field:1,unit:'px'}}, ({width}) => ({
  size:{destination:'intrinsicWidth',expression:width,fallback:10},
}));
rowProgram.attributes({},'row');
// @ts-expect-error Virtual programs require a complete row key.
rowProgram.attributes({});
// @ts-expect-error Opacity requires a unitless expression.
mounted.program({name:'bad'},{width:{field:1,unit:'px'}},({width}) => ({bad:{destination:'runtimeOpacity',expression:width,fallback:1}}));
// @ts-expect-error Native slots require a numeric fallback.
mounted.program({name:'bad'},{value:{field:0,unit:'scalar'}},({value}) => ({bad:{destination:'runtimeOpacity',expression:value,fallback:'1'}}));
void programProjection;

const decorated = program.apply({}, {key:'panel',props:{label:'text'},meta:{trace:'panel'},style:{width:80}});
const label: string = decorated.props.label;
const trace: string = decorated.meta.trace;
const slot: number | undefined = decorated.props.runtimeOpacity;
const fixedKey: string = decorated.key;
const preparePanel = program.prepare({key:'panel',props:{label:'text'},meta:{trace:'panel'}});
const preparedLabel: string = preparePanel({}).props.label;
const prepareRow = rowProgram.prepare({key:'row',props:{label:'row'}});
const preparedRowLabel: string = prepareRow({},'row').props.label;
rowProgram.apply({}, {key:'row'},'row');
// @ts-expect-error Fixed programs do not accept row keys.
program.apply({}, {key:'panel'},'row');
// @ts-expect-error Row programs require a complete key.
rowProgram.apply({}, {key:'row'});
// @ts-expect-error A prepared row still requires a complete key.
prepareRow({});
// @ts-expect-error A prepared fixed node accepts no row key.
preparePanel({},'row');
// @ts-expect-error Competing scalar metadata cannot enter the composition.
program.apply({}, {meta:{nativeScalars:[]}});
// @ts-expect-error Competing scalar metadata cannot enter cold composition.
program.prepare({meta:{nativeScalar:meta.nativeScalar}});
// @ts-expect-error Result bags cannot be changed.
decorated.props.label = 'other';
void [label,trace,slot,fixedKey,preparedLabel,preparedRowLabel];

const generatedOpcode: UiScalarOpcode = meta.nativeScalar.instructions[0][0];
const widthUnit: UiScalarDestinationUnit<'intrinsicWidth'> = 'px';
// @ts-expect-error Not a wire opcode.
const invalidOpcode: UiScalarOpcode = 99;
// @ts-expect-error Destination unit is generated from the schema.
const wrongUnit: UiScalarDestinationUnit<'intrinsicHeight'> = 'scalar';
void [generatedOpcode,widthUnit,invalidOpcode,wrongUnit];

const selectedLabel = program.select(['revision','width'], (revision, width) => {
  const exact: number | bigint = revision;
  const length: number = width;
  // @ts-expect-error The revision is not a string.
  const invalid: string = revision;
  void invalid;
  return `${exact}:${length}`;
});
const labelOrAbsent: string | undefined = selectedLabel({});
const selectRowWidth = rowProgram.select(['width'], width => width * 2);
const rowWidthOrAbsent: number | undefined = selectRowWidth({},'row');
// @ts-expect-error A selector can only depend on a field of its own projection.
program.select(['unknown'], value => value);
// @ts-expect-error Selectors require a nonempty dependency tuple.
program.select([], () => 0);
// @ts-expect-error Fixed selectors do not accept a row key.
selectedLabel({},'row');
// @ts-expect-error A virtual selector requires a complete row key.
selectRowWidth({});
// @ts-expect-error Bootstrap/retirement must be considered.
const guaranteedLabel: string = selectedLabel({});
void [labelOrAbsent,rowWidthOrAbsent,guaranteedLabel];

const conditional = mounted.program({name:'conditional'}, {opacity:{field:0,unit:'scalar'},
  enabled:'boolean', reduced:'reducedMotion', preview:'preview', revision:'long'}, ({opacity}) => ({
  fade:{destination:'runtimeOpacity',expression:opacity,fallback:1,when:{field:'enabled',equals:true}},
  size:{destination:'intrinsicWidth',expression:s.literal(40,'px'),fallback:20,when:{field:'reduced',equals:false}},
  height:{destination:'intrinsicHeight',expression:s.literal(30,'px'),fallback:10,when:{field:'preview',equals:true}},
}));
conditional.attributes({conditional:{enabled:true,reduced:false,preview:true}});
conditional.prepare({key:'conditional'})({});
// @ts-expect-error A gate must be a Boolean field of this program, not a scalar input.
mounted.program({name:'bad'},{opacity:{field:0,unit:'scalar'}},({opacity})=>({fade:{destination:'runtimeOpacity',expression:opacity,fallback:1,when:{field:'opacity',equals:true}}}));
// @ts-expect-error The Boolean field must exist in the source schema.
mounted.program({name:'bad'},{enabled:'boolean'},()=>({fade:{destination:'runtimeOpacity',expression:s.literal(1),fallback:1,when:{field:'other',equals:true}}}));
// @ts-expect-error Gate equality cannot use numeric coercion.
mounted.program({name:'bad'},{enabled:'boolean'},()=>({fade:{destination:'runtimeOpacity',expression:s.literal(1),fallback:1,when:{field:'enabled',equals:1}}}));

const compound = mounted.program({name:'compound'},{enabled:'boolean',reduced:'reducedMotion',revision:'long'},()=>({
  fade:{destination:'runtimeOpacity',expression:s.literal(.5),fallback:1,
    when:{all:[{field:'enabled',equals:true},{field:'reduced',equals:false}]}},
  size:{destination:'intrinsicWidth',expression:s.literal(80,'px'),fallback:30,
    when:{any:[{field:'enabled',equals:false}]}},
}));
compound.attributes({});
// @ts-expect-error Compound terms must be Boolean fields of the same source.
mounted.program({name:'bad'},{revision:'long'},()=>({fade:{destination:'runtimeOpacity',expression:s.literal(1),fallback:1,when:{all:[{field:'revision',equals:true}]}}}));
// @ts-expect-error A group must be nonempty.
mounted.program({name:'bad'},{enabled:'boolean'},()=>({fade:{destination:'runtimeOpacity',expression:s.literal(1),fallback:1,when:{any:[]}}}));
// @ts-expect-error A condition cannot declare both group operators.
mounted.program({name:'bad'},{enabled:'boolean'},()=>({fade:{destination:'runtimeOpacity',expression:s.literal(1),fallback:1,when:{all:[{field:'enabled',equals:true}],any:[{field:'enabled',equals:false}]}}}));
// @ts-expect-error Groups cannot recursively contain other groups.
mounted.program({name:'bad'},{enabled:'boolean'},()=>({fade:{destination:'runtimeOpacity',expression:s.literal(1),fallback:1,when:{all:[{any:[{field:'enabled',equals:true}]}]}}}));

const narrowProjection = mounted.project({name:'narrow'},{index:'int',fraction:'float'});
const narrowSelection = narrowProjection.select(['index','fraction'],(index,fraction): [number,number] => [index,fraction]);
narrowSelection({narrow:{index:1,fraction:.5}});
const narrowRowProjection = mounted.project({prefix:'row:'},{index:'int',fraction:'float'});
narrowRowProjection.select(['fraction'],(value:number)=>value)({},'row-key');
// @ts-expect-error I32 fields are numbers, not bigint.
narrowProjection.readers.index({index:1n});
// @ts-expect-error F32 fields are numbers, not strings.
narrowProjection.readers.fraction({fraction:'1'});
const narrowProgram = mounted.program({name:'narrow'}, {index:'int',fraction:'float',opacity:{field:2,unit:'scalar'}}, inputs=>{
  // @ts-expect-error A projected int is not an indexed native scalar expression source.
  inputs.index;
  // @ts-expect-error A projected float is not an indexed native scalar expression source.
  inputs.fraction;
  return {fade:{destination:'runtimeOpacity',expression:inputs.opacity,fallback:1}};
});
narrowProgram.select(['index','fraction'],(index,fraction)=>index+fraction)({});
// @ts-expect-error Numeric projection fields are not Boolean publication gates.
mounted.program({name:'bad'},{fraction:'float'},()=>({fade:{destination:'runtimeOpacity',expression:s.literal(1),fallback:1,when:{field:'fraction',equals:true}}}));
