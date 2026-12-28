/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

// TODO: Expose composable semantic controls, bindings, modifiers, content slots and viewport authoring through the existing API. Lower to common runtime contracts and preserve documented existing functions during migration.
const UI_FRAGMENT = Object.freeze({ __combatantUiFragment: true });

const UI_CANONICAL_NODE_TYPE_CACHE = new Map();
const UI_STYLE_KEY_CACHE = new Map();
const UI_CANONICAL_STYLE_CACHE = new Map();
const UI_STYLE_KEY_MISSING = Symbol("style-key-missing");
const UI_PARSE_ARGB_CACHE = new Map();
const UI_HEX_BYTES = Array.from({ length: 256 }, (_, i) => i.toString(16).padStart(2, "0").toUpperCase());

function parseArgbHex(src) {
  if (typeof src !== "string" || src.length !== 9 || src.charCodeAt(0) !== 35) return null;
  const cached = UI_PARSE_ARGB_CACHE.get(src);
  if (cached !== undefined) return cached === false ? null : cached;
  const raw = Number.parseInt(src.slice(1), 16);
  if (!Number.isFinite(raw)) {
    if (UI_PARSE_ARGB_CACHE.size < 2048) UI_PARSE_ARGB_CACHE.set(src, false);
    return null;
  }
  const value = raw >>> 0;
  if (UI_PARSE_ARGB_CACHE.size < 2048) UI_PARSE_ARGB_CACHE.set(src, value);
  return value;
}

function formatArgbHex(argb) {
  return "#" + UI_HEX_BYTES[(argb >>> 24) & 255] + UI_HEX_BYTES[(argb >>> 16) & 255] +
    UI_HEX_BYTES[(argb >>> 8) & 255] + UI_HEX_BYTES[argb & 255];
}

function hasOwnEnumerableKey(object) {
  for (const key in object) {
    if (Object.prototype.hasOwnProperty.call(object, key)) return true;
  }
  return false;
}

function normalizeWithChildren(type, init, children) {
  return children && children.length > 0
    ? normalize(type, init, normalizeChildren(children))
    : normalize(type, init);
}

const UI_CONTRACT = globalThis.__combatant_ui_contract;
if (!UI_CONTRACT || !Array.isArray(UI_CONTRACT.nodeTypes) || !Array.isArray(UI_CONTRACT.styleKeys)) {
  throw new Error("Combatant UI API was loaded without ui.contract.json bootstrap.");
}
const UI_VALIDATION = globalThis.__combatant_ui_validation === true;
const UI_NODE_TYPES = new Set(UI_CONTRACT.nodeTypes.map(type => canonicalNodeType(type)));
const UI_STYLE_KEYS_BY_NORMALIZED = new Map(
  UI_CONTRACT.styleKeys.map(key => [normalizeStyleKey(key), key])
);
const UI_PROMOTED_STYLES = Object.freeze({ ...(UI_CONTRACT.promotedStyles ?? {}) });
const UI_STYLE_ALIASES = Object.freeze({ ...(UI_CONTRACT.styleAliases ?? {}) });
const UI_STYLE_VALUE_ALIASES = Object.freeze({ ...(UI_CONTRACT.styleValueAliases ?? {}) });
for (const [alias, target] of Object.entries(UI_STYLE_ALIASES)) {
  UI_STYLE_KEYS_BY_NORMALIZED.set(normalizeStyleKey(alias), target);
}
const UI_EVENT_ALIASES = Object.freeze({ ...(UI_CONTRACT.eventAliases ?? {}) });
const UI_EVENT_ALIAS_ENTRIES = Object.entries(UI_EVENT_ALIASES);
const UI_PROMOTED_STYLE_MAP = Object.create(null);
const UI_PROMOTED_STYLE_ENTRIES = Object.entries(UI_PROMOTED_STYLES).map(
  ([source, style], order) => {
    const canonical = canonicalStyleKey(style) ?? style;
    UI_PROMOTED_STYLE_MAP[source] = { canonicalKey: canonical, promotedKey: style, order };
    return [source, canonical, style];
  }
);
const UI_STYLE_VALUE_SETS = new Map();
const UI_STYLE_VALUE_LISTS = new Map();
for (const [key, list] of Object.entries(UI_CONTRACT.styleValues ?? {})) {
  if (!Array.isArray(list)) continue;
  UI_STYLE_VALUE_SETS.set(key, new Set(list));
  UI_STYLE_VALUE_LISTS.set(key, list.join(", "));
}
const UI_STYLE_VALUE_ALIAS_LOOKUP = Object.create(null);
for (const [key, aliases] of Object.entries(UI_STYLE_VALUE_ALIASES)) {
  const lookup = Object.create(null);
  for (const [alias, target] of Object.entries(aliases)) lookup[alias] = target;
  UI_STYLE_VALUE_ALIAS_LOOKUP[key] = lookup;
}
const UI_STRUCTURAL_NODE_KEYS = new Set(UI_CONTRACT.structuralNodeKeys ?? []);
const UI_RESERVED_NODE_KEYS = new Set([
  ...UI_STRUCTURAL_NODE_KEYS,
  ...Object.keys(UI_PROMOTED_STYLES),
  ...Object.keys(UI_EVENT_ALIASES),
]);

