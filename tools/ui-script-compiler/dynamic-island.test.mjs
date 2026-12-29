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
const { ui } = await import(new URL('ui.js', api));
globalThis.ui = ui;
const { render } = await import(new URL(
  '../../src/main/resources/assets/combatant/ui/modules/hud/static/dynamic_island.js', import.meta.url));

let checks = 0;
const ok = (condition, message) => { assert.ok(condition, message); checks++; };
const eq = (actual, expected, message) => { assert.deepEqual(actual, expected, message); checks++; };
const all = (node, out = []) => {
  out.push(node);
  for (const child of node.children || []) all(child, out);
  return out;
};
const find = (root, key) => all(root).find(node => node.key === key);
const near = (actual, expected, message) => {
  ok(Math.abs(actual - expected) < 1e-6, message || `${actual} != ${expected}`);
};

const base = {
  mode: 'music', width: 338, height: 98, mainWidth: 338, mainX: 0,
  alpha: 1, compactAlpha: 1, expandedAlpha: 1, contentAlpha: 1, radius: 17, shellBlur: 10,
  time: '12:34', pvpTimer: '12s',
  title: 'Track one', titleWidthCompact: 120, titleWidthExpanded: 440, titleScrollTime: 12,
  artist: 'Artist', artistWidthExpanded: 440, artworkTexture: 'textures/test.png',
  elapsed: '0:42', total: '3:20', progress: 0.25, progressHover: 1, progressPress: 0,
  progressX: 13, progressY: 52, progressW: 312, progressBaseH: 5, progressUnit: 1,
  progressBg: '#2AFFFFFF', supportsSeek: true,
  playing: true, waveColors: ['#FFFF0000', '#FF00FF00', '#FF0000FF'],
  showShuffle: true, showRepeat: true, shuffleActive: true, repeatActive: true,
  shuffleColor: '#FF7FE8FF', repeatColor: '#FF7FE8FF',
  controlSize: 27, prevX: 118, prevY: 64, playX: 155, playY: 64, nextX: 192, nextY: 64,
  shuffleX: 81, shuffleY: 64, repeatX: 229, repeatY: 64,
  iconPrev: '<', iconPlay: '>', iconNext: '>', iconShuffle: 'S', repeatAsset: 'repeat',
  accent: '#FF6E8DFF', phosphor: '#FF7FE8FF', phosphorDim: '#FF3A7F8F', matrixOff: '#FF242424',
  textPrimary: '#FFFFFFFF', textSecondary: '#FFB0B0B0', textMuted: '#FF777777',
};

{
  const root = render({ props: base, time: 0.25 });
  const shell = find(root, 'shell:shadow');
  ok(shell, 'island shell exists');
  eq(shell.props.shape, 'rounded-soft-shadow');
  eq(shell.props.innerAlpha, 1);
  eq(shell.props.color, '#FF000000');
  eq(find(root, 'shell:fill'), undefined, 'shell is not a colored rounded rectangle');
  const content = find(root, 'content');
  ok(content.class.includes('clip'), 'content has clip class');
  ok(content.class.includes('overflow-hidden'), 'content has overflow-hidden class');
  eq(content.props.runtimeOpacity, 1);
  ok(find(root, 'music:progress:bg'), 'unified progress rail exists');
  ok(find(root, 'music:progress:fill'), 'unified progress fill exists');
  ok(find(root, 'music:progress:thumb'), 'hover thumb exists');
  eq(find(root, 'music:progress:dot:0'), undefined, 'dot progress removed');
  eq(find(root, 'music:progress:wave'), undefined, 'wave progress removed');

  const bars = [0, 1, 2].map(i => find(root, `wave:${i}`));
  for (const bar of bars) {
    eq(bar.props.shape, 'rounded-radial-gradient');
    eq(bar.props.gradientColors, ['#FFFF0000', '#FF00FF00', '#FF0000FF']);
    eq(bar.props.gradientPositions, [0, 0.55, 1]);
    eq(bar.props.radius, 1.25);
  }
  const metric = (node, prefix) => {
    const token = node.class.split(' ').find(part => part.startsWith(prefix));
    return token ? Number(token.slice(prefix.length)) : NaN;
  };
  // Each bar expresses the same physical radial field in its local normalized domain.
  const physical = bars.map(bar => {
    const left = metric(bar, 'x-');
    const top = metric(bar, 'y-');
    const width = metric(bar, 'w-');
    const height = metric(bar, 'h-');
    return {
      left, top, width, height,
      cx: left + bar.props.centerX * width,
      cy: top + bar.props.centerY * height,
      rx: bar.props.radiusX * width,
      ry: bar.props.radiusY * height,
    };
  });
  for (const sample of physical) {
    ok(Math.abs(sample.cx - physical[0].cx) < 0.02, 'shared gradient center X');
    ok(Math.abs(sample.cy - physical[0].cy) < 0.03, 'shared gradient center Y');
    ok(Math.abs(sample.rx - physical[0].rx) < 0.02, 'shared gradient radius X');
    ok(Math.abs(sample.ry - physical[0].ry) < 0.05, 'shared gradient radius Y');
    checks += 4;
  }
  ok(physical[0].left + physical[0].width / 2 < physical[1].left, 'bars keep old spacing');
}

