/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
const api = new URL('../../src/main/resources/assets/combatant/ui/api/', import.meta.url);
globalThis.__combatant_ui_contract = JSON.parse(await readFile(new URL('ui.contract.json', api), 'utf8'));
globalThis.__combatant_ui_validation = process.argv.includes('--strict');
const { ui } = await import(new URL('ui.js', api));
const { navigation } = await import(new URL('navigation.js', api));
const { progress } = await import(new URL('progress.js', api));
const { renderTracked } = await import(new URL('dependency_tracking.js', api));

const initial = [
  { id: 1, title: 'First', expanded: true, onClick: 'first', onSecondaryClick: 'other' },
  { id: '1', title: 'Second', onClick: 'second', readOnly: true },
];
let headerCalls = 0, contentCalls = 0;
const Accordion = navigation.defineAccordion('fixture:accordion', {
  mode: 'single',
  motions: { selected: 200 },
  presentHeader: row => {
    headerCalls++;
    return { children: ui.text(row.item.title) };
  },
  presentContent: row => {
    contentCalls++;
    return ui.button({ key: 'independent', onClick: 'body:' + row.item.title });
  },
});
const first = Accordion({ key: 'settings', items: initial, disabled: true });
assert.equal(first.children.length, 2);
const [a, b] = first.children;
assert.notEqual(a.key, b.key);
assert.equal(a.children[0].props.stateValues.selected, true);
assert.equal(a.children[0].props.disabled, true);
assert.equal(a.children[0].events.click, 'first');
assert.equal(a.children[0].events.secondaryClick, 'other');
assert.equal(a.children[1].events.click, 'body:First');
assert.notEqual(a.children[1].props.disabled, true);
assert.equal(b.children.length, 1);
assert.equal(b.children[0].props.disabled, true);
assert.equal(headerCalls, 2);
assert.equal(contentCalls, 1);

const reordered = Accordion({ key: 'settings', items: [initial[1], initial[0]] });
assert.equal(reordered.children[0].key, b.key);
assert.equal(reordered.children[1].key, a.key);
assert.equal(reordered.children[1].children[1].key, a.children[1].key);
assert.equal(reordered.children[1].children[0].props.disabled, false);
const reduced = Accordion({ key: 'settings', items: initial, reducedMotion: true });
assert.equal(reduced.children[0].children[0].props.stateMotions.selected.durationMs, 0);
assert.equal(reordered.children[1].children[0].props.stateMotions.selected.durationMs, 200);
const Multi = navigation.defineAccordion('fixture:multi', {
  presentHeader: row => ({ children: ui.text(String(row.item.id)) }),
  presentContent: row => ui.text(String(row.item.id)),
});
assert.deepEqual(Multi({ items: initial.map(item => ({ ...item, expanded: true })) }).children.map(row => row.children.length), [2, 2]);
const closed = Accordion({ key: 'settings', items: [{ ...initial[0], expanded: false }, initial[1]] });
assert.equal(closed.children[0].key, a.key);
assert.equal(closed.children[0].children.length, 1);
const oldHeaderCalls = headerCalls;
assert.throws(() => Accordion({ items: [initial[0], { ...initial[1], expanded: true }] }), TypeError);
assert.throws(() => Accordion({ items: [initial[0], { ...initial[1], onSecondaryClick: '' }] }), TypeError);
assert.throws(() => Accordion({ items: [initial[0], { id: 2, readOnly: true }] }), TypeError);
assert.throws(() => Accordion({ items: [initial[0], initial[0]] }), TypeError);
assert.equal(headerCalls, oldHeaderCalls);
assert.throws(() => ui.modify(first, node => {
  node.children[0].children[0].props.disabled = false;
  return node;
}), TypeError);

const values = [
  { id: 'home', title: 'Home', onClick: 'home' },
  { id: 1, title: 'Section', readOnly: true, onClick: 'section' },
  { id: '1', title: 'Current', onClick: 'current' },
  { id: 3n, title: 'Passive' },
];
let entries = [];
const present = entry => {
  entries.push(entry);
  return { children: ui.text(entry.item.title ?? entry.kind) };
};
const Breadcrumbs = navigation.defineBreadcrumbs('fixture:path', { present });
const crumbs = Breadcrumbs({ key: 'path', items: values });
assert.equal(crumbs.type, 'row');
assert.deepEqual(entries.map(row => [row.key, row.selected, row.blocked, row.action]),
  [['home', false, false, 'home'], [1, false, true, null], ['1', false, false, 'current'], [3n, true, true, null]]);
