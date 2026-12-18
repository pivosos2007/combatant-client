/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
import { overlayLayout } from '../../src/main/resources/assets/combatant/ui/api/overlay-layout.js';

const Surface = overlayLayout.define('fixture:surface', [
  { name: 'background', horizontal: 'stretch' }, 'content',
  { name: 'badge', horizontal: 'end', vertical: 'start', insets: { right: 4 } },
]);
const node = ui.text({ key: 'title' }, 'FPS');
const items = { content: node, background: null, badge: node };
Surface({ key: 'fps', items, style: { width: 120, overflow: 'hidden' } });
// @ts-expect-error primary content cannot be absent
Surface({ key: 'fps', items: { ...items, content: null } });
// @ts-expect-error all declared names are required
Surface({ key: 'fps', items: { content: node, background: null } });
// @ts-expect-error unknown layer
Surface({ key: 'fps', items: { ...items, extra: null } });
// @ts-expect-error root must not select flex flow
Surface({ key: 'fps', items, style: { display: 'flex' } });
// @ts-expect-error vertical stretch belongs to the child sizing policy
overlayLayout.define('bad', ['content', { name: 'bad', vertical: 'stretch' }]);
// @ts-expect-error inset names are physical edges
overlayLayout.define('bad', ['content', { name: 'bad', insets: { start: 5 } }]);
