/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
import { paint } from '../../src/main/resources/assets/combatant/ui/api/paint.js';
import { visualization } from '../../src/main/resources/assets/combatant/ui/api/visualization.js';

export const ChartPanel = () => ui.panel({ key: 'chart-panel' },
  visualization.chart({ key: 'usage', label: 'Usage history', width: 240, height: 80, historySlots: 8,
    yDomain: [0, 100], series: [
      { key: 'cpu', label: 'CPU', values: [10, 30, 50], stroke: paint.solid('#FF3399FF') },
      { key: 'memory', label: 'Memory', values: [20, 40, 60], stroke: paint.solid('#FF67C58A') },
    ], yTicks: [{ value: 0, label: '0' }, { value: 100, label: '100' }] }),
  ui.text('CPU and memory'));

export const jsx = <panel key="chart-jsx">
  {visualization.chart({ key: 'jsx-chart', label: 'JSX chart', width: 120, height: 40, historySlots: 4,
    yDomain: [0, 1], series: [{ key: 'a', label: 'A', values: [.1, .2], stroke: paint.solid('#FF3399FF') }] })}
  <text>Legend</text>
</panel>;

// @ts-expect-error chart requires an accessible label
const missingLabel = visualization.chart({ key: 'bad', width: 100, height: 40, historySlots: 4,
  yDomain: [0, 1], series: [{ key: 'a', label: 'A', values: [.1], stroke: paint.solid('#FF3399FF') }] });
// @ts-expect-error chart series lack gap markers
const badSeries = visualization.chart({ key: 'bad', label: 'Bad', width: 100, height: 40, historySlots: 4, yDomain: [0, 1], series: [{ key: 'a', label: 'A', values: [.1, null], stroke: paint.solid('#FF3399FF') }] });
void [missingLabel, badSeries];
