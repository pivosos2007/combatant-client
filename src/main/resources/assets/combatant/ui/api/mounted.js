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

// Match the values produced by I32 and F32 packet decoding without coercion.
const int = value => Number.isInteger(value) && value >= -2147483648 && value <= 2147483647 && !Object.is(value, -0);
const float = value => typeof value === 'number' && Object.is(Math.fround(value), value);
const number = value => typeof value === 'number';
const boolean = value => typeof value === 'boolean';
const string = value => typeof value === 'string';
const validators = Object.freeze({
  int, long, float, double: number, boolean,
  theme: string, locale: string, density: string, typography: string,
  reducedMotion: boolean, preview: boolean,
});

const ABSENT_FIELD = Symbol('absent mounted field');

/**
 * Reads one own enumerable data field without evaluating ordinary accessors.
 * Existing fields are read through the tracked proxy, not the descriptor. For
 * absent fields, observe the exact path without evaluating an inherited getter.
 * @returns {*} Observed field value or ABSENT_FIELD when no own field exists.
 * @throws {TypeError} For accessor, hidden or inconsistent scalar fields.
 */
function snapshotField(props, name) {
  const descriptor = Object.getOwnPropertyDescriptor(props, name);
  if (descriptor === undefined) {
    const prototype = Object.getPrototypeOf(props);
    // Native invalidation compares own-field presence for 'has' observations.
    // Avoid executing inherited getters (including Object.prototype.__proto__).
    if (prototype !== null && Reflect.has(prototype, name)) {
      void (name in props);
    } else {
      void props[name];
    }
    return ABSENT_FIELD;
  }
  if (!descriptor.enumerable || !Object.hasOwn(descriptor, 'value')) {
    throw new TypeError(`Mounted snapshot field '${name}' must be own enumerable data.`);
  }
  const value = props[name];
  // The dependency tracker wraps object-valued reads; scalar observations must
  // match the descriptor exactly, including NaN and signed zero.
  if ((descriptor.value === null || typeof descriptor.value !== 'object' ||
       value === null || typeof value !== 'object') && !Object.is(value, descriptor.value)) {
    throw new TypeError(`Inconsistent mounted snapshot field '${name}'.`);
  }
  return value;
}

function reader(name, kind, validate) {
  return function read(props) {
    if (props === null || typeof props !== 'object' || Array.isArray(props)) {
      throw new TypeError('Mounted state requires snapshot props.');
    }
    const value = snapshotField(props, name);
    if (value === ABSENT_FIELD) throw new TypeError(`Missing mounted field '${name}'.`);
    if (!validate(value)) throw new TypeError(`Mounted field '${name}' must be ${kind}.`);
    return value;
  };
}

