/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
import { message } from '../../src/main/resources/assets/combatant/ui/api/message.js';
const base = { key: 'notice', width: 320, height: 180 };
message.surface({ ...base, direction: 'row', media: ui.svg({ asset: 'user' }),
  heading: 'Title', body: 'Details', actions: ui.button({ onClick: 'retry' }),
  regionStyles: { heading: { width: 'fill' }, footer: { gap: 8 } } });
// @ts-expect-error only row/column direction
message.surface({ ...base, direction: 'stack' });
// @ts-expect-error fixed native extent required
message.surface({ ...base, width: 'fill' });
// @ts-expect-error root style belongs to contentStyle
message.surface({ ...base, regionStyles: { root: { gap: 8 } } });
// @ts-expect-error arbitrary lifecycle flags are not presentation inputs
message.surface({ ...base, open: true });
