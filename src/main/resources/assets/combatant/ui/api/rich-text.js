/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui } from './ui.js';
import { color, paint } from './paint.js';

// Bound detached authoring work independently of native packet size and glyph count.
const MAX_SPANS = 4096;
const MAX_TEXT_UNITS = 1 << 20;
const FORMAT_FIELDS = ['fontRole', 'fontFamily', 'fontWeight', 'fontStyle', 'fontSize', 'color'];
const ROLES = ['display', 'heading', 'body', 'action', 'label', 'identity', 'numeric', 'technical'];
const FONT_STYLES = ['normal', 'italic', 'oblique'];
const PARAGRAPH_FIELDS = [...ui.contract.styleKeys, ...Object.keys(ui.contract.styleAliases)];
const EMPTY_FORMAT = Object.freeze({});
// A document is an immutable authoring value, not a packet or native layout handle.
const documents = new WeakSet();

/** Reads only enumerable own data fields, observing host-proxy reads for dependency tracking.
 * Objects may be tracked wrappers; scalar reads must agree with their descriptors.
 */
function readField(value, name, descriptor, label) {
  if (!descriptor?.enumerable || !Object.hasOwn(descriptor, 'value')) {
    throw new TypeError(label + ' requires own enumerable data fields.');
  }
  const observed = Reflect.get(value, name);
  const expected = descriptor.value;
  if (expected !== null && typeof expected === 'object'
    ? observed === null || typeof observed !== 'object' || Array.isArray(observed) !== Array.isArray(expected)
    : !Object.is(observed, expected)) {
    throw new TypeError('Inconsistent ' + label + ' field: ' + name);
  }
  return observed;
}

/** Copies an exact plain record; allowed fields are checked in both validation modes. */
function record(value, allowed, label) {
  if (value === null || typeof value !== 'object' ||
      (Object.getPrototypeOf(value) !== Object.prototype && Object.getPrototypeOf(value) !== null)) {
    throw new TypeError(label + ' must be a plain record.');
  }
  const fields = Object.getOwnPropertyDescriptors(value);
  const result = Object.create(null);
  for (const name of Reflect.ownKeys(fields)) {
    if (typeof name !== 'string' || !allowed.includes(name)) {
      throw new TypeError('Unknown ' + label + ' field: ' + String(name));
    }
    result[name] = readField(value, name, fields[name], label);
  }
  return result;
}

/** Merges the supported sparse font/color overrides over an already normalized base.
 * Missing values inherit; explicit undefined, null, unknown properties and unsupported
 * typography are rejected. Font weight is an exact OpenType integer, size a logical float.
 */
function format(value, base = EMPTY_FORMAT) {
  if (value === undefined) return base;
  const fields = record(value, FORMAT_FIELDS, 'text run format');
  if (Object.keys(fields).length === 0) return base;
  const result = { ...base };
  for (const [name, raw] of Object.entries(fields)) {
    let v = raw;
    switch (name) {
      case 'fontRole':
        if (!ROLES.includes(v)) throw new TypeError('Unknown text font role.');
        break;
      case 'fontFamily':
        if (typeof v !== 'string' || !v.trim() || v !== v.trim()) throw new TypeError('Expected an exact nonblank font family.');
        break;
      case 'fontWeight':
        if (!Number.isInteger(v) || v < 1 || v > 1000) throw new RangeError('Font weight must be an integer in [1,1000].');
        break;
      case 'fontStyle':
        if (!FONT_STYLES.includes(v)) throw new TypeError('Unknown text font style.');
        break;
      case 'fontSize':
        if (typeof v !== 'number' || !Number.isFinite(Math.fround(v)) || v < 0.18) {
          throw new RangeError('Font size must be a finite logical float of at least 0.18.');
        }
        v = Math.fround(v);
        break;
      case 'color':
        v = color.normalize(v, 'Text run color');
        break;
    }
    result[name] = v;
  }
  return Object.freeze(result);
}

/** Compares normalized sparse declarations, not resolved font identities or theme values. */
function sameFormat(a, b) {
  return a === b || FORMAT_FIELDS.every(key => a[key] === b[key]);
}

