/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
import { styleCascade } from '../../src/main/resources/assets/combatant/ui/api/style-cascade.js';
import { theme, type UiThemeScope } from '../../src/main/resources/assets/combatant/ui/api/theme.js';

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

const structural = styleCascade.define([
  { when: { classes: ['option'], parent: { classes: ['list'] }, ancestor: { scope: 'dense' } }, style: { padding: 8 } },
]);
ui.modify(ui.panel(), structural({ classes: ['option'], ancestors: [{ classes: ['list'] }, { scopes: ['dense'] }] }));
ui.modify(ui.panel(), structural.prepare({ classes: ['option'], ancestors: [{ classes: ['list'], scopes: ['dense'] }] })());
// @ts-expect-error parent selectors are simple, not recursively nested
styleCascade.define([{ when: { parent: { parent: {} } }, style: {} }]);
// @ts-expect-error the parent state remains a Boolean observation
styleCascade.define([{ when: { parent: { states: { selected: 'yes' } } }, style: {} }]);

const typed = styleCascade.define([
  { when: { type: 'panel', parent: { type: 'row' }, ancestor: { type: 'column' } }, style: { padding: 8 } },
]);
ui.modify(ui.panel(), typed({ type: 'panel', ancestors: [{ type: 'row' }, { type: 'column' }] }));
ui.modify(ui.panel(), typed.prepare({ type: 'panel', ancestors: [{ type: 'row' }] })());
// @ts-expect-error canonical native node type, not a JSX alias or arbitrary string
styleCascade.define([{ when: { type: 'PANEL' }, style: {} }]);
// @ts-expect-error ancestor type must be a canonical native node type
styleCascade.define([{ when: { ancestor: { type: 'custom-element' } }, style: {} }]);
// @ts-expect-error prepared type is part of the structural snapshot
typed.prepare({ type: 'invalid' });

const sized = styleCascade.define([
  { when: { size: { minWidth: 100 }, parent: { size: { maxHeight: 200 } } }, style: { padding: 8 } },
]);
ui.modify(ui.panel(), sized({ size: { width: 120, height: 90 }, ancestors: [{ size: { width: 300, height: 150 } }] }));
ui.modify(ui.panel(), sized.prepare({ ancestors: [{ size: { width: 300, height: 150 } }] })({}, { width: 120, height: 90 }));
// @ts-expect-error a size predicate requires at least one bound
styleCascade.define([{ when: { size: {} }, style: {} }]);
// @ts-expect-error native dimensions are numbers
styleCascade.define([{ when: { size: { minWidth: '100px' } }, style: {} }]);
// @ts-expect-error an explicit size requires both dimensions
sized({ size: { width: 100 } });
// @ts-expect-error current-node size belongs to selection, not preparation
sized.prepare({ size: { width: 100, height: 100 } });

declare const themeScope: UiThemeScope;
const themed = styleCascade.define([
  { when: { classes: ['action'], states: { selected: true } }, style: {
    padding: theme.ref('spacing', 'md'), backgroundColor: theme.ref('colors', 'accent'),
    boxShadow: { color: theme.ref('colors', 'border'), blur: theme.ref('spacing', 'sm') },
  } },
], { theme: themeScope });
ui.modify(ui.panel(), themed({ states: { selected: true } }));
// @ts-expect-error theme option must be a validated theme scope
styleCascade.define([], { theme: {} });
// @ts-expect-error unknown cascade option
styleCascade.define([], { palette: themeScope });
// @ts-expect-error resolver still requires declared context fields
themed({ states: { selected: 'yes' } });
