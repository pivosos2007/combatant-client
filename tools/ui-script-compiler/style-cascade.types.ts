/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
import { styleCascade } from '../../src/main/resources/assets/combatant/ui/api/style-cascade.js';

const resolve = styleCascade.define([
  { when: {}, style: { padding: 4 } },
  { when: { classes: ['action'], states: { selected: true }, ancestor: { scope: 'compact' } }, style: { paddingX: 8 } },
] as const);
const modifier = resolve({ classes: ['action'], states: { selected: true }, ancestors: [{ scopes: ['compact'] }] });
ui.modify(ui.panel(), modifier, ui.styleModifier({ paddingLeft: 12 }));
// @ts-expect-error observed state is boolean
resolve({ states: { selected: 'yes' } });
// @ts-expect-error context scopes are explicit lists
resolve({ scope: 'compact' });
// @ts-expect-error ancestor nesting is not supported
styleCascade.define([{ when: { ancestor: { ancestor: {} } }, style: {} }]);
// @ts-expect-error unknown selector field
styleCascade.define([{ when: { pseudo: 'hover' }, style: {} }]);
// @ts-expect-error unsupported inline style field
styleCascade.define([{ when: {}, style: { missingStyle: 1 } }]);

const prepared = resolve.prepare({ classes: ['action'], ancestors: [{ scopes: ['compact'] }] });
ui.modify(ui.panel(), prepared({ selected: true }));
ui.modify(ui.panel(), prepared());
// @ts-expect-error current-node state belongs to selection, not preparation
resolve.prepare({ states: { selected: true } });
// @ts-expect-error observations must be boolean
prepared({ selected: 'yes' });
// @ts-expect-error ancestors must be a fixed snapshot
prepared({ ancestors: [] });
