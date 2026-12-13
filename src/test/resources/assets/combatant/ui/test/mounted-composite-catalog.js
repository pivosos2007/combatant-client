/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { ui } from '../api/ui.js';
import { control } from '../api/control.js';
import { slider } from '../api/slider.js';
import { colorControl } from '../api/color-control.js';
import { range } from '../api/range.js';
import { color } from '../api/paint.js';
import { settings } from '../api/settings.js';
import { settingControl } from '../api/setting-control.js';
import { cooldownRuleControl } from '../api/cooldown-rule-control.js';

// The native test catalog declares these same bounds and input modes.
const MIN = 0, MAX = 10;
const Slider = slider.define('MountedScalarSlider', {
  present: props => ({style: {width: 120, height: 24}, children: [
    ui.text(String(props.value)), ui.text({key: 'receipt', text: props.receiptResult ?? 'NONE'}),
  ]}),
});
const Amount = settingControl.defineSlider('double', 1, {}, (props, _scope, controlled) =>
  Slider({key: 'slider', ...controlled, receiptResult: props.state.receiptResult}));

const Color = colorControl.define('MountedAlphaChannel', {
  present: (props, projection) => ({style: {width: 120, height: 24}, children: [
    ui.text(projection.hex), ui.text(String(props.rainbow)), ui.text(String(props.editing)),
  ]}),
});
const Alpha = settingControl.defineColorChannel('alpha', 1, {}, (_props, _scope, controlled) =>
  Color({key: 'alpha', ...controlled}));

// The native gradient declaration and callback agree on this fixed stable stop ID.
const GRADIENT_STOP = 'middle';
const Position = slider.define('MountedGradientPosition', {
  present: props => ({style: {width: 120, height: 24}, children: [
    ui.text({key: 'position', text: String(props.value)}),
    ui.box({key: 'swatch', style: {width: 16, height: 16, backgroundColor: color.fromArgb(props.argb)}}),
    ui.text({key: 'stop', text: props.stopId}),
  ]}),
});
const GradientPosition = settingControl.defineGradientStopPosition(GRADIENT_STOP, 1, {},
  (_props, _scope, controlled) => Position({key: 'position', ...controlled}));
const GradientAlpha = settingControl.defineGradientStopColorChannel(GRADIENT_STOP, 'alpha', 1, {},
  (_props, _scope, controlled) => Color({key: 'alpha', ...controlled}));

const Member = control.defineButton('MountedListMember', 'action', {
  present: props => ({style: {width: 64, height: 24}, children: ui.text(props.label)}),
});
// The host fixes the row ID and registers separate DRAG and CLICK fixtures.
const COLOR_ENTRY = 'minecraft:stone';
const EntryColor = colorControl.define('MountedEntryColor', {
  present: (props, projection) => ({style: {width: 120, height: 24}, children: [
    ui.text(projection.hex), ui.text(String(props.inherited)), ui.text(props.entryId),
  ]}),
});
const EntryAlpha = settingControl.defineColorListEntryChannel(COLOR_ENTRY, 'alpha', 1, {},
  (_props, _scope, controlled) => EntryColor({key: 'alpha', ...controlled}));
const Inherit = settingControl.defineCompositeActions('color-list', 1, {}, (_props, _scope, member) =>
  Member({key: member.key, disabled: member.disabled, onClick: member.onClick, label: 'inherit'}));

function inheritMembers(state) {
  if (state?.available !== true) return [];
  const entry = state.display.entries.find(row => row.id === COLOR_ENTRY);
  return entry === undefined ? [] : [{key: 'inherit', intent: 'inherit', disabled: entry.override === null}];
}

// The host registers one fixed rule field per native catalog declaration.
const RULE_ID = 'minecraft:ender_pearl';
const RuleToggle = control.defineButton('MountedRuleToggle', 'checkbox', {
  present: props => ({style: {width: 80, height: 24}, children: ui.text(String(props.selected))}),
});
const RuleRadio = control.defineButton('MountedRuleRadio', 'radio', {
  present: props => ({style: {width: 96, height: 24}, children: ui.text(props.label)}),
});
const RuleSeconds = cooldownRuleControl.defineNumeric(RULE_ID, 'seconds', 1,
  controlled => Slider({key: 'seconds', ...controlled}));
const RuleEnabled = cooldownRuleControl.defineDiscrete(RULE_ID, 'enabled', 1,
  controlled => RuleToggle({key: controlled.key, selected: controlled.selected,
    disabled: controlled.disabled, onClick: controlled.onClick}));
const RuleScope = cooldownRuleControl.defineDiscrete(RULE_ID, 'scope', 1,
  controlled => RuleRadio({key: controlled.key, selected: controlled.selected,
    disabled: controlled.disabled, onClick: controlled.onClick, label: controlled.choice}));

