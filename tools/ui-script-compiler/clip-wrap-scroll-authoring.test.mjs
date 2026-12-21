/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const api = new URL('../../src/main/resources/assets/combatant/ui/api/', import.meta.url);
globalThis.__combatant_ui_contract = JSON.parse(readFileSync(new URL('ui.contract.json', api), 'utf8'));
globalThis.__combatant_ui_validation = process.argv.includes('--strict');
// Load the same native test module source that the Javet fixture imports.
const source = readFileSync(new URL(
  '../../src/test/resources/assets/combatant/ui/test/clip-wrap-scroll-fixture.js', import.meta.url), 'utf8');
const { render } = await import('data:text/javascript;base64,' + Buffer.from(
  source.replaceAll("from '../api/", "from '" + api.href)).toString('base64'));

const styles = Object.freeze({
  root: { width: 168, height: 64 },
  clip: { position: 'absolute', left: 12, top: 8, width: 96, height: 48, overflow: 'hidden' },
  hidden: { position: 'absolute', left: 4, top: 4, width: 76, height: 32, overflow: 'hidden', clip: true },
  scroll: {
    position: 'absolute', left: 0, top: 0, width: 76, height: 32, overflow: 'scroll-y', clip: true,
    display: 'flex', gridTemplateColumns: 'none', gridTemplateRows: 'none', flexDirection: 'row',
    flexWrap: 'wrap', gap: 4, lineGap: 2, alignItems: 'start', justifyContent: 'start', alignContent: 'start',
  },
  emptyRect: { position: 'absolute', left: 120, top: 80, width: 18, height: 10 },
  sibling: { position: 'absolute', left: 116, top: 8, width: 40, height: 24, backgroundColor: '#FF22AA44' },
});

const expected = (scale) => ({
  type: 'stack',
  key: 'root',
  class: '',
  style: { ...styles.root },
  props: {},
  events: {},
  meta: { scale, scene: 'clip-wrap-scroll' },
  children: [
    {
      type: 'stack',
      key: 'clip',
      class: '',
      style: { ...styles.clip },
      props: {},
      events: {},
      meta: {},
      children: [
        {
          type: 'stack',
          key: 'hidden',
          class: '',
          style: { ...styles.hidden },
          props: {},
          events: {},
          meta: {},
          children: [
            {
              type: 'scroll',
              key: 'scroll',
              class: '',
              style: { ...styles.scroll },
              props: {},
              events: {},
              meta: {},
              children: ['a', 'b', 'c', 'd', 'e'].map(name => ({
                type: 'shape',
                key: `item:${name}`,
                class: '',
                style: {},
                props: { intrinsicWidth: 32, intrinsicHeight: 12 },
                events: {},
                meta: {},
                children: [],
              })),
            },
            {
              type: 'shape',
              key: 'empty-rect',
              class: '',
              style: { ...styles.emptyRect },
              props: { shape: 'box' },
              events: {},
              meta: {},
              children: [],
            },
          ],
        },
      ],
    },
    {
      type: 'panel',
      key: 'sibling',
      class: '',
      style: { ...styles.sibling },
      props: {},
      events: {},
      meta: {},
      children: [],
    },
  ],
});

let checks = 0;
const eq = (actual, expectedValue, message) => { assert.deepEqual(actual, expectedValue, message); checks++; };
for (const scale of [1, 1.25, 2]) {
  const tree = render({ props: { scale } });
  eq(tree, expected(scale), `expected authored tree at scale ${scale}`);
  eq(tree.children.map(child => child.key), ['clip', 'sibling']);
  eq(tree.children[0].children[0].children[0].children.map(child => child.key),
    ['item:a', 'item:b', 'item:c', 'item:d', 'item:e']);
  eq(tree.children[0].children[0].children[1].props.shape, 'box');
}
const defaultScale = render({ props: {} });
eq(defaultScale.meta.scale, 1);
eq(defaultScale, expected(1));
console.log(`clip wrap scroll authoring: ${checks} assertions (${globalThis.__combatant_ui_validation ? 'strict' : 'release'})`);
