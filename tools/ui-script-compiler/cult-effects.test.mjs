/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import { stageUiOverlay } from './stage-ui-overlay.mjs';

const stage = stageUiOverlay('combatant-cult-effects-');
globalThis.__combatant_ui_contract = stage.contract;
globalThis.__combatant_ui_validation = process.argv.includes('--strict');
let checks = 0;
const ok = (condition, message) => { assert.ok(condition, message); checks++; };
const eq = (actual, expected, message) => { assert.equal(actual, expected, message); checks++; };
const near = (actual, expected, message) => {
  assert.ok(Math.abs(actual - expected) < 1e-5, `${message}: ${actual} != ${expected}`);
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
function phaseLoop(node, label) {
  ok(node.props.animation?.loop?.[0], `${label}: animation loop`);
  eq(node.props.animation.loop.length, 1, `${label}: one loop track`);
  const track = node.props.animation.loop[0];
  eq(track.property, 'phase', `${label}: phase loop property`);
  eq(track.iterations, 'infinite', `${label}: infinite loop`);
  eq(track.easing, 'LINEAR', `${label}: linear phase`);
  eq(track.durationMs, 6000 * 17710, `${label}: seamless period ms`);
  eq(track.to, 17710, `${label}: seamless period cycles`);
  return track;
}

try {
  const { ui } = await import(new URL('ui.js', stage.api));
  globalThis.ui = ui;
  const base = await import(new URL('kits/common/base.js', stage.api));
  const abstract = await import(new URL('kits/common/abstract.js', stage.api));
  const cult = await import(new URL('kits/common/cult.js', stage.api));
  const {
    CultFoundation, cultKit, CultMetalButton, CultMetalIconButton, CultCutoutCard, CultCompactCard,
    CultGridBeam, CultTextAnimate, CultHaloButton, CultHaloCard, CultCopyButton,
    CultBorderBeamButton, CultBorderBeamCard,
  } = cult;

  ok(CultMetalButton.prototype instanceof abstract.AbstractActionComponent, 'metal button extends action');
  ok(CultMetalIconButton.prototype instanceof CultMetalButton, 'metal icon extends metal button');
  ok(CultCutoutCard.prototype instanceof abstract.AbstractSurfaceComponent, 'cutout card extends surface');
  ok(CultCompactCard.prototype instanceof abstract.AbstractSurfaceComponent, 'compact card extends surface');
  ok(CultGridBeam.prototype instanceof abstract.AbstractSurfaceComponent, 'grid beam extends surface');
  ok(CultTextAnimate.prototype instanceof abstract.AbstractSurfaceComponent, 'text animate extends surface');
  eq(Object.keys(cultKit).length, 31, 'thirty-one Cult kit elements');
  for (const [name, value] of [
    ['MetalButton', CultMetalButton], ['MetalIconButton', CultMetalIconButton],
    ['CutoutCard', CultCutoutCard], ['CompactCard', CultCompactCard], ['GridBeam', CultGridBeam],
    ['TextAnimate', CultTextAnimate],
  ]) eq(cultKit[name], value, `cultKit ${name}`);

  // MetalButton.
  const metal = CultMetalButton.render({ key: 'metal', label: 'Continue', onClick: 'go', phase: 0.4 });
  validateTree(metal, 'metal');
  eq(metal.type, 'button', 'metal root button');
  eq(metal.style.minHeight, 36, 'metal default height');
  eq(metal.style.borderRadius, 999, 'metal pill radius');
  eq(metal.style.cursor, 'pointer', 'metal cursor');
  eq(metal.events.click, 'go', 'metal click');
  eq(metal.props.role, 'button', 'metal role');
  eq(metal.props.ariaLabel, 'Continue', 'metal aria label');
  eq(metal.props.scaleTo, 0.97, 'metal press scale');
  eq(metal.props.scaleSignal, 'press', 'metal press signal');
  eq(metal.props.dataSlot, 'metal-button', 'metal data slot');
  eq(metal.props.stateMotions.press.durationMs, 150, 'metal press motion');
  eq(child(metal, 'metal:fill').props.fill, '#FFF2F2F2', 'metal default fill');
  eq(child(metal, 'metal:hover').props.opacityReactive.terms.hover, 1, 'metal hover overlay');
  eq(child(metal, 'metal:edge').props.stroke, '#12FFFFFF', 'metal stable edge stroke');
  eq(child(metal, 'metal:focus').props.strokeReactive.alphaTerms.focusVisible, 0.65, 'metal focus ring');
  const ring = child(metal, 'metal:ring');
  eq(ring.props.shape, 'metal-fx', 'metal native ring shape');
  eq(ring.props.radius, 999, 'metal ring radius');
  eq(ring.props.metalVariant, 'button', 'metal ring variant');
  eq(ring.props.preset, 'chromatic', 'metal default preset');
  eq(ring.props.theme, 'dark', 'metal auto theme resolves dark');
  eq(ring.props.strength, 0.9, 'metal default strength');
  eq(ring.props.paused, false, 'metal running');
  eq(ring.props.disableGlow, false, 'metal glow flag');
  eq(ring.props.reducedMotion, false, 'metal reduced flag');
  eq(ring.props.phase, 0.4, 'metal authored phase');
  eq(ring.props.fill, '#FFFFFFFF', 'metal ring color multiplier');
  phaseLoop(ring, 'metal ring');
  const metalLabel = child(metal, 'metal:label');
  eq(metalLabel.props.text, 'Continue', 'metal label text');
  eq(metalLabel.style.fontSize, 14, 'metal label 14px');
  eq(metalLabel.style.fontWeight, 500, 'metal label medium');
  eq(metalLabel.style.color, '#FF171717', 'metal default text');
  eq(child(metal, 'metal:content').style.paddingLeft, 16, 'metal default px');
  eq(child(metal, 'metal:content').style.paddingTop, 8, 'metal default py');
  eq(child(metal, 'metal:content').style.gap, 8, 'metal content gap');

  const metalOutline = CultMetalButton.render({
    key: 'metal-outline', variant: 'outline', size: 'sm', preset: 'silver', theme: 'light',
    strength: 0.5, ringCssPx: 1.5, shaderScale: 2, scale: 1.2, borderRadius: 12,
    paused: true, disableGlow: true, leadingIcon: 'check', trailingIcon: 'chevron-right',
    onClick: 'ignored', disabled: true,
  });
  validateTree(metalOutline, 'metal-outline');
  eq(metalOutline.style.minHeight, 32, 'metal sm height');
  eq(metalOutline.style.borderRadius, 12, 'metal explicit radius');
  eq(metalOutline.style.opacity, 0.5, 'metal disabled opacity');
  eq(metalOutline.events.click, undefined, 'metal disabled click withheld');
  eq(metalOutline.props.ariaDisabled, true, 'metal aria disabled');
  eq(child(metalOutline, 'metal-outline:fill').props.fill,
    base.withOpacity(CultFoundation.dark.surface, 0.55), 'metal outline fill');
  eq(child(metalOutline, 'metal-outline:label').style.fontSize, 12, 'metal sm text');
  eq(child(metalOutline, 'metal-outline:label').style.color, CultFoundation.dark.text, 'metal outline text');
  eq(child(metalOutline, 'metal-outline:leading').props.asset, 'check', 'metal leading icon');
  eq(child(metalOutline, 'metal-outline:trailing').props.asset, 'chevron-right', 'metal trailing icon');
  const outlineRing = child(metalOutline, 'metal-outline:ring');
  eq(outlineRing.props.preset, 'silver', 'metal silver preset');
  eq(outlineRing.props.theme, 'light', 'metal light theme');
  eq(outlineRing.props.strength, 0.5, 'metal explicit strength');
  eq(outlineRing.props.ringCssPx, 1.5, 'metal ring override');
  eq(outlineRing.props.shaderScale, 2, 'metal shader scale');
  eq(outlineRing.props.metalScale, 1.2, 'metal scale');
  eq(outlineRing.props.paused, true, 'metal paused flag');
  eq(outlineRing.props.disableGlow, true, 'metal disable glow');
  eq(outlineRing.props.phase, 0, 'metal paused holds phase');
  eq(outlineRing.props.animation, undefined, 'metal paused has no loop');

  const metalDestructive = CultMetalButton.render({ key: 'metal-dest', variant: 'destructive', size: 'lg',
    label: 'Delete', preset: 'gold', onClick: 'del' });
  eq(metalDestructive.style.minHeight, 40, 'metal lg height');
  eq(child(metalDestructive, 'metal-dest:fill').props.fill,
    base.withOpacity(CultFoundation.dark.danger, 0.18), 'metal destructive fill');
  eq(child(metalDestructive, 'metal-dest:label').style.color, CultFoundation.dark.danger,
    'metal destructive text');
  eq(child(metalDestructive, 'metal-dest:label').style.fontSize, 16, 'metal lg text');
  eq(child(metalDestructive, 'metal-dest:ring').props.preset, 'gold', 'metal gold preset');
  const metalSecondary = CultMetalButton.render({ key: 'metal-sec', variant: 'secondary' });
  eq(child(metalSecondary, 'metal-sec:fill').props.fill, CultFoundation.dark.raised, 'metal secondary fill');
  const metalGhost = CultMetalButton.render({ key: 'metal-ghost', variant: 'ghost' });
  eq(child(metalGhost, 'metal-ghost:fill').props.fill, '#00000000', 'metal ghost fill');
  const metalLink = CultMetalButton.render({ key: 'metal-link', variant: 'link' });
  eq(child(metalLink, 'metal-link:hover').props.opacityReactive.terms.hover, 1, 'metal link keeps hover node');
  const metalReduced = CultMetalButton.render({ key: 'metal-red', reducedMotion: true, phase: 0.6 });
  eq(child(metalReduced, 'metal-red:ring').props.reducedMotion, true, 'metal reduced motion');
  eq(child(metalReduced, 'metal-red:ring').props.phase, 0, 'metal reduced holds phase');
  eq(child(metalReduced, 'metal-red:ring').props.animation, undefined, 'metal reduced no animation');
  eq(metalReduced.props.scaleTo, 1, 'metal reduced press scale off');
  const metalClamp = CultMetalButton.render({ key: 'metal-clamp', strength: 2.5 });
  eq(child(metalClamp, 'metal-clamp:ring').props.strength, 1, 'metal strength clamps to 1');
  bad(() => CultMetalButton.render({ key: 'bad', preset: 'copper' }), RangeError, 'metal bad preset');
  bad(() => CultMetalButton.render({ key: 'bad', variant: 'outlined' }), RangeError, 'metal bad variant');
  bad(() => CultMetalButton.render({ key: 'bad', metalVariant: 'square' }), RangeError, 'metal bad metalVariant');
  bad(() => CultMetalButton.render({ key: 'bad', theme: 'sepia' }), RangeError, 'metal bad theme');
  bad(() => CultMetalButton.render({ key: 'bad', size: 'xl' }), RangeError, 'metal bad size');
  bad(() => CultMetalButton.render({ key: 'bad', strength: -0.1 }), TypeError, 'metal negative strength');
  bad(() => CultMetalButton.render({ key: 'bad', paused: 'yes' }), TypeError, 'metal bad paused');
  bad(() => CultMetalButton.render({ key: 'bad', ringCssPx: 0.1 }), TypeError, 'metal bad ring');
  bad(() => CultMetalButton.render({ key: 'bad', onClick: 42 }), TypeError, 'metal bad click');

  const metalIcon = CultMetalIconButton.render({ key: 'metal-icon', icon: 'palette', variant: 'outline',
    onClick: 'icon' });
  validateTree(metalIcon, 'metal-icon');
  eq(metalIcon.style.width, 32, 'metal icon width');
  eq(metalIcon.style.height, 32, 'metal icon height');
  eq(metalIcon.style.minHeight, 32, 'metal icon min height');
  eq(metalIcon.events.click, 'icon', 'metal icon click');
  eq(child(metalIcon, 'metal-icon:ring').props.metalVariant, 'circle', 'metal icon circle variant');
  eq(child(metalIcon, 'metal-icon:leading').props.asset, 'palette', 'metal icon asset');
  eq(find(metalIcon, 'metal-icon:label').length, 0, 'metal icon omits label');
  eq(metalIcon.props.ariaLabel, 'Button', 'metal icon default aria label');

  // CutoutCard.
  const cutout = CultCutoutCard.render({
    key: 'cutout', width: 420, title: 'Alpine Adventures',
    description: 'Discover breathtaking mountain landscapes and experience the serenity of nature.',
    footer: 'Sarah Chen', footerMeta: '5 min read', insetLabel: 'Featured', pin: 'New',
    actionLabel: 'Read More', onClick: 'read',
  });
  validateTree(cutout, 'cutout');
  eq(cutout.type, 'panel', 'cutout root panel');
  eq(cutout.style.width, 420, 'cutout width');
  eq(cutout.style.borderRadius, 28, 'cutout radius');
  eq(cutout.style.overflow, 'hidden', 'cutout overflow');
  eq(cutout.style.layer, true, 'cutout layer');
  eq(cutout.style.layerClip, 'rounded', 'cutout layer clip');
  eq(cutout.props.role, 'group', 'cutout role');
  eq(cutout.props.ariaLabel, 'Alpine Adventures', 'cutout aria label');
  eq(cutout.props.dataSlot, 'cutout-card', 'cutout data slot');
  eq(cutout.props.runtimeOpacity, 0, 'cutout mount fade initial');
  eq(cutout.props.animation.mount[0].durationMs, 360, 'cutout mount fade duration');
  eq(cutout.props.stateMotions.hover.durationMs, 240, 'cutout hover motion duration');
  eq(cutout.props.stateMotions.hover.easing, 'ease-out-cubic', 'cutout hover easing');
  const media = child(cutout, 'cutout:media');
  eq(media.style.height, 288, 'cutout media height');
  eq(media.style.overflow, 'hidden', 'cutout media clipping');
  const mediaContent = child(cutout, 'cutout:media:content');
  eq(mediaContent.props.scaleTo, 1.05, 'cutout image hover scale target');
  eq(mediaContent.props.scaleSignal, 'hover', 'cutout image hover signal');
  eq(mediaContent.props.stateSource, 'parent', 'cutout image hover follows card');
  eq(mediaContent.style.scale, 1, 'cutout image base scale');
  ok(child(cutout, 'cutout:media:art'), 'default mountain media art');
  const sky = child(cutout, 'cutout:media:sky');
  eq(sky.props.corners.tl.kind, 'rounded', 'media sky top-left rounded');
  eq(sky.props.corners.tr.radius, 28, 'media sky top-right radius');
  eq(sky.props.corners.br.kind, 'square', 'media sky bottom-right square');
  eq(sky.props.angle, 90, 'media sky gradient angle');
  const farRidge = child(cutout, 'cutout:media:ridge:far');
  eq(farRidge.type, 'path', 'media ridge path');
  eq(farRidge.props.area, true, 'media ridge area fill');
  eq(farRidge.props.normalized, true, 'media ridge normalized coordinates');
  eq(farRidge.props.points.length, 24, 'media ridge points');
  eq(farRidge.props.fill, '#FF3E6575', 'media ridge color');
  eq(child(cutout, 'cutout:overlay').props.endColor,
    base.withOpacity(CultFoundation.dark.background, 0.5), 'cutout overlay gradient');
  const insetBg = child(cutout, 'cutout:inset:bg');
  eq(insetBg.props.corners.tl.kind, 'square', 'inset plate square top-left');
  eq(insetBg.props.corners.tr.kind, 'rounded', 'inset rounded top-right');
  eq(insetBg.props.corners.tr.radius, 20, 'inset top-right radius');
  const insetCorner = child(cutout, 'cutout:inset:corner:tl');
  eq(insetCorner.props.corners.tr.kind, 'concave', 'inset concave fillet');
  eq(insetCorner.props.corners.tr.radius, 32, 'inset concave radius');
  eq(insetCorner.style.left, -1, 'inset top-left corner x');
  eq(insetCorner.style.top, -31, 'inset top-left corner y');
  eq(insetCorner.style.width, 32, 'inset corner size');
  eq(child(cutout, 'cutout:inset:corner:br').style.right, -31, 'inset bottom-right corner x');
  eq(child(cutout, 'cutout:inset:corner:br').style.bottom, -1, 'inset bottom-right corner y');
  eq(child(cutout, 'cutout:inset:body').style.paddingLeft, 20, 'inset body px');
  eq(child(cutout, 'cutout:inset:body').style.paddingTop, 12, 'inset body py');
  eq(child(cutout, 'cutout:inset:label').props.text, 'FEATURED', 'inset label uppercase');
  eq(child(cutout, 'cutout:inset:label').style.fontSize, 11, 'inset label 11px');
  const pinBg = child(cutout, 'cutout:pin:bg');
  eq(pinBg.props.corners.tl.kind, 'square', 'pin plate square top-left');
  eq(pinBg.props.corners.bl.kind, 'rounded', 'pin bottom-left rounded');
  eq(pinBg.props.corners.bl.radius, 16, 'pin bottom-left radius');
  const pinCorner = child(cutout, 'cutout:pin:corner:l');
  eq(pinCorner.props.corners.bl.kind, 'concave', 'pin left concave fillet');
  eq(pinCorner.props.corners.bl.radius, 24, 'pin concave radius');
  eq(pinCorner.style.left, -23, 'pin left corner x');
  eq(pinCorner.style.top, 0, 'pin left corner y');
  eq(child(cutout, 'cutout:pin:corner:r').style.right, 0, 'pin right corner x');
  eq(child(cutout, 'cutout:pin:corner:r').style.bottom, -23, 'pin right corner y');
  eq(child(cutout, 'cutout:pin:body').style.paddingLeft, 16, 'pin body px');
  eq(child(cutout, 'cutout:pin:body').style.paddingTop, 8, 'pin body py');
  eq(child(cutout, 'cutout:pin:label').props.text, 'New', 'pin label');
  const cutoutTitle = child(cutout, 'cutout:title');
  eq(cutoutTitle.props.text, 'Alpine Adventures', 'cutout title');
  eq(cutoutTitle.style.fontSize, 20, 'cutout title size');
  eq(cutoutTitle.props.runtimeOpacity, 0, 'cutout title stagger hidden');
  eq(cutoutTitle.props.paintTranslateY, 12, 'cutout title stagger offset');
  eq(cutoutTitle.props.animation.mount[0].durationMs, 200, 'cutout title opacity duration');
  eq(cutoutTitle.props.animation.mount[0].delayMs, 60, 'cutout title delay');
  eq(cutoutTitle.props.animation.mount[1].kind, 'spring', 'cutout title spring');
  eq(cutoutTitle.props.animation.mount[1].delayMs, 60, 'cutout title spring delay');
  ok(cutoutTitle.props.animation.mount[1].stiffness > 0, 'cutout title spring stiffness');
  ok(cutoutTitle.props.animation.mount[1].damping > 0, 'cutout title spring damping');
  const cutoutDescription = child(cutout, 'cutout:description');
  eq(cutoutDescription.props.animation.mount[0].delayMs, 115, 'cutout description stagger delay');
  eq(cutoutDescription.style.color, CultFoundation.dark.muted, 'cutout description muted');
  eq(child(cutout, 'cutout:footer:0').props.text, 'Sarah Chen', 'cutout footer');
  eq(child(cutout, 'cutout:footer:meta').props.text, '5 min read', 'cutout footer meta');
  eq(child(cutout, 'cutout:footer').style.justifyContent, 'between', 'cutout footer between');
  const footerWrap = child(cutout, 'cutout:footer-wrap');
  eq(footerWrap.props.animation.mount[0].delayMs, 170, 'cutout footer stagger delay');
  eq(child(cutout, 'cutout:footer-rule').style.height, 1, 'cutout footer hairline');
  const actionRegion = child(cutout, 'cutout:action');
  eq(actionRegion.style.right, 20, 'cutout action right');
  eq(actionRegion.style.bottom, 20, 'cutout action bottom');
  eq(actionRegion.style.translateY, 8, 'cutout action starts below');
  eq(actionRegion.props.translateYTo, -8, 'cutout action rises on hover');
  eq(actionRegion.props.translateYSignal, 'hover', 'cutout action reveal signal');
  eq(actionRegion.props.opacityReactive.base, 0, 'cutout action hidden at rest');
  eq(actionRegion.props.opacityReactive.terms.hover, 1, 'cutout action reveals on hover');
  eq(child(cutout, 'cutout:content').style.paddingBottom, 24, 'cutout footer layout keeps source padding');
  eq(child(cutout, 'cutout:footer').style.paddingRight, 132, 'cutout footer reserves action column');
  const actionButton = child(cutout, 'cutout:action:button');
  eq(actionButton.props.scaleTo, 0.97, 'cutout action press scale');
  eq(actionButton.events.click, 'read', 'cutout action click');
  eq(child(cutout, 'cutout:action:body').style.paddingLeft, 16, 'cutout action body px');
  eq(child(cutout, 'cutout:action:body').style.paddingTop, 8, 'cutout action body py');
  eq(child(cutout, 'cutout:action:label').props.text, 'Read More', 'cutout action label');
  eq(child(cutout, 'cutout:action:bg').props.fill, CultFoundation.dark.text, 'cutout action fill');
  const cutoutPlain = CultCutoutCard.render({ key: 'cutout-plain', title: 'No action', footer: 'Meta' });
  eq(child(cutoutPlain, 'cutout-plain:content').style.paddingBottom, 24, 'cutout content default padding');
  eq(child(cutoutPlain, 'cutout-plain:footer').style.paddingRight, undefined, 'no action footer keeps full width');
  const cutoutNoFooter = CultCutoutCard.render({ key: 'cutout-no-footer', title: 'No footer', actionLabel: 'Go' });
  eq(child(cutoutNoFooter, 'cutout-no-footer:content').style.paddingBottom, 68,
    'cutout footerless action reserves bottom strip');

  const cutoutHovered = CultCutoutCard.render({ key: 'cutout-hover', hovered: true, title: 'Hovered',
    actionLabel: 'Open', revealOnHover: false });
  eq(child(cutoutHovered, 'cutout-hover:media:content').style.scale, 1.05, 'controlled hover scales media');
  eq(child(cutoutHovered, 'cutout-hover:action').style.translateY, 0, 'controlled hover action position');
  eq(child(cutoutHovered, 'cutout-hover:action').props.opacityReactive.base, 1, 'always visible action');
  eq(child(cutoutHovered, 'cutout-hover:action').props.opacityReactive.terms.hover, undefined,
    'always visible action has no hover term');
  const cutoutReduced = CultCutoutCard.render({ key: 'cutout-red', reducedMotion: true, title: 'Static',
    description: 'No motion' });
  eq(cutoutReduced.props.animation, undefined, 'cutout reduced no mount fade');
  eq(cutoutReduced.props.stateMotions.hover.durationMs, 0, 'cutout reduced hover snap');
  eq(child(cutoutReduced, 'cutout-red:title').props.animation, undefined, 'cutout reduced no title animation');
  eq(child(cutoutReduced, 'cutout-red:description').props.animation, undefined,
    'cutout reduced no description animation');
  const customMedia = ui.shape({ key: 'custom-media', shape: 'rounded',
    style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }) });
  const cutoutSlots = CultCutoutCard.render({ key: 'cutout-slots', media: customMedia, overlay: false,
    children: ui.text({ key: 'cutout-slots:extra', text: 'Extra slot' }), footer: ['A', 'B'] });
  ok(child(cutoutSlots, 'custom-media'), 'cutout media slot');
  eq(find(cutoutSlots, 'cutout-slots:media:art').length, 0, 'custom media replaces default art');
  eq(find(cutoutSlots, 'cutout-slots:overlay').length, 0, 'cutout overlay optional');
  ok(child(cutoutSlots, 'cutout-slots:extra'), 'cutout children slot');
  eq(child(cutoutSlots, 'cutout-slots:footer:1').props.text, 'B', 'cutout footer array');
  eq(find(cutoutSlots, 'cutout-slots:action').length, 0, 'cutout action omitted without props');
  const cutoutFill = CultCutoutCard.render({ key: 'cutout-fill', width: 'fill', shadow: false });
  eq(cutoutFill.style.width, 'fill', 'cutout fill width');
  eq(cutoutFill.style.shadowColor, undefined, 'cutout shadow disabled');
  bad(() => CultCutoutCard.render({ key: 'bad', radius: -1 }), TypeError, 'cutout bad radius');
  bad(() => CultCutoutCard.render({ key: 'bad', reducedMotion: 1 }), TypeError, 'cutout bad reduced motion');


  // CompactCard.
  const compact = CultCompactCard.render({
    key: 'compact', title: 'Misty Ridge', meta: 'Landscape', tag: 'Neutral', onClick: 'pick',
  });
  validateTree(compact, 'compact');
  eq(compact.type, 'button', 'compact root button');
  eq(compact.style.width, 164, 'compact default width');
  eq(compact.style.borderRadius, 16, 'compact default radius');
  eq(compact.style.layer, true, 'compact layer');
  eq(compact.style.layerClip, 'rounded', 'compact layer clip');
  eq(compact.style.cursor, 'pointer', 'compact clickable cursor');
  eq(compact.events.click, 'pick', 'compact click action');
  eq(compact.props.role, 'button', 'compact role');
  eq(compact.props.ariaLabel, 'Misty Ridge', 'compact aria label');
  eq(compact.props.dataSlot, 'compact-card', 'compact data slot');
  eq(compact.props.dataState, 'idle', 'compact idle state');
  eq(compact.props.stateValues.disabled, false, 'compact enabled state');
  eq(compact.props.stateValues.selected, false, 'compact unselected state');
  eq(compact.props.scaleTo, undefined, 'compact omits press scale');
  eq(compact.props.scaleSignal, undefined, 'compact omits press signal');
  eq(compact.props.stateMotions.hover.durationMs, 160, 'compact hover motion');
  eq(child(compact, 'compact:media').style.height, 92, 'compact default media height');
  const compactMediaContent = child(compact, 'compact:media:content');
  eq(compactMediaContent.style.scale, 1, 'compact media rest scale');
  eq(compactMediaContent.props.scaleTo, 1.04, 'compact media hover scale');
  eq(compactMediaContent.props.scaleSignal, 'hover', 'compact media hover signal');
  eq(compactMediaContent.props.stateSource, 'parent', 'compact media follows card');
  ok(child(compact, 'compact:media:art'), 'compact default neutral art');
  eq(child(compact, 'compact:media:sky').props.startColor, '#FF2F6072', 'compact art sky start');
  eq(child(compact, 'compact:media:sky').props.endColor, '#FF14283C', 'compact art sky end');
  eq(child(compact, 'compact:media:sun').props.shape, 'circle', 'compact art sun');
  eq(child(compact, 'compact:media:ridge:far').props.area, true, 'compact ridge area');
  eq(child(compact, 'compact:media:ridge:far').props.points.length, 24, 'compact ridge points');
  eq(child(compact, 'compact:tag:bg').props.corners.tr.kind, 'rounded', 'compact tag top-right rounded');
  eq(child(compact, 'compact:tag:bg').props.corners.tr.radius, 10, 'compact tag plate radius');
  const compactTagTl = child(compact, 'compact:tag:corner:tl');
  eq(compactTagTl.props.corners.tr.kind, 'concave', 'compact tag concave fillet');
  eq(compactTagTl.props.corners.tr.radius, 14, 'compact tag concave radius');
  eq(compactTagTl.style.left, -1, 'compact tag fillet x');
  eq(compactTagTl.style.top, -13, 'compact tag fillet y');
  eq(compactTagTl.style.width, 14, 'compact tag fillet width');
  eq(compactTagTl.style.height, 14, 'compact tag fillet height');
  eq(child(compact, 'compact:tag:corner:br').style.right, -13, 'compact tag br x');
  eq(child(compact, 'compact:tag:corner:br').style.bottom, -1, 'compact tag br y');
  eq(child(compact, 'compact:tag:body').style.paddingLeft, 10, 'compact tag px');
  eq(child(compact, 'compact:tag:body').style.paddingTop, 5, 'compact tag py');
  eq(child(compact, 'compact:tag:label').props.text, 'Neutral', 'compact tag text');
  eq(child(compact, 'compact:tag:label').style.fontSize, 10, 'compact tag font size');
  eq(child(compact, 'compact:content').style.paddingLeft, 12, 'compact content px');
  eq(child(compact, 'compact:content').style.paddingTop, 10, 'compact content pt');
  eq(child(compact, 'compact:content').style.paddingBottom, 12, 'compact content pb');
  eq(child(compact, 'compact:content').style.gap, 3, 'compact content gap');
  eq(child(compact, 'compact:title').props.text, 'Misty Ridge', 'compact title');
  eq(child(compact, 'compact:title').style.fontSize, 14, 'compact title size');
  eq(child(compact, 'compact:title').style.lineHeight, 18, 'compact title line height');
  eq(child(compact, 'compact:title').style.fontWeight, 600, 'compact title weight');
  eq(child(compact, 'compact:title').style.whiteSpace, 'nowrap', 'compact title single line');
  eq(child(compact, 'compact:meta').props.text, 'Landscape', 'compact meta');
  eq(child(compact, 'compact:meta').style.fontSize, 11, 'compact meta size');
  eq(child(compact, 'compact:meta').style.color, CultFoundation.dark.muted, 'compact meta muted');
  eq(child(compact, 'compact:bg').props.fill, CultFoundation.dark.surface, 'compact surface fill');
  eq(child(compact, 'compact:bg').props.radius, 16, 'compact bg radius');
  eq(child(compact, 'compact:selected-ring').props.opacityReactive.base, 0, 'compact selection ring hidden');
  eq(child(compact, 'compact:selected-ring').props.opacityReactive.terms.selected, 1,
    'compact selection ring selected signal');
  eq(find(compact, 'compact:check').length, 0, 'compact unselected omits check');
  eq(child(compact, 'compact:hover').props.fillReactive.alphaTerms.hover, 0.07, 'compact hover overlay');

  const compactSelected = CultCompactCard.render({
    key: 'compact-selected', title: 'Quiet Coast', meta: 'Selected', selected: true, tag: 'Pick',
  });
  eq(compactSelected.props.dataState, 'selected', 'compact selected state');
  eq(compactSelected.props.stateValues.selected, true, 'compact selected flag');
  eq(child(compactSelected, 'compact-selected:bg').props.fill, CultFoundation.dark.raised,
    'compact selected raised fill');
  ok(child(compactSelected, 'compact-selected:check'), 'compact selected check badge');
  eq(child(compactSelected, 'compact-selected:check:icon').props.asset, 'check', 'compact check icon');
  eq(child(compactSelected, 'compact-selected:check:icon').props.tint, CultFoundation.dark.background,
    'compact check icon tint');
  eq(compactSelected.style.cursor, 'default', 'compact no action default cursor');
  eq(compactSelected.events.click, undefined, 'compact no action has no click');

  const compactHovered = CultCompactCard.render({ key: 'compact-hover', hovered: true, title: 'Hover' });
  eq(child(compactHovered, 'compact-hover:media:content').style.scale, 1.04, 'compact controlled hover scales');
  eq(compactHovered.props.dataState, 'hovered', 'compact hovered state');
  const compactDisabled = CultCompactCard.render({
    key: 'compact-disabled', title: 'Locked', disabled: true, onClick: 'ignored', selected: true,
  });
  eq(compactDisabled.style.opacity, 0.45, 'compact disabled opacity');
  eq(compactDisabled.props.disabled, true, 'compact disabled flag');
  eq(compactDisabled.props.ariaDisabled, true, 'compact disabled aria');
  eq(compactDisabled.props.dataState, 'disabled', 'compact disabled data state');
  eq(compactDisabled.events.click, undefined, 'compact disabled click withheld');
  const compactReduced = CultCompactCard.render({ key: 'compact-reduced', reducedMotion: true, title: 'Static' });
  eq(compactReduced.props.scaleTo, undefined, 'compact reduced omits press scale');
  eq(compactReduced.props.stateMotions.hover.durationMs, 0, 'compact reduced hover instant');
  const compactCustomMedia = ui.shape({ key: 'compact-custom-art', shape: 'rounded',
    style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }) });
  const compactCustom = CultCompactCard.render({
    key: 'compact-custom', media: compactCustomMedia, width: 140, mediaHeight: 64, radius: 10,
    shadow: false, children: ui.text({ key: 'compact-extra', text: 'Extra' }),
  });
  eq(compactCustom.style.width, 140, 'compact custom width');
  eq(compactCustom.style.shadowColor, undefined, 'compact shadow disabled');
  eq(child(compactCustom, 'compact-custom:media').style.height, 64, 'compact custom media height');
  eq(child(compactCustom, 'compact-custom:bg').props.radius, 10, 'compact custom radius');
  ok(child(compactCustom, 'compact-custom-art'), 'compact custom media slot');
  eq(find(compactCustom, 'compact-custom:media:art').length, 0, 'compact custom media replaces art');
  eq(find(compactCustom, 'compact-custom:tag').length, 0, 'compact tag optional');
  eq(find(compactCustom, 'compact-custom:meta').length, 0, 'compact meta optional');
  ok(child(compactCustom, 'compact-extra'), 'compact children slot');
  const compactFill = CultCompactCard.render({ key: 'compact-fill', width: 'fill', title: 'Fill' });
  eq(compactFill.style.width, 'fill', 'compact fill width');
  bad(() => CultCompactCard.render({ key: 'bad', onClick: 42 }), TypeError, 'compact bad click');
  bad(() => CultCompactCard.render({ key: 'bad', selected: 'yes' }), TypeError, 'compact bad selected');
  bad(() => CultCompactCard.render({ key: 'bad', disabled: 1 }), TypeError, 'compact bad disabled');
  bad(() => CultCompactCard.render({ key: 'bad', hovered: 'yes' }), TypeError, 'compact bad hovered');
  bad(() => CultCompactCard.render({ key: 'bad', radius: -1 }), TypeError, 'compact bad radius');
  bad(() => CultCompactCard.render({ key: 'bad', reducedMotion: 1 }), TypeError, 'compact bad reduced motion');
  // GridBeam.
  const grid = CultGridBeam.render({
    key: 'grid', width: 520, height: 220, rows: 3, cols: 4, colorVariant: 'ocean', theme: 'dark',
    active: true, breathe: true, duration: 3.4, strength: 0.8, borderRadius: 14, phase: 0.3,
    padding: 12, children: [ui.text({ key: 'grid:child', text: 'Content' })],
  });
  validateTree(grid, 'grid');
  eq(grid.type, 'panel', 'grid root panel');
  eq(grid.style.width, 520, 'grid width');
  eq(grid.style.height, 220, 'grid height');
  eq(grid.style.borderRadius, 14, 'grid radius');
  eq(grid.style.layer, true, 'grid layer');
  eq(grid.style.layerClip, 'rounded', 'grid layer clip');
  eq(grid.props.dataSlot, 'grid-beam', 'grid data slot');
  eq(grid.props.dataState, 'active', 'grid active state');
  eq(child(grid, 'grid:surface').props.fill, base.withOpacity(CultFoundation.dark.surface, 0.4),
    'grid surface fill');
  const beam = child(grid, 'grid:beam');
  eq(beam.props.shape, 'grid-beam', 'grid native beam shape');
  eq(beam.props.radius, 14, 'grid beam radius');
  eq(beam.props.rows, 3, 'grid rows');
  eq(beam.props.cols, 4, 'grid cols');
  eq(beam.props.colorVariant, 'ocean', 'grid color variant');
  eq(beam.props.theme, 'dark', 'grid theme');
  eq(beam.props.active, true, 'grid active');
  eq(beam.props.breathe, true, 'grid breathe');
  eq(beam.props.duration, 3.4, 'grid duration');
  eq(beam.props.strength, 0.8, 'grid strength');
  eq(beam.props.reducedMotion, false, 'grid reduced flag');
  eq(beam.props.phase, 0.3, 'grid authored phase');
  phaseLoop(beam, 'grid beam');
  eq(find(grid, 'grid:divider:rows').length, 0, 'grid omits static row dividers');
  eq(find(grid, 'grid:divider:cols').length, 0, 'grid omits static column dividers');
  eq(find(grid, 'grid:divider:h:0:line').length, 0, 'grid omits static horizontal strokes');
  eq(find(grid, 'grid:divider:v:0:line').length, 0, 'grid omits static vertical strokes');
  eq(child(grid, 'grid:content').style.paddingLeft, 12, 'grid content padding');
  ok(child(grid, 'grid:child'), 'grid children slot');
  const gridOff = CultGridBeam.render({ key: 'grid-off', rows: 1, cols: 99, active: false,
    strength: 3, colorVariant: 'mono', theme: 'light', reducedMotion: false, content: 'String content' });
  eq(gridOff.style.width, 'fill', 'grid default width fill');
  eq(gridOff.style.height, undefined, 'grid default height content-driven');
  eq(child(gridOff, 'grid-off:content').style.height, undefined, 'grid content auto height');
  eq(child(gridOff, 'grid-off:beam').props.rows, 2, 'grid rows clamp min');
  eq(child(gridOff, 'grid-off:beam').props.cols, 16, 'grid cols clamp max');
  eq(child(gridOff, 'grid-off:beam').props.strength, 1, 'grid strength clamp');
  eq(child(gridOff, 'grid-off:beam').props.active, false, 'grid inactive');
  eq(child(gridOff, 'grid-off:beam').props.phase, 0, 'grid inactive freezes phase');
  eq(child(gridOff, 'grid-off:beam').props.animation, undefined, 'grid inactive no loop');
  eq(child(gridOff, 'grid-off:content:text').props.text, 'String content', 'grid string content');
  eq(gridOff.props.dataState, 'paused', 'grid inactive data state');
  const gridReduced = CultGridBeam.render({ key: 'grid-red', reducedMotion: true });
  eq(child(gridReduced, 'grid-red:beam').props.reducedMotion, true, 'grid reduced flag');
  eq(child(gridReduced, 'grid-red:beam').props.animation, undefined, 'grid reduced no loop');
  bad(() => CultGridBeam.render({ key: 'bad', colorVariant: 'neon' }), RangeError, 'grid bad variant');
  bad(() => CultGridBeam.render({ key: 'bad', theme: 'sepia' }), RangeError, 'grid bad theme');
  bad(() => CultGridBeam.render({ key: 'bad', duration: 0 }), TypeError, 'grid bad duration');
  bad(() => CultGridBeam.render({ key: 'bad', strength: -1 }), TypeError, 'grid bad strength');
  bad(() => CultGridBeam.render({ key: 'bad', active: 'yes' }), TypeError, 'grid bad active');

  // TextAnimate.
  const typeSpecs = {
    fadeIn: { word: false, offset: 10, duration: 0, spring: true },
    fadeInUp: { word: false, offset: 20, duration: 500, delayBase: 200, stagger: 100 },
    popIn: { word: false, offset: null, scale: 1.1, delayBase: 200, stagger: 50 },
    shiftInUp: { word: false, offset: 28, duration: 800, delayBase: 200, stagger: 10 },
    rollIn: { word: true, offset: 7, duration: 650, wordDelay: 130, stagger: 25 },
    whipIn: { word: true, offset: 9.8, duration: 450, wordDelay: 130, stagger: 25 },
    whipInUp: { word: false, offset: 56, duration: 750, delayBase: 200, stagger: 10 },
    calmInUp: { word: false, offset: 56, duration: 750, delayBase: 200, stagger: 10 },
  };
  for (const type of Object.keys(typeSpecs)) {
    const spec = typeSpecs[type];
    const sample = CultTextAnimate.render({ key: `text-${type}`, text: 'Ab cd', type, size: 28, lineHeight: 28 });
    validateTree(sample, `text-${type}`);
    eq(sample.type, 'row', `text ${type} root row`);
    eq(sample.props.role, 'heading', `text ${type} heading role`);
    eq(sample.props.ariaLabel, 'Ab cd', `text ${type} aria label`);
    eq(sample.props.dataSlot, 'text-animate', `text ${type} data slot`);
    eq(sample.props.dataType, type, `text ${type} data type`);
    eq(sample.style.fontSize, undefined, `text ${type} root has no direct font size`);
    if (spec.word) {
      eq(sample.style.overflow, undefined, `text ${type} does not clip`);
      eq(sample.style.clip, undefined, `text ${type} no clip flag`);
      eq(sample.children.length, 2, `text ${type} two word rows`);
      const word = child(sample, `text-${type}:w:0`);
      eq(word.type, 'row', `text ${type} word row`);
      eq(word.children.length, 2, `text ${type} first word chars`);
      const first = child(sample, `text-${type}:w:0:c:0`);
      const second = child(sample, `text-${type}:w:0:c:1`);
      eq(first.props.text, 'A', `text ${type} char`);
      eq(first.props.runtimeOpacity, 0, `text ${type} char hidden`);
      near(first.props.paintTranslateY, spec.offset, `text ${type} char offset`);
      eq(first.props.animation.mount[0].durationMs, spec.duration, `text ${type} opacity duration`);
      eq(first.props.animation.mount[0].delayMs, 0, `text ${type} first delay`);
      eq(second.props.animation.mount[0].delayMs, spec.stagger, `text ${type} stagger`);
      eq(child(sample, `text-${type}:w:1:c:0`).props.animation.mount[0].delayMs,
        spec.wordDelay, `text ${type} word delay`);
      eq(first.props.animation.id, `text-${type}:${type}:w:0:c:0:0`, `text ${type} animation id`);
    } else {
      eq(sample.style.overflow, 'hidden', `text ${type} clips`);
      eq(sample.style.clip, true, `text ${type} clip flag`);
      eq(sample.children.length, 5, `text ${type} per-char nodes`);
      const first = child(sample, `text-${type}:c:0`);
      const second = child(sample, `text-${type}:c:1`);
      const space = child(sample, `text-${type}:c:2`);
      eq(first.props.text, 'A', `text ${type} first char`);
      eq(space.props.text, '\u00A0', `text ${type} space glyph`);
      if (spec.spring) {
        eq(first.props.animation.mount[0].kind, 'spring', `text ${type} opacity spring`);
        eq(first.props.animation.mount[1].kind, 'spring', `text ${type} translate spring`);
        eq(first.props.animation.mount[0].delayMs, 300, `text ${type} base delay 300`);
        eq(second.props.animation.mount[0].delayMs, 350, `text ${type} stagger 50`);
      } else if (type === 'popIn') {
        eq(first.props.runtimeOpacity, 0, `text ${type} hidden`);
        eq(first.props.paintScale, 0, `text ${type} scale hidden`);
        eq(first.props.animation.mount[0].delayMs, 200, `text ${type} child delay base`);
        eq(second.props.animation.mount[0].delayMs, 250, `text ${type} child stagger`);
        eq(first.props.animation.mount[1].kind, 'spring', `text ${type} scale spring`);
        eq(first.props.animation.mount[1].to, 1.1, `text ${type} scale target`);
        eq(sample.props.paintScale, 0, `text ${type} root scale hidden`);
        eq(sample.props.animation.mount[0].property, 'paintScale', `text ${type} root scale tween`);
      } else {
        near(first.props.paintTranslateY, spec.offset, `text ${type} offset`);
        eq(first.props.animation.mount[0].durationMs, spec.duration, `text ${type} duration`);
        eq(first.props.animation.mount[0].delayMs, spec.delayBase, `text ${type} base delay`);
        eq(second.props.animation.mount[0].delayMs, spec.delayBase + spec.stagger, `text ${type} stagger`);
        if (type === 'fadeInUp') eq(first.props.animation.mount[0].easing, 'OUT_CUBIC', `text ${type} ease-out`);
        else eq(first.props.animation.mount[0].easing.kind, 'bezier', `text ${type} bezier easing`);
      }
      if (type === 'fadeIn' || type === 'fadeInUp') {
        eq(sample.props.runtimeOpacity, 0, `text ${type} root fade hidden`);
        eq(sample.props.animation.mount[0].durationMs, 300, `text ${type} root fade duration`);
      }
    }
  }
  const textDefault = CultTextAnimate.render({ key: 'text-default', text: 'Roll In' });
  eq(textDefault.props.dataType, 'whipInUp', 'text animate default whipInUp');
  eq(textDefault.props.animation, undefined, 'default whipInUp root has no fade');
  const textReduced = CultTextAnimate.render({ key: 'text-red', text: 'Static', type: 'fadeIn',
    reducedMotion: true });
  eq(textReduced.props.runtimeOpacity, undefined, 'text reduced root visible');
  eq(child(textReduced, 'text-red:c:0').props.animation, undefined, 'text reduced char static');
  eq(textReduced.style.fontSize, undefined, 'text reduced root static');
  eq(textReduced.style.paddingLeft, 32, 'text default px 32');
  eq(textReduced.style.paddingTop, 20, 'text default pt 20');
  eq(textReduced.style.paddingBottom, 32, 'text default pb 32');
  eq(textReduced.style.marginTop, 40, 'text default mt 40');
  eq(child(textReduced, 'text-red:c:0').style.fontWeight, 900, 'text default black weight');
  eq(child(textReduced, 'text-red:c:0').style.color, CultFoundation.dark.text, 'text default color');
  const textCompact = CultTextAnimate.render({ key: 'text-compact', text: 'Go', type: 'fadeInUp',
    size: 20, lineHeight: 24, delay: 0.1, paddingX: 0, paddingY: 4, marginTop: 0, width: 200,
    color: '#FFFF00FF' });
  eq(textCompact.style.width, 200, 'text width override');
  eq(textCompact.style.marginTop, 0, 'text margin override');
  eq(textCompact.style.paddingLeft, 0, 'text padding x override');
  eq(textCompact.style.paddingTop, 4, 'text padding y override');
  eq(child(textCompact, 'text-compact:c:0').props.animation.mount[0].delayMs, 300, 'text delay seconds');
  eq(child(textCompact, 'text-compact:c:0').props.animation.mount[0].durationMs, 500,
    'text fadeInUp duration');
  eq(child(textCompact, 'text-compact:c:0').style.color, '#FFFF00FF', 'text color override');
  const textReplay = CultTextAnimate.render({ key: 'text-replay', text: 'Ab', type: 'fadeIn', run: 4 });
  eq(textReplay.props.animation.id, 'text-replay:root:4', 'text replay root id');
  eq(child(textReplay, 'text-replay:c:0').props.animation.id, 'text-replay:fadeIn:c:0:4',
    'text replay glyph id');
  const textReplayNext = CultTextAnimate.render({ key: 'text-replay', text: 'Ab', type: 'fadeIn', run: 5 });
  eq(textReplayNext.props.animation.id, 'text-replay:root:5', 'text replay root id changes');
  eq(child(textReplayNext, 'text-replay:c:0').props.animation.id, 'text-replay:fadeIn:c:0:5',
    'text replay glyph id changes');
  const textEmpty = CultTextAnimate.render({ key: 'text-empty', text: '', type: 'rollIn' });
  eq(textEmpty.children.length, 0, 'text empty has no word rows');
  bad(() => CultTextAnimate.render({ key: 'bad', type: 'slideIn' }), RangeError, 'text bad type');
  bad(() => CultTextAnimate.render({ key: 'bad', delay: -1 }), TypeError, 'text bad delay');
  bad(() => CultTextAnimate.render({ key: 'bad', reducedMotion: 'no' }), TypeError, 'text bad reduced motion');
  bad(() => CultTextAnimate.render({ key: 'bad', run: {} }), TypeError, 'text bad run');

  // HaloButton / HaloCard / CopyButton / BorderBeam upgrades.
  const halo = CultHaloButton.render({ key: 'halo', label: 'Go', isLoading: true, phase: 0.4 });
  phaseLoop(child(halo, 'halo:glow'), 'halo button glow');
  eq(child(halo, 'halo:glow').props.emphasizedReactive.terms.hover, undefined, 'halo loading ignores hover emphasis');
  eq(halo.props.ariaBusy, true, 'halo aria busy');
  const haloIdle = CultHaloButton.render({ key: 'halo-idle', label: 'Go' });
  eq(child(haloIdle, 'halo-idle:glow').props.emphasizedReactive.terms.hover, 1, 'halo reactive emphasis');
  eq(halo.props.dataState, 'loading', 'halo data state');
  eq(child(halo, 'halo:label:glyph:1').props.animation.mount[0].delayMs, 38, 'halo loading stagger');
  const haloCard = CultHaloCard.render({ key: 'halo-card', title: 'Card' });
  eq(haloCard.props.role, 'group', 'halo card role');
  eq(haloCard.props.ariaLabel, 'Card', 'halo card default aria label');
  eq(haloCard.props.dataSlot, 'halo-card', 'halo card data slot');
  eq(child(haloCard, 'halo-card:shell:glow').props.emphasizedReactive.terms.hover, 1,
    'halo card reactive emphasis');
  phaseLoop(child(haloCard, 'halo-card:shell:glow'), 'halo card glow');
  const copy = CultCopyButton.render({ key: 'copy', copied: true, value: 'npm i x', tooltip: 'Copy code',
    onClick: 'copy' });
  eq(copy.props.scaleTo, 0.96, 'copy press scale');
  eq(copy.props.scaleSignal, 'press', 'copy press signal');
  eq(copy.props.ariaLabel, 'Copied to clipboard', 'copy aria label copied');
  eq(copy.props.ariaLive, 'polite', 'copy live region');
  eq(copy.props.dataState, 'copied', 'copy data state');
  eq(copy.props.copyValue, 'npm i x', 'copy value carried');
  eq(copy.props.tooltip, 'Copy code', 'copy tooltip carried');
  eq(child(copy, 'copy:live').props.text, 'Copied', 'copy live text');
  eq(child(copy, 'copy:live').props.ariaLive, 'polite', 'copy live node polite');
  eq(child(copy, 'copy:live').props.ariaAtomic, true, 'copy live node atomic');
  const copyIdle = CultCopyButton.render({ key: 'copy-idle' });
  eq(copyIdle.props.ariaLabel, 'Copy to clipboard', 'copy aria label idle');
  eq(child(copyIdle, 'copy-idle:live').props.text, '', 'copy idle live empty');
  const beamButton = CultBorderBeamButton.render({ key: 'beam', label: 'Beam', duration: 6,
    colorVariant: 'sunset', theme: 'light', staticColors: true, strength: 0.5,
    brightness: 1.2, saturation: 1.3, hueRange: 45, phase: 0.3 });
  const beamShape = child(beamButton, 'beam:beam');
  eq(beamShape.props.rotationSeconds, 6, 'beam duration alias');
  eq(beamShape.props.startColor, '#FFFF5032', 'beam colorVariant start');
  eq(beamShape.props.endColor, '#FFFF5A46', 'beam colorVariant end');
  eq(beamShape.props.theme, 'light', 'beam theme option');
  eq(beamShape.props.staticColors, true, 'beam staticColors option');
  eq(beamShape.props.strength, 0.5, 'beam strength option');
  eq(beamShape.props.brightness, 1.2, 'beam brightness option');
  eq(beamShape.props.saturation, 1.3, 'beam saturation option');
  eq(beamShape.props.hueRange, 45, 'beam hueRange option');
  eq(beamShape.style.opacity, 0.5, 'beam strength opacity');
  phaseLoop(beamShape, 'beam');
  const beamCard = CultBorderBeamCard.render({ key: 'beam-card', duration: 7, colorVariant: 'mono' });
  eq(child(beamCard, 'beam-card:beam').props.rotationSeconds, 7, 'beam card duration alias');
  eq(child(beamCard, 'beam-card:beam').props.startColor, '#FFB4B4B4', 'beam card palette start');
  bad(() => CultBorderBeamButton.render({ key: 'bad', duration: 3, durationSeconds: 4 }), TypeError,
    'beam duration conflict');
  bad(() => CultBorderBeamButton.render({ key: 'bad', colorVariant: 'neon' }), RangeError,
    'beam bad colorVariant');
  bad(() => CultBorderBeamButton.render({ key: 'bad', theme: 'sepia' }), RangeError, 'beam bad theme');
  bad(() => CultBorderBeamButton.render({ key: 'bad', staticColors: 'yes' }), TypeError,
    'beam bad staticColors');
  bad(() => CultBorderBeamButton.render({ key: 'bad', strength: -1 }), TypeError, 'beam bad strength');

  // Gallery effects page.
  const { renderCultGallery, CULT_GALLERY_PAGES, CULT_GALLERY_GROUPS } = await import(
    new URL('kits/cult/gallery.js', stage.api));
  ok(CULT_GALLERY_PAGES.includes('effects'), 'gallery exposes effects page');
  eq(CULT_GALLERY_PAGES.length, 11, 'eleven gallery pages');
  eq(CULT_GALLERY_GROUPS.length, 9, 'nine gallery groups');
  const effects = renderCultGallery({}, 1440, 'effects')[0];
  validateTree(effects, 'gallery-effects');
  eq(effects.style.height, 2117, 'effects page exact wide height');
  const effectsSmall = renderCultGallery({}, 360, 'effects')[0];
  validateTree(effectsSmall, 'gallery-effects-small');
  eq(effectsSmall.style.height, 4061, 'effects page exact tiny height');
  eq(child(effects, 'cultg:metal:default:ring').props.shape, 'metal-fx', 'gallery metal ring');
  eq(child(effects, 'cultg:grid:colorful:beam').props.shape, 'grid-beam', 'gallery grid beam');
  eq(child(effects, 'cultg:cutout:card:inset:corner:tl').props.corners.tr.kind, 'concave',
    'gallery concave label fillet');
  eq(child(effects, 'cultg:text:fadeIn:c:0').props.text, 'F', 'gallery text animate glyph');
  eq(child(effects, 'cultg:text:fadeIn:c:0').props.animation.id, 'cultg:text:fadeIn:fadeIn:c:0:0',
    'gallery text run id');
  eq(child(effects, 'cultg:metal:default:ring').props.animation.loop[0].property, 'phase',
    'gallery phase loop via shared animate');
  const replay = child(effects, 'cultg:text-animate:replay');
  eq(replay.type, 'button', 'gallery replay button');
  eq(replay.events.click, 'lab:cult:text:replay', 'gallery replay action');
  eq(child(effects, 'cultg:text-animate:replay:label').props.text, 'Replay animations',
    'gallery replay label');
  ok(child(effects, 'cultg:compact:ridge:media:art'), 'gallery compact default neutral art');
  ok(child(effects, 'cultg:compact:dune:art:sky'), 'gallery compact custom neutral media');
  eq(child(effects, 'cultg:compact:coast').props.dataState, 'selected',
    'gallery compact selected state');
  ok(child(effects, 'cultg:compact:coast:check'), 'gallery compact selected check');
  eq(child(effects, 'cultg:compact:locked').props.dataState, 'disabled',
    'gallery compact disabled state');
  eq(child(effects, 'cultg:compact:dune').events.click, 'lab:cult:compact:dune',
    'gallery compact click action');
  eq(find(effects, 'cultg:grid:colorful:divider:rows').length, 0,
    'gallery grid omits static divider layer');
  eq(child(effects, 'cultg:grid:table').style.gridTemplateColumns, '1fr 1fr 1fr 1fr',
    'gallery table uniform column tracks');
  eq(child(effects, 'cultg:grid:table').style.gridTemplateRows,
    '1fr 1fr 1fr 1fr 1fr', 'gallery table uniform row tracks');
  eq(child(effects, 'cultg:grid:table').style.height, 240, 'gallery table fixed five-row height');
  eq(child(effects, 'cultg:grid:metrics').style.gridTemplateColumns, '1fr 1fr 1fr',
    'gallery metrics uniform column tracks');
  eq(child(effects, 'cultg:grid:colorful:content').style.height, undefined,
    'gallery composed grid natural height');
  const effectsReplay = renderCultGallery({ cultTextRun: 3 }, 1440, 'effects')[0];
  eq(child(effectsReplay, 'cultg:text:fadeIn:c:0').props.animation.id,
    'cultg:text:fadeIn:fadeIn:c:0:3', 'gallery replay advances glyph id');
  eq(child(effectsReplay, 'cultg:text:fadeIn').props.animation.id, 'cultg:text:fadeIn:root:3',
    'gallery replay advances root id');

  console.log(`Cult effects: ${checks} checks (${globalThis.__combatant_ui_validation ? 'strict' : 'release'})`);
} finally {
  stage.dispose();
}
