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
const prop = ui.prop;
const arr = ui.arr;
const color = ui.color.get;
const alpha = ui.color.alpha;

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

function formatArgb(argb) {
  return "#" + HEX_BYTES[(argb >>> 24) & 255] + HEX_BYTES[(argb >>> 16) & 255] +
    HEX_BYTES[(argb >>> 8) & 255] + HEX_BYTES[argb & 255];
}

function withAlpha(hex, amount) {
  const src = c(hex, "#00000000");
  if (!src.startsWith("#") || src.length !== 9) return src;
  const raw = parseArgb(src);
  const nextA = Math.max(0, Math.min(255, Math.round(255 * amount)));
  return formatArgb(((nextA << 24) | (raw & 0x00ffffff)) >>> 0);
}

const alpha01 = ui.color.opacity;

function font(family, size, type) {
  const key = family + "\u0000" + size + "\u0000" + (type || "");
  const cached = FONT_CACHE.get(key);
  if (cached !== undefined) return cached;
  const suffix = type ? `-${type}` : "";
  const value = cls(`font-${family}${suffix}`, `font-size-${s(size)}`);
  if (FONT_CACHE.size < 512) FONT_CACHE.set(key, value);
  return value;
}


export class HudPanelLayout {
  constructor(ctx) {
    this.ctx = ctx || {};
    this.p = this.ctx.props || {};
    this.pal = this.p.palette ?? {};
    this.v = this.p.variant ?? {};
    this._w = undefined;
    this._h = undefined;
    this._horizontal = null;
    this._paletteCache = Object.create(null);
    this._fontSizeBase = n(this.p.fontSize, 18);
    this._fsCache = Math.max(0.18, this._fontSizeBase) / 18;
    this._unified = c(this.p.layout, "Split Header") === "Unified Divider";
    this.base = {
      headerH: 15.5,
      bodyY: n(this.v.bodyY ?? 18.5, 18.5),
      radius: 4.0,
      stroke: 0.55,
      softness: 1.0,
      headerDividerH: 6.0,
      // One optical rail for headers and list rows.  The icon occupies a fixed
      // slot, the divider is centered after an equal visual gap, and text starts
      // from the same rail everywhere.  Do not reintroduce per-panel X magic.
      leftInsetX: 4.0,
      headerIconSlotW: 8.0,
      headerIconDividerGap: 3.0,
      headerDividerTitleGap: 2.75,
    };
  }

  fontSize(multiplier = 1) {
    const factor = n(multiplier, 1);
    return Math.max(0.18, this._fontSizeBase * factor);
  }

  // Legacy ratio used only by old width heuristics/classes. New text styles should use fontSize().
  fs() {
    return this._fsCache;
  }

  w() {
    if (this._w === undefined) this._w = n(this.p.width, this.ctx.width || 100);
    return this._w;
  }

  h() {
    if (this._h === undefined) this._h = n(this.p.height, this.ctx.height || 30);
    return this._h;
  }

  horizontalLayout() {
    if (this._horizontal !== null) return this._horizontal;
    const left = n(this.v.leftInsetX ?? this.base.leftInsetX, this.base.leftInsetX);
    const iconSlotW = n(this.v.headerIconSlotW ?? this.base.headerIconSlotW, this.base.headerIconSlotW);
    const iconDividerGap = n(
      this.v.headerIconDividerGap ?? this.base.headerIconDividerGap,
      this.base.headerIconDividerGap
    );
    const dividerTitleGap = n(
      this.v.headerDividerTitleGap ?? this.base.headerDividerTitleGap,
      this.base.headerDividerTitleGap
    );
    const dividerW = 0.5;
    const dividerCenterX = left + iconSlotW + iconDividerGap;
    const dividerX = dividerCenterX - dividerW * 0.5;
    const titleX = dividerCenterX + dividerW * 0.5 + dividerTitleGap;
    const contentInsetX = n(this.v.contentInsetX ?? this.base.leftInsetX, this.base.leftInsetX);
    this._horizontal = {
      left,
      iconSlotW,
      iconCenterX: left + iconSlotW * 0.5,
      dividerW,
      dividerCenterX,
      dividerX,
      titleX,
      contentInsetX,
    };
    return this._horizontal;
  }

