/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

const num = ui.num;
const fmt = ui.fmt;
const cls = ui.cls;
const abs = ui.abs;
const colorAlpha = ui.color.alpha;

function clamp(value, min, max) {
  return Math.max(min, Math.min(max, value));
}

function shell(p) {
  const x = num(p.mainX, 0);
  const w = num(p.mainWidth, num(p.width, 126));
  const h = num(p.height, 35);
  const r = num(p.radius, Math.min(17, h * 0.5));
  const alpha = num(p.alpha, 1);
  return [
    ui.shape({
      key: "shell:shadow",
      shape: "rounded-soft-shadow",
      class: abs(x, 0, w, h),
      radius: r,
      blur: num(p.shellBlur, 10),
      innerAlpha: 1,
      color: colorAlpha("#FF000000", alpha),
      fill: colorAlpha("#FF000000", alpha),
    }),
  ];
}

function contextChips(p) {
  if (p.mode !== "music" && p.mode !== "clickgui") return [];
  const mainX = num(p.mainX, 0);
  const mainW = num(p.mainWidth, num(p.width, 126));
  const leftW = Math.max(0, num(p.leftContextWidth, 0));
  const rightW = Math.max(0, num(p.rightContextWidth, 0));
  const gap = num(p.contextGap, 7);
  const alpha = num(p.contextAlpha, 0);
  const rightX = mainX + mainW + gap;
  const primary = p.textPrimary || "#FFFFFFFF";
  const nodes = [
    ui.roundedRect({
      key: "context:time:box",
      x: 0,
      y: 7.5,
      w: leftW,
      h: 20,
      radius: 10,
      fill: colorAlpha(p.contextFill || "#5C000000", alpha),
      stroke: colorAlpha(p.contextStroke || "#1AFFFFFF", alpha),
      strokeWidth: 1,
    }),
    ui.text({
      key: "context:time",
      text: p.time || "",
      color: colorAlpha(primary, alpha),
      class: cls(abs(0, 10.1, Math.max(1, leftW), 14),
        "font-inter-bold font-size-12.96 text-align-center", `text-${colorAlpha(primary, alpha)}`),
    }),
  ];
  const pvpAlpha = p.pvpContextVisible === true ? alpha : 0;
  nodes.push(ui.roundedRect({
    key: "context:pvp:box",
    x: rightX,
    y: 7.5,
    w: rightW,
    h: 20,
    radius: 10,
    fill: colorAlpha(p.pvpFill || "#DBFF6368", pvpAlpha),
    stroke: colorAlpha(p.pvpStroke || "#57FF9C9F", pvpAlpha),
    strokeWidth: 1,
  }));
  nodes.push(ui.text({
    key: "context:pvp",
    text: p.pvpTimer || "",
    color: colorAlpha(primary, pvpAlpha),
    class: cls(abs(rightX, 10.1, Math.max(1, rightW), 14),
      "font-inter-bold font-size-13.32 text-align-center", `text-${colorAlpha(primary, pvpAlpha)}`),
  }));
  return nodes;
}

