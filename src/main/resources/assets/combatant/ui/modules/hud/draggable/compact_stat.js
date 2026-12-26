/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

const n = ui.num;
const c = ui.str;
const s = ui.fmt;
const cls = ui.cls;
const abs = ui.abs;

const alpha = ui.color.alpha;
const alpha01 = ui.color.opacity;

const HEX_BYTES = Array.from({ length: 256 }, (_, i) => i.toString(16).padStart(2, "0").toUpperCase());
const ARGB_CACHE = new Map();
const FONT_CACHE = new Map();

function parseArgb(src) {
  const cached = ARGB_CACHE.get(src);
  if (cached !== undefined) return cached;
  const parsed = Number.parseInt(src.slice(1), 16);
  const raw = Number.isFinite(parsed) ? parsed : 0;
  if (ARGB_CACHE.size < 1024) ARGB_CACHE.set(src, raw);
  return raw;
}

function withAlpha(hex, amount) {
  const src = c(hex, "#00000000");
  if (!src.startsWith("#") || src.length !== 9) return src;
  const raw = parseArgb(src);
  const nextA = Math.max(0, Math.min(255, Math.round(255 * amount)));
  return "#" + HEX_BYTES[nextA & 255] + HEX_BYTES[(raw >>> 16) & 255] +
    HEX_BYTES[(raw >>> 8) & 255] + HEX_BYTES[raw & 255];
}

function font(family, size) {
  const name = c(family, "Onest-medium");
  const resolved = n(size, 18);
  const key = name + "\u0000" + resolved;
  const cached = FONT_CACHE.get(key);
  if (cached !== undefined) return cached;
  const value = cls(`font-${name}`, `font-size-${s(resolved)}`);
  if (FONT_CACHE.size < 512) FONT_CACHE.set(key, value);
  return value;
}

function textNode(key, text, x, y, w, h, family, fontSize, color, extra, props) {
  const textColor = c(color, "#FFFFFFFF");
  const node = {
    key,
    text: text || "",
    color: textColor,
    class: cls(abs(x, y, w, h), font(family, fontSize), `text-${textColor}`, extra),
  };
  if (props) {
    for (const propKey in props) {
      if (Object.prototype.hasOwnProperty.call(props, propKey)) node[propKey] = props[propKey];
    }
  }
  return ui.text(node);
}

function visualWidth(p, width) {
  if (p.id === "xyz" && p.showNether === true) return Math.max(1, width - 4.0 * n(p.scale, 1));
  return width;
}

function shell(p) {
  const w = n(p.width, 52);
  const h = n(p.height, 20);
  const r = n(p.radius, 5);
  const strokeW = Math.max(0.45, n(p.strokeWidth, 0.55));
  const softness = n(p.softness, 1);
  const bg1 = c(p.bgPrimary, "#E522242C");
  const bg2 = c(p.bgSecondary, "#E50E1015");
  const stroke = c(p.stroke, "#665A5A5A");
  const paintAlpha = Math.max(alpha01(bg1), alpha01(bg2));
  const hasStrokeControl = p.strokeControlled === true;
  const strokeEnabled = hasStrokeControl ? p.strokeEnabled === true : true;
  const configuredStrokeAlpha = Math.max(0, Math.min(1, n(p.strokeAlpha, 1)));
  const strokeAlpha = strokeEnabled
    ? (hasStrokeControl ? configuredStrokeAlpha : Math.max(alpha01(stroke), paintAlpha))
    : 0;
  const useStrokeGradient = hasStrokeControl && p.strokeGradient === true;
  const strokeStart = hasStrokeControl
    ? c(useStrokeGradient ? p.strokeStartColor : stroke, stroke)
    : "#FFFFFFFF";
  const strokeEnd = hasStrokeControl
    ? c(useStrokeGradient ? p.strokeEndColor : stroke, stroke)
    : stroke;
  const nodes = [
    ui.shape({
      key: "fill",
      shape: "rounded-gradient",
      materialMode: c(p.materialMode, ""),
      materialThemeSync: true,
      class: abs(0, 0, w, h),
      radius: r,
      softness,
      startColor: bg1,
      endColor: bg2,
      angle: 92,
      stroke: hasStrokeControl ? withAlpha(stroke, strokeAlpha) : alpha(stroke, strokeAlpha),
      strokeWidth: strokeW,
      strokeStartColor: hasStrokeControl ? withAlpha(strokeStart, strokeAlpha) : alpha(strokeStart, 0.16 * strokeAlpha),
      strokeEndColor: hasStrokeControl ? withAlpha(strokeEnd, strokeAlpha) : alpha(strokeEnd, strokeAlpha),
      strokeAngle: 90,
    }),
  ];
  if (!p.materialMode || p.materialMode === "voronoi") {
    nodes.push(ui.shape({
      key: "top-glint",
      shape: "rounded-gradient",
      class: abs(1, 1, Math.max(0, w - 2), Math.max(1, h * 0.42)),
      radius: Math.max(0, r - 1),
      softness: 0.8,
      startColor: alpha("#FFFFFFFF", 0.065 * paintAlpha),
      endColor: "#00FFFFFF",
      angle: 90,
    }));
  }
  return nodes;
}

