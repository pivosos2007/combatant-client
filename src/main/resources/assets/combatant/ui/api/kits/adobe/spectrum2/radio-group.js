/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractSelectionComponent } from '../../common/abstract.js';
import { ui } from '../../../ui.js';
import { SpectrumFoundation } from './foundation.js';
import { SpectrumRadio } from './radio.js';
import { choices, choiceTracks, choiceGrid, fieldSurface } from './selection-group-presentation.js';

export class SpectrumRadioGroup extends AbstractSelectionComponent {
  static render(props={}) {
    const key = ui.str(props.key, 's2:radio-group'), p = SpectrumFoundation.colors(props.colors);
    const width = Math.max(145, ui.num(props.width, 380));
    const entries = choices(props, 'single', props.selectedId == null ? [] : [props.selectedId]);
    const frame = choiceTracks(entries.length, width, 38, 136, props.orientation === 'horizontal', 0, 5);
    const grid = choiceGrid(key, entries, frame, 0, 39, (item, view) => SpectrumRadio.render({
      label: ui.str(item.label, item.id), emphasized: !!props.emphasized, colors: p, ...view,
    }));
    const help = props.invalid ? ui.str(props.errorMessage, 'Select an option.') : ui.str(props.description, '');
    return fieldSurface({ key, width, height: 42 + (entries.length ? 5 + frame.height : 0) + (help ? 32 : 0),
      label: ui.str(props.label, 'Options') + (props.required ? ' *' : props.optional ? ' (optional)' : ''),
      labelHeight: 29, palette: p, disabled: !!props.disabled, invalid: !!props.invalid,
      grid, help, helpY: 43 + (entries.length ? 5 + frame.height : 0), helpHeight: 25 });
  }
}
