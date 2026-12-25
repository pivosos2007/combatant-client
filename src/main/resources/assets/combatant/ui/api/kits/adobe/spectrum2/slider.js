/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractFieldComponent } from '../../common/abstract.js';

/* Spectrum 2-inspired implementation; not Adobe source code. */
import { ui } from '../../../ui.js';
import { slider } from '../../../slider.js';
import { range } from '../../../range.js';
import { kitMotions } from '../../common/base.js';
import { SpectrumFoundation } from './foundation.js';

function sliderLayers(key, props, projection, palette) {
  const width = Math.max(170, ui.num(props.width, 420));
  const min = ui.num(props.min, 0), max = Math.max(min, ui.num(props.max, 100));
  const { value, fraction } = projection ?? range.project(ui.num(props.value, min), min, max);
  const disabled = !!props.disabled;
  const left = 12, trackWidth = width - 24, thumbX = left + trackWidth * fraction;
  const children = [
    SpectrumFoundation.text(`${key}:label`, props.label || 'Amount', 0, 0, width - 70, 28,
      { size: 17, strong: true, color: disabled ? palette.disabled : palette.text }),
    SpectrumFoundation.text(`${key}:value`, ui.str(props.valueLabel, String(Math.round(value))),
      width - 75, 0, 75, 28, { size: 16, align: 'right',
        color: disabled ? palette.disabled : palette.muted }),
    SpectrumFoundation.rect(`${key}:track`, left, 47, trackWidth, 5, 2.5, palette.raised),
    SpectrumFoundation.rect(`${key}:fill`, left, 47, trackWidth * fraction, 5, 2.5,
      disabled ? palette.disabled : palette.accent),
    SpectrumFoundation.rect(`${key}:thumb`, thumbX - 10, 39, 20, 20, 10,
      disabled ? palette.disabled : palette.text,
      disabled ? undefined : palette.accent, disabled ? 0 : 2),
  ];
  return {
    width, height: 68, disabled, children,
    style: { width, height: 68, cursor: SpectrumFoundation.cursor(disabled) },
  };
}

/**
 * Semantic slider control over the shared activation/drag contract. Pointer
 * capture and value edits remain host-owned through slider.drag; this only
 * supplies the Spectrum track/thumb presentation.
 */
export const SpectrumSliderControl = slider.define('spectrum2:slider', {
  present: (props, projection, scope) => {
    const palette = SpectrumFoundation.colors(props.colors);
    const local = scope.localKey || ui.str(props.key, 's2:slider');
    const view = sliderLayers(local, props, projection, palette);
    return { style: view.style, children: view.children };
  },
});

export class SpectrumSlider extends AbstractFieldComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 's2:slider');
    const palette = SpectrumFoundation.colors(props.colors);
    const min = ui.num(props.min, 0), max = Math.max(min, ui.num(props.max, 100));
    const projection = range.project(ui.num(props.value, min), min, max);
    const view = sliderLayers(key, props, projection, palette);
    return ui.button({ key, style: view.style,
      interactive: true, disabled: view.disabled,
      stateValues: { disabled: view.disabled },
      stateMotions: { hover: kitMotions.hover, press: kitMotions.press },
      ...(view.disabled || typeof props.onClick !== 'string' || !props.onClick.trim()
        ? {} : { onClick: props.onClick }),
      children: view.children });
  }
}
