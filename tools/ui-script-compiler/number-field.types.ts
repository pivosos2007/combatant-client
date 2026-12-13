/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { numberField, stepper, type UiNumberFieldProps } from '../../src/main/resources/assets/combatant/ui/api/stepper.js';
import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
const Field = numberField.define<{label: string}>('field', {
  arrangement: 'stacked',
  presentValue: (props, scope) => ({children: ui.text({key: scope.localKey, text: props.label + props.text})}),
  presentStep: props => ({children: ui.text({text: props.direction + props.stepper.text})}),
});
const props: UiNumberFieldProps = {value: null, text: '1e-', onFocus: '@mounted.1.focus',
  onIncrement: '@mounted.1.inc', onDecrement: '@mounted.1.dec', canIncrement: false, canDecrement: false};
Field({...props, label:'Size', stepGroupStyle:{width:20}});
// @ts-expect-error no automatic number-to-text coercion
Field({...props, label:'Size', text:1});
// @ts-expect-error no implicit BigInt conversion to a binary64 value
Field({...props, label:'Size', value:1n});
const Inline = numberField.define('inline', {presentValue: p => ({children: p.text}), presentStep: () => ({})});
// @ts-expect-error inline layout has no step group
Inline({...props, stepGroupStyle:{width:20}});
// @ts-expect-error a passive stepper cannot return a button presentation object as its value node
stepper.define('passive', {presentValue: () => ({children:'text'}), presentStep: () => ({})});
