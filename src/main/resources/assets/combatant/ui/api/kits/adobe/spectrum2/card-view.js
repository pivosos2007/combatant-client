/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractCollectionComponent } from '../../common/abstract.js';

import { ui } from '../../../ui.js';
import { navigationButton } from './navigation-presentation.js';
import { viewEntries, viewGrid, viewSurface } from './collection-view-presentation.js';
import { choiceTracks } from './selection-group-presentation.js';
import { SpectrumFoundation } from './foundation.js';
import { textStyle } from '../../common/base.js';

function cardText(key, value, x, y, w, h, options) {
  return ui.text({
    key, text: String(value ?? ''), color: options.color, interactive: false,
    verticalAlign: 'center',
    ...(options.props ?? {}),
    style: ui.absolute(x, y, w, h, textStyle({
      fontFamily: options.fontFamily ?? 'SourceSans3', size: options.size ?? 15,
      strong: options.strong === true, weight: options.weight, ellipsis: options.ellipsis === true,
      align: options.align ?? 'left', color: options.color,
    })),
  });
}

/**
 * Adaptive eager card collection. Each card owns one semantic activation root;
 * its preview, format badge and labels are passive native layers. Virtualized
 * or masonry sources belong to the common collection contracts, not this skin.
 */
export class SpectrumCardView extends AbstractCollectionComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 's2:card-view'), p = SpectrumFoundation.colors(props.colors);
    const width = Math.max(168, ui.num(props.width, 580));
    const mode = props.selectionMode ?? 'multiple';
    const entries = viewEntries(props, mode);
    const size = ui.str(props.size, 'M');
    const sizes = { XS: 125, S: 155, M: 186, L: 218, XL: 250 };
    const cardWidth = Object.hasOwn(sizes, size) ? sizes[size] : 186;
    const gap = ui.str(props.density, 'regular') === 'compact' ? 10 : 16;
    const visualH = props.layout === 'waterfall' ? 125 : 104;
    const cardH = visualH + 67;
    const { columns: cols, rows, height, cellWidth: cw } = choiceTracks(entries.length, width, cardH, cardWidth, true, gap, gap);
    const actions = [];
    entries.forEach((entry, i) => {
      const { item, key: id, selected } = entry, disabled = entry.blocked;
      const fg = disabled ? p.disabled : p.text;
      const format = ui.str(item.format, '').replace(/^\./, '').toUpperCase();
      const formatTint = ui.str(item.formatColor, p.accent);
      const formatW = Math.min(cw - 26, Math.max(46, format.length * 7 + 20));
      const cardKey = `${key}:card:${id}`;
      const cardChildren = [
        SpectrumFoundation.rect(`${cardKey}:surface`, 0, 0, cw, cardH, 12, p.raised,
          selected ? p.accent : p.border, selected ? 2 : 1),
        SpectrumFoundation.rect(`${cardKey}:hover`, 0, 0, cw, cardH, 12, '#00000000', undefined, 0,
          { stateSource: 'parent', fillReactive: { base: p.text, alphaBase: 0,
            alphaTerms: disabled ? {} : { hover: .06, press: .11 } } }),
        SpectrumFoundation.rect(`${cardKey}:preview`, 7, 7, cw - 14, visualH - 10, 7,
          ui.str(item.color, '#FF394A79')),
        ...(item.icon
          ? [ui.svg({ key: `${cardKey}:icon`, asset: ui.str(item.icon, 'layers'),
              tint: p.muted, interactive: false,
              style: ui.absolute(format ? 18 : cw / 2 - 18, 18, 36, 36) }),
            cardText(`${cardKey}:preview:metadata`, ui.str(item.previewText, ''), 10, visualH - 38,
              cw - 20, 29, { size: 13, color: p.muted, align: 'center' })]
          : [SpectrumFoundation.rect(`${cardKey}:preview:stripe`, 17, visualH - 39,
              Math.max(12, cw - 82), 9, 4, SpectrumFoundation.withOpacity('#AAFFFFFF', .8))]),
        ...(format ? [
          SpectrumFoundation.rect(`${cardKey}:format:bg`, cw - formatW - 14, 14,
            formatW, 24, 5, SpectrumFoundation.withOpacity(formatTint, .14),
            SpectrumFoundation.withOpacity(formatTint, .55), 1),
          cardText(`${cardKey}:format`, format, cw - formatW - 9, 15, formatW - 10, 22,
            { fontFamily: 'Montserrat', weight: 500, size: 13, color: disabled ? p.disabled : formatTint,
              align: 'center' }),
        ] : []),
        ...(props.marqueeOnHover
          ? [cardText(`${cardKey}:name`, ui.str(item.label, id), 13, visualH, cw - 26, 28,
              { size: 18, strong: true, color: fg, ellipsis: true,
                props: { stateSource: 'parent', runtimeMarquee: true, marqueeSpeed: 38,
                  marqueeHoldMs: 650, marqueeFadeWidth: 10 } })]
          : [SpectrumFoundation.text(`${cardKey}:name`, ui.str(item.label, id), 13, visualH,
              cw - 26, 28, { size: 16, strong: true, color: fg })]),
        cardText(`${cardKey}:detail`, ui.str(item.description, ''), 13, visualH + 26, cw - 26, 24,
          { size: 13, color: disabled ? p.disabled : p.muted, ellipsis: !props.marqueeOnHover,
            props: props.marqueeOnHover
              ? { stateSource: 'parent', runtimeMarquee: true, marqueeSpeed: 30,
                  marqueeHoldMs: 730, marqueeFadeWidth: 9 }
              : { textFade: true, fadeRight: 12 } }),
      ];
      if (mode !== 'none' && props.selectionStyle !== 'highlight') {
        cardChildren.push(SpectrumFoundation.rect(`${cardKey}:check`, cw - 34, 18, 20, 20, 5,
          selected ? p.accent : p.field, selected ? p.accent : p.border, 1.5));
        if (selected) cardChildren.push(ui.svg({ key: `${cardKey}:check:mark`, asset: 'check',
          tint: p.onAccent, interactive: false, style: ui.absolute(cw - 32, 20, 16, 16) }));
      }
      actions.push(navigationButton({ key: cardKey, entry,
        style: { width: 'fill', height: 'fill', gridRow: Math.floor(i / cols), gridColumn: i % cols,
          clip: true, overflow: 'hidden' }, reducedMotion: props.reducedMotion ?? false,
        children: cardChildren }));
    });
    const grid = viewGrid({ key: `${key}:grid`, width, height, columns: cols, rows, cardHeight: cardH, gap,
      children: actions });
    return viewSurface({ key, width, height, children: grid === undefined ? [] : [grid], actions,
      shells: grid === undefined ? [] : [grid] });
  }
}
