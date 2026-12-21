/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { ui, type UiShapeNode } from '../../src/main/resources/assets/combatant/ui/api/ui.js';

const shape: UiShapeNode = ui.shape({ key: 'material-shape', shape: 'primitive', materialMode: 'voronoi',
  materialAccent: '#FF123456', materialRoughness: .4, glassOptics: 'etched-glass', glassTint: '#80FFFFFF',
  iceSeed: 3, structureMode: 'voronoi', structureCellSize: 12, structureDepth: 2 });
const generic: UiShapeNode = ui.shape({ key: 'generic', style: { liquidGlass: true, opacity: .5 } });

// @ts-expect-error material fields are shape props, not inline style fields
ui.shape({ key: 'bad', style: { materialMode: 'voronoi' } });
// @ts-expect-error glass options are shape props, not inline style fields
ui.shape({ key: 'bad', style: { glassOptics: 'etched-glass' } });
// @ts-expect-error ice options are shape props, not inline style fields
ui.shape({ key: 'bad', style: { iceSeed: 3 } });
// @ts-expect-error structure options are shape props, not inline style fields
ui.shape({ key: 'bad', style: { structureMode: 'voronoi' } });
// @ts-expect-error material fields are not box style properties either
ui.panel({ key: 'bad', style: { materialMode: 'voronoi' } });
// @ts-expect-error material fields belong to shape props, not panel top-level props
ui.panel({ key: 'bad', materialMode: 'voronoi' });
void [shape, generic];
