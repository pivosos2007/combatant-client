/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

// BEGIN GENERATED MOUNTED SCALAR CONTRACT
// Generated from tools/ui-script-compiler/ui.schema.json; run generateUiApiContract to update.
const MAX_FIELDS = 128;
const MAX_SCALAR_INPUTS = 32;
const MAX_SCALAR_INSTRUCTIONS = 256;
const MAX_DECLARATION_ID = 128;
const scalarUnits = Object.freeze(["scalar","px","rad","s"]);
const destinations = Object.freeze({"runtimeOpacity":"scalar","intrinsicWidth":"px","intrinsicHeight":"px"});
const opcode = Object.freeze({"input":0,"constant":1,"negate":2,"abs":3,"add":4,"subtract":5,"multiply":6,"divide":7,"min":8,"max":9,"clamp":10,"lerp":11,"smoothstep":12});
// END GENERATED MOUNTED SCALAR CONTRACT
const MIN_LONG = -(1n << 63n);
const MAX_LONG = (1n << 63n) - 1n;

function long(value) {
  return typeof value === 'number' ? Number.isSafeInteger(value)
    : typeof value === 'bigint' && value >= MIN_LONG && value <= MAX_LONG;
}

const number = value => typeof value === 'number';
const boolean = value => typeof value === 'boolean';
const string = value => typeof value === 'string';
const validators = Object.freeze({
  long, double: number, boolean,
  theme: string, locale: string, density: string, typography: string,
  reducedMotion: boolean, preview: boolean,
});

function reader(name, kind, validate) {
  return function read(props) {
    if (props === null || typeof props !== 'object' || Array.isArray(props)) {
      throw new TypeError('Mounted state requires snapshot props.');
    }
    // Read through the original tracked props even when the value is absent.
    const value = props[name];
    if (!Object.hasOwn(props, name)) throw new TypeError(`Missing mounted field '${name}'.`);
    if (!validate(value)) throw new TypeError(`Mounted field '${name}' must be ${kind}.`);
    return value;
  };
}

/**
 * Compile readers once per module for the names and kinds in a native
 * UiMountedState.Definition. Each call observes only its selected field of the
 * supplied snapshot. Missing fields are errors; bootstrap values must be supplied
 * by the host. A reader carries neither a mounted capability nor a snapshot.
 */
function define(fields) {
  if (fields === null || typeof fields !== 'object' || Array.isArray(fields)) {
    throw new TypeError('Mounted field declaration must be a plain object.');
  }
  const prototype = Object.getPrototypeOf(fields);
  if (prototype !== Object.prototype && prototype !== null) {
    throw new TypeError('Mounted field declaration must be a plain object.');
  }
  const names = Reflect.ownKeys(fields);
  if (names.length === 0 || names.length > MAX_FIELDS) {
    throw new RangeError(`Mounted field count must be between 1 and ${MAX_FIELDS}.`);
  }
  const result = Object.create(null);
  for (const name of names) {
    if (typeof name !== 'string' || !Object.prototype.propertyIsEnumerable.call(fields, name)) {
      throw new TypeError('Mounted field names must be enumerable strings.');
    }
    const kind = fields[name];
    if (typeof kind !== 'string' || !Object.hasOwn(validators, kind)) {
      throw new TypeError(`Unknown mounted field kind for '${name}'.`);
    }
    result[name] = reader(name, kind, validators[kind]);
  }
  return Object.freeze(result);
}

// Wire contract: UiScriptScalarDeclaration / UiScalarExpression.
const expressions = new WeakMap();

function scalarError(message) {
  return new TypeError(`Mounted scalar: ${message}`);
}

function plainRecord(value) {
  if (value === null || typeof value !== 'object' || Array.isArray(value)) return false;
  const prototype = Object.getPrototypeOf(value);
  return prototype === null || prototype === Object.prototype;
}

// SourceDefinition.prop and VirtualRowSource.propPrefix use Java String.isBlank().
const NATIVE_NONBLANK = /[^\u0009-\u000D\u001C-\u0020\u1680\u2000-\u2006\u2008-\u200A\u2028\u2029\u205F\u3000]/u;
const MAX_PROJECTION_NAME = 256;

