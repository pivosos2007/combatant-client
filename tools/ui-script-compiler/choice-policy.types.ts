/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { choice, type UiChoiceItem, type UiChoiceDefinition } from '../../src/main/resources/assets/combatant/ui/api/choice.js';
import { select, comboBox } from '../../src/main/resources/assets/combatant/ui/api/select.js';
import { navigation } from '../../src/main/resources/assets/combatant/ui/api/navigation.js';
import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';

const item: UiChoiceItem = { id: 'a', onClick: 'activate', readOnly: true };
const items = [item];
const present: UiChoiceDefinition<UiChoiceItem>['present'] = props => {
  const itemReadOnly: boolean | undefined = props.item.readOnly;
  const effectiveReadOnly: boolean = props.readOnly;
  void itemReadOnly; void effectiveReadOnly;
  return { children: ui.text(String(props.selected)) };
};
choice.define('eager', 'single', { present })({ key: 'root', items, selected: 'a' });
choice.define('multi', 'multiple', { present })({ key: 'root', items, selected: ['a'] });
choice.virtual('virtual', 'single', { present })({ key: 'root', items, selected: 'a' });
const view = { presentOption: present, presentTrigger: () => ({}) };
select.define('select', view)({ key: 'root', items, selected: 'a', open: true, onToggle: 'toggle' });
comboBox.defineAnchored('combo', { ...view, presentQuery: () => ({}) }).Surface({ key: 'root', items, selected: 'a' });
navigation.defineTabs('tabs', { presentTab: present, presentPanel: () => ui.panel() })({ key: 'root', items, selected: 'a' });
// @ts-expect-error read-only remains a strict Boolean policy
const invalid: UiChoiceItem = { id: 'a', onClick: 'activate', readOnly: 'true' };
// @ts-expect-error the lexical action reference is required even if read-only
const noAction: UiChoiceItem = { id: 'a', readOnly: true };
void invalid; void noAction;