  paletteColor(key, fallback) {
    const cacheKey = key + "\u0000" + fallback;
    const cache = this._paletteCache;
    const cached = cache[cacheKey];
    if (cached !== undefined) return cached;
    const value = color(this.pal, key, fallback);
    cache[cacheKey] = value;
    return value;
  }

  contentInsetX() {
    return this.horizontalLayout().contentInsetX;
  }

  panelShape(key, x, y, w, h, radii, colors, stroke, strokeW, extra) {
    const shape = {
      key,
      shape: "rounded-corners",
      materialMode: key === "header" || key === "body" || key === "plate" ? c(this.p.materialMode, "") : "",
      materialThemeSync: true,
      style: undefined,
      radiusTL: n(radii[0], 0),
      radiusTR: n(radii[1], 0),
      radiusBR: n(radii[2], 0),
      radiusBL: n(radii[3], 0),
      softness: this.base.softness,
      topLeftColor: colors[0],
      topRightColor: colors[1],
      bottomRightColor: colors[2],
      bottomLeftColor: colors[3],
      stroke,
      strokeWidth: strokeW,
    };
    let style;
    if (extra) {
      for (const extraKey in extra) {
        if (!Object.prototype.hasOwnProperty.call(extra, extraKey)) continue;
        if (extraKey === "style") { style = extra.style; continue; }
        shape[extraKey] = extra[extraKey];
      }
    }
    shape.style = ui.absolute(x, y, w, h, style);
    return ui.shape(shape);
  }

  glintShape(key, x, y, w, h, radii, paintAlpha) {
    const glint = alpha("#FFFFFFFF", 0.065 * paintAlpha);
    return this.panelShape(
      key,
      x,
      y,
      w,
      h,
      radii,
      [glint, glint, "#00FFFFFF", "#00FFFFFF"],
      "#00000000",
      0
    );
  }

  blurShape(key, x, y, w, h, radii) {
    return ui.shape({
      key,
      shape: "rounded-corners",
      style: ui.absolute(x, y, w, h),
      radiusTL: n(radii[0], 0),
      radiusTR: n(radii[1], 0),
      radiusBR: n(radii[2], 0),
      radiusBL: n(radii[3], 0),
      fill: "#00000000",
      blur: true,
      blurAlpha: n(this.p.blurAlpha, 0.55),
      blurBrightness: 1,
    });
  }

  isUnifiedDivider() {
    return this._unified;
  }

  chrome() {
    return this.isUnifiedDivider() ? this.chromeUnifiedDivider() : this.chromeSplitHeader();
  }

