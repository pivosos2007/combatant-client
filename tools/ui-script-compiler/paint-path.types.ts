/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { paint, type UiPathPaint, type UiPathPaintOptions } from '../../src/main/resources/assets/combatant/ui/api/paint.js';
import { ui, type UiNode } from '../../src/main/resources/assets/combatant/ui/api/ui.js';

const strokeOnly: UiPathPaintOptions = { stroke: paint.solid('#FF3399FF'), strokeWidth: 2 };
const area: UiPathPaintOptions = { fill: paint.linear('#00000000', '#803399FF'), baselineValue: 0 };
const both: UiPathPaintOptions = { stroke: paint.linear('#00000000', '#803399FF'), fill: paint.solid('#223399FF'),
  strokeWidth: 1, baselineValue: 2 };
const paintProps: UiPathPaint = paint.path(both);
const path: UiNode = ui.path({ key: 'painted', values: [1, 2, 3], ...paintProps });
const paintedStroke: UiPathPaint = paint.path(strokeOnly);
const paintedArea: UiPathPaint = paint.path(area);

// @ts-expect-error path paint requires a stroke or fill fragment
paint.path({});
// @ts-expect-error baselineValue belongs to the area-fill branch
paint.path({ stroke: paint.solid('#ffffff'), baselineValue: 0 });
// @ts-expect-error corner paints are not path-progress paint
paint.path({ stroke: paint.corners('#ffffff', '#ffffff', '#ffffff', '#ffffff') });
// @ts-expect-error corner fills are not path-progress paint
paint.path({ fill: paint.corners('#ffffff', '#ffffff', '#ffffff', '#ffffff') });
// @ts-expect-error unknown path paint options are rejected
paint.path({ stroke: paint.solid('#ffffff'), opacity: 0.5 });
// @ts-expect-error stroke width is numeric
paint.path({ stroke: paint.solid('#ffffff'), strokeWidth: '2' });
// @ts-expect-error baseline value is numeric
paint.path({ fill: paint.solid('#ffffff'), baselineValue: '0' });
// @ts-expect-error path paint result is immutable
paintProps.stroke = '#FFFFFFFF';
void [path, paintedStroke, paintedArea];
