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
globalThis.ui = ui;
const { buildTemplate } = await import(new URL('../modules/hud/draggable/compact_stat.js', api));

function find(node, key) {
  if (node.key === key) return node;
  for (const child of node.children) {
    const result = find(child, key);
    if (result) return result;
  }
}

function dimension(node, name, value) {
  assert.ok(node, `Missing node for ${name}`);
  assert.ok(node.class.split(/\s+/).includes(`${name}-${ui.fmt(value)}`),
    `${node.key}: expected ${name}-${ui.fmt(value)}, got ${node.class}`);
}

function bounds(node, x, y, w, h) {
  dimension(node, 'x', x);
  dimension(node, 'y', y);
  dimension(node, 'w', w);
  dimension(node, 'h', h);
}

for (const id of ['fps', 'ping', 'tps', 'memory', 'speed_bps', 'game_time', 'system_time']) {
  for (const scale of [0.5, 1, 1.5, 2]) {
    for (const digitAnimation of [false, true]) {
      for (const valueWidth of [10, 48]) {
        const props = {
          id, scale, digitAnimation, width: (48 + valueWidth) * scale,
          height: 20 * scale, radius: 5 * scale,
          valueVisible: true, valueText: '9', valueX: 26 * scale,
          valueY: 4 * scale, valueW: valueWidth * scale,
          unitVisible: true, unitText: 'FPS', unitX: (28 + valueWidth) * scale,
          unitY: 5 * scale, unitW: 15 * scale,
          iconVisible: true, iconKind: 'glyph', iconGlyph: 'F',
          iconFont: 'Onest', iconX: 4 * scale, iconY: 3 * scale,
          iconW: 10 * scale, iconH: 12 * scale,
          dividerVisible: true, dividerX: 20 * scale, dividerY: 3 * scale,
          dividerW: 0.75 * scale, dividerH: 14 * scale,
          shadowControlled: true, digitProgress: 0.25, previousValue: '8',
        };
        if (id === 'memory') {
          Object.assign(props, { extraVisible: true, extraText: '80%',
            extraX: (48 + valueWidth) * scale, extraY: 6 * scale, extraW: 12 * scale });
          props.width += 17 * scale;
        }
        const tree = buildTemplate({ props });
        dimension(tree, 'w', props.width);
        bounds(find(tree, 'clip'), 0, 0, props.width, props.height);
        bounds(find(tree, 'fill'), 0, 0, props.width, props.height);
        bounds(find(tree, 'icon:glyph'), props.iconX, props.iconY, props.iconW, props.iconH);
        bounds(find(tree, 'divider'), props.dividerX, props.dividerY, props.dividerW, props.dividerH);
        const h = Math.max(8, props.height);
        if (digitAnimation) {
          bounds(find(tree, 'digit:clip'), props.valueX, props.valueY - 2, props.valueW, h);
          bounds(find(tree, 'digit:current'), 0, 0, props.valueW, h);
          bounds(find(tree, 'digit:prev'), 0, 0, props.valueW, h);
        } else {
          bounds(find(tree, 'value'), props.valueX, props.valueY, props.valueW, h);
        }
        bounds(find(tree, 'unit'), props.unitX, props.unitY, props.unitW, h);
        if (props.extraVisible) bounds(find(tree, 'extra'), props.extraX, props.extraY, props.extraW, h);
      }
    }
  }
}

for (const showNether of [false, true]) {
  const props = { id: 'xyz', scale: 1.5, width: 140, height: 30, valueX: 39,
    valueY: 6, showNether, netherText: '10 20', shadowControlled: true };
  const width = showNether ? 134 : 140;
  const tree = buildTemplate({ props });
  dimension(tree, 'w', width);
  bounds(find(tree, 'fill'), 0, 0, width, props.height);
  dimension(find(tree, 'coords:row'), 'x', props.valueX);
  assert.equal(Boolean(find(tree, 'nether')), showNether);
}
