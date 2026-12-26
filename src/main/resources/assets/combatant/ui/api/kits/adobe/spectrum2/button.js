/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractActionComponent } from '../../common/abstract.js';

import { ui } from '../../../ui.js';
import { control } from '../../../control.js';
import { SpectrumFoundation } from './foundation.js';
import { kitMotions, textStyle } from '../../common/base.js';

const SIZE_MAP = Object.freeze({
  XS: 32, S: 32, M: 40, L: 48, XL: 56,
  small: 32, medium: 40, large: 48, extraLarge: 56,
});

const BUTTON_MOTIONS = Object.freeze({
  hover: kitMotions.hover, press: kitMotions.press, focus: kitMotions.focus,
});
const EMPTY_PROPS = Object.freeze({});
const BUTTON_STATES = [Object.freeze({ disabled: false }), Object.freeze({ disabled: true })];

function buttonView(props, semantic) {
  const key = ui.str(props.key, 's2:button');
  const p = SpectrumFoundation.colors(props.colors);
  const variant = ui.str(props.variant, 'primary');
  const outline = props.fillStyle === 'outline' || (props.fillStyle === undefined && props.outline === true);
  const requestedSize = ui.str(props.size, 'M');
  const height = Object.hasOwn(SIZE_MAP, requestedSize) ? SIZE_MAP[requestedSize] : SIZE_MAP.M;
  const width = Math.max(height, ui.num(props.width, 132));
  const radius = height / 2;
  const disabled = props.disabled === true;
  const fill = outline ? '#00000000' : disabled ? p.disabledSurface
    : variant === 'accent' || variant === 'premium' || variant === 'genai' ? p.accent
      : variant === 'negative' ? p.danger
        : variant === 'secondary' ? p.raised : p.text;
  const foreground = outline
    ? disabled ? p.disabled : variant === 'negative' ? p.danger : p.text
    : disabled ? p.disabled : variant === 'accent' || variant === 'negative' ||
      variant === 'premium' || variant === 'genai' ? p.onAccent : p.background;
  const border = outline ? disabled ? p.disabled : variant === 'negative' ? p.danger
    : variant === 'secondary' ? p.border : p.text : undefined;
  const stateColor = variant === 'accent' || variant === 'negative' ||
    variant === 'premium' || variant === 'genai' ? '#FFFFFFFF' : '#FF000000';
  const label = ui.text({
    key: `${key}:label`, text: ui.str(props.label, 'Button'), color: foreground, interactive: false,
    verticalAlign: 'center',
    style: ui.absolute(12, 0, Math.max(8, width - 24), height, textStyle({
      size: height >= 48 ? 17 : 15, strong: true, color: foreground, align: 'center',
    })),
  });
  const children = [
    SpectrumFoundation.rect(`${key}:container`, 0, 0, width, height, radius, fill, border, outline ? 1.5 : 0),
    SpectrumFoundation.rect(`${key}:state`, 0, 0, width, height, radius, '#00000000', undefined, 0, {
      stateSource: 'parent',
      fillReactive: { base: stateColor, alphaBase: 0, alphaTerms: disabled ? {} : { hover: .10, press: .17 } },
    }),
    label,
  ];
  return { key, width, height, disabled, cursor: SpectrumFoundation.cursor(disabled), children };
}

export function buttonPresentation(props, semantic = false) {
  const view = buttonView(props, semantic);
  return {
    style: { width: view.width, height: view.height, flexShrink: 0, cursor: view.cursor },
    children: view.children,
  };
}

/** Shared action root for new compositions; input and motion ownership are in control. */
export const SpectrumSemanticButton = control.defineButton('spectrum2:button', 'action', {
  motions: BUTTON_MOTIONS,
  present(props, scope) {
    // Child keys use the caller-local component key; scope.key is the reserved semantic chain.
    const local = scope.localKey || ui.str(props.key, 's2:button');
    return buttonPresentation({ ...props, key: local }, true);
  },
});

export class SpectrumButton extends AbstractActionComponent {
  static render(props = EMPTY_PROPS) {
    const view = buttonView(props, false);
    return ui.button({
      key: view.key,
      style: { width: view.width, height: view.height, flexShrink: 0, cursor: view.cursor },
      interactive: true, disabled: view.disabled,
      stateValues: BUTTON_STATES[view.disabled ? 1 : 0],
      stateMotions: BUTTON_MOTIONS,
      ...(!view.disabled && typeof props.onClick === 'string' && props.onClick.trim()
        ? { onClick: props.onClick } : {}),
      children: view.children,
    });
  }
}
