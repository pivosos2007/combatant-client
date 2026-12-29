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
const { buildTemplate } = await import(new URL(
  '../../src/main/resources/assets/combatant/ui/modules/clickgui/workspace.js', import.meta.url));

let checks = 0;
const ok = (condition, message) => { assert.ok(condition, message); checks++; };
const eq = (actual, expected, message) => { assert.deepEqual(actual, expected, message); checks++; };
const near = (actual, expected, message) => { assert.ok(Math.abs(actual - expected) < 1e-6, message || `${actual} != ${expected}`); checks++; };
const all = (node, out = []) => { out.push(node); for (const child of node.children || []) all(child, out); return out; };
const find = (root, key) => all(root).find(node => node.key === key);
const actionOf = node => node.events?.click ?? node.props?.onClick ?? null;

const { modulesFixture } = await import('./modules-fixture.js');
for (const [width, height] of [[1920,1080], [2560,1080], [1440,1080], [1080,1920]]) {
  const props = modulesFixture(width, height);
  const root = buildTemplate({ props });
  eq(root.style.width, width);
  eq(root.style.height, height);
  const keys = all(root).map(n => n.key);
  eq(keys.length, new Set(keys).size);
  eq(actionOf(find(root, 'module:movement')), 'workspace:module:toggle:movement');
  eq(find(root, 'module:movement').events.secondaryClick, 'workspace:module:select:movement');
  eq(find(root, 'module:movement').events.auxiliaryClick, 'workspace:bind:module:movement/bind');
  eq(find(root, 'workspace:settings'), undefined);
  eq(find(root, 'workspace:search'), undefined);
  eq(find(root, 'groups:movement:all'), undefined);
  eq(find(root, 'category:combat:title').props.text, 'combat');
  eq(find(root, 'category:combat:module').props.text, 'Alpha');
  eq(find(root, 'category:combat:glass').props.glassRefraction, 0.012);
  eq(find(root, 'category:combat:glass').props.glassPreset, 'hud-large');
  eq(find(root, 'category:combat:glass').props.glassTint, '#FFB4DBF3');
  eq(find(root, 'category:combat:glass').props.fill.slice(0, 3), '#23');
  eq(find(root, 'category:combat:glass').props.stroke, undefined);
  eq(find(root, 'module:movement:name').style.fontFamily, 'Onest');
  eq(actionOf(find(root, 'range:field')), 'workspace:numeric:range');
  eq(find(root, 'mode:trigger'), undefined);
  eq(actionOf(find(root, 'mode:option:b')), 'workspace:option:b');
  eq(actionOf(find(root, 'flag')), 'workspace:flag');
  eq(actionOf(find(root, 'color:trigger')), 'workspace:fold:color');
  eq(find(root, 'color:rnb-face').props.shape, 'rounded-conic-gradient');
  ok(typeof find(root, 'color:rnb-face').props.midColor === 'string');
  eq(find(root, 'color:rnb-face').props.startColor, find(root, 'color:rnb-face').props.endColor);
  eq(actionOf(find(root, 'items')), null);
  const next = buildTemplate({ props: { ...props, search: 'a', searchFocused: true,
    palette: { ...props.palette, accent: '#FF66CCBB' } } });
  eq(actionOf(find(next, 'workspace:search:hit')), 'workspace:search:focus');
  eq(find(next, 'workspace:search:glass').props.glassRefraction, 0.012);
  eq(find(next, 'workspace:search:glass').props.glassPreset, 'hud-large');
  eq(find(next, 'workspace:search:frost'), undefined);
  eq(find(next, 'workspace:search:border'), undefined);
  eq(find(next, 'groups:movement'), undefined);
  eq(actionOf(find(next, 'workspace:search:clear')), 'workspace:search:clear');
  for (const key of ['workspace:search:glow', 'workspace:search:avatar:blob']) {
    ok(find(next, key).props.effectPalette.includes('#FF66CCBB'));
  }
  eq(find(next, 'flag:metal'), undefined);
  const closed = buildTemplate({ props: modulesFixture(width, height, 0) });
  eq(actionOf(find(closed, 'mode:option:b')), 'workspace:option:b');
  for (const key of ['color:reveal', 'color:sv', 'color:rnb-face']) eq(find(closed, key), undefined);
}

