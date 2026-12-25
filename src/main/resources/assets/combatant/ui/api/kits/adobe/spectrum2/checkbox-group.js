/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractSelectionComponent } from '../../common/abstract.js';
import { ui } from '../../../ui.js';
import { SpectrumFoundation } from './foundation.js';
import { SpectrumCheckbox } from './checkbox.js';
import { choices, choiceTracks, choiceGrid, fieldSurface } from './selection-group-presentation.js';

function field(props) {
  const entries = choices(props, 'multiple', props.selectedIds);
  const width = Math.max(90, ui.num(props.width, 360));
  const frame = choiceTracks(entries.length, width, 40, 114, props.orientation === 'horizontal',
    0, Math.max(0, ui.num(props.gap, 4)));
  const help = props.invalid ? ui.str(props.errorMessage, 'Select at least one option.') : ui.str(props.description, '');
  return { entries, frame, help, height: 51 + frame.height + (help ? 35 : 0) };
}

export class SpectrumCheckboxGroup extends AbstractSelectionComponent {
  static height(props={}) { return field(props).height; }
  static render(props={}) {
    const key = ui.str(props.key, 's2:checkbox-group'), p = SpectrumFoundation.colors(props.colors);
    const { entries, frame, help, height } = field(props);
    const necessity = props.required ? (props.necessityIndicator === 'label' ? ' (required)' : ' *') :
      props.optional ? ' (optional)' : '';
    const grid = choiceGrid(key, entries, frame, 0, 41, (item, view) => SpectrumCheckbox.render({
      label: ui.str(item.label, item.id), indeterminate: !!item.indeterminate,
      emphasized: !!props.emphasized, colors: p, ...view,
    }));
    return fieldSurface({ key, width: frame.width, height, label: ui.str(props.label, 'Options') + necessity,
      labelHeight: 30, palette: p, disabled: !!props.disabled, invalid: !!props.invalid,
      grid, help, helpY: 49 + frame.height });
  }
}
