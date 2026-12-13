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
// Existing SpectrumFoundation uses the runtime's legacy global ui binding.
globalThis.ui = ui;
const { message } = await import(new URL('message.js', api));
const kit = new URL('kits/adobe/spectrum2/', api);
const { SpectrumSemanticButton: Button, SpectrumButton: Legacy } = await import(new URL('button.js', kit));
const { messageActions } = await import(new URL('message-presentation.js', kit));
const { SpectrumInlineAlert: Alert } = await import(new URL('inline-alert.js', kit));
const { SpectrumIllustratedMessage: Illustrated } = await import(new URL('illustrated-message.js', kit));
const collect = (n, test) => [...(test(n) ? [n] : []), ...n.children.flatMap(c => collect(c, test))];
const find = (n, key) => collect(n, c => c.key === key)[0];
const buttons = n => collect(n, c => c.type === 'button');
function passive(node) {
  for (const n of collect(node, () => true)) {
    assert.equal(n.props.interactive, false);
    assert.equal(n.props.pointerEvents, 'none');
    assert.equal(Object.keys(n.events).length, 0);
  }
}
const options = { key: 'message', width: 240, height: 200, background: ui.panel(),
  media: ui.svg({ asset: 'user' }), heading: 'Heading', body: 'Body',
  actions: Button({ key: 'retry', onClick: 'retry' }) };
const root = message.surface(options), flow = find(root, 'flow'), panel = flow.children[1];
assert.equal(root.key, 'message');
assert.equal(flow.type, 'panel');
assert.equal(flow.style.flexDirection, 'column');
assert.deepEqual(panel.children.map(c => c.key), ['header', 'body', 'footer']);
for (const key of ['background', 'media', 'header', 'body']) passive(find(root, key));
assert.equal(buttons(root).length, 1);
const reflow = message.surface({ ...options, direction: 'row' });
assert.equal(find(reflow, 'flow').type, flow.type);
assert.equal(find(reflow, 'flow').style.flexDirection, 'row');
assert.equal(find(reflow, 'flow').children[1].key, panel.key);
assert.equal(buttons(reflow)[0].key, buttons(root)[0].key);
for (const field of ['background', 'media', 'heading', 'body']) {
  assert.throws(() => message.surface({ ...options, [field]: ui.button({ onClick: 'bad' }) }), TypeError);
}
for (const patch of [{ width: 0 }, { height: Infinity }, { width: 1e-50 }, { direction: 'stack' },
  { key: ' ' }, { unknown: 1 }]) assert.throws(() => message.surface({ ...options, ...patch }), TypeError);
assert.throws(() => ui.modify(root, n => ({ ...n, children: [] })), TypeError);
assert.throws(() => ui.modify(root, n => { find(n, 'media').children.push(ui.button({ onClick: 'bad' })); return n; }), TypeError);
const disabled = Button({ key: 'a', onClick: 'go', disabled: true, reducedMotion: true });
assert.equal(disabled.events.click, 'go');
assert.equal(disabled.props.disabled, true);
assert.equal(disabled.props.stateMotions.hover.durationMs, 0);
assert.equal(Legacy.render({ key: 'legacy', onClick: 'go' }).key, 'legacy');
const item = (id, extra = {}) => ({ id, label: String(id), onClick: `action:${id}`, ...extra });
const rows = [item('x'), item('y', { disabled: true }), item('z')];
const wide = messageActions(rows, { width: 290 }), narrow = messageActions(rows, { width: 196 });
assert.equal(wide.node.type, narrow.node.type);
assert.equal(wide.node.style.flexDirection, 'row');
assert.equal(narrow.node.style.flexDirection, 'column');
assert.equal(wide.height, 40);
assert.equal(narrow.height, 140);
const reordered = messageActions([rows[2], rows[0], rows[1]], { width: 196 });
assert.equal(reordered.node.children[0].key, wide.node.children[2].key);
assert.throws(() => messageActions([item('x'), item('x')], { width: 200 }), TypeError);
assert.throws(() => messageActions([{ id: 'x' }], { width: 200 }), TypeError);
for (const width of [230, 440]) for (const variant of ['neutral', 'informative', 'positive', 'notice', 'negative']) {
  for (const fillStyle of ['border', 'subtleFill', 'boldFill']) for (const disabled of [false, true]) {
    const p = { key: 'alert', width, variant, fillStyle, actionLabel: 'Retry', onAction: 'retry', disabled, reducedMotion: true };
    const n = Alert.render(p), b = buttons(n);
    assert.equal(n.style.height, Alert.height(p));
    assert.equal(b.length, 1);
    assert.equal(b[0].props.disabled, disabled);
    assert.equal(b[0].events.click, 'retry');
    assert.equal(b[0].props.stateMotions.hover.durationMs, 0);
    assert.equal(!!find(n, 'alert:accent-clip'), variant !== 'neutral');
  }
}
for (const width of [220, 480, 600]) for (const orientation of ['vertical', 'horizontal']) for (const count of [0, 1, 2, 4]) {
  const n = Illustrated.render({ key: 'illustrated', width, orientation,
    actions: Array.from({ length: count }, (_, i) => item(`i${i}`)) });
  assert.equal(find(n, 'flow').style.flexDirection, orientation === 'horizontal' && width >= 470 ? 'row' : 'column');
  assert.equal(buttons(n).length, count);
}
console.log('Message authoring OK');
