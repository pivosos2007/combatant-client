/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { mounted, type UiMountedSelector } from '../../src/main/resources/assets/combatant/ui/api/mounted.js';

const projection = mounted.project({name: 'state'}, {enabled: 'boolean', amount: 'double', label: 'theme'});
const gate = projection.select(['enabled'], enabled => enabled);
const amount = projection.select(['amount'], value => value * 2);
const label = projection.select(['label'], value => value);
const choice = projection.branch(gate, amount, label);
const result: number | string | undefined = choice({state: {enabled: true, amount: 2}});
const typed: UiMountedSelector<number | string> = choice;
const nested: UiMountedSelector<number | string> = projection.branch(gate, choice, amount);
// @ts-expect-error a numeric selector is not a Boolean condition
projection.branch(amount, amount, label);
// @ts-expect-error mixed result types cannot be narrowed to number without checking
const onlyNumber: number | undefined = choice({});

const rows = mounted.project({prefix: 'row/'}, {selected: 'boolean', label: 'theme'});
const selected = rows.select(['selected'], v => v);
const text = rows.select(['label'], v => v);
const rowChoice = rows.branch(selected, text, text);
const rowResult: string | undefined = rowChoice({}, 'row-key');
// @ts-expect-error virtual projections require a complete row key
rowChoice({});
// @ts-expect-error row selectors are not callable as fixed-projection selectors
projection.branch(selected, amount, label);

const program = mounted.program({name: 'state'}, {ready: 'boolean', amount: {field: 1, unit: 'scalar'}},
  refs => ({opacity: {destination: 'runtimeOpacity', expression: refs.amount, fallback: 1}}));
const ready = program.select(['ready'], v => v);
const value = program.select(['amount'], v => v);
const computed: UiMountedSelector<number> = program.branch(ready, value, value);
void result; void typed; void nested; void onlyNumber; void rowResult; void computed;
