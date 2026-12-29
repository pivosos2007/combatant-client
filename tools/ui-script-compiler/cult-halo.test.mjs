/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { stageUiOverlay } from './stage-ui-overlay.mjs';

const HERE = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(HERE, '../..');
const stage = stageUiOverlay('combatant-cult-');
globalThis.__combatant_ui_contract = stage.contract;
globalThis.__combatant_ui_validation = process.argv.includes('--strict');

let checks = 0;
const ok = (condition, message) => { assert.ok(condition, message); checks++; };
const eq = (actual, expected, message) => { assert.equal(actual, expected, message); checks++; };
const near = (actual, expected, message) => {
  assert.ok(Math.abs(actual - expected) < 1e-6, `${message}: ${actual} != ${expected}`);
  checks++;
};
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
  for (const child of node.children ?? []) walk(child, visit);
}
function textOf(node) {
  if (!node) return '';
  if (node.type === 'text') return String(node.props?.text ?? '');
  return (node.children ?? []).map(textOf).join('').replaceAll('\u00A0', ' ');
}

try {
  const { ui } = await import(new URL('ui.js', stage.api));
  globalThis.ui = ui;
  const abstract = await import(new URL('kits/common/abstract.js', stage.api));
  const base = await import(new URL('kits/common/base.js', stage.api));
  const {
    CultFoundation, CultHaloButton, CultHaloCard, CultHaloInput, CultHaloTextarea, CultHaloSwitch,
    CultHaloSegmented, CultHaloToggleGroup, CultHaloBadge, CultHaloProgress, CultHaloField,
    CultHaloTabs, CultHaloNotification, CultHaloToast, CultHaloSearch, CultHaloDropzone,
    CultHaloUploadRow, cultKit,
  } = await import(new URL('kits/common/cult.js', stage.api));
  const {
    renderCultGallery, CULT_GALLERY_GROUPS, CULT_GALLERY_PAGES,
  } = await import(new URL('kits/cult/gallery.js', stage.api));
  const { renderCultOverlay } = await import(new URL('kits/cult/overlays.js', stage.api));

  // Shared abstract base and sixteen-element kit surface.
  ok(CultHaloButton.prototype instanceof abstract.AbstractActionComponent, 'button extends action base');
  ok(CultHaloCard.prototype instanceof abstract.AbstractSurfaceComponent, 'card extends surface base');
  ok(CultHaloInput.prototype instanceof abstract.AbstractFieldComponent, 'input extends field base');
  ok(CultHaloTextarea.prototype instanceof abstract.AbstractFieldComponent, 'textarea extends field base');
  ok(CultHaloSwitch.prototype instanceof abstract.AbstractSelectionComponent, 'switch extends selection base');
  ok(CultHaloSegmented.prototype instanceof abstract.AbstractSelectionComponent, 'segmented extends selection base');
  ok(CultHaloToggleGroup.prototype instanceof abstract.AbstractSelectionComponent, 'toggle group extends selection base');
  ok(CultHaloBadge.prototype instanceof abstract.AbstractSurfaceComponent, 'badge extends surface base');
  ok(CultHaloProgress.prototype instanceof abstract.AbstractSurfaceComponent, 'progress extends surface base');
  ok(CultHaloField.prototype instanceof abstract.AbstractFieldComponent, 'field extends field base');
  ok(CultHaloTabs.prototype instanceof abstract.AbstractNavigationComponent, 'tabs extends navigation base');
  ok(CultHaloNotification.prototype instanceof abstract.AbstractOverlayComponent, 'notification extends overlay base');
  ok(CultHaloToast.prototype instanceof abstract.AbstractOverlayComponent, 'toast extends overlay base');
  ok(CultHaloSearch.prototype instanceof abstract.AbstractFieldComponent, 'search extends field base');
  ok(CultHaloDropzone.prototype instanceof abstract.AbstractFieldComponent, 'dropzone extends field base');
  ok(CultHaloUploadRow.prototype instanceof abstract.AbstractSurfaceComponent, 'upload row extends surface base');
  ok(CultFoundation.prototype instanceof abstract.AbstractKit, 'foundation extends abstract kit');
  ok(Object.isFrozen(cultKit), 'cultKit frozen');
  eq(cultKit.Button, CultHaloButton, 'cultKit Button');
  eq(cultKit.Card, CultHaloCard, 'cultKit Card');
  eq(cultKit.Input, CultHaloInput, 'cultKit Input');
  eq(cultKit.Textarea, CultHaloTextarea, 'cultKit Textarea');
  eq(cultKit.Field, CultHaloField, 'cultKit Field');
  eq(cultKit.Search, CultHaloSearch, 'cultKit Search');
  eq(cultKit.Dropzone, CultHaloDropzone, 'cultKit Dropzone');
  eq(cultKit.UploadRow, CultHaloUploadRow, 'cultKit UploadRow');
  eq(cultKit.Switch, CultHaloSwitch, 'cultKit Switch');
  eq(cultKit.Segmented, CultHaloSegmented, 'cultKit Segmented');
  eq(cultKit.ToggleGroup, CultHaloToggleGroup, 'cultKit ToggleGroup');
  eq(cultKit.Badge, CultHaloBadge, 'cultKit Badge');
  eq(cultKit.Progress, CultHaloProgress, 'cultKit Progress');
  eq(cultKit.Tabs, CultHaloTabs, 'cultKit Tabs');
  eq(cultKit.Notification, CultHaloNotification, 'cultKit Notification');
  eq(cultKit.Toast, CultHaloToast, 'cultKit Toast');
  eq(Object.keys(cultKit).length, 31, 'thirty-one elements');
  ok(Object.isFrozen(CultFoundation.dark), 'dark palette frozen');
  eq(CultFoundation.font, 'Inter', 'Inter kit typography');
  ok(fs.existsSync(path.join(ROOT, 'src/main/resources/assets/combatant/shaders/ui/effects/ui_halo_glow_batch.frag')),
    'native halo glow shader present');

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

  // HaloButton.
  const button = CultHaloButton.render({ key: 'btn', label: 'Continue', phase: 0.25, onClick: 'go' });
  validateTree(button, 'button');
  eq(button.type, 'button', 'button root kind');
  eq(button.style.minHeight, 46, 'button outer height');
  eq(button.style.width, 'fit', 'button intrinsic width by default');
  eq(button.style.borderRadius, 999, 'button full radius');
  eq(button.style.cursor, 'pointer', 'button cursor');
  eq(button.events.click, 'go', 'button click action');
  eq(button.props.stateValues.disabled, false, 'button enabled state');
  eq(button.props.stateMotions.hover.durationMs, 200, 'button hover motion');
  const buttonGlow = child(button, 'btn:glow');
  eq(buttonGlow.type, 'shape', 'glow is native shape');
  eq(buttonGlow.props.shape, 'halo-glow', 'native halo-glow route');
  eq(buttonGlow.props.variant, 'button', 'button glow variant');
  eq(buttonGlow.props.radius, 999, 'button glow radius');
  eq(buttonGlow.props.phase, 0.25, 'phase sample');
  eq(buttonGlow.props.translucent, true, 'translucent flag');
  eq(buttonGlow.props.emphasized, false, 'emphasis flag');
  eq(buttonGlow.props.rim, 'default', 'button default rim');
  eq(buttonGlow.props.interactive, false, 'glow passive');
  const successButton = CultHaloButton.render({ key: 'btn-success', label: 'Saved', rim: 'success' });
  eq(child(successButton, 'btn-success:glow').props.rim, 'success', 'button success rim');
  const errorButton = CultHaloButton.render({ key: 'btn-error', label: 'Error', rim: 'destructive' });
  eq(child(errorButton, 'btn-error:glow').props.rim, 'destructive', 'button destructive rim');
  bad(() => CultHaloButton.render({ key: 'bad-btn', rim: 'neon' }), RangeError, 'bad button rim');
  eq(buttonGlow.props.pointerEvents, 'none', 'glow ignores pointer');
  eq(buttonGlow.style.left, 0, 'glow left');
  eq(buttonGlow.style.right, 0, 'glow right');
  eq(buttonGlow.style.top, 0, 'glow top');
  eq(buttonGlow.style.bottom, 0, 'glow bottom');
  const buttonFrost = child(button, 'btn:frost');
  eq(buttonFrost.style.blur, true, 'frost uses native blur');
  eq(buttonFrost.style.blurAlpha, 0.9, 'frost blur alpha');
  eq(buttonFrost.style.left, 1, 'frost inset 1');
  eq(buttonFrost.style.borderRadius, 999, 'frost radius');
  const buttonTint = child(button, 'btn:tint');
  eq(buttonTint.props.shape, 'rounded-gradient', 'tint uses native gradient shape');
  eq(buttonTint.props.startColor, base.withOpacity(CultFoundation.dark.surface, 0.82), 'tint top');
  eq(buttonTint.props.endColor, base.withOpacity(CultFoundation.dark.surface, 0.70), 'tint bottom');
  eq(buttonTint.props.angle, 90, 'tint vertical');
  eq(child(button, 'btn:border').props.stroke, '#1AFFFFFF', 'dark border');
  const buttonHover = child(button, 'btn:hover');
  eq(buttonHover.props.stateSource, 'parent', 'hover follows button state');
  eq(buttonHover.props.strokeReactive.alphaTerms.hover, 0.22, 'hover ring alpha');
  eq(buttonHover.props.fillReactive.alphaTerms.hover, 0.05, 'hover fill tint');
  const buttonFocus = child(button, 'btn:focus');
  eq(buttonFocus.props.strokeReactive.alphaTerms.focusVisible, 0.3, 'focus ring alpha');
  eq(buttonFocus.props.stateSource, 'parent', 'focus ring follows button state');
  const buttonContent = child(button, 'btn:content');
  eq(buttonContent.style.minHeight, 46, 'content height');
  eq(buttonContent.style.paddingLeft, 26, 'button left padding = rim + border + 24');
  eq(buttonContent.style.paddingRight, 26, 'button right padding');
  eq(buttonContent.style.gap, 10, 'content gap');
  const buttonLabel = child(button, 'btn:label');
  eq(buttonLabel.type, 'row', 'label stagger row');
  eq(buttonLabel.style.justifyContent, 'center', 'label row centered');
  eq(textOf(buttonLabel), 'Continue', 'staggered label text');
  eq(buttonLabel.children.length, 'Continue'.length, 'one glyph per source character');
  const firstGlyph = child(button, 'btn:label:glyph:0');
  eq(firstGlyph.type, 'text', 'label glyph text node');
  eq(firstGlyph.style.fontFamily, 'Inter', 'label Inter');
  eq(firstGlyph.style.fontSize, 14, 'label 14px');
  eq(firstGlyph.style.lineHeight, 20, 'label 20px leading');
  eq(firstGlyph.style.fontWeight, 500, 'label medium');
  eq(firstGlyph.style.color, CultFoundation.dark.text, 'label color');
  eq(firstGlyph.style.textOverflow, 'clip', 'label clips without false ellipsis');
  eq(firstGlyph.props.runtimeOpacity, 0, 'glyph mounts hidden');
  eq(firstGlyph.props.animation.mount[0].kind, 'tween', 'glyph stagger tween');
  eq(firstGlyph.props.animation.mount[0].delayMs, 0, 'first glyph no delay');
  eq(child(button, 'btn:label:glyph:1').props.animation.mount[0].delayMs, 18, 'glyph stagger 18ms');
  const plainLabel = CultHaloButton.render({ key: 'plain-b', label: 'Plain', staggerLabel: false });
  eq(child(plainLabel, 'plain-b:label').type, 'text', 'staggerLabel false keeps single text');
  eq(child(plainLabel, 'plain-b:label').props.text, 'Plain', 'plain label text');
  eq(child(plainLabel, 'plain-b:label').style.textOverflow, 'clip', 'plain label clips without ellipsis');

  const solid = CultHaloButton.render({ key: 'solid', label: 'Solid', translucent: false, phase: 0.5 });
  eq(child(solid, 'solid:label:glyph:0').style.textOverflow, 'clip', 'gallery labels never ellipsize');
  eq(child(solid, 'solid:glow').props.translucent, false, 'solid glow');
  eq(child(solid, 'solid:tint').props.startColor, CultFoundation.dark.surface, 'solid top fill');
  ok(child(solid, 'solid:tint').props.endColor !== child(solid, 'solid:tint').props.startColor,
    'solid tint has subtle bottom mix');
  eq(child(solid, 'solid:frost').style.blurAlpha, 0.75, 'solid blur alpha');

  const loading = CultHaloButton.render({
    key: 'loading', label: 'Continue', isLoading: true, loadingText: 'Working on it:', width: 260,
  });
  validateTree(loading, 'loading');
  eq(loading.style.width, 260, 'explicit button width');
  eq(loading.props.disabled, true, 'loading disabled');
  eq(loading.style.cursor, 'default', 'loading cursor');
  eq(loading.events.click, undefined, 'loading has no click');
  eq(textOf(child(loading, 'loading:label')), 'Working on it:', 'loading text');
  eq(child(loading, 'loading:trailing-bg').props.fill, CultFoundation.dark.raised, 'trailing slot has raised disc');
  eq(child(loading, 'loading:label:glyph:0').props.animation.mount[0].delayMs, 0, 'loading first glyph starts');
  eq(child(loading, 'loading:label:glyph:1').props.animation.mount[0].delayMs, 38, 'loading stagger 38ms');
  eq(child(loading, 'loading:label:glyph:0').props.animation.mount[0].durationMs, 360, 'loading glyph duration 360ms');
  eq(child(loading, 'loading:trailing').props.runtimeOpacity, 0, 'trailing slot starts hidden');
  eq(child(loading, 'loading:trailing').props.animation.mount[0].delayMs, 480, 'trailing reveal waits 480ms');
  const trailing = child(loading, 'loading:trailing');
  eq(trailing.style.width, 28, 'trailing 28px slot');
  eq(trailing.style.height, 28, 'trailing 28px height');
  const spinner = child(loading, 'loading:spinner');
  eq(spinner.props.shape, 'halo-glow', 'spinner native glow route');
  eq(spinner.props.variant, 'spinner', 'spinner shader variant');
  eq(spinner.props.radius, 7, 'spinner radius 7');
  eq(spinner.props.phase, 0.32, 'spinner default phase');
  eq(spinner.props.color, CultFoundation.dark.muted, 'spinner current color');
  eq(spinner.props.reducedMotion, false, 'spinner reduced flag');
  eq(spinner.style.width, 14, 'spinner 14px');
  eq(spinner.style.height, 14, 'spinner 14px height');

  const disabled = CultHaloButton.render({ key: 'disabled', label: 'No', disabled: true, onClick: 'x' });
  eq(disabled.props.disabled, true, 'disabled state');
  eq(disabled.events.click, undefined, 'disabled drops click');
  eq(disabled.style.opacity, 0.5, 'disabled opacity');
  eq(disabled.style.cursor, 'default', 'disabled cursor');

  const reducedLoading = CultHaloButton.render({
    key: 'loading-red', label: 'Continue', isLoading: true, reducedMotion: true, phase: 0.4,
  });
  eq(child(reducedLoading, 'loading-red:spinner').props.reducedMotion, true, 'spinner reduced flag');
  eq(child(reducedLoading, 'loading-red:spinner').props.phase, 0, 'reduced spinner holds initial phase');

  const reduced = CultHaloButton.render({ key: 'reduced', label: 'Go', reducedMotion: true });
  eq(reduced.props.stateMotions.hover.durationMs, 0, 'reduced motion hover');
  eq(reduced.props.stateMotions.press.durationMs, 0, 'reduced motion press');
  bad(() => CultHaloButton.render({ key: 'bad', label: 'Go', reducedMotion: 'yes' }), TypeError, 'bad reduced motion');
  const emphasized = CultHaloButton.render({ key: 'emph', label: 'Go', hovered: true, phase: 4 });
  eq(child(emphasized, 'emph:glow').props.emphasized, true, 'hovered emphasis');
  eq(child(emphasized, 'emph:glow').props.phase, 4, 'phase remains continuous (not clamped)');
  bad(() => CultHaloButton.render({ key: 'bad-phase', label: 'Go', phase: NaN }), TypeError, 'bad phase');
  bad(() => CultHaloButton.render({ key: 'bad-phase', label: 'Go', phase: '1' }), TypeError, 'string phase');

  // HaloCard.
  const card = CultHaloCard.render({
    key: 'card', width: 512, title: 'Composable card',
    description: 'Header, content and footer slots share the same frosted surface and gradient rim.',
    content: 'Body copy.', footer: 'Updated now', action: ui.svg({ key: 'card:action-icon', asset: 'ellipsis',
      tint: CultFoundation.dark.muted, interactive: false, pointerEvents: 'none', style: { width: 16, height: 16 } }),
  });
  validateTree(card, 'card');
  eq(card.type, 'panel', 'card root panel');
  eq(card.style.width, 512, 'card width');
  eq(card.style.borderRadius, 16, 'card outer radius');
  eq(card.style.position, 'relative', 'card positioned');
  const cardGlow = child(card, 'card:shell:glow');
  eq(cardGlow.props.shape, 'halo-glow', 'card native glow');
  eq(cardGlow.props.variant, 'card', 'card glow variant');
  eq(cardGlow.props.radius, 16, 'card glow outer radius');
  eq(cardGlow.props.phase, 0.32, 'default phase');
  eq(cardGlow.props.rim, 'default', 'card default rim');
  const successCard = CultHaloCard.render({ key: 'card-success', title: 'Success', rim: 'success' });
  eq(child(successCard, 'card-success:shell:glow').props.rim, 'success', 'card success rim');
  bad(() => CultHaloCard.render({ key: 'card-bad', rim: 'neon' }), RangeError, 'bad card rim');
  const cardFrost = child(card, 'card:shell:frost');
  eq(cardFrost.style.left, 1, 'card frost inset');
  eq(cardFrost.style.borderRadius, 15, 'card inner radius');
  eq(cardFrost.style.blur, true, 'card frosted blur');
  eq(child(card, 'card:shell:tint').props.radius, 15, 'card tint radius');
  eq(child(card, 'card:shell:border').props.stroke, '#1AFFFFFF', 'card border color');
  const surface = child(card, 'card:surface');
  eq(surface.style.paddingLeft, 26, 'card md padding left');
  eq(surface.style.paddingRight, 26, 'card md padding right');
  eq(surface.style.paddingTop, 26, 'card md padding top');
  eq(surface.style.paddingBottom, 26, 'card md padding bottom');
  eq(surface.style.gap, 24, 'card section gap');
  const title = child(card, 'card:title');
  eq(title.style.fontSize, 18, 'title 18px');
  eq(title.style.lineHeight, 23, 'title 23px');
  eq(title.style.fontWeight, 600, 'title semibold');
  eq(title.style.width, 398, 'title wrap width excludes action (16 gap + 46 icon button)');
  const description = child(card, 'card:description');
  eq(description.style.width, 398, 'description width excludes action');
  eq(description.style.lineHeight, 23, 'description 23px');
  eq(description.style.color, CultFoundation.dark.muted, 'description muted');
  eq(child(card, 'card:content').style.gap, 12, 'content slot gap');
  eq(child(card, 'card:body').style.width, 460, 'body wraps to content width');
  eq(child(card, 'card:footer').style.gap, 8, 'footer gap');
  eq(child(card, 'card:footer').style.justifyContent, 'end', 'footer default end');
  eq(child(card, 'card:header').children.length, 2, 'header text + action');
  eq(child(card, 'card:action-icon').type, 'svg', 'action slot preserved');

  const small = CultHaloCard.render({ key: 'card-sm', width: 340, padding: 'sm', title: 'Minimal',
    description: 'Title only.', footer: 'One', footerJustify: 'between', shadow: false, phase: 0.6,
    emphasized: true, translucent: false });
  eq(child(small, 'card-sm:surface').style.paddingLeft, 18, 'sm padding');
  eq(child(small, 'card-sm:surface').style.paddingTop, 18, 'sm padding top');
  eq(child(small, 'card-sm:footer').style.justifyContent, 'between', 'footer between');
  eq(small.style.shadowColor, undefined, 'shadow disabled');
  eq(child(small, 'card-sm:shell:glow').props.emphasized, true, 'card emphasis');
  eq(child(small, 'card-sm:shell:glow').props.translucent, false, 'card solid glow');
  eq(child(small, 'card-sm:title').style.width, 304, 'title width without action');
  const large = CultHaloCard.render({ key: 'card-lg', width: 400, padding: 'lg', children: [
    ui.text({ key: 'card-lg:slot', text: 'Custom slot', style: { fontSize: 14, lineHeight: 20 } }),
  ] });
  eq(child(large, 'card-lg:surface').style.paddingLeft, 34, 'lg padding');
  eq(child(large, 'card-lg:surface').style.paddingBottom, 34, 'lg padding bottom');
  ok(child(large, 'card-lg:slot'), 'children slot appended');
  const none = CultHaloCard.render({ key: 'card-none', width: 300, padding: 'none', title: 'Tight' });
  eq(child(none, 'card-none:surface').style.paddingLeft, 2, 'none padding = shell + border');
  bad(() => CultHaloCard.render({ key: 'bad-card', padding: 'xl' }), RangeError, 'invalid card padding');

  // HaloInput.
  const input = CultHaloInput.render({ key: 'input', width: 420, value: 'Ada Lovelace',
    placeholder: 'Display name', leadingIcon: 'user', trailingIcon: 'check', focused: true, phase: 0.3,
    onClick: 'focus-input' });
  validateTree(input, 'input');
  eq(input.type, 'button', 'input native focusable button');
  eq(input.style.width, 420, 'input width');
  eq(input.style.minHeight, 48, 'input outer height');
  eq(input.style.borderRadius, 12, 'input outer radius');
  eq(input.style.cursor, 'text', 'input text cursor');
  eq(input.events.click, 'focus-input', 'input click action');
  const inputGlow = child(input, 'input:shell:glow');
  eq(inputGlow.props.shape, 'halo-glow', 'input native glow');
  eq(inputGlow.props.variant, 'input', 'input glow variant');
  eq(inputGlow.props.radius, 12, 'input rim radius');
  eq(inputGlow.props.emphasized, true, 'focus emphasis');
  eq(inputGlow.props.phase, 0.3, 'input phase');
  eq(child(input, 'input:shell:frost').style.borderRadius, 11, 'input inner radius');
  eq(child(input, 'input:shell:frost').style.left, 1, 'input inset');
  eq(child(input, 'input:shell:border').props.stroke, '#15FFFFFF', 'input border (dark border/80)');
  const inputFocus = child(input, 'input:shell:focus');
  eq(inputFocus.props.strokeReactive.alphaTerms.focus, 0.3, 'input focus ring on focus');
  eq(inputFocus.props.stateSource, 'parent', 'input focus ring follows root');
  eq(child(input, 'input:shell:border').props.radius, 11, 'input border radius');
  const inputContent = child(input, 'input:content');
  eq(inputContent.style.minHeight, 48, 'input content height');
  eq(inputContent.style.paddingLeft, 14, 'input left padding = rim + border + 12');
  eq(inputContent.style.paddingRight, 14, 'input right padding');
  eq(inputContent.style.gap, 8, 'input gap');
  const inputValue = child(input, 'input:value');
  eq(inputValue.style.fontSize, 16, 'input 16px');
  eq(inputValue.style.lineHeight, 24, 'input 24px leading');
  eq(inputValue.style.color, CultFoundation.dark.text, 'input value color');
  eq(inputValue.style.textOverflow, 'clip', 'input text clips without false ellipsis');
  const leading = child(input, 'input:leading');
  eq(leading.type, 'svg', 'leading icon');
  eq(leading.style.width, 16, 'leading 16px');
  eq(leading.style.height, 16, 'leading 16px height');
  const inputTrailing = child(input, 'input:trailing');
  eq(inputTrailing.style.width, 16, 'trailing 16px');
  eq(inputTrailing.props.tint, CultFoundation.dark.muted, 'icon muted tint');

  const empty = CultHaloInput.render({ key: 'empty', width: 320, placeholder: 'Display name' });
  eq(child(empty, 'empty:value').props.text, 'Display name', 'placeholder shown');
  eq(child(empty, 'empty:value').style.color, CultFoundation.dark.muted, 'placeholder muted');
  eq(empty.style.cursor, 'default', 'static input cursor');
  eq(empty.events.click, undefined, 'static input no click');
  const invalid = CultHaloInput.render({ key: 'invalid', width: 320, value: 'bad@', invalid: true });
  eq(child(invalid, 'invalid:shell:border').props.stroke, '#B3FF6467',
    'invalid destructive border (dark destructive/70)');
  const disabledInput = CultHaloInput.render({ key: 'disabled-input', width: 320, disabled: true, onClick: 'x',
    placeholder: 'Locked' });
  eq(disabledInput.props.disabled, true, 'disabled input state');
  eq(disabledInput.events.click, undefined, 'disabled input drops click');
  eq(disabledInput.style.opacity, 0.5, 'disabled input opacity');
  eq(disabledInput.style.cursor, 'default', 'disabled input cursor');
  eq(child(disabledInput, 'disabled-input:shell:glow').props.reducedMotion, false, 'input glow reduced flag');

  // HaloSwitch.
  const sw = CultHaloSwitch.render({ key: 'sw', checked: true, phase: 0.4, onClick: 'toggle' });
  validateTree(sw, 'switch');
  eq(sw.type, 'button', 'switch button');
  eq(sw.style.width, 42, 'switch outer width 42');
  eq(sw.style.height, 24, 'switch outer height 24');
  eq(sw.style.borderRadius, 999, 'switch outer radius');
  eq(sw.style.cursor, 'pointer', 'switch cursor');
  eq(sw.events.click, 'toggle', 'switch click action');
  eq(sw.props.stateValues.selected, true, 'switch selected state');
  eq(sw.props.stateValues.disabled, false, 'switch enabled state');
  eq(sw.props.stateMotions.hover.durationMs, 200, 'switch hover motion');
  const swGlow = child(sw, 'sw:glow');
  eq(swGlow.props.shape, 'halo-glow', 'switch shell glow');
  eq(swGlow.props.variant, 'shell', 'switch shell variant');
  eq(swGlow.props.radius, 999, 'switch shell radius');
  eq(swGlow.props.phase, 0.4, 'switch phase');
  eq(swGlow.props.reducedMotion, false, 'switch reduced flag');
  eq(child(sw, 'sw:frost').style.blur, true, 'switch frost blur');
  eq(child(sw, 'sw:frost').style.borderRadius, 999, 'switch frost radius');
  eq(child(sw, 'sw:frost').style.left, 0, 'switch frost inset 0');
  eq(child(sw, 'sw:tint').props.startColor, base.withOpacity(CultFoundation.dark.surface, 0.82), 'switch tint top');
  eq(child(sw, 'sw:tint').props.endColor, base.withOpacity(CultFoundation.dark.surface, 0.70), 'switch tint bottom');
  eq(child(sw, 'sw:border').props.stroke, '#15FFFFFF', 'switch border dark border/80');
  eq(child(sw, 'sw:border').style.left, 0, 'switch border inset 0');
  const swTrack = child(sw, 'sw:track');
  eq(swTrack.props.shape, 'halo-glow', 'switch track native glow fill');
  eq(swTrack.props.variant, 'switch', 'switch track variant');
  eq(swTrack.props.emphasized, true, 'switch checked flag');
  eq(swTrack.props.progress, 1, 'switch checked progress');
  eq(swTrack.style.left, 1, 'switch track inset x 1');
  eq(swTrack.style.top, 1, 'switch track inset y 1');
  eq(swTrack.style.width, 40, 'switch track width 40');
  eq(swTrack.style.height, 22, 'switch track height 22');
  const swThumb = child(sw, 'sw:thumb');
  eq(swThumb.props.fill, '#FFFFFFFF', 'switch checked thumb white');
  eq(swThumb.props.radius, 7, 'switch thumb radius 7');
  eq(swThumb.style.left, 23, 'switch checked thumb x');
  eq(swThumb.style.top, 5, 'switch thumb y');
  eq(swThumb.style.width, 14, 'switch thumb width 14');
  eq(swThumb.style.height, 14, 'switch thumb height 14');
  eq(child(sw, 'sw:focus').props.strokeReactive.alphaTerms.focusVisible, 0.3, 'switch focus ring');

  const swOff = CultHaloSwitch.render({
    key: 'sw-off', size: 'sm', translucent: false, shadow: false, phase: 0.2,
  });
  validateTree(swOff, 'switch-off');
  eq(swOff.style.width, 36, 'sm switch width 36');
  eq(swOff.style.height, 20, 'sm switch height 20');
  eq(find(swOff, 'sw-off:glow').length, 0, 'solid switch has no underglow layer');
  eq(find(swOff, 'sw-off:frost').length, 0, 'solid switch has no frost layer');
  eq(swOff.style.shadowColor, undefined, 'switch shadow disabled');
  eq(child(swOff, 'sw-off:tint').props.startColor, CultFoundation.dark.surface, 'solid switch tint start');
  eq(child(swOff, 'sw-off:track').style.width, 34, 'sm track width 34');
  eq(child(swOff, 'sw-off:track').style.height, 18, 'sm track height 18');
  eq(child(swOff, 'sw-off:track').props.emphasized, false, 'unchecked track flag');
  eq(child(swOff, 'sw-off:track').props.progress, 0, 'unchecked track progress');
  const swOffThumb = child(swOff, 'sw-off:thumb');
  eq(swOffThumb.props.fill, '#FFF5F2FA', 'unchecked thumb tint');
  eq(swOffThumb.props.radius, 6, 'sm thumb radius 6');
  eq(swOffThumb.style.left, 5, 'unchecked thumb x');
  eq(swOffThumb.style.top, 4, 'sm thumb y');
  eq(swOffThumb.style.width, 12, 'sm thumb width 12');
  eq(swOffThumb.style.height, 12, 'sm thumb height 12');

  const swDisabled = CultHaloSwitch.render({ key: 'sw-dis', disabled: true, checked: true, onClick: 'x' });
  eq(swDisabled.events.click, undefined, 'disabled switch drops click');
  eq(swDisabled.style.opacity, 0.5, 'disabled switch opacity');
  eq(swDisabled.style.cursor, 'default', 'disabled switch cursor');
  eq(swDisabled.props.disabled, true, 'disabled switch state');
  const swReduced = CultHaloSwitch.render({ key: 'sw-red', reducedMotion: true });
  eq(swReduced.props.stateMotions.hover.durationMs, 0, 'switch reduced motion hover');
  eq(child(swReduced, 'sw-red:glow').props.reducedMotion, true, 'switch reduced glow flag');
  bad(() => CultHaloSwitch.render({ key: 'bad-sw', size: 'lg' }), RangeError, 'bad switch size');
  bad(() => CultHaloSwitch.render({ key: 'bad-sw', reducedMotion: 1 }), TypeError, 'bad switch reduced motion');
  bad(() => CultHaloSwitch.render({ key: 'bad-sw', phase: Infinity }), TypeError, 'bad switch phase');

  // HaloSegmented and HaloToggleGroup.
  const segmentItems = [
    { value: 'day', label: 'Day', onClick: 'seg:day' },
    { value: 'week', label: 'Week', onClick: 'seg:week' },
    { value: 'month', label: 'Month', disabled: true },
  ];
  const seg = CultHaloSegmented.render({ key: 'seg', items: segmentItems, value: 'week', width: 360, phase: 0.3 });
  validateTree(seg, 'segmented');
  eq(seg.type, 'panel', 'segmented panel');
  eq(seg.style.width, 360, 'segmented width');
  eq(seg.style.height, 48, 'segmented height 48');
  eq(seg.style.position, 'relative', 'segmented positioned');
  const segGlow = child(seg, 'seg:glow');
  eq(segGlow.props.shape, 'halo-glow', 'segmented glow shape');
  eq(segGlow.props.variant, 'segmented', 'segmented variant');
  eq(segGlow.props.radius, 999, 'segmented glow radius');
  eq(segGlow.props.phase, 0.3, 'segmented phase');
  eq(segGlow.props.translucent, true, 'segmented translucent');
  eq(child(seg, 'seg:frost').style.left, 1, 'segmented frost inset 1');
  eq(child(seg, 'seg:frost').style.borderRadius, 999, 'segmented frost radius');
  eq(child(seg, 'seg:tint').style.right, 1, 'segmented tint inset');
  eq(child(seg, 'seg:border').props.stroke, '#1AFFFFFF', 'segmented dark border');
  const segThumb = child(seg, 'seg:thumb');
  eq(segThumb.style.left, 6 + 116, 'segmented thumb x for active item');
  eq(segThumb.style.top, 6, 'segmented thumb y');
  eq(segThumb.style.width, 116, 'segmented thumb width');
  eq(segThumb.style.height, 36, 'segmented thumb height');
  eq(segThumb.props.startColor, base.withOpacity(CultFoundation.dark.surface, 0.95), 'segmented thumb top');
  eq(segThumb.props.endColor, base.withOpacity(CultFoundation.dark.raised, 0.25), 'segmented thumb bottom');
  eq(child(seg, 'seg:thumb-border').props.stroke, '#1AFFFFFF', 'segmented thumb ring');
  const segWeek = child(seg, 'seg:item:week');
  eq(segWeek.type, 'button', 'segment item button');
  eq(segWeek.style.width, 116, 'segment item width');
  eq(segWeek.style.height, 36, 'segment item height 36');
  eq(segWeek.style.paddingLeft, 16, 'segment item px 16');
  eq(segWeek.style.borderRadius, 999, 'segment item radius');
  eq(segWeek.events.click, 'seg:week', 'segment item action');
  eq(segWeek.props.stateValues.selected, true, 'segment selected');
  const segWeekLabel = child(segWeek, 'seg:item:week:label');
  eq(segWeekLabel.style.fontSize, 14, 'segment label 14px');
  eq(segWeekLabel.style.lineHeight, 20, 'segment label 20px');
  eq(segWeekLabel.style.fontWeight, 500, 'segment label medium');
  eq(segWeekLabel.style.color, CultFoundation.dark.text, 'segment active label color');
  eq(segWeekLabel.style.textOverflow, 'clip', 'segment label clips');
  eq(child(segWeek, 'seg:item:week:focus').props.strokeReactive.alphaTerms.focusVisible, 0.35,
    'segment focus ring alpha');
  eq(child(seg, 'seg:item:day:label').style.color, CultFoundation.dark.muted, 'segment inactive label color');
  eq(child(seg, 'seg:item:day').events.click, 'seg:day', 'segment day action');
  const segMonth = child(seg, 'seg:item:month');
  eq(segMonth.props.disabled, true, 'segment disabled item');
  eq(segMonth.events.click, undefined, 'disabled segment drops click');
  eq(segMonth.style.opacity, 0.5, 'disabled segment opacity');
  eq(child(seg, 'seg:items').style.left, 6, 'segmented items origin x');
  eq(child(seg, 'seg:items').style.width, 348, 'segmented items width');
  eq(child(seg, 'seg:items').style.height, 36, 'segmented items height');

  const segNone = CultHaloSegmented.render({ key: 'seg-none', items: segmentItems, value: '' });
  validateTree(segNone, 'segmented-none');
  eq(segNone.style.width, 12 + 92 * 3, 'segmented auto width from slots');
  eq(find(segNone, 'seg-none:thumb').length, 0, 'no thumb without selection');
  eq(find(segNone, 'seg-none:thumb-border').length, 0, 'no thumb ring without selection');
  const segFirst = CultHaloSegmented.render({ key: 'seg-first', items: segmentItems });
  eq(child(segFirst, 'seg-first:item:day').props.stateValues.selected, true, 'uncontrolled defaults to first item');
  const segDisabled = CultHaloSegmented.render({
    key: 'seg-dis', items: segmentItems, value: 'day', width: 300, disabled: true, translucent: false,
  });
  eq(segDisabled.style.width, 300, 'segmented explicit width');
  eq(find(segDisabled, 'seg-dis:frost').length, 0, 'solid segmented has no frost');
  eq(child(segDisabled, 'seg-dis:glow').props.translucent, false, 'solid segmented glow flag');
  eq(child(segDisabled, 'seg-dis:item:day').props.disabled, true, 'root disabled disables item');
  eq(child(segDisabled, 'seg-dis:item:day').events.click, undefined, 'root disabled drops item click');
  const segEmpty = CultHaloSegmented.render({ key: 'seg-empty', items: [] });
  validateTree(segEmpty, 'segmented-empty');
  eq(segEmpty.style.width, 140, 'empty segmented fallback width');
  const tg = CultHaloToggleGroup.render({
    key: 'tg', items: [{ value: 'list', label: 'List', action: 'view:list' }], value: 'list', width: 200,
  });
  validateTree(tg, 'toggle-group');
  eq(child(tg, 'tg:glow').props.variant, 'toggle-group', 'toggle group variant');
  eq(child(tg, 'tg:item:list').events.click, 'view:list', 'toggle group item action alias');
  eq(CultHaloToggleGroup.render({ items: [{ value: 'a', label: 'A' }] }).key,
    'cult:halo-toggle-group', 'toggle group default key');
  bad(() => CultHaloSegmented.render({ key: 'bad-seg', items: 'nope' }), TypeError, 'items not array');
  bad(() => CultHaloSegmented.render({ key: 'bad-seg', items: [{ value: '' }] }), TypeError, 'blank item value');
  bad(() => CultHaloSegmented.render({ key: 'bad-seg', items: [{ value: 'a' }, { value: 'a' }] }),
    RangeError, 'duplicate item value');
  bad(() => CultHaloSegmented.render({ key: 'bad-seg', items: [{ value: 'a', disabled: 'yes' }] }),
    TypeError, 'bad item disabled');
  bad(() => CultHaloSegmented.render({ key: 'bad-seg', items: [{ value: 'a', onClick: 2 }] }),
    TypeError, 'bad item action');
  bad(() => CultHaloSegmented.render({ key: 'bad-seg', items: [], value: 2 }), TypeError, 'bad segmented value');
  bad(() => CultHaloSegmented.render({ key: 'bad-seg', items: [], reducedMotion: 'no' }),
    TypeError, 'bad segmented reduced motion');

  // HaloBadge.
  const badge = CultHaloBadge.render({
    key: 'badge', label: 'New', variant: 'default', phase: 0.2, hovered: true, onClick: 'bump',
  });
  validateTree(badge, 'badge');
  eq(badge.type, 'button', 'badge interactive button');
  eq(badge.style.height, 22, 'badge outer height 22');
  eq(badge.style.minHeight, 22, 'badge min height 22');
  eq(badge.style.borderRadius, 999, 'badge radius');
  eq(badge.style.width, 'fit', 'badge fit width');
  eq(badge.style.cursor, 'pointer', 'badge clickable cursor');
  eq(badge.events.click, 'bump', 'badge click action');
  const badgeGlow = child(badge, 'badge:glow');
  eq(badgeGlow.props.shape, 'halo-glow', 'badge glow shape');
  eq(badgeGlow.props.variant, 'badge', 'badge glow variant');
  eq(badgeGlow.props.rim, 'default', 'badge rim default');
  eq(badgeGlow.props.phase, 0.2, 'badge glow phase');
  eq(badgeGlow.props.emphasized, true, 'badge hover emphasis');
  eq(badgeGlow.props.reducedMotion, false, 'badge reduced flag');
  eq(child(badge, 'badge:frost').style.blur, true, 'badge frost blur');
  eq(child(badge, 'badge:frost').style.left, 1, 'badge frost inset');
  eq(child(badge, 'badge:tint').props.startColor,
    base.withOpacity(CultFoundation.dark.surface, 0.88), 'badge emphasized tint top');
  eq(child(badge, 'badge:tint').props.endColor,
    base.withOpacity(CultFoundation.dark.surface, 0.74), 'badge emphasized tint bottom');
  eq(child(badge, 'badge:border').props.stroke,
    base.withOpacity(CultFoundation.dark.accent, 0.5), 'badge emphasized border');
  const badgeContent = child(badge, 'badge:content');
  eq(badgeContent.style.height, 18, 'badge inner content height 18');
  eq(badgeContent.style.paddingLeft, 10, 'badge content px 10');
  eq(badgeContent.style.paddingRight, 10, 'badge content px right 10');
  eq(badgeContent.style.gap, 4, 'badge content gap 4');
  const badgeLabel = child(badge, 'badge:label');
  eq(badgeLabel.style.fontSize, 10, 'badge label 10px');
  eq(badgeLabel.style.lineHeight, 10, 'badge label leading none');
  eq(badgeLabel.style.fontWeight, 500, 'badge label medium');
  eq(badgeLabel.style.color, CultFoundation.dark.text, 'badge default label color');
  eq(badgeLabel.style.textOverflow, 'clip', 'badge label clips');

  const badgeMuted = CultHaloBadge.render({ key: 'badge-sec', variant: 'secondary', label: 'Info' });
  eq(child(badgeMuted, 'badge-sec:label').style.color, CultFoundation.dark.muted, 'badge secondary label');
  eq(child(badgeMuted, 'badge-sec:border').props.stroke, '#15FFFFFF', 'badge normal border');
  eq(child(badgeMuted, 'badge-sec:tint').props.startColor,
    base.withOpacity(CultFoundation.dark.surface, 0.82), 'badge normal tint top');
  eq(child(badgeMuted, 'badge-sec:tint').props.endColor,
    base.withOpacity(CultFoundation.dark.surface, 0.70), 'badge normal tint bottom');
  const badgeDanger = CultHaloBadge.render({ key: 'badge-danger', variant: 'destructive', label: 'Action' });
  eq(child(badgeDanger, 'badge-danger:label').style.color, CultFoundation.dark.danger, 'badge destructive label');
  eq(child(badgeDanger, 'badge-danger:glow').props.rim, 'destructive', 'badge destructive rim');
  const badgeOutline = CultHaloBadge.render({
    key: 'badge-outline', variant: 'outline', label: 'Solid', translucent: false,
  });
  eq(child(badgeOutline, 'badge-outline:label').style.color, CultFoundation.dark.text, 'badge outline label');
  eq(find(badgeOutline, 'badge-outline:frost').length, 0, 'solid badge has no frost');
  eq(child(badgeOutline, 'badge-outline:tint').props.startColor,
    CultFoundation.dark.surface, 'solid badge tint top');
  eq(child(badgeOutline, 'badge-outline:tint').props.endColor,
    '#FF171717', 'solid badge tint mix');
  eq(child(badgeOutline, 'badge-outline:glow').props.translucent, false, 'solid badge glow flag');
  const badgeSingle = CultHaloBadge.render({
    key: 'badge-one', label: '7', tabularNums: true, variant: 'default',
  });
  eq(badgeSingle.style.width, 22, 'tabular single digit circle width 22');
  eq(badgeSingle.style.minWidth, 22, 'tabular single digit min width 22');
  eq(child(badgeSingle, 'badge-one:content').style.width, 18, 'tabular circle content width 18');
  eq(child(badgeSingle, 'badge-one:content').style.paddingLeft, 0, 'tabular circle px 0');
  const badgeMulti = CultHaloBadge.render({
    key: 'badge-many', label: '12', tabularNums: true, variant: 'default',
  });
  eq(badgeMulti.style.width, 'fit', 'tabular multi digit fit width');
  eq(badgeMulti.style.minWidth, 22, 'tabular multi min width 22');
  eq(child(badgeMulti, 'badge-many:content').style.paddingLeft, 8, 'tabular multi px 8');
  eq(child(badgeMulti, 'badge-many:content').style.minWidth, 18, 'tabular multi content min width');
  const badgeLive = CultHaloBadge.render({ key: 'badge-live', label: 'Live', live: true, variant: 'outline' });
  const badgeDot = child(badgeLive, 'badge-live:live');
  eq(badgeDot.type, 'shape', 'live dot shape');
  eq(badgeDot.props.shape, 'halo-glow', 'live dot native glow route');
  eq(badgeDot.props.variant, 'badge-live', 'live dot pulse variant');
  eq(badgeDot.props.radius, 3, 'live dot radius 3');
  eq(badgeDot.props.color, CultFoundation.dark.text, 'live dot current color');
  eq(badgeDot.props.fill, CultFoundation.dark.text, 'live dot fill color');
  eq(badgeDot.props.reducedMotion, false, 'live dot reduced flag');
  eq(badgeDot.style.width, 6, 'live dot width 6');
  eq(badgeDot.style.height, 6, 'live dot height 6');
  const badgeGhost = CultHaloBadge.render({ key: 'badge-ghost', label: 'Static label', variant: 'ghost', layout: false });
  eq(badgeGhost.type, 'button', 'ghost badge interactive');
  eq(find(badgeGhost, 'badge-ghost:glow').length, 0, 'ghost badge has no rim');
  eq(badgeGhost.style.borderRadius, 6, 'ghost badge radius 6');
  eq(child(badgeGhost, 'badge-ghost:label').style.fontSize, 12, 'ghost badge label 12px');
  eq(child(badgeGhost, 'badge-ghost:label').style.fontWeight, 600, 'ghost badge semibold');
  const badgeGhostStatic = CultHaloBadge.render({
    key: 'badge-ghost-static', label: 'Static', variant: 'ghost', interactive: false,
  });
  eq(badgeGhostStatic.type, 'panel', 'non interactive ghost panel');
  eq(find(badgeGhostStatic, 'badge-ghost-static:fill').length, 0, 'non interactive ghost has no fill layer');
  eq(child(badgeGhostStatic, 'badge-ghost-static:label').props.text, 'Static', 'non interactive ghost keeps label');
  const badgeGhostHover = CultHaloBadge.render({
    key: 'badge-ghost-hover', label: 'Hover', variant: 'ghost', hovered: true,
  });
  eq(child(badgeGhostHover, 'badge-ghost-hover:fill').props.fill,
    base.withOpacity(CultFoundation.dark.raised, 0.5), 'ghost hover fill');
  const badgeStatic = CultHaloBadge.render({
    key: 'badge-static', label: 'Info', variant: 'secondary', interactive: false,
  });
  eq(badgeStatic.type, 'panel', 'non interactive badge panel');
  eq(badgeStatic.events.click, undefined, 'non interactive badge no click');
  const badgeReduced = CultHaloBadge.render({ key: 'badge-red', label: 'New', reducedMotion: true });
  eq(badgeReduced.props.stateMotions.hover.durationMs, 0, 'badge reduced motion hover');
  eq(child(badgeReduced, 'badge-red:glow').props.reducedMotion, true, 'badge reduced glow flag');
  bad(() => CultHaloBadge.render({ key: 'bad-badge', variant: 'weird' }), RangeError, 'bad badge variant');
  bad(() => CultHaloBadge.render({ key: 'bad-badge', reducedMotion: 'true' }), TypeError, 'bad badge reduced motion');

  // HaloProgress.
  const prog = CultHaloProgress.render({
    key: 'prog', width: 420, value: 50, label: 'Uploading', showValue: true, phase: 0.4,
  });
  validateTree(prog, 'progress');
  eq(prog.type, 'column', 'progress root column');
  eq(prog.style.width, 420, 'progress width');
  eq(prog.style.gap, 8, 'progress header gap 8');
  const progHeader = child(prog, 'prog:header');
  eq(progHeader.style.width, 420, 'progress header width');
  eq(progHeader.style.justifyContent, 'between', 'progress header between');
  eq(child(prog, 'prog:label').props.text, 'Uploading', 'progress label text');
  eq(child(prog, 'prog:label').style.fontSize, 12, 'progress label 12px');
  eq(child(prog, 'prog:label').style.lineHeight, 18, 'progress label line height 18');
  eq(child(prog, 'prog:label').style.fontWeight, 500, 'progress label medium');
  eq(child(prog, 'prog:label').style.color, CultFoundation.dark.text, 'progress label color');
  eq(child(prog, 'prog:value').props.text, '50%', 'progress value text');
  eq(child(prog, 'prog:value').style.color, CultFoundation.dark.muted, 'progress value muted');
  const progFrame = child(prog, 'prog:frame');
  eq(progFrame.type, 'panel', 'progress frame panel');
  eq(progFrame.style.width, 420, 'progress frame width');
  eq(progFrame.style.height, 10, 'progress frame height 10');
  const progGlow = child(prog, 'prog:glow');
  eq(progGlow.props.variant, 'progress', 'progress glow variant');
  eq(progGlow.props.phase, 0.4, 'progress glow phase');
  eq(progGlow.props.radius, 999, 'progress glow radius');
  const progFrost = child(prog, 'prog:track:frost');
  eq(progFrost.style.left, 1, 'progress frost inset');
  eq(progFrost.style.width, 418, 'progress frost width');
  eq(progFrost.style.height, 8, 'progress frost height');
  eq(progFrost.style.borderRadius, 999, 'progress frost radius');
  eq(child(prog, 'prog:track:fill').props.startColor,
    base.withOpacity(CultFoundation.dark.raised, 0.55), 'progress track translucent top');
  eq(child(prog, 'prog:track:fill').props.endColor,
    base.withOpacity(CultFoundation.dark.raised, 0.40), 'progress track translucent bottom');
  eq(child(prog, 'prog:track:border').props.stroke, '#1AFFFFFF', 'progress track border');
  const progFill = child(prog, 'prog:fill');
  eq(progFill.props.startColor, CultFoundation.dark.text, 'progress fill top');
  eq(progFill.props.endColor, base.withOpacity(CultFoundation.dark.text, 0.85), 'progress fill bottom');
  eq(progFill.style.left, 2, 'progress fill inset 2');
  eq(progFill.style.width, 208, 'progress fill half width');
  eq(progFill.style.height, 6, 'progress fill height 6');
  eq(progFill.props.radius, 3, 'progress fill radius 3');
  eq(child(prog, 'prog:fill:highlight').style.width, 208, 'progress highlight width');
  eq(child(prog, 'prog:fill:highlight').props.fill, '#33FFFFFF', 'progress highlight alpha');

  const progClamped = CultHaloProgress.render({
    key: 'prog-clamp', width: 200, value: 999, min: 50, max: 150, showValue: true,
  });
  eq(child(progClamped, 'prog-clamp:value').props.text, '100%', 'progress clamps to 100%');
  eq(child(progClamped, 'prog-clamp:fill').style.width, 196, 'progress full fill width');
  eq(child(progClamped, 'prog-clamp:fill').props.radius, 3, 'progress full radius');
  const progZero = CultHaloProgress.render({ key: 'prog-zero', width: 160, value: -5 });
  eq(child(progZero, 'prog-zero:fill').style.width, 0, 'progress zero fill width');
  eq(child(progZero, 'prog-zero:fill').props.radius, 0, 'progress zero fill radius');
  const progIndeterminate = CultHaloProgress.render({ key: 'prog-ind', width: 300, value: null, phase: 0.6 });
  validateTree(progIndeterminate, 'progress-indeterminate');
  eq(find(progIndeterminate, 'prog-ind:fill').length, 0, 'indeterminate has no determinate fill');
  eq(find(progIndeterminate, 'prog-ind:header').length, 0, 'no header without label or value');
  const progStrip = child(progIndeterminate, 'prog-ind:indeterminate');
  eq(progStrip.props.shape, 'halo-glow', 'indeterminate native glow shape');
  eq(progStrip.props.variant, 'progress-indeterminate', 'indeterminate variant');
  eq(progStrip.props.phase, 0.6, 'indeterminate phase');
  eq(progStrip.props.radius, 3, 'indeterminate radius 3');
  eq(progStrip.style.left, 2, 'indeterminate inset 2');
  eq(progStrip.style.width, 296, 'indeterminate width');
  eq(progStrip.style.height, 6, 'indeterminate height 6');
  const progIndReduced = CultHaloProgress.render({
    key: 'prog-ind-red', value: null, reducedMotion: true, translucent: false,
  });
  eq(child(progIndReduced, 'prog-ind-red:indeterminate').props.reducedMotion, true,
    'indeterminate reduced flag');
  eq(child(progIndReduced, 'prog-ind-red:glow').props.reducedMotion, true, 'progress reduced glow flag');
  eq(find(progIndReduced, 'prog-ind-red:track:frost').length, 0, 'solid progress no frost');
  eq(child(progIndReduced, 'prog-ind-red:track:fill').props.fill, CultFoundation.dark.raised,
    'solid progress track fill');
  eq(progIndReduced.style.width, 420, 'progress default width 420');
  const progSmall = CultHaloProgress.render({ key: 'prog-small', width: 40, value: 0 });
  eq(progSmall.style.width, 128, 'progress minimum width 128');
  bad(() => CultHaloProgress.render({ key: 'bad-prog', value: '50' }), TypeError, 'bad progress value type');
  bad(() => CultHaloProgress.render({ key: 'bad-prog', value: NaN }), TypeError, 'bad progress NaN');
  bad(() => CultHaloProgress.render({ key: 'bad-prog', value: 5, min: NaN }), TypeError, 'bad progress min');
  bad(() => CultHaloProgress.render({ key: 'bad-prog', value: 5, reducedMotion: 0 }), TypeError,
    'bad progress reduced motion');

  // HaloField.
  const field = CultHaloField.render({
    key: 'field', width: 420, label: 'Email',
    description: "We'll only use this for account updates.", error: 'Enter a valid email address.',
    control: CultHaloInput.render({
      key: 'field-input', value: 'ada@', placeholder: 'you@example.com', leadingIcon: 'user', invalid: true,
    }),
  });
  validateTree(field, 'field');
  eq(field.type, 'column', 'field column');
  eq(field.style.width, 420, 'field width');
  eq(field.style.gap, 8, 'field gap 8');
  const fieldLabel = child(field, 'field:label');
  eq(fieldLabel.style.fontSize, 14, 'field label 14px');
  eq(fieldLabel.style.lineHeight, 19, 'field label 19px');
  eq(fieldLabel.style.fontWeight, 500, 'field label medium');
  eq(fieldLabel.style.color, CultFoundation.dark.text, 'field label color');
  eq(fieldLabel.style.whiteSpace, 'normal', 'field label wraps');
  eq(fieldLabel.style.width, 'fill', 'field label fills width');
  const fieldContent = child(field, 'field:content');
  eq(fieldContent.type, 'column', 'field content column');
  eq(fieldContent.style.gap, 4, 'field content gap 4');
  eq(fieldContent.children.length, 3, 'field content control + description + error');
  eq(find(field, 'field-input').length, 1, 'field control preserved');
  eq(fieldContent.children[0].key, 'field-input', 'field control first');
  eq(child(field, 'field-input').style.width, 'fill', 'field control expands');
  const fieldDesc = child(field, 'field:description');
  eq(fieldDesc.props.text, "We'll only use this for account updates.", 'field description text');
  eq(fieldDesc.style.fontSize, 14, 'field description 14px');
  eq(fieldDesc.style.lineHeight, 21, 'field description 21px');
  eq(fieldDesc.style.color, CultFoundation.dark.muted, 'field description muted');
  eq(fieldDesc.style.whiteSpace, 'normal', 'field description wraps');
  const fieldError = child(field, 'field:error');
  eq(fieldError.props.text, 'Enter a valid email address.', 'field error text');
  eq(fieldError.style.color, CultFoundation.dark.danger, 'field error danger');
  eq(fieldError.style.lineHeight, 19, 'field error 19px');
  const fillField = CultHaloField.render({ key: 'field-fill', label: 'Display name' });
  validateTree(fillField, 'field-fill');
  eq(fillField.style.width, 'fill', 'field defaults to fill width');
  eq(find(fillField, 'field-fill:content').length, 0, 'field without content omits stack');
  eq(find(fillField, 'field-fill:description').length, 0, 'field without description omits node');
  const smallField = CultHaloField.render({ key: 'field-small', width: 40, label: 'Tiny' });
  eq(smallField.style.width, 120, 'field minimum width 120');

  // HaloTextarea.
  const textarea = CultHaloTextarea.render({
    key: 'ta', width: 380, rows: 4, value: 'Line one\nLine two', placeholder: 'Bio', phase: 0.3,
  });
  validateTree(textarea, 'textarea');
  eq(textarea.type, 'button', 'textarea native focusable root');
  eq(textarea.style.width, 380, 'textarea width');
  eq(textarea.style.minHeight, 116, 'textarea four-row min height 116');
  eq(textarea.style.borderRadius, 12, 'textarea radius 12');
  eq(textarea.style.cursor, 'default', 'static textarea cursor');
  eq(textarea.events.click, undefined, 'static textarea no click');
  const taGlow = child(textarea, 'ta:shell:glow');
  eq(taGlow.props.shape, 'halo-glow', 'textarea glow route');
  eq(taGlow.props.variant, 'input', 'textarea input shell variant');
  eq(taGlow.props.radius, 12, 'textarea glow radius');
  eq(taGlow.props.phase, 0.3, 'textarea phase');
  eq(taGlow.props.reducedMotion, false, 'textarea reduced flag');
  eq(child(textarea, 'ta:shell:frost').style.left, 1, 'textarea frost inset');
  eq(child(textarea, 'ta:shell:frost').style.borderRadius, 11, 'textarea inner radius');
  eq(child(textarea, 'ta:shell:border').props.stroke, '#15FFFFFF', 'textarea dark border');
  eq(child(textarea, 'ta:shell:focus').props.strokeReactive.alphaTerms.focus, 0.3, 'textarea focus ring');
  const taContent = child(textarea, 'ta:content');
  eq(taContent.style.minHeight, 116, 'textarea content min height');
  eq(taContent.style.paddingLeft, 14, 'textarea left inset');
  eq(taContent.style.paddingTop, 10, 'textarea top inset');
  eq(taContent.style.paddingBottom, 10, 'textarea bottom inset');
  const taValue = child(textarea, 'ta:value');
  eq(taValue.props.text, 'Line one\nLine two', 'textarea value text');
  eq(taValue.style.fontSize, 16, 'textarea 16px text');
  eq(taValue.style.lineHeight, 24, 'textarea 24px leading');
  eq(taValue.style.whiteSpace, 'normal', 'textarea wraps');
  eq(taValue.style.maxLines, 4, 'textarea max lines rows');
  eq(taValue.style.width, 'fill', 'textarea text fills row');
  const taEmpty = CultHaloTextarea.render({ key: 'ta-empty', rows: 3, placeholder: 'A few lines about you:' });
  validateTree(taEmpty, 'textarea-empty');
  eq(taEmpty.style.width, 'fill', 'textarea defaults to fill width');
  eq(taEmpty.style.minHeight, 92, 'textarea three-row min height 92');
  eq(child(taEmpty, 'ta-empty:value').props.text, 'A few lines about you:', 'textarea placeholder');
  eq(child(taEmpty, 'ta-empty:value').style.color, CultFoundation.dark.muted, 'textarea placeholder muted');
  const taDisabled = CultHaloTextarea.render({
    key: 'ta-dis', disabled: true, value: 'Locked', onClick: 'focus',
  });
  eq(taDisabled.props.disabled, true, 'disabled textarea');
  eq(taDisabled.style.opacity, 0.5, 'disabled textarea opacity');
  eq(taDisabled.style.cursor, 'default', 'disabled textarea cursor');
  eq(taDisabled.events.click, undefined, 'disabled textarea drops click');
  eq(child(taDisabled, 'ta-dis:value').style.color, base.withOpacity(CultFoundation.dark.muted, 0.6),
    'disabled textarea text muted');
  const taInvalid = CultHaloTextarea.render({ key: 'ta-invalid', invalid: true, value: 'x' });
  eq(child(taInvalid, 'ta-invalid:shell:border').props.stroke, '#B3FF6467', 'textarea invalid border');
  const taReduced = CultHaloTextarea.render({ key: 'ta-red', reducedMotion: true });
  eq(taReduced.props.stateMotions.focus.durationMs, 0, 'textarea reduced motion');
  eq(child(taReduced, 'ta-red:shell:glow').props.reducedMotion, true, 'textarea reduced flag');
  bad(() => CultHaloTextarea.render({ key: 'ta-bad', reducedMotion: 'no' }), TypeError, 'bad textarea reduced');
  bad(() => CultHaloTextarea.render({ key: 'ta-bad', phase: NaN }), TypeError, 'bad textarea phase');

  // HaloTabs.
  const tabItems = [
    { value: 'overview', label: 'Overview', onClick: 'tab:overview' },
    { value: 'activity', label: 'Activity', onClick: 'tab:activity' },
    { value: 'settings', label: 'Settings', disabled: true },
  ];
  const tabs = CultHaloTabs.render({
    key: 'tabs', variant: 'underline', width: 420, items: tabItems, value: 'activity', content: 'Body copy.',
  });
  validateTree(tabs, 'tabs');
  eq(tabs.type, 'column', 'tabs root column');
  eq(tabs.style.width, 420, 'tabs width');
  eq(tabs.style.gap, 12, 'tabs root gap');
  const tabList = child(tabs, 'tabs:list');
  eq(tabList.style.width, 420, 'underline list width');
  eq(tabList.style.height, 38, 'underline list height');
  const tabWidth = 8 * 7.7 + 24;
  eq(child(tabs, 'tabs:items').style.top, 0, 'underline items top');
  eq(child(tabs, 'tabs:items').style.gap, 24, 'underline tab gap 24');
  eq(child(tabs, 'tabs:items').style.width, tabWidth * 3 + 48, 'underline items width');
  const tabOverview = child(tabs, 'tabs:item:overview');
  eq(tabOverview.type, 'button', 'tab trigger button');
  eq(tabOverview.style.width, tabWidth, 'tab estimated width');
  eq(tabOverview.style.height, 36, 'tab height 36');
  eq(tabOverview.style.paddingLeft, 12, 'underline tab px 12');
  eq(tabOverview.style.borderRadius, 6, 'underline tab radius 6');
  eq(tabOverview.events.click, 'tab:overview', 'tab action');
  eq(child(tabOverview, 'tabs:item:overview:label').style.color, CultFoundation.dark.muted,
    'inactive tab muted');
  eq(child(tabOverview, 'tabs:item:overview:label').style.textOverflow, 'clip', 'tab label clips');
  eq(child(tabOverview, 'tabs:item:overview:focus').style.left, -12, 'tab focus extends over padding');
  const tabActivity = child(tabs, 'tabs:item:activity');
  eq(tabActivity.props.stateValues.selected, true, 'active tab state');
  eq(child(tabActivity, 'tabs:item:activity:label').style.color, CultFoundation.dark.text,
    'active tab color');
  eq(child(tabs, 'tabs:item:settings').props.disabled, true, 'disabled tab');
  eq(child(tabs, 'tabs:item:settings').events.click, undefined, 'disabled tab drops click');
  const tabBorder = child(tabs, 'tabs:border');
  eq(tabBorder.props.fill, '#0DFFFFFF', 'underline border half alpha');
  eq(tabBorder.style.top, 37, 'underline border y');
  const tabIndicator = child(tabs, 'tabs:indicator');
  eq(tabIndicator.props.shape, 'rounded-gradient', 'underline indicator gradient');
  eq(tabIndicator.props.angle, 0, 'underline indicator horizontal');
  eq(tabIndicator.props.startColor, base.withOpacity('#FFFF0080', 0.85), 'underline indicator start');
  eq(tabIndicator.props.endColor, base.withOpacity('#FF00D4FF', 0.88), 'underline indicator end');
  eq(tabIndicator.style.left, tabWidth + 24, 'underline indicator active x');
  eq(tabIndicator.style.top, 37, 'underline indicator y');
  eq(tabIndicator.style.width, tabWidth, 'underline indicator width');
  eq(tabIndicator.style.height, 2, 'underline indicator height');
  const tabContent = child(tabs, 'tabs:content');
  eq(tabContent.props.text, 'Body copy.', 'tab content text');
  eq(tabContent.style.lineHeight, 23, 'tab content leading 23');
  eq(tabContent.style.maxTextWidth, 420, 'tab content wrap width');

  const pillTabs = CultHaloTabs.render({
    key: 'pill', variant: 'pill', width: 420, items: [
      { value: 'one', label: 'One' }, { value: 'two', label: 'Two' },
    ], value: 'two',
  });
  validateTree(pillTabs, 'tabs-pill');
  eq(child(pillTabs, 'pill:list').style.height, 46, 'pill list height 46');
  eq(child(pillTabs, 'pill:list:frost').style.blur, true, 'pill list frost blur');
  eq(child(pillTabs, 'pill:list:frost').style.borderRadius, 999, 'pill list frost radius');
  eq(child(pillTabs, 'pill:list:fill').props.fill, base.withOpacity(CultFoundation.dark.raised, 0.25),
    'pill list fill');
  eq(child(pillTabs, 'pill:list:border').props.stroke, '#1AFFFFFF', 'pill list border');
  const pillSlot = 3 * 7.7 + 32;
  eq(child(pillTabs, 'pill:items').style.left, 5, 'pill items inset 5');
  eq(child(pillTabs, 'pill:items').style.top, 5, 'pill items top 5');
  eq(child(pillTabs, 'pill:items').style.width, pillSlot * 2, 'pill items width');
  eq(child(pillTabs, 'pill:item:one').style.width, pillSlot, 'pill tab width');
  eq(child(pillTabs, 'pill:item:one').style.paddingLeft, 16, 'pill tab px 16');
  eq(child(pillTabs, 'pill:item:one').style.borderRadius, 999, 'pill tab radius 999');
  eq(child(pillTabs, 'pill:item:one:focus').style.left, -16, 'pill focus extends over padding');
  eq(child(pillTabs, 'pill:indicator').style.left, 5 + pillSlot, 'pill indicator x');
  eq(child(pillTabs, 'pill:indicator').style.top, 5, 'pill indicator y');
  eq(child(pillTabs, 'pill:indicator').style.height, 36, 'pill indicator height');
  eq(child(pillTabs, 'pill:indicator').props.startColor,
    base.withOpacity(CultFoundation.dark.surface, 0.88), 'pill indicator top');
  eq(child(pillTabs, 'pill:indicator').props.endColor,
    base.withOpacity(CultFoundation.dark.surface, 0.72), 'pill indicator bottom');
  eq(child(pillTabs, 'pill:indicator:border').props.stroke, '#14FFFFFF', 'pill indicator ring');
  const tabsAuto = CultHaloTabs.render({ key: 'tabs-auto', items: [{ value: 'a', label: 'A' }] });
  eq(tabsAuto.style.width, 140, 'tabs minimum outer width 140');
  eq(child(tabsAuto, 'tabs-auto:item:a').style.width, 36, 'single short tab minimum width 36');
  eq(CultHaloTabs.render({ items: [] }).style.width, 140, 'empty tabs fallback width');
  const tabsReduced = CultHaloTabs.render({
    key: 'tabs-red', items: [{ value: 'a', label: 'A' }], reducedMotion: true,
  });
  eq(child(tabsReduced, 'tabs-red:item:a').props.stateMotions.hover.durationMs, 0, 'tabs reduced motion');
  bad(() => CultHaloTabs.render({ key: 'bad-tabs', variant: 'side' }), RangeError, 'bad tabs variant');
  bad(() => CultHaloTabs.render({ key: 'bad-tabs', items: 'x' }), TypeError, 'tabs items not array');
  bad(() => CultHaloTabs.render({ key: 'bad-tabs', items: [{ value: '' }] }), TypeError, 'tabs blank value');
  bad(() => CultHaloTabs.render({ key: 'bad-tabs', items: [{ value: 'a' }, { value: 'a' }] }),
    RangeError, 'tabs duplicate value');
  bad(() => CultHaloTabs.render({ key: 'bad-tabs', items: [{ value: 'a', width: -1 }] }),
    TypeError, 'tabs bad width');
  bad(() => CultHaloTabs.render({ key: 'bad-tabs', items: [], value: 2 }), TypeError, 'tabs bad value');
  bad(() => CultHaloTabs.render({ key: 'bad-tabs', items: [], reducedMotion: 1 }),
    TypeError, 'tabs bad reduced motion');

  // HaloNotification and HaloToast.
  const notice = CultHaloNotification.render({
    key: 'notice', width: 360, title: 'Deployment complete',
    description: 'The new build is live for all workspaces.', rim: 'success',
    onDismiss: 'notices:dismiss', phase: 0.26,
  });
  validateTree(notice, 'notification');
  eq(notice.type, 'panel', 'notification root panel');
  eq(notice.style.width, 360, 'notification width');
  eq(notice.style.borderRadius, 16, 'notification radius');
  eq(notice.style.position, 'relative', 'notification positioned');
  const noticeGlow = child(notice, 'notice:shell:glow');
  eq(noticeGlow.props.shape, 'halo-glow', 'notification glow route');
  eq(noticeGlow.props.variant, 'card', 'notification card variant');
  eq(noticeGlow.props.radius, 16, 'notification glow radius');
  eq(noticeGlow.props.phase, 0.26, 'notification phase');
  eq(noticeGlow.props.rim, 'success', 'notification success rim');
  eq(noticeGlow.props.reducedMotion, false, 'notification reduced flag');
  eq(child(notice, 'notice:shell:frost').style.left, 1, 'notification frost inset');
  eq(child(notice, 'notice:shell:frost').style.borderRadius, 15, 'notification inner radius');
  eq(child(notice, 'notice:shell:tint').props.startColor,
    base.withOpacity(CultFoundation.dark.surface, 0.82), 'notification tint top');
  eq(child(notice, 'notice:shell:border').props.stroke, '#1AFFFFFF', 'notification border');
  const noticeSurface = child(notice, 'notice:surface');
  eq(noticeSurface.style.paddingLeft, 18, 'notification left inset 18');
  eq(noticeSurface.style.paddingTop, 18, 'notification top inset 18');
  eq(noticeSurface.style.paddingBottom, 18, 'notification bottom inset 18');
  eq(child(notice, 'notice:row').style.gap, 12, 'notification row gap 12');
  eq(child(notice, 'notice:row').style.alignItems, 'start', 'notification row aligns start');
  const noticeText = child(notice, 'notice:text');
  eq(noticeText.style.gap, 6, 'notification text gap 6');
  eq(noticeText.style.width, 280, 'notification text column width');
  eq(child(notice, 'notice:title').style.width, 280, 'notification title wrap width');
  eq(child(notice, 'notice:title').style.maxTextWidth, 280, 'notification title max text width');
  eq(child(notice, 'notice:description').style.width, 280, 'notification body wrap width');
  eq(child(notice, 'notice:description').style.maxTextWidth, 280, 'notification body max text width');
  const noticeNoDismiss = CultHaloNotification.render({
    key: 'notice-wide', width: 360, title: 'Saved', description: 'A longer description that needs to wrap cleanly inside the card.',
  });
  eq(child(noticeNoDismiss, 'notice-wide:text').style.width, 324, 'notification text width without dismiss');
  eq(child(notice, 'notice:title').props.text, 'Deployment complete', 'notification title');
  eq(child(notice, 'notice:title').style.fontSize, 14, 'notification title 14px');
  eq(child(notice, 'notice:title').style.lineHeight, 19, 'notification title 19px');
  eq(child(notice, 'notice:title').style.fontWeight, 600, 'notification title semibold');
  eq(child(notice, 'notice:title').style.whiteSpace, 'normal', 'notification title wraps');
  eq(child(notice, 'notice:description').style.fontSize, 14, 'notification body 14px');
  eq(child(notice, 'notice:description').style.lineHeight, 23, 'notification body 23px');
  eq(child(notice, 'notice:description').style.color, CultFoundation.dark.muted, 'notification body muted');
  const dismiss = child(notice, 'notice:dismiss');
  eq(dismiss.type, 'button', 'notification dismiss button');
  eq(dismiss.style.width, 32, 'dismiss button 32px');
  eq(dismiss.style.height, 32, 'dismiss button 32px height');
  eq(dismiss.style.borderRadius, 999, 'dismiss button circle');
  eq(dismiss.events.click, 'notices:dismiss', 'dismiss action');
  eq(child(notice, 'notice:dismiss:hover').props.fillReactive.base, CultFoundation.dark.raised,
    'dismiss hover fill');
  eq(child(notice, 'notice:dismiss:hover').props.fillReactive.alphaTerms.hover, 0.8,
    'dismiss hover alpha');
  eq(child(notice, 'notice:dismiss:focus').props.strokeReactive.alphaTerms.focusVisible, 0.3,
    'dismiss focus ring');
  const dismissIcon = child(notice, 'notice:dismiss-icon');
  eq(dismissIcon.type, 'svg', 'dismiss icon');
  eq(dismissIcon.props.asset, 'x', 'dismiss icon asset');
  eq(dismissIcon.props.tint, CultFoundation.dark.muted, 'dismiss icon tint');
  const noticeMin = CultHaloNotification.render({ key: 'notice-min', title: 'Saved' });
  validateTree(noticeMin, 'notification-min');
  eq(find(noticeMin, 'notice-min:description').length, 0, 'notification without description');
  eq(find(noticeMin, 'notice-min:dismiss').length, 0, 'notification without dismiss');
  const toast = CultHaloToast.render({
    key: 'toast', title: 'Saved to workspace', description: 'Changes synced.', rim: 'default',
    onDismiss: 'dismiss-toast',
  });
  validateTree(toast, 'toast');
  eq(toast.type, 'panel', 'toast root panel');
  eq(toast.style.width, 360, 'toast default width');
  eq(child(toast, 'toast:title').props.text, 'Saved to workspace', 'toast title');
  eq(child(toast, 'toast:description').props.text, 'Changes synced.', 'toast description');
  eq(child(toast, 'toast:shell:glow').props.rim, 'default', 'toast default rim');
  eq(child(toast, 'toast:dismiss').events.click, 'dismiss-toast', 'toast dismiss action');
  eq(child(toast, 'toast:dismiss:base').props.fill,
    base.withOpacity(CultFoundation.dark.surface, 0.3), 'toast dismiss card fill');
  eq(child(toast, 'toast:dismiss:base').props.stroke, CultFoundation.dark.border,
    'toast dismiss border');
  const defaultToast = CultHaloToast.render({});
  eq(defaultToast.key, 'cult:halo-toast', 'toast default key');
  eq(child(defaultToast, 'cult:halo-toast:title').props.text, 'Toast', 'toast default title');
  const defaultNotice = CultHaloNotification.render({});
  eq(defaultNotice.key, 'cult:halo-notification', 'notification default key');
  eq(child(defaultNotice, 'cult:halo-notification:title').props.text, 'Notification',
    'notification default title');
  const noticeReduced = CultHaloNotification.render({
    key: 'notice-red', title: 'Reduced', reducedMotion: true, onDismiss: 'dismiss',
  });
  eq(child(noticeReduced, 'notice-red:shell:glow').props.reducedMotion, true,
    'notification reduced glow flag');
  eq(child(noticeReduced, 'notice-red:dismiss').props.stateMotions.hover.durationMs, 0,
    'notification dismiss reduced motion');
  bad(() => CultHaloNotification.render({ key: 'bad-notice', rim: 'warn' }), RangeError,
    'bad notification rim');
  bad(() => CultHaloNotification.render({ key: 'bad-notice', onDismiss: 1 }), TypeError,
    'bad notification dismiss action');
  bad(() => CultHaloToast.render({ key: 'bad-toast', reducedMotion: 'no' }), TypeError,
    'bad toast reduced motion');

  // Cult toast stack overlay.
  eq(renderCultOverlay({}, { vw: 1280 }), null, 'overlay empty without toasts');
  eq(renderCultOverlay({ notifications: [] }, { vw: 1280 }), null, 'overlay empty array');
  const overlay = renderCultOverlay({
    notifications: [
      { id: 1, title: 'Saved to workspace', description: 'Synced.', rim: 'success', closeButton: true },
      { id: 2, title: 'Copied to clipboard', description: 'Ready.', rim: 'default', closeButton: false, progress: 0 },
    ],
  }, { vw: 1280 });
  validateTree(overlay, 'cult-overlay');
  eq(overlay.type, 'stack', 'overlay root depth stack');
  eq(overlay.key, 'cult:toasts', 'overlay stack key');
  eq(overlay.style.position, 'absolute', 'overlay absolute');
  eq(overlay.style.right, 24, 'overlay right margin');
  eq(overlay.style.bottom, 24, 'overlay bottom margin');
  eq(overlay.style.width, 360, 'overlay width 360');
  eq(overlay.props.depthStack, true, 'overlay native depth layout');
  eq(overlay.props.depthGap, 12, 'overlay depth gap 12');
  eq(overlay.props.depthPeek, 44, 'overlay exposes full card title bands');
  eq(overlay.props.depthCornerRadius, 16, 'overlay guards 16px card corners');
  eq(overlay.props.depthDurationMs, 200, 'overlay depth motion duration');
  eq(overlay.props.depthEasing, 'ease-out-cubic', 'overlay depth motion easing');
  eq(overlay.props.stateValues.depthExpanded, 0, 'overlay collapsed target');
  eq(overlay.props.stateMotions.depthExpanded.durationMs, 200, 'overlay expansion uses retained motion');
  eq(overlay.children.length, 2, 'overlay two toast wrappers');
  const wrap1 = child(overlay, 'cult:toasts:item:cult:toast:1');
  eq(wrap1.type, 'panel', 'toast wrapper panel');
  eq(wrap1.style.clip, undefined, 'toast wrapper never clips');
  eq(wrap1.style.layerClip, undefined, 'toast wrapper never layer-clips');
  eq(wrap1.style.overflow, undefined, 'toast wrapper overflow visible');
  eq(wrap1.style.width, 'fill', 'toast wrapper stretches');
  eq(wrap1.style.position, 'relative', 'toast wrapper positioned');
  eq(wrap1.style.layer, true, 'toast wrapper is a retained layer');
  eq(wrap1.style.zIndex, 0, 'back toast layer z-order');
  eq(wrap1.style.scale, 0.5, 'back toast uses layer scale floor');
  eq(wrap1.props.scaleTo, 1, 'back toast expands to full scale');
  eq(wrap1.props.scaleSignal, 'depthScale', 'back toast scale follows retained depth signal');
  eq(wrap1.props.stateValues.depthProgress, 1, 'visible toast retained progress target');
  near(wrap1.props.stateValues.depthScale, 0.92, 'back toast collapsed depth scale target');
  eq(wrap1.props.stateMotions.depthScale.durationMs, 200, 'toast wrapper depth scale motion');
  eq(wrap1.props.opacityReactive.terms.depthProgress, 1, 'toast wrapper fades through retained progress');
  const wrap2 = child(overlay, 'cult:toasts:item:cult:toast:2');
  eq(wrap2.style.layer, true, 'front toast wrapper is a retained layer');
  eq(wrap2.style.zIndex, 1, 'front toast layer paints above back layer');
  near(wrap2.props.stateValues.depthScale, 1, 'front toast stays full scale');
  eq(wrap2.props.stateValues.depthProgress, 0, 'entering toast retained progress target');
  const toast1 = child(overlay, 'cult:toast:1');
  eq(toast1.type, 'panel', 'toast content panel');
  eq(child(toast1, 'cult:toast:1:shell:base').props.fill, CultFoundation.dark.surface,
    'toast card has opaque base for layer occlusion');
  eq(toast1.style.shadowColor, undefined, 'overlay toast drops clipped shadow tint');
  eq(toast1.style.shadowBlur, undefined, 'overlay toast drops clipped shadow blur');
  eq(child(toast1, 'cult:toast:1:title').props.text, 'Saved to workspace', 'overlay toast title');
  eq(child(toast1, 'cult:toast:1:description').props.text, 'Synced.', 'overlay toast description');
  eq(child(toast1, 'cult:toast:1:shell:glow').props.rim, 'success', 'overlay rim variant');
  eq(child(toast1, 'cult:toast:1:shell:glow').props.phase, 0.31, 'overlay deterministic phase');
  eq(child(toast1, 'cult:toast:1:dismiss').events.click, 'lab:cult:toast:dismiss:1',
    'overlay dismiss action');
  eq(child(toast1, 'cult:toast:1:dismiss:base').props.stroke, CultFoundation.dark.border,
    'overlay toast dismiss border');
  const toast2 = child(overlay, 'cult:toast:2');
  eq(find(toast2, 'cult:toast:2:dismiss').length, 0, 'overlay toast without close');
  eq(child(toast2, 'cult:toast:2:shell:glow').props.rim, 'default', 'overlay default rim');
  eq(child(overlay, 'cult:toasts:item:cult:toast:2').style.width, 'fill', 'second wrapper stretches');
  const overlayExpanded = renderCultOverlay({
    notificationsExpanded: true,
    notifications: [{ id: 4, title: 'Expanded', rim: 'default' }],
  }, { vw: 1280 });
  validateTree(overlayExpanded, 'cult-overlay-expanded');
  eq(overlayExpanded.props.stateValues.depthExpanded, 1, 'overlay expanded target');
  const overlayMulti = renderCultOverlay({ notificationsExpanded: true, notifications: [
    { id: 5, title: 'Back', rim: 'default' }, { id: 6, title: 'Front', rim: 'success' },
  ] }, { vw: 1280 });
  validateTree(overlayMulti, 'cult-overlay-multi-expanded');
  near(child(overlayMulti, 'cult:toasts:item:cult:toast:5').props.stateValues.depthScale, 1,
    'expanded overlay exposes full scale on every layer');
  eq(child(overlayMulti, 'cult:toasts:item:cult:toast:5').props.disabled, false,
    'expanded back toast accepts input');
  eq(child(overlayMulti, 'cult:toasts:item:cult:toast:5').style.scale, 0.5,
    'expanded back toast keeps fixed transform floor for retained interpolation');
  eq(child(overlayMulti, 'cult:toast:5:surface').props.stateValues, undefined,
    'back card content stays opaque for layer occlusion');
  eq(child(overlayMulti, 'cult:toast:5:surface').style.opacity, undefined,
    'back card content is never faded');
  const overlaySmall = renderCultOverlay({
    notifications: [{ id: 3, title: 'Tiny', rim: 'destructive', closeButton: false }],
  }, { vw: 300 });
  validateTree(overlaySmall, 'cult-overlay-small');
  eq(overlaySmall.style.width, 252, 'overlay width adapts to narrow viewport');
  eq(child(overlaySmall, 'cult:toast:3').style.width, 252, 'narrow toast card width');
  eq(child(overlaySmall, 'cult:toast:3:shell:glow').props.rim, 'destructive', 'overlay destructive rim');

  // HaloSearch.
  const search = CultHaloSearch.render({
    key: 'search', width: 560, value: '', placeholder: 'Ask anything or search',
    onClick: 'search:focus', onClear: 'search:clear', phase: 0.3,
  });
  validateTree(search, 'search');
  eq(search.type, 'panel', 'search root panel');
  eq(search.style.width, 560, 'search width');
  eq(search.style.height, 52, 'search height 52');
  eq(search.style.borderRadius, 999, 'search pill radius');
  eq(search.style.position, 'relative', 'search positioned');
  const searchGlow = child(search, 'search:glow');
  eq(searchGlow.props.shape, 'halo-glow', 'search glow route');
  eq(searchGlow.props.variant, 'button', 'search uses button glow bands');
  eq(searchGlow.props.radius, 999, 'search glow radius');
  eq(searchGlow.props.phase, 0.3, 'search phase');
  eq(searchGlow.props.translucent, false, 'search solid by default');
  eq(searchGlow.props.emphasized, false, 'search not emphasized');
  eq(searchGlow.props.reducedMotion, false, 'search reduced flag');
  eq(find(search, 'search:frost').length, 0, 'solid search has no frost');
  eq(child(search, 'search:tint').props.startColor, CultFoundation.dark.surface, 'search solid tint');
  eq(child(search, 'search:border').props.stroke, '#1AFFFFFF', 'search border');
  const searchHit = child(search, 'search:hit');
  eq(searchHit.type, 'button', 'search hit overlay');
  eq(searchHit.events.click, 'search:focus', 'search focus action');
  eq(searchHit.style.left, 0, 'search hit covers root');
  eq(searchHit.style.bottom, 0, 'search hit bottom');
  eq(searchHit.style.cursor, 'text', 'search hit text cursor');
  const searchContent = child(search, 'search:content');
  eq(searchContent.style.minHeight, 52, 'search content height');
  eq(searchContent.style.paddingLeft, 18, 'search left inset 18');
  eq(searchContent.style.paddingRight, 18, 'search right inset 18');
  eq(searchContent.style.gap, 12, 'search gap 12');
  const searchAvatar = child(search, 'search:avatar');
  eq(searchAvatar.style.width, 32, 'search avatar 32');
  eq(searchAvatar.style.height, 32, 'search avatar 32 height');
  eq(searchAvatar.style.borderRadius, 16, 'search avatar radius');
  eq(child(search, 'search:avatar:bg').props.fill, CultFoundation.dark.raised, 'avatar backdrop muted');
  const blob = child(search, 'search:avatar:blob');
  eq(blob.props.shape, 'halo-glow', 'blob native shader route');
  eq(blob.props.variant, 'blob', 'blob shader variant');
  eq(blob.props.radius, 16, 'blob radius 16');
  eq(blob.props.phase, 0.3, 'blob phase');
  eq(blob.props.reducedMotion, false, 'blob reduced flag');
  eq(blob.props.color, '#FFFFFFFF', 'blob opaque coverage color');
  eq(child(search, 'search:avatar:ring').props.stroke, '#1AFFFFFF', 'avatar ring');
  const searchValue = child(search, 'search:value');
  eq(searchValue.props.text, 'Ask anything or search', 'search placeholder');
  eq(searchValue.style.fontSize, 16, 'search 16px text');
  eq(searchValue.style.lineHeight, 24, 'search 24px leading');
  eq(searchValue.style.color, CultFoundation.dark.muted, 'search placeholder muted');
  eq(searchValue.style.textOverflow, 'clip', 'search text clips');
  eq(find(search, 'search:clear').length, 0, 'empty search has no clear');
  eq(find(search, 'search:loading').length, 0, 'idle search has no loading slot');

  const searchValueState = CultHaloSearch.render({
    key: 'search-value', width: 500, value: 'Frosted dropdowns', onClear: 'clear-now',
  });
  validateTree(searchValueState, 'search-value');
  eq(child(searchValueState, 'search-value:value').props.text, 'Frosted dropdowns', 'search typed value');
  eq(child(searchValueState, 'search-value:value').style.color, CultFoundation.dark.text,
    'search value foreground');
  const clearButton = child(searchValueState, 'search-value:clear');
  eq(clearButton.type, 'button', 'search clear button');
  eq(clearButton.events.click, 'clear-now', 'search clear action');
  eq(clearButton.style.width, 24, 'search clear 24px');
  eq(child(clearButton, 'search-value:clear:bg').props.fill, CultFoundation.dark.raised,
    'search clear background');
  eq(child(clearButton, 'search-value:clear-icon').props.asset, 'x', 'search clear icon');

  const searchLoading = CultHaloSearch.render({
    key: 'search-load', width: 520, value: 'ignored', isLoading: true, loadingText: 'Searching:',
    focused: true, phase: 0.6,
  });
  validateTree(searchLoading, 'search-loading');
  eq(child(searchLoading, 'search-load:glow').props.translucent, true, 'loading search frosted');
  eq(child(searchLoading, 'search-load:glow').props.emphasized, true, 'loading search emphasized');
  eq(child(searchLoading, 'search-load:frost').style.blur, true, 'loading search frost blur');
  eq(child(searchLoading, 'search-load:tint').props.startColor,
    base.withOpacity(CultFoundation.dark.surface, 0.82), 'loading search frosted tint');
  eq(child(searchLoading, 'search-load:border').props.stroke,
    base.withOpacity(CultFoundation.dark.accent, 0.7), 'focused search border');
  eq(child(searchLoading, 'search-load:value').props.text, 'Searching:', 'loading search copy');
  eq(find(searchLoading, 'search-load:clear').length, 0, 'loading search hides clear');
  const loadingSlot = child(searchLoading, 'search-load:loading');
  eq(loadingSlot.style.width, 24, 'search loading slot 24');
  const searchSpinner = child(searchLoading, 'search-load:loading:spinner');
  eq(searchSpinner.props.variant, 'spinner', 'search loading spinner');
  eq(searchSpinner.props.phase, 0.6, 'search spinner phase');
  const searchFrosted = CultHaloSearch.render({
    key: 'search-frost', width: 520, value: 'Query', blobTranslucent: true,
  });
  eq(child(searchFrosted, 'search-frost:glow').props.translucent, true, 'blob translucent flag');
  eq(child(searchFrosted, 'search-frost:frost').style.blur, true, 'blob translucent frost');
  const searchReduced = CultHaloSearch.render({
    key: 'search-red', reducedMotion: true, value: 'Query', onClear: 'x',
  });
  eq(child(searchReduced, 'search-red:avatar:blob').props.phase, 0, 'reduced blob holds phase zero');
  eq(child(searchReduced, 'search-red:avatar:blob').props.reducedMotion, true, 'reduced blob flag');
  eq(child(searchReduced, 'search-red:clear').props.stateMotions.hover.durationMs, 0,
    'reduced search clear motion');
  const searchDisabled = CultHaloSearch.render({
    key: 'search-dis', disabled: true, onClick: 'go', value: 'Locked',
  });
  eq(searchDisabled.style.opacity, 0.5, 'disabled search opacity');
  eq(searchDisabled.props.pointerEvents, 'none', 'disabled search blocks pointer');
  eq(find(searchDisabled, 'search-dis:hit').length, 0, 'disabled search no hit overlay');
  eq(CultHaloSearch.render({ key: 'search-default' }).style.width, 560, 'search default width');
  eq(CultHaloSearch.render({ key: 'search-min', width: 40 }).style.width, 260, 'search minimum width');
  bad(() => CultHaloSearch.render({ key: 'bad-search', reducedMotion: 'no' }), TypeError,
    'bad search reduced motion');
  bad(() => CultHaloSearch.render({ key: 'bad-search', phase: NaN }), TypeError, 'bad search phase');

  // HaloDropzone and HaloUploadRow.
  const dropzone = CultHaloDropzone.render({
    key: 'dz', width: 560, onClick: 'drop:pick', phase: 0.24,
  });
  validateTree(dropzone, 'dropzone');
  eq(dropzone.type, 'button', 'dropzone button root');
  eq(dropzone.style.width, 560, 'dropzone width');
  eq(dropzone.style.borderRadius, 16, 'dropzone radius 16');
  eq(dropzone.style.position, 'relative', 'dropzone positioned');
  eq(dropzone.style.cursor, 'pointer', 'dropzone clickable cursor');
  eq(dropzone.events.click, 'drop:pick', 'dropzone click action');
  const dzGlow = child(dropzone, 'dz:shell:glow');
  eq(dzGlow.props.variant, 'card', 'dropzone card chrome');
  eq(dzGlow.props.radius, 16, 'dropzone glow radius');
  eq(dzGlow.props.phase, 0.24, 'dropzone phase');
  eq(dzGlow.props.emphasized, false, 'dropzone idle emphasis');
  eq(dzGlow.props.reducedMotion, false, 'dropzone reduced flag');
  eq(child(dropzone, 'dz:shell:frost').style.left, 1, 'dropzone frost inset');
  eq(child(dropzone, 'dz:shell:frost').style.borderRadius, 15, 'dropzone inner radius');
  eq(child(dropzone, 'dz:shell:border').props.stroke, '#1AFFFFFF', 'dropzone border');
  const dzSurface = child(dropzone, 'dz:surface');
  eq(dzSurface.style.paddingLeft, 26, 'dropzone left inset 26');
  eq(dzSurface.style.paddingTop, 34, 'dropzone top inset 34');
  eq(dzSurface.style.paddingBottom, 34, 'dropzone bottom inset 34');
  eq(child(dropzone, 'dz:idle').style.minHeight, 136, 'dropzone idle body min height');
  eq(child(dropzone, 'dz:icon').style.width, 48, 'dropzone icon circle 48');
  eq(child(dropzone, 'dz:icon:glyph').props.asset, 'arrow-up-from-line', 'dropzone upload glyph');
  eq(child(dropzone, 'dz:icon:glyph').style.width, 20, 'dropzone upload glyph 20');
  eq(child(dropzone, 'dz:label').props.text, 'Drop files here or browse', 'dropzone label');
  eq(child(dropzone, 'dz:label').style.lineHeight, 23, 'dropzone label 23px');
  eq(child(dropzone, 'dz:hint').props.text, 'PNG, JPG, PDF up to 10MB', 'dropzone default hint');
  eq(child(dropzone, 'dz:hint').style.fontSize, 12, 'dropzone hint 12px');
  eq(find(dropzone, 'dz:success-header').length, 0, 'idle dropzone no success header');

  const dzDragging = CultHaloDropzone.render({
    key: 'dz-drag', width: 560, dragging: true, formatHint: null,
  });
  validateTree(dzDragging, 'dropzone-dragging');
  eq(child(dzDragging, 'dz-drag:shell:glow').props.emphasized, true, 'dragging emphasis');
  eq(child(dzDragging, 'dz-drag:shell:border').props.stroke,
    base.withOpacity(CultFoundation.dark.accent, 0.65), 'dragging border accent');
  eq(find(dzDragging, 'dz-drag:hint').length, 0, 'formatHint null hides hint');

  const dzSuccess = CultHaloDropzone.render({
    key: 'dz-ok', width: 560, success: true, files: [
      { name: 'brief.pdf' }, { name: 'dashboard.xlsx' }, { name: 'launch-notes.md' },
    ],
  });
  validateTree(dzSuccess, 'dropzone-success');
  eq(child(dzSuccess, 'dz-ok:shell:glow').props.emphasized, true, 'success emphasis');
  eq(find(dzSuccess, 'dz-ok:idle').length, 0, 'success replaces idle body');
  eq(child(dzSuccess, 'dz-ok:success-icon').style.width, 36, 'success icon 36');
  eq(child(dzSuccess, 'dz-ok:success-icon:check').props.asset, 'check', 'success check glyph');
  eq(child(dzSuccess, 'dz-ok:success-icon:check').props.tint, '#FF10B981', 'success emerald tint');
  eq(child(dzSuccess, 'dz-ok:success-label').props.text, 'Upload complete', 'success label');
  eq(child(dzSuccess, 'dz-ok:files').children.length, 3, 'three file tiles');
  eq(child(dzSuccess, 'dz-ok:file:0:name').props.text, 'brief.pdf', 'first file name');
  eq(child(dzSuccess, 'dz-ok:file:0:badge:text').props.text, 'PDF', 'pdf badge label');
  eq(child(dzSuccess, 'dz-ok:file:0:badge:bg').props.fill, '#FFEF4444', 'pdf badge color');
  eq(child(dzSuccess, 'dz-ok:file:0:badge:text').style.color, '#FFFFFFFF', 'badge white label');
  eq(child(dzSuccess, 'dz-ok:file:1:badge:text').props.text, 'XLS', 'sheet badge label');
  eq(child(dzSuccess, 'dz-ok:file:2:badge:text').props.text, 'MD', 'markdown badge label');
  eq(child(dzSuccess, 'dz-ok:file:2:tile').style.width, 64, 'file tile 64');
  eq(child(dzSuccess, 'dz-ok:file:2:name').style.maxTextWidth, 76, 'file name wrap width');
  const dzNoThumbs = CultHaloDropzone.render({
    key: 'dz-not', width: 560, success: true, showSuccessThumbnails: false,
    files: [{ name: 'brief.pdf' }],
  });
  eq(find(dzNoThumbs, 'dz-not:files').length, 0, 'thumbnails disabled');
  eq(child(dzNoThumbs, 'dz-not:body').style.minHeight, 136, 'success body min height');
  const dzDisabled = CultHaloDropzone.render({
    key: 'dz-dis', disabled: true, onClick: 'x', hovered: true,
  });
  eq(dzDisabled.props.disabled, true, 'disabled dropzone');
  eq(dzDisabled.style.opacity, 0.6, 'disabled dropzone opacity');
  eq(dzDisabled.style.cursor, 'default', 'disabled dropzone cursor');
  eq(dzDisabled.events.click, undefined, 'disabled dropzone drops click');
  eq(child(dzDisabled, 'dz-dis:shell:glow').props.emphasized, false, 'disabled ignores hover emphasis');
  eq(CultHaloDropzone.render({ key: 'dz-default' }).style.width, 560, 'dropzone default width');
  eq(CultHaloDropzone.render({ key: 'dz-min', width: 40 }).style.width, 260, 'dropzone minimum width');
  bad(() => CultHaloDropzone.render({ key: 'bad-dz', reducedMotion: 'no' }), TypeError,
    'bad dropzone reduced motion');
  bad(() => CultHaloDropzone.render({ key: 'bad-dz', phase: NaN }), TypeError, 'bad dropzone phase');

  const uploadRow = CultHaloUploadRow.render({
    key: 'row', width: 520, file: { name: 'launch-notes.md', sizeLabel: '42 KB' },
    progress: 62, onRemove: 'rm', reducedMotion: true,
  });
  validateTree(uploadRow, 'upload-row');
  eq(uploadRow.type, 'panel', 'upload row panel');
  eq(uploadRow.style.width, 520, 'upload row width');
  eq(uploadRow.style.borderRadius, 12, 'upload row radius');
  eq(child(uploadRow, 'row:bg').props.fill,
    base.withOpacity(CultFoundation.dark.surface, 0.6), 'upload row translucent fill');
  eq(child(uploadRow, 'row:bg').props.stroke, '#1AFFFFFF', 'upload row border');
  eq(child(uploadRow, 'row:content').style.paddingLeft, 13, 'upload row inset 13');
  eq(child(uploadRow, 'row:tile').style.width, 44, 'upload row tile 44');
  eq(child(uploadRow, 'row:tile:badge:text').props.text, 'MD', 'upload row badge');
  eq(child(uploadRow, 'row:name').props.text, 'launch-notes.md', 'upload row file name');
  eq(child(uploadRow, 'row:name').style.textOverflow, 'clip', 'upload row name clips');
  eq(child(uploadRow, 'row:size').props.text, '42 KB', 'upload row size label');
  eq(child(uploadRow, 'row:size').style.lineHeight, 16, 'upload row size leading');
  const remove = child(uploadRow, 'row:remove');
  eq(remove.events.click, 'rm', 'upload row remove action');
  eq(remove.style.width, 24, 'upload row remove 24');
  eq(child(uploadRow, 'row:remove-icon').props.asset, 'x', 'upload row remove icon');
  eq(child(uploadRow, 'row:progress').style.gap, 12, 'upload row progress gap');
  eq(child(uploadRow, 'row:track').style.width, 450, 'upload row track width');
  const rowFill = child(uploadRow, 'row:track:fill');
  eq(rowFill.props.shape, 'rounded-gradient', 'upload row gradient fill');
  eq(rowFill.props.startColor, '#FFFF0080', 'upload row fill start');
  eq(rowFill.props.endColor, '#FF0070F3', 'upload row fill end');
  eq(rowFill.props.angle, 0, 'upload row fill horizontal');
  eq(rowFill.style.width, 279, 'upload row fill 62%');
  eq(rowFill.style.height, 6, 'upload row fill height 6');
  eq(child(uploadRow, 'row:percent').props.text, '62%', 'upload row percent');
  eq(child(uploadRow, 'row:percent').style.textAlign, 'right', 'upload row percent right');
  eq(child(uploadRow, 'row:remove').props.stateMotions.hover.durationMs, 0,
    'upload row reduced motion');
  const doneRow = CultHaloUploadRow.render({
    key: 'row-done', width: 520, file: { name: 'brief.pdf', size: 2048 },
    progress: 30, complete: true,
  });
  eq(child(doneRow, 'row-done:size').props.text, '2 KB', 'upload row derived size');
  eq(child(doneRow, 'row-done:track:fill').props.shape, 'rounded', 'complete row solid fill');
  eq(child(doneRow, 'row-done:track:fill').props.fill, '#FF10B981', 'complete row emerald fill');
  eq(child(doneRow, 'row-done:track:fill').style.width, 450, 'complete row full width');
  eq(child(doneRow, 'row-done:percent').props.text, '100%', 'complete row percent');
  eq(child(doneRow, 'row-done:remove').events.click, undefined, 'complete row without remove action');
  const clampedRow = CultHaloUploadRow.render({ key: 'row-clamp', progress: 140, file: { name: 'a.txt' } });
  eq(child(clampedRow, 'row-clamp:percent').props.text, '100%', 'upload row clamps progress');
  eq(find(clampedRow, 'row-clamp:size').length, 0, 'upload row omits missing size');

  // Gallery pages and tree validity (ten sections across nine groups).
  ok(Object.isFrozen(CULT_GALLERY_GROUPS), 'gallery groups frozen');
  eq(CULT_GALLERY_PAGES.length, 11, 'eleven Cult gallery pages');
  eq(CULT_GALLERY_GROUPS.length, 9, 'nine Cult gallery groups');
  const galleryGroupPages = CULT_GALLERY_GROUPS.flatMap(([, entries]) => entries.map(([id]) => id));
  eq(galleryGroupPages.join(','), CULT_GALLERY_PAGES.join(','), 'gallery nav covers pages in order');
  const galleryHeights = {
    actions: { wide: 721, mid: 1008, narrow: 1089, tiny: 1355 },
    controls: { wide: 1440, mid: 1562, narrow: 1887, tiny: 2073 },
    effects: { wide: 2117, mid: 3056, narrow: 3528, tiny: 4061 },
    forms: { wide: 1063, mid: 1125, narrow: 1165, tiny: 1165 },
    'color-picker': { wide: 686, mid: 748, narrow: 808, tiny: 808 },
    search: { wide: 450, mid: 532, narrow: 590, tiny: 648 },
    dropzone: { wide: 898, mid: 1000, narrow: 1058, tiny: 1140 },
    selection: { wide: 460, mid: 608, narrow: 712, tiny: 784 },
    display: { wide: 646, mid: 708, narrow: 728, tiny: 762 },
    overlays: { wide: 702, mid: 842, narrow: 1016, tiny: 1132 },
    navigation: { wide: 588, mid: 670, narrow: 670, tiny: 716 },
  };
  const pageRequired = {
    actions: ['cultg:btn:default', 'cultg:card:full', 'cultg:card:minimal'],
    controls: ['cultg:bg:default', 'cultg:bg:ocean', 'cultg:beam:default', 'cultg:beam-card:featured',
      'cultg:texture:primary', 'cultg:copy:inline', 'cultg:heading:default',
      'cultg:minimal-card', 'cultg:texture-card'],
    effects: ['cultg:metal:default', 'cultg:metal:icon-sparkles', 'cultg:cutout:card',
      'cultg:cutout:hovered', 'cultg:compact:ridge', 'cultg:compact:coast',
      'cultg:grid:colorful', 'cultg:grid:ocean', 'cultg:text:fadeIn', 'cultg:text:rollIn'],
    forms: ['cultg:input:value', 'cultg:textarea:value', 'cultg:field:email', 'cultg:field:input'],
    'color-picker': ['cultg:color-picker:open', 'cultg:color-picker:closed',
      'cultg:color-picker:open:trigger', 'cultg:color-picker:open:panel'],
    search: ['cultg:search:field', 'cultg:btn:search-run', 'cultg:btn:search-fill', 'cultg:btn:search-clear'],
    dropzone: ['cultg:dropzone', 'cultg:btn:drop-pick', 'cultg:btn:drop-drag', 'cultg:btn:drop-clear',
      'cultg:upload:active', 'cultg:upload:done'],
    selection: ['cultg:switch:notify', 'cultg:segmented:period', 'cultg:toggle:view'],
    display: ['cultg:badge:live', 'cultg:progress:animated', 'cultg:progress:determinate',
      'cultg:progress:indeterminate', 'cultg:progress:solid'],
    overlays: ['cultg:notice:primary', 'cultg:btn:toast-default', 'cultg:btn:toast-close',
      'cultg:btn:toast-success', 'cultg:btn:toast-error', 'cultg:btn:toast-clear',
      'cultg:btn:notice-slide', 'cultg:btn:notice-show', 'cultg:btn:notice-hide',
      'cultg:btn:notice-next'],
    navigation: ['cultg:tabs:main', 'cultg:tabs:pill'],
  };
  for (const page of CULT_GALLERY_PAGES) {
    for (const width of [360, 700, 1440]) {
      const detail = renderCultGallery({ cultValue: 'Ada', cultFocused: true, cultTab: 'activity' }, width, page);
      ok(Array.isArray(detail) && detail.length === 1, `gallery ${page}@${width}: single flow page`);
      const root = detail[0];
      eq(root.type, 'column', `gallery ${page}@${width}: flow page root`);
      eq(root.key, `cultg:${page}:page`, `gallery ${page}@${width}: page key`);
      const cw = Math.max(240, Math.max(320, width) - 56);
      const tier = cw >= 896 ? 'wide' : cw >= 640 ? 'mid' : cw >= 424 ? 'narrow' : 'tiny';
      eq(root.style.height, galleryHeights[page][tier], `gallery ${page}@${width}: explicit scroll height`);
      validateTree(root, `gallery-${page}-${width}`);
      for (const key of pageRequired[page]) {
        eq(find(root, key).length, 1, `gallery ${page}@${width}: ${key}`);
      }
      eq(find(root, `cultg:${page}:footer`).length, 1, `gallery ${page}@${width}: footer`);
      if (page !== 'navigation' && page !== 'controls' && page !== 'effects' && page !== 'color-picker') {
        let glowCount = 0;
        walk(root, item => { if (item.props?.shape === 'halo-glow') glowCount++; });
        ok(glowCount >= 2, `gallery ${page}@${width}: halo glow layers (${glowCount})`);
      }
      if (page === 'controls') {
        let conicCount = 0, angularCount = 0, gradientText = 0;
        walk(root, item => {
          if (item.props?.shape === 'rounded-conic-gradient') conicCount++;
          if (item.props?.shape === 'rounded-stroke-angular') angularCount++;
          if (item.props?.textGradient === true) gradientText++;
        });
        ok(conicCount >= 5, `gallery controls@${width}: conic background layers (${conicCount})`);
        ok(angularCount >= 3, `gallery controls@${width}: angular beam layers (${angularCount})`);
        ok(gradientText >= 4, `gallery controls@${width}: gradient headings (${gradientText})`);
      }
      if (page === 'effects') {
        let metalCount = 0, gridCount = 0, animatedText = 0, concaveCount = 0, phaseLoops = 0;
        walk(root, item => {
          if (item.props?.shape === 'metal-fx') metalCount++;
          if (item.props?.shape === 'grid-beam') gridCount++;
          if (item.props?.dataSlot === 'text-animate') animatedText++;
          const corners = item.props?.corners;
          if (corners && Object.values(corners).some(corner => corner?.kind === 'concave')) concaveCount++;
          const loop = item.props?.animation?.loop;
          if (Array.isArray(loop) && loop.some(track => track.property === 'phase')) phaseLoops++;
        });
        ok(metalCount >= 8, `gallery effects@${width}: metal rings (${metalCount})`);
        ok(gridCount >= 2, `gallery effects@${width}: grid beams (${gridCount})`);
        eq(animatedText, 8, `gallery effects@${width}: eight text animations`);
        ok(concaveCount >= 4, `gallery effects@${width}: concave corners (${concaveCount})`);
        ok(phaseLoops >= 8, `gallery effects@${width}: shared phase loops (${phaseLoops})`);
      }
    }
  }
  const selectionState = renderCultGallery({
    cultSwitchOn: false, cultSegment: 'month', cultToggle: 'grid',
  }, 1440, 'selection')[0];
  validateTree(selectionState, 'gallery-selection-state');
  eq(find(selectionState, 'cultg:switch:notify:track')[0].props.emphasized, false,
    'gallery switch off state');
  eq(find(selectionState, 'cultg:switch:notify:track')[0].props.progress, 0,
    'gallery switch off progress');
  eq(find(selectionState, 'cultg:switch:notify:thumb')[0].style.left, 5,
    'gallery switch thumb unchecked');
  eq(find(selectionState, 'cultg:segmented:period:item:month')[0].props.stateValues.selected, true,
    'gallery segmented state');
  const segSlot = (360 - 12) / 3;
  eq(find(selectionState, 'cultg:segmented:period:thumb')[0].style.left, 6 + 2 * segSlot,
    'gallery segmented thumb moves');
  eq(find(selectionState, 'cultg:toggle:view:item:grid')[0].props.stateValues.selected, true,
    'gallery toggle group state');
  eq(find(selectionState, 'cultg:switch:default:label')[0].props.text, 'Notifications off',
    'gallery switch caption state');
  const displayState = renderCultGallery({ cultBadgeCount: 10 }, 1440, 'display')[0];
  eq(find(displayState, 'cultg:badge:count:label')[0].props.text, '10', 'gallery badge count state');
  const searchState = renderCultGallery({
    cultSearchValue: 'Frosted dropdowns', cultSearchLoading: true, cultSearchTranslucent: true,
    cultSearchFocused: true,
  }, 1440, 'search')[0];
  validateTree(searchState, 'gallery-search-state');
  eq(child(searchState, 'cultg:search:field:value').props.text, 'Searching:',
    'gallery search loading copy');
  eq(find(searchState, 'cultg:search:field:loading').length, 1, 'gallery search loading slot');
  eq(find(searchState, 'cultg:search:field:frost').length, 1, 'gallery search frosted shell');
  eq(textOf(child(find(searchState, 'cultg:btn:search-fill')[0], 'cultg:btn:search-fill:label')),
    'Solid fill', 'gallery search fill toggle label');
  eq(find(searchState, 'cultg:btn:search-clear')[0].props.disabled, false,
    'gallery search clear enabled while loading');
  const dropState = renderCultGallery({ cultDropSuccess: true, cultDropDragging: true }, 1440, 'dropzone')[0];
  validateTree(dropState, 'gallery-dropzone-state');
  eq(find(dropState, 'cultg:dropzone:files').length, 1, 'gallery dropzone success files');
  eq(child(find(dropState, 'cultg:dropzone')[0], 'cultg:dropzone:success-label').props.text,
    'Upload complete', 'gallery dropzone success label');
  eq(textOf(child(find(dropState, 'cultg:btn:drop-drag')[0], 'cultg:btn:drop-drag:label')),
    'Stop dragging', 'gallery dropzone drag toggle label');
  const overlayState = renderCultGallery({
    cultNoticeVisible: false, cultNoticeSample: 2, cultNoticeSlideFrom: 'top',
  }, 1440, 'overlays')[0];
  validateTree(overlayState, 'gallery-overlays-dismissed');
  eq(find(overlayState, 'cultg:notice:wrap').length, 1, 'gallery notice wrapper stays');
  eq(find(overlayState, 'cultg:notice:primary').length, 0, 'gallery dismissed notice removed');
  eq(textOf(find(overlayState, 'cultg:btn:notice-slide:label')[0]), 'Slide from: top',
    'gallery slide direction label');
  eq(child(find(overlayState, 'cultg:btn:toast-success')[0], 'cultg:btn:toast-success:glow').props.rim,
    'success', 'gallery toast success button rim');
  eq(child(find(overlayState, 'cultg:btn:toast-error')[0], 'cultg:btn:toast-error:glow').props.rim,
    'destructive', 'gallery toast error button rim');
  const overlaySample = renderCultGallery({
    cultNoticeSample: 2, cultNoticeSlideFrom: 'bottom',
  }, 1440, 'overlays')[0];
  eq(child(overlaySample, 'cultg:notice:primary:title').props.text, 'Connection lost',
    'gallery notice alert sample');
  eq(child(overlaySample, 'cultg:notice:primary:shell:glow').props.rim, 'destructive',
    'gallery alert sample rim');
  const navState = renderCultGallery({ cultTab: 'settings' }, 1440, 'navigation')[0];
  validateTree(navState, 'gallery-navigation-state');
  eq(find(navState, 'cultg:tabs:main:item:settings')[0].props.stateValues.selected, true,
    'gallery tab selected state');
  const tabSlot = 8 * 7.7 + 24;
  eq(find(navState, 'cultg:tabs:main:indicator')[0].style.left, 2 * (tabSlot + 24),
    'gallery underline indicator x');
  const galleryPillSlot = 8 * 7.7 + 32;
  eq(find(navState, 'cultg:tabs:pill:indicator')[0].style.left, 5 + 2 * galleryPillSlot,
    'gallery pill indicator x');

  console.log(`Cult halo kit: ${checks} checks (${globalThis.__combatant_ui_validation ? 'strict' : 'release'})`);
} finally {
  stage.dispose();
}
