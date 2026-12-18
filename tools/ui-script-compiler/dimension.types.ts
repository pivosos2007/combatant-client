/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { dimension as d } from '../../src/main/resources/assets/combatant/ui/api/dimension.js';
import { layout } from '../../src/main/resources/assets/combatant/ui/api/layout.js';
import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
import type { UiLength } from '../../src/main/resources/assets/combatant/ui/api/dimension.js';

const width = d.add(d.dp(20), d.scale(d.dp(8), 2));
const nativeWidth: number = d.extent(width);
const relative: `${number}%` = d.extent(d.min(d.percent(75), d.percent(80)));
const mixed: UiLength = Math.random() > .5 ? width : d.percent(100);
const nativeMixed: number | `${number}%` = d.extent(mixed);
ui.modify(ui.panel(), d.frame({ width, minWidth: d.dp(16), height: 'fit', flexBasis: d.percent(50) }));
ui.modify(ui.panel(), layout.grid({ columns: [d.track(width), d.track(d.fr(2))] }));
void [nativeWidth, relative, nativeMixed];
// @ts-expect-error units may not be mixed
d.add(width, d.percent(10));
// @ts-expect-error fractional track weight is not a frame length
d.frame({ width: d.fr(1) });
// @ts-expect-error ratio is dimensionless
d.frame({ aspectRatio: d.dp(1) });
// @ts-expect-error percentage track is not admitted
d.track(d.percent(50));
// @ts-expect-error forged quantity has no provenance
d.extent({ unit: 'dp', value: 1 });