function icon(p) {
  if (p.iconVisible !== true) return null;
  const w = n(p.iconW, 12);
  const h = n(p.iconH, w);
  const x = n(p.iconX, 0);
  const y = n(p.iconY, 0);
  const color = c(p.iconColor, "#FFFFFFFF");
  if (p.iconKind === "glyph") {
    return textNode("icon:glyph", p.iconGlyph || "", x, y, w, h, p.iconFont || "WeatherIcons", n(p.iconFontSize, 18), color, "text-align-center");
  }
  return ui.image({
    key: "icon:texture",
    assetType: "texture",
    asset: p.iconId || "",
    class: abs(x, y, w, h, `rounded-${s(Math.min(w, h) * 0.22)}`),
    tint: color,
    fit: "contain",
    mask: true,
  });
}

function divider(p) {
  if (p.dividerVisible !== true) return null;
  const h = n(p.dividerH, 0);
  const w = n(p.dividerW, 0);
  return ui.shape({
    key: "divider",
    shape: "rounded",
    class: abs(n(p.dividerX, 0), n(p.dividerY, 0), w, h),
    radius: Math.max(0.5, w * 0.5),
    softness: 0.65,
    fill: c(p.dividerColor, "#44FFFFFF"),
  });
}

function compactTextRow(p) {
  const children = [];
  const rawH = n(p.height, 20);
  const h = Math.max(8, rawH);
  if (p.valueVisible === true) {
    children.push(textNode("value", p.valueText || "", n(p.valueX, 0), n(p.valueY, 4), n(p.valueW, 0), h, p.valueFont, n(p.valueFontSize, 18), c(p.valueColor, "#FFFFFFFF")));
  }
  if (p.unitVisible === true) {
    children.push(textNode("unit", p.unitText || "", n(p.unitX, 0), n(p.unitY, 4), n(p.unitW, 0), h, p.unitFont, n(p.unitFontSize, n(p.valueFontSize, 18)), c(p.unitColor, "#99FFFFFF")));
  }
  if (p.extraVisible === true) {
    children.push(textNode("extra", p.extraText || "", n(p.extraX, 0), n(p.extraY, 4), n(p.extraW, 0), h, p.extraFont, n(p.extraFontSize, n(p.valueFontSize, 18)), c(p.extraColor, "#77FFFFFF")));
  }
  return ui.stack({
    key: "text:layer",
    class: abs(0, 0, n(p.width, 52), rawH),
    children,
  });
}

function coordinatesRow(p) {
  const x = n(p.valueX, 0);
  const y = n(p.valueY, 4);
  const h = Math.max(8, n(p.height, 20) - y);
  const scale = n(p.scale, 1);
  const fontSize = n(p.valueFontSize, 18 * scale);
  const gap = Math.max(2, scale * 3.2);
  const pairGap = Math.max(1, scale * 1.6);
  const labelColor = c(p.labelColor, c(p.unitColor, "#99FFFFFF"));
  const valueColor = c(p.valueColor, "#FFFFFFFF");
  const extraColor = c(p.extraColor, "#77FFFFFF");
  const labelFont = font("Onest-medium", fontSize);
  const technicalFont = font("Onest", fontSize);
  const children = [
    ui.text({ key: "x:l", text: "x", color: labelColor, class: cls(labelFont, "font-role-label", `text-${labelColor}`) }),
    ui.text({ key: "x:v", text: p.xText || "0", color: valueColor, class: cls(`ml-${s(pairGap)}`, technicalFont, "font-role-technical", `text-${valueColor}`) }),
    ui.text({ key: "y:l", text: "y", color: labelColor, class: cls(`ml-${s(gap)}`, labelFont, "font-role-label", `text-${labelColor}`) }),
    ui.text({ key: "y:v", text: p.yText || "0", color: valueColor, class: cls(`ml-${s(pairGap)}`, technicalFont, "font-role-technical", `text-${valueColor}`) }),
    ui.text({ key: "z:l", text: "z", color: labelColor, class: cls(`ml-${s(gap)}`, labelFont, "font-role-label", `text-${labelColor}`) }),
    ui.text({ key: "z:v", text: p.zText || "0", color: valueColor, class: cls(`ml-${s(pairGap)}`, technicalFont, "font-role-technical", `text-${valueColor}`) }),
  ];
  if (p.showNether === true && p.netherText) {
    children.push(ui.text({
      key: "nether",
      text: p.netherText,
      color: extraColor,
      class: cls(`ml-${s(gap)}`, technicalFont, "font-role-technical", `text-${extraColor}`),
    }));
  }
  return ui.row({
    key: "coords:row",
    class: cls(abs(x, y, Math.max(0, n(p.width, 92) - x - 4), h), "align-center"),
    children,
  });
}

