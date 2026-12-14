/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { choice } from '../../src/main/resources/assets/combatant/ui/api/choice.js';
import { select, comboBox } from '../../src/main/resources/assets/combatant/ui/api/select.js';
import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
import type { UiChoiceItem } from '../../src/main/resources/assets/combatant/ui/api/choice.js';
type Item = UiChoiceItem & { id: number | bigint; label: string };
const items: readonly Item[] = [{id:1n,label:'one',onClick:'choose'}];
const List = choice.virtual<'single', Item>('native-index', 'single', {present: p => ({children:ui.text({text:p.readOnly ? 'locked' : p.item.label})})});
List({key:'list',items,selected:1n,readOnly:true,style:{width:100,height:50}});
const axis: 'y' = List.navigation.axis;
void axis;
// @ts-expect-error navigation handoff cannot be replaced
List.navigation = {axis:'y',focusTarget:{path:[]}};
// @ts-expect-error read-only is a host boolean flag
List({key:'list',items,selected:1n,readOnly:'yes'});
const Eager=choice.define<'multiple', Item>('eager','multiple',{present:p=>({children:p.readOnly ? 'locked' : p.item.label})});
Eager({key:'eager',items,selected:[1n],readOnly:true});
// @ts-expect-error multiple selection retains its array contract
Eager({key:'eager',items,selected:1n,readOnly:true});
// @ts-expect-error selection must use the exact item key type
List({key:'list',items,selected:'1'});
// @ts-expect-error the viewport owns overflow
List({key:'list',items,selected:1n,style:{overflow:'hidden'}});
const Select = select.define<Item>('Select', {virtualId:'native-index',presentTrigger:p=>({children:String(p.selected)}),
    presentOption:p=>({children:p.item.label})});
Select({key:'select',items,selected:1n,open:true,onToggle:'toggle',optionsStyle:{height:50}});
// @ts-expect-error native virtual viewport owns gap
Select({key:'select',items,selected:1n,open:true,onToggle:'toggle',optionsStyle:{gap:2}});
const Combo = comboBox.define<Item>('Combo', {presentTrigger:()=>({children:'v'}),presentQuery:p=>({children:p.query}),
    presentOption:p=>({children:p.item.label})});
Combo({key:'combo',items,selected:null,selectedText:'',query:'',open:false,onToggle:'toggle',onFocus:'focus'});
// @ts-expect-error independent host draft is required
Combo({key:'combo',items,selected:null,selectedText:'',open:false,onToggle:'toggle',onFocus:'focus'});

import { navigation } from '../../src/main/resources/assets/combatant/ui/api/navigation.js';
const Disclosure = navigation.defineDisclosure('Disclosure', {
  presentHeader: p => ({children: p.disclosure.readOnly ? 'locked' : 'open'}),
  presentContent: p => ui.button({onClick:'body',disabled:false},ui.text(String(p.open))),
});
Disclosure({key:'details',open:true,onToggle:'toggle',readOnly:true});
// @ts-expect-error read-only policy must be a boolean
Disclosure({key:'details',open:true,onToggle:'toggle',readOnly:'true'});
const Tabs = navigation.defineTabs<Item>('Tabs', {
  presentTab: p => ({children:p.readOnly ? 'locked' : p.item.label}),
  presentPanel: item => ui.text({text:item.label}),
});
Tabs({key:'tabs',items,selected:1n,readOnly:true});
// @ts-expect-error selected key retains the exact item key type
Tabs({key:'tabs',items,selected:'1',readOnly:true});
