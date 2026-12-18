/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
import { adaptiveLayout } from '../../src/main/resources/assets/combatant/ui/api/adaptive-layout.js';

const Layout = adaptiveLayout.define('hud', ['title', 'value'], { flow: { direction: 'column' } }, [
  { minWidth: 100, layout: { grid: { matrix: [['title', 'value']], profile: { columns: ['1fr', 'auto'] } } } },
]);
const props = { key: 'hud', availableWidth: 120, availableHeight: 30,
  items: { title: ui.text({ key: 'title' }, 'FPS'), value: ui.text({ key: 'value' }, '120') } };
Layout(props);
Layout({ ...props, modifiers: [ui.styleModifier({ padding: 4 })] });
// @ts-expect-error a named item is missing
Layout({ ...props, items: { title: props.items.title } });
// @ts-expect-error unexpected literal item
Layout({ ...props, items: { ...props.items, extra: props.items.value } });
// @ts-expect-error one stable owner key is mandatory
Layout({ availableWidth: 120, availableHeight: 30, items: props.items });
// @ts-expect-error both dimensions are mandatory
Layout({ key: 'hud', availableWidth: 120, items: props.items });
// @ts-expect-error named items are not free-form children
Layout({ ...props, children: ui.text('extra') });
// @ts-expect-error incompatible strategies cannot be combined
adaptiveLayout.define('bad', ['title'], { flow: { direction: 'row' }, grid: { matrix: [['title']] } });
// @ts-expect-error unknown name in grid declaration
adaptiveLayout.define('bad', ['title'], { grid: { matrix: [['other']] } });
// @ts-expect-error rule requires a size bound
adaptiveLayout.define('bad', ['title'], { flow: { direction: 'row' } }, [{ layout: { flow: { direction: 'column' } } }]);
