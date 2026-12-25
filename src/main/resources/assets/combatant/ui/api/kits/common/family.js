/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui } from '../../ui.js';
import { kit } from '../../kit.js';
import { kitTheme, text as kitText, icon as kitIcon } from './base.js';

function defaultStyle(props) {
  return { width: 'fill', height: 'fit', ...(props.style ?? {}) };
}

function buttonStyle(props, extra = {}) {
  const palette = props.palette ?? kitTheme.colors;
  return {
    display: 'flex', flexDirection: 'row', alignItems: 'center', justifyContent: 'center',
    gap: 8, paddingLeft: 12, paddingRight: 12, paddingTop: 8, paddingBottom: 8,
    borderRadius: 7, backgroundColor: palette.raised ?? palette.surface,
    cursor: props.disabled ? 'default' : 'pointer', ...defaultStyle(props), ...extra,
  };
}

function labelOf(props, fallback = '') {
  return ui.str(props.label, fallback);
}

function selectionBox(key, selected, disabled, palette, radio = false) {
  const fill = disabled ? palette.disabledSurface : selected ? palette.accent : '#00000000';
  const stroke = disabled ? palette.disabled : selected ? palette.accent : palette.border;
  const common = {
    key, interactive: false, pointerEvents: 'none', stateSource: 'parent',
    fillReactive: { base: palette.field ?? palette.surface, mix: palette.accent,
      mixTerms: disabled ? {} : { selected: 1 } },
    strokeReactive: { base: palette.border, mix: palette.accent,
      mixTerms: disabled ? {} : { selected: 1 } },
  };
  return radio
    ? ui.shape({ ...common, shape: 'circle', style: { width: 18, height: 18 },
        fill: '#00000000', stroke: palette.border, strokeWidth: 2 })
    : ui.shape({ ...common, shape: 'box', style: { width: 18, height: 18 },
        fill, stroke, strokeWidth: 1.5, radius: 4 });
}

