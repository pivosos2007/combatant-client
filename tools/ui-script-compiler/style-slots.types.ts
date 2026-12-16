/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { styleSlots } from '../../src/main/resources/assets/combatant/ui/api/style-slots.js';
import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';

const recipe = styleSlots.define({
  slots: ['root', 'label'],
  base: { root: { padding: 4 }, label: { fontSize: 12 } },
  variants: { density: { compact: { root: { paddingX: 2 } }, regular: {} }, selected: { yes: {}, no: {} } },
  defaults: { density: 'regular' },
  compound: [{ when: { density: 'compact', selected: 'yes' }, slots: { label: { fontSize: 14 } } }],
});
const styles = recipe({ density: 'compact', selected: 'yes' }, { override: { label: { fontSize: 16 } } });
ui.panel({ style: styles.root, children: [ui.text({ text: 'Example', style: styles.label })] });
// @ts-expect-error unknown region
styles.missing;
// @ts-expect-error unknown option
recipe({ density: 'large' });
// @ts-expect-error unknown axis
recipe({ pressed: 'yes' });
// @ts-expect-error unknown region override
recipe({}, { override: { missing: {} } });
// @ts-expect-error the region map is read-only
styles.root = {};