/**
 * Compile readers once per module for the names and kinds in a native
 * UiMountedState.Definition. Each call observes only its selected field of the
 * supplied snapshot. Missing, accessor and hidden fields are errors; bootstrap
 * data values must be supplied by the host. A reader carries neither a mounted
 * capability nor a snapshot.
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
    const field = Object.getOwnPropertyDescriptor(fields, name);
    if (typeof name !== 'string' || !field || !field.enumerable || !Object.hasOwn(field, 'value')) {
      throw new TypeError('Mounted field declarations must be own enumerable string data fields.');
    }
    const kind = field.value;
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
  // Absence remains tracked so acknowledged bootstrap can re-evaluate.
  const value = snapshotField(props, name);
  if (value === ABSENT_FIELD) return null;
  if (!plainRecord(value)) throw new TypeError(`Invalid mounted projection '${name}'.`);
  return value;
}

/** Compiles the selected field readers into an evaluator of one present source record. */
function projectionSelector(readers, dependencies, compute) {
  if (!Array.isArray(dependencies) || typeof compute !== 'function') {
    throw new TypeError('Mounted selector requires a nonempty field list and a compute function.');
  }
  const length = dependencies.length;
  if (length === 0 || length > MAX_FIELDS || Reflect.ownKeys(dependencies).length !== length + 1) {
    throw new TypeError('Mounted selector requires a bounded dense field list.');
  }
  const selected = [];
  const seen = new Set();
  for (let i = 0; i < length; i++) {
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
  return evaluate;
}

// Bound composed selector work even when several branches reuse the same plan.
const MAX_SELECTOR_DEPTH = 32;
const MAX_SELECTOR_STEPS = 128;

/**
 * Creates cold selectors for one fixed or virtual projection. Each invocation
 * reads the source envelope once, evaluates only the selected branch, and keeps
 * no snapshot, value cache, subscription, or writable capability.
 */
function projectionSelectors(read, readers) {
  const plans = new WeakMap();

  function selector(evaluate, depth = 1, steps = 1) {
    const select = (props, rowKey) => {
      const snapshot = read(props, rowKey);
      return snapshot === null ? undefined : evaluate(snapshot);
    };
    plans.set(select, {evaluate, depth, steps});
    return select;
  }

  function plan(value) {
    const compiled = plans.get(value);
    if (compiled === undefined) throw new TypeError('Mounted branch requires selectors from the same projection.');
    return compiled;
  }

  /**
   * Builds a bounded conditional plan without evaluating user computations.
   * The condition must return an actual Boolean when the source is present.
   * An inactive branch is not read or validated during evaluation.
   */
  function branch(condition, whenTrue, whenFalse) {
    const gate = plan(condition), yes = plan(whenTrue), no = plan(whenFalse);
    const depth = 1 + Math.max(gate.depth, yes.depth, no.depth);
    const steps = 1 + gate.steps + Math.max(yes.steps, no.steps);
    if (depth > MAX_SELECTOR_DEPTH || steps > MAX_SELECTOR_STEPS) {
      throw new RangeError('Mounted branch exceeds selector plan capacity.');
    }
    return selector(snapshot => {
      const selected = gate.evaluate(snapshot);
      if (typeof selected !== 'boolean') throw new TypeError('Mounted branch condition must return a Boolean.');
      return (selected ? yes : no).evaluate(snapshot);
    }, depth, steps);
  }

  return {
    select: (dependencies, compute) => selector(projectionSelector(readers, dependencies, compute)),
    branch,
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
  return Object.freeze({readers, read, ...projectionSelectors(read, readers)});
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
function scalarSources(fields, sourceScope = {}) {
  const declarations = dataFields(fields, 'scalar source declaration');
  const names = Object.keys(declarations);
  if (names.length === 0 || names.length > MAX_FIELDS) throw scalarError('invalid source count');
  const result = Object.create(null);
  const indices = new Set();
  for (const name of names) {
    const spec = dataFields(declarations[name].value, 'scalar input');
    if (Object.keys(spec).length !== 2 || !Object.hasOwn(spec, 'field') || !Object.hasOwn(spec, 'unit')) {
      throw scalarError(`invalid source declaration '${name}'`);
    }
    const field = spec.field.value;
    if (!Number.isInteger(field) || field < 0 || field >= MAX_FIELDS || indices.has(field)) {
      throw scalarError(`invalid or duplicate field index for '${name}'`);
    }
    indices.add(field);
    result[name] = expression(requireUnit(spec.unit.value), {opcode: opcode.input, field, sourceScope});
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

function scalarDescriptor(destination, root, source = {}) {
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
      // Field indices are source-local, even when two schemas have identical indices and units.
      if (source.scope === undefined) source.scope = data.sourceScope;
      else if (data.sourceScope !== source.scope) {
        throw scalarError('expression references a different mounted source');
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
  if (Reflect.ownKeys(bindings).length !== bindings.length + 1) {
    throw scalarError('declarations must be a dense array of data fields');
  }
  const source = {scope: sourceScope};
  const ids = new Set();
  const claimed = new Set();
  const nativeScalars = [];
  for (let i = 0; i < bindings.length; i++) {
    const item = Object.getOwnPropertyDescriptor(bindings, i);
    if (!item || !item.enumerable || !Object.hasOwn(item, 'value') || !plainRecord(item.value)) {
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
    const declaration = scalarDescriptor(destination, fields.expression.value, source);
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
 * fallback props; source presence and optional Boolean fields select the published set. */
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
  const conditions = [];
  const gateIndices = new Map();
  const gateReaders = [];
  // At most eight terms per writer and three currently admitted destinations.
  // The condition observation mask is independent of the writer publication mask.
  function compileCondition(value, id) {
    const gate = dataFields(value, 'program condition');
    const keys = Object.keys(gate);
    let terms = [value], any = false;
    if (keys.length === 1 && (keys[0] === 'all' || keys[0] === 'any')) {
      any = keys[0] === 'any';
      const list = gate[keys[0]].value;
      if (!Array.isArray(list) || list.length < 1 || list.length > 8 ||
          Reflect.ownKeys(list).length !== list.length + 1) {
        throw scalarError(`condition for '${id}' requires 1..8 dense Boolean terms`);
      }
      terms = new Array(list.length);
      for (let i = 0; i < list.length; i++) {
        const entry = Object.getOwnPropertyDescriptor(list, String(i));
        if (!entry || !entry.enumerable || !Object.hasOwn(entry, 'value')) {
          throw scalarError(`invalid condition term for '${id}' at index ${i}`);
        }
        terms[i] = entry.value;
      }
    }
    let required = 0, expected = 0;
    for (const term of terms) {
      const fields = dataFields(term, 'program condition term');
      if (Object.keys(fields).length !== 2 || !Object.hasOwn(fields, 'field') || !Object.hasOwn(fields, 'equals')) {
        throw scalarError(`invalid condition for '${id}'`);
      }
      const field = fields.field.value;
      const equal = fields.equals.value;
      if (typeof field !== 'string' || !Object.hasOwn(kinds, field) ||
          !['boolean', 'reducedMotion', 'preview'].includes(kinds[field]) || typeof equal !== 'boolean') {
        throw scalarError(`condition for '${id}' requires a declared Boolean field and Boolean equality`);
      }
      if (!gateIndices.has(field)) {
        if (gateReaders.length >= 24) throw scalarError('too many distinct program condition fields');
        gateIndices.set(field, gateReaders.length);
        gateReaders.push(projection.readers[field]);
      }
      const bit = 1 << gateIndices.get(field);
      if (required & bit) throw scalarError(`duplicate condition field '${field}' for '${id}'`);
      required |= bit;
      if (equal) expected |= bit;
    }
    return {required, expected, any};
  }
  for (const id of ids) {
    const item = dataFields(declarations[id].value, 'program binding');
    if (!['destination', 'expression', 'fallback'].every(key => Object.hasOwn(item, key)) ||
        Object.keys(item).some(key => !['destination', 'expression', 'fallback', 'when'].includes(key))) {
      throw scalarError(`invalid program binding '${id}'`);
    }
    const condition = item.when?.value === undefined ? null : compileCondition(item.when.value, id);
    conditions.push(condition);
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
  // Compile by active writer subset, not by possible Boolean assignments.
  // Even 24 distinct observed fields require at most eight publication variants.
  const variants = [inactive];
  const allWriters = (1 << bindings.length) - 1;
  for (let mask = 1; mask <= allWriters; mask++) {
    variants.push(mask === allWriters ? active : Object.freeze({props,
      meta: Object.freeze({nativeScalars: Object.freeze(meta.nativeScalars.filter((_, i) => mask & (1 << i)))})}));
  }
  function variantIndex(snapshot, rowKey) {
    const source = projection.read(snapshot, rowKey);
    if (source === null) return 0;
    let observed = 0;
    // Observe every declared dependency once, even when a group could short-circuit.
    // Missing or malformed fields must never silently change native publication.
    for (let i = 0; i < gateReaders.length; i++) {
      if (gateReaders[i](source)) observed |= 1 << i;
    }
    let mask = 0;
    for (let i = 0; i < conditions.length; i++) {
      const gate = conditions[i];
      if (gate === null) {
        mask |= 1 << i;
        continue;
      }
      const mismatch = (observed ^ gate.expected) & gate.required;
      if (gate.any ? mismatch !== gate.required : mismatch === 0) mask |= 1 << i;
    }
    return mask;
  }
  const attributes = (snapshot, rowKey) => variants[variantIndex(snapshot, rowKey)];
  return Object.freeze({...projection, attributes,
    apply(snapshot, init, rowKey) {
      const base = programInit(init, props);
      return programNodeInit(base, attributes(snapshot, rowKey).meta);
    },
    prepare(init) {
      const base = programInit(init, props);
      const absent = programNodeInit(base, EMPTY_METADATA);
      const prepared = variants.map(variant => variant === inactive ? absent : programNodeInit(base, variant.meta));
      return (snapshot, rowKey) => prepared[variantIndex(snapshot, rowKey)];
    },
  });
}

export const mounted = Object.freeze({ define, project, scalar, program });
