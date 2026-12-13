/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { select, comboBox, type UiSelectSurfaceProps } from '../../src/main/resources/assets/combatant/ui/api/select.js';
import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
type Item = Readonly<{ id: string | bigint; label: string; onClick: string }>;
const items: readonly Item[] = [{ id: 'a', label: 'A', onClick: 'pick:a' }];
const def = { presentTrigger: () => ({children: ui.text('Trigger')}),
  presentOption: (props: {item: Item}) => ({children: ui.text(props.item.label)}) };
const Picker = select.defineAnchored<Item>('picker', def);
Picker.Anchor({key:'anchor',items,selected:1n,open:true,onToggle:'toggle'});
Picker.Surface({key:'surface',items,selected:null,readOnly:true});
const Combo = comboBox.defineAnchored<Item>('combo', {...def,virtualId:'combo-index',
  presentQuery: props=>({children:ui.text(props.query)})});
Combo.Anchor({key:'anchor',items:[],selected:'a',open:false,onToggle:'toggle',
  onFocus:'focus',query:'draft',selectedText:'A'});
Combo.Surface({key:'surface',items,selected:'a',optionsStyle:{width:200,height:84}});
const path = Combo.navigation.focusTarget.path;
const opening = select.opening(200,84,{gap:4,minAnchorWidth:true});
const state = select.anchorState({selected:1n,open:true,readOnly:true});
// @ts-expect-error a detached surface has no opening flag
const invalidOpen: UiSelectSurfaceProps<Item> = {key:'s',items,selected:null,open:true};
// @ts-expect-error a detached surface has no trigger action
Picker.Surface({key:'s',items,selected:null,onToggle:'x'});
// @ts-expect-error virtual owner controls axis
Combo.Surface({key:'s',items,selected:null,optionsStyle:{overflow:'scroll-x'}});
// @ts-expect-error non-modal portal mode is owned by the contract
select.opening(200,84,{mode:'modal'});
// @ts-expect-error selection keys are not objects
select.anchorState({selected:{},open:false});
// @ts-expect-error host draft is a string
Combo.Anchor({key:'a',items,selected:null,open:true,onToggle:'t',onFocus:'f',query:3,selectedText:''});
void invalidOpen; void path; void opening; void state;
