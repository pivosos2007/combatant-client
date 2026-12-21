/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { materials, type UiMaterialResolvedValue } from '../../src/main/resources/assets/combatant/ui/api/materials.js';
import { ui, type UiMaterialMetadata, type UiMaterialParameterMetadata, type UiNode } from '../../src/main/resources/assets/combatant/ui/api/ui.js';

const family = materials.define({
  id: 'test:family', parameters: [
    { name: 'strength', unit: 'FRACTION', kind: 'float', defaultValue: .5, range: [0, 1] },
    { name: 'tint', unit: 'ARGB', kind: 'argb', defaultValue: -1, range: null },
    { name: 'enabled', unit: 'VALUE', kind: 'bool', defaultValue: true, range: null },
  ], defaultInputs: { lighting: 'NONE', explicitBackdrop: false, materialTexture: false },
});
const decoded = family.overrides({ strength: .25, tint: '#80123456', enabled: false });
const amount: number | undefined = decoded.strength;
const color: number | undefined = decoded.tint;
const enabled: boolean | undefined = decoded.enabled;
// @ts-expect-error a normalized ARGB value is not a string
const invalidColor: string | undefined = decoded.tint;
// @ts-expect-error a normalized boolean cannot become a numeric parameter
const invalidFlag: number | undefined = decoded.enabled;
void amount; void color; void enabled; void invalidColor; void invalidFlag;
family.overrides();
// @ts-expect-error unknown family parameter
family.overrides({ texture: 'other' });
// @ts-expect-error incompatible parameter type
family.overrides({ strength: '0.5' });
// @ts-expect-error boolean is not a number
family.overrides({ enabled: 0 });
// @ts-expect-error immutable output
family.overrides({ strength: 1 }).strength = 0;
// @ts-expect-error metadata is detached and readonly
family.metadata.defaultInputs.explicitBackdrop = true;
function dynamic(metadata: UiMaterialMetadata) {
  // A dynamic descriptor has runtime names and still receives strict runtime validation.
  const decoded = materials.define(metadata).overrides({ any: 1 });
  const value: UiMaterialResolvedValue<UiMaterialParameterMetadata> | undefined = decoded.any;
  return value;
}
void dynamic;

const background: UiNode = ui.modify(ui.panel({ style: { backgroundColor: '#ffffff' } }),
  family.background({ strength: .25, tint: '#80123456', enabled: false }));
ui.modify(background, ui.styleModifier({ padding: 2 }));
ui.modify(ui.panel(), family.background());
// @ts-expect-error a modifier cannot select a native resource or family
family.background({ texture: 'foreign' });
// @ts-expect-error wrong parameter kind
family.background({ enabled: 1 });
// @ts-expect-error scalar text is not a float override
family.background({ strength: '0.5' });
