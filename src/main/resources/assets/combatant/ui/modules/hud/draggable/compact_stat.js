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

function withAlpha(hex, amount) {
  const src = c(hex, "#00000000");
  if (!src.startsWith("#") || src.length !== 9) return src;
  const raw = Number.parseInt(src.slice(1), 16);
  const nextA = Math.max(0, Math.min(255, Math.round(255 * amount)));
  return "#" + (((nextA << 24) | (raw & 0x00ffffff)) >>> 0).toString(16).padStart(8, "0").toUpperCase();
}

const alpha01 = ui.color.opacity;

function font(family, size) {
  const name = c(family, "Onest-medium");
  return cls(`font-${name}`, `font-size-${s(n(size, 18))}`);
}

function textNode(key, text, x, y, w, h, family, fontSize, color, extra, props = {}) {
  return ui.text({
    key,
    text: text || "",
    color: c(color, "#FFFFFFFF"),
    class: cls(abs(x, y, w, h), font(family, fontSize), `text-${c(color, "#FFFFFFFF")}`, extra),
    ...props,
  });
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
  return [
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
    ...((!p.materialMode || p.materialMode === "voronoi") ? [ui.shape({
      key: "top-glint",
      shape: "rounded-gradient",
      class: abs(1, 1, Math.max(0, w - 2), Math.max(1, h * 0.42)),
      radius: Math.max(0, r - 1),
      softness: 0.8,
      startColor: alpha("#FFFFFFFF", 0.065 * paintAlpha),
      endColor: alpha("#FFFFFFFF", 0),
      angle: 90,
    })] : []),
  ].filter(Boolean);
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
  const h = Math.max(8, n(p.height, 20));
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
    class: abs(0, 0, n(p.width, 52), n(p.height, 20)),
    children,
  });
}

function coordinatesRow(p) {
  const x = n(p.valueX, 0);
  const y = n(p.valueY, 4);
  const h = Math.max(8, n(p.height, 20) - y);
  const fontSize = n(p.valueFontSize, 18 * n(p.scale, 1));
  const gap = Math.max(2, n(p.scale, 1) * 3.2);
  const pairGap = Math.max(1, n(p.scale, 1) * 1.6);
  const labelColor = c(p.labelColor, c(p.unitColor, "#99FFFFFF"));
  const valueColor = c(p.valueColor, "#FFFFFFFF");
  const children = [
    ui.text({ key: "x:l", text: "x", color: labelColor, class: cls(font("Onest-medium", fontSize), "font-role-label", `text-${labelColor}`) }),
    ui.text({ key: "x:v", text: p.xText || "0", color: valueColor, class: cls(`ml-${s(pairGap)}`, font("Onest", fontSize), "font-role-technical", `text-${valueColor}`) }),
    ui.text({ key: "y:l", text: "y", color: labelColor, class: cls(`ml-${s(gap)}`, font("Onest-medium", fontSize), "font-role-label", `text-${labelColor}`) }),
    ui.text({ key: "y:v", text: p.yText || "0", color: valueColor, class: cls(`ml-${s(pairGap)}`, font("Onest", fontSize), "font-role-technical", `text-${valueColor}`) }),
    ui.text({ key: "z:l", text: "z", color: labelColor, class: cls(`ml-${s(gap)}`, font("Onest-medium", fontSize), "font-role-label", `text-${labelColor}`) }),
    ui.text({ key: "z:v", text: p.zText || "0", color: valueColor, class: cls(`ml-${s(pairGap)}`, font("Onest", fontSize), "font-role-technical", `text-${valueColor}`) }),
  ];
  if (p.showNether === true && p.netherText) {
    children.push(ui.text({
      key: "nether",
      text: p.netherText,
      color: c(p.extraColor, "#77FFFFFF"),
      class: cls(`ml-${s(gap)}`, font("Onest", fontSize), "font-role-technical", `text-${c(p.extraColor, "#77FFFFFF")}`),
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
  const progress = Math.max(0, Math.min(1, n(p.digitProgress, 1)));
  const offset = n(p.digitOffset, 8) * (1 - progress);
  const valueX = n(p.valueX, 0);
  const valueY = n(p.valueY, 4);
  const valueW = n(p.valueW, 0);
  const currentY = -offset + 2;
  const previousY = n(p.digitOffset, 8) * progress + 2;
  const children = [
    ui.stack({
      key: "digit:clip",
      class: abs(valueX, valueY - 2, valueW, Math.max(8, n(p.height, 20)), "clip overflow-hidden"),
      children: [
        textNode("digit:prev", p.previousValue || "", 0, 0, valueW, Math.max(8, n(p.height, 20)), p.valueFont, n(p.valueFontSize, 18), alpha(c(p.valueColor, "#FFFFFFFF"), 1 - progress), "", { textOffsetY: previousY }),
        textNode("digit:current", p.valueText || "", 0, 0, valueW, Math.max(8, n(p.height, 20)), p.valueFont, n(p.valueFontSize, 18), alpha(c(p.valueColor, "#FFFFFFFF"), progress), "", { textOffsetY: currentY }),
      ],
    }),
  ];
  if (p.unitVisible === true) {
    children.push(textNode("unit", p.unitText || "", n(p.unitX, 0), n(p.unitY, valueY), n(p.unitW, 0), Math.max(8, n(p.height, 20)), p.unitFont, n(p.unitFontSize, n(p.valueFontSize, 18)), c(p.unitColor, "#99FFFFFF")));
  }
  if (p.extraVisible === true) {
    children.push(textNode("extra", p.extraText || "", n(p.extraX, 0), n(p.extraY, valueY), n(p.extraW, 0), Math.max(8, n(p.height, 20)), p.extraFont, n(p.extraFontSize, n(p.valueFontSize, 18)), c(p.extraColor, "#77FFFFFF")));
  }
  return ui.stack({
    key: "digit:layer",
    class: abs(0, 0, n(p.width, 52), n(p.height, 20)),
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
  const nodes = [];
  nodes.push(...shell(view));
  const ic = icon(view);
  const div = divider(view);
  if (ic) nodes.push(ic);
  if (div) nodes.push(div);
  nodes.push(p.id === "xyz" ? coordinatesRow(view) : digitLayer(view));

  return ui.root({
    key: `compact-stat:${p.id || "unknown"}`,
    class: cls(
      `w-${s(visualW)}`,
      `h-${s(h)}`,
      `rounded-${s(n(p.radius, 5))}`,
      p.shadowControlled === true ? "" : "shadow-compact",
      blur ? "blur" : "",
      blur ? `blur-alpha-${s(n(p.blurAlpha, 0.45))}` : ""
    ),
    children: [
      ui.stack({
        key: "clip",
        class: abs(0, 0, visualW, h, `rounded-${s(n(p.radius, 5))}`),
        children: nodes,
      }),
    ],
  });
}

export function render(ctx) {
  return buildTemplate(ctx);
}
