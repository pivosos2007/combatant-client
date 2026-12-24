/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
import { styleCascade } from '../../src/main/resources/assets/combatant/ui/api/style-cascade.js';
import { theme, type UiThemeScope } from '../../src/main/resources/assets/combatant/ui/api/theme.js';

declare const scope: UiThemeScope;
const rules = styleCascade.define([
  { when: {}, style: { padding: 4 } },
  { when: { states: { selected: true } }, style: {
    padding: theme.ref('spacing', 'md'), backgroundColor: theme.ref('colors', 'accent'),
    boxShadow: { color: theme.ref('colors', 'border'), blur: theme.ref('spacing', 'sm') },
  } },
], { theme: scope });
const jsx = <panel key="themed" style={{ padding: 2 }}>
  <text>content</text>
</panel>;
const selected = ui.modify(ui.panel({ key: 'themed', style: { padding: 2 } }), rules({ states: { selected: true } }));
// @ts-expect-error the selector still rejects non-Boolean observations
rules({ states: { selected: 1 } });
// @ts-expect-error the theme option requires a resolved scope
styleCascade.define([], { theme: theme.ref('spacing', 'md') });
void [jsx, selected];