function projectionName(value) {
  if (typeof value !== 'string' || value.length > MAX_PROJECTION_NAME || !NATIVE_NONBLANK.test(value)) {
    throw new TypeError('Invalid mounted projection name.');
  }
  return value;
}

function readProjection(props, name) {
  if (props === null || typeof props !== 'object' || Array.isArray(props)) {
    throw new TypeError('Mounted projection requires snapshot props.');
  }
  // Observe absence through the original tracked object so acknowledged bootstrap can re-evaluate.
  const value = props[name];
  if (!Object.hasOwn(props, name)) return null;
  if (!plainRecord(value)) throw new TypeError(`Invalid mounted projection '${name}'.`);
  return value;
}

/** Bind selected field readers once; the selector never retains a render snapshot. */
function projectionSelector(read, readers, dependencies, compute) {
  if (!Array.isArray(dependencies) || dependencies.length === 0 || dependencies.length > MAX_FIELDS ||
      typeof compute !== 'function') {
    throw new TypeError('Mounted selector requires a nonempty field list and a compute function.');
  }
  const selected = [];
  const seen = new Set();
  for (let i = 0; i < dependencies.length; i++) {
    const entry = Object.getOwnPropertyDescriptor(dependencies, i);
    const name = entry?.value;
    if (!entry || !Object.hasOwn(entry, 'value') || !entry.enumerable || typeof name !== 'string' ||
        !Object.hasOwn(readers, name) || seen.has(name)) {
      throw new TypeError(`Invalid or duplicate mounted selector field at index ${i}.`);
    }
    seen.add(name);
    selected.push(readers[name]);
  }
  const [a, b, c, d] = selected;
  // Ordinary small selectors need no argument array; larger ones use a bounded per-call array.
  let evaluate;
  switch (selected.length) {
    case 1: evaluate = snapshot => compute(a(snapshot)); break;
    case 2: evaluate = snapshot => compute(a(snapshot), b(snapshot)); break;
    case 3: evaluate = snapshot => compute(a(snapshot), b(snapshot), c(snapshot)); break;
    case 4: evaluate = snapshot => compute(a(snapshot), b(snapshot), c(snapshot), d(snapshot)); break;
    default: evaluate = snapshot => compute(...selected.map(reader => reader(snapshot)));
  }
  return (props, rowKey) => {
    const snapshot = read(props, rowKey);
    return snapshot === null ? undefined : evaluate(snapshot);
  };
}

/** Host-declared prop or row prefix; one cold reader, no retained snapshot or authority. */
function project(address, fields) {
  if (!plainRecord(address)) throw new TypeError('Mounted projection address must be a plain record.');
  const keys = Reflect.ownKeys(address);
  if (keys.length !== 1 || (keys[0] !== 'name' && keys[0] !== 'prefix')) {
    throw new TypeError('Mounted projection requires exactly one name or prefix.');
  }
  const field = Object.getOwnPropertyDescriptor(address, keys[0]);
  if (!field.enumerable || !Object.hasOwn(field, 'value')) throw new TypeError('Invalid mounted projection address.');
  const name = projectionName(field.value);
  const readers = define(fields);
  const read = keys[0] === 'name' ? props => readProjection(props, name) : (props, completeRowKey) => {
    // Use collection.virtualKey for indexed rows; never derive names from window offsets.
    projectionName(completeRowKey);
    return readProjection(props, projectionName(name + completeRowKey));
  };
  return Object.freeze({readers, read,
    select: (dependencies, compute) => projectionSelector(read, readers, dependencies, compute),
  });
}

function requireUnit(unit) {
  if (!scalarUnits.includes(unit)) throw scalarError(`unknown unit '${String(unit)}'`);
  return unit;
}

function expression(unit, data) {
  const ref = Object.freeze({unit});
  expressions.set(ref, data);
  return ref;
}

function requireExpression(value) {
  if (!expressions.has(value)) throw scalarError('expected a scalar expression');
  return value;
}

function sameUnit(a, b) {
  if (a !== b) throw scalarError(`incompatible units '${a}' and '${b}'`);
  return a;
}