export const ui = {
  /** Read-only runtime authoring contract used by tooling and diagnostics. */
  contract: Object.freeze({
    version: Number(UI_CONTRACT.version) || 0,
    nodeTypes: Object.freeze([...UI_NODE_TYPES]),
    styleKeys: Object.freeze([...UI_CONTRACT.styleKeys]),
    styleAliases: Object.freeze({ ...UI_STYLE_ALIASES }),
  }),
  /**
   * React-like authoring entry point. Runtime node strings use Combatant node names
   * ("row", "column", "text", ...); function values are lightweight components.
   */
  h(type, init = null, ...children) {
    return createElement(type, init, children);
  },
  createElement(type, init = null, ...children) {
    return createElement(type, init, children);
  },
  /**
   * Defines a reusable single-root component. IDs identify component types;
   * local keys distinguish siblings. Defaults replace undefined, not null.
   * Modifiers run in declaration order before native reconciliation.
   */
  component(id, defaults, render) {
    return defineComponent(id, defaults, render);
  },
  /** Fragment can be used with ui.h/ui.createElement and may also be returned at module root. */
  Fragment: UI_FRAGMENT,
  fragment(...children) {
    return normalizeChildren(children);
  },
  /** Convenience conditional that composes naturally inside children arrays. */
  when(condition, child) {
    return condition ? child : null;
  },
  node(type, init = {}, ...children) {
    return normalizeWithChildren(type, init, children);
  },
  root(init = {}, ...children) { return normalizeWithChildren("root", init, children); },
  panel(init = {}, ...children) { return normalizeWithChildren("panel", init, children); },
  row(init = {}, ...children) { return normalizeWithChildren("row", init, children); },
  column(init = {}, ...children) { return normalizeWithChildren("column", init, children); },
  stack(init = {}, ...children) { return normalizeWithChildren("stack", init, children); },
  vector(init = {}, ...children) {
    const source = withChildren(init, children);
    return normalize("vector", { overflow: source.overflow ?? "hidden", ...source });
  },
  plot(init = {}, ...children) {
    const source = withChildren(init, children);
    const xDomain = Array.isArray(source.xDomain) ? source.xDomain : [0, 1];
    const yDomain = Array.isArray(source.yDomain) ? source.yDomain : [0, 1];
    const minX = ui.num(xDomain[0], 0);
    const maxX = ui.num(xDomain[1], minX + 1);
    const minY = ui.num(yDomain[0], 0);
    const maxY = ui.num(yDomain[1], minY + 1);
    const viewBox = source.viewBox ?? [minX, minY, Math.max(1e-9, maxX - minX), Math.max(1e-9, maxY - minY)];
    const { xDomain: _xDomain, yDomain: _yDomain, ...rest } = source;
    return ui.vector({ yAxis: "up", preserveAspectRatio: "none", ...rest, viewBox });
  },
  text(init = "", ...children) {
    if ((typeof init === "string" || typeof init === "number") && children.length === 0) {
      return normalize("text", { text: String(init) });
    }
    const hasChildArgs = children.length > 0;
    const source = init && typeof init === "object" && !Array.isArray(init) ? init : {};
    const explicit = source.text;
    const lowered = explicit == null
      ? lowerTextChildren(hasChildArgs ? children : source.children, hasChildArgs)
      : undefined;
    const text = explicit ?? (typeof lowered === "string" ? lowered : undefined);
    if (hasChildArgs && text === undefined) {
      throw new TypeError("ui.text(...children) accepts only string/number text children.");
    }
    return text !== undefined
      ? normalize("text", source, [], text)
      : normalize("text", source, lowered);
  },
  image(init = {}) {
    if (typeof init === "string") return normalize("image", { asset: init });
    return normalize("image", init);
  },
  svg(init = {}) {
    if (typeof init === "string") return normalize("svg", { asset: init });
    return normalize("svg", init);
  },
  shape(init = {}) { return normalize("shape", init); },
  box(init = {}) { return normalize("shape", { shape: "box", ...init }); },
  rect(init = {}) {
    const { x, y, width, height, ...rest } = init;
    return normalize("shape", {
      ...rest,
      shape: "rect",
      vectorX: init.vectorX ?? x,
      vectorY: init.vectorY ?? y,
      vectorWidth: init.vectorWidth ?? width,
      vectorHeight: init.vectorHeight ?? height,
    });
  },
  circle(init = {}) { return normalize("shape", { shape: "circle", ...init }); },
  point(init = {}) {
    const { x = init.cx ?? 0, y = init.cy ?? 0, ...rest } = init;
    return normalize("shape", { shape: "circle", cx: x, cy: y, radius: init.radius ?? init.r ?? 2, ...rest });
  },
  bar(init = {}) {
    const x = init.x ?? 0;
    const y = init.y ?? 0;
    const width = init.width ?? init.w ?? 0;
    const height = init.height ?? init.h ?? 0;
    return ui.rect({ ...init, x, y, width, height });
  },
  rounded(init = {}) {
    const { x, y, width, height, ...rest } = init;
    return normalize("shape", {
      ...rest,
      shape: "box",
      vectorX: init.vectorX ?? x,
      vectorY: init.vectorY ?? y,
      vectorWidth: init.vectorWidth ?? width,
      vectorHeight: init.vectorHeight ?? height,
      corners: ui.corner.all(ui.corner.rounded(init.radius ?? init.r ?? 0)),
    });
  },
  chamfered(init = {}) { return normalize("shape", { shape: "box", corners: ui.corner.all(ui.corner.chamfered(init.cut ?? init.chamfer ?? 0)), ...init }); },
  connector(init = {}) { return normalize("connector", init); },
  path(init = {}) { return normalize("path", init); },
  line(init = {}) {
    const points = init.points ?? (
      Number.isFinite(init.x1) && Number.isFinite(init.y1) && Number.isFinite(init.x2) && Number.isFinite(init.y2)
        ? [init.x1, init.y1, init.x2, init.y2]
        : undefined
    );
    return normalize("path", { ...init, points, curve: "linear", strokeWidth: init.strokeWidth ?? 1 });
  },
  polyline(init = {}) { return normalize("path", { ...init, curve: "linear", strokeWidth: init.strokeWidth ?? 1 }); },
  spline(init = {}) { return normalize("path", { ...init, curve: "spline", strokeWidth: init.strokeWidth ?? 1 }); },
  area(init = {}) { return normalize("path", { ...init, curve: init.curve ?? "linear", area: init.area ?? true, strokeWidth: init.strokeWidth ?? 1 }); },
  item(init = {}) { return normalize("item", init); },
  button(init = {}, ...children) { return normalizeWithChildren("button", init, children); },
  scroll(init = {}, ...children) { return normalizeWithChildren("scroll", init, children); },
  spacer(init = {}) { return normalize("spacer", init); },
  inputText(init = {}, ...children) { return normalizeWithChildren("input_text", init, children); },
  checkbox(init = {}, ...children) { return normalizeWithChildren("checkbox", init, children); },
  slider(init = {}, ...children) { return normalizeWithChildren("slider", init, children); },
  divider(init = {}) { return normalize("divider", init); },
  canvas(init = {}, ...children) { return normalizeWithChildren("canvas", init, children); },

  num(value, fallback = 0) {
    return typeof value === "number" && Number.isFinite(value) ? value : fallback;
  },
  str(value, fallback = "") {
    return typeof value === "string" && value.length > 0 ? value : fallback;
  },
  bool(value, fallback = false) {
    return typeof value === "boolean" ? value : fallback;
  },
  clamp(value, min = 0, max = 1) {
    const v = ui.num(value, min);
    return Math.max(min, Math.min(max, v));
  },
  fmt(value, digits = 2, fallback = "0") {
    return Number.isFinite(value) ? value.toFixed(digits) : fallback;
  },
  cls(...parts) {
    let out = "";
    for (let i = 0; i < parts.length; i++) {
      const part = parts[i];
      if (!part) continue;
      out = out ? out + " " + part : String(part);
    }
    return out;
  },
  style(...parts) {
    const result = {};
    for (let i = 0; i < parts.length; i++) {
      const part = parts[i];
      if (!part || typeof part !== "object" || Array.isArray(part)) continue;
      const layer = normalizeInlineStyle(part, "style layer");
      if (!hasOwnEnumerableKey(layer)) continue;
      overlayStyleLayer(result, layer);
    }
    return result;
  },
  styleRecipe(definition) {
    return defineStyleRecipe(definition);
  },
  styleModifier(style) {
    return defineStyleModifier(style);
  },
  modify(node, ...modifiers) {
    assertComponentRoot(node);
    return applyModifiers(node, modifiers);
  },
  children(...parts) {
    return normalizeChildren(parts);
  },
  absolute(x = 0, y = 0, w = 0, h = 0, extra) {
    if (!UI_VALIDATION && typeof x === "number" && typeof y === "number" &&
        Number.isFinite(x) && Number.isFinite(y) &&
        typeof w === "number" && w >= 0 && Number.isFinite(Math.fround(w)) &&
        typeof h === "number" && h >= 0 && Number.isFinite(Math.fround(h)) &&
        (extra === undefined ||
         (extra !== null && typeof extra === "object" && !hasOwnEnumerableKey(extra)))) {
      return {
        position: "absolute",
        left: x,
        top: y,
        width: w === 0 ? 0 : w,
        height: h === 0 ? 0 : h,
      };
    }
    return ui.style({ position: "absolute", left: x, top: y, width: w, height: h }, extra);
  },
  inset({ left = 0, top = 0, right, bottom, width, height, ...extra } = {}) {
    return ui.style({ position: "absolute", left, top, right, bottom, width, height }, extra);
  },
  /** @deprecated Utility-class positioning is retained for legacy scripts. Prefer style: ui.absolute(...). */
  abs(x = 0, y = 0, w = 0, h = 0, extra = "") {
    const base = "absolute x-" + ui.fmt(x) + " y-" + ui.fmt(y) +
      " w-" + ui.fmt(w) + " h-" + ui.fmt(h);
    return extra ? base + " " + extra : base;
  },
  /** @deprecated ctx.props is deep-converted to plain JS objects. Prefer value?.[key] ?? fallback. */
  prop(value, key, fallback = undefined) {
    if (value === null || value === undefined) return fallback;
    try {
      const direct = value[key];
      if (direct != null) return direct;
    } catch (_) {
    }
    try {
      if (typeof value.get === "function") {
        const resolved = value.get(key);
        if (resolved != null) return resolved;
      }
    } catch (_) {
    }
    return fallback;
  },
  /** @deprecated ctx.props collections are plain JS arrays. Prefer Array.isArray(value) checks. */
  arr(value) {
    if (value === null || value === undefined) return [];
    try {
      return Array.from(value);
    } catch (_) {
      return [];
    }
  },
  roundedRect({ key, x = 0, y = 0, w = 0, h = 0, radius = 0, r, fill, stroke, strokeWidth = 0, class: extra = "", style = {}, ...rest } = {}) {
    return ui.shape({
      key,
      shape: "rounded",
      class: extra,
      style: ui.absolute(x, y, w, h, style),
      radius: r ?? radius,
      fill,
      stroke,
      strokeWidth,
      ...rest,
    });
  },
  squircle({ key, x = 0, y = 0, w = 0, h = 0, profile = "standard", power, exponent, fill, stroke, strokeWidth = 0, class: extra = "", style = {}, ...rest } = {}) {
    return ui.shape({
      key,
      shape: "squircle",
      class: extra,
      style: ui.absolute(x, y, w, h, style),
      profile,
      power: power ?? exponent,
      fill,
      stroke,
      strokeWidth,
      ...rest,
    });
  },
  roundedGradient({ key, x = 0, y = 0, w = 0, h = 0, radius = 0, r, startColor, endColor, angle = 90, class: extra = "", style = {}, ...rest } = {}) {
    return ui.shape({
      key,
      shape: "rounded-gradient",
      class: extra,
      style: ui.absolute(x, y, w, h, style),
      radius: r ?? radius,
      startColor,
      endColor,
      angle,
      ...rest,
    });
  },
  roundedGradientQuad({ key, x = 0, y = 0, w = 0, h = 0, radius = 0, r, topLeftColor, topRightColor, bottomRightColor, bottomLeftColor, class: extra = "", style = {}, ...rest } = {}) {
    return ui.shape({
      key,
      shape: "rounded-gradient-quad",
      class: extra,
      style: ui.absolute(x, y, w, h, style),
      radius: r ?? radius,
      topLeftColor,
      topRightColor,
      bottomRightColor,
      bottomLeftColor,
      ...rest,
    });
  },
  roundedStrokeGradient({ key, x = 0, y = 0, w = 0, h = 0, radius = 0, r, thickness = 1, startColor, endColor, angle = 90, class: extra = "", style = {}, ...rest } = {}) {
    return ui.shape({
      key,
      shape: "rounded-stroke-gradient",
      class: extra,
      style: ui.absolute(x, y, w, h, style),
      radius: r ?? radius,
      thickness,
      startColor,
      endColor,
      angle,
      ...rest,
    });
  },
  roundedSoftShadow({ key, x = 0, y = 0, w = 0, h = 0, radius = 0, r, blur = 8, innerAlpha = 0.18, color = "#00000000", class: extra = "", style = {}, ...rest } = {}) {
    return ui.shape({
      key,
      shape: "rounded-soft-shadow",
      class: extra,
      style: ui.absolute(x, y, w, h, style),
      radius: r ?? radius,
      blur,
      innerAlpha,
      color,
      fill: color,
      ...rest,
    });
  },
  roundedShadow({ key, x = 0, y = 0, w = 0, h = 0, radius = 0, r, softness = 8, spread = 12, color = "#00000000", class: extra = "", style = {}, ...rest } = {}) {
    return ui.shape({
      key,
      shape: "rounded-shadow",
      class: extra,
      style: ui.absolute(x, y, w, h, style),
      radius: r ?? radius,
      softness,
      spread,
      color,
      fill: color,
      ...rest,
    });
  },
  roundedGlow({ key, x = 0, y = 0, w = 0, h = 0, radius = 0, r, softness = 0, glow = 8, color = "#00000000", class: extra = "", style = {}, ...rest } = {}) {
    return ui.shape({
      key,
      shape: "rounded-glow",
      class: extra,
      style: ui.absolute(x, y, w, h, style),
      radius: r ?? radius,
      softness,
      glow,
      color,
      fill: color,
      ...rest,
    });
  },
  radialGlow({ key, x = 0, y = 0, w = 0, h = 0, radius = 0, r, glowRadius = 32, cx = w * 0.5, cy = h * 0.5, color = "#00000000", class: extra = "", style = {}, ...rest } = {}) {
    return ui.shape({
      key,
      shape: "radial-glow-masked",
      class: extra,
      style: ui.absolute(x, y, w, h, style),
      radius: r ?? radius,
      glowRadius,
      cx,
      cy,
      color,
      fill: color,
      ...rest,
    });
  },
  circleSoftShadow({ key, x = 0, y = 0, size = 0, radius = size * 0.5, blur = 7, innerAlpha = 0.34, color = "#00000000", class: extra = "", style = {}, ...rest } = {}) {
    return ui.shape({
      key,
      shape: "circle-soft-shadow",
      class: extra,
      style: ui.absolute(x, y, size, size, style),
      radius,
      blur,
      innerAlpha,
      color,
      fill: color,
      ...rest,
    });
  },
  blurSurface({ key, x = 0, y = 0, w = 0, h = 0, radius = 0, r, alpha = 0, brightness = 1, class: extra = "", style = {}, ...rest } = {}) {
    return ui.shape({
      key,
      shape: "rounded",
      class: extra,
      style: ui.absolute(x, y, w, h, style),
      radius: r ?? radius,
      fill: "#00000000",
      blur: true,
      blurAlpha: ui.clamp(alpha, 0, 1),
      blurBrightness: brightness,
      ...rest,
    });
  },
  clip({ key, x = 0, y = 0, w = 0, h = 0, class: extra = "", style = {}, children = [], ...rest } = {}) {
    return ui.stack({
      key,
      class: extra,
      style: ui.absolute(x, y, w, h, ui.style({ overflow: "hidden" }, style)),
      children,
      ...rest,
    });
  },
  clippedText({
    key,
    text = "",
    x = 0,
    y = 0,
    w = 0,
    h = 0,
    textClass = "",
    color = "",
    measuredWidth = w,
    fadeWidth = 16,
    scrollTime = 0,
    scrollDelay = 1.0,
    scrollSpeed = 18,
    fade = true,
    centerWhenFits = false,
  } = {}) {
    const safeW = Math.max(0, w);
    const measured = ui.num(measuredWidth, safeW);
    const fadeW = ui.num(fadeWidth, 16);
    const overflow = measured > safeW + 1;
    const offset = overflow
      ? Math.min(Math.max(0, measured - Math.max(0, safeW - fadeW * 0.35)), Math.max(0, ui.num(scrollTime, 0) - ui.num(scrollDelay, 1.0)) * ui.num(scrollSpeed, 18))
      : 0;
    const centered = centerWhenFits === true && !overflow;
    return ui.clip({
      key: `${key}:clip`,
      x,
      y,
      w: safeW,
      h,
      children: [
        ui.text({
          key,
          text: text || "",
          color,
          class: textClass,
          style: ui.absolute(0, 0, safeW, h, centered ? { textAlign: "center" } : {}),
          textOffsetX: -offset,
          textFade: fade === true && overflow,
          fadeLeft: offset > 0.5 ? fadeW : 0,
          fadeRight: fade === true && overflow ? fadeW : 0,
        }),
      ],
    });
  },
  color: {
    get(value, key, fallback = "#00000000") {
      if (value === null || value === undefined) return fallback;
      let direct;
      try {
        direct = value[key];
      } catch (_) {
        direct = undefined;
      }
      if (direct != null) return typeof direct === "string" && direct.length > 0 ? direct : fallback;
      try {
        if (typeof value.get === "function") {
          const resolved = value.get(key);
          if (resolved != null) return typeof resolved === "string" && resolved.length > 0 ? resolved : fallback;
        }
      } catch (_) {
      }
      return fallback;
    },
    alpha(hex, alpha = 1, fallback = "#00000000") {
      const src = ui.str(hex, fallback);
      const raw = parseArgbHex(src);
      if (raw === null) return src;
      const amount = Math.max(0, Math.min(1, ui.num(alpha, 0)));
      const nextA = Math.max(0, Math.min(255, Math.round(((raw >>> 24) & 255) * amount)));
      return formatArgbHex(((nextA << 24) | (raw & 0x00ffffff)) >>> 0);
    },
    opacity(hex, fallback = 1) {
      const src = ui.str(hex, "#FFFFFFFF");
      const raw = parseArgbHex(src);
      if (raw === null) return fallback;
      return ((raw >>> 24) & 255) / 255;
    },
  },
  corner: {
    square() { return { kind: "square" }; },
    rounded(radius = 0, radiusY = radius) { return { kind: "rounded", radius, radiusX: radius, radiusY }; },
    chamfered(cut = 0, cutY = cut) { return { kind: "chamfered", cut, cutX: cut, cutY }; },
    concave(radius = 0) { return { kind: "concave", radius }; },
    all(corner) { return { tl: corner, tr: corner, br: corner, bl: corner }; },
    mixed(tl, tr = tl, br = tr, bl = tl) { return { tl, tr, br, bl }; },
  },
  edge: {
    straight() { return { kind: "straight" }; },
    notch(width = 12, depth = 6, offset = "center") { return { kind: "notch", width, depth, offset }; },
    inset(depth = 0) { return { kind: "inset", depth }; },
  },
};

