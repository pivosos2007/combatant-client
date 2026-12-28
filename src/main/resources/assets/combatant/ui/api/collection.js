/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui, guardComponentRoot } from "./ui.js";
import { captureOwnedChildren, validateOwnedShell, revalidateOwnedComponent } from "./control.js";

// Reserved component-type namespace; the component core encodes the parent-local key.
const NAMESPACE = "@collection:";
// Match UiCollectionKeys / UiScriptPacket BigInteger.bitLength(), including the
// asymmetric negative boundary. Do not stringify or narrow keys for validation.
const MAX_BIGINT_EXCLUSIVE = 1n << 4096n;
const MIN_BIGINT_INCLUSIVE = -MAX_BIGINT_EXCLUSIVE;

function hasAnyOwnKey(value) {
  for (const key in value) {
    if (Object.prototype.hasOwnProperty.call(value, key)) return true;
  }
  return false;
}

const DEFINITION_FIELD_SETS = new WeakMap();

function segment(value, label) {
  if (typeof value !== "string" || !value.trim()) {
    throw new TypeError(label + " must be a nonblank string.");
  }
  return value.length + ":" + value;
}

function isKey(key) {
  return (typeof key === "string" && !!key.trim()) ||
    (typeof key === "number" && Number.isSafeInteger(key)) ||
    (typeof key === "bigint" && key >= MIN_BIGINT_INCLUSIVE && key < MAX_BIGINT_EXCLUSIVE);
}

const EMPTY_KEY_SET = Object.freeze({ has: () => false });

/** @internal Transient read-side membership shared by choice and tree presentations. */
export function readKeySet(value, label) {
  if (!Array.isArray(value)) throw new TypeError(label + " must be an array of keys.");
  if (!value.length) return EMPTY_KEY_SET;
  const keys = new Set();
  for (const key of value) {
    if (!isKey(key)) throw new TypeError("Invalid " + label + " key.");
    if (keys.has(key)) throw new TypeError("Duplicate " + label + " key.");
    keys.add(key);
  }
  return keys;
}

function selectedKeys(value) {
  return value === undefined ? EMPTY_KEY_SET : readKeySet(value, "selected tree keys");
}

function encodeKey(key) {
  if (!isKey(key)) throw new TypeError("Collection key must be a nonblank string, safe integer or native-representable bigint (4096-bit limit).");
  return (typeof key === "string" ? "s:" : typeof key === "number" ? "n:" : "b:") + key;
}

function claimKey(seen, itemKey, id) {
  const key = encodeKey(itemKey);
  if (seen.has(key)) throw new TypeError("Duplicate collection key in '" + id + "': " + key);
  seen.add(key);
  return key;
}

function requireItems(items) {
  if (items == null || typeof items === "string") {
    throw new TypeError("Collection items must be a non-string iterable.");
  }
}

/**
 * Projects one authoritative item snapshot into a caller-supplied visible key order.
 * Every source key must be unique; a missing requested key is a snapshot mismatch.
 * No sorting, item copying, mutation, or persistent index is performed here.
 */
function project(items, keyOf, orderedKeys) {
  requireItems(items);
  if (typeof keyOf !== "function" || !Array.isArray(orderedKeys)) {
    throw new TypeError("collection.project expects a key function and an array of ordered keys.");
  }
  const positions = new Map();
  for (const key of orderedKeys) {
    if (!isKey(key)) throw new TypeError("Invalid projected collection key.");
    if (positions.has(key)) throw new TypeError("Duplicate projected collection key: " + encodeKey(key));
    positions.set(key, positions.size);
  }
  let pending = positions.size;
  const result = new Array(pending);
  // One transient index covers requested positions and source uniqueness.
  // Nonnegative positions are pending; -1 marks every visited source key.
  for (const item of items) {
    const key = keyOf(item);
    if (!isKey(key)) throw new TypeError("Invalid source collection key.");
    const index = positions.get(key);
    if (index === -1) throw new TypeError("Duplicate source collection key: " + encodeKey(key));
    if (index !== undefined) {
      result[index] = item;
      pending--;
    }
    positions.set(key, -1);
  }
  if (pending) {
    for (const [key, index] of positions) {
      if (index >= 0) throw new TypeError("Missing projected collection key: " + encodeKey(key));
    }
  }
  return result;
}