function digitLayer(p) {
  if (p.digitAnimation !== true) return compactTextRow(p);
  const rawH = n(p.height, 20);
  const h = Math.max(8, rawH);
  const progress = Math.max(0, Math.min(1, n(p.digitProgress, 1)));
  const digitOffset = n(p.digitOffset, 8);
  const offset = digitOffset * (1 - progress);
  const valueX = n(p.valueX, 0);
  const valueY = n(p.valueY, 4);
  const valueW = n(p.valueW, 0);
  const currentY = -offset + 2;
  const previousY = digitOffset * progress + 2;
  const baseColor = c(p.valueColor, "#FFFFFFFF");
  const fontSize = n(p.valueFontSize, 18);
  const children = [
    ui.stack({
      key: "digit:clip",
      class: abs(valueX, valueY - 2, valueW, h, "clip overflow-hidden"),
      children: [
        textNode("digit:prev", p.previousValue || "", 0, 0, valueW, h, p.valueFont, fontSize, alpha(baseColor, 1 - progress), "", { textOffsetY: previousY }),
        textNode("digit:current", p.valueText || "", 0, 0, valueW, h, p.valueFont, fontSize, alpha(baseColor, progress), "", { textOffsetY: currentY }),
      ],
    }),
  ];
  if (p.unitVisible === true) {
    children.push(textNode("unit", p.unitText || "", n(p.unitX, 0), n(p.unitY, valueY), n(p.unitW, 0), h, p.unitFont, n(p.unitFontSize, n(p.valueFontSize, 18)), c(p.unitColor, "#99FFFFFF")));
  }
  if (p.extraVisible === true) {
    children.push(textNode("extra", p.extraText || "", n(p.extraX, 0), n(p.extraY, valueY), n(p.extraW, 0), h, p.extraFont, n(p.extraFontSize, n(p.valueFontSize, 18)), c(p.extraColor, "#77FFFFFF")));
  }
  return ui.stack({
    key: "digit:layer",
    class: abs(0, 0, n(p.width, 52), rawH),
    children,
  });
}

export function buildTemplate(ctx) {
  const p = ctx.props || {};
  const w = n(p.width, 52);
  const h = n(p.height, 20);
  const visualW = visualWidth(p, w);
  const view = visualW === w ? p : { ...p, width: visualW };
  const blur = p.backgroundEffect === "Blur";
  const nodes = shell(view);
  const ic = icon(view);
  if (ic) nodes.push(ic);
  const div = divider(view);
  if (div) nodes.push(div);
  nodes.push(p.id === "xyz" ? coordinatesRow(view) : digitLayer(view));

  const radius = n(p.radius, 5);
  return ui.root({
    key: `compact-stat:${p.id || "unknown"}`,
    class: cls(
      `w-${s(visualW)}`,
      `h-${s(h)}`,
      `rounded-${s(radius)}`,
      p.shadowControlled === true ? "" : "shadow-compact",
      blur ? "blur" : "",
      blur ? `blur-alpha-${s(n(p.blurAlpha, 0.45))}` : ""
    ),
    children: [
      ui.stack({
        key: "clip",
        class: abs(0, 0, visualW, h, `rounded-${s(radius)}`),
        children: nodes,
      }),
    ],
  });
}

export function render(ctx) {
  return buildTemplate(ctx);
}