function normalize(type, init, preparedChildren, textOverride) {
  const canonicalType = assertNodeType(type);
  const source = init && typeof init === "object" && !Array.isArray(init) ? init : {};
  const layoutStyle = {};
  let layoutKeys = 0;

  // Only inspect the authored own keys instead of probing all promoted style
  // entries. Contract order is restored before reading values so getter order
  // and validation diagnostics match the full contract scan.
  let firstPromotedKey = null;
  let firstPromotedEntry = null;
  let promotedList = null;
  const ownNames = Object.getOwnPropertyNames(source);
  for (let i = 0; i < ownNames.length; i++) {
    const sourceKey = ownNames[i];
    const entry = UI_PROMOTED_STYLE_MAP[sourceKey];
    if (entry === undefined) continue;
    if (firstPromotedKey === null) {
      firstPromotedKey = sourceKey;
      firstPromotedEntry = entry;
    } else if (promotedList === null) {
      promotedList = [[firstPromotedKey, firstPromotedEntry], [sourceKey, entry]];
    } else {
      promotedList.push([sourceKey, entry]);
    }
  }
  if (promotedList !== null) {
    promotedList.sort(UI_PROMOTED_STYLE_ORDER);
  } else if (firstPromotedKey !== null) {
    promotedList = [[firstPromotedKey, firstPromotedEntry]];
  }
  if (promotedList !== null) {
    for (let i = 0; i < promotedList.length; i++) {
      const sourceKey = promotedList[i][0];
      const entry = promotedList[i][1];
      const value = source[sourceKey];
      let styleKey = entry.canonicalKey;
      if (sourceKey === "align" && canonicalType === "text" && typeof value === "string") {
        const alignment = value.toLowerCase();
        if (alignment === "left" || alignment === "right" || alignment === "center" || alignment === "end") {
          styleKey = "textAlign";
        }
      }
      if (UI_VALIDATION && Object.prototype.hasOwnProperty.call(layoutStyle, styleKey)) {
        throw new TypeError(`UI node '${canonicalType}' defines '${styleKey}' more than once through top-level style props.`);
      }
      if (!UI_VALIDATION && styleKey !== entry.promotedKey && styleKey === entry.canonicalKey &&
          Object.prototype.hasOwnProperty.call(source, styleKey)) continue;
      const normalized = normalizeStyleValue(styleKey, value);
      if (UI_VALIDATION) validateStyleValue(styleKey, value, normalized, canonicalType);
      layoutStyle[styleKey] = normalized;
      layoutKeys++;
    }
  }

  const hasExplicitStyleSource = isPlainObject(source.style);
  if (UI_VALIDATION && source.style !== undefined && source.style !== null && !hasExplicitStyleSource) {
    throw new TypeError(`UI node '${canonicalType}' field 'style' must be an object.`);
  }
  let explicitStyle = null;
  let explicitHasKeys = false;
  if (hasExplicitStyleSource) {
    explicitStyle = normalizeInlineStyle(source.style, canonicalType);
    for (const key in explicitStyle) {
      if (Object.prototype.hasOwnProperty.call(explicitStyle, key)) { explicitHasKeys = true; break; }
    }
    if (UI_VALIDATION && explicitHasKeys) {
      for (const key in explicitStyle) {
        if (!Object.prototype.hasOwnProperty.call(explicitStyle, key)) continue;
        if (Object.prototype.hasOwnProperty.call(layoutStyle, key)) {
          throw new TypeError(
            `UI node '${canonicalType}' defines '${key}' twice: as a top-level layout prop and inside style. Keep the canonical style.${key} declaration only.`
          );
        }
      }
    }
  }
  // Promoted and inline fields are separate ordered layers, just like recipes.
  validateGridStyle(layoutStyle);
  let resolvedStyle;
  if (layoutKeys === 0) {
    resolvedStyle = explicitHasKeys ? overlayStyleLayer({}, explicitStyle) : {};
  } else if (!explicitHasKeys) {
    resolvedStyle = overlayStyleLayer({}, layoutStyle);
  } else {
    resolvedStyle = overlayStyleLayer(overlayStyleLayer({}, layoutStyle), explicitStyle);
  }
  if (UI_VALIDATION) validateLayerStyle(resolvedStyle, canonicalType);

  const normalizedEvents = isPlainObject(source.events) ? { ...source.events } : {};
  if (UI_VALIDATION && source.events !== undefined && source.events !== null && !isPlainObject(source.events)) {
    throw new TypeError(`UI node '${canonicalType}' field 'events' must be an object.`);
  }
  for (let i = 0; i < UI_EVENT_ALIAS_ENTRIES.length; i++) {
    const sourceKey = UI_EVENT_ALIAS_ENTRIES[i][0];
    const value = source[sourceKey];
    if (value !== undefined && value !== null) {
      normalizedEvents[UI_EVENT_ALIAS_ENTRIES[i][1]] = value;
    }
  }
  if (UI_VALIDATION) validateEvents(normalizedEvents, canonicalType);

  const props = {};
  for (const key in source) {
    if (!Object.prototype.hasOwnProperty.call(source, key)) continue;
    const value = source[key];
    if (UI_RESERVED_NODE_KEYS.has(key)) continue;
    props[key] = value;
  }
  if (textOverride !== undefined) props.text = textOverride;
  if (isPlainObject(source.props)) {
    Object.assign(props, source.props);
  } else if (UI_VALIDATION && source.props !== undefined && source.props !== null) {
    throw new TypeError(`UI node '${canonicalType}' field 'props' must be an object.`);
  }

  if (canonicalType === "image" || canonicalType === "svg") {
    // Resolve the default after the explicit props bag, without rewriting provider names.
    if (canonicalType === "svg" && props.assetType == null && props.kind == null) props.assetType = "svg";
    if (UI_VALIDATION) validateAssetProps(props, canonicalType);
  }

  const meta = isPlainObject(source.meta) ? source.meta : {};
  if (UI_VALIDATION && source.meta !== undefined && source.meta !== null && !isPlainObject(source.meta)) {
    throw new TypeError(`UI node '${canonicalType}' field 'meta' must be an object.`);
  }

  const className = typeof source.className === "string" ? source.className : "";
  const classProp = typeof source.class === "string" ? source.class : "";

  return {
    type: canonicalType,
    key: typeof source.key === "string" ? source.key : "",
    class: className && classProp ? className + " " + classProp : (className || classProp),
    style: resolvedStyle,
    props,
    events: normalizedEvents,
    meta,
    children: preparedChildren ?? normalizeChildren(source.children),
  };
}

