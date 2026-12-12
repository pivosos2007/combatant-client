/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui, type UiInlineStyle, type UiNode } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
import { layout, type UiGridProfile } from '../../src/main/resources/assets/combatant/ui/api/layout.js';

const tracks = [layout.track.fixed(20), layout.track.auto(), layout.track.fr(2),
  layout.track.minmax(4, 12), layout.track.minmax(3, 'auto'), layout.track.minmaxFr(5, 1)] as const;
const grid: UiGridProfile = { columns: tracks, rows: [10, 'auto'], gap: 2, align: 'stretch' };
const style: UiInlineStyle = { gridTemplateColumns: '20 2fr', gridRow: 0, gridColumn: 'auto', columnSpan: 2 };
const direct: UiNode = ui.panel({ gridTemplateRows: 'none', style }, ui.shape({ gridColumn: 0, rowSpan: 1 }));
const jsx = <panel gridTemplateColumns="20 auto 2fr"><shape gridRow={0} columnSpan={2}/></panel>;
const select = layout.responsive({ grid }, [
  { minWidth: 100, layout: { flow: { direction: 'row' } } },
  { minWidth: 200, layout: { grid: { columns: [20, layout.track.fr(1)] }, gridItem: { row: 'auto' } } },
]);
select(80)(direct);
layout.adaptive({grid}, [{minHeight: 100, layout: {grid: {rows: 'none'}}}])(80,100)(direct);
layout.gridItem({ column: 'auto', columnSpan: 1 })(direct);
// @ts-expect-error Raw wire template is a string, not a mutable array.
ui.panel({ style: { gridTemplateColumns: tracks } });
// @ts-expect-error Placement coordinates are numbers or the exact auto reset.
ui.shape({ gridRow: '2' });
// @ts-expect-error Spans cannot use auto.
layout.gridItem({ rowSpan: 'auto' });
// @ts-expect-error Track weights must be numbers.
layout.track.fr('2');
// @ts-expect-error Boolean tracks are not part of the authoring contract.
layout.grid({ columns: [true] });
void jsx;

// The native container strategy is exclusive within each profile, not between profiles.
layout.profile({frame:{width:100},flow:{direction:'column'}});
layout.responsive({flow:{direction:'row'}},[{minWidth:100,layout:{flow:{gap:4}}}]);
layout.responsive({grid},[{minWidth:100,layout:{flow:{direction:'column'}}}]);
layout.adaptive({frame:{width:100}},[{maxWidth:100,layout:{grid}}]);
// @ts-expect-error Flow and grid cannot be declared in one base profile.
layout.profile({flow:{direction:'row'},grid});
// @ts-expect-error Flow and grid cannot be declared in one breakpoint override.
layout.responsive({grid},[{minWidth:100,layout:{flow:{direction:'row'},grid}}]);
// @ts-expect-error Flow and grid cannot be declared in one adaptive override.
layout.adaptive({grid},[{minWidth:100,layout:{flow:{gap:2},grid}}]);