  chromeSplitHeader() {
    const w = this.w();
    const h = this.h();
    const headerH = this.base.headerH;
    const bodyY = this.base.bodyY;
    const bodyH = Math.max(0, h - bodyY);
    const r = this.base.radius;
    const strokeW = 0.42;
    const headerPrimary = this.paletteColor("headerLeft", "#E522242C");
    const headerSecondary = this.paletteColor("headerRight", "#E50E1015");
    const bodyPrimary = this.paletteColor("bodyLeft", "#E522242C");
    const bodySecondary = this.paletteColor("bodyRight", "#E50E1015");
    const outline = this.paletteColor("outline", "#665A5A5A");
    const headerPaintAlpha = Math.max(alpha01(headerPrimary), alpha01(headerSecondary));
    const bodyPaintAlpha = Math.max(alpha01(bodyPrimary), alpha01(bodySecondary));
    const legacyStrokeAlpha = Math.min(0.38, Math.max(alpha01(outline) * 0.48, Math.max(headerPaintAlpha, bodyPaintAlpha) * 0.30));
    const hasStrokeControl = typeof this.p.strokeEnabled === "boolean";
    const strokeEnabled = hasStrokeControl ? this.p.strokeEnabled === true : true;
    const configuredStrokeAlpha = Math.max(0, Math.min(1, n(this.p.strokeAlpha, legacyStrokeAlpha)));
    const strokeAlpha = strokeEnabled ? (hasStrokeControl ? configuredStrokeAlpha : legacyStrokeAlpha) : 0;
    const stroke = hasStrokeControl ? withAlpha(outline, strokeAlpha) : alpha(outline, strokeAlpha);
    const useStrokeGradient = hasStrokeControl && this.p.strokeGradient === true;
    const strokeStart = useStrokeGradient
      ? withAlpha(c(this.p.strokeStartColor, outline), strokeAlpha)
      : (hasStrokeControl ? stroke : alpha("#FFFFFFFF", 0.10 * strokeAlpha));
    const strokeEnd = useStrokeGradient
      ? withAlpha(c(this.p.strokeEndColor, outline), strokeAlpha)
      : stroke;
    const materialMode = this.p.materialMode;
    const glintVisible = !materialMode || materialMode === "voronoi";
    const radiusTop = [r, r, 0, 0];
    const radiusBottom = [0, 0, r, r];
    const radiusGlint = [Math.max(0, r - 1), Math.max(0, r - 1), 0, 0];
    const radiusZero = [0, 0, 0, 0];
    const strokeExtra = { strokeStartColor: strokeStart, strokeEndColor: strokeEnd, strokeAngle: 90 };
    const nodes = [];

    if (this.p.blur === true) {
      nodes.push(this.blurShape("blur:header", 0, 0, w, headerH, radiusTop));
      if (bodyH > 0) {
        nodes.push(this.blurShape("blur:body", 0, bodyY, w, bodyH, radiusBottom));
      }
    }

    nodes.push(this.panelShape(
      "header",
      0,
      0,
      w,
      headerH,
      radiusTop,
      [headerPrimary, headerPrimary, headerSecondary, headerSecondary],
      stroke,
      strokeW,
      strokeExtra
    ));
    if (glintVisible) nodes.push(this.glintShape(
      "header:top-glint",
      1,
      1,
      Math.max(0, w - 2),
      Math.max(1, headerH * 0.42),
      radiusGlint,
      headerPaintAlpha
    ));
    if (bodyH > 0) {
      nodes.push(this.panelShape(
        "body",
        0,
        bodyY,
        w,
        bodyH,
        radiusBottom,
        [bodyPrimary, bodyPrimary, bodySecondary, bodySecondary],
        stroke,
        strokeW,
        strokeExtra
      ));
      if (glintVisible) nodes.push(this.glintShape(
        "body:top-glint",
        1,
        bodyY + 1,
        Math.max(0, w - 2),
        Math.max(1, bodyH * 0.18),
        radiusZero,
        bodyPaintAlpha
      ));
    }

    nodes.push(this.headerIconDivider());

    return nodes;
  }