function defineKeyed(id, keyOf, render) {
  const type = NAMESPACE + "items:" + segment(id, "Collection ID");
  if (typeof keyOf !== "function" || typeof render !== "function") {
    throw new TypeError("collection.keyed expects key and render functions.");
  }
  const view = ui.component(type, {}, props => render(props.item, props.itemKey, props.context));

  return function renderItems(items, context) {
    requireItems(items);
    const result = [];
    const seen = new Set();
    for (const item of items) {
      const itemKey = keyOf(item);
      const key = claimKey(seen, itemKey, id);
      result.push(view({ key, item, itemKey, context }));
    }
    return result;
  };
}

function defineBranch(id, branches) {
  const type = NAMESPACE + "branch:" + segment(id, "Branch ID");
  if (branches === null || typeof branches !== "object" || Array.isArray(branches)) {
    throw new TypeError("Branch definitions must be an object.");
  }
  const cases = Object.create(null);
  const names = Object.keys(branches);
  if (!names.length) throw new TypeError("At least one branch is required.");
  for (const name of names) {
    const caseType = type + ":case:" + segment(name, "Branch name");
    const render = branches[name];
    if (typeof render !== "function") throw new TypeError("Branch renderer must be a function: " + name);
    cases[name] = ui.component(caseType, {}, props => render(props.context));
  }
  // The outer identity belongs to the slot, so two active alternatives in the same
  // parent-local slot are diagnosed even when their inner identities differ.
  const view = ui.component(type, {}, props => props.renderCase({ context: props.context }));

  return function renderBranch(slotKey, selected, context) {
    const key = encodeKey(slotKey);
    if (selected === null) return null;
    if (typeof selected !== "string" || !Object.prototype.hasOwnProperty.call(cases, selected)) {
      throw new TypeError("Unknown branch in '" + id + "': " + String(selected));
    }
    return view({ key, renderCase: cases[selected], context });
  };
}

function definitionFields(value, fields, label) {
  if (value === null || typeof value !== "object" || Array.isArray(value)) {
    throw new TypeError(label + " must be an object.");
  }
  let allowed = DEFINITION_FIELD_SETS.get(fields);
  if (allowed === undefined) {
    allowed = new Set(fields);
    DEFINITION_FIELD_SETS.set(fields, allowed);
  }
  for (const key in value) {
    if (Object.prototype.hasOwnProperty.call(value, key) && !allowed.has(key)) {
      throw new TypeError("Unknown " + label + " field: " + key);
    }
  }
}

function tableLength(value, label, positive = false) {
  if (typeof value !== "number" || value < 0 || !Number.isFinite(Math.fround(value)) ||
      (positive && Math.fround(value) <= 0)) {
    throw new TypeError(label + " must be a " + (positive ? "positive" : "nonnegative") + " finite native float.");
  }
  return value;
}

const TABLE_FIELDS = ["columnGap", "rowGap"];
const COLUMN_FIELDS = ["id", "width", "cell", "header"];
const EMPTY_TABLE_OPTIONS = Object.freeze({});

