/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui } from '../../api/ui.js';
import { mixColor, withOpacity } from '../../api/theme-effects.js';
import { column, palette, row, text } from "./controls.js";
import { category } from "./modules.js";
import { searchField } from "./search.js";

export function panelLayout(width, height, count) {
  const available = width - 56, areaHeight = height - 70;
  const columns = Math.min(count, width / height < 0.85 ? 2 : width / height < 1.32 ? 3 : 5);
  const rows = Math.ceil(count / columns);
  const fitX = (available - 2 * Math.max(28, available * 0.03)) / (115 * columns + 14 * (columns - 1));
  const fitY = (areaHeight - Math.max(56, areaHeight * 0.10)) / 285;
  const scale = Math.min(3, fitX, fitY);
  const gap = 14 * scale;
  const panelHeight = Math.min(255 * scale, (areaHeight - 60 * scale - (rows - 1) * gap) / rows);
  const total = rows * panelHeight + (rows - 1) * gap;
  const top = rows === 1 ? 52 + Math.min((areaHeight - 260 * scale) / 2, areaHeight - 26 * scale - total)
    : 52 + (areaHeight - total - 12 * scale) / 2;
  const searchY = Math.min(top + total + 6 * scale, height - 18 - 58 - 8 * scale);
  return { scale, columns, rows, gap, width: 115 * scale, height: panelHeight, top, searchY };
}

function hints(lines, width, height, c, layout) {
  if (!lines?.length) return [];
  const step = Math.min(22, (height - 42 - layout.top - layout.height * layout.rows
    - layout.gap * (layout.rows - 1)) / lines.length);
  const size = Math.min(14.2, step * 0.77);
  const x = 52, y = height - 42 - lines.length * step;
  const maxWidth = Math.max(120, (width - 336) / 2 - x - 12);
  return lines.flatMap((line, i) => {
    const key = 'workspace:hint:' + i, top = y + step * i;
    return [
      text(key + ':shadow', line, { color: '#5C000000', size, style: ui.absolute(x + 1.4, top + 1.6, maxWidth, step) }),
      text(key, line, { color: withOpacity(c.text, 0.84), size, style: ui.absolute(x, top, maxWidth, step) }),
    ];
  });
}

export function buildTemplate(ctx) {
  const props = ctx.props, labels = props.labels ?? {};
  const width = ui.num(props.width, ctx.width), height = ui.num(props.height, ctx.height);
  const panels = props.panels;
  const layout = panelLayout(width, height, panels.length);
  const c = palette(props.palette, layout.scale);
  const s = layout.scale;
  const query = props.search?.trim() ?? '';
  const searching = !!props.searchFocused || !!query;
  const rows = [];
  for (let i = 0; i < panels.length; i += layout.columns) {
    rows.push(row({ key: 'categories:' + i, gap: layout.gap, justify: 'center',
      style: { width, height: layout.height } },
    panels.slice(i, i + layout.columns).map((panel, offset) =>
      category(panel, i + offset, c, layout, props.glass, searching, !!props.closing))));
  }
  const size = Math.min(11 * s, (layout.top - 46) * 0.7);
  const hintWidth = Math.min(290 * s, width - 56);
  const hintError = !!props.statusError;
  const hintStart = hintError ? mixColor(c.danger, '#FFFFFFFF', 0.34) : mixColor(c.text, '#FFFFFFFF', 0.20);
  const hintEnd = hintError ? mixColor(c.danger, c.accent, 0.18) : mixColor(c.text, c.accentSoft, 0.62);
  const hintGlow = hintError ? withOpacity(c.danger, 0.42) : withOpacity(c.accentSoft, 0.36);
  return ui.root({ key: 'workspace', style: ui.absolute(0, 0, width, height), children: [
    column({ key: 'categories', gap: layout.gap, style: ui.absolute(0, layout.top, width,
      layout.height * layout.rows + layout.gap * (layout.rows - 1)) }, rows),
    ui.text({ key: 'workspace:hint', text: props.statusText ?? '', color: hintStart,
      verticalAlign: 'center', interactive: false, pointerEvents: 'none',
      runtimeMarquee: true, marqueeSpeed: 24 * s, marqueeHoldMs: 850, marqueeAlways: true,
      marqueeFadeWidth: 10 * s, textGradient: true, gradientStartColor: hintStart,
      gradientEndColor: hintEnd, gradientAngle: 0,
      textGlowWidth: Math.min(4, 1.4 + s * 0.6), textGlowStrength: 0.36, textGlowColor: hintGlow,
      style: { fontFamily: 'Onest', fontSize: size, fontWeight: 600, lineHeight: size * 1.25,
        color: hintStart, whiteSpace: 'nowrap', textOverflow: 'clip', maxLines: 1,
        clip: true, textAlign: 'center',
        ...ui.absolute((width - hintWidth) / 2, Math.max(46, layout.top - size * 1.25 - 10 * s),
          hintWidth, size * 1.25) } }),
    ...(searching ? [searchField(props, c, labels.searchPlaceholder ?? 'Search', width, layout.searchY)] : []),
    ...hints(props.hints, width, height, c, layout),
  ] });
}

export function render(ctx) { return buildTemplate(ctx); }