function clickGuiTabs(p) {
  const mainX = num(p.mainX, 0);
  const height = num(p.height, 34);
  const alpha = num(p.alpha, 1);
  const activeX = num(p.clickGuiActiveX, 0);
  const activeW = Math.max(1, num(p.clickGuiActiveWidth, 1));
  const activeHover = num(p.clickGuiActiveHover, 0);
  const pad = 4;
  const activeH = Math.max(1, height - pad * 2);
  const activeRadius = activeH * 0.5;
  const activeLeft = mainX + activeX + pad;
  const activeWidth = Math.max(1, activeW - pad * 2);
  const tabs = (() => {
    try { return Array.from(p.clickGuiTabs || []); }
    catch (_) { return []; }
  })();
  const phosphor = p.phosphor || "#FFFFFFFF";
  const phosphorDim = p.phosphorDim || "#66FFFFFF";
  const primary = p.textPrimary || "#FFFFFFFF";
  const secondary = p.textSecondary || "#99FFFFFF";
  const nodes = [
    ui.shape({
      key: "clickgui:active:halo",
      shape: "halo-glow",
      class: abs(mainX + activeX, 0, Math.max(1, activeW), height),
      radius: height * 0.5,
      variant: "segmented",
      phase: 0.32,
      translucent: true,
      effectPalette: [phosphor, phosphorDim, primary],
      effectParams: [4, 3, 3, 0],
      fill: colorAlpha(phosphor, alpha * activeHover * 0.62),
      color: colorAlpha(phosphor, alpha * activeHover * 0.62),
    }),
    ui.shape({
      key: "clickgui:active",
      shape: "rounded-gradient",
      class: abs(activeLeft, pad, activeWidth, activeH),
      radius: activeRadius,
      startColor: colorAlpha(phosphorDim, 0.82 * alpha),
      endColor: colorAlpha(phosphor, 0.30 * alpha),
      angle: 0,
      stroke: colorAlpha(phosphor, 0.22 * alpha),
      strokeWidth: 0.75,
    }),
  ];
  tabs.forEach((tab, index) => {
    const active = tab && tab.active === true;
    const hovered = tab && tab.hovered === true;
    const tabX = mainX + num(tab && tab.x, 0);
    const tabW = Math.max(1, num(tab && tab.width, 1));
    const localAlpha = active ? 1 : (hovered ? 0.9 : 0.58);
    if (index > 0) {
      const sepH = Math.max(1, height - 13.6);
      nodes.push(ui.shape({
        key: `clickgui:separator:${index}`,
        shape: "rect",
        class: abs(tabX, (height - sepH) * 0.5, 0.75, sepH),
        fill: colorAlpha(p.matrixOff || "#24FFFFFF", 0.34 * alpha),
      }));
    }
    const textColor = active || hovered ? primary : secondary;
    nodes.push(ui.text({
      key: `clickgui:tab:${index}`,
      text: tab && tab.label ? String(tab.label) : "",
      color: colorAlpha(textColor, localAlpha * alpha),
      interactive: false,
      class: cls(abs(tabX, (height - 17) * 0.5 - 1, tabW, 17),
        "font-Onest-medium font-size-15.48 text-align-center", `text-${colorAlpha(textColor, localAlpha * alpha)}`),
    }));
  });
  return nodes;
}

function timeMode(p) {
  const x = num(p.mainX, 0);
  const w = Math.max(1, num(p.mainWidth, num(p.width, 74)));
  const primary = p.textPrimary || "#FFFFFFFF";
  return [
    ui.shape({
      key: "time:box",
      shape: "rounded",
      class: abs(x, 7.5, w, 20),
      radius: 10,
      fill: p.timeFill || "#7A000000",
      stroke: p.timeStroke || "#1AFFFFFF",
      strokeWidth: 1,
    }),
    ui.text({
      key: "time",
      text: p.time || "",
      color: primary,
      class: cls(abs(x, 7.8, w, 20), "font-inter-bold font-size-17.28 text-align-center", `text-${primary}`),
    }),
  ];
}

function pvpMode(p) {
  const x = num(p.mainX, 0);
  const w = Math.max(1, num(p.mainWidth, num(p.width, 72)));
  const chipW = Math.min(Math.max(1, w - 16), Math.max(42, 54));
  const chipX = x + (w - chipW) * 0.5;
  const primary = p.textPrimary || "#FFFFFFFF";
  return [
    ui.shape({
      key: "pvp:chip",
      shape: "rounded",
      class: abs(chipX, 7.5, chipW, 20),
      radius: 10,
      fill: p.pvpFill || "#DBFF6368",
      stroke: p.pvpStroke || "#57FF9C9F",
      strokeWidth: 1,
    }),
    ui.text({
      key: "pvp:timer",
      text: p.pvpTimer || "0s",
      color: primary,
      class: cls(abs(chipX, 10.1, chipW, 14),
        "font-inter-bold font-size-15.12 text-align-center shadow-text", `text-${primary}`),
    }),
  ];
}

