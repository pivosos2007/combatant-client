/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { environment as env } from '../../src/main/resources/assets/combatant/ui/api/environment.js';
import { choice } from '../../src/main/resources/assets/combatant/ui/api/choice.js';
import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
import type { UiThemeScope } from '../../src/main/resources/assets/combatant/ui/api/theme.js';
const k = env.keys;
const amount = env.key('amount', 1, value => {
  if (typeof value !== 'number') throw new TypeError('number');
  return value;
});
const parent = env.derive(env.root, env.bind(amount, 4), env.bind(k.direction, 'rtl'));
const n: number = env.read(parent, amount);
const dir: 'ltr' | 'rtl' = env.read(parent, k.direction);
const lang: string | undefined = env.read(parent, k.locale);
const palette: UiThemeScope | undefined = env.read(parent, k.theme);
const insets = env.read(parent, k.safeArea);
void [n, dir, lang, palette, insets];
const Choice = choice.define('env:choice', 'single', { present: () => ({}) });
const result = env.provide(parent, [env.bind(k.readOnly, true)], scope =>
  Choice({ items: [{ id: 'a', onClick: 'choose' }], selected: 'a', ...env.control(scope) }));
ui.panel({ children: result });
// @ts-expect-error numeric key cannot be widened by a mismatched binding
env.bind(amount, '4');
// @ts-expect-error scope is opaque
env.read({}, amount);
// @ts-expect-error plain objects are not bindings
env.derive(parent, { key: amount, value: 1 });
// @ts-expect-error direction has exact literals
env.bind(k.direction, 'vertical');
// @ts-expect-error complete safe area required
env.bind(k.safeArea, { top: 0 });
// @ts-expect-error only controlled flags
env.control(parent, { selected: true });
// @ts-expect-error unvalidated theme object
env.bind(k.theme, {});
