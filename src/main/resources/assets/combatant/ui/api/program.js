/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

/*
 * Retained UI template authoring. The builder runs once at compile time and emits a template
 * tree with per-field expression instructions evaluated by the Java runtime.
 *
 * Performance rules for script authors:
 *  - Build the structure once in defineProgram(p => ...); never run JS per frame.
 *  - Read dynamic data with p.input('props', ...) so fields get path dependencies; only changed
 *    paths re-evaluate. Avoid reading frame/time/delta unless the field really animates.
 *  - Keep p.when/p.each conditions stable; structural changes rebuild that subtree and its
 *    ancestors. Use p.each for collections and p.when for occasional branches.
 *  - Keep keys stable and derived from item/id data, never timestamps/random values.
 *  - Put hover/scroll/drag/animation updates in runtime patches instead of rebuilding
 *    props/trees every frame.
 */

let nextLocal = 0;

function expr(op, args) {
  const clean = [];
  const source = args || [];
  for (let i = 0; i < source.length; i++) clean.push(source[i]);
  // Omitted JS arguments arrive as undefined; keep the descriptor unambiguous for the
  // native compiler (null is a real JS value and must not be confused with an omitted arg).
  while (clean.length > 0 && clean[clean.length - 1] === undefined) clean.pop();
  return { $: op, args: clean };
}

function local(id) {
  return { $: 'local', id: id };
}

function normalizePath(args) {
  if (args.length === 1 && Array.isArray(args[0])) return args[0].slice();
  return args.slice();
}

function isTemplate(value) {
  return value !== null && typeof value === 'object' && !Array.isArray(value) && typeof value.k === 'string';
}

function isExpr(value) {
  return value !== null && typeof value === 'object' && !Array.isArray(value) && typeof value.$ === 'string';
}

function templates(value, out) {
  const result = out || [];
  if (value === null || value === undefined || value === false) return result;
  if (Array.isArray(value)) {
    for (let i = 0; i < value.length; i++) templates(value[i], result);
    return result;
  }
  if (isTemplate(value)) { result.push(value); return result; }
  result.push({ k: 'value', v: value });
  return result;
}

function node(type, init, rest) {
  const source = init && typeof init === 'object' && !Array.isArray(init) ? init : {};
  const style = {};
  const props = {};
  const events = {};
  const meta = {};
  let key = '';
  let classA = '';
  let classB = '';
  let children = source.children;
  const aliases = {
    onClick: 'click', onSecondaryClick: 'secondaryClick', onAuxiliaryClick: 'auxiliaryClick',
    onChange: 'change', onInput: 'input', onScroll: 'scroll'
  };
  for (const name of Object.keys(source)) {
    const value = source[name];
    if (value === undefined) continue;
    if (name === 'key') { if (typeof value === 'string' || isExpr(value)) key = value; continue; }
    if (name === 'style') {
      if (value && typeof value === 'object' && !Array.isArray(value)) {
        for (const sk of Object.keys(value)) if (value[sk] !== undefined) style[sk] = value[sk];
      }
      continue;
    }
    if (name === 'props') {
      if (value && typeof value === 'object' && !Array.isArray(value)) {
        for (const pk of Object.keys(value)) if (value[pk] !== undefined) props[pk] = value[pk];
      }
      continue;
    }
    if (name === 'events') {
      if (value && typeof value === 'object' && !Array.isArray(value)) {
        for (const ek of Object.keys(value)) if (value[ek] !== null && value[ek] !== undefined) events[ek] = value[ek];
      }
      continue;
    }
    if (name === 'meta') {
      if (value && typeof value === 'object' && !Array.isArray(value)) {
        for (const mk of Object.keys(value)) if (value[mk] !== undefined) meta[mk] = value[mk];
      }
      continue;
    }
    if (name === 'children' || name === 'type') continue;
    if (name === 'class') { if (typeof value === 'string' && value.length) classA = value; continue; }
    if (name === 'className') { if (typeof value === 'string' && value.length) classB = value; continue; }
    if (typeof aliases[name] === 'string') {
      if (value !== null) events[aliases[name]] = value;
      continue;
    }
    props[name] = value;
  }
  if (type === 'svg' && props.assetType === undefined && props.kind === undefined) props.assetType = 'svg';
  let className = classA;
  if (classB.length) className = className.length ? className + ' ' + classB : classB;
  const merged = [];
  if (children !== undefined) templates(children, merged);
  if (rest && rest.length) templates(rest, merged);
  return {
    k: 'node', type: type, key: key, style: style, props: props, events: events, meta: meta,
    class: className, children: merged
  };
}