/** Field indices are supplied by the host schema contract, not inferred from JS key order. */
function scalarSources(fields, sourceScope) {
  if (!plainRecord(fields)) throw scalarError('source declaration must be a plain record');
  const names = Reflect.ownKeys(fields);
  if (names.length === 0 || names.length > MAX_FIELDS) throw scalarError('invalid source count');
  const result = Object.create(null);
  const indices = new Set();
  for (const name of names) {
    if (typeof name !== 'string' || !NATIVE_NONBLANK.test(name) || !Object.prototype.propertyIsEnumerable.call(fields, name)) {
      throw scalarError('source names must be nonblank enumerable strings');
    }
    const spec = fields[name];
    if (!plainRecord(spec) || Reflect.ownKeys(spec).length !== 2 || !Object.hasOwn(spec, 'field') || !Object.hasOwn(spec, 'unit')) {
      throw scalarError(`invalid source declaration '${name}'`);
    }
    const field = spec.field;
    if (!Number.isInteger(field) || field < 0 || field >= MAX_FIELDS || indices.has(field)) {
      throw scalarError(`invalid or duplicate field index for '${name}'`);
    }
    indices.add(field);
    result[name] = expression(requireUnit(spec.unit), {opcode: opcode.input, field, sourceScope});
  }
  return Object.freeze(result);
}

function scalarLiteral(value, unit = 'scalar') {
  if (typeof value !== 'number' || !Number.isFinite(value)) throw scalarError('literal must be a finite number');
  return expression(requireUnit(unit), {opcode: opcode.constant, value});
}

function scalarOperation(operation, ...operands) {
  const [a, b, c] = operands.map(operand => requireExpression(operand).unit);
  let unit;
  switch (operation) {
    case opcode.negate: case opcode.abs: unit = a; break;
    case opcode.add: case opcode.subtract: case opcode.min: case opcode.max: unit = sameUnit(a, b); break;
    case opcode.multiply:
      if (a !== 'scalar' && b !== 'scalar') throw scalarError('compound product unit is unsupported');
      unit = a === 'scalar' ? b : a;
      break;
    case opcode.divide:
      if (b === 'scalar') unit = a;
      else { sameUnit(a, b); unit = 'scalar'; }
      break;
    case opcode.clamp: unit = sameUnit(sameUnit(a, b), c); break;
    case opcode.lerp: sameUnit(c, 'scalar'); unit = sameUnit(a, b); break;
    case opcode.smoothstep: sameUnit(sameUnit(a, b), c); unit = 'scalar'; break;
    default: throw scalarError('unknown operation');
  }
  return expression(unit, {opcode: operation, operands});
}

function scalarDescriptor(destination, root, sourceScope) {
  if (typeof destination !== 'string' || !Object.hasOwn(destinations, destination)) {
    throw scalarError(`unsupported destination '${String(destination)}'`);
  }
  requireExpression(root);
  if (destinations[destination] !== root.unit) {
    throw scalarError(`destination '${destination}' requires '${destinations[destination]}', got '${root.unit}'`);
  }
  const inputs = [];
  const instructions = [];
  const fields = new Map();
  const registers = new Map();
  let count = 0;
  function emit(ref) {
    if (registers.has(ref)) return registers.get(ref);
    if (++count > MAX_SCALAR_INSTRUCTIONS) throw scalarError(`instruction capacity for '${destination}'`);
    const data = expressions.get(ref);
    let row;
    if (data.opcode === opcode.input) {
      if (sourceScope !== undefined && data.sourceScope !== sourceScope) {
        throw scalarError('expression references a different mounted program source');
      }
      let slot = fields.get(data.field);
      if (slot === undefined) {
        if (inputs.length === MAX_SCALAR_INPUTS) throw scalarError(`input capacity for '${destination}'`);
        slot = inputs.length;
        fields.set(data.field, slot);
        inputs.push(Object.freeze([data.field, ref.unit]));
      } else {
        sameUnit(inputs[slot][1], ref.unit);
      }
      row = [opcode.input, slot, -1, -1, 0, 'scalar'];
    } else if (data.opcode === opcode.constant) {
      row = [opcode.constant, -1, -1, -1, data.value, ref.unit];
    } else {
      const [a, b = -1, c = -1] = data.operands.map(emit);
      row = [data.opcode, a, b, c, 0, 'scalar'];
    }
    const index = instructions.length;
    instructions.push(Object.freeze(row));
    registers.set(ref, index);
    return index;
  }
  emit(root);
  return Object.freeze({destination,
    inputs: Object.freeze(inputs), instructions: Object.freeze(instructions)});
}

