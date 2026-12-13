/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { navigationRoute, type UiNavigationRouteItem } from '../../src/main/resources/assets/combatant/ui/api/navigation-route.js';

type Route = UiNavigationRouteItem<{ readonly id: string; readonly label: string }>;
const routes: readonly Route[] = [{ id: 'home', label: 'Home', expanded: true, children: [{ id: 'docs', label: 'Docs' }] }];
const rows = navigationRoute.hierarchy(routes, { selected: 'docs' });
const label: string = rows[0].item.label;
const visible: boolean = rows[0].visible;
const projection = navigationRoute.path(routes, { width: 200, measure: item => item.label.length * 8 + 22 });
for (const cell of projection.visible) {
  if (cell.kind === 'route') {
    const id: string = cell.entry.key;
    const current: boolean = cell.current;
    void id; void current;
  } else {
    // @ts-expect-error Overflow is not an artificial route item.
    cell.entry;
  }
}
// @ts-expect-error Read-side projection is immutable.
rows[0].open = false;
// @ts-expect-error Required preferred-width function.
navigationRoute.path(routes, { width: 200 });
// @ts-expect-error Boolean flag is not an expansion string.
navigationRoute.hierarchy([{ id: 'bad', expanded: 'yes' }]);
// @ts-expect-error No state mutation or history API.
navigationRoute.navigate('docs');
void label; void visible;
