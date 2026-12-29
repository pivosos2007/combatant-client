/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import { stageUiOverlay } from './stage-ui-overlay.mjs';

const stage = stageUiOverlay('combatant-cult-color-picker-');
globalThis.__combatant_ui_contract = stage.contract;
globalThis.__combatant_ui_validation = process.argv.includes('--strict');
let checks = 0;
const ok = (condition, message) => { assert.ok(condition, message); checks++; };
const eq = (actual, expected, message) => { assert.equal(actual, expected, message); checks++; };
const bad = (fn, ErrorType, message) => {
  assert.throws(fn, error => error instanceof ErrorType, message);
  checks++;
};
function find(node, key, out = []) {
  if (!node || typeof node !== 'object') return out;
  if (node.key === key) out.push(node);
  for (const child of node.children ?? []) find(child, key, out);
  return out;
}
function child(node, key) {
  const matches = find(node, key);
  eq(matches.length, 1, `unique child ${key}`);
  return matches[0];
}
function walk(node, visit) {
  visit(node);
  for (const childNode of node.children ?? []) walk(childNode, visit);
}
function validateTree(root, label) {
  const keys = new Set();
  walk(root, node => {
    ok(typeof node.key === 'string' && node.key.length > 0, `${label}: key`);
    ok(!keys.has(node.key), `${label}: duplicate key ${node.key}`);
    keys.add(node.key);
    eq(String(node.class ?? ''), '', `${label}: no legacy class ${node.key}`);
    ok(typeof node.type === 'string' && node.type.length > 0, `${label}: type`);
  });
}