/** Compile once at module scope. The returned metadata carries no live state or authority. */
function scalarBind(destination, root) {
  return Object.freeze({nativeScalar: scalarDescriptor(destination, root)});
}

const MAX_DECLARATIONS = Object.keys(destinations).length;

/** All declarations address one admitted source. An ID retains its destination until acknowledged removal. */
function scalarBindAll(bindings, sourceScope) {
  if (!Array.isArray(bindings) || bindings.length === 0 || bindings.length > MAX_DECLARATIONS) {
    throw scalarError('invalid declaration count');
  }
  const ids = new Set();
  const claimed = new Set();
  const nativeScalars = [];
  for (let i = 0; i < bindings.length; i++) {
    const item = Object.getOwnPropertyDescriptor(bindings, i);
    if (!item || !Object.hasOwn(item, 'value') || !plainRecord(item.value)) {
      throw scalarError(`invalid declaration at index ${i}`);
    }
    const fields = Object.getOwnPropertyDescriptors(item.value);
    if (Reflect.ownKeys(fields).length !== 3 || !['id', 'destination', 'expression'].every(key =>
      Object.hasOwn(fields, key) && fields[key].enumerable && Object.hasOwn(fields[key], 'value'))) {
      throw scalarError(`invalid declaration shape at index ${i}`);
    }
    const id = fields.id.value;
    const destination = fields.destination.value;
    if (typeof id !== 'string' || id.length > MAX_DECLARATION_ID || !NATIVE_NONBLANK.test(id)) {
      throw scalarError(`invalid declaration identity at index ${i}`);
    }
    if (ids.has(id)) throw scalarError(`duplicate declaration identity '${id}'`);
    if (claimed.has(destination)) throw scalarError(`duplicate destination '${destination}'`);
    const declaration = scalarDescriptor(destination, fields.expression.value, sourceScope);
    ids.add(id);
    claimed.add(destination);
    nativeScalars.push(Object.freeze({id, declaration}));
  }
  return Object.freeze({nativeScalars: Object.freeze(nativeScalars)});
}

const scalar = Object.freeze({
  sources: fields => scalarSources(fields), literal: scalarLiteral,
  negate: a => scalarOperation(opcode.negate, a), abs: a => scalarOperation(opcode.abs, a),
  add: (a, b) => scalarOperation(opcode.add, a, b), subtract: (a, b) => scalarOperation(opcode.subtract, a, b),
  multiply: (a, b) => scalarOperation(opcode.multiply, a, b), divide: (a, b) => scalarOperation(opcode.divide, a, b),
  min: (a, b) => scalarOperation(opcode.min, a, b), max: (a, b) => scalarOperation(opcode.max, a, b),
  clamp: (value, lower, upper) => scalarOperation(opcode.clamp, value, lower, upper),
  lerp: (from, to, fraction) => scalarOperation(opcode.lerp, from, to, fraction),
  smoothstep: (lower, upper, value) => scalarOperation(opcode.smoothstep, lower, upper, value),
  bind: scalarBind, bindAll: bindings => scalarBindAll(bindings),
});

const EMPTY_METADATA = Object.freeze({});
const MAX_NATIVE_FLOAT = 3.4028234663852886e38;

function dataFields(record, label) {
  if (!plainRecord(record)) throw scalarError(`${label} must be a plain record`);
  const fields = Object.getOwnPropertyDescriptors(record);
  for (const key of Reflect.ownKeys(fields)) {
    if (typeof key !== 'string' || !NATIVE_NONBLANK.test(key) || !fields[key].enumerable ||
        !Object.hasOwn(fields[key], 'value')) {
      throw scalarError(`invalid ${label} field`);
    }
  }
  return fields;
}

