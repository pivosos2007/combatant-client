/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { materials } from '../../src/main/resources/assets/combatant/ui/api/materials.js';
import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';

const family = materials.define({
  id: 'test:tsx-typed-family',
  parameters: [
    { name: 'mode', unit: 'VALUE', kind: 'int', defaultValue: -2, range: [-2, 3] },
    { name: 'axis', unit: 'SCALAR', kind: 'vec3', defaultValue: [0, 0.5, 1], range: [0, 1] },
  ],
  defaultInputs: { lighting: 'NONE', explicitBackdrop: false, materialTexture: false },
});
const Panel = () => ui.panel({ key: 'typed-material', style: { backgroundColor: '#ffffff' } });
const panelJsx = <panel key="typed-material" style={{ backgroundColor: '#ffffff' }}>
  <shape intrinsicWidth={20} intrinsicHeight={10} />
</panel>;
const node = ui.modify(ui.panel({ key: 'typed-material', style: { backgroundColor: '#ffffff' } }),
  family.background({ mode: -2, axis: [0, 0.5, 1] }));
const shape = ui.modify(ui.shape({ key: 'shape', intrinsicWidth: 20, intrinsicHeight: 10 }),
  family.shape({ mode: 0, axis: [1, 0.5, 0] }));
// @ts-expect-error vec3 override requires exactly three components
family.background({ axis: [0, 1] });
// @ts-expect-error shape modifier uses the same exact vec3 tuple contract
family.shape({ mode: 0, axis: [1, 0.5] });
// @ts-expect-error tuple results are readonly even through JSX-authored helper results
family.overrides({ axis: [0, 0.5, 1] }).axis![1] = 0;
void [Panel, panelJsx, node, shape];