export const defaultKitPresenters = Object.freeze({
  actionButton(props, scope, options) {
    const palette = options.palette ?? kitTheme.colors;
    const color = props.disabled ? palette.disabled : (props.color ?? palette.text);
    return {
      style: buttonStyle({ ...props, palette }),
      children: [
        ...(props.icon ? [kitIcon('icon', props.icon, { tint: color, width: 18, height: 18 })] : []),
        kitText('label', labelOf(props, 'Button'), { fontFamily: options.fontFamily,
          size: 15, strong: true, color, align: 'center', verticalAlign: 'center',
          style: scope && props.fillLabel ? { flexGrow: 1, minWidth: 0 } : {} }),
      ],
    };
  },
  iconButton(props, scope, options) {
    const palette = options.palette ?? kitTheme.colors;
    const color = props.disabled ? palette.disabled : (props.color ?? palette.text);
    return {
      style: { width: 32, height: 32, display: 'flex', flexDirection: 'row', alignItems: 'center',
        justifyContent: 'center', borderRadius: 7, backgroundColor: props.selected
          ? (palette.selected ?? palette.raised) : (palette.raised ?? palette.surface),
        cursor: props.disabled ? 'default' : 'pointer', ...(props.style ?? {}) },
      children: [kitIcon('icon', props.icon ?? 'check', { tint: color, width: 18, height: 18 })],
    };
  },
  toggleButton(props, scope, options) {
    const palette = options.palette ?? kitTheme.colors;
    const color = props.disabled ? palette.disabled : palette.text;
    return {
      style: { ...buttonStyle({ ...props, palette }),
        backgroundColor: props.disabled ? palette.disabledSurface
          : props.selected ? (palette.selected ?? palette.raised) : (palette.surface ?? palette.raised),
        borderColor: props.selected ? palette.accent : palette.border, borderWidth: 1 },
      children: [
        ...(props.icon ? [kitIcon('icon', props.icon, { tint: color, width: 18, height: 18 })] : []),
        kitText('label', labelOf(props, 'Toggle'), { fontFamily: options.fontFamily,
          size: 15, strong: props.selected === true, color, align: 'center' }),
      ],
    };
  },
  checkbox(props, scope, options) {
    const palette = options.palette ?? kitTheme.colors;
    const color = props.disabled ? palette.disabled : palette.text;
    return {
      style: { display: 'flex', flexDirection: 'row', alignItems: 'center', gap: 8,
        minHeight: 24, cursor: props.disabled ? 'default' : 'pointer', ...(props.style ?? {}) },
      children: [
        selectionBox('box', props.selected === true, props.disabled === true, palette),
        ...(props.label !== undefined ? [kitText('label', labelOf(props, ''), {
          fontFamily: options.fontFamily, size: 15, color,
        })] : []),
      ],
    };
  },
  radio(props, scope, options) {
    const palette = options.palette ?? kitTheme.colors;
    const color = props.disabled ? palette.disabled : palette.text;
    return {
      style: { display: 'flex', flexDirection: 'row', alignItems: 'center', gap: 8,
        minHeight: 24, cursor: props.disabled ? 'default' : 'pointer', ...(props.style ?? {}) },
      children: [
        selectionBox('ring', props.selected === true, props.disabled === true, palette, true),
        ...(props.label !== undefined ? [kitText('label', labelOf(props, ''), {
          fontFamily: options.fontFamily, size: 15, color,
        })] : []),
      ],
    };
  },
  choiceOption(props, scope, options) {
    const palette = options.palette ?? kitTheme.colors;
    const item = props.item ?? {};
    const color = props.disabled ? palette.disabled : palette.text;
    return {
      style: { display: 'flex', flexDirection: 'row', alignItems: 'center', gap: 8,
        paddingLeft: 8, paddingRight: 8, minHeight: 32, borderRadius: 6,
        backgroundColor: props.selected ? (palette.selected ?? palette.raised) : '#00000000',
        cursor: props.disabled ? 'default' : 'pointer' },
      children: [
        selectionBox('box', props.selected === true, props.disabled === true, palette, true),
        kitText('label', ui.str(item.label, ui.str(item.id, '')), {
          fontFamily: options.fontFamily, size: 15, color,
        }),
      ],
    };
  },
  stepperValue(snapshot, scope, options) {
    return ui.text({
      key: 'value', text: String(snapshot.value ?? snapshot.text ?? ''), interactive: false,
      pointerEvents: 'none', verticalAlign: 'center',
      style: { fontFamily: options.fontFamily, fontSize: 16, lineHeight: 22,
        fontWeight: 500, color: (options.palette ?? kitTheme.colors).text, minWidth: 24,
        textAlign: 'center' },
    });
  },
  stepperStep(props) {
    const down = props.direction === 'decrement';
    return {
      style: { width: 28, height: 28, display: 'flex', flexDirection: 'row',
        alignItems: 'center', justifyContent: 'center', cursor: props.disabled ? 'default' : 'pointer' },
      children: [kitIcon('label', down ? 'chevron-down' : 'chevron-up', { width: 14, height: 14 })],
    };
  },
  disclosureHeader(props, scope, options) {
    const palette = options.palette ?? kitTheme.colors;
    const open = props.selected === true;
    return {
      style: { width: 'fill', height: 40, display: 'flex', flexDirection: 'row',
        alignItems: 'center', gap: 8, paddingLeft: 8, paddingRight: 8,
        cursor: props.disabled ? 'default' : 'pointer' },
      children: [
        kitText('label', ui.str(props.disclosure?.label, ui.str(props.disclosure?.title, 'Details')), {
          fontFamily: options.fontFamily, size: 15, strong: true,
          color: props.disabled ? palette.disabled : palette.text,
          style: { flexGrow: 1, minWidth: 0 },
        }),
        kitIcon('chevron', open ? 'chevron-down' : 'chevron-right', { width: 16, height: 16,
          tint: palette.muted }),
      ],
    };
  },
  disclosureContent(context) {
    return ui.column({ key: 'content', interactive: false, pointerEvents: 'none',
      style: { width: 'fill', paddingLeft: 8, paddingRight: 8, paddingTop: 8, paddingBottom: 8, gap: 4 },
      children: [kitText('body', ui.str(context?.content, ''), { size: 14, wrap: true })] });
  },
  tab(props, scope, options) {
    const palette = options.palette ?? kitTheme.colors;
    const item = props.item ?? {};
    return {
      style: { display: 'flex', flexDirection: 'row', alignItems: 'center', justifyContent: 'center',
        gap: 6, paddingLeft: 10, paddingRight: 10, paddingTop: 8, paddingBottom: 8,
        borderRadius: 6, backgroundColor: props.selected ? (palette.selected ?? palette.raised) : '#00000000',
        cursor: props.disabled ? 'default' : 'pointer', ...(props.style ?? {}) },
      children: [
        ...(item.icon ? [kitIcon('icon', item.icon, { width: 16, height: 16 })] : []),
        kitText('label', ui.str(item.label, ui.str(item.id, '')), {
          fontFamily: options.fontFamily, size: 14, strong: props.selected === true,
          color: props.disabled ? palette.disabled : palette.text,
        }),
      ],
    };
  },
  tabPanel(item) {
    return ui.column({ key: 'panel', interactive: false, pointerEvents: 'none',
      style: { width: 'fill', paddingLeft: 8, paddingRight: 8, paddingTop: 8, paddingBottom: 8, gap: 4 },
      children: [kitText('body', ui.str(item?.content, ui.str(item?.label, '')), { size: 14, wrap: true })] });
  },
});