function artwork(p, key, x, y, size, alpha) {
  if (p.artworkTexture) {
    return ui.image({
      key,
      assetType: "texture",
      asset: p.artworkTexture,
      class: abs(x, y, size, size, `rounded-${fmt(size * 0.5)}`),
      tint: colorAlpha("#FFFFFFFF", alpha),
    });
  }
  const accent = p.accent || p.phosphor || "#6E8DFF";
  return ui.shape({
    key: `${key}:fallback`,
    shape: "circle",
    class: abs(x, y, size, size),
    fill: colorAlpha(accent, 0.92 * alpha),
    stroke: colorAlpha("#33FFFFFF", alpha),
    strokeWidth: 1.2,
  });
}

function wavePalette(p) {
  const accent = p.accent || p.phosphor || "#6E8DFF";
  const fallback = [
    accent,
    p.phosphor || accent,
    p.textPrimary || p.phosphor || accent,
  ];
  const raw = p.waveColors;
  if (Array.isArray(raw) && raw.length >= 3) {
    return [String(raw[0]), String(raw[1]), String(raw[2])];
  }
  return fallback;
}

function waveBars(ctx, p, x, centerY, alpha) {
  const t = ctx.time;
  const colors = wavePalette(p);
  const positions = [0, 0.55, 1];
  const groupWidth = 12.5;
  const gradientCenterX = x + groupWidth * 0.38;
  const gradientRadiusX = 8.5;
  const gradientRadiusY = 9.0;
  const out = [];
  for (let i = 0; i < 3; i++) {
    const h = p.playing === true ? 3 + Math.abs(Math.sin(t * 5.2 + i * 0.85)) * 8 : 4 + i;
    const bx = x + i * 5;
    const by = centerY - h * 0.5;
    const bw = 2.5;
    const scaled = [
      colorAlpha(colors[0], alpha),
      colorAlpha(colors[1], alpha),
      colorAlpha(colors[2], alpha),
    ];
    out.push(ui.shape({
      key: `wave:${i}`,
      shape: "rounded-radial-gradient",
      class: abs(bx, by, bw, h),
      radius: 1.25,
      centerX: (gradientCenterX - bx) / bw,
      centerY: (centerY - by) / h,
      radiusX: gradientRadiusX / bw,
      radiusY: gradientRadiusY / h,
      gradientColors: scaled,
      gradientPositions: positions,
      fill: scaled[0],
    }));
  }
  return out;
}

function musicCompact(ctx, p) {
  const x = num(p.mainX, 0);
  const w = num(p.mainWidth, 226);
  const alpha = num(p.compactAlpha, 0);
  const primary = p.textPrimary || "#FFFFFFFF";
  const secondary = p.textSecondary || "#99FFFFFF";
  const muted = p.textMuted || secondary;
  const titleW = Math.max(0, w - 124);
  return [
    ui.text({
      key: "music:elapsed:compact",
      text: p.elapsed || "0:00",
      color: colorAlpha(secondary, alpha),
      class: cls(abs(x + 11, 10.5, 38, 13),
        "font-inter-medium font-size-12.96", `text-${colorAlpha(secondary, alpha)}`),
    }),
    ui.shape({
      key: "music:divider",
      shape: "rect",
      class: abs(x + 49, 7, 1, 18),
      fill: colorAlpha(muted, 0.4 * alpha),
    }),
    artwork(p, "artwork:compact", x + 58, 6.5, 22, alpha),
    ui.clippedText({
      key: "music:title:compact",
      text: p.title || "",
      x: x + 89,
      y: 8.5,
      w: titleW,
      h: 18,
      textClass: cls("font-inter-medium font-size-14.76", `text-${colorAlpha(primary, alpha)}`),
      measuredWidth: p.titleWidthCompact,
      scrollTime: p.titleScrollTime,
      fade: true,
      centerWhenFits: true,
      color: colorAlpha(primary, alpha),
    }),
    ...waveBars(ctx, p, x + w - 26, 17.5, alpha),
  ];
}