  chromeUnifiedDivider() {
    const w = this.w();
    const h = this.h();
    const headerH = this.base.headerH;
    const r = this.base.radius;
    const strokeW = 0.42;
    const primary = this.paletteColor("bodyLeft", this.paletteColor("headerLeft", "#E522242C"));
    const secondary = this.paletteColor("bodyRight", this.paletteColor("headerRight", "#E50E1015"));
    const outline = this.paletteColor("outline", "#665A5A5A");
    const paintAlpha = Math.max(alpha01(primary), alpha01(secondary));
    const legacyStrokeAlpha = Math.min(0.34, Math.max(alpha01(outline) * 0.42, paintAlpha * 0.26));
    const hasStrokeControl = typeof this.p.strokeEnabled === "boolean";
    const strokeEnabled = hasStrokeControl ? this.p.strokeEnabled === true : true;
    const configuredStrokeAlpha = Math.max(0, Math.min(1, n(this.p.strokeAlpha, legacyStrokeAlpha)));
    const strokeAlpha = strokeEnabled ? (hasStrokeControl ? configuredStrokeAlpha : legacyStrokeAlpha) : 0;
    const stroke = hasStrokeControl ? withAlpha(outline, strokeAlpha) : alpha(outline, strokeAlpha);
    const useStrokeGradient = hasStrokeControl && this.p.strokeGradient === true;
    const strokeStart = useStrokeGradient
      ? withAlpha(c(this.p.strokeStartColor, outline), strokeAlpha)
      : (hasStrokeControl ? stroke : alpha("#FFFFFFFF", 0.09 * strokeAlpha));
    const strokeEnd = useStrokeGradient
      ? withAlpha(c(this.p.strokeEndColor, outline), strokeAlpha)
      : stroke;
    const dividerAlpha = Math.min(0.42, Math.max(0.12, paintAlpha * 0.38));
    const materialMode = this.p.materialMode;
    const glintVisible = !materialMode || materialMode === "voronoi";
    const radiusAll = [r, r, r, r];
    const radiusGlint = [Math.max(0, r - 1), Math.max(0, r - 1), 0, 0];
    const strokeExtra = { strokeStartColor: strokeStart, strokeEndColor: strokeEnd, strokeAngle: 90 };
    const nodes = [];

    if (this.p.blur === true) {
      nodes.push(this.blurShape("blur:plate", 0, 0, w, h, radiusAll));
    }

    nodes.push(this.panelShape(
      "plate",
      0,
      0,
      w,
      h,
      radiusAll,
      [primary, primary, secondary, secondary],
      stroke,
      strokeW,
      strokeExtra
    ));
    if (glintVisible) nodes.push(this.glintShape(
      "plate:top-glint",
      1,
      1,
      Math.max(0, w - 2),
      Math.max(1, Math.min(h * 0.34, headerH * 0.52)),
      radiusGlint,
      paintAlpha
    ));
    const dividerColor = this.paletteColor("divider", "#66FFFFFF");
    nodes.push(ui.connector({
      key: "header:separator",
      connector: "line",
      style: ui.absolute(6, headerH + 1.4, Math.max(1, w - 12), 1),
      x1: 0,
      y1: 0.5,
      x2: Math.max(1, w - 12),
      y2: 0.5,
      stroke: alpha(dividerColor, dividerAlpha),
      strokeWidth: 0.55,
    }));
    nodes.push(this.headerIconDivider(alpha(dividerColor, dividerAlpha * 0.85)));

    return nodes;
  }

  headerIconDivider(fillOverride) {
    const horizontal = this.horizontalLayout();
    const headerH = this.base.headerH;
    const dividerH = this.base.headerDividerH;
    const dividerY = (headerH - dividerH) * 0.5;
    return ui.shape({
      key: "header:divider",
      shape: "rounded",
      style: ui.absolute(horizontal.dividerX, dividerY, horizontal.dividerW, dividerH),
      radius: Math.min(0.5, horizontal.dividerW * 0.5),
      fill: fillOverride || this.paletteColor("divider", "#66FFFFFF"),
    });
  }