{
  const props = modulesFixture(1920, 1080);
  const color = props.panels[0].settings.find(s => s.kind === 'color');
  color.presets = ['#77EE99AA', '#FF004477'];
  color.rgb = true;
  color.rainbow = false;
  color.presetsOpen = true;
  const root = buildTemplate({ props });
  eq(actionOf(find(root, 'color:sv')), 'workspace:track:sv:color');
  for (const component of ['red', 'green', 'blue', 'alpha']) {
    eq(actionOf(find(root, 'color:' + component)), 'workspace:track:' + component + ':color');
  }
  eq(actionOf(find(root, 'color:preset:77EE99AA')), 'workspace:preset:77EE99AA:color');
  eq(find(root, 'color:preset:77EE99AA').events.secondaryClick, 'workspace:remove:77EE99AA:color');
  eq(actionOf(find(root, 'color:save')), 'workspace:save:color');
  eq(actionOf(find(root, 'color:rgb')), 'workspace:rgb:color');
  ok(find(root, 'color:reveal').props.intrinsicHeight > 120);
  eq(find(root, 'color:palette-row').props.stateValues.presets, true);
  eq(find(root, 'color:presets').props.stateValues.presets, true);
  eq(find(root, 'color:group').props.shape, 'rounded-gradient');
  eq(find(root, 'color:groupGlow'), undefined);
  eq(find(root, 'color:groupBase'), undefined);
  eq(find(root, 'color:presets:icon').props.scaleTo, 0.84);
  eq(find(root, 'color:presets:icon').props.scaleSignal, 'presets');
  eq(find(root, 'color:presets:icon:open').props.opacityReactive.terms.presets, 1);
  eq(find(root, 'color:save:icon').props.scaleTo, 1.16);
  eq(find(root, 'color:save:hover'), undefined);
  eq(find(root, 'color:save').children.length, 1);
  eq(find(root, 'color:preset:77EE99AA').props.scaleTo, undefined);
  eq(find(root, 'color').props.animation, undefined);
  color.expanded = false;
  color.progress = 0.1;
  eq(find(buildTemplate({ props }), 'color:reveal').props.disabled, true);
  props.panels[1].modules[0].listEdit = true;
  const target = find(buildTemplate({ props }), 'module:movement');
  eq(actionOf(target), 'workspace:list:movement');
  eq(target.events.secondaryClick, 'workspace:list:movement');
}

{
  const props = { ...modulesFixture(1920, 1080), statusText: 'Error', statusError: true, search: 'long search',
    searchFocused: true, selectionStart: 10, selectionEnd: 96, scrollOffset: 32, caretOffset: 96 };
  const root = buildTemplate({ props });
  eq(find(root, 'workspace:hint').props.text, 'Error');
  eq(find(root, 'workspace:search:selection').style.width, 64);
  eq(find(root, 'workspace:search:caret').style.left, 64);
  eq(find(root, 'workspace:search:value').props.textOffsetX, -32);
  eq(find(root, 'workspace:main-settings:content'), undefined);
}