const UI_PROMOTED_STYLE_ORDER = (a, b) => a[1].order - b[1].order;

function assertNodeType(type) {
  if (typeof type === "string" && UI_NODE_TYPES.has(type)) return type;
  const canonical = canonicalNodeType(type);
  if (UI_NODE_TYPES.has(canonical)) return canonical;
  const suggestion = closest(canonical, UI_NODE_TYPES);
  const suffix = suggestion ? ` Did you mean '${suggestion}'?` : "";
  throw new TypeError(`Unknown UI node type '${String(type)}'.${suffix}`);
}

function canonicalNodeType(type) {
  if (typeof type === "string") {
    const cached = UI_CANONICAL_NODE_TYPE_CACHE.get(type);
    if (cached !== undefined) return cached;
    const canonical = type.trim().replace(/-/g, "_").toLowerCase();
    if (UI_CANONICAL_NODE_TYPE_CACHE.size < 512) UI_CANONICAL_NODE_TYPE_CACHE.set(type, canonical);
    return canonical;
  }
  return String(type ?? "").trim().replace(/-/g, "_").toLowerCase();
}

function normalizeStyleKey(key) {
  if (typeof key === "string") {
    const cached = UI_STYLE_KEY_CACHE.get(key);
    if (cached !== undefined) return cached;
    const normalized = key.trim().replace(/[-_\s]/g, "").toLowerCase();
    if (UI_STYLE_KEY_CACHE.size < 4096) UI_STYLE_KEY_CACHE.set(key, normalized);
    return normalized;
  }
  return String(key ?? "").trim().replace(/[-_\s]/g, "").toLowerCase();
}

function canonicalStyleKey(key) {
  if (typeof key === "string") {
    const cached = UI_CANONICAL_STYLE_CACHE.get(key);
    if (cached !== undefined) return cached === UI_STYLE_KEY_MISSING ? undefined : cached;
    const canonical = UI_STYLE_KEYS_BY_NORMALIZED.get(normalizeStyleKey(key));
    if (UI_CANONICAL_STYLE_CACHE.size < 4096) {
      UI_CANONICAL_STYLE_CACHE.set(key, canonical === undefined ? UI_STYLE_KEY_MISSING : canonical);
    }
    return canonical;
  }
  return UI_STYLE_KEYS_BY_NORMALIZED.get(normalizeStyleKey(key));
}

const UNSIGNED_PERCENT = /^[0-9]+(?:\.[0-9]+)?%$/;
const LAYOUT_EXTENT_KEYS = new Set([
  "width", "height", "minWidth", "minHeight", "maxWidth", "maxHeight", "aspectRatio",
]);

function isLogicalExtent(value) {
  return typeof value === "number" && value >= 0 && Number.isFinite(Math.fround(value));
}

function isPercentExtent(value) {
  return typeof value === "string" && value.endsWith("%") && UNSIGNED_PERCENT.test(value) &&
    Number.isFinite(Math.fround(Number(value.slice(0, -1)) / 100));
}

/** @internal Shared validation for sparse native flex factors. */
export function normalizeFlexFactor(key, value) {
  if (value == null) return value;
  if (isLogicalExtent(value)) return value === 0 ? 0 : value;
  throw new TypeError(key + " must be a nonnegative finite native float.");
}

/** Shared nonnegative native gap validation for inline and layout authoring. */
function normalizeStyleGap(key, value) {
  if (value == null) return value;
  if (typeof value === "number" && value >= 0 && Number.isFinite(Math.fround(value))) {
    return value === 0 ? 0 : value;
  }
  throw new TypeError(key + " must be a nonnegative finite native float.");
}

/** @internal Shared flex-basis validation for node and layout authoring. */
export function normalizeFlexBasis(value) {
  if (value == null || value === "auto") return value;
  if (isLogicalExtent(value)) return value === 0 ? 0 : value;
  if (isPercentExtent(value)) return value;
  throw new TypeError("flexBasis must be auto, a finite nonnegative native float, or an unsigned decimal percentage.");
}

/** @internal Shared validation for sparse size, bounds and ratio authoring. */
export function normalizeLayoutExtent(key, value) {
  if (value == null) return value;
  if (key === "aspectRatio") {
    if (isLogicalExtent(value) && (value === 0 || Math.fround(value) > 0)) return value === 0 ? 0 : value;
    throw new TypeError("aspectRatio must be a positive finite native float or zero.");
  }
  if ((key === "width" || key === "height") &&
      (value === "auto" || value === "fill" || value === "fit")) return value;
  if (isLogicalExtent(value)) return value === 0 ? 0 : value;
  if (isPercentExtent(value)) return value;
  throw new TypeError(`${key} must be a nonnegative finite native float or unsigned decimal percentage${key === "width" || key === "height" ? ", or auto/fill/fit" : ""}.`);
}

// Match A1's UiGridInline grammar and bounds; Java remains authoritative for placement.
const GRID_STYLE_KEYS = new Set([
  "gridTemplateColumns", "gridTemplateRows", "gridRow", "gridColumn", "rowSpan", "columnSpan",
]);
const GRID_TRACK_LIMIT = 65536;
const GRID_TOKEN_LIMIT = 96;
const GRID_DECIMAL = /^[0-9]+(?:\.[0-9]+)?(?:[eE][+-]?[0-9]+)?$/;
// Character.isWhitespace, not ECMAScript \s (which also accepts NBSP and BOM).
const GRID_SPACE = /[\u0009-\u000d\u001c-\u0020\u1680\u2000-\u2006\u2008-\u200a\u2028\u2029\u205f\u3000]+/;
const GRID_FLOAT_MAX = 3.4028234663852886e38;

function gridError(key, reason) {
  return new TypeError("UI inline style '" + key + "' " + reason + ".");
}

function gridDecimal(text, key) {
  if (!GRID_DECIMAL.test(text) || /[\r\n\u2028\u2029]$/.test(text)) throw gridError(key, "invalid track number");
  const value = Number(text), rounded = Math.fround(value);
  if (!Number.isFinite(rounded) || value > GRID_FLOAT_MAX ||
      (rounded === 0 && /[1-9]/.test(text.split(/[eE]/, 1)[0]))) {
    throw gridError(key, "track number outside finite float range");
  }
  return rounded;
}

function gridFraction(token, key) {
  if (!(gridDecimal(token.slice(0, -2), key) > 0)) throw gridError(key, "fractional weight must be positive");
}

function validateGridTrack(token, key) {
  if (token.length > GRID_TOKEN_LIMIT) throw gridError(key, "track token too long");
  if (token === "auto") return;
  if (token.startsWith("minmax(") && token.endsWith(")")) {
    const comma = token.indexOf(",", 7);
    if (comma < 0) throw gridError(key, "minmax requires two arguments");
    const min = gridDecimal(token.slice(7, comma), key);
    const upper = token.slice(comma + 1, -1);
    if (upper === "auto") return;
    if (upper.endsWith("fr")) gridFraction(upper, key);
    else if (gridDecimal(upper, key) < min) throw gridError(key, "minmax maximum is smaller than minimum");
  } else if (token.endsWith("fr")) gridFraction(token, key);
  else gridDecimal(token, key);
}

/** @internal Canonical scalar Grid wire fields shared with layout helpers. */
export function normalizeGridValue(key, value) {
  if (value == null) return value;
  if (key === "gridTemplateColumns" || key === "gridTemplateRows") {
    if (typeof value !== "string" || value.length > GRID_TRACK_LIMIT * (GRID_TOKEN_LIMIT + 1)) {
      throw gridError(key, "must be a bounded track string");
    }
    const tokens = value.split(GRID_SPACE).filter(Boolean);
    if (tokens.length === 1 && tokens[0] === "none") return "none";
    if (!tokens.length || tokens.length > GRID_TRACK_LIMIT) throw gridError(key, "invalid track count");
    for (const token of tokens) validateGridTrack(token, key);
    return tokens.join(" ");
  }
  const span = key === "rowSpan" || key === "columnSpan";
  if (!span && value === "auto") return value;
  if (!Number.isInteger(value) || value < (span ? 1 : 0) ||
      value > (span ? GRID_TRACK_LIMIT : GRID_TRACK_LIMIT - 1)) {
    throw gridError(key, "invalid coordinate or span");
  }
  return value === 0 ? 0 : value;
}

