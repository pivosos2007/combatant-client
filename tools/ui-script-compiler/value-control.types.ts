/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import type { UiValueControlProps } from '../../src/main/resources/assets/combatant/ui/api/control.js';
import { stepper, type UiStepperProps } from '../../src/main/resources/assets/combatant/ui/api/stepper.js';
import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';

const input: UiStepperProps = {value: null, canIncrement: true, canDecrement: false,
  onIncrement: 'inc', onDecrement: 'dec', readOnly: false};
const base: UiValueControlProps<number | null> = input;
const text: UiValueControlProps<string> = {value: 'text', readOnly: true};
const wide: UiValueControlProps<bigint> = {value: 9223372036854775807n};
const Stepper = stepper.define('typed', {
  presentValue: props => ui.text({text: String(props.value)}),
  presentStep: props => ({children: ui.text({text: props.direction})}),
});
Stepper({...input, key: 'one'});
// @ts-expect-error null is not permitted in this value family
const invalidText: UiValueControlProps<string> = {value: null};
// @ts-expect-error native stepper still requires binary64 rather than i64
const invalidNumber: UiStepperProps = {...input, value: wide.value};
// @ts-expect-error stepper availability belongs to the host
Stepper({...base, key:'missing'});
// @ts-expect-error fixed inline arrangement
Stepper({...input, key:'inline', stepGroupStyle:{width:10}});
const Stacked = stepper.define('stacked', {arrangement:'stacked',
  presentValue: props => ui.text({text: String(props.value)}),
  presentStep: props => ({children: ui.text({text: props.direction})}),
});
Stacked({...input, key:'stacked', stepGroupStyle:{width:10}});
