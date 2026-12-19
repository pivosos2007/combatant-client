/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
import { navigation, type UiAccordionItem, type UiPageItem } from '../../src/main/resources/assets/combatant/ui/api/navigation.js';
import { progress } from '../../src/main/resources/assets/combatant/ui/api/progress.js';

type Section = UiAccordionItem & { label: string };
const Accordion = navigation.defineAccordion<Section>('fixture:typed-accordion', {
  mode: 'single', motions: { selected: 100 },
  presentHeader: entry => ({ children: ui.text(entry.item.label) }),
  presentContent: entry => ui.text(entry.open ? entry.item.label : ''),
});
Accordion({ key: 'settings', items: [{ id: 1n, label: 'General', expanded: true, onClick: 'toggle' }] });
// @ts-expect-error Accordion requires an action even for a blocked header.
Accordion({ items: [{ id: 'a', label: 'General', disabled: true }] });
// @ts-expect-error Accordion owns its content.
Accordion({ items: [], children: ui.text('Invalid') });

type Step = { id: 'first' | 'second'; label: string; onClick?: string; completed?: boolean };
const Steps = navigation.defineSteps<Step>('fixture:typed-steps', {
  present: entry => ({ children: ui.text(entry.item.label), style: { opacity: entry.selected ? 1 : .6 } }),
});
Steps({ items: [{ id: 'first', label: 'First', completed: true }], current: 'first' });
// @ts-expect-error current must be a key from the declared model.
Steps({ items: [], current: 'third' });
const Crumbs = navigation.defineBreadcrumbs<Step>('fixture:typed-crumbs', {
  present: entry => ({ children: ui.text(entry.item.label) }),
});
Crumbs({ items: [{ id: 'first', label: 'Home', onClick: 'home' }, { id: 'second', label: 'Here' }] });

type Page = UiPageItem & { label: string };
const Pagination = navigation.definePagination<Page>('fixture:typed-pages', {
  present: entry => ({ children: ui.text(entry.kind === 'page' ? entry.item.label : entry.kind) }),
});
Pagination({ pages: [{ id: 1, label: '1' }], current: 1, pageCount: 1, onNext: 'next' });
// @ts-expect-error page IDs are numbers, independently of other collection key types.
Pagination({ pages: [{ id: '1', label: '1' }], current: 1, pageCount: 1 });

progress.segmented({ key: 'bar', width: 100, height: 8, track: '#000000', fill: '#FFFFFF',
  segments: [{ key: 'first', fraction: .5 }, { key: 'second', fraction: 0 }] });
progress.segmented({ key: 'bar', width: 100, height: 8, track: '#000000', fill: '#FFFFFF',
  // @ts-expect-error Segmented progress accepts normalized numeric values, not indeterminate states.
  segments: [{ key: 'first', fraction: null }] });
