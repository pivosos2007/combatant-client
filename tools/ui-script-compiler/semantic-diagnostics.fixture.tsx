/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

// Deliberately invalid probe for semantic-types.test.mjs; not part of the fixture suite.
import { ui, type UiSurfaceMaterials } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
import { visualization } from '../../src/main/resources/assets/combatant/ui/api/visualization.js';
import { paint } from '../../src/main/resources/assets/combatant/ui/api/paint.js';

export const missingLabel = visualization.chart({ key: 'bad', width: 100, height: 40, historySlots: 4,
  yDomain: [0, 1], series: [{ key: 'a', label: 'A', values: [.1], stroke: paint.solid('#FF3399FF') }] });
export const badStyle = ui.shape({ key: 'bad-style', shape: 'primitive', style: { materialMode: 'voronoi' } });
export const badRevision: UiSurfaceMaterials = { revision: '1', entries: [] };
export const badJsx = <text text={42}>invalid</text>;
