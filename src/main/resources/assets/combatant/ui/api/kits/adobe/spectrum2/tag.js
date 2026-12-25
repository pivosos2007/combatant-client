/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractActionComponent } from '../../common/abstract.js';

/* Spectrum 2-inspired implementation; not Adobe source code. */
import { ui } from '../../../ui.js';
import { SpectrumFoundation } from './foundation.js';
import { labelSurface, labelText } from './label-presentation.js';
import { kitMotions } from '../../common/base.js';

export class SpectrumTag extends AbstractActionComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 's2:tag'), p = SpectrumFoundation.colors(props.colors);
    const label = ui.str(props.label, 'Tag');
    const width = Math.max(48, ui.num(props.width, Math.max(58, label.length * 7 + 22)));
    const selected = props.selected === true, disabled = props.disabled === true;
    const interactive = typeof props.onClick === 'string' && props.onClick.trim().length > 0;
    const fill = disabled ? p.disabledSurface : selected ? p.accent : p.raised;
    const color = disabled ? p.disabled : selected ? p.onAccent : p.text;
    const border = selected && !disabled ? p.accent : p.border;
    const surface = labelSurface(key, {
      width, height: 28, paddingX: 8, backgroundColor: fill,
      borderColor: border, borderWidth: 1, borderRadius: 6, justifyContent: 'center',
    }, labelText('text', label, { size: 14, color, align: 'center', height: 28, fill: true }),
    undefined, { content: { flexGrow: 1 } });
    if (!interactive) return surface;
    const content = surface.children[0];
    return ui.button({
      key, style: { width, height: 28, display: 'flex', flexDirection: 'row',
        alignItems: 'center', justifyContent: 'center', cursor: SpectrumFoundation.cursor(disabled) },
      interactive: true, disabled, stateValues: { selected, disabled },
      stateMotions: { hover: kitMotions.hover, press: kitMotions.press, selected: kitMotions.selected,
        focus: kitMotions.focus },
      ...(disabled ? {} : { onClick: props.onClick }),
      children: [{ ...content, key: 'label' }],
    });
  }
}
