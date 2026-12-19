/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
import { environment as env } from '../../src/main/resources/assets/combatant/ui/api/environment.js';
import { styleTemplate } from '../../src/main/resources/assets/combatant/ui/api/style-template.js';

const template = styleTemplate.define('status', {
  slots: ['root', 'label'],
  base: { root: { padding: 4 } },
  variants: { size: { compact: { label: { fontSize: 10 } }, normal: {} }, tone: { neutral: {}, warning: {} } },
  defaults: { size: 'compact', tone: 'neutral' },
});
const binding = template.bind({
  base: { label: { fontSize: 14 } },
  variants: { tone: { warning: { root: { opacity: .8 } }, neutral: {} }, size: { normal: {}, compact: {} } },
  defaults: { tone: 'warning' },
});
const scope = env.derive(env.root, binding);
const recipe = template.forScope(scope);
ui.panel({ style: recipe({ size: 'normal' }).root });
ui.modify(ui.text('label'), recipe.modifiers({ tone: 'warning' }).label);
const reset = env.derive(scope, template.reset());
ui.panel({ style: template.forScope(reset)().root });
// @ts-expect-error unknown slot
recipe().missing;
// @ts-expect-error unknown axis option
recipe({ size: 'large' });
// @ts-expect-error every declared option must be present
template.bind({ variants: { size: { compact: {} }, tone: { neutral: {}, warning: {} } } });
// @ts-expect-error no unknown axis
template.bind({ variants: { size: { compact: {}, normal: {} }, tone: { neutral: {}, warning: {} }, extra: { one: {} } } });
// @ts-expect-error slot schema cannot be replaced
template.bind({ slots: ['root'], variants: { size: { compact: {}, normal: {} }, tone: { neutral: {}, warning: {} } } });
// @ts-expect-error no new region styles
template.bind({ base: { icon: {} }, variants: { size: { compact: {}, normal: {} }, tone: { neutral: {}, warning: {} } } });
// @ts-expect-error requires opaque environment scope
template.forScope({});
const plain = styleTemplate.define('plain', { slots: ['root'] });
plain.bind({ base: { root: { padding: 2 } } });
// @ts-expect-error no variants in fallback
plain.bind({ variants: { size: { small: {} } } });