assert.equal(crumbs.children[0].events.click, 'home');
assert.equal(crumbs.children[1].props.disabled, true);
assert.equal(crumbs.children[3].props.pointerEvents, 'none');
assert.deepEqual(crumbs.children[3].events, {});
assert.equal(new Set(crumbs.children.map(node => node.key)).size, 4);
assert.throws(() => ui.modify(crumbs, node => {
  node.children[3].children[0].events.click = 'injected';
  return node;
}), TypeError);
const withCurrentAction = Breadcrumbs({ items: values.slice(0, 3) });
assert.equal(withCurrentAction.children[2].props.stateValues.selected, true);
assert.equal(withCurrentAction.children[2].props.disabled, true);
assert.equal(withCurrentAction.children[2].events.click, 'current');
assert.equal(Breadcrumbs({ items: [] }).children.length, 0);
const Steps = navigation.defineSteps('fixture:steps', { present });
entries = [];
const steps = Steps({ key: 'steps', items: values, current: 1, direction: 'column', readOnly: true });
assert.equal(steps.type, 'column');
assert.deepEqual(entries.map(row => [row.selected, row.blocked]), [[false,true],[true,true],[false,true],[false,true]]);
const stepsReordered = Steps({ key: 'steps', items: [values[2], values[0], values[3], values[1]], current: '1' });
assert.deepEqual(stepsReordered.children.map(node => node.key), [2,0,3,1].map(i => steps.children[i].key));
assert.throws(() => Steps({ items: values, current: 'absent' }), TypeError);
assert.throws(() => Steps({ items: values, current: null, direction: 'diagonal' }), TypeError);
const entryCount = entries.length;
assert.throws(() => Steps({ items: [...values, { id: 9, onClick: '' }], current: null }), TypeError);
assert.equal(entries.length, entryCount);

const Pager = navigation.definePagination('fixture:pager', { present });
const pages = [{ id: 1, onClick: 'p1' }, { id: 2, onClick: 'p2' }, { id: 5, onClick: 'p5' }];
entries = [];
const pager = Pager({ key: 'pager', pages, current: 1, pageCount: 5, onPrevious: 'prev', onNext: 'next' });
assert.deepEqual(entries.map(row => [row.kind, row.selected, row.blocked]),
  [['previous',false,true],['page',true,true],['page',false,false],['page',false,false],['next',false,false]]);
assert.equal(pager.children[0].events.click, 'prev');
assert.equal(pager.children.at(-1).events.click, 'next');
const lastPage = Pager({ key: 'pager', pages: pages.slice(1), current: 5, pageCount: 5, onPrevious: 'prev', onNext: 'next' });
assert.equal(lastPage.children[0].key, pager.children[0].key);
assert.equal(lastPage.children[1].key, pager.children[2].key);
assert.equal(lastPage.children.at(-1).key, pager.children.at(-1).key);
assert.equal(lastPage.children.at(-1).props.disabled, true);
assert.equal(Pager({ pages: [], current: null, pageCount: 0 }).children.length, 2);
for (const snapshot of [
  {pages, current: null, pageCount: 5}, {pages, current: 3, pageCount: 5},
  {pages: [pages[1], pages[0]], current: 1, pageCount: 5},
  {pages, current: 1, pageCount: 4}, {pages, current: 1, pageCount: 5, onPrevious: ''},
  {pages: [{ id: 1.5 }], current: 1, pageCount: 5},
]) assert.throws(() => Pager(snapshot), TypeError);

const progressOptions = { key: 'segments', width: 100, height: 8, gap: 2,
  track: '#112233', fill: '#445566', segments: [
    { key: 'a', fraction: 0 }, { key: 'b', fraction: .5, fill: '#778899' }, { key: 'c', fraction: 1 },
  ] };
const bar = progress.segmented(progressOptions);
assert.equal(bar.children.length, 6);
assert.equal(bar.style.width, 100);
assert.equal(bar.style.height, 8);
assert.equal(bar.children[1].style.width, 0);
assert.equal(bar.children[2].style.left, 34);
assert.equal(bar.children[3].style.width, 16);
assert.equal(bar.children[4].style.left + bar.children[4].style.width, 100);
assert.equal(bar.children[5].style.width, 32);
assert.equal(bar.children[3].props.fill, '#FF778899');
assert.ok(bar.children.every(child => child.props.interactive === false && child.props.pointerEvents === 'none'));
const reversed = progress.segmented({ ...progressOptions, segments: [...progressOptions.segments].reverse() });
assert.deepEqual(reversed.children.map(node => node.key), [4,5,2,3,0,1].map(i => bar.children[i].key));
assert.throws(() => ui.modify(bar, node => {
  node.children[0].events.click = 'injected';
  return node;
}), TypeError);
for (const override of [
  {segments: []}, {segments: new Array(1025)}, {gap: 50},
  {segments: [{key:'a', fraction:1.1}]}, {segments: [{key:'a', fraction:0}, {key:'a', fraction:1}]},
  {segments: [{key:'a', fraction:NaN}]}, {width: Number.MIN_VALUE},
]) assert.throws(() => progress.segmented({ ...progressOptions, ...override }));
const tracked = renderTracked(ctx => Steps({ key: 'tracked', items: ctx.props.items, current: ctx.props.current }),
  { props: { items: values.slice(0, 2), current: 'home' } });
assert.equal(tracked.tree.children[0].props.stateValues.selected, true);
for (const path of ['props.current', 'props.items.0.id', 'props.items.0.onClick', 'props.items.0.title']) {
  assert.ok(tracked.dependencies.some(([kind, segments]) => kind === 'value' && segments.join('.') === path), path);
}

console.log('Extended semantic controls PASS');
