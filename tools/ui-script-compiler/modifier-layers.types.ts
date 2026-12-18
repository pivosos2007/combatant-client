/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
import { layout } from '../../src/main/resources/assets/combatant/ui/api/layout.js';
import { modifierLayers } from '../../src/main/resources/assets/combatant/ui/api/modifier-layers.js';

const Box = modifierLayers.define('hud:box', [
  { name: 'inset', modifiers: [layout.spacing({ padding: 4 })] },
  { name: 'surface', style: { background: '#ff112233' } },
]);
const child = ui.text({ key: 'label' }, 'FPS');
Box({ key: 'fps', children: child, styles: { surface: { opacity: .8 } } });
// @ts-expect-error layer names are inferred from the declaration
Box({ key: 'fps', children: child, styles: { unknown: {} } });
// @ts-expect-error each invocation requires a stable owner key
Box({ children: child });
// @ts-expect-error exactly one normalized content root
Box({ key: 'fps', children: [child] });
// @ts-expect-error slots cannot replace owned layer children
Box({ key: 'fps', children: child, slots: { content: child } });
// @ts-expect-error a modifier is a function
modifierLayers.define('invalid', [{ name: 'surface', modifiers: [1] }]);