function control(p, key, icon, x, y, hover, tint, active) {
  const size = num(p.controlSize, 27);
  const alpha = num(p.expandedAlpha, 0);
  const glow = Math.max(0, num(hover, 0));
  const phosphor = p.phosphor || "#FFFFFFFF";
  const primary = p.textPrimary || "#FFFFFFFF";
  return [
    ui.radialGlow({
      key: `${key}:hover`,
      x: x - 1,
      y: y - 1,
      w: size + 2,
      h: size + 2,
      radius: 4,
      glowRadius: size * 0.48,
      color: colorAlpha(phosphor, glow * 0.13 * alpha),
    }),
    ui.text({
      key,
      text: icon || "",
      color: colorAlpha(tint || primary, (0.76 + glow * 0.24) * alpha),
      textGlowColor: colorAlpha(phosphor, alpha),
      textGlowWidth: 1.5 + glow * 0.7,
      textGlowStrength: (0.12 + glow * 0.24) * alpha,
      class: cls(abs(x, y + 4, size, size - 4),
        "font-mediaplayer font-size-23.04 text-align-center", `text-${colorAlpha(tint || primary, alpha)}`),
    }),
    ui.shape({
      key: `${key}:active`,
      shape: "rounded",
      class: abs(x + size * 0.43, y + size - 2.5, size * 0.14, 1.5),
      radius: 0.75,
      fill: colorAlpha(phosphor, (active ? 0.92 : 0) * alpha),
    }),
  ];
}

function svgControl(p, key, asset, tint, x, y, hover, active) {
  const size = num(p.controlSize, 27);
  const alpha = num(p.expandedAlpha, 0);
  const iconSize = size * 0.70;
  const phosphor = p.phosphor || "#FFFFFFFF";
  const secondary = p.textSecondary || "#99FFFFFF";
  return [
    ui.radialGlow({
      key: `${key}:hover`,
      x: x - 1,
      y: y - 1,
      w: size + 2,
      h: size + 2,
      radius: 4,
      glowRadius: size * 0.48,
      color: colorAlpha(phosphor, Math.max(0, num(hover, 0)) * 0.13 * alpha),
    }),
    ui.svg({
      key,
      asset: asset || "repeat-off",
      tint: colorAlpha(tint || secondary, alpha),
      class: abs(x + (size - iconSize) * 0.5, y + (size - iconSize) * 0.5, iconSize, iconSize),
    }),
    ui.shape({
      key: `${key}:active`,
      shape: "rounded",
      class: abs(x + size * 0.43, y + size - 2.5, size * 0.14, 1.5),
      radius: 0.75,
      fill: colorAlpha(phosphor, (active ? 0.92 : 0) * alpha),
    }),
  ];
}

function progressSlider(p, x, w, alpha) {
  const px = num(p.progressX, x + 13);
  const baseY = num(p.progressY, 52);
  const pw = Math.max(0, num(p.progressW, Math.max(0, w - 26)));
  const baseH = Math.max(0.1, num(p.progressBaseH, 5));
  const progress = clamp(num(p.progress, 0), 0, 1);
  const focus = Math.max(num(p.progressHover, 0), num(p.progressPress, 0));
  const unit = num(p.progressUnit, 1);
  const extra = 1.45 * unit * focus;
  const drawH = baseH + extra;
  const drawY = baseY - extra * 0.5;
  const radius = Math.max(1, drawH * 0.5);
  const thumbSize = Math.max(5.2 * unit, drawH + 2.0 * unit);
  const thumbX = px + pw * progress;
  const thumbY = drawY + drawH * 0.5;
  const drawW = Math.max(0.001, pw * progress);
  const accent = p.accent || p.phosphor || "#FFFFFFFF";
  const bg = p.progressBg || "#2AFFFFFF";
  return [
    ui.shape({
      key: "music:progress:bg",
      shape: "rounded",
      class: abs(px, drawY, pw, drawH),
      radius,
      fill: colorAlpha(bg, alpha),
    }),
    ui.shape({
      key: "music:progress:fill",
      shape: "rounded",
      class: abs(px, drawY, drawW, drawH),
      radius,
      fill: colorAlpha(accent, alpha * (progress > 0.0001 ? 1 : 0)),
    }),
    ui.shape({
      key: "music:progress:thumb",
      shape: "circle",
      class: abs(thumbX - thumbSize * 0.5, thumbY - thumbSize * 0.5, thumbSize, thumbSize),
      fill: colorAlpha(accent, alpha * focus),
    }),
  ];
}

