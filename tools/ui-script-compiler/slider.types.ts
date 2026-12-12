/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { slider, type UiSliderProps } from '../../src/main/resources/assets/combatant/ui/api/slider.js';
import type { UiValueControlProps } from '../../src/main/resources/assets/combatant/ui/api/control.js';
import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
const Slider = slider.define<{label: string}>('numeric', {
  present: (props, projection, scope) => ({children: ui.text({key: scope.localKey,
    text: props.label + String(projection.value) + String(projection.fraction)})}),
});
const props: UiSliderProps = {value: 7, min: 0, max: 10, onClick: 'activate'};
const common: UiValueControlProps<number> = props;
Slider({...props, label:'Size', key:'slider'});
// @ts-expect-error null is not a slider display value
Slider({...props, value:null, label:'Size'});
// @ts-expect-error bounds belong to the controlled snapshot
Slider({...common, label:'Size', onClick:'activate'});
// @ts-expect-error only primary activation is supported
Slider({...props, label:'Size', onSecondaryClick:'other'});
// @ts-expect-error exact i64 values cannot be implicitly coerced into binary64 controls
Slider({...props, label:'Size', value:1n});
