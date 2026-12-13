/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { menu, type UiMenuItem, type UiMenuOpeningOptions } from '../../src/main/resources/assets/combatant/ui/api/menu.js';
import type { UiPortalOpening } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
const items = [{id:'group',type:'header',label:'Document'},
  {id:'rename',onClick:'rename',label:'Rename'}, {id:'other',type:'separator',label:''}] as const satisfies readonly (UiMenuItem & {label:string})[];
const result = menu.project(items,{selectionMode:'single',selectedKeys:['rename'],focusKey:'rename'});
const label: string = result[1].item.label;
const key: 'group'|'rename'|'other' = result[1].key;
const options: UiMenuOpeningOptions = {side:'top',gap:4,escape:true};
const opening: UiPortalOpening = menu.opening(260,200,options);
// @ts-expect-error opening mode belongs to the menu contract
menu.opening(260,200,{mode:'modal'});
// @ts-expect-error dimensions are not independently overridable
menu.opening(260,200,{width:10});
// @ts-expect-error structural rows cannot have activation actions
menu.project([{id:'header',type:'header',onClick:'activate'}] as const);
// @ts-expect-error key kinds must match the declared item identities
menu.project(items,{focusKey:1});
// @ts-expect-error single mode accepts at most one selection
menu.project(items,{selectionMode:'single',selectedKeys:['rename','other']});
// @ts-expect-error projection is immutable
result[0].focused = true;
void label; void key; void opening;
