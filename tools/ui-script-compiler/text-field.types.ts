/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { textField, searchField, type UiTextFieldProps, type UiSearchFieldProps, type UiNativeTextEditorState } from '../../src/main/resources/assets/combatant/ui/api/text-field.js';
import { numberField } from '../../src/main/resources/assets/combatant/ui/api/stepper.js';
import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
const Text = textField.define<{label: string}>('text', { present: p => ({children: ui.text({text:p.label+p.text})}) });
const p: UiTextFieldProps = {value:'old',text:'draft',onFocus:'focus'};
Text({...p,label:'Name'});
// @ts-expect-error a numeric value is not a text control value
Text({...p,label:'Name',value:42});
// @ts-expect-error action ownership is supplied as onFocus
Text({...p,label:'Name',onClick:'bypass'});
const Search = searchField.define('search', {present: p => ({children:p.text}), presentClear: p => ({children:p.canClear ? 'x' : ''})});
const s: UiSearchFieldProps = {...p,onClear:'clear',canClear:true};
Search(s);
// @ts-expect-error missing clear contract
Search(p);
// @ts-expect-error draft is not optional
Text({value:'old',onFocus:'focus',label:'Name'});
const Number = numberField.define('number', {presentValue:p=>({children:p.text}),presentStep:()=>({})});
Number({value:2,text:'2e-',onFocus:'focus',onIncrement:'inc',onDecrement:'dec',canIncrement:true,canDecrement:true});

// Native editor metadata is a distinct, text-free source, not a TEXT-mode draft.
function renderNativeStatus(state: UiNativeTextEditorState) {
  if (!state.available) return ui.text('inactive');
  if (!state.editing) return ui.text(state.result ?? 'terminal');
  const exactRevision: number | bigint = state.shapeRevision;
  const caret: number = state.caret;
  return ui.text(String(exactRevision) + ':' + String(caret));
}
const absent: UiNativeTextEditorState = {available:false,editing:false};
const terminal: UiNativeTextEditorState = {available:true,editing:false,generation:9007199254740993n,result:'CANCELLED'};
const active: UiNativeTextEditorState = {available:true,editing:true,generation:9007199254740993n,
  textRevision:1n,shapeRevision:2n,compositionRevision:3n,sourceRevision:0,
  anchor:0,caret:1,composing:false,dirty:true,canUndo:true,canRedo:false,leadingAffinity:false};
renderNativeStatus(absent); renderNativeStatus(terminal); renderNativeStatus(active);
// @ts-expect-error an absent lease cannot expose a generation
renderNativeStatus({available:false,editing:false,generation:1});
// @ts-expect-error a terminal lease has no caret or shape revision
renderNativeStatus({available:true,editing:false,generation:1,caret:0});
// @ts-expect-error an active lease requires its complete metadata fields
renderNativeStatus({available:true,editing:true,generation:1});
// @ts-expect-error generation must remain an exact i64
renderNativeStatus({...active,generation:'9007199254740993'});
// @ts-expect-error native metadata does not expose a draft
active.text;
// @ts-expect-error native metadata does not expose preedit or geometry
active.preedit;
// @ts-expect-error native metadata is immutable
active.caret = 0;