/** Compile fixed column identities and callbacks once; width plans are read-side geometry only. */
function compileTableColumns(columns, columnGap) {
  const seen = new Set();
  const tracks = new Array(columns.length);
  const defaultWidths = new Array(columns.length);
  let hasHeader = false;
  for (let i = 0; i < columns.length; i++) {
    const column = columns[i];
    definitionFields(column, COLUMN_FIELDS, "table column");
    const { id: columnId, width, cell, header } = column;
    const key = encodeKey(columnId);
    if (seen.has(key)) throw new TypeError("Duplicate table column key: " + key);
    seen.add(key);
    if (typeof cell !== "function" || (header !== undefined && typeof header !== "function")) {
      throw new TypeError("Table columns require a cell renderer and optional header renderer.");
    }
    hasHeader ||= header !== undefined;
    tracks[i] = { key, cell, header };
    defaultWidths[i] = width;
  }
  const gap = Math.fround(columnGap);
  const rowStyle = Object.freeze({ display: "flex", flexDirection: "row", alignItems: "stretch",
    justifyContent: "start", gap, flexGrow: 0, flexShrink: 0 });

  // Compile at most once per header/body evaluation, never per visible row.
  // Use native float precision for the exact same widths and gaps in both projections.
  function compileWidths(widths, materialize) {
    if (!Array.isArray(widths) || widths.length !== tracks.length) {
      throw new TypeError("Table widths must contain one width per declared column.");
    }
    const styles = materialize ? new Array(tracks.length) : null;
    let measuredWidth = 0;
    for (let i = 0; i < tracks.length; i++) {
      if (!Object.hasOwn(widths, i)) throw new TypeError("Missing table column width.");
      const width = Math.fround(tableLength(widths[i], "Column width", true));
      measuredWidth = Math.fround(measuredWidth + width);
      if (materialize) styles[i] = Object.freeze({
        display: "flex", flexDirection: "column", alignItems: "stretch",
        justifyContent: "start", width, flexGrow: 0, flexShrink: 0, overflow: "hidden",
      });
    }
    measuredWidth = Math.fround(measuredWidth + Math.fround(gap * (tracks.length - 1)));
    if (!Number.isFinite(measuredWidth)) throw new RangeError("Table tracks exceed the native float range.");
    return materialize ? { styles, contentWidth: measuredWidth } : measuredWidth;
  }
  const defaultPlan = compileWidths(defaultWidths, true);
  function renderRow(item, key, context, header, plan = defaultPlan, height) {
    const cells = new Array(tracks.length);
    for (let i = 0; i < tracks.length; i++) {
      const track = tracks[i];
      const renderHeader = track.header;
      const content = header ? (renderHeader === undefined ? undefined : renderHeader(context)) : track.cell(item, key, context);
      cells[i] = ui.column({ key: track.key, style: plan.styles[i], interactive: false,
        pointerEvents: "none", children: content });
    }
    // A frame-owned header must occupy the exact extent reserved by its body.
    const style = height === undefined ? rowStyle : { ...rowStyle, height, clip: true, overflow: "hidden" };
    return ui.row({ key: header ? "header" : undefined, style, interactive: false,
      pointerEvents: "none", children: cells });
  }
  return { hasHeader, contentWidth: defaultPlan.contentWidth, renderRow,
    resolveWidths: widths => widths === undefined ? defaultPlan : compileWidths(widths, true),
    contentWidthFor: widths => compileWidths(widths, false) };
}

/**
 * Fixed tracks shared by header and body, lowered to native rows and columns.
 * Supply sufficient assigned content width; overflow is not a responsive track solver.
 * Row keys remain parent-local; cell widths do not depend on measured content.
 */
function defineTable(id, keyOf, columns, options = EMPTY_TABLE_OPTIONS) {
  const type = NAMESPACE + "table:" + segment(id, "Table ID");
  if (typeof keyOf !== "function" || !Array.isArray(columns) || !columns.length) {
    throw new TypeError("collection.table expects a key function and nonempty columns.");
  }
  definitionFields(options, TABLE_FIELDS, "table options");
  const { columnGap = 0, rowGap = 0 } = options;
  tableLength(columnGap, "Column gap");
  tableLength(rowGap, "Row gap");
  const { hasHeader, renderRow } = compileTableColumns(columns, columnGap);
  const rootStyle = Object.freeze({ display: "flex", flexDirection: "column", alignItems: "stretch",
    justifyContent: "start", gap: rowGap });
  const rows = defineKeyed(type, keyOf, (item, key, context) => renderRow(item, key, context, false));
  return ui.component(type, {}, (props, scope) => {
    if (scope.children.length || hasAnyOwnKey(scope.slots)) {
      throw new TypeError("Table content is defined by its columns, not children or slots.");
    }
    const header = hasHeader ? renderRow(undefined, undefined, props.context, true) : null;
    const body = rows(props.items, props.context);
    return ui.column({ key: scope.key, class: props.class,
      style: props.style === undefined ? rootStyle : ui.style(props.style, rootStyle),
      interactive: false, pointerEvents: "none",
      children: header === null ? body : [header, body] });
  });
}

const TREE_FIELDS = ["hasChildren", "childrenOf", "render"];
const TREE_STYLE = Object.freeze({ display: "flex", flexDirection: "column",
  alignItems: "stretch", justifyContent: "start" });
const MAX_TREE_DEPTH = 256;

/**
 * Controlled visible preorder. Requires globally unique data keys (visible duplicates are checked).
 * Reorder or reparent keeps the row's authored identity within the same tree.
 * Collapsed descendants are neither read nor rendered; no expansion state is retained.
 */
