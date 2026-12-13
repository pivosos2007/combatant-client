/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { ui } from '../api/ui.js';
import { control } from '../api/control.js';

// NativeTextEditorMountTest mounts NATIVE_TEXT on this exact semantic origin.
// Keep the content region empty: the native text renderer owns all glyphs and overlays.
const Editor = control.defineButton('Editor', 'action', {
  present: props => ({style: {width: 160, height: 32, paddingX: 8,
    borderWidth: 1, borderColor: props.invalid ? '#FFAA3333' :
      props.editing ? '#FF3377CC' : '#FF666666'}}),
});

export function render(ctx) {
  // UiScriptTextEditorState.view() is a flat tracked source. Do not spread it or read
  // selection/revision fields for chrome that only observes lease and result.
  const state = ctx.props;
  const available = state.available === true;
  const editing = available && state.editing === true;
  const result = available ? state.result : undefined;
  const status = editing ? (result ?? 'editing') : available ? (result ?? 'terminal') : 'inactive';
  return ui.column({key: 'root', style: {width: 200, height: 64, gap: 4},
    interactive: false, pointerEvents: 'none', children: [
      Editor({key: 'a', onClick: '@mounted.edit', editing, invalid: result === 'INVALID'}),
      ui.text({key: 'status', text: status, interactive: false, pointerEvents: 'none'}),
    ]});
}

export function settingEdit() {
  throw new Error('NATIVE_TEXT must not dispatch the script settingEdit callback.');
}
