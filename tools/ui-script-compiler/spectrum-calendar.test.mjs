/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const api=new URL('../../src/main/resources/assets/combatant/ui/api/',import.meta.url);
globalThis.__combatant_ui_contract=JSON.parse(readFileSync(new URL('ui.contract.json',api),'utf8'));
globalThis.__combatant_ui_validation=process.argv.includes('--strict');
const {ui}=await import(new URL('ui.js',api));
globalThis.ui=ui;
const {SpectrumCalendar}=await import(new URL('kits/adobe/spectrum2/calendar.js',api));
const props={key:'calendar',year:2026,month:12,minValue:'2026-12-01',maxValue:'2027-01-31',
  selected:'2026-12-01',dayAction:'calendar:day:',onPrevious:'calendar:previous',onNext:'calendar:next',
  labels:{title:'Localized title',weekdays:['a','b','c','d','e','f','g']},disabledDates:['2026-12-02']};
const node=SpectrumCalendar.render(props),grid=node.children.at(-1);
assert.equal(grid.key,'month-grid');assert.equal(grid.style.gridTemplateColumns,'1fr 1fr 1fr 1fr 1fr 1fr 1fr');
assert.equal(grid.style.gridTemplateRows,'25 4 38 38 38 38 38 38');
assert.equal(node.children[0].props.text,'Localized title');
assert.equal(node.children[1].props.disabled,true);assert.equal(node.children[2].props.disabled,false);
assert.equal(grid.children.length,7+31);
const day=grid.children[7],disabled=grid.children[8];
assert.equal(day.type,'button');assert.equal(day.style.gridRow,2);assert.equal(day.style.gridColumn,1);
assert.equal(day.events.click,'calendar:day:1');assert.equal(day.props.stateValues.selected,true);
assert.equal(disabled.props.disabled,true);assert.equal(disabled.events.click,'calendar:day:2');
assert.ok(day.children.every(n=>n.props.interactive===false&&n.props.pointerEvents==='none'));
const next=SpectrumCalendar.render({...props,month:1,year:2027}).children.at(-1).children[7];
// The existing native lab keyboard handler addresses the day slot by its raw key.
assert.equal(next.key,day.key);
assert.equal(day.key,'calendar:day:1');
const explicit=SpectrumCalendar.render({...props,dayActions:{'2026-12-01':'mounted:date:1'}}).children.at(-1);
assert.equal(explicit.children[7].events.click,'mounted:date:1');
assert.equal(explicit.children[8].type,'stack');assert.equal(explicit.children[8].events.click,undefined);
assert.equal(explicit.children[8].props.pointerEvents,'none');
const readOnly=SpectrumCalendar.render({...props,readOnly:true}).children.at(-1);
assert.ok(readOnly.children.slice(7).every(n=>n.props.disabled===true));
const noActions=SpectrumCalendar.render({year:2026,month:12});
assert.ok(noActions.children.at(-1).children.slice(7).every(n=>n.type==='stack'&&n.events.click===undefined));
const january=SpectrumCalendar.render({...props,month:1,year:2027,dayActions:{'2027-01-01':'mounted:jan:1'}}).children.at(-1);
assert.equal(january.children[7].events.click,'mounted:jan:1');
console.log('Spectrum calendar native-grid authoring OK');
