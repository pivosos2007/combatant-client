/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { calendar } from '../../src/main/resources/assets/combatant/ui/api/calendar.js';
import type { UiCalendarCell, UiCalendarLabels, UiWeekday } from '../../src/main/resources/assets/combatant/ui/api/calendar.js';
const day: UiWeekday=calendar.weekday(2026,12,13);
const view=calendar.project({year:2026,month:12,firstDay:day,rangeStart:'2026-12-01',disabledDates:['2026-12-03']});
const cell: UiCalendarCell=view.cells[0];
const labels: UiCalendarLabels=calendar.labels(2026,12,1,'ru-RU');
calendar.hostLabels(labels);
calendar.hostLabels({title:'Custom',weekdays:['a','b','c','d','e','f','g']});
// @ts-expect-error projected cell is readonly
cell.selected=true;
// @ts-expect-error cells are readonly
view.cells.push(cell);
// @ts-expect-error weekday domain is 0..6
calendar.project({year:2026,month:12,firstDay:7});
// @ts-expect-error explicit disabled state is boolean
calendar.project({year:2026,month:12,disabled:1});
// @ts-expect-error a host label set needs exactly seven weekdays
calendar.hostLabels({title:'Custom',weekdays:['a']});
// @ts-expect-error model keys are not numeric day ordinals
calendar.project({year:2026,month:12,selected:1});
