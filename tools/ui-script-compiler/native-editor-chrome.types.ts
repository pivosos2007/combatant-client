/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { textField, type UiNativeTextEditorState } from '../../src/main/resources/assets/combatant/ui/api/text-field.js';
import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';

const Field = textField.defineNative<{ label: string }>('NativeEditorChrome', {
  present(props) {
    const editor = props.editor;
    if (editor?.editing) {
      const caret: number = editor.caret;
      const composing: boolean = editor.composing;
      void [caret, composing];
    }
    return {children: ui.text(props.label)};
  },
});
const base = {key: 'editor', label: 'Value', onFocus: 'open-editor'};
Field({...base, editor: null});
Field({...base, editor: {available: false, editing: false}});
Field({...base, editor: {available: true, editing: false, generation: 9007199254740993n}});
const snapshot: UiNativeTextEditorState | null = textField.readEditorState({});
void snapshot;
// @ts-expect-error Raw drafts are not part of native chrome props.
Field({...base, editor: null, text: 'secret'});
// @ts-expect-error Committed values are not part of native chrome props.
Field({...base, editor: null, value: 'secret'});
// @ts-expect-error Active editor metadata must be complete.
Field({...base, editor: {available: true, editing: true, generation: 1n}});
// @ts-expect-error Terminal editor state cannot expose selection fields.
Field({...base, editor: {available: true, editing: false, generation: 1n, anchor: 1}});
// @ts-expect-error Native metadata must be supplied, including null for a retired source.
Field(base);
