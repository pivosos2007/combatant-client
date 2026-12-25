/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import { stageUiOverlay } from './stage-ui-overlay.mjs';

const stage = stageUiOverlay('combatant-base-');
globalThis.__combatant_ui_contract = stage.contract;
globalThis.__combatant_ui_validation = process.argv.includes('--strict');
let checks = 0;
const ok = (condition, message) => { assert.ok(condition, message); checks++; };
const eq = (actual, expected, message) => { assert.equal(actual, expected, message); checks++; };
const bad = (fn, message) => { assert.throws(fn, TypeError, message); checks++; };

try {
  const { ui } = await import(new URL('ui.js', stage.api));
  globalThis.ui = ui;
  const base = await import(new URL('kits/common/base.js', stage.api));
  const { SpectrumFoundation } = await import(new URL('kits/adobe/spectrum2/foundation.js', stage.api));
  const { SpectrumKit } = await import(new URL('kits/adobe/spectrum2/components.js', stage.api));
  const { Material3Kit } = await import(new URL('kits/google/material3/components.js', stage.api));
  const {
    kitTheme, kitPalette, kitScope, token, withOpacity, opacityAlpha, textStyle, text, icon,
    box, surfaceStyle, row, column, stack, panel, frame, kitMotions, metric, isPassive, kitCommon,
  } = base;

  // Shared theme/palette contract.
  ok(Object.isFrozen(kitTheme.colors), 'theme colors frozen');
  ok(Object.isFrozen(kitTheme.typography), 'theme typography frozen');
  eq(kitTheme.colors.accent, SpectrumFoundation.dark.accent, 'shared accent token');
  for (const key of Object.keys(kitTheme.colors)) eq(SpectrumFoundation.colors({})[key], kitTheme.colors[key], `palette ${key}`);
  const palette = kitPalette(SpectrumFoundation.dark, { accent: '#ff112233' }, 'test');
  eq(palette.accent, '#FF112233', 'palette override');
  bad(() => kitPalette(SpectrumFoundation.dark, { accent: 'red' }, 'test'), 'invalid color rejected');
  bad(() => kitPalette(null, {}, 'test'), 'non-object defaults rejected');
  bad(() => kitPalette([], {}, 'test'), 'array defaults rejected');
  eq(kitScope(undefined), kitTheme, 'default scope');
  const compact = kitScope(kitTheme, { colors: { accent: '#FF112233' } }, 'compact');
  eq(compact.colors.accent, '#FF112233', 'derived palette');
  eq(compact.metrics.controlHeight, 24, 'derived density');
  bad(() => kitScope({}, {}, 'compact'), 'invalid scope rejected');
  eq(token(kitTheme, 'colors', 'accent'), kitTheme.colors.accent, 'token lookup');
  eq(token(kitTheme, 'spacing', 'md'), 12, 'spacing token');
  eq(token(kitTheme, 'radii', 'md'), 8, 'radius token');
  bad(() => token(kitTheme, 'nope', 'x'), 'unknown group rejected');
  bad(() => token(kitTheme, 'colors', 'nope'), 'unknown key rejected');

  // Color helpers preserve alpha semantics.
  eq(withOpacity('#FF112233', .5), '#80112233', 'alpha replacement');
  eq(withOpacity('#112233', 1), '#FF112233', 'rgb normalization');
  eq(withOpacity('#FF112233', 2), '#FF112233', 'alpha clamp high');
  eq(withOpacity('#FF112233', -1), '#00112233', 'alpha clamp low');
  eq(withOpacity('#FF112233', NaN), '#00112233', 'alpha non-finite');
  eq(opacityAlpha('#80112233'), 128 / 255, 'opacityAlpha');
  bad(() => withOpacity('blue', .5), 'invalid withOpacity color');
  bad(() => opacityAlpha(7), 'invalid opacityAlpha color');

  // Text style, text, icon and box helpers are passive canonical native nodes.
  const ts = textStyle({ size: 18, strong: true, color: '#FFFFFFFF', align: 'center' });
  eq(ts.fontSize, 18); eq(ts.fontWeight, 600); eq(ts.lineHeight, 24);
  eq(ts.textAlign, 'center'); eq(ts.whiteSpace, 'nowrap'); eq(ts.maxLines, 1);
  eq(textStyle({ size: 14, fontFamily: 'Montserrat', weight: 500, strong: true }).fontWeight, 500,
    'explicit medium weight');
  eq(textStyle({ size: 14, fontFamily: 'Montserrat', strong: true }).fontWeight, 600, 'strong weight');
  eq(textStyle({ size: 14, strong: true, weight: 700 }).fontWeight, 700, 'explicit weight');
  eq(textStyle({ size: 14, wrap: true, maxLines: 3 }).whiteSpace, 'normal', 'wrap');
  eq(textStyle({ size: 14, wrap: true, maxLines: 3 }).maxLines, 3, 'wrap lines');
  eq(textStyle({ size: 14, ellipsis: false }).textOverflow, 'clip', 'clip');
  const txt = text('label', 'Hello', { size: 16, strong: true, color: '#FFFFFFFF',
    style: { flexGrow: 1, minWidth: 0 } });
  eq(txt.type, 'text'); eq(txt.props.text, 'Hello'); eq(txt.props.interactive, false);
  eq(txt.props.pointerEvents, 'none'); eq(txt.style.flexGrow, 1); eq(txt.style.minWidth, 0);
  eq(txt.style.fontSize, 16); eq(txt.style.color, '#FFFFFFFF');
  const reactive = text('label', 'R', { colorReactive: { base: '#FFFFFFFF', mix: '#FF000000', mixTerms: { selected: 1 } } });
  eq(reactive.props.stateSource, 'parent');
  ok(reactive.props.colorReactive && reactive.props.colorReactive.mixTerms.selected === 1);
  const ic = icon('ic', 'check', { tint: '#FFFFFFFF', width: 18, height: 18 });
  eq(ic.type, 'svg'); eq(ic.props.asset, 'check'); eq(ic.style.width, 18); eq(ic.style.height, 18);
  eq(ic.props.pointerEvents, 'none');
  bad(() => icon('ic', '', {}), 'blank icon asset rejected');
  const b = box('bx', { radius: 6, fill: '#FF112233', stroke: '#FFFFFFFF', strokeWidth: 1, width: 20, height: 12 });
  eq(b.type, 'shape'); eq(b.props.fill, '#FF112233'); eq(b.props.stroke, '#FFFFFFFF');
  eq(b.style.width, 20); eq(b.style.height, 12); eq(b.props.interactive, false);
  const ss = surfaceStyle({ fill: '#FF112233', border: '#FFFFFFFF', borderWidth: 2, radius: 8, opacity: .5 });
  eq(ss.backgroundColor, '#FF112233'); eq(ss.borderColor, '#FFFFFFFF'); eq(ss.borderWidth, 2);
  eq(ss.borderRadius, 8); eq(ss.opacity, .5);

  // Flow helpers use native flex style, never utility classes or manual positions.
  const r = row({ key: 'r', gap: 8, align: 'center', justify: 'between' }, [
    text('a', 'A'), text('b', 'B'),
  ]);
  eq(r.type, 'row'); eq(r.style.display, 'flex'); eq(r.style.flexDirection, 'row');
  eq(r.style.gap, 8); eq(r.style.alignItems, 'center'); eq(r.style.justifyContent, 'between');
  eq(r.children.length, 2); eq(r.props.interactive, false); eq(r.props.pointerEvents, 'none');
  eq(r.class, '');
  const c = column({ key: 'c', gap: 4, style: { padding: 6 } }, [text('a', 'A')]);
  eq(c.type, 'column'); eq(c.style.flexDirection, 'column'); eq(c.style.paddingLeft, 6);
  ok(c.children.length === 1);
  const s = stack({ key: 's', style: { width: 40, height: 20 } }, [text('a', 'A')]);
  eq(s.type, 'stack'); eq(s.style.position, 'relative'); eq(s.style.width, 40);
  ok(s.children.length === 1);
  const p = panel({ key: 'p', style: { padding: 8 } }, [text('a', 'A')]);
  eq(p.type, 'panel'); eq(p.style.paddingLeft, 8); ok(p.children.length === 1);
  const nested = row({ key: 'n', children: [text('x', 'X')] });
  eq(nested.children.length, 1, 'options.children fallback');
  eq(frame(20, 30).width, 20); eq(frame(undefined, 30).width, undefined);
  bad(() => row({ key: 'r', gap: -1 }), 'negative gap rejected');

  // Motion and metric helpers.
  ok(Object.isFrozen(kitMotions) && Object.isFrozen(kitMotions.hover));
  eq(metric(12, 4), 12); eq(metric(NaN, 4), 4); eq(metric(-2, 4), 0); eq(metric('8', 4), 4);
  ok(isPassive(text('p', 'x')), 'text is passive');
  ok(!isPassive(ui.button({ key: 'b', interactive: true })), 'button is active');
  ok(Object.isFrozen(kitCommon));
  ok(kitCommon.theme === kitTheme);

  // Both kit families register every shared role through kit.define and render.
  for (const [name, resolve] of [['spectrum2', SpectrumKit], ['material3', Material3Kit]]) {
    const roles = resolve(kitTheme);
    ok(Object.isFrozen(roles), `${name}: roles frozen`);
    const expected = ['actionButton', 'iconButton', 'toggleButton', 'checkbox', 'radio',
      'singleChoice', 'multipleChoice', 'numberStepper', 'disclosure', 'tabs', 'panel', 'section',
      'card', 'settingRow', 'detailRow'].sort();
    eq(Object.keys(roles).sort().join(','), expected.join(','), `${name}: all roles`);
    ok(resolve(kitTheme) === roles, `${name}: cached per scope`);
    const action = roles.actionButton({ key: 'a', label: 'Action', onClick: 'lab:a' });
    eq(action.type, 'button'); eq(action.events.click, 'lab:a'); eq(action.props.stateValues.disabled, false);
    const disabled = roles.actionButton({ key: 'a', label: 'Action', onClick: 'lab:a', disabled: true });
    eq(disabled.props.disabled, true); eq(disabled.events.click, 'lab:a');
    const iconButton = roles.iconButton({ key: 'i', icon: 'check', onClick: 'lab:i' });
    ok(iconButton.children.some(node => node.type === 'svg'), `${name}: icon button`);
    const toggle = roles.toggleButton({ key: 't', label: 'Toggle', selected: true, onClick: 'lab:t' });
    eq(toggle.props.stateValues.selected, true);
    const checkbox = roles.checkbox({ key: 'c', label: 'Check', selected: true, indeterminate: true, onClick: 'lab:c' });
    eq(checkbox.props.stateValues.selected, true); eq(checkbox.props.stateValues.indeterminate, true);
    const radio = roles.radio({ key: 'r', label: 'Radio', selected: true, onClick: 'lab:r' });
    eq(radio.props.stateValues.selected, true);
    const choice = roles.singleChoice({ key: 'ch', direction: 'column',
      items: [{ id: 'one', label: 'One', onClick: 'lab:one' }, { id: 'two', label: 'Two', onClick: 'lab:two' }],
      selected: 'one' });
    eq(choice.type, 'column'); eq(choice.children.length, 2);
    ok(choice.children[0].props.stateValues.selected === true);
    eq(choice.children[1].props.stateValues.selected, false);
    const multi = roles.multipleChoice({ key: 'm', direction: 'column',
      items: [{ id: 'one', label: 'One', onClick: 'lab:one' }], selected: ['one'] });
    eq(multi.children[0].props.stateValues.selected, true);
    const stepper = roles.numberStepper({ key: 'st', value: 5, canIncrement: true, canDecrement: true,
      onIncrement: 'lab:inc', onDecrement: 'lab:dec' });
    eq(stepper.type, 'row'); eq(stepper.children.length, 3);
    eq(stepper.children[0].events.click, 'lab:dec'); eq(stepper.children[2].events.click, 'lab:inc');
    eq(stepper.children[1].type, 'text'); eq(stepper.children[1].props.text, '5');
    const disclosure = roles.disclosure({ key: 'd', label: 'More', content: 'Body', open: true, onToggle: 'lab:toggle' });
    eq(disclosure.type, 'column'); eq(disclosure.children.length, 2);
    eq(disclosure.children[0].type, 'button'); eq(disclosure.children[0].events.click, 'lab:toggle');
    eq(disclosure.children[1].type, 'column'); eq(disclosure.children[1].children[0].props.text, 'Body');
    const tabs = roles.tabs({ key: 'tb', items: [{ id: 'a', label: 'A', onClick: 'lab:a' },
      { id: 'b', label: 'B', onClick: 'lab:b' }], selected: 'a' });
    eq(tabs.type, 'column'); eq(tabs.children.length, 2);
    const tabStrip = tabs.children[0];
    eq(tabStrip.children.length, 2); eq(tabStrip.children[0].props.stateValues.selected, true);
    // The tab panel receives the selected item's label when no content field is authored.
    eq(tabs.children[1].type, 'column'); eq(tabs.children[1].children[0].props.text, 'A');
    const panelNode = roles.card({ key: 'card', children: [text('body', 'Body')] });
    eq(panelNode.type, 'column'); eq(panelNode.children.length, 1);
    const rowNode = roles.settingRow({ key: 'row', slots: { label: [text('l', 'Label')], description: [text('d', 'Desc')] },
      children: [text('body', 'Body')] });
    eq(rowNode.type, 'row'); ok(rowNode.children.length >= 1);
  }

  console.log(`Kit base and families: ${checks} checks (${globalThis.__combatant_ui_validation ? 'strict' : 'release'})`);
} finally {
  stage.dispose();
}