function validateGridStyle(style) {
  if (style.gridTemplateColumns === "none" && style.gridTemplateRows != null &&
      style.gridTemplateRows !== "none") throw gridError("gridTemplateRows", "cannot declare tracks when columns are none");
  const row = style.gridRow, column = style.gridColumn, rs = style.rowSpan, cs = style.columnSpan;
  if (typeof row === "number" && rs != null && row > GRID_TRACK_LIMIT - rs) throw gridError("gridRow/rowSpan", "coordinate plus span exceeds track limit");
  if (typeof column === "number" && cs != null && column > GRID_TRACK_LIMIT - cs) throw gridError("gridColumn/columnSpan", "coordinate plus span exceeds track limit");
}

// A clear must survive flattening multiple layers, including a later grid re-enable.
function finishGridLayer(target, layer) {
  if (layer.gridTemplateColumns === "none") target.gridTemplateRows = "none";
  validateGridStyle(target);
}

function normalizeStyleValue(key, value) {
  if (key === "flexBasis") return normalizeFlexBasis(value);
  if (key === "flexGrow" || key === "flexShrink") return normalizeFlexFactor(key, value);
  if (key === "gap" || key === "lineGap") return normalizeStyleGap(key, value);
  if (LAYOUT_EXTENT_KEYS.has(key)) return normalizeLayoutExtent(key, value);
  if (GRID_STYLE_KEYS.has(key)) return normalizeGridValue(key, value);
  if ((key === "transformOriginX" || key === "transformOriginY") && typeof value === "string") {
    return value.trim().toLowerCase();
  }
  if (typeof value !== "string") return value;
  const normalized = value.trim().toLowerCase();
  const aliases = UI_STYLE_VALUE_ALIAS_LOOKUP[key];
  const alias = aliases !== undefined ? aliases[normalized] : undefined;
  const canonical = alias !== undefined ? alias : normalized;
  const accepted = UI_STYLE_VALUE_SETS.get(key);
  return accepted !== undefined && accepted.has(canonical) ? canonical : (canonical !== normalized ? canonical : value);
}

function normalizeInlineStyle(style, nodeType, validate = UI_VALIDATION) {
  if (!isPlainObject(style)) return {};
  const out = {};
  // Capture enumerable values once, before validation, including getter side effects.
  const entries = Object.entries(style);
  for (let i = 0; i < entries.length; i++) {
    const rawKey = entries[i][0];
    const rawValue = entries[i][1];
    const key = canonicalStyleKey(rawKey);
    if (!key) {
      if (!validate) {
        out[rawKey] = rawValue;
        continue;
      }
      const normalizedRaw = normalizeStyleKey(rawKey);
      const suggestion = closest(normalizedRaw, UI_STYLE_KEYS_BY_NORMALIZED.keys(), normalizeStyleKey);
      const suffix = suggestion ? ` Did you mean '${UI_STYLE_KEYS_BY_NORMALIZED.get(normalizeStyleKey(suggestion)) ?? suggestion}'?` : "";
      throw new TypeError(`Unknown UI style property '${rawKey}' on '${nodeType}'.${suffix}`);
    }

    if (validate && Object.prototype.hasOwnProperty.call(out, key)) {
      let previous;
      for (let j = 0; j < i; j++) {
        if (canonicalStyleKey(entries[j][0]) === key) {
          previous = entries[j][0];
          break;
        }
      }
      throw new TypeError(
        `UI style on '${nodeType}' defines '${key}' more than once through '${previous}' and '${rawKey}'. Use only '${key}'.`
      );
    }

    // Native firstNumber/firstText/firstColor prefer the canonical field even
    // when an alias appears later or the canonical value is null.
    if (!validate && Object.prototype.hasOwnProperty.call(out, key)) {
      const normalizedKey = normalizeStyleKey(key);
      if (normalizeStyleKey(rawKey) !== normalizedKey) {
        let canonicalPresent = false;
        for (let j = 0; j < i; j++) {
          if (normalizeStyleKey(entries[j][0]) === normalizedKey) {
            canonicalPresent = true;
            break;
          }
        }
        if (canonicalPresent) continue;
      }
    }
    const value = normalizeStyleValue(key, rawValue);
    if (validate) validateStyleValue(key, rawValue, value, nodeType);
    out[key] = value;
  }
  validateGridStyle(out);
  return out;
}

const LAYER_TRANSFORM_ORIGIN_HORIZONTAL = Object.freeze(["left", "center", "right"]);
const LAYER_TRANSFORM_ORIGIN_VERTICAL = Object.freeze(["top", "center", "bottom"]);
const LAYER_PERCENT_PATTERN = /^-?(?:\d+(?:\.\d*)?|\.\d+)%$/;
const LAYER_Z_INDEX_LIMIT = 100000;

function finiteFloat(value) {
  return typeof value === "number" && Number.isFinite(value) && Number.isFinite(Math.fround(value));
}

function validateTransformOrigin(key, value, nodeType) {
  const keywords = key === "transformOriginX" ? LAYER_TRANSFORM_ORIGIN_HORIZONTAL : LAYER_TRANSFORM_ORIGIN_VERTICAL;
  if (typeof value === "number") {
    if (Number.isFinite(value) && Number.isFinite(Math.fround(value))) return;
  } else if (typeof value === "string") {
    const normalized = value.trim().toLowerCase();
    if (keywords.includes(normalized)) return;
    if (LAYER_PERCENT_PATTERN.test(normalized)) {
      const percent = Number.parseFloat(normalized.slice(0, -1));
      if (Number.isFinite(percent)) return;
    }
  }
  throw new TypeError(
    `Invalid UI style value '${String(value)}' for '${key}' on '${nodeType}'. Expected a finite number, percentage, or ${keywords.join("/")}.`
  );
}

function validateLayerStyle(style, nodeType) {
  const layer = style.layer === true;
  if (style.zIndex !== undefined && style.zIndex !== 0 && !layer) {
    throw new TypeError(`UI style 'zIndex' on '${nodeType}' requires layer: true.`);
  }
  if (style.layerClip !== undefined && style.layerClip !== "none" && !layer) {
    throw new TypeError(`UI style 'layerClip' on '${nodeType}' requires layer: true.`);
  }
  if (style.transformOriginX !== undefined) validateTransformOrigin("transformOriginX", style.transformOriginX, nodeType);
  if (style.transformOriginY !== undefined) validateTransformOrigin("transformOriginY", style.transformOriginY, nodeType);
}

function validateStyleValue(key, rawValue, value, nodeType) {
  const accepted = UI_STYLE_VALUE_SETS.get(key);
  if (accepted !== undefined && value != null &&
      (typeof value !== "string" || !accepted.has(value.trim().toLowerCase()))) {
    throw new TypeError(
      `Invalid UI style value '${String(rawValue)}' for '${key}' on '${nodeType}'. Expected one of: ${UI_STYLE_VALUE_LISTS.get(key)}.`
    );
  }
  if (key === "layer" && typeof value !== "boolean") {
    throw new TypeError(`Invalid UI style value '${String(rawValue)}' for 'layer' on '${nodeType}'. Expected a boolean.`);
  }
  if (key === "zIndex" && (!finiteFloat(value) || !Number.isInteger(value) ||
      value < -LAYER_Z_INDEX_LIMIT || value > LAYER_Z_INDEX_LIMIT)) {
    throw new TypeError(
      `Invalid UI style value '${String(rawValue)}' for 'zIndex' on '${nodeType}'. Expected an integer in [-${LAYER_Z_INDEX_LIMIT}, ${LAYER_Z_INDEX_LIMIT}].`
    );
  }
  if ((key === "translateX" || key === "translateY") && !finiteFloat(value)) {
    throw new TypeError(
      `Invalid UI style value '${String(rawValue)}' for '${key}' on '${nodeType}'. Expected a finite logical length.`
    );
  }
  if (key === "scale" && (!finiteFloat(value) || value <= 0)) {
    throw new TypeError(
      `Invalid UI style value '${String(rawValue)}' for 'scale' on '${nodeType}'. Expected a positive finite scale.`
    );
  }
  if (key === "transformOriginX" || key === "transformOriginY") {
    validateTransformOrigin(key, value, nodeType);
  }
}

const ASSET_STRING_FIELDS = ["assetType", "kind", "asset", "id"];
const ASSET_SIZE_FIELDS = ["intrinsicWidth", "intrinsicHeight"];

function validateAssetProps(props, nodeType) {
  for (const key of ASSET_STRING_FIELDS) {
    const value = props[key];
    if (value != null && typeof value !== "string") {
      throw new TypeError(`UI asset '${nodeType}' field '${key}' must be a string.`);
    }
  }
  for (const key of ASSET_SIZE_FIELDS) {
    const value = props[key];
    if (value != null && (typeof value !== "number" || value < 0 || !Number.isFinite(Math.fround(value)))) {
      throw new TypeError(`UI asset '${nodeType}' field '${key}' must be a finite nonnegative float size.`);
    }
  }
}

function validateEvents(events, nodeType) {
  for (const [eventName, action] of Object.entries(events)) {
    if (action === null || action === undefined) continue;
    if (typeof action !== "string") {
      throw new TypeError(`UI event '${eventName}' on '${nodeType}' must name a string action.`);
    }
  }
}

function isPlainObject(value) {
  return value !== null && typeof value === "object" && !Array.isArray(value);
}

function closest(value, candidates, normalizer = candidate => candidate) {
  const needle = String(value ?? "");
  let best = null;
  let bestDistance = Infinity;
  for (const candidate of candidates) {
    const normalizedCandidate = String(normalizer(candidate));
    const distance = editDistance(needle, normalizedCandidate);
    if (distance < bestDistance) {
      best = candidate;
      bestDistance = distance;
    }
  }
  const limit = Math.max(2, Math.floor(needle.length * 0.4));
  return bestDistance <= limit ? best : null;
}