function defineTree(id, keyOf, definition) {
  const type = NAMESPACE + "tree:" + segment(id, "Tree ID");
  definitionFields(definition, TREE_FIELDS, "tree definition");
  const { hasChildren, childrenOf, render } = definition;
  if (typeof keyOf !== "function" || typeof hasChildren !== "function" ||
      typeof childrenOf !== "function" || typeof render !== "function") {
    throw new TypeError("Tree requires key, hasChildren, childrenOf and render functions.");
  }
  const view = ui.component(type + ":item", {}, props =>
    render(props.item, props.itemKey, props.state, props.context));

  function visit(items, depth, context, expanded, selected, seen, out) {
    requireItems(items);
    for (const item of items) {
      if (depth >= MAX_TREE_DEPTH) throw new RangeError("Tree depth exceeds 256 levels.");
      const itemKey = keyOf(item);
      const key = claimKey(seen, itemKey, id);
      const expandable = hasChildren(item, itemKey, context);
      if (typeof expandable !== "boolean") throw new TypeError("Tree hasChildren must return boolean.");
      const open = expandable && expanded.has(itemKey);
      out.push(view({ key, item, itemKey, context, state: { depth, expandable, expanded: open, selected: selected.has(itemKey) } }));
      if (open) visit(childrenOf(item, itemKey, context), depth + 1, context, expanded, selected, seen, out);
    }
  }

  return ui.component(type, {}, (props, scope) => {
    if (scope.children.length || hasAnyOwnKey(scope.slots)) {
      throw new TypeError("Tree content comes from its data and render functions, not children or slots.");
    }
    const expanded = readKeySet(props.expanded, "expanded tree keys");
    const selected = selectedKeys(props.selectedKeys);
    const children = [];
    visit(props.items, 0, props.context, expanded, selected, new Set(), children);
    return ui.column({ key: scope.key, class: props.class,
      style: props.style === undefined ? TREE_STYLE : ui.style(props.style, TREE_STYLE),
      interactive: false, pointerEvents: "none", children });
  });
}

// A1's native viewport admits at most 8192 direct roots in a Window ticket.
const MAX_VIRTUAL_WINDOW_ITEMS = 8192;
const VIRTUAL_FIELDS = ["key", "items", "context", "class", "style", "scrollbar",
  "wheelStep", "smoothScroll", "children", "slots", "modifiers"];
const VIRTUAL_ROW_STYLE = Object.freeze({ display: "flex", flexDirection: "column",
  alignItems: "stretch", justifyContent: "start" });

function virtualPrefix(id) {
  return NAMESPACE + "virtual:" + segment(id, "Virtual collection ID") + ":";
}

/** Exact direct-root key shared with native UiVirtualCollectionKeys. */
function virtualKey(id, itemKey) {
  return virtualPrefix(id) + encodeKey(itemKey);
}

/**
 * Author the window supplied by the native virtual source, not a full collection.
 * The native index owns extent, gaps, range, scroll and generation. No JS index.
 */
function defineVirtual(id, axis, keyOf, render) {
  return compileVirtual(id, axis, keyOf, render, VIRTUAL_FIELDS);
}

// Use the shared ownership contract for indexed row shells and their owned children.
// Application-owned row content remains behind its existing component guards.
const VIRTUAL_NODE_FIELDS = new Set(['type', 'key', 'class', 'style', 'props', 'events', 'meta', 'children']);
function requireVirtualRoot(node, interactive, pointerEvents) {
  for (const key in node) {
    if (Object.prototype.hasOwnProperty.call(node, key) && !VIRTUAL_NODE_FIELDS.has(key)) {
      throw new TypeError('Virtual roots must use normalized fields.');
    }
  }
  const { disabled, stateValues } = node.props;
  if (node.props.interactive !== interactive || node.props.pointerEvents !== pointerEvents ||
      (disabled != null && disabled !== false) ||
      (stateValues != null && (typeof stateValues !== 'object' || Array.isArray(stateValues) ||
        (Object.hasOwn(stateValues, 'disabled') && stateValues.disabled !== false))) || hasAnyOwnKey(node.events)) {
    throw new TypeError('Virtual modifiers must preserve viewport and row input policy.');
  }
}
const VIRTUAL_LOCKED_STYLE_FIELDS = ["display", "flexDirection", "overflow", "clip", "gap"];
function guardVirtualStyle(node, expected) {
  const locked = expected.locked;
  // Only the five fixed fields are checked on the compiled style fast path.
  for (let i = 0; i < VIRTUAL_LOCKED_STYLE_FIELDS.length; i++) {
    const name = VIRTUAL_LOCKED_STYLE_FIELDS[i];
    if (node.style[name] !== locked[name]) throw new TypeError('Conflicting virtual viewport style: ' + name);
  }
}
function guardVirtualOwner(node, expected) {
  requireVirtualRoot(node, true, 'auto');
  guardVirtualStyle(node, expected);
  const { rows } = expected;
  if (node.children.length * 3 !== rows.length) throw new TypeError('Virtual modifiers must preserve the projected window.');
  for (let i = 0, offset = 0; i < node.children.length; i++, offset += 3) {
    const row = node.children[i];
    if (row !== rows[offset] || row.key !== rows[offset + 1] || row.type !== 'column') {
      throw new TypeError('Virtual modifiers must preserve indexed row identities and order.');
    }
    validateOwnedShell(row, rows[offset + 2]);
    for (const child of row.children) revalidateOwnedComponent(child);
  }
}

