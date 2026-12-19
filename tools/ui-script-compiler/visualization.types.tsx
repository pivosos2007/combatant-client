/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
import { paint } from '../../src/main/resources/assets/combatant/ui/api/paint.js';
import { visualization } from '../../src/main/resources/assets/combatant/ui/api/visualization.js';

export const SparklinePanel = () => ui.panel({ key: 'panel' },
  visualization.sparkline({ key: 'cpu', label: 'CPU load', width: 120, height: 32, values: [1, 2, 3],
    historySlots: 8, yDomain: [0, 4], stroke: paint.solid('#FF3399FF') }),
  visualization.gauge({ key: 'load', label: 'Load', value: 50, size: 48, thickness: 6,
    track: '#FF334455', fill: '#FF3399FF' }),
  ui.text('CPU'));

export const jsx = <panel key="jsx">
  <vector viewBox={[0, 0, 8, 4]} yAxis="up">
    <path values={[1, 2, 3]} historySlots={8} stroke="#FF3399FF" interactive={false} pointerEvents="none" />
  </vector>
  <text>CPU load</text>
  {visualization.gauge({ key: 'load', label: 'Load', value: 50, size: 48, thickness: 6,
    track: '#FF334455', fill: '#FF3399FF' })}
</panel>;

// @ts-expect-error a viewBox tuple requires exactly four numbers
const badViewBox = <vector viewBox={[0, 0, 8]} />;
// @ts-expect-error null gap markers are rejected by the path declaration as well
const badPath = <path values={[1, null, 3]} />;
// @ts-expect-error node events are not a sparkline authoring option
const badSpark = visualization.sparkline({ key: 'bad', label: 'Bad', width: 10, height: 10, values: [1, 2], historySlots: 2, yDomain: [0, 1], stroke: paint.solid('#FF3399FF'), events: {} });
void [badViewBox, badPath, badSpark];
