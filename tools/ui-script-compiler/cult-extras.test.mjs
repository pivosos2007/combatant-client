/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import { stageUiOverlay } from './stage-ui-overlay.mjs';

const stage = stageUiOverlay('combatant-cult-extras-');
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
  const { CultFoundation, cultKit } = cult;
  const {
    CultBgAnimateButton, CultBorderBeamButton, CultBorderBeamCard, CultTextureButton,
    CultCopyButton, CultGradientHeading, CultMinimalCard, CultTextureCard,
  } = cult;

  ok(CultBgAnimateButton.prototype instanceof abstract.AbstractActionComponent, 'bg animate extends action');
  ok(CultBorderBeamButton.prototype instanceof abstract.AbstractActionComponent, 'beam button extends action');
  ok(CultBorderBeamCard.prototype instanceof abstract.AbstractSurfaceComponent, 'beam card extends surface');
  ok(CultTextureButton.prototype instanceof abstract.AbstractActionComponent, 'texture button extends action');
  ok(CultCopyButton.prototype instanceof abstract.AbstractActionComponent, 'copy button extends action');
  ok(CultGradientHeading.prototype instanceof abstract.AbstractSurfaceComponent, 'gradient heading extends surface');
  ok(CultMinimalCard.prototype instanceof abstract.AbstractSurfaceComponent, 'minimal card extends surface');
  ok(CultTextureCard.prototype instanceof abstract.AbstractSurfaceComponent, 'texture card extends surface');
  eq(Object.keys(cultKit).length, 24, 'twenty-four Cult kit elements');
  for (const [name, value] of [
    ['BgAnimateButton', CultBgAnimateButton], ['BorderBeamButton', CultBorderBeamButton],
    ['BorderBeamCard', CultBorderBeamCard], ['TextureButton', CultTextureButton],
    ['CopyButton', CultCopyButton], ['GradientHeading', CultGradientHeading],
    ['MinimalCard', CultMinimalCard], ['TextureCard', CultTextureCard],
  ]) eq(cultKit[name], value, `cultKit ${name}`);

  // BgAnimateButton.
  const bg = CultBgAnimateButton.render({
    key: 'bg', label: 'Launch', gradient: 'ocean', animation: 'spin', phase: 0.25, onClick: 'go',
  });
  validateTree(bg, 'bg-animate');
  eq(bg.type, 'button', 'bg animate button root');
  eq(bg.style.minHeight, 36, 'bg default height');
  eq(bg.style.borderRadius, 999, 'bg default rounded full');
  eq(bg.style.cursor, 'pointer', 'bg cursor');
  eq(bg.events.click, 'go', 'bg action');
  const bgFill = child(bg, 'bg:bg');
  eq(bgFill.props.shape, 'rounded-conic-gradient', 'bg conic shape');
  eq(bgFill.props.startColor, '#FFA1C4FD', 'bg ocean start');
  eq(bgFill.props.midColor, '#FFC2E9FB', 'bg ocean mid');
  eq(bgFill.props.endColor, '#FFA1C4FD', 'bg ocean end');
  eq(bgFill.props.angle, 90, 'bg base angle');
  eq(bgFill.props.phase, 0.25, 'bg phase');
  eq(bgFill.props.rotationSeconds, 4, 'bg spin 4s');
  eq(bgFill.props.pulseSeconds, 0, 'bg spin no pulse');
  eq(bgFill.style.left, 0, 'bg layer inset left');
  eq(child(bg, 'bg:label').props.text, 'Launch', 'bg label');
  eq(child(bg, 'bg:label').style.color, '#FF000000', 'bg ocean dark text');
  eq(child(bg, 'bg:label').style.fontWeight, 700, 'bg bold label');
  eq(child(bg, 'bg:label').style.fontSize, 14, 'bg default text size');
  eq(child(bg, 'bg:content').style.paddingLeft, 24, 'bg default px');
  eq(child(bg, 'bg:content').style.paddingTop, 8, 'bg default py');
  eq(child(bg, 'bg:hover').props.fillReactive.alphaTerms.press, 0.20, 'bg press overlay');
  eq(child(bg, 'bg:focus').props.strokeReactive.alphaTerms.focusVisible, 0.75, 'bg focus ring');
  const bgFast = CultBgAnimateButton.render({ key: 'fast', size: 'sm', rounded: '2xl', gradient: 'candy',
    animation: 'spin-fast', shadow: 'flat', phase: 0.4 });
  eq(bgFast.style.minHeight, 24, 'bg sm height');
  eq(bgFast.style.borderRadius, 16, 'bg 2xl radius');
  eq(bgFast.style.boxShadow, undefined, 'bg flat shadow');
  eq(child(bgFast, 'fast:bg').props.rotationSeconds, 2, 'bg spin fast');
  eq(child(bgFast, 'fast:label').style.fontSize, 12, 'bg sm text');
  eq(child(bgFast, 'fast:label').style.color, '#FF000000', 'bg candy dark text');
  const bgPulse = CultBgAnimateButton.render({ key: 'pulse-bg', animation: 'pulse', gradient: 'nebula',
    size: 'lg', shadow: 'deeper', reducedMotion: true });
  eq(bgPulse.style.minHeight, 48, 'bg lg height');
  eq(bgPulse.style.boxShadow.blur, 12, 'bg deeper shadow');
  eq(child(bgPulse, 'pulse-bg:bg').props.rotationSeconds, 0, 'bg pulse no rotation');
  eq(child(bgPulse, 'pulse-bg:bg').props.pulseSeconds, 0, 'bg reduced motion no pulse');
  eq(child(bgPulse, 'pulse-bg:bg').props.phase, 0, 'bg reduced motion phase frozen');
  eq(child(bgPulse, 'pulse-bg:label').style.color, '#FFFFFFFF', 'bg nebula light text');
  const bgPlain = CultBgAnimateButton.render({ key: 'plain', gradient: null, label: 'Plain' });
  eq(child(bgPlain, 'plain:bg').props.shape, 'rounded', 'bg plain shape');
  eq(child(bgPlain, 'plain:bg').props.fill, CultFoundation.dark.raised, 'bg plain fill');
  const bgSunrise = CultBgAnimateButton.render({ key: 'sunrise-bg', gradient: 'sunrise' });
  eq(child(bgSunrise, 'sunrise-bg:bg').props.startColor, '#FFF6D365', 'bg sunrise fallback start');
  eq(child(bgSunrise, 'sunrise-bg:label').style.color, '#FF000000', 'bg sunrise text');
  const bgDisabled = CultBgAnimateButton.render({ key: 'bg-dis', disabled: true, onClick: 'ignored' });
  eq(bgDisabled.props.disabled, true, 'bg disabled flag');
  eq(bgDisabled.style.opacity, 0.5, 'bg disabled opacity');
  eq(bgDisabled.events.click, undefined, 'bg disabled action withheld');
  bad(() => CultBgAnimateButton.render({ key: 'bad', size: 'xl' }), RangeError, 'bg bad size');
  bad(() => CultBgAnimateButton.render({ key: 'bad', gradient: 'neon' }), RangeError, 'bg bad gradient');
  bad(() => CultBgAnimateButton.render({ key: 'bad', animation: 'wobble' }), RangeError, 'bg bad animation');
  bad(() => CultBgAnimateButton.render({ key: 'bad', rounded: 'pill' }), RangeError, 'bg bad rounded');
  bad(() => CultBgAnimateButton.render({ key: 'bad', shadow: 'none' }), RangeError, 'bg bad shadow');
  bad(() => CultBgAnimateButton.render({ key: 'bad', phase: NaN }), TypeError, 'bg bad phase');
  bad(() => CultBgAnimateButton.render({ key: 'bad', onClick: 42 }), TypeError, 'bg bad action');
  bad(() => CultBgAnimateButton.render({ key: 'bad', reducedMotion: 1 }), TypeError, 'bg bad reduced motion');

  // BorderBeamButton.
  const beam = CultBorderBeamButton.render({ key: 'beam', label: 'Continue', phase: 0.3, onClick: 'next' });
  validateTree(beam, 'beam-button');
  eq(beam.type, 'button', 'beam button root');
  eq(beam.style.minHeight, 36, 'beam button height');
  eq(beam.events.click, 'next', 'beam button action');
  const beamShape = child(beam, 'beam:beam');
  eq(beamShape.props.shape, 'rounded-stroke-angular', 'beam native shape');
  eq(beamShape.props.thickness, 1.5, 'beam default sm thickness');
  eq(beamShape.props.startColor, '#FFA78BFA', 'beam default start');
  eq(beamShape.props.endColor, '#FF38BDF8', 'beam default end');
  eq(beamShape.props.rotationSeconds, 4, 'beam default duration');
  eq(beamShape.props.phase, 0.3, 'beam phase');
  eq(beamShape.props.reducedMotion, false, 'beam reduced flag');
  eq(child(beam, 'beam:label').props.text, 'Continue', 'beam label');
  eq(child(beam, 'beam:fill').props.shape, 'rounded-gradient', 'beam fill shape');
  const beamMd = CultBorderBeamButton.render({ key: 'beam-md', size: 'lg', beamSize: 'md',
    durationSeconds: 7, borderRadius: 18, startColor: '#FF112233', endColor: '#FF445566', phase: 0.5 });
  eq(beamMd.style.minHeight, 48, 'beam lg height');
  eq(beamMd.style.borderRadius, 18, 'beam custom radius');
  eq(child(beamMd, 'beam-md:beam').props.thickness, 2.5, 'beam md thickness');
  eq(child(beamMd, 'beam-md:beam').props.rotationSeconds, 7, 'beam custom duration');
  eq(child(beamMd, 'beam-md:beam').props.startColor, '#FF112233', 'beam custom start');
  const beamLine = CultBorderBeamButton.render({ key: 'beam-line', beamSize: 'line', active: false, disabled: true });
  eq(child(beamLine, 'beam-line:fill').props.stroke, CultFoundation.dark.border, 'beam inactive border');
  eq(find(beamLine, 'beam-line:beam').length, 0, 'beam inactive hides beam');
  eq(beamLine.style.opacity, 0.5, 'beam disabled opacity');
  const beamReduced = CultBorderBeamButton.render({ key: 'beam-red', reducedMotion: true, phase: 0.4 });
  eq(child(beamReduced, 'beam-red:beam').props.rotationSeconds, 0, 'beam reduced motion freezes rotation');
  eq(child(beamReduced, 'beam-red:beam').props.phase, 0, 'beam reduced phase');
  bad(() => CultBorderBeamButton.render({ key: 'bad', beamSize: 'xl' }), RangeError, 'beam bad size');
  bad(() => CultBorderBeamButton.render({ key: 'bad', durationSeconds: 0 }), TypeError, 'beam bad duration');
  bad(() => CultBorderBeamButton.render({ key: 'bad', startColor: 'purple' }), TypeError, 'beam bad color');

  // BorderBeamCard.
  const beamCard = CultBorderBeamCard.render({
    key: 'beam-card', width: 320, title: 'Featured', description: 'Beamed surface.', content: 'Body copy.',
    footer: ['Updated', 'v2'], phase: 0.2, beamSize: 'md',
  });
  validateTree(beamCard, 'beam-card');
  eq(beamCard.type, 'panel', 'beam card panel');
  eq(beamCard.style.width, 320, 'beam card width');
  eq(beamCard.style.borderRadius, 16, 'beam card radius');
  eq(child(beamCard, 'beam-card:beam').props.thickness, 2.5, 'beam card default md');
  eq(child(beamCard, 'beam-card:title').props.text, 'Featured', 'beam card title');
  eq(child(beamCard, 'beam-card:description').props.text, 'Beamed surface.', 'beam card description');
  eq(child(beamCard, 'beam-card:content').props.text, 'Body copy.', 'beam card content');
  eq(child(beamCard, 'beam-card:footer:0').props.text, 'Updated', 'beam card footer string');
  eq(beamCard.props.interactive, false, 'beam card passive');
  const beamCardMin = CultBorderBeamCard.render({ key: 'beam-min', width: 'fill', active: false, radius: 20 });
  eq(beamCardMin.style.width, 'fill', 'beam card fill width');
  eq(find(beamCardMin, 'beam-min:title').length, 0, 'beam card omits title');
  eq(find(beamCardMin, 'beam-min:beam').length, 0, 'beam card inactive');
  eq(find(beamCardMin, 'beam-min:body').length, 0, 'beam card empty body omitted');

  // TextureButton.
  const texture = CultTextureButton.render({ key: 'tx', label: 'Textured', onClick: 'press' });
  validateTree(texture, 'texture-button');
  eq(texture.type, 'button', 'texture button root');
  eq(texture.style.borderRadius, 12, 'texture default radius');
  eq(texture.style.minHeight, 36, 'texture default height');
  eq(texture.events.click, 'press', 'texture action');
  eq(child(texture, 'tx:outer').props.startColor, '#FFE5E5E5', 'texture outer start');
  eq(child(texture, 'tx:outer').props.endColor, '#FFCCCCCC', 'texture outer end');
  eq(child(texture, 'tx:inner').props.startColor, '#FFF5F5F5', 'texture inner start');
  eq(child(texture, 'tx:inner').props.endColor, '#FFE0E0E0', 'texture inner end');
  eq(child(texture, 'tx:inner').style.left, 1, 'texture inner inset');
  eq(child(texture, 'tx:label').style.color, '#FF171717', 'texture primary text');
  eq(child(texture, 'tx:label').style.fontSize, 14, 'texture default font');
  const textureAccent = CultTextureButton.render({ key: 'tx-accent', variant: 'accent', size: 'sm',
    label: 'Accent', leadingIcon: 'check', reducedMotion: true });
  eq(textureAccent.style.borderRadius, 6, 'texture sm radius');
  eq(textureAccent.style.minHeight, 24, 'texture sm height');
  eq(child(textureAccent, 'tx-accent:outer').props.startColor, '#FFC7D2FE', 'texture accent outer');
  eq(child(textureAccent, 'tx-accent:inner').props.endColor, '#FF4E46E5', 'texture accent inner');
  eq(child(textureAccent, 'tx-accent:leading').props.asset, 'check', 'texture leading icon');
  eq(child(textureAccent, 'tx-accent:label').style.fontSize, 12, 'texture sm font');
  eq(child(textureAccent, 'tx-accent:label').style.color, '#FFFFFFFF', 'texture accent text');
  const textureIcon = CultTextureButton.render({ key: 'tx-icon', variant: 'icon' });
  eq(textureIcon.style.width, 36, 'texture icon width');
  eq(textureIcon.style.height, 36, 'texture icon height');
  eq(child(textureIcon, 'tx-icon:leading').props.asset, 'check', 'texture icon glyph');
  eq(find(textureIcon, 'tx-icon:label').length, 0, 'texture icon no label');
  eq(child(textureIcon, 'tx-icon:inner').props.radius, 999, 'texture icon inner rounded');
  const textureSecondary = CultTextureButton.render({ key: 'tx-sec', variant: 'secondary', size: 'lg',
    label: 'Secondary', disabled: true, onClick: 'ignored' });
  eq(textureSecondary.style.minHeight, 40, 'texture lg height');
  eq(textureSecondary.style.opacity, 0.5, 'texture disabled opacity');
  eq(textureSecondary.events.click, undefined, 'texture disabled withholds action');
  bad(() => CultTextureButton.render({ key: 'bad', variant: 'ghost' }), RangeError, 'texture bad variant');
  bad(() => CultTextureButton.render({ key: 'bad', size: 'xl' }), RangeError, 'texture bad size');

  // CopyButton.
  const copy = CultCopyButton.render({ key: 'copy', onClick: 'copy' });
  validateTree(copy, 'copy-button');
  eq(copy.type, 'button', 'copy root');
  eq(copy.style.width, 32, 'copy default width');
  eq(copy.style.height, 32, 'copy default height');
  eq(copy.style.borderRadius, 10, 'copy default radius');
  eq(copy.events.click, 'copy', 'copy action');
  eq(child(copy, 'copy:icon:copy').props.stateValues.copied, 0, 'copy layer state');
  eq(child(copy, 'copy:icon:copy').props.opacityReactive.base, 1, 'copy layer visible');
  eq(child(copy, 'copy:icon:copy').props.opacityReactive.terms.copied, -1, 'copy layer fade out');
  eq(child(copy, 'copy:icon:copy').style.scale, 1, 'copy layer scale');
  eq(child(copy, 'copy:icon:copy').props.scaleTo, 0.25, 'copy layer shrinks');
  eq(child(copy, 'copy:icon:copy').props.scaleSignal, 'copied', 'copy layer signal');
  eq(child(copy, 'copy:icon:copy').props.stateMotions.copied.durationMs, 300, 'copy layer motion');
  eq(child(copy, 'copy:icon:check').style.scale, 0.25, 'check layer scale');
  eq(child(copy, 'copy:icon:check').props.scaleTo, 1, 'check layer grows');
  eq(child(copy, 'copy:icon:check').props.opacityReactive.base, 0, 'check layer hidden');
  eq(child(copy, 'copy:icon:check').props.opacityReactive.terms.copied, 1, 'check layer fade in');
  eq(child(copy, 'copy:icon:check:glyph').props.asset, 'check', 'copy check glyph');
  const copied = CultCopyButton.render({ key: 'copied', copied: true, size: 'lg', variant: 'outline',
    layout: 'overlay', color: '#FF00FF00', phase: 0.3 });
  eq(copied.style.width, 36, 'copy lg width');
  eq(copied.style.borderRadius, 8, 'copy overlay radius');
  eq(child(copied, 'copied:icon:copy').props.stateValues.copied, 1, 'copied state copy');
  eq(child(copied, 'copied:icon:check').props.stateValues.copied, 1, 'copied state check');
  eq(child(copied, 'copied:bg').props.fill, CultFoundation.dark.surface, 'copy outline fill');
  eq(child(copied, 'copied:bg').props.stroke, CultFoundation.dark.border, 'copy outline stroke');
  eq(child(copied, 'copied:icon:check:glyph').props.tint, '#FF00FF00', 'copy color override');
  const copyReduced = CultCopyButton.render({ key: 'copy-red', reducedMotion: true, size: 'sm', variant: 'secondary' });
  eq(copyReduced.style.width, 28, 'copy sm width');
  eq(copyReduced.style.borderRadius, 8, 'copy sm radius');
  eq(child(copyReduced, 'copy-red:icon:copy').props.stateMotions.copied.durationMs, 0, 'copy reduced motion');
  eq(child(copyReduced, 'copy-red:bg').props.fill, CultFoundation.dark.raised, 'copy secondary fill');
  bad(() => CultCopyButton.render({ key: 'bad', size: 'xl' }), RangeError, 'copy bad size');
  bad(() => CultCopyButton.render({ key: 'bad', variant: 'ghostly' }), RangeError, 'copy bad variant');
  bad(() => CultCopyButton.render({ key: 'bad', layout: 'floating' }), RangeError, 'copy bad layout');

  // GradientHeading.
  const heading = CultGradientHeading.render({ key: 'head', text: 'Build faster' });
  validateTree(heading, 'gradient-heading');
  eq(heading.type, 'text', 'heading text root');
  eq(heading.props.text, 'Build faster', 'heading text');
  eq(heading.props.textGradient, true, 'heading gradient enabled');
  eq(heading.props.gradientStartColor, CultFoundation.dark.muted, 'heading default start');
  eq(heading.props.gradientEndColor, CultFoundation.dark.text, 'heading default end');
  eq(heading.props.gradientAngle, 90, 'heading gradient angle');
  eq(heading.style.fontFamily, 'Inter', 'heading Inter');
  eq(heading.style.fontSize, 36, 'heading default size');
  eq(heading.style.fontWeight, 700, 'heading default weight');
  eq(heading.style.lineHeight, 40, 'heading default line height');
  eq(heading.style.color, CultFoundation.dark.muted, 'heading solid fallback start');
  const pink = CultGradientHeading.render({ key: 'pink-head', label: 'Pink', variant: 'pink',
    size: 'lg', weight: 'black', align: 'center', width: 520 });
  eq(pink.props.gradientStartColor, '#FFFF6FAE', 'heading pink start');
  eq(pink.props.gradientEndColor, '#FFFFC4D8', 'heading pink end');
  eq(pink.style.fontSize, 48, 'heading lg size');
  eq(pink.style.fontWeight, 900, 'heading black weight');
  eq(pink.style.textAlign, 'center', 'heading alignment');
  eq(pink.style.width, 520, 'heading width');
  const light = CultGradientHeading.render({ key: 'light-head', text: 'Light', variant: 'light', size: 'xxl' });
  eq(light.props.gradientStartColor, '#FFE5E5E5', 'heading light start');
  eq(light.style.fontSize, 72, 'heading xxl size');
  const secondary = CultGradientHeading.render({ key: 'sec-head', text: 'Secondary', variant: 'secondary' });
  eq(secondary.props.gradientStartColor, CultFoundation.dark.muted, 'heading secondary start');
  eq(secondary.props.gradientEndColor, '#99A1A1A1', 'heading secondary end alpha');
  bad(() => CultGradientHeading.render({ key: 'bad', variant: 'rainbow' }), RangeError, 'heading bad variant');
  bad(() => CultGradientHeading.render({ key: 'bad', size: 'giant' }), RangeError, 'heading bad size');
  bad(() => CultGradientHeading.render({ key: 'bad', weight: 'ultra' }), RangeError, 'heading bad weight');
  bad(() => CultGradientHeading.render({ key: 'bad', align: 'justify' }), RangeError, 'heading bad align');

  // MinimalCard.
  const minimal = CultMinimalCard.render({
    key: 'minimal', width: 320, title: 'Minimal', description: 'Simple surface.',
    content: 'Compact content.', footer: ['Updated now'], media: ui.shape({ key: 'minimal:media',
      shape: 'rounded', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }) }),
  });
  validateTree(minimal, 'minimal-card');
  eq(minimal.type, 'panel', 'minimal card root');
  eq(minimal.style.width, 320, 'minimal card width');
  eq(minimal.style.borderRadius, 24, 'minimal card radius');
  eq(minimal.style.boxShadow.blur, 12, 'minimal card shadow');
  eq(child(minimal, 'minimal:bg').props.fill, CultFoundation.dark.raised, 'minimal card fill');
  eq(child(minimal, 'minimal:bg').props.radius, 24, 'minimal card bg radius');
  eq(child(minimal, 'minimal:surface').style.paddingTop, 16, 'minimal card padding');
  eq(child(minimal, 'minimal:title').props.text, 'Minimal', 'minimal card title');
  eq(child(minimal, 'minimal:description').props.text, 'Simple surface.', 'minimal card description');
  eq(child(minimal, 'minimal:content').props.text, 'Compact content.', 'minimal card content');
  eq(child(minimal, 'minimal:footer:0').props.text, 'Updated now', 'minimal card footer');
  eq(minimal.props.interactive, false, 'minimal card passive');
  const minimalEmpty = CultMinimalCard.render({ key: 'minimal-empty', width: 'fill' });
  eq(minimalEmpty.style.width, 'fill', 'minimal card fill width');
  eq(find(minimalEmpty, 'minimal-empty:title').length, 0, 'minimal card no title');
  eq(find(minimalEmpty, 'minimal-empty:body').length, 0, 'minimal card empty body omitted');

  // TextureCard.
  const textureCard = CultTextureCard.render({
    key: 'texture-card', width: 340, title: 'Texture', description: 'Layered borders.',
    content: 'Content copy.', footer: ['Footer'],
  });
  validateTree(textureCard, 'texture-card');
  eq(textureCard.type, 'panel', 'texture card root');
  eq(textureCard.style.width, 340, 'texture card width');
  eq(textureCard.style.borderRadius, 24, 'texture card radius');
  eq(child(textureCard, 'texture-card:bg').props.shape, 'rounded-gradient', 'texture card gradient');
  eq(child(textureCard, 'texture-card:bg').props.startColor, '#FF262626', 'texture card bg start');
  eq(child(textureCard, 'texture-card:bg').props.endColor, '#FF171717', 'texture card bg end');
  eq(child(textureCard, 'texture-card:border:0').props.radius, 24, 'texture card border outer radius');
  eq(child(textureCard, 'texture-card:border:1').props.radius, 23, 'texture card border 1 radius');
  eq(child(textureCard, 'texture-card:border:2').props.radius, 22, 'texture card border 2 radius');
  eq(child(textureCard, 'texture-card:border:3').props.radius, 21, 'texture card border 3 radius');
  eq(child(textureCard, 'texture-card:border:3').style.left, 3, 'texture card border inset');
  eq(child(textureCard, 'texture-card:surface').style.paddingLeft, 20, 'texture card padding');
  eq(child(textureCard, 'texture-card:title').props.text, 'Texture', 'texture card title');
  eq(child(textureCard, 'texture-card:description').props.text, 'Layered borders.', 'texture card description');
  eq(child(textureCard, 'texture-card:content').props.text, 'Content copy.', 'texture card content');
  eq(child(textureCard, 'texture-card:footer:0').props.text, 'Footer', 'texture card footer');
  const textureTight = CultTextureCard.render({ key: 'texture-tight', width: 'fill', radius: 12 });
  eq(child(textureTight, 'texture-tight:bg').props.radius, 12, 'texture card tight radius');
  eq(child(textureTight, 'texture-tight:border:1').props.radius, 11, 'texture card tight border');

  // Gallery controls page and copied state wiring.
  const { renderCultGallery, CULT_GALLERY_PAGES } = await import(new URL('kits/cult/gallery.js', stage.api));
  ok(CULT_GALLERY_PAGES.includes('controls'), 'gallery exposes controls page');
  const controls = renderCultGallery({ cultCopied: true }, 1440, 'controls')[0];
  validateTree(controls, 'gallery-controls');
  eq(child(controls, 'cultg:copy:inline:icon:check').props.stateValues.copied, 1,
    'gallery controls copy state follows host');
  eq(child(controls, 'cultg:copy:small:icon:copy').props.stateValues.copied, 0,
    'gallery controls small copy uses inverse state');
  eq(child(controls, 'cultg:bg:ocean:bg').props.shape, 'rounded-conic-gradient',
    'gallery controls conic background');
  eq(child(controls, 'cultg:beam:warm:beam').props.shape, 'rounded-stroke-angular',
    'gallery controls angular beam');
  eq(child(controls, 'cultg:heading:default').props.textGradient, true,
    'gallery controls gradient heading');
  eq(child(controls, 'cultg:texture-card:border:3').style.left, 3,
    'gallery controls texture card layer');

  // Reduced motion and strict option validation across helpers.
  bad(() => CultTextureButton.render({ key: 'bad', onClick: 1 }), TypeError, 'texture bad action');
  bad(() => CultCopyButton.render({ key: 'bad', onClick: [] }), TypeError, 'copy bad action');
  bad(() => CultBorderBeamCard.render({ key: 'bad', phase: NaN }), TypeError, 'beam card bad phase');
  validateTree(CultMinimalCard.render({ key: 'empty-minimal' }), 'empty minimal card');
  validateTree(CultTextureCard.render({ key: 'empty-texture' }), 'empty texture card');
  console.log(`Cult extras: ${checks} checks (${globalThis.__combatant_ui_validation ? 'strict' : 'release'})`);
} finally {
  stage.dispose();
}