// Custom control chrome: styled hint, halo fields, conic subcategories and bind marquee.
{
  const props = modulesFixture(1920, 1080);
  const panel = props.panels[0];
  panel.settings = [
    { key: 'flag', kind: 'boolean', label: 'Boolean', editable: true, selected: true,
      action: 'workspace:flag', pulseId: 2, pulseFresh: true },
    { key: 'range', kind: 'number', label: 'Distance', editable: true, numericValue: 3,
      min: 0, max: 10, value: '3.00', valueWidth: 12, editing: true, inputValue: '3.2',
      inputAlign: 4, selectionStart: 4, selectionEnd: 6, caret: 6, scrollOffset: 0,
      activityId: 2, rejectId: 1, rejectChar: 'a', rejectX: 6, rejectDir: 1,
      pulseId: 2, pulseFresh: true },
    { key: 'bind', kind: 'bind', label: 'Bind', value: 'LSHIFT+CONTROL+R', binding: true,
      editable: true, valueWidth: 80, activityId: 3 },
    { key: 'txt', kind: 'text', label: 'Text', value: 'some very long string value', editable: true },
    { key: 'txt2', kind: 'text', label: 'Text2', value: 'abc', editable: true, editing: true,
      inputValue: 'abcd', selectionStart: 1, selectionEnd: 3, caret: 4, scrollOffset: 0,
      activityId: 1, rejectId: 1, rejectChar: '!', rejectX: 4, rejectDir: 1 },
  ];
  const root = buildTemplate({ props: { ...props, statusText: 'Long status message',
    search: 'abc', searchFocused: true, searchActivity: 3,
    selectionStart: 1, selectionEnd: 3, caretOffset: 3, scrollOffset: 0 } });
  const hint = find(root, 'workspace:hint');
  eq(hint.props.runtimeMarquee, true);
  eq(hint.props.textGradient, true);
  eq(hint.style.clip, true);
  ok(hint.props.textGlowWidth > 0 && hint.props.textGlowStrength > 0);
  const search = find(root, 'workspace:search');
  eq(search.props.stateValues.editing, true);
  eq(find(root, 'workspace:search:glow').props.shape, 'halo-glow');
  eq(find(root, 'workspace:search:glow').props.opacityReactive.base, 0);
  eq(find(root, 'workspace:search:glow').style.left, 0);
  eq(find(root, 'workspace:search:glass').props.glassRefraction, 0.012);
  eq(find(root, 'workspace:search:border'), undefined);
  eq(find(root, 'workspace:search:typeRing'), undefined);
  const searchOrder = find(root, 'workspace:search').children.map(child => child.key);
  ok(searchOrder.indexOf('workspace:search:glass') < searchOrder.indexOf('workspace:search:hit'));
  eq(find(root, 'workspace:search:clear').props.scaleTo, 1.08);
  eq(find(root, 'workspace:search:clear').style.cursor, 'pointer');
  eq(find(root, 'workspace:search:clear:bg').props.fillReactive.mixTerms.hover, 0.32);
  eq(find(root, 'workspace:search:clear:glow').props.opacityReactive.terms.hover, 0.75);
  const hitChildren = find(root, 'workspace:search:hit').children;
  ok(hitChildren.findIndex(n => n.key === 'workspace:search:glow')
    < hitChildren.findIndex(n => n.key === 'workspace:search:typeGlow'));
  eq(find(root, 'workspace:search:typeGlow').props.animation.id, 'search-type:3');
  eq(find(root, 'workspace:search:selection').props.shape, 'rect');
  eq(find(root, 'workspace:search:caret').props.fill, '#FFFFFFFF');
  const panelRoot = buildTemplate({ props: modulesFixture(1920, 1080) });
  const conic = find(panelRoot, 'groups:movement:basic:conic');
  eq(conic.props.shape, 'rounded-conic-gradient');
  eq(conic.props.startColor, conic.props.endColor);
  eq(conic.props.phase, 0);
  eq(conic.props.rotationSeconds, 6);
  eq(conic.props.animation, undefined);
  const halo = find(root, 'flag:glow');
  eq(halo.props.shape, 'halo-glow');
  ok(halo.props.animation != null);
  eq(halo.props.opacityReactive.base, 0);
  eq(find(root, 'flag:burstGlow').props.animation.id, 'toggle-burst:flag:2');
  ok(['rounded', 'rounded-gradient'].includes(find(root, 'flag:card').props.shape));
  eq(find(root, 'flag:card').props.strokeReactive.alphaBase, 1);
  eq(find(root, 'flag:frost'), undefined);
  eq(find(root, 'flag:border'), undefined);
  ok(find(root, 'flag').children.findIndex(n => n.key === 'flag:glow')
    < find(root, 'flag').children.findIndex(n => n.key === 'flag:card'));
  eq(find(root, 'range:field:selection').props.shape, 'rect');
  eq(find(root, 'range:field:caret').props.fill, '#FFFFFFFF');
  ok(find(root, 'range:field:text').props.textOffsetX > 0);
  eq(find(root, 'range:field:text').props.text, '3.2');
  eq(find(root, 'range:field:reject').props.text, 'a');
  ok(find(root, 'range:field:errorHalo').props.animation != null);
  eq(find(root, 'range:field:glow').props.opacityReactive.base, 0);
  eq(find(root, 'range:field:fill').props.opacityReactive.base, 0);
  ok(find(root, 'range:field:border').props.stroke != null);
  ok(find(root, 'txt:field:border').props.strokeReactive != null);
  eq(find(root, 'range:field:focus'), undefined);
  ok(find(root, 'range:field').children.findIndex(n => n.key === 'range:field:glow')
    < find(root, 'range:field').children.findIndex(n => n.key === 'range:field:fill'));
  eq(find(root, 'txt:field:text').props.runtimeMarquee, true);
  eq(find(root, 'txt:field:text').style.clip, true);
  eq(find(root, 'txt2:field:selection').props.shape, 'rect');
  eq(find(root, 'txt2:field:caret').props.fill, '#FFFFFFFF');
  eq(find(root, 'txt2:field:text').props.text, 'abcd');
  eq(find(root, 'bind:label').props.runtimeMarquee, true);
  eq(find(root, 'bind:label').style.textOverflow, 'ellipsis');
  eq(find(root, 'bind:label').style.clip, true);
  eq(find(root, 'bind:summary').style.clip, true);
  eq(find(root, 'flag').props.animation, undefined);
  eq(find(root, 'range').props.animation, undefined);
  eq(find(root, 'bind').props.animation, undefined);
  eq(find(root, 'bind:glow').props.opacityReactive.base, 0);
  eq(find(root, 'bind:glow').props.opacityReactive.terms.editing, 1);
  eq(find(root, 'bind:bindPulse').props.animation.id, 'bind-pulse:bind:3');
  eq(find(root, 'bind:chipActive').props.opacityReactive.terms.editing, 1);
  eq(find(root, 'bind:summary').props.text, 'LSHIFT+CONTROL+R');
  eq(find(root, 'range:number').style.cursor, 'ew-resize');
  eq(find(root, 'range:number').children.map(n => n.key),
    ['range:rail', 'range:progress', 'range:knob']);
  eq(find(root, 'range:trackGlow'), undefined);
  eq(find(root, 'range:pulse'), undefined);
  eq(find(root, 'range:knobGlow'), undefined);
  ok(find(root, 'range:progress').props.renderWidth > 0);
  ok(find(root, 'range:progress').props.renderWidth < find(root, 'range:progress').style.width);
  eq(find(root, 'range:knob').props.scaleTo, undefined);
  ok(find(root, 'range').children.findIndex(n => n.key === 'range:field') < find(root, 'range').children.findIndex(n => n.key === 'range:number'));
  // Row slot clips its content and shifts the next row while visibility animates.
  const rowScale = find(root, 'range').style.height / 24;
  near(find(root, 'flag:slot').props.intrinsicHeight, 24 * rowScale);
  eq(find(root, 'flag:slot').style.clip, true);
  eq(find(root, 'flag:slot').style.overflow, 'hidden');
  eq(find(root, 'flag:clip').style.top, 0);
  // Row leave and partial visibility state share the same clipping wrapper.
  const baseFixture = modulesFixture(1920, 1080);
  const leavingProps = { ...baseFixture,
    panels: baseFixture.panels.map((p, i) => i === 0 ? { ...p, moduleId: 'alpha',
      settings: [{ key: 'flag', kind: 'boolean', label: 'Boolean', editable: true, selected: true,
        action: 'workspace:flag', rowAnim: 0.4, leaving: true }] } : p) };
  const leavingRoot = buildTemplate({ props: leavingProps });
  eq(find(leavingRoot, 'flag').props.animation, undefined);
  eq(find(leavingRoot, 'flag').props.disabled, true);
  eq(find(leavingRoot, 'flag:slot').props.disabled, true);
  ok(find(leavingRoot, 'flag:clip').props.paintTranslateY < 0);
  eq(find(leavingRoot, 'flag:slot').props.rowAnim, 0.4);
  const noFresh = buildTemplate({ props: { ...modulesFixture(1920, 1080),
    panels: modulesFixture(1920, 1080).panels.map((p, i) => i === 0 ? { ...p, moduleId: 'alpha',
      settings: [{ key: 'flag', kind: 'boolean', label: 'Boolean', editable: true, selected: true,
        action: 'workspace:flag', pulseId: 2, pulseFresh: false }] } : p) } });
  eq(find(noFresh, 'flag:burstGlow'), undefined);
}
// Numeric and text selection/caret stay inside the field's right text edge when scrolled to the end.
{
  const props = modulesFixture(1920, 1080);
  const panel = props.panels[0];
  panel.settings = [
    { key: 'range', kind: 'number', label: 'Distance', editable: true, numericValue: 3, min: 0, max: 10,
      value: '3.00', valueWidth: 12, editing: true, inputValue: '1234567.8912', inputAlign: 0,
      selectionStart: 4, selectionEnd: 20, caret: 20, scrollOffset: 0, activityId: 1 },
    { key: 'txt', kind: 'text', label: 'Text', value: 'x', editable: true, editing: true,
      inputValue: 'abcdefghijklmnop', selectionStart: 2, selectionEnd: 200, caret: 200, scrollOffset: 0 },
  ];
  const root = buildTemplate({ props });
  const field = find(root, 'range:field');
  const s = field.style.height / 11;
  const fieldW = field.style.width;
  const innerW = fieldW - 8 * s;
  const caretW = Math.max(0.7, 0.52 * s);
  const caret = find(root, 'range:field:caret');
  near(caret.style.left, 4 * s + innerW - caretW);
  near(caret.style.left + caretW, fieldW - 4 * s);
  const selection = find(root, 'range:field:selection');
  near(selection.style.left, 4 * s + 4 * s);
  near(selection.style.left + selection.style.width, fieldW - 4 * s);
  const textField = find(root, 'txt:field');
  const ts = textField.style.height / 13;
  const tinner = textField.style.width - 8 * ts;
  const tcaretW = Math.max(0.7, 0.5 * ts);
  const tcaret = find(root, 'txt:field:caret');
  near(tcaret.style.left, 4 * ts + tinner - tcaretW);
  near(tcaret.style.left + tcaretW, textField.style.width - 4 * ts);
  const tselection = find(root, 'txt:field:selection');
  near(tselection.style.left + tselection.style.width, textField.style.width - 4 * ts);
}
// Mode gradient-on-text, option group, clipped row transitions and restored tune button.
{
  const props = modulesFixture(1920, 1080);
  props.panels[0] = { ...props.panels[0], moduleId: 'alpha', title: 'Alpha',
    previews: [{ label: 'Tune visually', action: 'workspace:preview:alpha:model' }],
    settings: [
      { key: 'mode', kind: 'choice', label: 'Mode', editable: true,
        options: [
          { id: 'a', label: 'Alpha', labelWidth: 22, selected: false, action: '' },
          { id: 'b', label: 'Beta', labelWidth: 22, selected: true, action: '' },
          { id: 'c', label: 'Gamma', labelWidth: 22, selected: false, action: '' },
        ] },
      { key: 'group', kind: 'option_group', label: 'Group', editable: true, options: [
          { id: 'x', label: 'X', labelWidth: 10, selected: true, action: '' },
          { id: 'y', label: 'Y', labelWidth: 10, selected: false, action: '' },
        ] },
    ] };
  const root = buildTemplate({ props });
  eq(find(root, 'mode:optionWave'), undefined);
  eq(find(root, 'mode:container'), undefined);
  eq(find(root, 'group:container'), undefined);
  eq(find(root, 'mode:option:a:hover'), undefined);
  eq(find(root, 'group:option:x:hover'), undefined);
  const oldLabel = find(root, 'mode:option:a:label');
  eq(oldLabel.props.textGradient, true);
  eq(oldLabel.props.selectGradient, true);
  eq(oldLabel.props.gradientAngle, 0);
  eq(oldLabel.props.optionAccent, props.palette.accent);
  eq(oldLabel.props.gradientStartColor, oldLabel.props.gradientEndColor);
  eq(find(root, 'mode:option:b:label').props.color, props.palette.accent);
  eq(oldLabel.props.color, oldLabel.props.optionMuted);
  const groupLabel = find(root, 'group:option:x:label');
  eq(groupLabel.props.colorReactive.mixTerms.selected, 1);
  eq(groupLabel.props.colorReactive.mixTerms.hover, 0.36);
  const groupBox = find(root, 'group:option:x:box');
  eq(groupBox.props.stroke, undefined);
  eq(groupBox.props.fillReactive.mixTerms.selected, 1);
  eq(find(root, 'group:option:x:check').props.scaleTo, 1);
  eq(find(root, 'group:option:x:check').props.scaleSignal, 'selected');
  eq(find(root, 'group:option:x:check').props.opacityReactive.terms.selected, 1);
  eq(find(root, 'module:movement').props.animation.id, 'module-enter:movement');
  const tune = find(root, 'workspace:preview:alpha:model');
  ok(tune != null);
  eq(tune.props.scaleTo, undefined);
  eq(tune.style.backgroundColor, undefined);
  eq(tune.children.map(n => n.key), ['workspace:preview:alpha:model:glow',
    'workspace:preview:alpha:model:card', 'workspace:preview:alpha:model:content']);
  eq(tune.children[0].props.shape, 'halo-glow');
  eq(tune.children[0].props.opacityReactive.terms.hover, 0.85);
  eq(tune.children[0].props.emphasizedReactive.terms.hover, 1);
  eq(tune.children[1].props.shape, 'rounded');
  ok(tune.children[1].props.fill && tune.children[1].props.stroke);
  const tuneContent = find(root, 'workspace:preview:alpha:model:content');
  eq(tuneContent.style.width, 'fill');
  eq(tuneContent.style.height, 20 * (tune.style.height / 20));
  ok(tuneContent.style.paddingLeft > 0 && tuneContent.style.paddingRight > 0);
  eq(find(root, 'workspace:preview:alpha:model:icon').props.asset, 'eye');
  eq(find(root, 'workspace:preview:alpha:model:chevron'), undefined);
  // Partially visible rows expand/collapse via clipped height and centered slide.
  const rowProps = modulesFixture(1920, 1080);
  const rowPanel = rowProps.panels[0];
  rowPanel.settings = [
    { key: 'revealed', kind: 'boolean', label: 'Revealed', editable: true, selected: true,
      action: 'workspace:flag', rowAnim: 0.25 },
    { key: 'after', kind: 'number', label: 'After', editable: true, numericValue: 1, min: 0, max: 5,
      value: '1', rowAnim: 1 },
  ];
  const rowRoot = buildTemplate({ props: rowProps });
  const slot = find(rowRoot, 'revealed:slot');
  const clip = find(rowRoot, 'revealed:clip');
  const ss = find(rowRoot, 'after').style.height / 24;
  ok(Math.abs(slot.props.intrinsicHeight - 24 * ss * 0.25) < 0.001);
  ok(Math.abs(clip.props.paintTranslateY + 24 * ss * 0.375) < 0.001);
  eq(slot.props.rowAnim, 0.25);
  eq(clip.style.height, 24 * ss);
  const afterColor = buildTemplate({ props: { ...modulesFixture(1920, 1080),
    panels: modulesFixture(1920, 1080).panels.map((p, i) => i === 0 ? { ...p, moduleId: 'alpha',
      settings: [{ key: 'color', kind: 'color', label: 'Color', editable: true, rowAnim: 0.5,
        expanded: false, progress: 0, value: '#FF2299AA', hueColor: '#FF00FFFF', alphaAllowed: true,
        rainbow: false, hue: 0, saturation: 0, brightness: 0, alpha: 1 }] } : p) } });
  eq(find(afterColor, 'color:slot') != null, true);
  eq(find(afterColor, 'color:slot').style.clip, true);
}
// The script has no legacy ClickGui references and is owned by a live host asset.
{
  const source = readFileSync(new URL(
    '../../src/main/resources/assets/combatant/ui/modules/clickgui/workspace.js', import.meta.url), 'utf8');
  ok(!source.includes('theme_preview') && !source.includes('settings_panel'));
  ok(source.includes("export function buildTemplate") && source.includes("export function render"));
}

console.log(`GUI workspace authoring: ${checks} assertions passed.`);