function factory(type) {
  return function (init, ...children) {
    return node(type, init, children);
  };
}

function collection(kind, list, fn) {
  const itemId = nextLocal++;
  const indexId = nextLocal++;
  const itemValue = local(itemId);
  const indexValue = local(indexId);
  const body = fn(itemValue, indexValue);
  return { $: kind, list: list, item: itemId, index: indexId, body: body };
}

function reduce(list, fn, initial) {
  const accId = nextLocal++;
  const itemId = nextLocal++;
  const indexId = nextLocal++;
  const body = fn(local(accId), local(itemId), local(indexId));
  const result = { $: 'reduce', list: list, acc: accId, item: itemId, index: indexId, body: body };
  if (initial !== undefined) result.initial = initial;
  return result;
}

function createBuilder() {
  const p = {
    input: (...path) => ({ $: 'input', path: normalizePath(path) }),
    literal: (value) => value,
    add: (a, b) => expr('add', [a, b]),
    sub: (a, b) => expr('sub', [a, b]),
    mul: (a, b) => expr('mul', [a, b]),
    div: (a, b) => expr('div', [a, b]),
    mod: (a, b) => expr('mod', [a, b]),
    neg: (a) => expr('neg', [a]),
    plus: (a) => expr('plus', [a]),
    min: (...args) => expr('min', args),
    max: (...args) => expr('max', args),
    floor: (a) => expr('floor', [a]),
    ceil: (a) => expr('ceil', [a]),
    round: (a) => expr('round', [a]),
    abs: (a) => expr('abs', [a]),
    clamp: (v, lo, ...more) => expr('clamp', [v, lo, ...more]),
    eq: (a, b) => expr('eq', [a, b]),
    neq: (a, b) => expr('neq', [a, b]),
    strictEq: (a, b) => expr('strictEq', [a, b]),
    strictNeq: (a, b) => expr('strictNeq', [a, b]),
    lt: (a, b) => expr('lt', [a, b]),
    lte: (a, b) => expr('lte', [a, b]),
    gt: (a, b) => expr('gt', [a, b]),
    gte: (a, b) => expr('gte', [a, b]),
    not: (a) => expr('not', [a]),
    bool: (a) => expr('bool', [a]),
    and: (...args) => expr('and', args),
    or: (...args) => expr('or', args),
    coalesce: (...args) => expr('coalesce', args),
    select: (test, whenTrue, whenFalse) => expr('select', [test, whenTrue, whenFalse]),
    str: (a) => expr('str', [a]),
    num: (a) => expr('num', [a]),
    fmt: (value, ...more) => expr('fmt', [value, ...more]),
    concat: (...args) => expr('concat', args),
    trim: (a) => expr('trim', [a]),
    upper: (a) => expr('upper', [a]),
    lower: (a) => expr('lower', [a]),
    slice: (a, start, ...more) => expr('slice', [a, start, ...more]),
    startsWith: (a, b) => expr('startsWith', [a, b]),
    endsWith: (a, b) => expr('endsWith', [a, b]),
    includes: (a, b) => expr('includes', [a, b]),
    indexOf: (a, b) => expr('indexOf', [a, b]),
    split: (a, b) => expr('split', [a, b]),
    join: (a, ...more) => expr('join', [a, ...more]),
    toStringRadix: (a, ...more) => expr('toStringRadix', [a, ...more]),
    toFixed: (a, ...more) => expr('toFixed', [a, ...more]),
    parseInt: (a, ...more) => expr('parseInt', [a, ...more]),
    len: (a) => expr('len', [a]),
    get: (a, b) => expr('get', [a, b]),
    index: (a, b) => expr('index', [a, b]),
    withOpacity: (a, b) => expr('withOpacity', [a, b]),
    mixColor: (a, b, c) => expr('mixColor', [a, b, c]),
    themeEffects: (a) => expr('themeEffects', [a]),
    paintSolid: (a) => expr('paintSolid', [a]),
    paintLinear: (a, b, ...more) => expr('paintLinear', [a, b, ...more]),
    paintCorners: (a, b, c, d) => expr('paintCorners', [a, b, c, d]),
    paintStroke: (a) => expr('paintStroke', [a]),
    colorNormalize: (a) => expr('colorNormalize', [a]),
    map: (list, fn) => collection('map', list, fn),
    filter: (list, fn) => collection('filter', list, fn),
    find: (list, fn) => collection('find', list, fn),
    findIndex: (list, fn) => collection('findIndex', list, fn),
    some: (list, fn) => collection('some', list, fn),
    every: (list, fn) => collection('every', list, fn),
    flatMap: (list, fn) => collection('flatMap', list, fn),
    reduce: reduce,
    each: (list, fn) => {
      const itemId = nextLocal++;
      const indexId = nextLocal++;
      const body = fn(local(itemId), local(indexId));
      return { k: 'each', list: list, item: itemId, index: indexId, body: templates(body) };
    },
    when: (cond, thenFn, elseFn) => ({
      k: 'if', test: cond, then: templates(thenFn ? thenFn() : null),
      else: templates(elseFn ? elseFn() : null)
    }),
    group: (...items) => ({ k: 'group', body: templates(items) }),
    node: node,
    root: factory('root'), panel: factory('panel'), row: factory('row'), column: factory('column'),
    stack: factory('stack'), text: factory('text'), image: factory('image'), svg: factory('svg'),
    shape: factory('shape'), button: factory('button'), scroll: factory('scroll'), spacer: factory('spacer'),
    item: factory('item'), divider: factory('divider'), canvas: factory('canvas'),
    absolute: (x, y, w, h, extra) => {
      const style = { position: 'absolute', left: x, top: y, width: w, height: h };
      if (extra) for (const k of Object.keys(extra)) if (extra[k] !== undefined) style[k] = extra[k];
      return style;
    },
    inset: (init) => {
      const source = init || {};
      const style = { position: 'absolute' };
      const keys = ['left', 'top', 'right', 'bottom', 'width', 'height'];
      for (const key of keys) if (source[key] !== undefined) style[key] = source[key];
      if (style.left === undefined) style.left = 0;
      if (style.top === undefined) style.top = 0;
      for (const key of Object.keys(source)) {
        if (key === 'left' || key === 'top' || key === 'right' || key === 'bottom' || key === 'width' || key === 'height') continue;
        if (source[key] !== undefined && source[key] !== null) style[key] = source[key];
      }
      return style;
    },
    merge: (...parts) => {
      const out = {};
      for (const part of parts) {
        if (!part || typeof part !== 'object') continue;
        for (const key of Object.keys(part)) if (part[key] !== undefined) out[key] = part[key];
      }
      return out;
    },
    style: (...parts) => {
      const out = {};
      for (const part of parts) {
        if (!part || typeof part !== 'object') continue;
        for (const key of Object.keys(part)) if (part[key] !== undefined) out[key] = part[key];
      }
      return out;
    }
  };
  return p;
}

export function defineProgram(build) {
  if (typeof build !== 'function') throw 'defineProgram requires a builder function';
  nextLocal = 0;
  const p = createBuilder();
  const result = build(p);
  return { format: 'combatant-ui-retained-v1', locals: nextLocal, root: templates(result) };
}

export const program = Object.freeze({ define: defineProgram });