try {
  const { ui } = await import(new URL('ui.js', stage.api));
  globalThis.ui = ui;
  const abstract = await import(new URL('kits/common/abstract.js', stage.api));
  const cult = await import(new URL('kits/common/cult.js', stage.api));
  const {
    CultFoundation, CultColorPicker, CULT_COLOR_PRESETS, cultKit,
  } = cult;

  ok(CultColorPicker.prototype instanceof abstract.AbstractFieldComponent, 'picker extends field base');
  eq(cultKit.ColorPicker, CultColorPicker, 'cultKit ColorPicker');
  eq(Object.keys(cultKit).length, 31, 'thirty-one Cult kit elements');
  ok(Object.isFrozen(CULT_COLOR_PRESETS), 'presets frozen');
  eq(CULT_COLOR_PRESETS.length, 12, 'twelve source presets');
  eq(CULT_COLOR_PRESETS[0], '#FF3B30', 'first source preset');
  eq(CULT_COLOR_PRESETS[11], '#D1D1D6', 'last source preset');

  // Closed trigger: swatch, trimmed value, chevron and no panel.
  const closed = CultColorPicker.render({
    key: 'cp', color: '#FF3B30', onToggle: 'lab:cult:color:toggle',
  });
  validateTree(closed, 'closed');
  eq(closed.type, 'column', 'picker root column');
  eq(closed.style.width, 200, 'trigger default width');
  eq(closed.props.dataState, 'closed', 'closed state');
  const trigger = child(closed, 'cp:trigger');
  eq(trigger.type, 'button', 'trigger button');
  eq(trigger.style.width, 200, 'trigger width');
  eq(trigger.style.minHeight, 40, 'trigger height');
  eq(trigger.style.borderRadius, 8, 'trigger radius');
  eq(trigger.style.backgroundColor, CultFoundation.dark.surface, 'trigger surface');
  eq(trigger.events.click, 'lab:cult:color:toggle', 'trigger action');
  eq(trigger.props.role, 'button', 'trigger role');
  eq(trigger.props.ariaLabel, 'Color picker', 'trigger label');
  eq(trigger.props.dataState, 'closed', 'trigger data state');
  eq(child(trigger, 'cp:trigger:swatch').props.fill, '#FFFF3B30', 'trigger swatch fill');
  eq(child(trigger, 'cp:trigger:swatch').props.shape, 'circle', 'trigger swatch circle');
  eq(child(trigger, 'cp:trigger:swatch').style.width, 16, 'trigger swatch size');
  eq(child(trigger, 'cp:trigger:value').props.text, '#FF3B30', 'trigger color text');
  eq(child(trigger, 'cp:trigger:chevron').props.asset, 'chevron-down', 'trigger chevron');
  eq(child(trigger, 'cp:trigger:chevron').style.opacity, 0.5, 'trigger chevron opacity');
  eq(find(closed, 'cp:panel').length, 0, 'closed picker hides panel');
  const long = CultColorPicker.render({
    key: 'long', color: '#FF3B30', inputValue: 'hsl(240.4, 55.2%, 60.1%)',
  });
  eq(child(long, 'long:trigger:value').props.text, 'hsl(240.4, 55.2%,...', 'trigger trims to 20 chars');

  // Open panel with source area, hue track, input row and preset grid.
  const open = CultColorPicker.render({
    key: 'cp', color: '#FF3B30', open: true,
    inputValue: '#FF3B30', inputFocused: true, inputCaretOffset: 7,
    onToggle: 'lab:cult:color:toggle', onChange: 'lab:cult:color:area',
    onHueChange: 'lab:cult:color:hue', onInputFocus: 'lab:cult:color:input',
    presetActionPrefix: 'lab:cult:color:preset:',
  });
  validateTree(open, 'open');
  eq(open.style.width, 240, 'open root width expands to panel');
  eq(open.props.dataState, 'open', 'open state');
  const panel = child(open, 'cp:panel');
  eq(panel.style.width, 240, 'panel width');
  eq(panel.style.paddingLeft, 12, 'panel padding');
  eq(panel.style.gap, 12, 'panel stack gap');
  eq(panel.style.borderRadius, 10, 'panel radius');
  eq(panel.style.backgroundColor, CultFoundation.dark.surface, 'panel surface');
  eq(panel.props.role, 'group', 'panel role');
  eq(panel.props.dataSlot, 'color-picker-panel', 'panel slot');
  eq(panel.props.runtimeOpacity, 0, 'panel mount opacity start');
  eq(panel.props.paintScale, 0.95, 'panel mount scale start');
  eq(panel.props.animation.mount.length, 2, 'panel enters with opacity and scale');
  eq(panel.props.animation.mount[0].durationMs, 200, 'panel enter duration');

  const area = child(panel, 'cp:panel:area');
  eq(area.type, 'button', 'area button');
  eq(area.style.width, 216, 'area width');
  eq(area.style.height, 160, 'area height');
  eq(area.style.borderRadius, 8, 'area radius');
  eq(area.style.cursor, 'crosshair', 'area cursor');
  eq(area.events.click, 'lab:cult:color:area', 'area action');
  eq(child(area, 'cp:panel:area:base').props.fill, '#FFFF0D00', 'area base hue');
  const white = child(area, 'cp:panel:area:white');
  eq(white.props.startColor, '#FFFFFFFF', 'area white edge');
  eq(white.props.endColor, '#00FFFFFF', 'area transparent red edge');
  eq(white.props.angle, 0, 'area horizontal gradient');
  const black = child(area, 'cp:panel:area:black');
  eq(black.props.startColor, '#00000000', 'area transparent top');
  eq(black.props.endColor, '#FF000000', 'area black bottom');
  eq(black.props.angle, 90, 'area vertical gradient');
  const handle = child(area, 'cp:panel:area:handle');
  eq(handle.style.left, 166.96, 'red hue area handle x at saturation');
  eq(handle.style.top, -8, 'red value handle y');
  eq(handle.props.scaleTo, 1.2, 'handle hover scale');
  eq(handle.props.scaleSignal, 'hover', 'handle hover signal');
  eq(handle.props.stateSource, 'parent', 'handle reads area hover');
  eq(child(handle, 'cp:panel:area:handle:dot').props.fill, '#FFFF3B30', 'handle current color');
  eq(child(handle, 'cp:panel:area:handle:dot').props.stroke, '#FFFFFFFF', 'handle white border');

  const hue = child(panel, 'cp:panel:hue');
  eq(hue.type, 'button', 'hue button');
  eq(hue.style.width, 216, 'hue width');
  eq(hue.style.height, 22, 'hue height');
  eq(hue.style.cursor, 'pointer', 'hue cursor');
  eq(hue.events.click, 'lab:cult:color:hue', 'hue action');
  const track = child(hue, 'cp:panel:hue:track');
  eq(track.style.height, 12, 'hue track height');
  eq(track.style.borderRadius, 6, 'hue track radius');
  eq(track.children.length, 6, 'six hue gradient segments');
  eq(child(track, 'cp:panel:hue:track:seg:0').props.startColor, '#FFFF0000', 'hue red start');
  eq(child(track, 'cp:panel:hue:track:seg:0').props.endColor, '#FFFFFF00', 'hue yellow stop');
  eq(child(track, 'cp:panel:hue:track:seg:5').props.endColor, '#FFFF0000', 'hue wraps to red');
  const thumb = child(hue, 'cp:panel:hue:thumb');
  eq(thumb.style.left, -6.2, 'red hue thumb centered on start hue');
  eq(thumb.style.top, 3, 'hue thumb vertical center');
  eq(thumb.props.scaleTo, 1.05, 'hue thumb hover scale');
  eq(child(thumb, 'cp:panel:hue:thumb:dot').props.fill, '#FFFF0D00', 'hue thumb color');

  const input = child(panel, 'cp:panel:input');
  eq(input.type, 'button', 'input shell button');
  eq(input.style.height, 32, 'input height');
  eq(input.style.width, 176, 'input width beside preview');
  eq(input.style.borderRadius, 6, 'input radius');
  eq(input.style.cursor, 'text', 'input cursor');
  eq(input.events.click, 'lab:cult:color:input', 'input focus action');
  eq(child(input, 'cp:panel:input:value').props.text, '#FF3B30', 'input text');
  ok(find(input, 'cp:panel:input:caret').length === 1, 'focused input caret');
  eq(child(input, 'cp:panel:input:caret').style.left, 7, 'caret offset inside padded field');
  eq(child(panel, 'cp:panel:preview:swatch').props.fill, '#FFFF3B30', 'preview swatch');
  eq(child(panel, 'cp:panel:preview:swatch').style.left, 0, 'preview shape inset style');
  eq(child(panel, 'cp:panel:preview').style.width, 32, 'preview size');
  eq(child(panel, 'cp:panel:presets').style.width, 216, 'presets row width');

  for (let i = 0; i < 12; i++) {
    const preset = child(panel, `cp:panel:preset:${i}`);
    eq(preset.style.backgroundColor, `#FF${CULT_COLOR_PRESETS[i].slice(1)}`, `preset ${i} fill`);
    eq(preset.style.width, 28, `preset ${i} width`);
    eq(preset.style.height, 28, `preset ${i} height`);
    eq(preset.style.borderRadius, 14, `preset ${i} circle`);
    eq(preset.events.click, `lab:cult:color:preset:${i}`, `preset ${i} action`);
    eq(preset.props.scaleTo, 0.9, `preset ${i} press scale`);
  }
  eq(child(panel, 'cp:panel:preset:0').props.dataState, 'selected', 'selected preset state');
  eq(child(panel, 'cp:panel:preset:0').style.borderColor, CultFoundation.dark.text, 'selected preset ring');
  const check = child(panel, 'cp:panel:preset:0:check');
  eq(check.props.asset, 'check', 'selected preset check icon');
  eq(check.props.tint, '#FFFFFFFF', 'selected check white');
  eq(check.props.animation.mount[0].durationMs, 200, 'check enters in 200ms');
  eq(find(panel, 'cp:panel:preset:1:check').length, 0, 'unselected preset has no check');

  // Controlled color state drives HSL geometry and selected preset.
  const blue = CultColorPicker.render({
    key: 'blue', color: '#007AFF', open: true, inputValue: '#007AFF',
    presetActionPrefix: 'p:', onChange: 'area', onHueChange: 'hue',
  });
  validateTree(blue, 'blue');
  const bluePanel = child(blue, 'blue:panel');
  eq(child(bluePanel, 'blue:panel:area:base').props.fill, '#FF007BFF', 'blue area hue');
  eq(child(bluePanel, 'blue:panel:preset:5').props.dataState, 'selected', 'source preset 5 selected');
  ok(find(bluePanel, 'blue:panel:preset:0:check').length === 0, 'red preset no longer selected');
  const blueHue = child(bluePanel, 'blue:panel:hue:thumb');
  ok(blueHue.style.left > 116 && blueHue.style.left < 121, 'blue hue thumb near 211 degrees');
  const blueHandle = child(bluePanel, 'blue:panel:area:handle');
  eq(blueHandle.style.left, 208, 'blue handle saturation position');
  eq(blueHandle.style.top, -8, 'blue handle value position');
  eq(child(bluePanel, 'blue:panel:area:handle:dot').props.fill, '#FF007AFF', 'blue handle color');

  // HSL input, invalid draft and custom presets/placeholder.
  const hsl = CultColorPicker.render({
    key: 'hsl', color: '#FF3B30', open: true, inputValue: 'hsl(120, 100%, 50%)',
    presets: ['#00FF00', '#0000FF'], placeholder: 'Pick a color',
  });
  validateTree(hsl, 'hsl');
  const hslPanel = child(hsl, 'hsl:panel');
  eq(child(hslPanel, 'hsl:panel:preview:swatch').props.fill, '#FF00FF00', 'valid HSL draft preview');
  eq(child(hslPanel, 'hsl:panel:preset:0').props.dataState, 'idle', 'HSL draft does not match hex preset text');
  ok(find(hslPanel, 'hsl:panel:preset:2').length === 0, 'custom preset count');
  eq(child(hslPanel, 'hsl:panel:input-row').children.length, 2, 'input row has field and preview');
  const invalid = CultColorPicker.render({
    key: 'bad-draft', color: '#FF3B30', open: true, inputValue: 'not-a-color',
  });
  validateTree(invalid, 'bad-draft');
  eq(child(invalid, 'bad-draft:panel:input').style.borderColor, '#CCFF6467', 'invalid draft border');
  eq(child(invalid, 'bad-draft:panel:preview:swatch').props.fill, '#FFFF3B30', 'invalid draft keeps color swatch');
  eq(find(invalid, 'bad-draft:panel:preset:0:check').length, 0, 'invalid draft selects no preset');
  const placeholder = CultColorPicker.render({
    key: 'ph', color: '#FF3B30', open: true, inputValue: '',
  });
  eq(child(placeholder, 'ph:panel:input:value').props.text, '#RRGGBB or hsl(h, s%, l%)',
    'empty input shows source placeholder');

  // Reduced motion, disabled/readOnly and parsing defaults.
  const reduced = CultColorPicker.render({
    key: 'rm', color: '#FF3B30', open: true, reducedMotion: true,
    presetActionPrefix: 'p:', onChange: 'area', onHueChange: 'hue',
  });
  validateTree(reduced, 'reduced');
  const rmPanel = child(reduced, 'rm:panel');
  eq(rmPanel.props.animation, undefined, 'reduced motion stops panel mount animation');
  eq(rmPanel.props.runtimeOpacity, undefined, 'reduced motion keeps panel visible');
  eq(child(reduced, 'rm:panel:area:handle').props.scaleTo, 1, 'reduced handle scale');
  eq(child(reduced, 'rm:panel:hue:thumb').props.scaleTo, 1, 'reduced hue scale');
  eq(child(reduced, 'rm:panel:preset:0').props.scaleTo, 1, 'reduced preset press scale');
  eq(child(reduced, 'rm:panel:preset:0:check').props.animation, undefined, 'reduced check has no mount animation');
  const disabled = CultColorPicker.render({
    key: 'dis', color: '#FF3B30', open: true, disabled: true,
    onToggle: 'toggle', onChange: 'area', onHueChange: 'hue', presetActionPrefix: 'p:',
  });
  validateTree(disabled, 'disabled');
  eq(disabled.props.dataState, 'closed', 'disabled hides panel');
  eq(child(disabled, 'dis:trigger').events.click, undefined, 'disabled trigger action withheld');
  eq(child(disabled, 'dis:trigger').props.disabled, true, 'disabled trigger flag');
  eq(child(disabled, 'dis:trigger').style.opacity, 0.5, 'disabled trigger opacity');
  const fallback = CultColorPicker.render({ key: 'fallback', color: 'not-a-color', open: true });
  validateTree(fallback, 'fallback');
  eq(child(fallback, 'fallback:trigger:swatch').props.fill, '#FFFF3B30', 'invalid color falls back to presets[0]');
  eq(child(fallback, 'fallback:panel:area:base').props.fill, '#FFFF0D00', 'fallback hue');
  const argb = CultColorPicker.render({ key: 'argb', color: '#8033CC99', open: true, inputValue: '#8033CC99' });
  validateTree(argb, 'argb');
  eq(child(argb, 'argb:trigger:swatch').props.fill, '#8033CC99', 'ARGB color preserves alpha on swatch');
  eq(child(argb, 'argb:panel:area:base').props.fill, '#FF00FFAA', 'ARGB hue ignores alpha');
  eq(child(argb, 'argb:panel:input:value').props.text, '#8033CC99', 'ARGB input display');

  bad(() => CultColorPicker.render({ key: 'bad', onToggle: 42 }), TypeError, 'bad toggle action');
  bad(() => CultColorPicker.render({ key: 'bad', onChange: 42 }), TypeError, 'bad area action');
  bad(() => CultColorPicker.render({ key: 'bad', onHueChange: 42 }), TypeError, 'bad hue action');
  bad(() => CultColorPicker.render({ key: 'bad', onInputFocus: 42 }), TypeError, 'bad focus action');
  bad(() => CultColorPicker.render({ key: 'bad', presetActionPrefix: 42 }), TypeError, 'bad preset prefix');
  bad(() => CultColorPicker.render({ key: 'bad', presets: 'red' }), TypeError, 'bad presets type');
  bad(() => CultColorPicker.render({ key: 'bad', presets: ['red'] }), TypeError, 'bad preset color');
  bad(() => CultColorPicker.render({ key: 'bad', presets: ['hsl(0, 100%, 50%)'] }), TypeError,
    'hsl preset rejected');
  bad(() => CultColorPicker.render({ key: 'bad', reducedMotion: 'no' }), TypeError, 'bad reduced motion');

  console.log(`Cult color picker: ${checks} checks (${globalThis.__combatant_ui_validation ? 'strict' : 'release'})`);
} finally {
  stage.dispose();
}