function programInit(init, fallback) {
  const fields = dataFields(init, 'program node init');
  const props = fields.props?.value;
  const meta = fields.meta?.value;
  const propFields = props == null ? null : dataFields(props, 'program node props');
  const metaFields = meta == null ? null : dataFields(meta, 'program node metadata');
  for (const destination of Object.keys(fallback)) {
    if (Object.hasOwn(fields, destination) || (propFields !== null && Object.hasOwn(propFields, destination))) {
      throw scalarError(`node init already authors '${destination}'`);
    }
  }
  if (metaFields !== null && (Object.hasOwn(metaFields, 'nativeScalar') || Object.hasOwn(metaFields, 'nativeScalars'))) {
    throw scalarError('node init already contains native scalar metadata');
  }
  return {
    init,
    props: props == null ? fallback : Object.freeze({...props, ...fallback}),
    meta: meta == null ? EMPTY_METADATA : Object.freeze({...meta}),
  };
}

function programNodeInit(base, metadata) {
  const meta = metadata === EMPTY_METADATA ? base.meta : Object.freeze({...base.meta, ...metadata});
  return Object.freeze({...base.init, props: base.props, meta});
}

/** Compile a single projected source and its writers together. Attribute snapshots share
 * the same fallback props; only source presence changes which metadata is published. */
function program(address, fields, build) {
  if (typeof build !== 'function') throw scalarError('program requires a declaration function');
  const kinds = Object.create(null);
  const inputs = Object.create(null);
  const fieldDescriptors = dataFields(fields, 'program schema');
  for (const name of Object.keys(fieldDescriptors)) {
    const spec = fieldDescriptors[name].value;
    if (typeof spec === 'string') {
      kinds[name] = spec;
    } else {
      const shape = dataFields(spec, 'program input');
      if (Object.keys(shape).length !== 2 || !Object.hasOwn(shape, 'field') || !Object.hasOwn(shape, 'unit')) {
        throw scalarError(`invalid program input '${name}'`);
      }
      kinds[name] = 'double';
      inputs[name] = {field: shape.field.value, unit: shape.unit.value};
    }
  }
  const projection = project(address, kinds);
  const scope = {};
  const refs = Object.keys(inputs).length === 0 ? Object.freeze(inputs) : scalarSources(inputs, scope);
  const declarations = dataFields(build(refs), 'program declaration');
  const ids = Object.keys(declarations);
  if (ids.length === 0 || ids.length > MAX_DECLARATIONS) throw scalarError('invalid program declaration count');
  const bindings = [];
  const fallback = {};
  for (const id of ids) {
    const item = dataFields(declarations[id].value, 'program binding');
    if (Object.keys(item).length !== 3 || !['destination', 'expression', 'fallback'].every(key => Object.hasOwn(item, key))) {
      throw scalarError(`invalid program binding '${id}'`);
    }
    const destination = item.destination.value;
    const value = item.fallback.value;
    if (typeof destination !== 'string' || !Object.hasOwn(destinations, destination)) {
      throw scalarError(`unsupported destination '${String(destination)}'`);
    }
    if (typeof value !== 'number' || !Number.isFinite(value) || Math.abs(value) > MAX_NATIVE_FLOAT) {
      throw scalarError(`invalid fallback for '${destination}'`);
    }
    bindings.push({id, destination, expression: item.expression.value});
    fallback[destination] = value;
  }
  const meta = scalarBindAll(bindings, scope);
  const props = Object.freeze(fallback);
  const inactive = Object.freeze({props, meta: EMPTY_METADATA});
  const active = Object.freeze({props, meta});
  const attributes = (snapshot, rowKey) => projection.read(snapshot, rowKey) === null ? inactive : active;
  return Object.freeze({...projection, attributes,
    apply(snapshot, init, rowKey) {
      const base = programInit(init, props);
      return programNodeInit(base, attributes(snapshot, rowKey).meta);
    },
    prepare(init) {
      const base = programInit(init, props);
      const absent = programNodeInit(base, EMPTY_METADATA);
      const present = programNodeInit(base, meta);
      return (snapshot, rowKey) => attributes(snapshot, rowKey) === inactive ? absent : present;
    },
  });
}

export const mounted = Object.freeze({ define, project, scalar, program });
