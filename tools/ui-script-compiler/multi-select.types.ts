/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { select, comboBox } from '../../src/main/resources/assets/combatant/ui/api/select.js';
import type { UiChoiceItem } from '../../src/main/resources/assets/combatant/ui/api/choice.js';
import type { UiSelectProps, UiComboBoxProps } from '../../src/main/resources/assets/combatant/ui/api/select.js';

type Item = UiChoiceItem & { id: 'a' | 'b' };
const items: readonly Item[] = [{ id: 'a', onClick: 'chooseA' }, { id: 'b', onClick: 'chooseB' }];
const props = { key: 'root', open: true, onToggle: 'toggle', items };
const Single = select.define<Item>('Single', {
  presentTrigger: p => { const selected: 'a' | 'b' | null = p.selected; void selected; return {}; },
  presentOption: () => ({}),
});
Single({...props, selected: 'a'});
Single({...props, selected: null});
// @ts-expect-error Single select does not accept a selection array.
Single({...props, selected: ['a']});

const Multi = select.define<Item>('Multi', {
  mode: 'multiple',
  presentTrigger: p => {
    const selected: readonly ('a' | 'b')[] = p.selected;
    // @ts-expect-error The selection snapshot is readonly.
    selected.push('a');
    return {};
  },
  presentOption: () => ({}),
});
Multi({...props, selected: ['a', 'b']});
Multi({...props, selected: []});
// @ts-expect-error Multiple select requires a selection array.
Multi({...props, selected: 'a'});
// @ts-expect-error Null belongs to single mode only.
Multi({...props, selected: null});
// @ts-expect-error Unknown selected key.
Multi({...props, selected: ['c']});

const Combo = comboBox.defineAnchored<Item>('Combo', {
  mode: 'multiple', virtualId: 'index', presentTrigger: () => ({}),
  presentQuery: p => { const selected: readonly ('a' | 'b')[] = p.selected; void selected; return {}; },
  presentOption: () => ({}),
});
const comboProps: UiComboBoxProps<Item, true, 'multiple'> = {
  ...props, selected: ['b'], query: '', selectedText: 'B', onFocus: 'focus',
};
Combo.Anchor(comboProps);
Combo.Surface({key: 'surface', items, selected: ['b']});
void Combo.navigation.axis;
// @ts-expect-error The detached surface uses the same fixed selection mode.
Combo.Surface({key: 'surface', items, selected: 'a'});

const defaultProps: UiSelectProps<Item> = {...props, selected: null};
Single(defaultProps);
const state = select.anchorState({selected: ['a', 'b'] as const, open: false}, 'multiple');
const keys: readonly ('a' | 'b')[] = state.selected;
void keys;
// @ts-expect-error Explicit mode is required for a selection array.
select.anchorState({selected: ['a'], open: false});
// @ts-expect-error A scalar key cannot be supplied in multiple mode.
comboBox.anchorState({selected: 'a', open: true}, 'multiple');