// Internal specialization lets a virtual table project its width plan once per window,
// without another component wrapper, changing owner keys, or changing the public viewport props.
function compileVirtual(id, axis, keyOf, render, fields, projectContext) {
  const prefix = virtualPrefix(id);
  if ((axis !== "x" && axis !== "y") || typeof keyOf !== "function" || typeof render !== "function") {
    throw new TypeError("collection.virtual expects an axis ('x' or 'y'), key and render functions.");
  }
  const locked = Object.freeze({ display: "flex", flexDirection: axis === "x" ? "row" : "column",
    overflow: axis === "x" ? "scroll-x" : "scroll-y", clip: true, gap: 0 });
  return ui.component(prefix + "owner", {}, (props, scope) => {
    definitionFields(props, fields, "virtual collection props");
    if (!scope.localKey.trim()) throw new TypeError("Virtual collection requires a stable nonblank owner key.");
    if (scope.children.length || hasAnyOwnKey(scope.slots) || props.modifiers != null) {
      throw new TypeError("Virtual collection content and structural style cannot be replaced by slots, children or modifiers.");
    }
    const { items, scrollbar, wheelStep, smoothScroll } = props;
    if (!Array.isArray(items)) throw new TypeError("Virtual collection items must be the projected array (empty for bootstrap).");
    const size = items.length;
    if (size > MAX_VIRTUAL_WINDOW_ITEMS) throw new RangeError("Virtual collection exceeds the native window item limit.");
    if (props.style !== undefined && (props.style === null || typeof props.style !== "object" || Array.isArray(props.style))) {
      throw new TypeError("Virtual collection style must be an object.");
    }
    if (scrollbar !== undefined && typeof scrollbar !== "boolean" ||
        smoothScroll !== undefined && typeof smoothScroll !== "boolean") {
      throw new TypeError("Virtual collection scroll flags must be boolean.");
    }
    if (wheelStep !== undefined) tableLength(wheelStep, "Virtual wheel step");
    const context = projectContext === undefined ? props.context : projectContext(props);
    const seen = new Set();
    const children = new Array(size);
    // Keep one independent flat expectation: row, authored key, owned children.
    const rows = new Array(size * 3);
    for (let i = 0, offset = 0; i < size; i++, offset += 3) {
      const item = items[i];
      const itemKey = keyOf(item);
      const key = prefix + claimKey(seen, itemKey, id);
      // A fixed passive wrapper owns the indexed slot. Its key is never affected by
      // the child's component chain; sizes/margins and interactive content stay inside.
      const row = children[i] = ui.column({ key, style: VIRTUAL_ROW_STYLE, interactive: false,
        pointerEvents: "none", children: render(item, itemKey, context) });
      rows[offset] = row;
      rows[offset + 1] = key;
      rows[offset + 2] = captureOwnedChildren(row.children);
    }
    const ownerProps = { key: scope.key, class: props.class, style: ui.style(props.style, locked),
      interactive: true, pointerEvents: "auto", children };
    if (scrollbar !== undefined) ownerProps.scrollbar = scrollbar;
    if (wheelStep !== undefined) ownerProps.wheelStep = wheelStep;
    if (smoothScroll !== undefined) ownerProps.smoothScroll = smoothScroll;
    const owner = ui.scroll(ownerProps);
    // Reject alias collisions in release too; the native owner contract must hold.
    const expected = { locked, rows };
    guardVirtualStyle(owner, expected);
    return guardComponentRoot(owner, guardVirtualOwner, expected, guardVirtualStyle);
  });
}

