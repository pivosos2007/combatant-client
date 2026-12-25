/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractCollectionComponent } from '../../common/abstract.js';
import { SpectrumFoundation } from './foundation.js';
import { calendar } from '../../../calendar.js';
import { control } from '../../../control.js';
import { layout } from '../../../layout.js';
import { interaction } from '../../../interaction.js';
import { ui } from '../../../ui.js';

const MONTH_GRID = layout.grid({ columns: Array(7).fill(layout.track.fr(1)),
  rows: [25,4,38,38,38,38,38,38], gap: 0 });
const DAY_MOTION = interaction.motionProfile({
  motions: { hover: { durationMs: 100 }, press: { durationMs: 80 } },
  signals: ['disabled', 'selected'],
});

function actionRef(value) {
  if (value === undefined || value === null || value === '') return undefined;
  if (typeof value !== 'string' || !value.trim()) throw new TypeError('Invalid calendar action reference.');
  return value;
}

function dayAction(props, cell) {
  if (props.dayActions !== undefined) {
    const actions = props.dayActions;
    if (!actions || typeof actions !== 'object' || Array.isArray(actions)) {
      throw new TypeError('Calendar dayActions must be an action map.');
    }
    return Object.hasOwn(actions, cell.key) ? actionRef(actions[cell.key]) : undefined;
  }
  // Existing gallery callers supply a registered day-number prefix.
  const prefix = actionRef(props.dayAction);
  return prefix === undefined ? undefined : prefix + cell.day;
}

function button(key, action, disabled, view, reducedMotion, selected) {
  if (action === undefined) {
    return control.decoration(ui.stack({ key, ...view, interactive: false, pointerEvents: 'none' }));
  }
  const node=ui.button({ key, ...view, onClick: action, disabled, interactive: true,
    stateValues: { disabled, ...(selected === undefined ? {} : { selected }) },
    children: view.children.map(child=>control.decoration(child)) });
  return selected === undefined ? node : ui.modify(node, DAY_MOTION(reducedMotion));
}

function optionalKey(value) {
  return value === '' || value === null || value === undefined ? undefined : value;
}

function gridCell(row, column) {
  return { gridRow: row, gridColumn: column, width: 'fill', height: 'fill' };
}

export class SpectrumCalendar extends AbstractCollectionComponent {
  static render(props={}) {
    const key=ui.str(props.key,'s2:calendar'),p=SpectrumFoundation.colors(props.colors);
    const width=Math.max(268,ui.num(props.width,348));
    const year=Math.max(1,Math.min(9999,Math.floor(ui.num(props.year,2026))));
    const month=Math.max(1,Math.min(12,Math.floor(ui.num(props.month,1))));
    const firstDay=props.firstDayOfWeek==='sun'?0:typeof props.firstDayOfWeek==='number'?props.firstDayOfWeek:1;
    const pad=12,gridW=width-pad*2,cellW=gridW/7,rowH=38;
    const focusDay=ui.num(props.focusDay,0);
    const focus=Number.isInteger(focusDay)&&focusDay>=1&&focusDay<=calendar.daysInMonth(year,month)
      ?calendar.dateKey(year,month,focusDay):null;
    const view=calendar.project({year,month,firstDay,selected:optionalKey(props.selected),
      rangeStart:optionalKey(props.rangeStart),rangeEnd:optionalKey(props.rangeEnd),
      min:optionalKey(props.minValue),max:optionalKey(props.maxValue),
      focus:props.focusDate===undefined?focus:optionalKey(props.focusDate),
      disabled:!!props.disabled,disabledDates:props.disabledDates});
    const labels=props.labels===undefined?calendar.labels(year,month,firstDay,props.locale):calendar.hostLabels(props.labels);
    const previous=actionRef(props.onPrevious),next=actionRef(props.onNext);
    const previousDisabled=view.previousDisabled||previous===undefined;
    const nextDisabled=view.nextDisabled||next===undefined;
    const reducedMotion=!!props.reducedMotion;
    const children=[
      SpectrumFoundation.text(`${key}:title`,labels.title,54,4,width-108,42,
        {size:19,strong:true,align:'center'}),
      button(`${key}:previous`,previous,previousDisabled,{
        style:ui.absolute(8,7,35,35,{cursor:SpectrumFoundation.cursor(previousDisabled)}),children:[
          ui.svg({key:'icon',asset:'chevron-left',tint:previousDisabled?p.disabled:p.text,
            interactive:false,style:ui.absolute(9,8,18,18)})]},reducedMotion),
      button(`${key}:next`,next,nextDisabled,{
        style:ui.absolute(width-43,7,35,35,{cursor:SpectrumFoundation.cursor(nextDisabled)}),children:[
          ui.svg({key:'icon',asset:'chevron-right',tint:nextDisabled?p.disabled:p.text,
            interactive:false,style:ui.absolute(9,8,18,18)})]},reducedMotion)
    ];
    const grid=labels.weekdays.map((name,i)=>ui.stack({key:`weekday:${i}`,style:gridCell(0,i),
      interactive:false,pointerEvents:'none',children:[SpectrumFoundation.text('label',name,0,0,cellW,25,
        {size:14,color:p.muted,align:'center'})]}));
    for(const cell of view.cells){
      const action=dayAction(props,cell),unavailable=cell.disabled||action===undefined||!!props.readOnly;
      const isSelected=cell.selected;
      grid.push(button(`${key}:day:${cell.day}`,action,unavailable,{
        style:ui.style(gridCell(cell.row+2,cell.column),{cursor:SpectrumFoundation.cursor(unavailable)}),children:[
          ...(cell.inRange?[SpectrumFoundation.rect('range',0,4,cellW,rowH-8,0,p.selected)]:[]),
          ...(isSelected?[SpectrumFoundation.rect('selected',(cellW-32)/2,3,32,32,16,p.accent)]:[]),
          SpectrumFoundation.rect('hover',(cellW-32)/2,3,32,32,16,'#00000000',undefined,0,
            {stateSource:'parent',fillReactive:{base:p.text,alphaBase:0,
              alphaTerms:unavailable?{}:{hover:.10,press:.17}}}),
          SpectrumFoundation.text('text',String(cell.day),0,0,cellW,rowH,
            {size:16,strong:isSelected,align:'center',color:unavailable?p.disabled:isSelected?p.onAccent:p.text}),
          ...(cell.focused?[SpectrumFoundation.rect('focus',(cellW-34)/2,2,34,34,17,
            '#00000000',p.focus,2)]:[])
        ]},reducedMotion,isSelected));
    }
    children.push(ui.modify(ui.panel({key:'month-grid',style:ui.absolute(pad,53,gridW,257),
      interactive:false,pointerEvents:'none',children:grid}),MONTH_GRID));
    return ui.stack({key,style:ui.absolute(0,0,width,314),children});
  }
}