function musicExpanded(p) {
  const x = num(p.mainX, 0);
  const w = num(p.mainWidth, 338);
  const alpha = num(p.expandedAlpha, 0);
  const primary = p.textPrimary || "#FFFFFFFF";
  const secondary = p.textSecondary || "#99FFFFFF";
  const titleW = Math.max(0, w - 72);
  const nodes = [
    artwork(p, "artwork:expanded", x + 13, 11, 36, alpha),
    ui.clippedText({
      key: "music:title:expanded",
      text: p.title || "",
      x: x + 59,
      y: 11,
      w: titleW,
      h: 16,
      textClass: cls("font-inter-medium font-size-15.48", `text-${colorAlpha(primary, alpha)}`),
      measuredWidth: p.titleWidthExpanded,
      scrollTime: p.titleScrollTime,
      fade: true,
      centerWhenFits: true,
      color: colorAlpha(primary, alpha),
    }),
    ui.clippedText({
      key: "music:artist:expanded",
      text: p.artist || "",
      x: x + 59,
      y: 28,
      w: titleW,
      h: 14,
      textClass: cls("font-inter font-size-12.96", `text-${colorAlpha(secondary, alpha)}`),
      measuredWidth: p.artistWidthExpanded,
      scrollTime: p.titleScrollTime,
      scrollDelay: 1.4,
      scrollSpeed: 14,
      fade: true,
      color: colorAlpha(secondary, alpha),
    }),
    ...progressSlider(p, x, w, alpha),
    ui.text({
      key: "music:elapsed:expanded",
      text: p.elapsed || "0:00",
      color: colorAlpha(secondary, alpha),
      class: cls(abs(x + 13, 65, 44, 14),
        "font-inter-medium font-size-14.4", `text-${colorAlpha(secondary, alpha)}`),
    }),
    ui.text({
      key: "music:total:expanded",
      text: p.total || "0:00",
      color: colorAlpha(secondary, alpha),
      class: cls(abs(x + w - 57, 65, 44, 14),
        "font-inter-medium font-size-14.4 text-align-right", `text-${colorAlpha(secondary, alpha)}`),
    }),
    ...control(p, "music:prev", p.iconPrev, num(p.prevX, 0), num(p.prevY, 0),
      num(p.prevHover, 0), primary, false),
    ...control(p, "music:play", p.iconPlay, num(p.playX, 0), num(p.playY, 0),
      num(p.playHover, 0), p.phosphor, true),
    ...control(p, "music:next", p.iconNext, num(p.nextX, 0), num(p.nextY, 0),
      num(p.nextHover, 0), primary, false),
  ];
  if (p.showShuffle) {
    nodes.push(...control(p, "music:shuffle", p.iconShuffle,
      num(p.shuffleX, 0), num(p.shuffleY, 0),
      num(p.shuffleHover, 0), p.shuffleColor || secondary, p.shuffleActive === true));
  }
  if (p.showRepeat) {
    nodes.push(...svgControl(p, "music:repeat", p.repeatAsset,
      p.repeatColor || secondary, num(p.repeatX, 0), num(p.repeatY, 0),
      num(p.repeatHover, 0), p.repeatActive === true));
  }
  return nodes;
}

export function render(ctx) {
  const p = ctx.props || {};
  const content = [];
  const background = [];
  if (p.mode === "music") {
    background.push(...shell(p));
    content.push(...contextChips(p));
    content.push(...musicCompact(ctx, p));
    content.push(...musicExpanded(p));
  } else if (p.mode === "clickgui") {
    background.push(...shell(p));
    content.push(...contextChips(p));
    content.push(...clickGuiTabs(p));
  } else if (p.mode === "pvp") {
    content.push(...pvpMode(p));
  } else {
    content.push(...timeMode(p));
  }
  return ui.root({
    key: "dynamic-island",
    class: cls(`w-${fmt(p.width)}`, `h-${fmt(p.height)}`),
    children: [
      ...background,
      ui.stack({
        key: "content",
        class: cls("absolute x-0 y-0", `w-${fmt(p.width)}`, `h-${fmt(p.height)}`,
          "clip overflow-hidden"),
        runtimeOpacity: num(p.contentAlpha, 1),
        children: content,
      }),
    ],
  });
}
