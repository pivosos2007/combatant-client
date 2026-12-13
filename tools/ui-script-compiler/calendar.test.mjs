/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import { calendar } from '../../src/main/resources/assets/combatant/ui/api/calendar.js';

const {dateKey,parseDate,daysInMonth,weekday,shiftMonth,project,labels,hostLabels}=calendar;
assert.equal(dateKey(1,1,1),'0001-01-01');
assert.deepEqual(parseDate('2000-02-29'),{year:2000,month:2,day:29});
for(const bad of ['0000-01-01','10000-01-01','1900-02-29','2026-02-30','2026-04-31','2026-1-01','2026-01-01\n',1,null]) {
  assert.throws(()=>parseDate(bad),TypeError);
}
assert.equal(daysInMonth(1900,2),28);
assert.equal(daysInMonth(2000,2),29);
assert.equal(daysInMonth(2100,2),28);
assert.equal(weekday(1,1,1),1);
assert.equal(weekday(9999,12,31),5);
assert.deepEqual(shiftMonth(2026,12,1),{year:2027,month:1});
assert.deepEqual(shiftMonth(2026,1,-1),{year:2025,month:12});
assert.equal(shiftMonth(1,1,-1),null);
assert.equal(shiftMonth(9999,12,1),null);
assert.equal(shiftMonth(2026,1,Number.MAX_SAFE_INTEGER),null);
assert.throws(()=>shiftMonth(2026,1,1.5),TypeError);

// Cross-check a complete Gregorian cycle against UTC dates, including all 7 first-weekday policies.
const date=new Date(0);
for(let year=1600;year<2000;year++)for(let month=1;month<=12;month++){
  date.setUTCFullYear(year,month,0);
  const n=date.getUTCDate();
  assert.equal(daysInMonth(year,month),n);
  for(let day=1;day<=n;day++){
    date.setUTCFullYear(year,month-1,day);
    assert.equal(weekday(year,month,day),date.getUTCDay());
  }
  for(let firstDay=0;firstDay<7;firstDay++){
    const view=project({year,month,firstDay});
    assert.equal(view.cells.length,n);
    assert.equal(view.offset,(weekday(year,month,1)-firstDay+7)%7);
    assert.equal(view.cells[0].column,view.offset);
    assert.equal(view.cells[n-1].row*7+view.cells[n-1].column,view.offset+n-1);
    assert.ok(view.cells[n-1].row<6);
  }
}
const opts={year:2026,month:12,min:'2026-12-03',max:'2026-12-10',
  selected:'2026-12-01',rangeStart:'2026-12-08',rangeEnd:'2026-12-04',
  focus:'2026-12-06',disabledDates:['2026-12-06']};
const view=project(opts), cell=day=>view.cells[day-1];
assert.equal(view.previousDisabled,true);assert.equal(view.nextDisabled,true);
assert.equal(cell(1).disabled,true);assert.equal(cell(1).selected,true);
assert.equal(cell(3).disabled,false);assert.equal(cell(10).disabled,false);assert.equal(cell(11).disabled,true);
assert.equal(cell(8).rangeStart,true);assert.equal(cell(4).rangeEnd,true);
assert.equal(cell(4).inRange,false);assert.equal(cell(5).inRange,true);
assert.equal(cell(6).disabled,true);assert.equal(cell(6).focused,true);
assert.equal(cell(7).inRange,true);assert.equal(cell(8).inRange,false);
assert.ok(Object.isFrozen(view)&&Object.isFrozen(view.cells)&&Object.isFrozen(cell(6))&&Object.isFrozen(view.previous));
opts.disabledDates.length=0;assert.equal(cell(6).disabled,true);
assert.equal(project({...opts,disabled:true}).cells.every(c=>c.disabled),true);
assert.equal(project({year:1,month:1}).previousDisabled,true);
assert.equal(project({year:9999,month:12}).nextDisabled,true);
assert.equal(project({year:2026,month:12,rangeStart:'2026-12-03'}).cells[2].selected,true);
assert.equal(project({year:2026,month:12,rangeStart:'2026-12-03'}).cells.some(c=>c.inRange),false);
assert.throws(()=>project({year:2026,month:12,min:'2026-12-04',max:'2026-12-03'}),RangeError);
for(const invalid of [{year:0},{month:13},{firstDay:7},{firstDay:'mon'},{disabled:1},
  {disabledDates:Array(1)},{selected:''},{rangeStart:'2026-02-29'},{unknown:true}]) {
  assert.throws(()=>project({year:2026,month:12,...invalid}),TypeError);
}
assert.deepEqual(labels(2026,12),{title:'December 2026',weekdays:['Mo','Tu','We','Th','Fr','Sa','Su']});
const ru=labels(2026,12,1,'ru-RU');
assert.notEqual(ru.title,'December 2026');assert.equal(ru.weekdays.length,7);
assert.equal(ru.weekdays[0],labels(2026,12,0,'ru-RU').weekdays[1]);
assert.ok(labels(1,1,1,'en').title.includes('1'));
assert.throws(()=>labels(2026,12,1,'zz-ZZ'),RangeError);
const supplied={title:'Custom',weekdays:['a','b','c','d','e','f','g']};
const copy=hostLabels(supplied);supplied.weekdays[0]='changed';assert.equal(copy.weekdays[0],'a');
assert.ok(Object.isFrozen(copy)&&Object.isFrozen(copy.weekdays));
assert.throws(()=>hostLabels({title:'x',weekdays:Array(7)}),TypeError);
const savedIntl=globalThis.Intl;
try {
  globalThis.Intl=undefined;
  assert.equal(labels(2026,12).title,'December 2026');
  assert.deepEqual(hostLabels(copy),copy);
  assert.throws(()=>labels(2026,12,1,'ru-RU'),RangeError);
} finally { globalThis.Intl=savedIntl; }
console.log('Calendar: 400-year UTC cross-check, bounds, range, availability, labels OK');