{
  const compact = render({ props: { ...base, mainWidth: 240, mainX: 64, height: 35, expandedAlpha: 0, compactAlpha: 1 }, time: 0 });
  const chip = find(compact, 'context:time:box');
  ok(chip, 'separate time context chip exists');
  eq(chip.style.top, 7.5);
  eq(chip.style.height, 20);
  ok(find(compact, 'context:pvp:box'), 'separate pvp context chip exists');
  eq(find(compact, 'music:elapsed:compact').props.text, '0:42');
  eq(find(compact, 'music:title:compact').props.text, 'Track one');
}

{
  const click = render({
    props: {
      ...base, mode: 'clickgui', width: 192, height: 34, mainWidth: 192, mainX: 0,
      ctx: undefined, compactAlpha: 1, expandedAlpha: 0,
      clickGuiActiveX: 0, clickGuiActiveWidth: 96, clickGuiActiveHover: 0,
      clickGuiTabs: [
        { id: 'modules', label: 'Modules', x: 0, width: 96, active: true, hovered: false },
        { id: 'settings', label: 'Settings', x: 96, width: 96, active: false, hovered: true },
      ],
    },
    time: 0,
  });
  const halo = find(click, 'clickgui:active:halo');
  ok(halo, 'selected section halo exists');
  eq(halo.props.shape, 'halo-glow');
  eq(halo.props.variant, 'segmented');
  ok(halo.class.includes('x-0.00') && halo.class.includes('w-96.00'), 'halo spans the selected section rect');
  const idleHalo = halo.props.fill;
  const hovered = render({
    props: {
      ...base, mode: 'clickgui', width: 192, height: 34, mainWidth: 192, mainX: 0,
      compactAlpha: 1, expandedAlpha: 0,
      clickGuiActiveX: 0, clickGuiActiveWidth: 96, clickGuiActiveHover: 1,
      clickGuiTabs: [
        { id: 'modules', label: 'Modules', x: 0, width: 96, active: true, hovered: true },
        { id: 'settings', label: 'Settings', x: 96, width: 96, active: false, hovered: false },
      ],
    },
    time: 0,
  });
  ok(find(hovered, 'clickgui:active:halo').props.fill !== idleHalo, 'halo brightens on active section hover');
  ok(find(click, 'clickgui:active'), 'active pill exists');
  eq(find(click, 'clickgui:tab:0').props.text, 'Modules');
  eq(find(click, 'clickgui:tab:1').props.text, 'Settings');
  eq(find(click, 'clickgui:separator:1').props.shape, 'rect');
}

{
  const time = render({ props: { ...base, mode: 'time', mainWidth: 74, time: '09:41' }, time: 0 });
  eq(find(time, 'time').props.text, '09:41');
  eq(find(time, 'shell:shadow'), undefined);
  const pvp = render({ props: { ...base, mode: 'pvp', mainWidth: 80, pvpTimer: '7s' }, time: 0 });
  eq(find(pvp, 'pvp:timer').props.text, '7s');
  eq(find(pvp, 'shell:shadow'), undefined);
}

console.log(`Dynamic Island authoring: ${checks} assertions passed.`);
