/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractCollectionComponent } from '../../common/abstract.js';

import { ui } from '../../../ui.js';
import { control } from '../../../control.js';
import { column, icon as baseIcon, text as baseText } from '../../common/base.js';
import { navigationButton } from './navigation-presentation.js';
import { viewEntries, viewColumn, viewSurface } from './collection-view-presentation.js';
import { SpectrumFoundation } from './foundation.js';

/** Eager keyed list skin. Row content uses native flow; background layers are passive. */
export class SpectrumListView extends AbstractCollectionComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 's2:list-view'), p = SpectrumFoundation.colors(props.colors);
    const w = Math.max(180, ui.num(props.width, 420));
    const mode = props.selectionMode ?? 'multiple';
    const entries = viewEntries(props, mode);
    const style = ui.str(props.selectionStyle, 'highlight');
    const rowH = props.density === 'compact' ? 47 : props.density === 'spacious' ? 75 : 62;
    const h = 12 + rowH * entries.length, rw = w - 12;
    const children = [], rows = [], actions = [], decorations = [];
    if (!props.quiet) {
      const background = control.decoration(SpectrumFoundation.rect(`${key}:background`,
        0, 0, w, h, 10, p.surface, p.border, 1));
      children.push(background); decorations.push(background);
    }
    entries.forEach((entry, i) => {
      const { item, key: id, selected: checked } = entry;
      const disabled = entry.blocked;
      const compact = rowH < 54;
      const hasDescription = !!item.description;
      const indicator = style === 'checkbox' && mode !== 'none';
      const textX = indicator ? 47 : item.icon ? 46 : 15;
      const rowKey = `${key}:item:${id}`;
      const title = baseText(`${rowKey}:title`, ui.str(item.label, id), {
        size: ui.num(props.titleSize, 16), strong: checked,
        color: disabled ? p.disabled : p.text,
        style: { width: 'fill', textAlign: 'left', ...(checked ? { fontWeight: 600 } : {}) },
      });
      const description = hasDescription ? baseText(`${rowKey}:description`, item.description, {
        size: ui.num(props.descriptionSize, 13), color: disabled ? p.disabled : p.muted,
        style: { width: 'fill', textAlign: 'left' },
      }) : null;
      const textColumn = hasDescription || true ? column({
        key: `${rowKey}:text`,
        style: { width: 'auto', height: 'auto', flexGrow: 1, flexShrink: 1, minWidth: 0,
          gap: compact ? 0 : 1, alignItems: 'stretch', justifyContent: 'center' },
      }, [title, ...(description ? [description] : [])]) : title;
      const contentChildren = [];
      if (indicator) {
        contentChildren.push(ui.stack({ key: `${rowKey}:check`, style: { width: 18, height: 18,
          flexShrink: 0 }, interactive: false, pointerEvents: 'none', children: [
          ui.shape({ key: `${rowKey}:check:box`, shape: 'box', radius: 4, interactive: false,
            pointerEvents: 'none', style: { width: 18, height: 18 },
            fill: checked ? p.accent : '#00000000',
            stroke: disabled ? p.disabled : checked ? p.accent : p.border, strokeWidth: 1.5,
            fillReactive: { base: checked ? p.accent : '#00000000', mix: p.accent, mixTerms: { selected: 1 } },
            stateSource: 'parent' }),
          ...(checked ? [baseIcon(`${rowKey}:check:mark`, 'check', { tint: p.onAccent,
            width: 16, height: 16, style: ui.absolute(1, 1, 16, 16) })] : []),
        ] }));
      } else if (item.icon) {
        contentChildren.push(baseIcon(`${rowKey}:icon`, ui.str(item.icon, 'layers'),
          { tint: disabled ? p.disabled : checked ? p.accent : p.muted,
            width: 22, height: 22 }));
      }
      contentChildren.push(textColumn);
      const rowChildren = [
        SpectrumFoundation.rect(`${rowKey}:bg`, 0, 0, rw, rowH - 2, 7,
          checked ? (style === 'highlight' ? p.selected : '#00000000') : '#00000000', undefined, 0, {
            stateSource: 'parent',
            fillReactive: { base: p.accent, alphaBase: checked && style === 'highlight' ? .06 : 0,
              alphaTerms: disabled ? {} : { hover: .08, press: .14 } },
          }),
        ui.row({
          key: `${rowKey}:content`,
          style: { width: 'fill', height: rowH - 2, paddingLeft: indicator ? 14 : 15,
            paddingRight: 10, gap: indicator ? 15 : item.icon ? 9 : 0,
            alignItems: 'center', justifyContent: 'start' },
          interactive: false, pointerEvents: 'none', children: contentChildren,
        }),
      ];
      const node = navigationButton({
        key: rowKey, entry,
        style: { width: rw, height: rowH - 2, clip: true, overflow: 'hidden',
          display: 'flex', flexDirection: 'row', alignItems: 'center' },
        reducedMotion: props.reducedMotion ?? false, children: rowChildren,
      });
      actions.push(node);
      const rowChildrenOwned = [node];
      if (i < entries.length - 1) {
        const separator = control.decoration(SpectrumFoundation.rect(`${key}:separator:${id}`,
          12, rowH - 2, rw - 24, 1, 0, p.border));
        rowChildrenOwned.push(separator); decorations.push(separator);
      }
      rows.push(ui.stack({ key: `${key}#row:${id}`, style: { width: rw, height: rowH, flexShrink: 0 },
        interactive: false, pointerEvents: 'none', children: rowChildrenOwned }));
    });
    const gridColumn = viewColumn({ key: `${key}:rows`, x: 6, y: 6, width: rw, height: h - 12, children: rows });
    children.push(gridColumn);
    return viewSurface({ key, width: w, height: h, children, actions, decorations,
      shells: [gridColumn, ...rows] });
  }
}
