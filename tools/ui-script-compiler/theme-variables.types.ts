/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { theme, type UiThemeDefinition, type UiThemeColor, type UiThemeScope } from '../../src/main/resources/assets/combatant/ui/api/theme.js';
import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
import { styleSlots } from '../../src/main/resources/assets/combatant/ui/api/style-slots.js';

declare const base: Omit<UiThemeDefinition, 'variables'>;
const scope = theme.define({ ...base, variables: { pad: theme.ref('spacing', 'md'),
  accent: theme.ref('colors', 'accent'), font: theme.ref('typography', 'body', 'fontSize'), enabled: true, duration: 180 } });
const color: UiThemeColor = scope.variables.accent;
const padding: number = scope.variables.pad;
const enabled: boolean = scope.variables.enabled;
const general: UiThemeScope = scope;
const child = theme.derive(scope, { variables: { pad: 12, enabled: false, accent: '#ff123456', duration: theme.ref('spacing', 'lg') } });
const modifier = theme.modifier(child, s => ({ padding: s.variables.pad, fontSize: s.variables.font }));
ui.modify(ui.panel({ key: 'sample' }), modifier);
const recipe = theme.recipe(child, s => ({ base: { padding: s.variables.pad }, variants: { density: { compact: { paddingX: 2 }, regular: {} } } }));
recipe({ density: 'compact' });
styleSlots.define({ slots: ['root', 'label'], base: { root: { padding: padding }, label: { fontSize: child.variables.font } } });
// @ts-expect-error unknown role
theme.ref('spacing', 'large');
// @ts-expect-error wrong reference group
theme.ref('variables', 'pad');
// @ts-expect-error typography requires a numeric metric
theme.ref('typography', 'body', 'fontFamily');
// @ts-expect-error variable kind must stay numeric
theme.derive(scope, { variables: { pad: theme.ref('colors', 'accent') } });
// @ts-expect-error undeclared variable
theme.derive(scope, { variables: { unknown: 2 } });
// @ts-expect-error immutable variables
scope.variables.pad = 3;
// @ts-expect-error missing variable name
child.variables.missing;
// @ts-expect-error numeric token is not color
const wrong: UiThemeColor = scope.variables.pad;
// @ts-expect-error a scope without declared variables cannot introduce a variable on derive
theme.derive(theme.define(base), { variables: { added: 2 } });