function editDistance(a, b) {
  if (a === b) return 0;
  if (!a.length) return b.length;
  if (!b.length) return a.length;
  const prev = Array.from({ length: b.length + 1 }, (_, i) => i);
  const curr = new Array(b.length + 1);
  for (let i = 1; i <= a.length; i++) {
    curr[0] = i;
    for (let j = 1; j <= b.length; j++) {
      const cost = a.charCodeAt(i - 1) === b.charCodeAt(j - 1) ? 0 : 1;
      curr[j] = Math.min(
        curr[j - 1] + 1,
        prev[j] + 1,
        prev[j - 1] + cost
      );
    }
    for (let j = 0; j <= b.length; j++) prev[j] = curr[j];
  }
  return prev[b.length];
}


const EMPTY_STYLE_LAYER = Object.freeze({});
const STYLE_MODIFIER_LAYERS = new WeakMap();
const STYLE_INSETS = [
  ["padding", "paddingX", "paddingY", "paddingLeft", "paddingTop", "paddingRight", "paddingBottom"],
  ["margin", "marginX", "marginY", "marginLeft", "marginTop", "marginRight", "marginBottom"],
];
const STYLE_SHORTHANDS = new Set(["padding", "paddingX", "paddingY", "margin", "marginX", "marginY", "absolute", "textScale"]);
const hasOwn = (object, key) => Object.prototype.hasOwnProperty.call(object, key);

function styleRecord(value, label) {
  if (!isPlainObject(value)) throw new TypeError(label + " must be an object.");
  return value;
}

function mergeShadow(target, previous, authored, color, blur, innerAlpha) {
  if (authored === false) {
    target.boxShadow = false;
    return;
  }
  if (authored != null && authored !== true && !isPlainObject(authored)) {
    throw new TypeError("boxShadow must be an object or false.");
  }
  if (isPlainObject(authored)) {
    let nestedColor, nestedBlur, nestedInnerAlpha;
    for (const key of Object.keys(authored)) {
      const value = authored[key];
      if (key === "color") nestedColor = value;
      else if (key === "blur") nestedBlur = value;
      else if (key === "innerAlpha") nestedInnerAlpha = value;
    }
    color = color ?? nestedColor;
    blur = blur ?? nestedBlur;
    innerAlpha = innerAlpha ?? nestedInnerAlpha;
  }
  if (color == null && blur == null && innerAlpha == null) {
    if (previous === undefined) delete target.boxShadow;
    else target.boxShadow = previous;
    return;
  }
  target.boxShadow = shadowFields(previous, color, blur, innerAlpha);
}

function shadowFields(previous, color, blur, innerAlpha) {
  color = color ?? previous?.color;
  blur = blur ?? previous?.blur;
  innerAlpha = innerAlpha ?? previous?.innerAlpha;
  const shadow = {};
  if (color != null) shadow.color = color;
  if (blur != null) shadow.blur = blur;
  if (innerAlpha != null) shadow.innerAlpha = innerAlpha;
  return Object.freeze(shadow);
}

// Native precedence within a layer; later layers override the affected field.
function overlayStyleLayer(target, layer) {
  const previousShadow = target.boxShadow;
  let fontSize, fontScale, textScale, textOverflow, ellipsis;
  let boxShadow, shadowColor, shadowBlur, shadowInnerAlpha;
  for (const key in layer) {
    if (!hasOwn(layer, key)) continue;
    const value = layer[key];
    if (value == null) continue;
    switch (key) {
      case "fontSize": fontSize = value; target.fontSize = value; continue;
      case "fontScale": fontScale = value; target.fontScale = value; continue;
      case "textScale": textScale = value; continue;
      case "textOverflow": textOverflow = value; target.textOverflow = value; continue;
      case "ellipsis": ellipsis = value; target.ellipsis = value; continue;
      case "boxShadow": boxShadow = value; target.boxShadow = value; continue;
      case "shadowColor": shadowColor = value; continue;
      case "shadowBlur": shadowBlur = value; continue;
      case "shadowInnerAlpha": shadowInnerAlpha = value; continue;
      case "padding":
      case "paddingX":
      case "paddingY":
      case "margin":
      case "marginX":
      case "marginY":
      case "absolute":
        continue;
    }
    target[key] = value;
  }
  for (const [all, x, y, left, top, right, bottom] of STYLE_INSETS) {
    const horizontal = layer[x] ?? layer[all];
    const vertical = layer[y] ?? layer[all];
    const l = layer[left] ?? horizontal, r = layer[right] ?? horizontal;
    const t = layer[top] ?? vertical, b = layer[bottom] ?? vertical;
    if (l != null) target[left] = l;
    if (r != null) target[right] = r;
    if (t != null) target[top] = t;
    if (b != null) target[bottom] = b;
  }
  if (layer.absolute != null) {
    if (typeof layer.absolute !== "boolean") throw new TypeError("absolute must be boolean.");
    target.position = layer.absolute ? "absolute" : "relative";
  }
  if (fontSize != null) delete target.fontScale;
  else if ((fontScale ?? textScale) != null) {
    delete target.fontSize;
    target.fontScale = fontScale ?? textScale;
  }
  if (textOverflow != null) delete target.ellipsis;
  else if (ellipsis != null) delete target.textOverflow;
  if (boxShadow != null || shadowColor != null || shadowBlur != null || shadowInnerAlpha != null) {
    mergeShadow(target, previousShadow, boxShadow, shadowColor, shadowBlur, shadowInnerAlpha);
  }
  finishGridLayer(target, layer);
  return target;
}

function applyStyleLayer(target, style) {
  return overlayStyleLayer(target, normalizeInlineStyle(styleRecord(style, "Style layer"), "style layer", true));
}

// Compiled layers already contain canonical conflict groups.
function overlayCompiledStyle(target, layer) {
  if (layer.fontSize !== undefined) delete target.fontScale;
  else if (layer.fontScale !== undefined) delete target.fontSize;
  if (layer.textOverflow !== undefined) delete target.ellipsis;
  else if (layer.ellipsis !== undefined) delete target.textOverflow;
  const previousShadow = target.boxShadow;
  Object.assign(target, layer);
  if (isPlainObject(previousShadow) && isPlainObject(layer.boxShadow)) {
    const shadow = layer.boxShadow;
    target.boxShadow = shadowFields(previousShadow, shadow.color, shadow.blur, shadow.innerAlpha);
  }
  finishGridLayer(target, layer);
  return target;
}

function compileStyleLayer(style) {
  return style === undefined ? EMPTY_STYLE_LAYER : Object.freeze(applyStyleLayer({}, style));
}

/**
 * Compiles reusable sparse style layers and selection conditions without constructing nodes.
 * The callable resolves a fresh style record starting with the recipe base. Its modifier
 * method instead retains ordered operations against the supplied node's existing style.
 * Neither method subscribes to native state or evaluates layout.
 * @param {object} definition - Base, ordered variant axes, defaults and compound layers.
 * @returns {function} Recipe resolver with an ordered modifier compiler.
 * @throws {TypeError} If a style, axis, option or compound condition is invalid.
 */