const VIRTUAL_TABLE_FIELDS = ["columnGap"];
const VIRTUAL_HEADER_FIELDS = ["key", "context", "widths", "height"];
const VIRTUAL_TABLE_BODY_FIELDS = [...VIRTUAL_FIELDS, "widths"];

/**
 * Compile one track plan for a separately mounted header and a native-window body.
 * Supply the same host width snapshot to Header and Body, or omit widths for the
 * declaration defaults. The caller allocates both at the same content origin and
 * sufficient width. Native index owns row gap, extent and scroll; the header is not indexed.
 */
function defineVirtualTable(id, keyOf, columns, options = EMPTY_TABLE_OPTIONS) {
  const prefix = virtualPrefix(id);
  if (typeof keyOf !== "function" || !Array.isArray(columns) || !columns.length) {
    throw new TypeError("collection.virtualTable expects a key function and nonempty columns.");
  }
  definitionFields(options, VIRTUAL_TABLE_FIELDS, "virtual table options");
  const { columnGap = 0 } = options;
  tableLength(columnGap, "Column gap");
  const { hasHeader, contentWidth, renderRow, resolveWidths, contentWidthFor } = compileTableColumns(columns, columnGap);
  const Body = compileVirtual(id, "y", keyOf, (item, key, projection) =>
    renderRow(item, key, projection.context, false, projection.plan), VIRTUAL_TABLE_BODY_FIELDS,
    props => ({ context: props.context, plan: resolveWidths(props.widths) }));
  const Header = hasHeader ? ui.component(prefix + "header", {}, (props, scope) => {
    definitionFields(props, VIRTUAL_HEADER_FIELDS, "virtual table header props");
    if (!scope.localKey.trim()) throw new TypeError("Virtual table header requires a stable nonblank key.");
    const height = props.height === undefined ? undefined : Math.fround(tableLength(props.height, "Header height", true));
    return renderRow(undefined, undefined, props.context, true, resolveWidths(props.widths), height);
  }) : null;
  return Object.freeze({ Body, Header, contentWidth, contentWidthFor });
}

const VIRTUAL_TREE_FIELDS = ["stateOf", "render"];
const VIRTUAL_TREE_PROPS = [...VIRTUAL_FIELDS, "selectedKeys"];

/**
 * The native source projects a flattened visible preorder, including each row's
 * depth and expansion state. A window may start or end inside any branch.
 * Expansion changes must publish a new authoritative source snapshot. Selected keys
 * are independent host data, may be outside the window, and confer no input authority.
 */
function defineVirtualTree(id, keyOf, definition) {
  definitionFields(definition, VIRTUAL_TREE_FIELDS, "virtual tree definition");
  const { stateOf, render } = definition;
  if (typeof keyOf !== "function" || typeof stateOf !== "function" || typeof render !== "function") {
    throw new TypeError("collection.virtualTree expects key, stateOf and render functions.");
  }
  return compileVirtual(id, "y", keyOf, (item, key, projection) => {
    const { context, selected } = projection;
    const state = stateOf(item, key, context);
    if (state === null || typeof state !== "object" || Array.isArray(state)) {
      throw new TypeError("Virtual tree row state must be an object.");
    }
    const { depth, expandable, expanded } = state;
    if (!Number.isInteger(depth) || depth < 0 || depth >= MAX_TREE_DEPTH) {
      throw new RangeError("Virtual tree depth must be an integer from 0 to 255.");
    }
    if (typeof expandable !== "boolean" || typeof expanded !== "boolean" || (expanded && !expandable)) {
      throw new TypeError("Invalid virtual tree expansion state.");
    }
    return render(item, key, { depth: depth === 0 ? 0 : depth, expandable, expanded,
      selected: selected.has(key) }, context);
  }, VIRTUAL_TREE_PROPS, props => ({ context: props.context, selected: selectedKeys(props.selectedKeys) }));
}

export const collection = Object.freeze({
  isKey,
  project,
  /** Compiles a single-root item template. Render callbacks run once per item per evaluation. */
  keyed: defineKeyed,
  virtualKey,
  virtual: defineVirtual,
  /** Compiles alternatives for a keyed slot. Only the selected branch is evaluated; null omits it. */
  branch: defineBranch,
  table: defineTable,
  virtualTable: defineVirtualTable,
  tree: defineTree,
  virtualTree: defineVirtualTree,
});
