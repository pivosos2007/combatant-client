/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { layout, type UiGridTemplate, type UiGridTrack } from '../../src/main/resources/assets/combatant/ui/api/layout.js';
import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';

const pattern = [24, 'auto', layout.track.minmaxFr(32,1)] as const satisfies readonly [UiGridTrack, ...UiGridTrack[]];
const columns = [12, layout.track.repeat(3,...pattern), layout.track.fr(2)] as const satisfies UiGridTemplate;
const rows: UiGridTemplate = layout.track.repeat(2, 'auto', 24);
const style = layout.grid({columns,rows,gap:4});
ui.modify(ui.panel(),style);
const select = layout.responsive({flow:{direction:'column'}}, [{minWidth:200,layout:{grid:{columns,rows}}}]);
ui.modify(ui.panel(),select(300));
ui.modify(ui.panel(),layout.adaptive({},[{minHeight:50,layout:{grid:{columns}}}])(300,80));
layout.flow({direction:'horizontal',align:'fill',justify:'space-between'})(ui.panel());
layout.flow({direction:'row',wrap:'wrap',lineGap:4,justify:'space-around',alignContent:'space-evenly'})(ui.panel());
layout.grid({columns,align:'middle',justify:'space-around'})(ui.panel());
layout.viewport('auto')(ui.scroll());
layout.position({mode:'static'})(ui.panel());
layout.responsiveFlow({direction:'vertical'},[{minWidth:100,flow:{direction:'x'}}])(100)(ui.panel());
// @ts-expect-error native layout does not yet support flex-wrap/reverse
layout.flow({direction:'row-reverse'});
// @ts-expect-error baseline is not admitted by the native layout
layout.grid({columns,align:'baseline'});
// @ts-expect-error anchors are not admitted by relative positioning
layout.position({mode:'relative',left:2});
// @ts-expect-error native layout does not support sticky positioning
layout.position({mode:'sticky'});
// @ts-expect-error pattern must not be empty
layout.track.repeat(2);
// @ts-expect-error only fixed integer counts, not dynamic policies
layout.track.repeat('auto-fit', '1fr');
// @ts-expect-error no boolean track
layout.track.repeat(2, true);
// @ts-expect-error a track is not an arbitrary descriptor
layout.track.repeat(2, {fr:1});
// @ts-expect-error no nested arrays; concatenate compiled track strings
layout.grid({columns:[[12, 'auto']]});