function defineStyleRecipe(definition) {
  const { base, variants = {}, defaults = {}, compound = [] } = styleRecord(definition, "Style recipe");
  const baseLayer = compileStyleLayer(base);
  styleRecord(variants, "Style variants");
  styleRecord(defaults, "Style defaults");
  if (!Array.isArray(compound)) throw new TypeError("Compound variants must be an array.");
  const axes = [];
  const axisIndices = Object.create(null);
  for (const name of Object.keys(variants)) {
    const options = Object.create(null);
    const entries = styleRecord(variants[name], "Variant " + name);
    for (const value of Object.keys(entries)) options[value] = compileStyleLayer(entries[value]);
    axisIndices[name] = axes.length;
    axes.push({ name, options, fallback: hasOwn(defaults, name) ? defaults[name] : undefined });
  }
  function validateSelection(selection, label) {
    styleRecord(selection, label);
    for (const name of Object.keys(selection)) {
      if (!hasOwn(axisIndices, name)) throw new TypeError("Unknown variant axis: " + name);
    }
  }
  function checkValue(axis, value) {
    if (typeof value !== "string" || !hasOwn(axis.options, value)) {
      throw new TypeError("Unknown value for variant " + axis.name + ": " + String(value));
    }
  }
  validateSelection(defaults, "Style defaults");
  for (const axis of axes) if (axis.fallback !== undefined) checkValue(axis, axis.fallback);

  const compounds = [];
  const compoundCount = compound.length;
  if (!Number.isSafeInteger(compoundCount) || compoundCount < 0) {
    throw new TypeError("Invalid compound array length.");
  }
  for (let i = 0; i < compoundCount; i++) {
    const descriptor = Object.getOwnPropertyDescriptor(compound, String(i));
    if (!descriptor?.enumerable || !hasOwn(descriptor, "value")) {
      throw new TypeError("Compound variants require dense data entries.");
    }
    const { when, style } = styleRecord(compound[i], "Compound variant");
    validateSelection(when, "Compound condition");
    const names = Object.keys(when);
    if (names.length === 0) throw new TypeError("Compound condition cannot be empty.");
    const indices = new Uint32Array(names.length);
    const values = new Array(names.length);
    for (let i = 0; i < names.length; i++) {
      const index = axisIndices[names[i]];
      const value = when[names[i]];
      checkValue(axes[index], value);
      indices[i] = index;
      values[i] = value;
    }
    compounds.push({ indices, values, layer: compileStyleLayer(style) });
  }

  // A null output selects layers without merging them into a synthetic style.
  // Intermediate resets and guard checks must survive until actual node application.
  function applyVariants(out, selection, collected = null) {
    const selected = compounds.length ? new Array(axes.length) : null;
    for (let i = 0; i < axes.length; i++) {
      const axis = axes[i];
      const authored = hasOwn(selection, axis.name) ? selection[axis.name] : undefined;
      const value = authored === undefined ? axis.fallback : authored;
      if (selected) selected[i] = value;
      if (value === undefined) continue;
      checkValue(axis, value);
      const layer = axis.options[value];
      if (collected) collected.push(layer);
      if (out !== null) overlayCompiledStyle(out, layer);
    }
    for (const entry of compounds) {
      let matches = true;
      for (let i = 0; i < entry.indices.length; i++) {
        if (selected[entry.indices[i]] !== entry.values[i]) { matches = false; break; }
      }
      if (matches) {
        if (collected) collected.push(entry.layer);
        if (out !== null) overlayCompiledStyle(out, entry.layer);
      }
    }
    return out;
  }

  const defaultLayers = [];
  const defaultLayer = Object.freeze(applyVariants({}, EMPTY_STYLE_LAYER, defaultLayers));
  // Conflict groups can discard earlier fields. Grid validation also depends on
  // the preceding base/theme state: a later layer must not hide an invalid
  // intermediate coordinate/span or template combination. Preserve their order.
  const orderedDefaults = defaultLayers.some(layer => layer.boxShadow !== undefined ||
    layer.fontSize !== undefined || layer.fontScale !== undefined ||
    layer.ellipsis !== undefined || layer.textOverflow !== undefined ||
    Object.keys(layer).some(key => GRID_STYLE_KEYS.has(key))) ? defaultLayers : null;
  function resolveStyle(selection = EMPTY_STYLE_LAYER, layers = EMPTY_STYLE_LAYER) {
    if (selection !== EMPTY_STYLE_LAYER) validateSelection(selection, "Variant selection");
    styleRecord(layers, "Style layers");
    const out = { ...baseLayer };
    const theme = layers.theme;
    if (theme !== undefined) applyStyleLayer(out, theme);
    if (selection === EMPTY_STYLE_LAYER) {
      if (orderedDefaults) {
        for (const layer of orderedDefaults) overlayCompiledStyle(out, layer);
      } else overlayCompiledStyle(out, defaultLayer);
    } else applyVariants(out, selection);
    const override = layers.override;
    if (override !== undefined) applyStyleLayer(out, override);
    return out;
  }

  /**
   * Captures the selected operations in precedence order for repeated application.
   * Apply to the original normalized node, not an earlier selection's result.
   * Invalid individual layers or selection values fail here; combined constraints
   * and component guards are evaluated against the actual node during application.
   * @param {object} [selection] - Variant values; omitted axes use recipe defaults.
   * @param {object} [layers] - Explicit theme and override style layers.
   * @returns {function} Root-preserving modifier; a selection with no effective layers is an identity operation.
   */
  resolveStyle.modifier = (selection = EMPTY_STYLE_LAYER, layers = EMPTY_STYLE_LAYER) => {
    if (selection !== EMPTY_STYLE_LAYER) validateSelection(selection, "Variant selection");
    styleRecord(layers, "Style layers");
    const ordered = [baseLayer, compileStyleLayer(layers.theme)];
    if (selection === EMPTY_STYLE_LAYER) {
      for (const layer of defaultLayers) ordered.push(layer);
    } else applyVariants(null, selection, ordered);
    ordered.push(compileStyleLayer(layers.override));
    const modifiers = [];
    for (const layer of ordered) {
      if (Object.keys(layer).length !== 0) modifiers.push(defineCompiledStyleModifier(layer));
    }
    return modifiers.length === 0 ? node => node : node => ui.modify(node, ...modifiers);
  };
  return resolveStyle;
}

/** Compiles a single sparse overlay using the same normalized layer ingress as recipes. */
function defineStyleModifier(style) {
  return defineCompiledStyleModifier(compileStyleLayer(style));
}

/**
 * Creates a root-preserving modifier from an already canonical, top-level frozen style layer.
 * Registered layers can be coalesced by the shared modifier pipeline, which still
 * validates structural style guards after each layer. The caller must not mutate the layer.
 * @param {object} layer - Compiled style layer, not a raw authoring record.
 * @returns {function} Modifier that retains component provenance and leaves input styles intact.
 */
function defineCompiledStyleModifier(layer) {
  const empty = Object.keys(layer).length === 0;
  if (empty) return node => node;
  const modifier = node => {
    const result = {
      ...node,
      style: overlayCompiledStyle(overlayStyleLayer({}, node.style), layer),
    };
    if (COMPONENT_ROOTS.has(node)) COMPONENT_ROOTS.add(result);
    const guard = COMPONENT_GUARDS.get(node);
    if (guard !== undefined) {
      // Direct invocation is supported as well as ui.modify/component modifiers.
      if (guard.validateStyle !== undefined) guard.validateStyle(result, guard.expected);
      COMPONENT_GUARDS.set(result, guard);
    }
    return result;
  };
  STYLE_MODIFIER_LAYERS.set(modifier, layer);
  return modifier;
}

const COMPONENT_KEY_PREFIX = "@component:";
const COMPONENTS = new WeakMap();
// Authoring provenance only; none of these tables owns mounted state or serializes to the native graph.
const COMPONENT_ROOTS = new WeakSet();
const COMPONENT_CONTENT = new WeakSet();
const COMPONENT_GUARDS = new WeakMap();

/** @internal Attach a library-owned authoring invariant to a normalized root, not a native capability.
 * validateStyle is an optional structural-style-only check, including the compiled fast path.
 * Guards without it retain their existing props/events/children-only validation path.
 */
export function guardComponentRoot(node, validate, expected, validateStyle = undefined) {
  COMPONENT_GUARDS.set(node, { validate, expected, validateStyle });
  return node;
}

/** @internal Adds an invariant to a returned kit root without discarding its existing guard. */
export function extendComponentRootGuard(node, validate, expected) {
  const prior = COMPONENT_GUARDS.get(node);
  if (prior === undefined) return guardComponentRoot(node, validate, expected);
  return guardComponentRoot(node, (root, state) => {
    state.prior.validate(root, state.prior.expected);
    validate(root, state.expected);
  }, { prior, expected }, prior.validateStyle === undefined ? undefined
    : (root, state) => state.prior.validateStyle(root, state.prior.expected));
}
const EMPTY_COMPONENT_CONTENT = Object.freeze([]);
const EMPTY_COMPONENT_SLOTS = Object.freeze(Object.create(null));
COMPONENT_CONTENT.add(EMPTY_COMPONENT_CONTENT);

function componentContent(value) {
  if (value == null) return EMPTY_COMPONENT_CONTENT;
  if (COMPONENT_CONTENT.has(value)) {
    validateComponentSiblingKeys(value);
    return value;
  }
  const children = normalizeChildren(value);
  if (!children.length) return EMPTY_COMPONENT_CONTENT;
  Object.freeze(children);
  COMPONENT_CONTENT.add(children);
  return children;
}

function defineComponent(id, defaults, render) {
  if (typeof id !== "string" || !id.trim() || !isPlainObject(defaults) || typeof render !== "function") {
    throw new TypeError("ui.component expects a nonblank ID, defaults object and render function.");
  }
  const fallback = Object.freeze({ ...defaults });
  const prefix = COMPONENT_KEY_PREFIX + id.length + ":" + id + ":";
  const definition = {
    prefix,
    emptyKey: prefix + "0::",
    defaults: fallback,
    defaultKeys: Object.keys(fallback),
    render,
  };
  const component = function component(init = null) {
    if (init !== null && !isPlainObject(init)) {
      throw new TypeError("Component props must be an object.");
    }
    return composeComponent(definition, { ...init });
  };
  COMPONENTS.set(component, definition);
  return component;
}

function baseComponentKey(definition, localKey) {
  if (typeof localKey !== "string") throw new TypeError("Component key must be a string.");
  return localKey.length === 0
    ? definition.emptyKey : definition.prefix + localKey.length + ":" + localKey + ":";
}

/** @internal Exact authored base key for a component with a direct native root.
 * A component returning another component may append further key segments. */
export function componentBaseKey(component, localKey = "") {
  const definition = COMPONENTS.get(component);
  if (definition === undefined) throw new TypeError("Unknown semantic component.");
  return baseComponentKey(definition, localKey);
}

function composeComponent(definition, props) {
  for (const name of definition.defaultKeys) {
    if (props[name] === undefined) props[name] = definition.defaults[name];
  }
  const localKey = props.key ?? "";
  const key = baseComponentKey(definition, localKey);
  const children = componentContent(props.children);
  let slots = EMPTY_COMPONENT_SLOTS;
  const authoredSlots = props.slots;
  if (authoredSlots != null) {
    if (!isPlainObject(authoredSlots)) throw new TypeError("Component slots must be an object.");
    const names = Object.keys(authoredSlots);
    if (names.length) {
      slots = Object.create(null);
      for (const name of names) slots[name] = componentContent(authoredSlots[name]);
      Object.freeze(slots);
    }
  }
  // Expose the same normalized, immutable content in props as in scope so a
  // component forwarding its props cannot reintroduce raw iterables or keys.
  if (Object.prototype.hasOwnProperty.call(props, "children")) props.children = children;
  if (Object.prototype.hasOwnProperty.call(props, "slots")) props.slots = slots;
  let node = definition.render(props, { key, localKey, children, slots });
  assertComponentRoot(node);
  validateComponentSiblingKeys(node.children, node);
  // A native root authored with scope.key is not a nested semantic component.
  // A returned component can have that same key and still needs its own segment.
  const nested = (node.key !== key || COMPONENT_ROOTS.has(node)) &&
    componentKeyOuterEnd(node.key) >= 0;
  const rootKey = nested ? key + node.key : key;
  if (node.key !== rootKey) {
    const guard = COMPONENT_GUARDS.get(node);
    node = { ...node, key: rootKey };
    if (guard !== undefined) COMPONENT_GUARDS.set(node, guard);
  }
  if (props.modifiers != null) node = applyModifiers(node, props.modifiers);
  COMPONENT_ROOTS.add(node);
  return node;
}