  header(counterLabel = "Active:") {
    const fs = this.fs();
    const w = this.w();
    const headerH = this.base.headerH;
    const rowTextH = n(this.p.rowTextHeight, 8);
    const titleH = n(this.p.headerTextHeight, 8);
    const iconH = n(this.p.headerIconHeight, 8);
    const iconScale = Math.max(0.25, n(this.v.headerIconScale ?? 1, 1));
    const horizontal = this.horizontalLayout();
    const count = String(Math.max(0, Math.round(n(this.p.activeCount, 0))));
    const counterLabelText = c(counterLabel, "Active:");
    const measuredCountValueW = n(this.p.countValueWidth, 0);
    const measuredCountLabelW = n(this.p.countLabelWidth, 0);
    const countValueW = Math.max(8, measuredCountValueW > 0 ? measuredCountValueW + 1.5 : count.length * 6.5 * fs + 5.5);
    const countLabelW = Math.max(26 * fs, measuredCountLabelW > 0 ? measuredCountLabelW + 1.5 : counterLabelText.length * 5.9 * fs + 1.5);
    const countGap = Math.max(3.2, 3.0 * fs);
    const countValueX = w - countValueW - n(this.v.countValueOffset ?? 3, 3);
    const countLabelX = countValueX - countLabelW - countGap;
    const countY = (headerH - rowTextH) * 0.5 + 0.8;
    const titleX = horizontal.titleX;
    const titleW = Math.max(0, countLabelX - titleX - 4);
    const titleY = (headerH - titleH) * 0.5;
    const iconY = (headerH - iconH) * 0.5;

    const counterColor = this.paletteColor("counter", "#FFFFFFFF");
    const labelColor = alpha(this.paletteColor("text", "#FFFFFFFF"), 0.82);
    const titleColor = this.paletteColor("titleText", "#FFFFFFFF");
    const countFontSize = this.fontSize(0.92);
    const nodes = [
      ui.text({
        key: "header:count-label",
        text: counterLabelText,
        color: labelColor,
        style: ui.absolute(countLabelX, countY, countLabelW, rowTextH + 4, {
          fontFamily: "Onest", fontWeight: 500, fontSize: countFontSize,
        }),
      }),
      ui.text({
        key: "header:count-value",
        text: count,
        color: counterColor,
        style: ui.absolute(countValueX, countY, countValueW, rowTextH + 4, {
          fontFamily: "Onest", fontWeight: 500, fontSize: countFontSize,
        }),
      }),
    ];
    const iconAsset = c(this.v.headerIconAsset, "");
    const iconColor = c(this.p.headerIconColor, counterColor);
    if (iconAsset) {
      nodes.push(ui.svg({
        key: "header:icon",
        asset: iconAsset,
        tint: iconColor,
        class: abs(horizontal.left, (headerH - horizontal.iconSlotW) * 0.5,
          horizontal.iconSlotW, horizontal.iconSlotW),
        interactive: false,
      }));
    } else {
      nodes.push(ui.text({
        key: "header:icon",
        text: c(this.p.headerIcon, ""),
        color: iconColor,
        textGradient: this.p.headerIconGradient === true,
        gradientStartColor: c(this.p.headerIconGradientStart, iconColor),
        gradientEndColor: c(this.p.headerIconGradientEnd, iconColor),
        gradientAngle: n(this.p.headerIconGradientAngle, 45),
        style: ui.absolute(horizontal.left, iconY, horizontal.iconSlotW, iconH + 4, {
          fontFamily: c(this.v.headerIconFont ?? "IconsNur", "IconsNur"),
          fontSize: this.fontSize(iconScale),
          textAlign: "center",
        }),
      }));
    }
    nodes.push(ui.text({
      key: "header:title",
      text: c(this.p.title, ""),
      color: titleColor,
      style: ui.absolute(titleX, titleY, titleW, titleH + 4, {
        fontRole: "heading", fontSize: this.fontSize(),
      }),
    }));
    return nodes;
  }

  renderContent() {
    return [];
  }

  counterLabel() {
    return "Active:";
  }

  render() {
    const w = this.w();
    const h = this.h();
    return ui.root({
      key: `panel:${c(this.p.id, "panel")}`,
      class: this.p.shadowControlled === true ? "" : "shadow-panel",
      style: { width: w, height: h, borderRadius: this.base.radius },
    }, this.chrome(), this.header(this.counterLabel()), this.renderContent());
  }
}

export { abs, alpha, arr, c, cls, color, font, n, prop, s, withAlpha };
