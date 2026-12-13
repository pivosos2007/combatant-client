/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { ui } from '../api/ui.js';
import { control } from '../api/control.js';
import { color } from '../api/paint.js';
import { settings } from '../api/settings.js';
import { settingControl } from '../api/setting-control.js';

// Native UiVirtualCollectionKeys uses this exact namespace and row.key.
const INDEX = 'mounted-color-list';
const OWNER = 'virtualColors';
const Member = control.defineButton('MountedVirtualColorAction', 'action', {
  present: props => ({style: {width: 46, height: 24}, children: ui.text(props.label)}),
});

const Rows = settingControl.defineCompositeVirtualRows('color-list', INDEX, 2, {}, row => {
  const {entry, policy} = row.data;
  if (entry?.id !== row.key || !Object.hasOwn(entry, 'override')) {
    throw new TypeError('Virtual color-list row identity or override is missing.');
  }
  return settings.collectionRowActions('color-list', entry, policy);
}, (props, _scope, row) => {
  const {entry, expanded} = row.data;
  if (typeof expanded !== 'boolean') throw new TypeError('Missing host expansion state.');
  const effective = entry.override === null ? props.fallback : entry.override;
  if (effective == null || typeof effective.rainbow !== 'boolean') {
    throw new TypeError('Missing semantic color projection.');
  }
  // Variable-height passive content exercises native natural measurement. Selection and
  // expansion are host projections, not component-local state lost on window eviction.
  return ui.column({style: {width: 124, height: expanded ? 48 : 24}, children: [
    ui.text({key: 'id', text: entry.id}),
    ui.text({key: 'color', text: color.fromArgb(effective.argb)}),
    ui.text({key: 'selection', text: String(props.selectedId === row.key)}),
    ui.text({key: 'inheritance', text: String(entry.override === null)}),
    expanded ? ui.text({key: 'expanded', text: String(effective.rainbow)}) : null,
  ]});
}, (_props, _scope, _row, member) => {
  const op = settings.collectionIntentOperation('color-list', member.intent);
  return Member({key: member.key, disabled: member.disabled, onClick: member.onClick,
    label: op.type === 'remove' ? 'remove' : op.direction});
});

export function render(ctx) {
  const props = ctx.props;
  // No complete committed/display list is passed to the ESM render. The full model is
  // admitted only by the existing native settingEdit callback, not by the viewport source.
  return ui.column({key: 'root', style: {width: 320, height: 96}, children: Rows({
    key: OWNER, rows: props.rows ?? [], access: props.access ?? null,
    fallback: props.fallback, selectedId: props.selectedId,
    viewportStyle: {width: 320, height: 96}, smoothScroll: false,
  })});
}

export function settingEdit(ctx) {
  const props = ctx.props;
  return props.controlKey === OWNER ? settingControl.applyCollectionIntent(props, 'color-list') : null;
}