function applyModifiers(node, modifiers) {
  if (!Array.isArray(modifiers)) throw new TypeError("Modifiers must be an array.");
  const rootType = node.type, rootKey = node.key;
  const componentRoot = COMPONENT_ROOTS.has(node);
  const guard = COMPONENT_GUARDS.get(node);
  let ownedStyle = null;
  for (const modifier of modifiers) {
    if (typeof modifier !== "function") throw new TypeError("Modifiers must be functions.");
    const layer = STYLE_MODIFIER_LAYERS.get(modifier);
    if (layer !== undefined && ownedStyle !== null) {
      overlayCompiledStyle(ownedStyle, layer);
      // The first compiled layer was validated by its modifier; coalesced layers
      // mutate only the private style and must independently preserve the invariant.
      if (guard?.validateStyle !== undefined) guard.validateStyle(node, guard.expected);
    } else {
      // Only a private result of a built-in style modifier may be updated in place.
      // Any other modifier can retain or expose its input and ends the run.
      node = modifier(node);
      ownedStyle = layer !== undefined && Object.getPrototypeOf(node.style) === Object.prototype
        ? node.style : null;
    }
    assertComponentRoot(node);
    if (node.type !== rootType || node.key !== rootKey) {
      throw new TypeError("A modifier must preserve root type and identity.");
    }
    // Compiled style layers cannot change props, events or children. Their optional
    // style check has already run, without rewalking owned children.
    if (guard !== undefined && layer === undefined) guard.validate(node, guard.expected);
    if (guard !== undefined) COMPONENT_GUARDS.set(node, guard);
  }
  if (modifiers.length) validateComponentSiblingKeys(node.children, node);
  if (componentRoot) COMPONENT_ROOTS.add(node);
  return node;
}

function assertComponentRoot(node) {
  if (!isPlainObject(node) || !UI_NODE_TYPES.has(node.type) ||
      typeof node.key !== "string" || !Array.isArray(node.children) ||
      !isPlainObject(node.style) || !isPlainObject(node.props) ||
      !isPlainObject(node.events) || !isPlainObject(node.meta)) {
    throw new TypeError("Semantic components must return one normalized UI node.");
  }
}

// Lengths count UTF-16 code units; the type segment must be nonblank.
const COMPONENT_ID_SPACE = /\s/u;

function componentSegmentEnd(key, start, nonblank) {
  let length = 0, cursor = start;
  while (cursor < key.length) {
    const digit = key.charCodeAt(cursor) - 48;
    if (digit < 0 || digit > 9) break;
    if (cursor > start && key.charCodeAt(start) === 48) return -1;
    length = length * 10 + digit;
    if (length > key.length) return -1;
    cursor++;
  }
  if (cursor === start || key[cursor] !== ":") return -1;
  const end = cursor + 1 + length;
  if (key[end] !== ":") return -1;
  if (nonblank) {
    let content = cursor + 1;
    while (content < end && COMPONENT_ID_SPACE.test(key[content])) content++;
    if (content === end) return -1;
  }
  return end + 1;
}

// A semantic key is a complete chain, not an arbitrary string with a reserved prefix.
function componentKeyOuterEnd(key) {
  let start = 0, outerEnd = -1;
  while (key.startsWith(COMPONENT_KEY_PREFIX, start)) {
    const typeEnd = componentSegmentEnd(key, start + COMPONENT_KEY_PREFIX.length, true);
    if (typeEnd < 0) return -1;
    const end = componentSegmentEnd(key, typeEnd, false);
    if (end < 0) return -1;
    if (outerEnd < 0) outerEnd = end;
    if (end === key.length) return outerEnd;
    start = end;
  }
  return -1;
}

/** @internal Tests a returned root's retained semantic chain, not descendants or key text. */
export function hasNestedComponentType(node, outerKey, type) {
  const key = node?.key;
  if (typeof key !== "string" ||
      (key === outerKey && !COMPONENT_ROOTS.has(node)) ||
      componentKeyOuterEnd(key) < 0) return false;
  const prefix = COMPONENT_KEY_PREFIX + type.length + ":" + type + ":";
  for (let start = 0; start < key.length;) {
    if (key.startsWith(prefix, start)) return true;
    const typeEnd = componentSegmentEnd(key, start + COMPONENT_KEY_PREFIX.length, true);
    start = componentSegmentEnd(key, typeEnd, false);
  }
  return false;
}

function validateComponentSiblingKeys(children, owner = null) {
  if (owner === null && children.length < 2) return;
  let firstKey, keys;
  for (const child of children) {
    if (owner !== null && (child === owner || !isPlainObject(child))) {
      throw new TypeError("Semantic component children must be node objects without direct self references.");
    }
    const key = child?.key;
    if (typeof key !== "string" || !key.startsWith(COMPONENT_KEY_PREFIX)) continue;
    const end = componentKeyOuterEnd(key);
    if (end < 0) continue;
    const identity = end === key.length ? key : key.slice(0, end);
    if (firstKey === undefined) {
      firstKey = identity;
      continue;
    }
    if (!keys) keys = new Set([firstKey]);
    if (keys.has(identity)) throw new TypeError("Duplicate semantic component sibling key: " + identity);
    keys.add(identity);
  }
}

function withChildren(init, children) {
  const source = init && typeof init === "object" && !Array.isArray(init) ? init : {};
  if (!children || children.length === 0) return source;
  return { ...source, children };
}

// Bound authoring-container recursion separately from the native packet depth limit.
const MAX_CHILD_NESTING = 256;

function appendIterableChildren(out, source, iterable, parent, ancestors) {
  // Flat lists need no ancestor collection. A nested branch owns its active path.
  const path = parent === undefined ? undefined : ancestors ?? new Set([parent]);
  if (path !== undefined) {
    if (path.size >= MAX_CHILD_NESTING) throw new RangeError("UI children nesting limit exceeded.");
    path.add(source);
  }
  try {
    for (const nested of iterable) appendChildren(out, nested, source, path);
  } finally {
    if (path !== undefined) path.delete(source);
  }
}

function appendChildren(out, child, parent, ancestors) {
  if (child === null || child === undefined || typeof child === "boolean") return;
  if (typeof child === "string" || typeof child === "number") {
    out.push(normalize("text", { text: String(child) }));
    return;
  }
  if (child === parent || ancestors?.has(child)) throw new TypeError("Cyclic UI children iterable.");
  if (Array.isArray(child)) {
    if (COMPONENT_CONTENT.has(child)) {
      for (let i = 0; i < child.length; i++) out.push(child[i]);
    } else {
      appendIterableChildren(out, child, child, parent, ancestors);
    }
    return;
  }
  const iterator = child[Symbol.iterator];
  if (typeof iterator === "function") {
    // Preserve IteratorClose and read the authored iterator method only once.
    appendIterableChildren(out, child, { [Symbol.iterator]: () => Reflect.apply(iterator, child, []) }, parent, ancestors);
    return;
  }
  if (typeof child !== "object") throw new TypeError("UI children must be nodes, text, numbers or iterables.");
  out.push(child);
}

function normalizeChildren(value) {
  if (Array.isArray(value) && !COMPONENT_CONTENT.has(value)) {
    const out = [];
    let flat = true;
    for (let i = 0; i < value.length; i++) {
      const child = value[i];
      if (child === null || child === undefined || typeof child === "boolean") continue;
      if (typeof child !== "object") { flat = false; break; }
      if (Array.isArray(child) || typeof child[Symbol.iterator] === "function") { flat = false; break; }
      out.push(child);
    }
    if (flat) {
      validateComponentSiblingKeys(out);
      return out;
    }
  }
  const out = [];
  appendChildren(out, value);
  validateComponentSiblingKeys(out);
  return out;
}

// A mixed text element must preserve each primitive child, without restarting its iterator.
function lowerTextChildren(value, textOnly = false) {
  if (typeof value === "string" || typeof value === "number") return String(value);
  if (!Array.isArray(value)) return undefined;
  if (COMPONENT_CONTENT.has(value)) return value.length ? (textOnly ? undefined : normalizeChildren(value)) : "";
  let first, second, parts, nodes;
  for (const child of value) {
    if (nodes !== undefined) {
      appendChildren(nodes, child, value);
    } else if (child === null || child === undefined || typeof child === "boolean") {
      continue;
    } else if (typeof child === "string" || typeof child === "number") {
      const text = String(child);
      if (first === undefined) first = text;
      else if (textOnly) first += text;
      else if (second === undefined) second = text;
      else if (parts === undefined) parts = [first, second, text];
      else parts.push(text);
    } else {
      if (textOnly) return undefined;
      nodes = [];
      if (parts !== undefined) {
        for (const text of parts) appendChildren(nodes, text);
        parts = undefined;
      } else if (first !== undefined) {
        appendChildren(nodes, first);
        if (second !== undefined) appendChildren(nodes, second);
      }
      appendChildren(nodes, child, value);
    }
  }
  if (nodes === undefined) {
    if (parts !== undefined) return parts.join("");
    return second === undefined ? first ?? "" : first + second;
  }
  validateComponentSiblingKeys(nodes);
  return nodes;
}

function createElement(type, init, childArgs) {
  const props = init && typeof init === "object" && !Array.isArray(init) ? { ...init } : {};
  const children = childArgs && childArgs.length > 0 ? childArgs : props.children;

  if (type === UI_FRAGMENT) {
    return normalizeChildren(children);
  }
  if (typeof type === "function") {
    const definition = COMPONENTS.get(type);
    if (definition) {
      if (children !== undefined) props.children = children;
      return composeComponent(definition, props);
    }
    props.children = normalizeChildren(children);
    return type(props);
  }
  if (typeof type !== "string" || type.length === 0) {
    throw new TypeError("ui.createElement(type, ...) expects a UI node type string, ui.Fragment, or component function.");
  }

  if (type === "text" && props.text === undefined) {
    const lowered = lowerTextChildren(children);
    if (typeof lowered === "string") {
      props.text = lowered;
      return normalize(type, props, []);
    }
    if (lowered !== undefined) return normalize(type, props, lowered);
  }
  props.children = children;
  return normalize(type, props);
}
