/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { textField, searchField, type UiTextFieldProps, type UiSearchFieldProps } from '../../src/main/resources/assets/combatant/ui/api/text-field.js';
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