/**
 * Compiles a complete semantic kit family through the shared kit role registry.
 * Kit modules supply presentation overrides; layout/token/motion ownership stays
 * in the shared core contracts rather than a second registry.
 */
export function defineKitFamily(id, overrides = {}) {
  const options = { fontFamily: overrides.fontFamily ?? 'SourceSans3',
    palette: { ...kitTheme.colors, ...(overrides.palette ?? {}) } };
  const presenters = { ...defaultKitPresenters, ...(overrides.presenters ?? {}) };
  const panelStyles = overrides.panelStyles ?? {};
  const rowStyles = overrides.rowStyles ?? {};
  return kit.define(id, (scope, roles) => ({
    actionButton: roles.button('action', {
      motions: overrides.motions,
      present: (props, inner) => presenters.actionButton({ ...props, palette: options.palette }, inner, options),
    }),
    iconButton: roles.button('icon', {
      motions: overrides.motions,
      present: (props, inner) => presenters.iconButton({ ...props, palette: options.palette }, inner, options),
    }),
    toggleButton: roles.button('toggle', {
      motions: overrides.motions,
      present: (props, inner) => presenters.toggleButton({ ...props, palette: options.palette }, inner, options),
    }),
    checkbox: roles.button('checkbox', {
      motions: overrides.motions,
      present: (props, inner) => presenters.checkbox({ ...props, palette: options.palette }, inner, options),
    }),
    radio: roles.button('radio', {
      motions: overrides.motions,
      present: (props, inner) => presenters.radio({ ...props, palette: options.palette }, inner, options),
    }),
    singleChoice: roles.choice('single', {
      motions: overrides.motions,
      present: (props, inner) => presenters.choiceOption({ ...props, palette: options.palette }, inner, options),
    }),
    multipleChoice: roles.choice('multiple', {
      motions: overrides.motions,
      present: (props, inner) => presenters.choiceOption({ ...props, palette: options.palette }, inner, options),
    }),
    numberStepper: roles.numberStepper({
      arrangement: overrides.stepperArrangement ?? 'inline',
      motions: overrides.motions,
      presentValue: (snapshot, inner) => presenters.stepperValue(snapshot, inner, options),
      presentStep: (props, inner) => presenters.stepperStep(props, inner, options),
    }),
    disclosure: roles.disclosure({
      motions: overrides.motions,
      presentHeader: (props, inner) => presenters.disclosureHeader(props, inner, options),
      presentContent: context => presenters.disclosureContent(context),
    }),
    tabs: roles.tabs({
      arrangement: overrides.tabsArrangement ?? 'top',
      motions: overrides.motions,
      presentTab: (props, inner) => presenters.tab(props, inner, options),
      presentPanel: (item, snapshot) => presenters.tabPanel(item, snapshot, options),
    }),
    panel: roles.panel('panel', { styles: panelStyles.panel ?? panelStyles }),
    section: roles.panel('section', { styles: panelStyles.section ?? panelStyles }),
    card: roles.panel('card', { styles: panelStyles.card ?? panelStyles }),
    settingRow: roles.row('settingRow', { styles: rowStyles.settingRow ?? rowStyles }),
    detailRow: roles.row('detailRow', { styles: rowStyles.detailRow ?? rowStyles }),
  }));
}

export const kitFamily = Object.freeze({ define: defineKitFamily, defaults: defaultKitPresenters });