/**
 * Composes a detached, immutable text document from a dense array of strings and spans.
 * Adjacent nonempty spans with equal normalized effective styles become one UTF-16 range.
 * Empty spans are validated but do not produce runs. The source text is kept verbatim;
 * offsets are not grapheme boundaries, glyph indices, selection or measured geometry.
 * @param {readonly (string|object)[]} spans ordered text and optional sparse run overrides
 * @param {object} [defaults] sparse defaults inherited by all spans
 * @returns {object} immutable text, effective run ranges and defaults
 * @throws {TypeError} for invalid records, fields or values
 * @throws {RangeError} for invalid numeric fields or authoring budget violations
 */
function compose(spans, defaults) {
  if (!Array.isArray(spans)) throw new TypeError('Text spans must be a dense array.');
  const size = spans.length;
  if (!Number.isSafeInteger(size) || size < 0 || size > MAX_SPANS) throw new RangeError('Text span limit exceeded.');
  const inherited = format(defaults), pieces = [], runs = [];
  let length = 0;
  for (let i = 0; i < size; i++) {
    const span = readField(spans, String(i), Object.getOwnPropertyDescriptor(spans, String(i)), 'text spans');
    let text, style = inherited;
    if (typeof span === 'string') {
      text = span;
    } else {
      const fields = record(span, ['text', 'style'], 'text span');
      text = fields.text;
      style = format(fields.style, inherited);
    }
    if (typeof text !== 'string') throw new TypeError('Text span text must be a string.');
    if (text.length > MAX_TEXT_UNITS - length) throw new RangeError('Text document length limit exceeded.');
    if (text.length === 0) continue;
    const end = length + text.length;
    const previous = runs[runs.length - 1];
    if (previous !== undefined && sameFormat(previous.style, style)) previous.end = end;
    else runs.push({ start: length, end, style });
    pieces.push(text);
    length = end;
  }
  for (const run of runs) Object.freeze(run);
  const document = Object.freeze({ text: pieces.join(''), runs: Object.freeze(runs), defaults: inherited });
  documents.add(document);
  return document;
}

/**
 * Lowers only a uniform document to the existing native TEXT node. Mixed run
 * declarations require a native attributed layout and are rejected before creating
 * a node. Paragraph styles are applied first, followed by the uniform run style.
 * A paragraph paint uses the existing native text-paint contract and cannot conflict
 * with an explicit run or paragraph color. Native layout remains responsible for
 * wrapping, metrics, truncation, fallback and painting the whole string.
 * @param {object} document a document returned by compose in this module instance
 * @param {object} [init] optional key, class, paragraph style and whole-text paint
 * @returns {object} one normalized native TEXT node, without children
 * @throws {TypeError} for invalid documents, unsupported mixed styles or conflicting options
 */
function node(document, init = {}) {
  if (!documents.has(document)) throw new TypeError('Expected a composed text document.');
  if (document.runs.length > 1) throw new TypeError('Mixed text runs require native attributed text layout.');
  const options = record(init, ['key', 'class', 'style', 'paint'], 'text node options');
  for (const key of ['key', 'class']) {
    if (options[key] !== undefined && typeof options[key] !== 'string') throw new TypeError('Text node ' + key + ' must be a string.');
  }
  const paragraph = options.style === undefined ? EMPTY_FORMAT : ui.style(record(options.style, PARAGRAPH_FIELDS, 'paragraph style'));
  const uniform = document.runs[0]?.style ?? document.defaults;
  const style = ui.style(paragraph, uniform);
  let props;
  if (options.paint !== undefined) {
    if (style.color != null || style.textColor != null) throw new TypeError('Text paint conflicts with explicit text color.');
    props = paint.text(options.paint);
  }
  return ui.text({ key: options.key, class: options.class, style, ...(props === undefined ? {} : { props }) }, document.text);
}

/** Detached span composition and explicit uniform native text lowering. */
export const richText = Object.freeze({ compose, node });