const Entries = settingControl.defineCompositeRows('string-list', 1, {},
  (_props, _scope, row) => ui.text({text: row.data, style: {width: 88, height: 24}}),
  (_props, _scope, _row, member) => {
    const operation = settings.collectionIntentOperation('string-list', member.intent);
    return Member({key: member.key, disabled: member.disabled, onClick: member.onClick,
      label: operation.type === 'remove' ? 'remove' : operation.direction});
  });

function entryRows(state) {
  if (state?.available !== true) return [];
  // The eager fixture receives the complete ordered display; native window consumers
  // must instead use full-source policy projected by their viewport source.
  const entries = state.display;
  return entries.map((id, index) => ({key: 'entry:' + id, data: id,
    members: settings.collectionRowActions('string-list', id, {
      canRemove: true, canMoveEarlier: index > 0, canMoveLater: index + 1 < entries.length,
    }),
  }));
}

export function render(ctx) {
  const {props} = ctx;
  const entries = props.entries ?? null;
  return ui.column({key: 'root', style: {width: 320, height: 240, gap: 4}, children: [
    props.application?.showAmount === false ? null : Amount({key: 'amount', state: props.amount ?? null,
      min: MIN, max: MAX}),
    Alpha({key: 'color', state: props.color ?? null, hueHint: 0}),
    props.gradient === undefined ? null : GradientPosition({key: 'gradient', state: props.gradient}),
    props.gradientColor === undefined ? null : GradientAlpha({key: 'gradientColor',
      state: props.gradientColor, hueHint: 0}),
    props.entryColor === undefined ? null : EntryAlpha({key: 'entryColor', state: props.entryColor, hueHint: 0}),
    props.entryInherit === undefined ? null : Inherit({key: 'entryInherit', state: props.entryInherit,
      members: inheritMembers(props.entryInherit)}),
    props.ruleSeconds === undefined ? null : RuleSeconds.render({key: 'ruleSeconds', state: props.ruleSeconds}),
    props.ruleEnabled === undefined ? null : RuleEnabled.render({key: 'ruleEnabled', state: props.ruleEnabled}),
    props.ruleScope === undefined ? null : RuleScope.render({key: 'ruleScope', state: props.ruleScope}),
    Entries({key: 'entries', state: entries, rows: entryRows(entries)}),
  ]});
}

export function settingEdit(ctx) {
  const props = ctx.props;
  switch (props.controlKey) {
    case 'amount': return settingControl.dragScalar(props, 'f64', current =>
      range.pointerValue('f64', current.event, MIN, MAX));
    case 'color': return settingControl.dragComposite(props, 'color', current =>
      colorControl.pointerProposal(current.committed, 'alpha', 0, current.event));
    case 'gradient': return settingControl.dragComposite(props, 'gradient', current => {
      const position = range.pointerFraction(current.event);
      return position === null ? null : settings.gradientProposal(current.committed,
        {type: 'move', id: GRADIENT_STOP, position});
    });
    case 'gradientColor': return settingControl.dragComposite(props, 'gradient', current => {
      const stop = current.committed.stops.find(entry => entry.id === GRADIENT_STOP);
      if (stop === undefined) return null;
      const proposal = colorControl.pointerProposal({argb: stop.argb, rainbow: stop.rainbow,
        supportsAlpha: current.committed.supportsAlpha}, 'alpha', 0, current.event);
      return proposal === null ? null : settings.gradientProposal(current.committed,
        {type: 'recolor', id: GRADIENT_STOP, color: proposal});
    });
    case 'entryColor': return settingControl.dragComposite(props, 'color-list', current => {
      const snapshot = current.committed;
      const entry = snapshot.entries.find(row => row.id === COLOR_ENTRY);
      if (entry === undefined) return null;
      const effective = entry.override ?? snapshot.fallback;
      const proposal = colorControl.pointerProposal({...effective, supportsAlpha: snapshot.supportsAlpha},
        'alpha', 0, current.event);
      if (proposal === null) return null;
      // A no-op preview retains inheritance rather than materializing a redundant override.
      if (proposal.argb === effective.argb && proposal.rainbow === effective.rainbow) return snapshot.entries;
      return settings.collectionProposal('color-list', snapshot,
        {type: 'replace', id: COLOR_ENTRY, item: {id: COLOR_ENTRY, override: proposal}});
    });
    case 'entryInherit': {
      if (settingControl.primaryIntent(props) !== 'inherit') return null;
      const entry = props.committed?.entries?.find(row => row.id === COLOR_ENTRY);
      if (entry == null || entry.override == null) return null;
      const proposal = settings.collectionProposal('color-list', props.committed,
        {type: 'replace', id: COLOR_ENTRY, item: {id: COLOR_ENTRY, override: null}});
      return proposal === null ? null : settingControl.applyComposite(props, 'color-list', proposal);
    }
    case 'ruleSeconds': return RuleSeconds.edit(props);
    case 'ruleEnabled': return RuleEnabled.edit(props);
    case 'ruleScope': return RuleScope.edit(props);
    case 'entries': return settingControl.applyCollectionIntent(props, 'string-list');
    default: return null;
  }
}
