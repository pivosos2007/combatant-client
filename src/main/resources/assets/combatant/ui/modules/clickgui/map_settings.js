/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { SolidBrowserSurface } from "../../api/components/solid_browser.js";
import { NavigationGroup } from "../../api/components/navigation_group.js";

const DEFAULT_WIDTH = 976;
const DEFAULT_HEIGHT = 636;
const DEFAULT_ACCENT = "#FF906BFF";
const NAV_DESIGN_WIDTH = 268;
const NAV_ROW_HEIGHT = 46;
const NAV_ROW_GAP = 6;
const NAV_SURFACE = "#3518151D";
const NAV_FONT_SIZE = 1.12;
const BROWSER_PALETTE = Object.freeze({
  surface: "#5C15121B",
  surfaceWeak: "#2418151D",
  separator: "#2CFFFFFF",
});
const BROWSER_TOKENS = Object.freeze({
  rootRadius: 20,
  rootBlurAlpha: 1.0,
  navItemRadius: 8,
  hoverMotionMs: 240,
  stateMotionMs: 190,
  appearMotionMs: 300,
  detailTitleFontSize: 1.54,
  detailDescriptionFontSize: 0.96,
});
const CLOSE_TOKENS = Object.freeze({ hoverMotionMs: 240, stateMotionMs: 180 });

function num(value, fallback) {
  const out = Number(value);
  return Number.isFinite(out) ? out : fallback;
}

function str(value, fallback = "") {
  return typeof value === "string" && value.length ? value : fallback;
}

function svg(key, asset) {
  return ui.svg({
    key,
    asset: str(asset, "settings-2"),
    tint: "#D8FFFFFF",
    interactive: false,
    class: ui.abs(0, 0, 9, 9),
  });
}

function categoryList(value) {
  if (!value) return [];
  if (Array.isArray(value)) return value;
  try { return Array.from(value); } catch (_) { return []; }
}

export function buildTemplate(ctx) {
  const p = ctx.props || {};
  const width = Math.max(720, num(p.width, DEFAULT_WIDTH));
  const height = Math.max(470, num(p.height, DEFAULT_HEIGHT));
  const accent = str(p.accent, DEFAULT_ACCENT);
  const categories = categoryList(p.categories);
  const firstCategory = categories.length ? categories[0] : null;
  const selected = str(p.selectedCategory, firstCategory ? str(firstCategory.id, "general") : "general");
  const layout = p.layout && typeof p.layout === "object" ? p.layout : {};
  const navRowWidth = Math.max(34, num(layout.navRowWidth, num(layout.navWidth, NAV_DESIGN_WIDTH) - 32));
  const navRowHeight = Math.max(32, num(layout.navRowHeight, NAV_ROW_HEIGHT));
  const navGap = num(layout.navRowGap, NAV_ROW_GAP);

  const items = [];
  let selectedCategory = null;
  for (let i = 0; i < categories.length; i++) {
    const category = categories[i] || {};
    const id = str(category.id, "");
    items.push({
      id,
      label: str(category.label, "Map"),
      icon: str(category.icon, "settings-2"),
    });
    if (selectedCategory === null && id === selected) selectedCategory = category;
  }
  if (selectedCategory === null) selectedCategory = firstCategory || {};

  // Use the shared animated navigation in regular builds, not only in dev kits.
  // Stable row keys and the host's dynamic bounds keep selection movement smooth.
  const navigationGroup = NavigationGroup.create({
    key: "map-settings:nav-group",
    items,
    selected,
    accent,
    surface: NAV_SURFACE,
    width: navRowWidth,
    rowHeight: navRowHeight,
    gap: navGap,
    fontSize: NAV_FONT_SIZE,
  });

  const title = str(selectedCategory.label, str(p.title, "World Map"));
  const description = str(selectedCategory.description, "Map settings");

  return SolidBrowserSurface.surface({
    key: "map-settings",
    width,
    height,
    layout,
    accent,
    appearance: "solid",
    // Settings already has a backdrop blur path. Avoid a second liquid-glass
    // capture/preparation pass on top of the map's dedicated UI underlay.
    blur: true,
    blurAlpha: 1.0,
    palette: BROWSER_PALETTE,
    tokens: BROWSER_TOKENS,
    combinedNavigation: true,
    navigationHeader: ui.svg({
      key: "map-settings:logo",
      asset: "map",
      tint: "#E8FFFFFF",
      interactive: false,
      class: ui.abs(0, 0, 11, 11),
    }),
    navigationItems: [],
    navigationGroup,
    navigationGroupHeight: categories.length * (navRowHeight + navGap) - navGap + 6,
    detailActive: true,
    detailBackdrop: false,
    detailTitle: title,
    detailDescription: description,
    detailClose: SolidBrowserSurface.closeButton({
      key: "map-settings:close",
      accent,
      appearance: "solid",
      tokens: CLOSE_TOKENS,
      icon: svg("map-settings:close-icon", "x"),
    }),
    detailContent: [],
  });
}